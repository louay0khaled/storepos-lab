package com.louay.storepos.ui.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.louay.storepos.data.ai.ActionCard
import com.louay.storepos.data.ai.AiReadTools
import com.louay.storepos.data.ai.AiWriteTools
import com.louay.storepos.data.ai.GeminiClient
import com.louay.storepos.data.ai.Proposal
import com.louay.storepos.data.ai.UiAction
import com.louay.storepos.data.ai.Validation
import com.louay.storepos.data.local.AiActionStatus
import com.louay.storepos.data.session.SettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Lifecycle of one confirmation card inside the chat flow. */
enum class CardStatus { PENDING, EXECUTING, EXECUTED, CANCELLED, FAILED, RETURNED }

/** A confirmation card as rendered in the chat: content + decision state. */
data class ChatCard(
    val content: ActionCard,
    val status: CardStatus = CardStatus.PENDING,
    val statusLine: String? = null
)

/**
 * One chat item. Session-scoped only — chat is NEVER persisted (spec
 * §5). A message carries either [text] (user/model/error bubble) or a
 * confirmation [card] (Wave 2), never both.
 */
data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val isError: Boolean = false,
    val card: ChatCard? = null
)

/** Chat screen state: setup facts + the live conversation. */
data class AssistantUiState(
    val enabled: Boolean = false,
    val hasKey: Boolean = false,
    val model: String = SettingsRepository.DEFAULT_AI_MODEL,
    val requestsToday: Int = 0,
    val messages: List<ChatMessage> = emptyList(),
    val sending: Boolean = false,
    /**
     * 1.4-dev.2: the model that actually served the last answer when
     * it DIFFERS from the selected [model] (fallback chain stepped
     * in); null when the selected model answered — the screen shows
     * its «أجاب: …» caption only from this field, so a healthy
     * conversation is never spammed with it.
     */
    val servedModel: String? = null
)

/**
 * Chat state holder for the AI assistant (Waves 1–2). The conversation
 * lives in memory for the screen's lifetime only; leaving the screen
 * drops it — by spec, NO chat is persisted anywhere.
 *
 * Wave 2 confirmation flow (spec §5): when the model proposes a WRITE
 * tool, [GeminiClient] stops as a PendingAction. The proposal is
 * dry-run validated app-side ([AiWriteTools.validate]): an invalid one
 * is fed straight back as a functionResponse error (the MODEL asks the
 * owner — ambiguity is a question, never a guess, and no card/audit row
 * exists for it); a valid one becomes a confirmation card built from
 * the DB. Only the owner's «نفّذ» tap runs the executor, writes the
 * `ai_actions` audit row (EXECUTED / CANCELLED / FAILED) and resumes
 * the conversation with the outcome. While a card awaits its decision
 * the input stays enabled, but sending a new message AUTO-CANCELS the
 * pending card first (audit row included) — a deliberate, deterministic
 * choice over an implicit-cancel question.
 */
