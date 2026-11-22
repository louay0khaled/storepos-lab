package com.louay.storepos.ui.cloud

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.data.cloud.CloudBackupManager
import com.louay.storepos.data.cloud.CloudCopy
import com.louay.storepos.data.cloud.CloudCrypto
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.AppDialogKind
import com.louay.storepos.ui.designsystem.GradientButton
import com.louay.storepos.ui.designsystem.PremiumCard
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Translates a raw failure into one human line the owner can act on
 * (1.5 wave B). Raw exception text never reaches the screen — a
 * download failure is a network/token problem, an import failure is a
 * bad-or-mismatched backup file, and the message says exactly that.
 */
private fun friendlyRestoreError(error: Throwable): String {
    val message = error.message.orEmpty()
    return when {
        message.contains("UnknownHost", ignoreCase = true) ||
            message.contains("Unable to resolve host", ignoreCase = true) ||
            message.contains("Network is unreachable", ignoreCase = true) ->
            "لا يوجد اتصال بالإنترنت الآن — تحقق من الشبكة ثم أعد المحاولة"
        message.contains("SocketTimeout", ignoreCase = true) ||
            message.contains("timeout", ignoreCase = true) ||
            message.contains("timed out", ignoreCase = true) ||
            message.contains("انتهت مدة الانتظار", ignoreCase = true) ->
            "انتهت مهلة الانتظار دون وصول الملف — أعد توجيه النسخة إلى البوت ثم أعد المحاولة"
        message.contains("401", ignoreCase = true) ||
            message.contains("Unauthorized", ignoreCase = true) ->
            "تعذّر الوصول إلى البوت — أعد ربط تيليجرام من الإعدادات ثم أعد المحاولة"
        else -> "تعذّر جلب النسخة — تحقق من الشبكة والربط ثم أعد المحاولة"
    }
}

/**
 * Restore from Telegram (v1.3-dev.5). Two entry paths, one restore core:
 * — copies this device uploaded are tracked (message ids in the
 *   preferences) and listed directly;
 * — on a NEW phone nothing is tracked (bots cannot browse old chat
 *   history), so the owner forwards the newest backup file to his own
 *   bot and the app receives it live.
 * Either way the bytes land in the same pipeline: try the device-stored
 * key when the file's embedded salt is this device's (the common
 * same-phone case — no password friction), otherwise ask for the cloud
 * password; decrypt; then the EXISTING parse-first import with the same
 * explicit warning the manual restore shows. Nothing is ever written
 * silently over the shop's data.
 */
@Composable
fun CloudRestoreDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onRestored: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            CloudRestoreContent(container = container, onDismiss = onDismiss, onRestored = onRestored)
        }
    }
}

