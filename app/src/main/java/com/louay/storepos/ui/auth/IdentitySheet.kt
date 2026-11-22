package com.louay.storepos.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.ui.designsystem.AppSheet
import com.louay.storepos.ui.designsystem.GradientButton
import com.louay.storepos.ui.designsystem.PremiumTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.launch

/**
 * 1.5 flow sprint: the identity gate at the VALUE moment.
 *
 * First-run setup no longer forces typing before the trial can start
 * («ابدأ فوراً» in AuthScreen). The shop name + owner phone are instead
 * demanded HERE — the first time the owner prints/shares a document or
 * opens activation — where their necessity is self-evident: the name
 * and phone are printed on every invoice and the activation token binds
 * to them (Ed25519 payload: name|phone|month). Saving goes through
 * [com.louay.storepos.data.session.SessionRepository.setupProfile], the
 * exact same write the old setup used (the existing PIN is preserved),
 * so activation semantics are untouched.
 *
 * Usage (see [IdentityGate]): a screen wraps its print/share/activation
 * actions in `gate.run(session.hasProfile) { … }` and renders
 * [IdentityRequiredSheet] while `gate.sheetVisible` is true. Dismissing
 * the sheet drops the pending action — nothing prints or activates
 * without an identity, per the committee's amended script.
 */
class IdentityGate {
    var sheetVisible by mutableStateOf(false)
        private set

    private var pending: (() -> Unit)? = null

    /** Runs [action] now when a profile exists; otherwise parks it behind the identity sheet. */
    fun run(hasProfile: Boolean, action: () -> Unit) {
        if (hasProfile) {
            action()
        } else {
            pending = action
            sheetVisible = true
        }
    }

    /** Identity saved: close the sheet and run the parked action, if any. */
    fun onSheetCompleted() {
        sheetVisible = false
        val action = pending
        pending = null
        action?.invoke()
    }

    /** Sheet dismissed without saving: the parked action is dropped, never run. */
    fun onSheetDismissed() {
        sheetVisible = false
        pending = null
    }
}

@Composable
fun rememberIdentityGate(): IdentityGate = remember { IdentityGate() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdentityRequiredSheet(
    container: AppContainer,
    onCompleted: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var storeName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AppSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader("اسم محلك ورقمك — مرة واحدة")
            Text(
                "هذا الاسم والرقم سيظهران على فواتيرك، ويرتبطان بتفعيلك. " +
                    "أدخلهما الآن لتكمل الطباعة أو التفعيل.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PremiumTextField(
                value = storeName,
                onValueChange = { storeName = it; error = null },
                label = "اسم المحل التجاري",
                leadingIcon = Icons.Filled.Storefront
            )
            PremiumTextField(
                value = phone,
                onValueChange = { phone = Numbers.sanitizePhone(it); error = null },
                label = "رقم هاتف صاحب المحل",
                leadingIcon = Icons.Filled.Phone,
                keyboardType = KeyboardType.Phone
            )
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            GradientButton(
                text = "حفظ والمتابعة",
                enabled = !busy,
                onClick = {
                    when {
                        storeName.isBlank() -> error = "أدخل اسم المحل التجاري"
                        !Numbers.isValidPhone(phone) ->
                            error = "أدخل رقم هاتف صحيح (7 إلى 15 رقمًا)"
                        else -> {
                            busy = true
                            scope.launch {
                                container.sessionRepository.setupProfile(
                                    storeName.trim(),
                                    phone,
                                    session?.pin ?: ""
                                )
                                busy = false
                                onCompleted()
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                onClick = onDismissRequest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("لاحقاً")
            }
            Spacer(Modifier.height(Spacing.sm))
        }
    }
}
