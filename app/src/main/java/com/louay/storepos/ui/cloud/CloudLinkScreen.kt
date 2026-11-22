package com.louay.storepos.ui.cloud

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.data.cloud.CloudCrypto
import com.louay.storepos.data.cloud.TelegramClient
import com.louay.storepos.ui.designsystem.GradientButton
import com.louay.storepos.ui.designsystem.PremiumCard
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Translates a raw network failure into one human line the owner can act
 * on (1.5 wave B). The raw exception text — hostnames, status codes,
 * stack fragments — never reaches the screen.
 */
private fun friendlyCloudError(error: Throwable): String {
    val message = error.message.orEmpty()
    return when {
        message.contains("401", ignoreCase = true) ||
            message.contains("Unauthorized", ignoreCase = true) ||
            message.contains("unauthorized", ignoreCase = true) ->
            "التوكن مرفوض من تيليجرام — تأكد أنك نسخت التوكن كاملًا من رسالة BotFather ثم أعد المحاولة"
        message.contains("UnknownHost", ignoreCase = true) ||
            message.contains("Unable to resolve host", ignoreCase = true) ||
            message.contains("No route to host", ignoreCase = true) ||
            message.contains("Network is unreachable", ignoreCase = true) ->
            "لا يوجد اتصال بالإنترنت الآن — تحقق من الشبكة ثم أعد المحاولة"
        message.contains("SocketTimeout", ignoreCase = true) ||
            message.contains("timeout", ignoreCase = true) ||
            message.contains("timed out", ignoreCase = true) ->
            "انتهت مهلة الاتصال — الشبكة بطيئة الآن، أعد المحاولة"
        else -> "تعذّر الاتصال بتيليجرام — أعد المحاولة، وإن تكرر الأمر تحقق من التوكن والشبكة"
    }
}

/**
 * Telegram linking wizard (v1.3-dev.5, owner architecture د — a personal
 * bot per shop owner). Built for a NON-EXPERT owner: four numbered steps
 * with one action each and LIVE verification at every step (the token is
 * checked against Telegram before it is saved; the chat binding is only
 * accepted when his own account actually messages the bot; the password
 * step ends with the first upload). State lives in the preferences, so
 * the wizard can be closed and resumed at any step.
 */
@Composable
fun CloudLinkDialog(container: AppContainer, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            CloudLinkContent(container = container, onDismiss = onDismiss)
        }
    }
}