@Composable
private fun CloudRestoreContent(
    container: AppContainer,
    onDismiss: () -> Unit,
    onRestored: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val settings = container.settingsRepository
    val manager = container.cloudBackupManager

    val copiesEncoded by settings.cloudCopies.collectAsStateWithLifecycle(initialValue = "")
    val botToken by settings.cloudBotToken.collectAsStateWithLifecycle(initialValue = "")
    val copies = CloudBackupManager.parseCopies(copiesEncoded)

    var busy by remember { mutableStateOf(false) }
    var waitJob by remember { mutableStateOf<Job?>(null) }
    var waitGen by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingJson by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var showConfirm by remember { mutableStateOf(false) }

    /** Tries the device key (same-salt files); falls back to asking for the password. */
    fun prepareJson(bytes: ByteArray) {
        scope.launch {
            val storedSalt = settings.cloudKeySalt.first()
            val storedKey = settings.cloudKeyB64.first()
            val decrypted = if (
                storedSalt.isNotBlank() && storedKey.isNotBlank() &&
                runCatching { CloudCrypto.embeddedSaltB64(bytes) }.getOrNull() == storedSalt
            ) {
                runCatching {
                    CloudCrypto.decrypt(bytes, CloudCrypto.keyFromB64(storedKey))
                }.getOrNull()
            } else {
                null
            }
            busy = false
            if (decrypted != null) {
                pendingJson = decrypted.toString(Charsets.UTF_8)
                pendingBytes = null
                showConfirm = true
            } else {
                pendingBytes = bytes
                password = ""
                passwordError = null
                status = null
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "إغلاق")
            }
            Text(
                "استعادة من تيليجرام",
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
            if (botToken.isBlank()) {
                Text(
                    "اربط بوت تيليجرام أولاً من «ربط تيليجرام».",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                if (copies.isNotEmpty()) {
                    PremiumCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(Spacing.lg),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            SectionHeader("النسخ السحابية")
                            copies.asReversed().forEach { copy ->
                                CopyRow(copy = copy, enabled = !busy) {
                                    busy = true
                                    status = null
                                    scope.launch {
                                        runCatching { manager.downloadCopy(copy) }
                                            .onSuccess { prepareJson(it) }
                                            .onFailure {
                                                busy = false
                                                status = friendlyRestoreError(it)
                                            }
                                    }
                                }
                            }
                        }
                    }
                }

                PremiumCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(Spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        SectionHeader("استعادة على هاتف جديد")
                        Text("1 — افتح محادثة بوتك في تيليجرام.", style = MaterialTheme.typography.bodyMedium)
                        Text("2 — أعد توجيه أحدث ملف نسخة (‎.spcb) إلى البوت نفسه.", style = MaterialTheme.typography.bodyMedium)
                        Text("3 — ارجع هنا واضغط «بانتظار الملف».", style = MaterialTheme.typography.bodyMedium)
                        if (busy) {
                            Text(
                                "ينتظر وصول الملف حتى 60 ثانية ثم يتوقف تلقائيًا — يمكنك الإلغاء والمحاولة لاحقًا",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        GradientButton(
                            text = if (busy) "جارٍ الانتظار…" else "بانتظار الملف",
                            onClick = {
                                if (!busy) {
                                    busy = true
                                    status = null
                                    val gen = waitGen
                                    waitJob = scope.launch {
                                        runCatching { manager.awaitForwardedBackup() }
                                            .onSuccess {
                                                if (gen == waitGen) prepareJson(it)
                                            }
                                            .onFailure {
                                                if (gen != waitGen) return@onFailure
                                                busy = false
                                                status = friendlyRestoreError(it)
                                            }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (busy) {
                            TextButton(
                                onClick = {
                                    // As in the link wizard, the late
                                    // result is discarded by the
                                    // generation guard — the owner
                                    // regains the screen immediately.
                                    waitGen++
                                    waitJob?.cancel()
                                    waitJob = null
                                    busy = false
                                    status = "أُلغي الانتظار — أعد توجيه الملف ثم أعد المحاولة متى شئت"
                                },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) { Text("إلغاء الانتظار") }
                        }
                    }
                }
            }

            status?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(Spacing.lg))
        }
    }

    // Password step (files whose salt is not this device's).
    if (pendingBytes != null) {
        AppDialog(
            onDismissRequest = { pendingBytes = null },
            title = "كلمة مرور النسخ",
            confirmText = "فك التشفير",
            onConfirm = {
                val bytes = pendingBytes
                if (bytes != null) {
                runCatching { CloudCrypto.decryptWithPassword(bytes, password) }
                    .onSuccess { plain ->
                        pendingJson = plain.toString(Charsets.UTF_8)
                        pendingBytes = null
                        showConfirm = true
                    }
                    .onFailure { passwordError = "كلمة المرور غير صحيحة" }
                }
            },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; passwordError = null },
                        label = { Text("كلمة المرور") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    passwordError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        )
    }

    // The same explicit warning the manual file restore shows.
    if (showConfirm && pendingJson != null) {
        AppDialog(
            onDismissRequest = { showConfirm = false; pendingJson = null },
            title = "استيراد نسخة احتياطية",
            message = "سيتم حذف جميع البيانات الحالية (المنتجات والزبائن والفواتير) واستبدالها بمحتوى النسخة المختارة. وسيتم اعتماد اسم المحل ورقم الهاتف وإعدادات النسخة الاحتياطية كهوية جديدة للتطبيق. هل أنت متأكد؟",
            confirmText = "نعم، استيراد وحذف الحالي",
            onConfirm = {
                val json = pendingJson
                if (json != null) {
                    showConfirm = false
                    busy = true
                    scope.launch {
                        runCatching { manager.restoreJson(json) }
                            .onSuccess {
                                container.dataChangeBus.ping()
                                onRestored()
                            }
                            .onFailure {
                                status = "تعذّر استيراد النسخة — تأكد أن الملف نسخة صالحة من متجري POS ثم أعد المحاولة"
                            }
                        pendingJson = null
                        busy = false
                    }
                }
            },
            kind = AppDialogKind.Danger
        )
    }
}

@Composable
private fun CopyRow(copy: CloudCopy, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                Numbers.formatDateTime(copy.atMs),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "${Numbers.int((copy.sizeBytes / 1024).toInt())} KB",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            "استعادة",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
