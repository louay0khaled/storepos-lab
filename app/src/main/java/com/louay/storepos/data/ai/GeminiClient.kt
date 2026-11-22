package com.louay.storepos.data.ai

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Minimal Google Gemini client (AI assistant Wave 1, spec 2026-10-30)
 * over HttpURLConnection + org.json — zero new dependencies, the same
 * discipline as data.cloud.TelegramClient. Every call uses the OWNER's
 * own Gemini API key (BYOK: he creates it free in Google AI Studio and
 * pastes it in Settings); the app ships with NO embedded key, and the
 * key is sent only to generativelanguage.googleapis.com.
 *
 * Surface: [testConnection] (catalogue key validation + a real
 * minimal generateContent probe) and the conversation loop —
 * [runConversation] / [continueWithFunctionResponse] — a multi-step
 * function-calling loop (max [MAX_STEPS] HTTP rounds per segment)
 * where the caller supplies the read-tool executor. Wave 2: WRITE
 * tools are never executed in the loop — the first write call stops
 * it as an [Outcome.PendingAction] for the confirmation card, and
 * the loop resumes only with the owner's decision fed back.
 *
 * 1.4-dev.2 hotfix — model availability: Google closed the gemini-2.5
 * family to NEW API keys, and the free flagship models answer 503
 * «high demand» under load. Every generateContent call therefore goes
 * through [postWithFallback]: a 503 is retried once on the same model
 * after a short pause, and a 404/503 moves on to the next model in
 * [FALLBACK_MODELS]. The result types report WHICH model actually
 * served so the UI can say so instead of failing silently.
 */
class GeminiClient {

    /** Failure kinds the UI maps to specific Arabic guidance. */
    enum class Kind { INVALID_KEY, QUOTA, NETWORK, HTTP, BAD_RESPONSE, MODEL_UNAVAILABLE, UNAVAILABLE }

    /** [testConnection] success: the probe reply + the model that actually served it. */
    data class TestOutcome(val reply: String, val servedModel: String)

    /** [runConversation] success: the answer text + the model that actually served it. */
    data class ConversationResult(val text: String, val servedModel: String)

    /**
     * The function-calling loop's outcome (Wave 2). A WRITE-tool call
     * is NEVER executed inside the loop: the first one stops the loop
     * and surfaces as [PendingAction], carrying everything
     * [continueWithFunctionResponse] needs to resume after the owner
     * decides on the confirmation card (نفّذ / عدّل / إلغاء).
     */
    sealed class Outcome {
        /** The model answered in text — the command is complete. */
        data class TextReply(val text: String, val servedModel: String) : Outcome()

        /**
         * The model proposed a WRITE tool. [contents] is the live
         * conversation (… → the model's functionCall turn) that the
         * resume call appends the decision's functionResponse to.
         * [deferredResponses] holds the functionResponse parts of any
         * READ calls the model emitted in the SAME round — they are
         * prepended to the decision's response part on resume, so the
         * API always receives every call's response in ONE user turn.
         * [extraWriteCalls] are further write calls from that same
         * round: on resume they are answered with a «one action at a
         * time» note (the model may re-propose them afterwards).
         */
        data class PendingAction(
            val toolName: String,
            val args: JSONObject,
            val contents: JSONArray,
            val deferredResponses: JSONArray,
            val extraWriteCalls: List<String>,
            val servedModel: String
        ) : Outcome()
    }

    class GeminiException(val kind: Kind, message: String) : Exception(message)

    /** One conversation turn kept by the chat ViewModel (session only, never persisted). */
    data class Turn(val role: String, val text: String) {
        companion object {
            const val ROLE_USER = "user"
            const val ROLE_MODEL = "model"
        }
    }

    companion object {
        /** Hard cap on HTTP rounds for ONE user command (spec §2). */
        const val MAX_STEPS = 6

        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

        private const val MODELS_URL = "https://generativelanguage.googleapis.com/v1beta/models"

        /**
         * Ordered fallback chain (1.4-dev.2): models a fresh free key
         * can actually call, roomiest quota first. The chain always
         * starts from the owner's selected model; entries already
         * tried (or duplicated) are skipped.
         */
        val FALLBACK_MODELS: List<String> = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.6-flash",
            "gemini-3.8-flash",
            "gemini-flash-lite-latest"
        )

