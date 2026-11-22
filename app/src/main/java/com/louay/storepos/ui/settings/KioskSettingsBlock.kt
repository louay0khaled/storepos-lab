package com.louay.storepos.ui.settings

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.kiosk.KioskManager
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.Spacing

/** What a PIN confirmation in the kiosk section is authorizing. */
private enum class KioskPinPurpose { MAINTENANCE_EXIT, REMOVE_OWNER }

/**
 * Tablet 1.0 (experimental) — Settings section «وضع التابلت»: the
 * whole dedicated-device surface in one block.
 *
 * Three states, driven live from [KioskManager]:
 * 1. Not Device Owner (every normal phone/tablet): provisioning
 *    instructions ONLY — the data gate first (encrypted backup off
 *    the device), then factory reset + QR, or the ADB fallback
 *    command, printed verbatim for the seller to run.
 * 2. Device Owner, mode off: one button arms the mode and locks.
 * 3. Device Owner, armed: status, re-lock, PIN-gated maintenance
 *    exit (10-minute window), and PIN-gated full removal.
 *
 * The PIN is the app's own session PIN (the same one the lock screen
 * checks); a shop that never set a PIN confirms with a plain dialog —
 * exactly the lock screen's own rule.
 */
@Composable
fun KioskSettingsBlock(container: AppContainer) {
    val context = LocalContext.current
    val activity = context as? Activity
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)

    // Live status is re-read whenever [tick] changes (every action
    // below bumps it) — DPM state has no flow to collect.
    var tick by remember { mutableStateOf(0) }
    val isOwner = remember(tick) { KioskManager.isDeviceOwner(context) }
    val armed = remember(tick) { KioskManager.isArmed(context) }
    val locked = remember(tick) { KioskManager.isLockTaskActive(context) }
    val inMaintenance = remember(tick) { KioskManager.isInMaintenance(context) }

    var pinPurpose by remember { mutableStateOf<KioskPinPurpose?>(null) }
    var pinText by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "وضع التابلت المخصص (كيوسك) — Tablet 1.0 تجريبي",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (!isOwner) {
            Text(
                "حالة مالك الجهاز: غير مفعّلة على هذا الجهاز — التطبيق يعمل بالوضع العادي.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "لتحويل تابلت إلى جهاز كاشير مخصص (يفتح على التطبيق فقط ولا يخرج منه):",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "1) خذ نسخة احتياطية مشفرة واحفظها خارج الجهاز أولًا (تيليغرام أو ملف على جهاز آخر) — خطوات التهيئة تمسح كل شيء.\n" +
                    "2) أعد ضبط المصنع للتابلت، ولا تضف أي حساب Google أثناء الإعداد.\n" +
                    "3) من شاشة الترحيب انقر 6 مرات وامسح رمز QR التهيئة الذي يزوّدك به البائع — أو وصّل التابلت بكمبيوتر ونفّذ الأمر التالي مرة واحدة:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "adb shell dpm set-device-owner com.louay.storepos/.kiosk.KioskAdminReceiver",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Text(
                "4) افتح التطبيق وارجع إلى هذا القسم — ستجد الحالة «مفعّلة» وزر تشغيل القفل.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                "حالة مالك الجهاز: مفعّلة ✓ — القفل: " +
                    when {
                        locked -> "يعمل الآن"
                        inMaintenance -> "متوقف مؤقتًا (وضع الصيانة)"
                        armed -> "مُهيّأ وسيعمل عند فتح التطبيق"
                        else -> "متوقف"
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!armed) {
                Button(
                    onClick = {
                        KioskManager.setArmed(context, true)
                        activity?.let { KioskManager.enterLockTask(it) }
                        tick++
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تفعيل قفل الكيوسك")
                }
            }
            if (armed && !locked && !inMaintenance) {
                Button(
                    onClick = {
                        activity?.let { KioskManager.enterLockTask(it) }
                        tick++
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("قفل الآن")
                }
            }
            if (locked) {
                Button(
                    onClick = {
                        pinText = ""
                        pinError = null
                        pinPurpose = KioskPinPurpose.MAINTENANCE_EXIT
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("خروج للصيانة (10 دقائق)")
                }
            }
            OutlinedButton(
                onClick = {
                    pinText = ""
                    pinError = null
                    pinPurpose = KioskPinPurpose.REMOVE_OWNER
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("إيقاف وضع التابلت نهائيًا وإزالة مالك الجهاز")
            }
            Text(
                "الإزالة النهائية تعيد التابلت جهازًا عاديًا ولا تمس بيانات المحل. إن نسيت رمز PIN، استعدْه من شاشة القفل بكود التفعيل كالمعتاد.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // PIN gate (or plain confirmation when the shop never set a PIN).
    pinPurpose?.let { purpose ->
        val ownerPin = session?.pin.orEmpty()
        AppDialog(
            onDismissRequest = { pinPurpose = null },
            title = when (purpose) {
                KioskPinPurpose.MAINTENANCE_EXIT -> "خروج للصيانة"
                KioskPinPurpose.REMOVE_OWNER -> "إيقاف وضع التابلت نهائيًا"
            },
            confirmText = "تأكيد",
            onConfirm = {
                if (ownerPin.isNotEmpty() && pinText != ownerPin) {
                    pinError = "رمز PIN غير صحيح"
                } else {
                    when (purpose) {
                        KioskPinPurpose.MAINTENANCE_EXIT ->
                            activity?.let { KioskManager.exitForMaintenance(it) }
                        KioskPinPurpose.REMOVE_OWNER -> {
                            activity?.let { KioskManager.exitLockTask(it) }
                            KioskManager.removeDeviceOwner(context)
                        }
                    }
                    pinPurpose = null
                    tick++
                }
            },
            message = when {
                ownerPin.isEmpty() && purpose == KioskPinPurpose.REMOVE_OWNER ->
                    "سيُزال وضع مالك الجهاز ويعود التابلت عاديًا. بيانات المحل لا تُمس."
                ownerPin.isEmpty() ->
                    "سيتوقف القفل 10 دقائق للصيانة ثم يعود تلقائيًا."
                purpose == KioskPinPurpose.REMOVE_OWNER ->
                    "أدخل رمز PIN للتأكيد — ستُزال ملكية الجهاز ويعود التابلت عاديًا."
                else ->
                    "أدخل رمز PIN — سيتوقف القفل 10 دقائق ثم يعود تلقائيًا."
            },
            content = if (ownerPin.isNotEmpty()) {
                {
                    OutlinedTextField(
                        value = pinText,
                        onValueChange = { value ->
                            pinText = value.filter { it.isDigit() }.take(6)
                            pinError = null
                        },
                        label = { Text("رمز PIN") },
                        singleLine = true,
                        isError = pinError != null,
                        supportingText = pinError?.let { error -> { Text(error) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                null
            }
        )
    }
}