@Composable
private fun CloudLinkContent(container: AppContainer, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = container.settingsRepository

    val botToken by settings.cloudBotToken.collectAsStateWithLifecycle(initialValue = "")
    val botUsername by settings.cloudBotUsername.collectAsStateWithLifecycle(initialValue = "")
    val botName by settings.cloudBotName.collectAsStateWithLifecycle(initialValue = "")
    val chatId by settings.cloudChatId.collectAsStateWithLifecycle(initialValue = 0L)
    val ownerName by settings.cloudOwnerName.collectAsStateWithLifecycle(initialValue = "")
    val keyB64 by settings.cloudKeyB64.collectAsStateWithLifecycle(initialValue = "")

    var tokenInput by remember(botToken) { mutableStateOf(botToken) }
    var tokenBusy by remember { mutableStateOf(false) }
    var tokenError by remember { mutableStateOf<String?>(null) }
    var tokenJob by remember { mutableStateOf<Job?>(null) }
    var tokenGen by remember { mutableStateOf(0) }
    var bindBusy by remember { mutableStateOf(false) }
    var bindError by remember { mutableStateOf<String?>(null) }
    var bindJob by remember { mutableStateOf<Job?>(null) }
    var bindGen by remember { mutableStateOf(0) }
    var password by remember { mutableStateOf("") }
    var passwordConfirm by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var passwordSaved by remember { mutableStateOf(false) }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    // Step completion (1.5 wave B): a step is done only when its result
    // is actually stored — a created bot counts once its token verified,
    // the chat counts once bound, the password counts once saved.
    val step1Done = botUsername.isNotBlank()
    val step2Done = botUsername.isNotBlank()
    val step3Done = chatId != 0L
    val step4Done = keyB64.isNotBlank() || passwordSaved
    val doneCount = listOf(step1Done, step2Done, step3Done, step4Done).count { it }
    fun stepTitle(number: Int, label: String, done: Boolean) =
        "$number — $label" + if (done) " ✓" else ""

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "إغلاق")
            }
            Text(
                "ربط تيليجرام",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                "اكتمل $doneCount من 4 خطوات" +
                    if (doneCount == 4) " — الربط جاهز ✓" else " — أكمل الخطوات بالترتيب",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            // ---- Step 1: create the bot ----
            PremiumCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    SectionHeader(stepTitle(1, "إنشاء بوت", step1Done))
                    Text("افتح BotFather في تيليجرام وأرسل الأمر /newbot", style = MaterialTheme.typography.bodyMedium)
                    Text("اختر اسمًا للبوت، ثم اسم مستخدم ينتهي بـ bot", style = MaterialTheme.typography.bodyMedium)
                    Text("انسخ رمز التوكن الذي يصلك في الرسالة الأخيرة", style = MaterialTheme.typography.bodyMedium)
                    GradientButton(
                        text = "فتح BotFather",
                        onClick = { openUrl("https://t.me/BotFather") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // ---- Step 2: the token ----
            PremiumCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    SectionHeader(stepTitle(2, "توكن البوت", step2Done))
                    OutlinedTextField(
                        value = tokenInput,
                        // A token never contains whitespace — strip it so
                        // a copy-paste with a stray space cannot fail.
                        onValueChange = { tokenInput = it.filterNot { c -> c.isWhitespace() }; tokenError = null },
                        label = { Text("توكن البوت") },
                        placeholder = { Text("123456789:AAE…") },
                        supportingText = {
                            Text("شكله: أرقام، ثم نقطتان، ثم حروف وأرقام طويلة — انسخه كاملًا من رسالة BotFather دون فراغات")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (botUsername.isNotBlank()) {
                        Text(
                            "البوت المرتبط: $botName (@$botUsername)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    tokenError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    GradientButton(
                        text = if (tokenBusy) "جارٍ التحقق…" else "تحقق وحفظ",
                        onClick = {
                            val token = tokenInput.trim()
                            if (token.isNotBlank() && !tokenBusy) {
                            tokenBusy = true
                            val gen = tokenGen
                            tokenJob = scope.launch {
                                runCatching { TelegramClient(token).getMe() }
                                    .onSuccess { info ->
                                        if (gen != tokenGen) return@onSuccess
                                        if (info.username.isBlank()) {
                                            tokenError = "توكن غير صالح — تأكد أنك نسخت التوكن كاملًا من رسالة BotFather"
                                        } else {
                                            // A different bot invalidates the old chat binding.
                                            if (token != settings.cloudBotToken.first()) {
                                                settings.clearCloudLink()
                                                settings.setCloudUpdatesOffset(0L)
                                            }
                                            settings.setCloudBot(token, info.username, info.firstName)
                                            tokenError = null
                                        }
                                    }
                                    .onFailure {
                                        if (gen != tokenGen) return@onFailure
                                        tokenError = friendlyCloudError(it)
                                    }
                                if (gen == tokenGen) tokenBusy = false
                            }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (tokenBusy) {
                        TextButton(
                            onClick = {
                                // The in-flight poll may run to its own
                                // timeout, but its result is discarded
                                // (generation guard above) — the owner
                                // regains the screen immediately.
                                tokenGen++
                                tokenJob?.cancel()
                                tokenJob = null
                                tokenBusy = false
                                tokenError = "أُلغي التحقق — يمكنك المحاولة مجددًا"
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) { Text("إلغاء التحقق") }
                    }
                }
            }

            // ---- Step 3: bind the owner's chat ----
            PremiumCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    SectionHeader(stepTitle(3, "ربط حسابك", step3Done))
                    if (chatId != 0L) {
                        Text(
                            "مربوط: $ownerName",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Text("افتح بوتك واضغط Start في المحادثة، ثم ارجع واضغط تحقق.", style = MaterialTheme.typography.bodyMedium)
                    }
                    bindError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    GradientButton(
                        text = "فتح البوت",
                        onClick = {
                            if (botUsername.isNotBlank()) openUrl("https://t.me/$botUsername")
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            val token = botToken
                            if (token.isBlank() || bindBusy) {
                                bindError = "احفظ توكن البوت أولاً"
                            } else {
                            bindBusy = true
                            bindError = null
                            val gen = bindGen
                            bindJob = scope.launch {
                                runCatching {
                                    val client = TelegramClient(token)
                                    var offset = settings.cloudUpdatesOffset.first()
                                    var bound: Triple<Long, String, Long>? = null
                                    var attempts = 0
                                    while (bound == null && attempts < 6) {
                                        val updates = client.getUpdates(offset, timeoutSec = 10)
                                        bound = client.findPrivateChat(updates)
                                        if (bound != null) {
                                            offset = bound.third
                                        } else {
                                            for (update in updates) {
                                                val id = update.optLong("update_id", 0L)
                                                if (id >= offset) offset = id + 1
                                            }
                                        }
                                        attempts++
                                    }
                                    bound
                                }.onSuccess { bound ->
                                    if (gen != bindGen) return@onSuccess
                                    if (bound != null && bound.first != 0L) {
                                        settings.setCloudChat(bound.first, bound.second)
                                        settings.setCloudUpdatesOffset(bound.third)
                                        bindError = null
                                    } else {
                                        bindError = "لم تصل رسالة بعد — افتح البوت واضغط Start ثم أعد المحاولة"
                                    }
                                }.onFailure {
                                    if (gen != bindGen) return@onFailure
                                    bindError = friendlyCloudError(it)
                                }
                                if (gen == bindGen) bindBusy = false
                            }
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(if (bindBusy) "جارٍ التحقق…" else "تحقق من الربط", fontWeight = FontWeight.Bold)
                    }
                    if (bindBusy) {
                        Text(
                            "ينتظر وصول رسالتك حتى دقيقة تقريبًا — يمكنك الإلغاء والمحاولة لاحقًا",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                bindGen++
                                bindJob?.cancel()
                                bindJob = null
                                bindBusy = false
                                bindError = "أُلغي الانتظار — افتح البوت واضغط Start ثم أعد المحاولة متى شئت"
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) { Text("إلغاء الانتظار") }
                    }
                }
            }

            // ---- Step 4: the backup password ----
            PremiumCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    SectionHeader(stepTitle(4, "كلمة مرور النسخ", step4Done))
                    Text(
                        "نسيان كلمة المرور يعني تعذّر استعادة النسخ السحابية نهائيًا.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                    if (keyB64.isNotBlank() && !passwordSaved) {
                        Text("كلمة المرور مضبوطة. إدخال كلمة جديدة يستبدلها.", style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; passwordError = null },
                        label = { Text("كلمة المرور") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passwordConfirm,
                        onValueChange = { passwordConfirm = it; passwordError = null },
                        label = { Text("تأكيد كلمة المرور") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    passwordError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (passwordSaved) {
                        Text(
                            "تم ضبط كلمة المرور — بدأت أول نسخة سحابية.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    GradientButton(
                        text = "حفظ وبدء النسخ",
                        onClick = {
                            when {
                                password.length < 4 -> passwordError = "كلمة المرور قصيرة"
                                password != passwordConfirm -> passwordError = "كلمتا المرور غير متطابقتين"
                                else -> scope.launch {
                                    val salt = CloudCrypto.newSaltB64()
                                    val key = CloudCrypto.deriveKey(password, salt)
                                    settings.setCloudKey(salt, CloudCrypto.keyToB64(key))
                                    // Completing the wizard IS the opt-in.
                                    settings.setCloudEnabled(true)
                                    password = ""
                                    passwordConfirm = ""
                                    passwordSaved = true
                                    container.cloudBackupManager.backupNow()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(Spacing.lg))
        }
    }
}
