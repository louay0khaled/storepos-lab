package com.louay.storepos.ui.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.ai.UiAction
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.SecondaryButton
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.theme.contentMaxWidth
import com.louay.storepos.ui.theme.rememberSizeClass

/** Suggestion chips shown above the input (spec §8 W1.5). */
private val SUGGESTIONS = listOf(
    "شو ناقص عندي اليوم؟",
    "مين عليه أكتر دين؟",
    "مبيعات اليوم",
    "شو آخر فواتير؟",
    "قديش سعر الدولار اليوم؟"
)

/** Tappable examples inside the welcome card (1.5 A2). */
private val WELCOME_EXAMPLES = listOf(
    "شو ناقص عندي اليوم؟",
    "مين عليه أكتر دين؟",
    "شو قيمة مخزوني؟",
    "اطبع آخر فاتورة"
)

/**
 * AI assistant chat (Wave 1): Warm Artisan bubbles over the app
 * background, a centered max-width column on tablets (Phase 2 rules),
 * session-only state in [AssistantViewModel]. When the assistant is
 * off or has no key yet, the screen explains and routes to Settings —
 * it never dead-ends.
 */
@Composable
fun AssistantScreen(
    container: AppContainer,
    onOpenSettings: () -> Unit
) {
    val viewModel: AssistantViewModel = viewModel(factory = viewModelFactory {
        initializer {
            AssistantViewModel(
                container.geminiClient,
                container.aiReadTools,
                container.aiWriteTools,
                container.settingsRepository
            )
        }
    })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Wave 2 presentation intents: a confirmed print prepared its PDF /
    // WhatsApp target in the executor, but only a screen can launch the
    // share sheet / WhatsApp — the same intents InvoiceScreen fires.
    LaunchedEffect(viewModel) {
        viewModel.uiEvents.collect { action ->
            when (action) {
                is UiAction.SharePdf -> runCatching {
                    val intent = container.pdfGenerator.shareIntent(action.file)
                    context.startActivity(Intent.createChooser(intent, "مشاركة الفاتورة"))
                }.onFailure {
                    Toast.makeText(context, "تعذر فتح المشاركة", Toast.LENGTH_SHORT).show()
                }
                is UiAction.OpenWhatsApp -> runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, action.uri))
                }.onFailure {
                    Toast.makeText(context, "تعذر فتح واتساب", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    val sizeClass = rememberSizeClass()
    val maxWidth = contentMaxWidth(sizeClass)

    // Wave-4 audit log (spec §5): an in-screen sub-view of THIS
    // destination, not a new route — the chat ViewModel (and its
    // session-only conversation) belongs to this composition, so
    // opening the log and coming back loses nothing, and AppNav keeps
    // its exact AssistantScreen wiring. System back closes the log
    // first, like the log's own back arrow.
    var showActions by remember { mutableStateOf(false) }
    BackHandler(enabled = showActions) { showActions = false }
    if (showActions) {
        AiActionsScreen(
            dao = container.database.aiActionDao(),
            onBack = { showActions = false }
        )
        return
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = maxWidth)
                .imePadding()
        ) {
            // Header strip: identity + today's usage + clear action.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.screen, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.size(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "المساعد الذكي",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    // 1.5 A2: friendly status only — the raw model ID
                    // never reaches the owner (it lives in Settings'
                    // advanced section, where it belongs).
                    Text(
                        "طلبات اليوم: ${state.requestsToday}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    // 1.4-dev.2: shown ONLY when the fallback chain
                    // served the last answer (selected model closed to
                    // this key or too busy) — never on a healthy reply.
                    // 1.5 A2: the notice speaks plain Arabic; which model
                    // answered is a Settings detail, not a header line.
                    val served = state.servedModel
                    if (served != null && served != state.model) {
                        Text(
                            "أجاب هذه المرة نموذج بديل",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }
                if (state.messages.isNotEmpty()) {
                    IconButton(onClick = { viewModel.clearChat() }) {
                        Icon(
                            Icons.Filled.DeleteSweep,
                            contentDescription = "مسح المحادثة",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                // Wave-4 audit log entry: always visible (past actions
                // exist independently of the assistant's gate state),
                // in the header's own icon-button pattern.
                IconButton(onClick = { showActions = true }) {
                    Icon(
                        Icons.Filled.History,
                        contentDescription = "سجل إجراءات المساعد",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "إعدادات المساعد",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when {
                !state.enabled -> AssistantGate(
                    title = "المساعد الذكي غير مفعّل",
                    body = "فعّله من الإعدادات وألصق مفتاح Gemini الخاص بك (تُنشئه مجانًا من " +
                        "Google AI Studio) ليبدأ المساعد بالإجابة عن أسئلة محلك: المخزون، " +
                        "الديون، المبيعات والفواتير.",
                    actionLabel = "فتح إعدادات المساعد",
                    onAction = onOpenSettings
                )
                !state.hasKey -> AssistantGate(
                    title = "بقي خطوة واحدة: مفتاح Gemini",
                    body = "المساعد يعمل بمفتاحك الشخصي من Google AI Studio — مجاني وبدون أي " +
                        "بطاقة بنكية. في الإعدادات ستجد شرحًا مصوّرًا خطوة بخطوة لإنشائه.",
                    actionLabel = "إعداد المفتاح الآن",
                    onAction = onOpenSettings
                )
                else -> ChatBody(
                    state = state,
                    onSend = { viewModel.send(it) },
                    onConfirmCard = { viewModel.confirmCard() },
                    onModifyCard = { viewModel.modifyCard() },
                    onCancelCard = { viewModel.cancelCard() },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** Off / no-key explanatory card with a route into Settings. */
@Composable
private fun AssistantGate(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Spacing.screen),
        verticalArrangement = Arrangement.Center
    ) {
        WarmCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            PrimaryButton(text = actionLabel, onClick = onAction)
        }
    }
}

@Composable
private fun ChatBody(
    state: AssistantUiState,
    onSend: (String) -> Unit,
    onConfirmCard: () -> Unit,
    onModifyCard: () -> Unit,
    onCancelCard: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val context = LocalContext.current

    // Wave C task 7 — voice input: the PLATFORM speech recognizer
    // (RecognizerIntent, no new dependency, no new API key; whatever
    // network the recognizer itself uses is its own). The recognized
    // text only FILLS [draft] for review/editing — it is never sent
    // on its own, so the confirmation-gated write-tool flow is
    // untouched: voice composes input, the owner's «إرسال» tap (and
    // later «نفّذ» on a card) still authorizes everything.
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotBlank()) {
                // Never clobber typed text: append after it so a
                // half-typed question survives a voice addition.
                draft = if (draft.isBlank()) spoken else "${draft.trimEnd()} $spoken"
            } else {
                Toast.makeText(
                    context,
                    "لم يتم التعرف على كلام واضح — حاول مجددًا بصوت أوضح",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        // RESULT_CANCELED = the owner dismissed the recognizer: silent
        // by design, no nagging toast for backing out.
    }
    fun launchRecognizer() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "تكلّم الآن…")
        }
        // No recognizer app on the device (no Google app / no voice
        // service): the launch throws — caught here into a human
        // message instead of a crash.
        runCatching { voiceLauncher.launch(intent) }.onFailure {
            Toast.makeText(
                context,
                "جهازك لا يدعم الإدخال الصوتي — لا يوجد تطبيق تعرّف على الكلام",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    // The recognizer records through the microphone, so the permission
    // is requested at the mic tap (same pattern as BarcodeScanner's
    // camera gate): a denial is explained in Arabic instead of
    // failing silently inside the recognizer.
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchRecognizer()
        } else {
            Toast.makeText(
                context,
                "الإدخال الصوتي يحتاج إذن الميكروفون — يمكنك منحه من إعدادات التطبيق ثم المحاولة مجددًا",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    fun startVoiceInput() {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            launchRecognizer()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Keep the newest bubble visible as the conversation grows.
    LaunchedEffect(state.messages.size, state.sending) {
        val count = state.messages.size + if (state.sending) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.messages.isEmpty()) {
                item(key = "ai_welcome") {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "أهلًا فيك يا معلّم 👋",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        // 1.5 A2: three short bullets instead of the
                        // old wall of text; the examples moved into
                        // tappable chips under them.
                        Text(
                            "• اسألني عن محلك: المخزون، الديون، المبيعات والفواتير.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "• أو اطلب تنفيذًا: بيع، تسديد دين، طباعة فاتورة، إضافة منتج، تسجيل شراء…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "• كل تنفيذ يعرض عليك بطاقة تأكيد بالأرقام الدقيقة قبل أن يحدث — لا شيء يُنفَّذ بلا ضغطتك على «نفّذ».",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(10.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(items = WELCOME_EXAMPLES, key = { "ai_ex_$it" }) { example ->
                                SuggestionChip(
                                    onClick = { if (!state.sending) onSend(example) },
                                    label = {
                                        Text(
                                            example,
                                            style = com.louay.storepos.ui.designsystem.ChipTextStyle,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier
                                        .height(com.louay.storepos.ui.designsystem.ChipTokens.Height)
                                        .widthIn(max = 260.dp),
                                    enabled = !state.sending
                                )
                            }
                        }
                    }
                }
            }
            itemsIndexed(
                items = state.messages,
                // Stable per-message ids (the ViewModel's counter): card
                // items mutate in place (PENDING → EXECUTED …) and must
                // keep their key across those state copies.
                key = { _, msg -> "ai_msg_${msg.id}" }
            ) { _, msg ->
                val card = msg.card
                if (card != null) {
                    ConfirmationCard(
                        card = card,
                        onConfirm = onConfirmCard,
                        onModify = onModifyCard,
                        onCancel = onCancelCard
                    )
                } else {
                    MessageBubble(msg)
                }
            }
            if (state.sending) {
                item(key = "ai_typing") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    "عم فكّر…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Suggestion chips (single line, horizontally scrollable).
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = Spacing.screen, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(items = SUGGESTIONS, key = { "ai_chip_$it" }) { suggestion ->
                SuggestionChip(
                    onClick = { if (!state.sending) onSend(suggestion) },
                    label = {
                        Text(
                            suggestion,
                            style = com.louay.storepos.ui.designsystem.ChipTextStyle,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .height(com.louay.storepos.ui.designsystem.ChipTokens.Height)
                        .widthIn(max = 260.dp),
                    enabled = !state.sending
                )
            }
        }

        // Input row: multiline field + send button, keyboard-safe.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(max = 120.dp),
                placeholder = { Text("اسأل عن محلك…") },
                shape = RoundedCornerShape(20.dp),
                maxLines = 4,
                enabled = !state.sending
            )
            Spacer(Modifier.size(8.dp))
            // Wave C task 7: mic fills the field above; sending still
            // needs the owner's explicit send tap.
            IconButton(
                onClick = { startVoiceInput() },
                enabled = !state.sending,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = "إدخال صوتي",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.size(8.dp))
            IconButton(
                onClick = {
                    val text = draft
                    draft = ""
                    onSend(text)
                },
                enabled = draft.isNotBlank() && !state.sending,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (draft.isNotBlank() && !state.sending) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "إرسال",
                    tint = if (draft.isNotBlank() && !state.sending) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/**
 * The Wave-2 confirmation card (spec §5): app-computed human lines
 * (what / to whom / items / totals / payment / effect) with the three
 * decisions — نفّذ / عدّل / إلغاء — while PENDING; afterwards it
 * collapses to its status line («✓ نُفّذت — فاتورة INV-0017 …»).
 */
@Composable
private fun ConfirmationCard(
    card: ChatCard,
    onConfirm: () -> Unit,
    onModify: () -> Unit,
    onCancel: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    WarmCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            card.content.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        for (line in card.content.lines) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    line.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    line.value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        val effect = card.content.effectLine
        if (effect != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                effect,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary
            )
        }
        Spacer(Modifier.height(10.dp))
        when (card.status) {
            CardStatus.PENDING -> Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrimaryButton(
                    text = "نفّذ",
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                )
                SecondaryButton(text = "عدّل", onClick = onModify)
                SecondaryButton(text = "إلغاء", onClick = onCancel)
            }
            CardStatus.EXECUTING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    "عم تُنفّذ…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            }
            else -> Text(
                card.statusLine ?: "",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = when (card.status) {
                    CardStatus.EXECUTED -> scheme.primary
                    CardStatus.FAILED -> scheme.error
                    else -> scheme.onSurfaceVariant
                }
            )
        }
    }
}

/**
 * Lightweight model-reply formatting (1.5 wave B): **bold** spans and
 * bullet lines only — no headings, links or code blocks, so a reply
 * can never render as a wall of raw markdown. Applied to assistant
 * replies only; the owner's own messages and error lines stay plain.
 */
private fun inlineBold(text: String): AnnotatedString = buildAnnotatedString {
    var bold = false
    var cursor = 0
    while (cursor < text.length) {
        val next = text.indexOf("**", cursor)
        if (next < 0) {
            withStyle(if (bold) SpanStyle(fontWeight = FontWeight.Bold) else SpanStyle()) {
                append(text.substring(cursor))
            }
            break
        }
        if (next > cursor) {
            withStyle(if (bold) SpanStyle(fontWeight = FontWeight.Bold) else SpanStyle()) {
                append(text.substring(cursor, next))
            }
        }
        bold = !bold
        cursor = next + 2
    }
}

/** One assistant reply rendered with the light formatting above. */
@Composable
private fun MarkdownText(text: String, color: androidx.compose.ui.graphics.Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (rawLine in text.lines()) {
            val line = rawLine.trimEnd()
            val bullet = when {
                line.startsWith("• ") -> line.removePrefix("• ")
                line.startsWith("- ") -> line.removePrefix("- ")
                line.startsWith("* ") -> line.removePrefix("* ")
                else -> null
            }
            if (bullet != null) {
                Row {
                    Text(
                        "• ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = color,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        inlineBold(bullet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = color
                    )
                }
            } else {
                Text(
                    inlineBold(line),
                    style = MaterialTheme.typography.bodyMedium,
                    color = color
                )
            }
        }
    }
}

/** One bubble: user right (primary), assistant left (surface), errors in red tint. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(message: ChatMessage) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val (bg, fg, arrangement) = when {
        message.isError -> Triple(
            scheme.errorContainer, scheme.onErrorContainer, Arrangement.Start
        )
        message.fromUser -> Triple(scheme.primary, scheme.onPrimary, Arrangement.End)
        else -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, Arrangement.Start)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = arrangement
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .widthIn(max = 520.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp, topEnd = 18.dp,
                        bottomStart = if (message.fromUser) 18.dp else 4.dp,
                        bottomEnd = if (message.fromUser) 4.dp else 18.dp
                    )
                )
                // Long-press copies the whole bubble (raw text, so a
                // pasted copy never carries half-parsed formatting).
                .combinedClickable(
                    onClick = {},
                    onLongClick = {
                        clipboard.setText(AnnotatedString(message.text))
                        Toast.makeText(context, "تم النسخ", Toast.LENGTH_SHORT).show()
                    }
                )
                .background(bg)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (!message.fromUser && !message.isError) {
                MarkdownText(message.text, fg)
            } else {
                Text(
                    message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg
                )
            }
        }
    }
}