class AssistantViewModel(
    private val geminiClient: GeminiClient,
    private val readTools: AiReadTools,
    private val writeTools: AiWriteTools,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AssistantUiState())
    val state: StateFlow<AssistantUiState> = _state.asStateFlow()

    /** Presentation intents (PDF share sheet / WhatsApp) for the screen to fire. */
    private val _uiEvents = Channel<UiAction>(Channel.BUFFERED)
    val uiEvents = _uiEvents.receiveAsFlow()

    private var nextMessageId = 1L

    // The single pending decision (at most one card can await a tap).
    private var pendingAction: GeminiClient.Outcome.PendingAction? = null
    private var pendingProposal: Proposal? = null
    private var pendingCardId: Long? = null
    private var pendingCommandText: String = ""

    /** Everything one command's drive loop needs across resumes. */
    private data class Convo(
        val apiKey: String,
        val model: String,
        val systemInstruction: String,
        val tools: JSONArray,
        val commandText: String
    )

    init {
        viewModelScope.launch {
            settingsRepository.aiEnabled.collect { enabled ->
                _state.value = _state.value.copy(enabled = enabled)
            }
        }
        viewModelScope.launch {
            settingsRepository.aiApiKey.collect { key ->
                _state.value = _state.value.copy(hasKey = key.isNotBlank())
            }
        }
        viewModelScope.launch {
            settingsRepository.aiModel.collect { model ->
                _state.value = _state.value.copy(model = model)
            }
        }
        viewModelScope.launch {
            settingsRepository.aiRequestsToday.collect { count ->
                _state.value = _state.value.copy(requestsToday = count)
            }
        }
    }

    /** Read/write routing: write names never reach the read executor. */
    private val toolRouter: suspend (String, JSONObject) -> JSONObject = { name, args ->
        if (writeTools.isWriteTool(name)) {
            JSONObject().put("error", "أداة كتابة لا تُنفَّذ داخل الحلقة: $name")
        } else {
            readTools.execute(name, args)
        }
    }

    private fun combinedTools(): JSONArray {
        val all = JSONArray()
        val reads = readTools.declarations()
        for (i in 0 until reads.length()) all.put(reads.get(i))
        val writes = writeTools.declarations()
        for (i in 0 until writes.length()) all.put(writes.get(i))
        return all
    }

    /** Sends one user command through the Gemini function-calling loop. */
    fun send(text: String) {
        val command = text.trim()
        if (command.isBlank() || _state.value.sending) return
        _state.value = _state.value.copy(
            messages = _state.value.messages + ChatMessage(
                id = nextMessageId++, fromUser = true, text = command
            ),
            sending = true
        )
        viewModelScope.launch {
            try {
                val key = settingsRepository.aiApiKey.first()
                if (key.isBlank()) {
                    appendError("لم يُدخل مفتاح Gemini بعد — افتح الإعدادات ← المساعد الذكي وألصق مفتاحك.")
                    return@launch
                }
                // A new message while a card awaits its decision first
                // auto-cancels that card (audit row included); the model
                // is told inside this very request, so it can acknowledge
                // while answering the new command.
                val cancelNote = autoCancelPending()
                val model = settingsRepository.aiModel.first()
                val history = _state.value.messages
                    .dropLast(1) // the just-added user bubble is sent as userText
                    .filter { !it.isError && it.card == null }
                    .takeLast(12)
                    .map {
                        GeminiClient.Turn(
                            role = if (it.fromUser) GeminiClient.Turn.ROLE_USER
                            else GeminiClient.Turn.ROLE_MODEL,
                            text = it.text
                        )
                    }
                val convo = Convo(
                    apiKey = key,
                    model = model,
                    systemInstruction = readTools.systemInstruction(),
                    tools = combinedTools(),
                    commandText = command
                )
                val userText = if (cancelNote != null) "$cancelNote\n$command" else command
                val outcome = geminiClient.runConversation(
                    apiKey = convo.apiKey,
                    model = convo.model,
                    systemInstruction = convo.systemInstruction,
                    history = history,
                    userText = userText,
                    tools = convo.tools,
                    writeTools = AiWriteTools.WRITE_TOOLS,
                    onRequest = { settingsRepository.incrementAiRequestCount() },
                    toolExecutor = toolRouter
                )
                drive(convo, outcome)
            } catch (e: GeminiClient.GeminiException) {
                appendError(e.message ?: "حدث خطأ — حاول مجددًا")
            } catch (e: Exception) {
                appendError("حدث خطأ غير متوقع — تحقق من الإنترنت وحاول مجددًا")
            }
        }
    }

    /**
     * Drives one command's outcome chain: a text reply completes it; a
     * write proposal is validated — invalid ones loop back as an error
     * functionResponse (bounded: after [MAX_INVALID_PROPOSALS] in a row
     * the command fails with guidance), valid ones park as a card.
     */
    private suspend fun drive(convo: Convo, first: GeminiClient.Outcome) {
        var outcome = first
        var invalidStreak = 0
        while (true) {
            when (val o = outcome) {
                is GeminiClient.Outcome.TextReply -> {
                    _state.value = _state.value.copy(
                        messages = _state.value.messages + ChatMessage(
                            id = nextMessageId++, fromUser = false, text = o.text
                        ),
                        sending = false,
                        servedModel = o.servedModel.takeIf { it != convo.model }
                    )
                    return
                }
                is GeminiClient.Outcome.PendingAction -> {
                    when (val v = writeTools.validate(o.toolName, o.args)) {
                        is Validation.Invalid -> {
                            invalidStreak++
                            if (invalidStreak > MAX_INVALID_PROPOSALS) {
                                appendError(
                                    "تعذّر تجهيز هذا الإجراء — جرّب صياغته بجمل أبسط أو نفّذه من شاشات التطبيق."
                                )
                                return
                            }
                            outcome = geminiClient.continueWithFunctionResponse(
                                apiKey = convo.apiKey,
                                model = convo.model,
                                systemInstruction = convo.systemInstruction,
                                pending = o,
                                response = v.modelError,
                                tools = convo.tools,
                                writeTools = AiWriteTools.WRITE_TOOLS,
                                onRequest = { settingsRepository.incrementAiRequestCount() },
                                toolExecutor = toolRouter
                            )
                        }
                        is Validation.Valid -> {
                            pendingAction = o
                            pendingProposal = v.proposal
                            pendingCommandText = convo.commandText
                            val cardId = nextMessageId++
                            pendingCardId = cardId
                            _state.value = _state.value.copy(
                                messages = _state.value.messages + ChatMessage(
                                    id = cardId,
                                    fromUser = false,
                                    text = "",
                                    card = ChatCard(v.proposal.card)
                                ),
                                sending = false
                            )
                            return
                        }
                    }
                }
            }
        }
    }

    /** «نفّذ»: runs the executor, audits EXECUTED/FAILED, resumes the conversation. */
    fun confirmCard() {
        val action = pendingAction ?: return
        val proposal = pendingProposal ?: return
        val cardId = pendingCardId ?: return
        if (_state.value.sending) return
        updateCard(cardId, CardStatus.EXECUTING, null)
        _state.value = _state.value.copy(sending = true)
        val commandText = pendingCommandText
        clearPending()
        viewModelScope.launch {
            try {
                val key = settingsRepository.aiApiKey.first()
                val model = settingsRepository.aiModel.first()
                val convo = Convo(
                    apiKey = key, model = model,
                    systemInstruction = readTools.systemInstruction(),
                    tools = combinedTools(), commandText = commandText
                )
                val response = try {
                    val execution = writeTools.execute(proposal)
                    writeTools.logAudit(
                        commandText = commandText,
                        toolName = proposal.toolName,
                        argsJson = proposal.argsJson,
                        status = AiActionStatus.EXECUTED,
                        summary = execution.summary,
                        relatedId = execution.relatedId,
                        reversibleJson = execution.reversibleJson
                    )
                    updateCard(cardId, CardStatus.EXECUTED, "✓ نُفّذت — ${execution.summary}")
                    execution.uiAction?.let { _uiEvents.trySend(it) }
                    execution.modelResult
                } catch (e: Exception) {
                    val message = e.message ?: "فشل تنفيذ الإجراء"
                    writeTools.logAudit(
                        commandText = commandText,
                        toolName = proposal.toolName,
                        argsJson = proposal.argsJson,
                        status = AiActionStatus.FAILED,
                        summary = message
                    )
                    updateCard(cardId, CardStatus.FAILED, "✕ فشل التنفيذ — $message")
                    appendError(message)
                    JSONObject().put("error", message)
                }
                val outcome = geminiClient.continueWithFunctionResponse(
                    apiKey = convo.apiKey,
                    model = convo.model,
                    systemInstruction = convo.systemInstruction,
                    pending = action,
                    response = response,
                    tools = convo.tools,
                    writeTools = AiWriteTools.WRITE_TOOLS,
                    onRequest = { settingsRepository.incrementAiRequestCount() },
                    toolExecutor = toolRouter
                )
                drive(convo, outcome)
            } catch (e: GeminiClient.GeminiException) {
                appendError(e.message ?: "حدث خطأ — حاول مجددًا")
            } catch (e: Exception) {
                appendError("حدث خطأ غير متوقع — تحقق من الإنترنت وحاول مجددًا")
            }
        }
    }

    /** «إلغاء»: audits CANCELLED and resumes so the model acknowledges briefly. */
    fun cancelCard() {
        val action = pendingAction ?: return
        val proposal = pendingProposal ?: return
        val cardId = pendingCardId ?: return
        if (_state.value.sending) return
        updateCard(cardId, CardStatus.CANCELLED, "✕ أُلغيت")
        _state.value = _state.value.copy(sending = true)
        val commandText = pendingCommandText
        clearPending()
        viewModelScope.launch {
            try {
                writeTools.logAudit(
                    commandText = commandText,
                    toolName = proposal.toolName,
                    argsJson = proposal.argsJson,
                    status = AiActionStatus.CANCELLED,
                    summary = "ألغى صاحب المحل الإجراء من بطاقة التأكيد"
                )
                resumeAfterDecision(action, commandText, JSONObject().put("cancelled", true))
            } catch (e: GeminiClient.GeminiException) {
                appendError(e.message ?: "حدث خطأ — حاول مجددًا")
            } catch (e: Exception) {
                appendError("حدث خطأ غير متوقع — حاول مجددًا")
            }
        }
    }

    /**
     * «عدّل»: returns the proposal to the conversation (no audit row —
     * nothing was executed or cancelled; the owner is still deciding)
     * and resumes so the model asks what to change.
     */
    fun modifyCard() {
        val action = pendingAction ?: return
        val cardId = pendingCardId ?: return
        if (_state.value.sending) return
        updateCard(cardId, CardStatus.RETURNED, "↩ أُعيدت للنقاش — اكتب التعديل الذي تريده")
        _state.value = _state.value.copy(sending = true)
        val commandText = pendingCommandText
        clearPending()
        viewModelScope.launch {
            try {
                resumeAfterDecision(
                    action, commandText,
                    JSONObject()
                        .put("user_wants_to_modify", true)
                        .put("note", "اسأل صاحب المحل ماذا يريد تغييره تحديدًا قبل أي اقتراح جديد.")
                )
            } catch (e: GeminiClient.GeminiException) {
                appendError(e.message ?: "حدث خطأ — حاول مجددًا")
            } catch (e: Exception) {
                appendError("حدث خطأ غير متوقع — حاول مجددًا")
            }
        }
    }

    /** Shared resume for the cancel/modify decisions. */
    private suspend fun resumeAfterDecision(
        action: GeminiClient.Outcome.PendingAction,
        commandText: String,
        response: JSONObject
    ) {
        val key = settingsRepository.aiApiKey.first()
        val model = settingsRepository.aiModel.first()
        val convo = Convo(
            apiKey = key, model = model,
            systemInstruction = readTools.systemInstruction(),
            tools = combinedTools(), commandText = commandText
        )
        val outcome = geminiClient.continueWithFunctionResponse(
            apiKey = convo.apiKey,
            model = convo.model,
            systemInstruction = convo.systemInstruction,
            pending = action,
            response = response,
            tools = convo.tools,
            writeTools = AiWriteTools.WRITE_TOOLS,
            onRequest = { settingsRepository.incrementAiRequestCount() },
            toolExecutor = toolRouter
        )
        drive(convo, outcome)
    }

    /**
     * Auto-cancel of a pending card because the owner sent a new message
     * (or cleared the chat): audits CANCELLED, marks the card, drops the
     * paused conversation. Returns the note prefixed to the new request
     * so the model knows — or null when nothing was pending.
     */
    private suspend fun autoCancelPending(): String? {
        val proposal = pendingProposal ?: return null
        val cardId = pendingCardId
        val toolName = proposal.toolName
        val commandText = pendingCommandText
        clearPending()
        writeTools.logAudit(
            commandText = commandText,
            toolName = toolName,
            argsJson = proposal.argsJson,
            status = AiActionStatus.CANCELLED,
            summary = "أُلغيت تلقائيًا — بدأ صاحب المحل أمرًا جديدًا قبل الحسم"
        )
        if (cardId != null) {
            updateCard(cardId, CardStatus.CANCELLED, "✕ أُلغيت — بدأت أمرًا جديدًا")
        }
        return "[ملاحظة: ألغى المستخدم بطاقة إجراء معلّقة (أداة $toolName) بإرسال هذه الرسالة — " +
            "اكتفِ بإقرار قصير إن لزم ثم أجب عن الرسالة الجديدة.]"
    }

    private fun clearPending() {
        pendingAction = null
        pendingProposal = null
        pendingCardId = null
        pendingCommandText = ""
    }

    private fun updateCard(cardId: Long, status: CardStatus, statusLine: String?) {
        _state.value = _state.value.copy(
            messages = _state.value.messages.map { msg ->
                if (msg.id == cardId && msg.card != null) {
                    msg.copy(card = msg.card.copy(status = status, statusLine = statusLine))
                } else msg
            }
        )
    }

    private fun appendError(message: String) {
        _state.value = _state.value.copy(
            messages = _state.value.messages + ChatMessage(
                id = nextMessageId++, fromUser = false, text = message, isError = true
            ),
            sending = false
        )
    }

    /** Clears the in-memory conversation (nothing was ever persisted). */
    fun clearChat() {
        if (_state.value.sending) return
        val hadPending = pendingProposal != null
        if (hadPending) {
            // Discarding a pending card IS a cancellation — audit it too.
            val proposal = pendingProposal!!
            val toolName = proposal.toolName
            val argsJson = proposal.argsJson
            val commandText = pendingCommandText
            clearPending()
            viewModelScope.launch {
                writeTools.logAudit(
                    commandText = commandText,
                    toolName = toolName,
                    argsJson = argsJson,
                    status = AiActionStatus.CANCELLED,
                    summary = "أُلغيت بمسح المحادثة قبل الحسم"
                )
            }
        }
        _state.value = _state.value.copy(messages = emptyList(), servedModel = null)
    }

    private companion object {
        /** Consecutive invalid proposals tolerated per command before failing it. */
        const val MAX_INVALID_PROPOSALS = 3
    }
}