        /** Pause before the single same-model retry after a 503. */
        private const val RETRY_503_DELAY_MS = 4_000L
    }

    private fun endpoint(model: String): String =
        "$BASE_URL/${model.trim()}:generateContent"

    /** Reads a connection's body on success or error, never throwing on the read itself. */
    private fun readBody(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        return runCatching { stream?.bufferedReader(Charsets.UTF_8)?.readText() }.getOrNull() ?: ""
    }

    /**
     * ONE raw generateContent POST. [onRequest] fires immediately before
     * the network write so the caller can count the request against the
     * daily quota display (failed attempts count too — Google counts
     * them). Throws [GeminiException] with an Arabic, owner-facing
     * message for every failure mode.
     */
    private suspend fun postGenerate(
        apiKey: String,
        model: String,
        body: JSONObject,
        onRequest: suspend () -> Unit
    ): JSONObject = withContext(Dispatchers.IO) {
        onRequest()
        val conn = (URL(endpoint(model)).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            // 150s (1.4-dev.2): free-tier flagship models queue for
            // tens of seconds under load — a 60s read timeout made a
            // slow-but-alive model look unavailable.
            readTimeout = 150_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            try {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            } catch (e: IOException) {
                throw GeminiException(
                    Kind.NETWORK,
                    "تعذّر الاتصال بخوادم Google — تحقق من الإنترنت وحاول مجددًا"
                )
            }
            val code = conn.responseCode
            val text = readBody(conn)
            if (code !in 200..299) throw mapHttpError(code, text, model)
            runCatching { JSONObject(text) }.getOrElse {
                throw GeminiException(Kind.BAD_RESPONSE, "وصل ردّ غير مفهوم من Gemini — حاول مجددًا")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Maps an HTTP failure to the Arabic guidance the owner can act on. */
    private fun mapHttpError(code: Int, body: String, model: String): GeminiException {
        val apiMessage = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        val apiStatus = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("status").orEmpty()
        }.getOrDefault("")
        return when {
            code == 429 || apiStatus == "RESOURCE_EXHAUSTED" -> GeminiException(
                Kind.QUOTA,
                "تم تجاوز حصة Gemini المجانية لهذا اليوم (429). تعود الحصة تلقائيًا في اليوم التالي — أو بدّل النموذج من الإعدادات المتقدمة."
            )
            code == 400 && (apiMessage.contains("API key not valid", ignoreCase = true) ||
                apiStatus == "INVALID_ARGUMENT" && apiMessage.contains("key", ignoreCase = true)) ->
                GeminiException(
                    Kind.INVALID_KEY,
                    "المفتاح غير صالح — غالبًا نُسخ ناقصًا أو فيه فراغ. أعد نسخه من Google AI Studio والصقه من جديد."
                )
            code == 401 || code == 403 || apiStatus == "PERMISSION_DENIED" -> GeminiException(
                Kind.INVALID_KEY,
                "المفتاح مرفوض من Google (صلاحيات). تأكد أن المفتاح من Google AI Studio وأنه مفعّل."
            )
            code == 404 -> GeminiException(
                Kind.MODEL_UNAVAILABLE,
                "النموذج «$model» غير متاح لهذا المفتاح (404) — أغلقت Google " +
                    "بعض النماذج القديمة أمام المفاتيح الجديدة. جرّب النموذج " +
                    "الافتراضي من الإعدادات."
            )
            code == 503 || apiStatus == "UNAVAILABLE" -> GeminiException(
                Kind.UNAVAILABLE,
                "النموذج «$model» مشغول جدًا الآن (503: ضغط عالٍ على خوادم " +
                    "Google). هذا مؤقت عادةً — حاول بعد قليل."
            )
            else -> GeminiException(
                Kind.HTTP,
                "خطأ من Gemini (HTTP $code)${if (apiMessage.isNotBlank()) ": $apiMessage" else ""}"
            )
        }
    }

    /**
     * One generateContent POST with the 1.4-dev.2 availability chain:
     * starting from [selectedModel], a 503 is retried ONCE on the same
     * model after [RETRY_503_DELAY_MS]; a 404 (model closed to this
     * key) or a repeated 503 moves on to the next untried model in
     * [FALLBACK_MODELS]. Any other failure (bad key, quota, network)
     * is NOT a model problem and is rethrown at once. Returns the
     * response plus the model that actually served it.
     */
    private suspend fun postWithFallback(
        apiKey: String,
        selectedModel: String,
        body: JSONObject,
        onRequest: suspend () -> Unit
    ): Pair<JSONObject, String> {
        val candidates = LinkedHashSet<String>().apply {
            add(selectedModel.trim())
            addAll(FALLBACK_MODELS)
        }
        var lastAvailabilityError: GeminiException? = null
        for (candidate in candidates) {
            if (candidate.isBlank()) continue
            var retried503 = false
            while (true) {
                try {
                    return postGenerate(apiKey, candidate, body, onRequest) to candidate
                } catch (e: GeminiException) {
                    when (e.kind) {
                        Kind.UNAVAILABLE -> {
                            lastAvailabilityError = e
                            if (!retried503) {
                                retried503 = true
                                delay(RETRY_503_DELAY_MS)
                                continue
                            }
                            break // still busy: next candidate
                        }
                        Kind.MODEL_UNAVAILABLE -> {
                            lastAvailabilityError = e
                            break // closed to this key: next candidate
                        }
                        else -> throw e
                    }
                }
            }
        }
        throw lastAvailabilityError ?: GeminiException(
            Kind.MODEL_UNAVAILABLE,
            "لا نموذج متاح حاليًا لهذا المفتاح — حاول لاحقًا."
        )
    }

    /**
     * GET /v1beta/models with the owner's key: validates the KEY
     * without invoking (or billing) any model, and returns the model
     * names this key may call («models/» prefix stripped). Throws
     * [GeminiException] — INVALID_KEY on 400/401/403 — otherwise.
     * Deliberately does NOT fire [onRequest]-style counting: listing
     * the catalogue consumes no generation quota.
     */
    private suspend fun fetchModelCatalogue(apiKey: String): List<String> =
        withContext(Dispatchers.IO) {
            val conn = (URL(MODELS_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("x-goog-api-key", apiKey)
            }
            try {
                val code = try {
                    conn.responseCode
                } catch (e: IOException) {
                    throw GeminiException(
                        Kind.NETWORK,
                        "تعذّر الاتصال بخوادم Google — تحقق من الإنترنت وحاول مجددًا"
                    )
                }
                val text = readBody(conn)
                if (code !in 200..299) throw mapHttpError(code, text, "")
                val models = runCatching { JSONObject(text).optJSONArray("models") }
                    .getOrNull() ?: return@withContext emptyList()
                val names = ArrayList<String>()
                for (i in 0 until models.length()) {
                    val name = models.optJSONObject(i)?.optString("name").orEmpty()
                        .removePrefix("models/")
                    if (name.isNotBlank()) names.add(name)
                }
                names
            } finally {
                conn.disconnect()
            }
        }

    /**
     * The Settings «اختبار الاتصال» proof (1.4-dev.2): FIRST the
     * catalogue call validates the key itself (model-agnostic), THEN
     * a real minimal generateContent probe runs on the selected model
     * with the fallback chain. The two verdicts stay SEPARATE in the
     * messages: a bad key is reported as a bad key even if every model
     * would also fail, and a good key with no reachable model is
     * reported as a model problem — naming catalogue models this key
     * CAN call. Returns the probe reply + the serving model.
     */
    suspend fun testConnection(
        apiKey: String,
        model: String,
        onRequest: suspend () -> Unit = {}
    ): TestOutcome {
        // Step 1: key validation (throws INVALID_KEY / NETWORK / HTTP).
        val catalogue = fetchModelCatalogue(apiKey)
        // Step 2: the probe, with fallback across available models.
        val body = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", "قل: جاهز")))
            ))
            put("generationConfig", JSONObject().put("maxOutputTokens", 32))
        }
        try {
            val (root, servedModel) = postWithFallback(apiKey, model, body, onRequest)
            return TestOutcome(extractText(root).ifBlank { "جاهز" }, servedModel)
        } catch (e: GeminiException) {
            if (e.kind == Kind.MODEL_UNAVAILABLE || e.kind == Kind.UNAVAILABLE) {
                // The key is PROVEN valid (step 1 passed) — say exactly
                // that, and offer real alternatives from the catalogue.
                val flashModels = catalogue.filter { it.contains("flash", ignoreCase = true) }
                val suggestions = (flashModels.ifEmpty { catalogue }).take(3)
                val hint = if (suggestions.isNotEmpty()) {
                    " النماذج المتاحة لمفتاحك تشمل: ${suggestions.joinToString("، ")} — " +
                        "ضع أحدها في «متقدم: اسم النموذج»."
                } else {
                    ""
                }
                throw GeminiException(
                    e.kind,
                    "المفتاح صالح ✓ لكن النماذج التي جرّبناها غير متاحة له الآن " +
                        "(مغلقة أمام مفتاحك أو مشغولة جدًا).$hint"
                )
            }
            throw e
        }
    }

    /** Concatenated text parts of the first candidate ("" when none). */
    private fun extractText(root: JSONObject): String {
        val parts = root.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts") ?: return ""
        val out = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.has("text")) {
                if (out.isNotEmpty()) out.append('\n')
                out.append(part.optString("text"))
            }
        }
        return out.toString().trim()
    }

    /**
     * Runs one user command through the function-calling loop:
     * the model may call read tools (executed locally by [toolExecutor],
     * whose JSON result is fed back verbatim) up to [MAX_STEPS] rounds,
     * then must answer in text. A WRITE-tool call (any name in
     * [writeTools]) is NEVER executed here — the loop stops and returns
     * [Outcome.PendingAction] for the confirmation card. [history] is
     * the prior chat (oldest first, user/model turns); [userText] is
     * the new command. (1.4-dev.2: after a fallback round, the rest of
     * the conversation sticks to the serving model instead of
     * re-probing the unavailable one every round.)
     */
    suspend fun runConversation(
        apiKey: String,
        model: String,
        systemInstruction: String,
        history: List<Turn>,
        userText: String,
        tools: JSONArray,
        writeTools: Set<String> = emptySet(),
        onRequest: suspend () -> Unit = {},
        toolExecutor: suspend (name: String, args: JSONObject) -> JSONObject
    ): Outcome {
        val contents = JSONArray()
        for (turn in history) {
            contents.put(
                JSONObject()
                    .put("role", turn.role)
                    .put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
            )
        }
        contents.put(
            JSONObject()
                .put("role", Turn.ROLE_USER)
                .put("parts", JSONArray().put(JSONObject().put("text", userText)))
        )
        return loop(apiKey, model, systemInstruction, contents, tools, writeTools, onRequest, toolExecutor)
    }

    /**
     * Resumes a conversation paused at [Outcome.PendingAction] once the
     * owner decided on the confirmation card: appends ONE user turn
     * carrying the pending round's deferred read responses, the decision
     * [response] for [pending]'s tool (success figures, {cancelled:true},
     * {user_wants_to_modify:true} or an {error}) and a «one action at a
     * time» note for any extra write calls — then continues the same
     * loop (further read calls fine; another write proposal returns
     * another [Outcome.PendingAction]).
     */
    suspend fun continueWithFunctionResponse(
        apiKey: String,
        model: String,
        systemInstruction: String,
        pending: Outcome.PendingAction,
        response: JSONObject,
        tools: JSONArray,
        writeTools: Set<String> = emptySet(),
        onRequest: suspend () -> Unit = {},
        toolExecutor: suspend (name: String, args: JSONObject) -> JSONObject
    ): Outcome {
        val parts = JSONArray()
        for (i in 0 until pending.deferredResponses.length()) {
            parts.put(pending.deferredResponses.get(i))
        }
        parts.put(
            JSONObject().put(
                "functionResponse",
                JSONObject().put("name", pending.toolName).put("response", response)
            )
        )
        for (extra in pending.extraWriteCalls) {
            parts.put(
                JSONObject().put(
                    "functionResponse",
                    JSONObject().put("name", extra).put(
                        "response",
                        JSONObject()
                            .put("deferred", true)
                            .put(
                                "note",
                                "يُقترح إجراء واحد فقط في كل مرة — أعد اقتراح هذا الإجراء " +
                                    "بعد حسم الإجراء الحالي إن كان ما زال مطلوبًا."
                            )
                    )
                )
            )
        }
        pending.contents.put(JSONObject().put("role", Turn.ROLE_USER).put("parts", parts))
        return loop(
            apiKey, pending.servedModel.ifBlank { model }, systemInstruction,
            pending.contents, tools, writeTools, onRequest, toolExecutor
        )
    }

    /** The shared round loop behind [runConversation] and [continueWithFunctionResponse]. */
    private suspend fun loop(
        apiKey: String,
        model: String,
        systemInstruction: String,
        contents: JSONArray,
        tools: JSONArray,
        writeTools: Set<String>,
        onRequest: suspend () -> Unit,
        toolExecutor: suspend (name: String, args: JSONObject) -> JSONObject
    ): Outcome {
        var activeModel = model
        var step = 0
        while (true) {
            step++
            val body = JSONObject().apply {
                put("systemInstruction", JSONObject().put(
                    "parts", JSONArray().put(JSONObject().put("text", systemInstruction))
                ))
                put("contents", contents)
                put("tools", JSONArray().put(JSONObject().put("functionDeclarations", tools)))
            }
            val (root, servedModel) = postWithFallback(apiKey, activeModel, body, onRequest)
            activeModel = servedModel
            val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
                ?: throw GeminiException(Kind.BAD_RESPONSE, "ردّ فارغ من Gemini — حاول مجددًا")
            val content = candidate.optJSONObject("content")
                ?: throw GeminiException(Kind.BAD_RESPONSE, "ردّ غير مكتمل من Gemini — حاول مجددًا")
            val parts = content.optJSONArray("parts") ?: JSONArray()

            // Collect this round's function calls (if any).
            val calls = ArrayList<Pair<String, JSONObject>>()
            for (i in 0 until parts.length()) {
                val call = parts.optJSONObject(i)?.optJSONObject("functionCall") ?: continue
                val name = call.optString("name")
                if (name.isNotBlank()) calls.add(name to (call.optJSONObject("args") ?: JSONObject()))
            }

            if (calls.isEmpty()) {
                val text = extractText(root)
                if (text.isBlank()) {
                    throw GeminiException(Kind.BAD_RESPONSE, "لم يصل نصّ في ردّ Gemini — حاول مجددًا")
                }
                return Outcome.TextReply(text, activeModel)
            }

            val writeCall = calls.firstOrNull { it.first in writeTools }
            if (writeCall != null) {
                // A proposal is not an execution: surface it even at the
                // step cap (the resume gets its own fresh round budget).
                // Read calls from the same round are executed NOW and
                // their responses ride along as deferred parts.
                contents.put(content)
                val deferred = JSONArray()
                for ((name, args) in calls) {
                    if (name == writeCall.first || name in writeTools) continue
                    val result = runCatching { toolExecutor(name, args) }.getOrElse { e ->
                        JSONObject()
                            .put("error", e.message ?: "فشل تنفيذ الأداة")
                            .put("tool", name)
                    }
                    deferred.put(
                        JSONObject().put(
                            "functionResponse",
                            JSONObject().put("name", name).put("response", result)
                        )
                    )
                }
                return Outcome.PendingAction(
                    toolName = writeCall.first,
                    args = writeCall.second,
                    contents = contents,
                    deferredResponses = deferred,
                    extraWriteCalls = calls
                        .filter { it.first in writeTools && it.first != writeCall.first }
                        .map { it.first },
                    servedModel = activeModel
                )
            }
            if (step >= MAX_STEPS) {
                throw GeminiException(
                    Kind.BAD_RESPONSE,
                    "الأمر احتاج خطوات أكثر من المسموح — قسّمه إلى سؤالين أبسط وحاول مجددًا"
                )
            }

            // Echo the model's function-call turn back, then answer every
            // call with a functionResponse part (role "user", the shape
            // the Gemini API expects from clients).
            contents.put(content)
            val responseParts = JSONArray()
            for ((name, args) in calls) {
                val result = runCatching { toolExecutor(name, args) }.getOrElse { e ->
                    JSONObject()
                        .put("error", e.message ?: "فشل تنفيذ الأداة")
                        .put("tool", name)
                }
                responseParts.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject().put("name", name).put("response", result)
                    )
                )
            }
            contents.put(JSONObject().put("role", Turn.ROLE_USER).put("parts", responseParts))
        }
    }
}
