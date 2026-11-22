package com.louay.storepos.ui.activation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.data.session.LicenseManager
import com.louay.storepos.data.session.LicenseStatus
import com.louay.storepos.data.session.VerifyResult
import com.louay.storepos.ui.designsystem.AppSheet
import com.louay.storepos.ui.designsystem.PremiumTextField
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.SandButton
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.launch

/**
 * The activation bottom sheet (POS gate + Settings both open this). Purely
 * functional lines: status, the identity the code binds to, the code field,
 * and one action. Verification is offline via [LicenseManager].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivationSheet(
    manager: LicenseManager,
    onDismissRequest: () -> Unit,
    onActivated: () -> Unit
) {
    AppSheet(onDismissRequest = onDismissRequest) {
        ActivationContent(manager = manager, onActivated = onActivated)
    }
}

@Composable
fun ActivationContent(
    manager: LicenseManager,
    onActivated: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status by manager.state.collectAsStateWithLifecycle()
    val profile by manager.profile.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var grantedText by remember { mutableStateOf<String?>(null) }
    val profileIncomplete = profile.storeName.isBlank() || profile.ownerPhone.isBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("تفعيل الاشتراك", style = MaterialTheme.typography.titleLarge)
        Text(
            licenseStatusLabel(status),
            style = MaterialTheme.typography.bodyLarge,
            color = if (status is LicenseStatus.Expired) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface
        )
        // 1.5 A2: the sheet finally names the price and what a code
        // buys — the paywall moment previously had zero salesmanship.
        Text(
            if (status is LicenseStatus.Trial) {
                "التجربة مجانية الآن — وبعدها 3$ شهرياً أو 30$ سنوياً: بيع ومخزون وفواتير بلا حدود"
            } else {
                "3$ شهرياً أو 30$ سنوياً — بيع ومخزون وفواتير بلا حدود"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (profileIncomplete) {
            Text(
                "أكمل اسم المحل والرقم في الإعدادات",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        } else {
            Text(
                "${profile.storeName} — ${profile.ownerPhone}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val granted = grantedText
        if (granted == null) {
        // Tokens arrive via WhatsApp — pasting beats typing a long
        // signed token by hand, the most error-prone step of this action.
        val clipboard = LocalClipboardManager.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = {
                    clipboard.getText()?.text?.let { pasted ->
                        if (pasted.isNotBlank()) {
                            code = formatCodeInput(pasted)
                            error = null
                        }
                    }
                }
            ) {
                Icon(
                    Icons.Filled.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("لصق الكود")
            }
        }
        // The token is Latin/digits: the field runs LTR even inside the
        // RTL UI. 1.5 A2: the app's PremiumTextField (the sand field
        // every other form uses) instead of a hand-rolled TextField; a
        // pasted signed token — or a whole WhatsApp message carrying
        // one — is extracted whole by formatCodeInput, and verification
        // re-extracts it the same way in SignedToken.parse, so pasting
        // can never break it.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            PremiumTextField(
                value = code,
                onValueChange = { typed ->
                    code = formatCodeInput(typed)
                    error = null
                },
                label = "كود التفعيل",
                keyboardType = KeyboardType.Ascii,
                isError = error != null
            )
        }
        error?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        PrimaryButton(
            text = "تفعيل",
            enabled = !busy && code.isNotBlank(),
            onClick = {
                busy = true
                scope.launch {
                    when (val result = manager.verify(code)) {
                        is VerifyResult.SUCCESS -> grantedText = grantedLabel(result.daysGranted)
                        VerifyResult.WRONG -> error = "كود غير صحيح"
                        VerifyResult.ALREADY_USED -> error = "هذا الكود مُفعَّل مسبقاً"
                        is VerifyResult.LOCKED ->
                            error = "محاولات كثيرة — أعد المحاولة بعد ${result.minutesLeft} دقيقة"
                        VerifyResult.NO_PROFILE ->
                            error = "أكمل اسم المحل والرقم في الإعدادات"
                    }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        // The button composes the WhatsApp request FOR the buyer, carrying
        // the store name and phone EXACTLY as stored in the profile — the
        // code is generated from those exact strings, so a retyped name
        // would break it.
        SandButton(
            text = "طلب كود التفعيل — واتساب 0992705838",
            onClick = {
                if (profileIncomplete) {
                    error = "أكمل اسم المحل والرقم في الإعدادات"
                } else {
                    val message = "طلب كود تفعيل متجري POS\n" +
                        "اسم المحل: ${profile.storeName}\n" +
                        "الرقم: ${profile.ownerPhone}"
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://wa.me/963992705838?text=" + Uri.encode(message))
                    )
                    runCatching { context.startActivity(intent) }
                        .onFailure { error = "تعذّر فتح واتساب" }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        } else {
            // Redemption landed: say plainly what the credential added
            // (the granted days come from the credential itself — a
            // month for a monthly token, a year for the annual
            // token) and let the owner close the sheet himself, instead
            // of the sheet vanishing before the news can be read. The
            // status line above has already recomputed to the new
            // paid-until date.
            Text(
                granted,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary
            )
            PrimaryButton(
                text = "متابعة",
                onClick = onActivated,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** The one functional status line — shared by the sheet, the POS strip and Settings. */
fun licenseStatusLabel(status: LicenseStatus): String = when (status) {
    is LicenseStatus.Active ->
        // Owner law (2026-11-02): dates display as yyyy/MM/dd digits
        // only — no month names. The date run is LRM-wrapped so the
        // digit/slash sequence can never be reordered inside the
        // Arabic sentence (same U+200E guard as XlsxWriter's numbers).
        "الاشتراك مفعّل — حتى " + "‎" + Numbers.formatEpochDay(status.untilDay) + "‎"
    is LicenseStatus.Trial -> "فترة تجريبية — متبقي ${daysLeftLabel(status.daysLeft)}"
    is LicenseStatus.Expired -> if (status.wasActive) "انتهى الاشتراك" else "انتهت الفترة التجريبية"
}

/**
 * Locates a signed token (SP1.<base32>.<base32>) inside pasted text —
 * mirrored by SignedToken.parse, which extracts the same way.
 */
private val TOKEN_PATTERN = Regex("SP1\\.[A-Z0-9]+\\.[A-Z0-9]+", RegexOption.IGNORE_CASE)

/**
 * Display form of a typed or pasted credential. A pasted signed token —
 * or a whole WhatsApp message carrying one — is extracted VERBATIM
 * (uppercased), because a ~190-character token is pasted, never typed.
 * Any other input is shown as typed, trimmed; SignedToken.parse finds
 * no token in it and verification rejects it as a plain failed attempt.
 */
private fun formatCodeInput(raw: String): String {
    TOKEN_PATTERN.find(raw)?.let { return it.value.uppercase() }
    return raw.trim()
}

/** Human phrasing of what a just-redeemed credential added. */
private fun grantedLabel(days: Long): String = when (days) {
    365L -> "تم التفعيل بنجاح — أُضيفت سنة كاملة (365 يوماً) إلى اشتراكك"
    30L -> "تم التفعيل بنجاح — أُضيف شهر كامل (30 يوماً) إلى اشتراكك"
    else -> "تم التفعيل بنجاح — أُضيف إلى اشتراكك $days يوماً"
}

private fun daysLeftLabel(daysLeft: Int): String = when (daysLeft) {
    1 -> "يوم واحد"
    2 -> "يومان"
    else -> "$daysLeft أيام"
}
