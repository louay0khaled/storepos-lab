package com.louay.storepos.ui.assistant

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.louay.storepos.AppContainer
import com.louay.storepos.data.ai.GeminiClient
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.PrimaryButton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The official free key-creation page (Google AI Studio). */
private const val AI_STUDIO_URL = "https://aistudio.google.com/"

/** The six owner-guide steps (guide file 2026-10-30, condensed verbatim). */
private val WIZARD_STEPS = listOf(
    "افتح Google AI Studio" to
        "اضغط الزر أسفل الشرح لفتح الموقع الرسمي، وسجّل الدخول بحساب Google الخاص بك " +
        "(نفس حساب هاتفك غالبًا).",
    "افتح صفحة المفاتيح" to
        "من القائمة اختر «Get API key» (الحصول على مفتاح).",
    "أنشئ مفتاحًا جديدًا" to
        "اضغط «Create API key» ثم «Create API key in new project» وانتظر ثواني.",
    "انسخ المفتاح" to
        "سيظهر مفتاح طويل يبدأ بـ AIza… انسخه كاملًا — لا تشاركه مع أي شخص.",
    "الصقه هنا في التطبيق" to
        "ارجع إلى الإعدادات ← المساعد الذكي، والصق المفتاح في حقل «مفتاح Gemini API» " +
        "ثم اضغط «حفظ المفتاح».",
    "اختبر وفعّل" to
        "اضغط «اختبار الاتصال» — عند النجاح فعّل «المساعد الذكي» وافتحه من القائمة الجانبية."
)

/**
 * Maps a connection-test failure to one human line (1.5 wave B). The
 * probe verdict never names a model — which model served is a Settings
 * detail, and a raw model id in a wizard would read as jargon to the
 * owner. A valid key with no reachable model still reports success of
 * the KEY itself, with the fix (pick another default) in plain words.
 */
private fun friendlyAiTestError(error: Throwable): String {
    val gemini = error as? GeminiClient.GeminiException
    return when (gemini?.kind) {
        GeminiClient.Kind.INVALID_KEY ->
            "المفتاح غير صالح — تأكد أنك نسخت المفتاح كاملًا من Google AI Studio ثم أعد المحاولة"
        GeminiClient.Kind.QUOTA ->
            "وصلت إلى حد الاستخدام المجاني لهذا المفتاح — انتظر قليلًا ثم أعد المحاولة"
        GeminiClient.Kind.NETWORK ->
            "لا يوجد اتصال بالإنترنت الآن — تحقق من الشبكة ثم أعد المحاولة"
        GeminiClient.Kind.MODEL_UNAVAILABLE, GeminiClient.Kind.UNAVAILABLE ->
            "المفتاح صالح لكن النماذج مشغولة الآن — أعد المحاولة بعد قليل، وإن تكرر الأمر بدّل النموذج الافتراضي من «متقدم» في الإعدادات"
        GeminiClient.Kind.HTTP, GeminiClient.Kind.BAD_RESPONSE, null ->
            "تعذّر الاتصال الآن — تحقق من المفتاح والشبكة ثم أعد المحاولة"
    }
}

/**
 * The in-app setup wizard (spec §7: the settings key section MUST carry
 * the full AI Studio instructions, not just a link). A scrollable
 * dialog — per the Phase-2 dialog rules it never clips its actions on
 * small-height/landscape screens — with the 6 guide steps, the two
 * safety lines, and a button opening aistudio.google.com.
 *
 * 1.5 wave B closes the loop inside the wizard itself: a paste field
 * plus an in-wizard connection test, so the owner need not leave the
 * wizard for Settings to finish. [container] powers the save + test;
 * it is optional only so the existing Settings call site keeps
 * compiling until it passes the container — without it the field
 * explains where to paste instead of pretending to work.
 */
@Composable
fun AiSetupWizardDialog(onDismiss: () -> Unit, container: AppContainer? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pastedKey by remember { mutableStateOf("") }
    var testBusy by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = "إنشاء مفتاح Gemini المجاني",
        confirmText = "فهمت",
        onConfirm = onDismiss,
        dismissText = null,
        content = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "المفتاح مجاني تمامًا ويكفيك لعمل المحل اليومي، وتنشئه مرة واحدة " +
                        "من موقع Google الرسمي:",
                    style = MaterialTheme.typography.bodyMedium
                )
                WIZARD_STEPS.forEachIndexed { index, (title, body) ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.size(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                // The two safety lines from the owner guide — never omit.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                "تنبيهات أمان",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Text(
                            "1) إنشاء المفتاح مجاني: أي صفحة تطلب بطاقة بنكية فأنت في المكان الخطأ — أغلقها وارجع.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            "2) المفتاح كلمة سرّ: لا ترسله لأحد ولا تصوّره. التطبيق لا يطلبه منك خارج حقل الإعدادات أبدًا.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                PrimaryButton(
                    text = "فتح Google AI Studio",
                    icon = Icons.Filled.OpenInBrowser,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(AI_STUDIO_URL))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "بعد إنشاء المفتاح ونسخه، الصقه مباشرة في الحقل أدناه واختبره دون مغادرة المعالج.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // ---- Close the loop: paste + test inside the wizard ----
                Text(
                    "الصق المفتاح واختبره هنا",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = pastedKey,
                    onValueChange = {
                        pastedKey = it.filterNot { c -> c.isWhitespace() }
                        testMessage = null
                        testOk = false
                    },
                    label = { Text("مفتاح Gemini API") },
                    placeholder = { Text("AIza…") },
                    supportingText = { Text("يبدأ بـ AIza… — الصقه كاملًا دون فراغات، ولا تشاركه مع أحد") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                testMessage?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (testOk) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error
                    )
                }
                PrimaryButton(
                    text = if (testBusy) "جارٍ الحفظ والاختبار…" else "حفظ واختبار الاتصال",
                    onClick = {
                        val key = pastedKey.trim()
                        val appContainer = container
                        when {
                            key.isBlank() -> {
                                testOk = false
                                testMessage = "الصق المفتاح أولًا ثم اختبر الاتصال"
                            }
                            appContainer == null -> {
                                // Fallback until the caller passes the
                                // container: never pretend the key saved.
                                testOk = false
                                testMessage = "أغلق المعالج والصق المفتاح في الإعدادات ← المساعد الذكي"
                            }
                            !testBusy -> {
                                testBusy = true
                                testMessage = null
                                scope.launch {
                                    runCatching {
                                        appContainer.settingsRepository.setAiApiKey(key)
                                        val model = appContainer.settingsRepository.aiModel.first()
                                        appContainer.geminiClient.testConnection(
                                            apiKey = key,
                                            model = model,
                                            onRequest = {
                                                appContainer.settingsRepository.incrementAiRequestCount()
                                            }
                                        )
                                    }.onSuccess {
                                        // Deliberately NOT the probe
                                        // reply or the serving model:
                                        // the wizard verdict is binary
                                        // and model-free by design.
                                        testOk = true
                                        testMessage = "تم الاتصال بنجاح ✓ — المفتاح محفوظ. فعّل «المساعد الذكي» من الإعدادات وافتحه من القائمة الجانبية."
                                    }.onFailure { error ->
                                        testOk = false
                                        testMessage = friendlyAiTestError(error)
                                    }
                                    testBusy = false
                                }
                            }
                        }
                    },
                    enabled = !testBusy,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(2.dp))
            }
        }
    )
}
