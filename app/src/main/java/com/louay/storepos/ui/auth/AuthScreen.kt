package com.louay.storepos.ui.auth

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.data.session.IdentityCheckResult
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.BrandMark
import com.louay.storepos.ui.theme.ThmanyahShopNameFamily
import com.louay.storepos.ui.designsystem.GradientButton
import com.louay.storepos.ui.designsystem.LogoImage
import com.louay.storepos.ui.designsystem.PremiumCard
import com.louay.storepos.ui.designsystem.PremiumTextField
import com.louay.storepos.ui.designsystem.SecondaryButton
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.util.BiometricAuth
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.launch

/**
 * Fake auth, fully local: first run registers the shop (name + owner phone + optional PIN),
 * later runs just unlock. The shop identity is printed on every invoice — the product's core feature.
 *
 * v1.9: when the owner switched app security ON and enabled fingerprint
 * unlock, and this phone actually has an enrolled fingerprint, the unlock
 * branch ALSO offers the phone's fingerprint — an auto-prompt once when
 * the screen appears (the fast way back in after the lock-on-exit), plus a
 * fingerprint button to re-open it. Biometric success unlocks the session
 * exactly like a correct PIN; the PIN field is always the fallback. No
 * hardware / nothing enrolled → the option never appears at all.
 *
 * v1.9.1: the prompt itself is hosted by BiometricPromptActivity (a
 * dedicated, launcher-free FragmentActivity) and launched from here for a
 * result — RESULT_OK is treated exactly like a correct PIN. MainActivity
 * must stay a plain ComponentActivity: as a FragmentActivity (v1.9) its
 * superclass chain rejected every activity-result registry code in the
 * app (see BiometricPromptActivity's doc for the mechanism).
 */
@Composable
fun AuthScreen(container: AppContainer) {
    val sessionRepository = container.sessionRepository
    val session by sessionRepository.session.collectAsStateWithLifecycle(initialValue = null)
    val securityEnabled by container.settingsRepository.securityEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val biometricEnabled by container.settingsRepository.biometricEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var storeName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var enteredPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // Wave C task 6: PIN recovery dialog state (unlock branch only).
    var showPinRecovery by remember { mutableStateOf(false) }
    var recoveryCode by remember { mutableStateOf("") }
    var recoveryPin by remember { mutableStateOf("") }
    var recoveryError by remember { mutableStateOf<String?>(null) }
    var recoveryBusy by remember { mutableStateOf(false) }

    val current = session

    // Fingerprint offer (v1.9): only in the unlock branch, only when the
    // owner enabled BOTH the security switch and the fingerprint sub-toggle,
    // and only when this phone can actually authenticate. The prompt is
    // shown automatically once per appearance of the unlock screen.
    // v1.9.1: the prompt lives in BiometricPromptActivity and is launched
    // for a result; RESULT_OK unlocks exactly like a correct PIN, and a
    // dismissal either stays silent (the owner chose the PIN) or carries
    // the prompt's error text back for display.
    val isUnlockBranch = current != null && current.hasProfile && current.pin.isNotEmpty()
    val biometricReady = isUnlockBranch && securityEnabled && biometricEnabled &&
        BiometricAuth.canAuthenticate(context)
    var biometricMessage by remember { mutableStateOf<String?>(null) }
    var promptShown by remember { mutableStateOf(false) }
    var promptInFlight by remember { mutableStateOf(false) }
    val biometricLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        promptInFlight = false
        if (result.resultCode == Activity.RESULT_OK) {
            container.soundManager.play(com.louay.storepos.util.SoundEvent.UNLOCK)
            scope.launch { sessionRepository.unlock() }
        } else {
            result.data?.getStringExtra(BiometricPromptActivity.EXTRA_ERROR_MESSAGE)
                ?.let { message -> biometricMessage = message }
        }
    }
    fun launchBiometricPrompt() {
        val s = current ?: return
        if (promptInFlight) return
        promptInFlight = true
        biometricLauncher.launch(BiometricPromptActivity.createIntent(context, s.storeName))
    }
    LaunchedEffect(biometricReady) {
        if (biometricReady && !promptShown) {
            promptShown = true
            launchBiometricPrompt()
        }
    }

    // v4 stage: the full-bleed CARAMEL gradient (amber → terracotta →
    // deep earth), the Warm Artisan welcome; the card floats on it as paper.
    val caramelGradient = Brush.verticalGradient(
        listOf(
            MaterialTheme.colorScheme.secondary,
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.inverseSurface
        )
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(caramelGradient)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(56.dp))
            // Brand block (v4): the SAND logo disc on the caramel gradient —
            // the shop's own logo once a profile exists, the app brand mark
            // before that.
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                val logoPath = current?.logoPath.orEmpty()
                if (current?.hasProfile == true && logoPath.isNotBlank()) {
                    LogoImage(
                        path = logoPath,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                } else {
                    BrandMark(
                        modifier = Modifier.size(46.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "متجري POS",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                "محاسبة ومخزون متجرك — بلا إنترنت",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(28.dp))

            PremiumCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    if (current == null) {
                        Text("لحظة…", style = MaterialTheme.typography.titleMedium)
                    } else if (!current.hasProfile) {
                        SectionHeader("إعداد متجرك")
                        // 1.5 flow sprint: typing is no longer the
                        // trial's entry toll — the fields stay for owners
                        // who want them now, and «ابدأ فوراً» below enters
                        // with none. Identity is demanded later, at the
                        // first print/share/activation (IdentitySheet).
                        Text(
                            "يمكنك البدء فوراً دون إدخال أي بيانات — جرّب البيع بالبيانات التجريبية، " +
                                "وسيُطلب الاسم والرقم عند أول طباعة أو تفعيل، لأنهما يظهران على فواتيرك ويرتبطان بتفعيلك.",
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
                        PremiumTextField(
                            value = pin,
                            onValueChange = {
                                pin = Numbers.sanitizeInteger(it).take(6); error = null
                            },
                            label = "رمز PIN (اختياري — 4 إلى 6 أرقام)",
                            leadingIcon = Icons.Filled.Lock,
                            keyboardType = KeyboardType.NumberPassword,
                            isPassword = true
                        )
                        error?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        }
                        GradientButton(
                            text = "إنشاء المتجر والدخول",
                            onClick = {
                                when {
                                    storeName.isBlank() -> error = "أدخل اسم المحل التجاري"
                                    !Numbers.isValidPhone(phone) ->
                                        error = "أدخل رقم هاتف صحيح (7 إلى 15 رقمًا)"
                                    pin.isNotEmpty() && pin.length !in 4..6 ->
                                        error = "رمز PIN: من 4 إلى 6 أرقام"
                                    else -> scope.launch {
                                        sessionRepository.setupProfile(storeName.trim(), phone, pin)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        // 1.5 flow sprint: «ابدأ فوراً» at equal weight —
                        // records the skip, unlocks the session, and the
                        // shell (POS-first, demo set seeded) follows.
                        SecondaryButton(
                            text = "ابدأ فوراً — دون إعداد",
                            onClick = {
                                scope.launch {
                                    container.settingsRepository.setSetupSkipped()
                                    sessionRepository.unlock()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        SectionHeader("أهلاً بعودتك")
                        Text(
                            current.storeName,
                            style = MaterialTheme.typography.headlineMedium,
                            // dev.6: the shop name is the ONE text in
                            // the app set in Thmanyah Black.
                            fontFamily = ThmanyahShopNameFamily,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (current.pin.isNotEmpty()) {
                            PremiumTextField(
                                value = enteredPin,
                                onValueChange = {
                                    enteredPin = Numbers.sanitizeInteger(it).take(6); error = null
                                },
                                label = "رمز PIN",
                                leadingIcon = Icons.Filled.Lock,
                                keyboardType = KeyboardType.NumberPassword,
                                isPassword = true
                            )
                        }
                        error?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        }
                        GradientButton(
                            text = "دخول",
                            onClick = {
                                if (current.pin.isNotEmpty() && enteredPin != current.pin) {
                                    error = "رمز PIN غير صحيح"
                                    container.soundManager.play(com.louay.storepos.util.SoundEvent.ERROR)
                                } else {
                                    container.soundManager.play(com.louay.storepos.util.SoundEvent.UNLOCK)
                                    scope.launch { sessionRepository.unlock() }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        // Wave C task 6: PIN recovery — the owner who
                        // forgot his PIN had no in-app way out. A fresh
                        // activation code for THIS shop (proved by
                        // LicenseManager.verifyIdentityOnly, never
                        // redeemed, never touching paid days) clears
                        // the PIN; the owner then sets a new one, or
                        // leaves it blank (which also switches the app
                        // lock off, mirroring Settings).
                        if (current.pin.isNotEmpty()) {
                            TextButton(
                                onClick = {
                                    recoveryCode = ""
                                    recoveryPin = ""
                                    recoveryError = null
                                    showPinRecovery = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("نسيت رمز PIN؟") }
                        }
                        if (biometricReady) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                            ) {
                                IconButton(onClick = { launchBiometricPrompt() }) {
                                    Icon(
                                        imageVector = Icons.Filled.Fingerprint,
                                        contentDescription = "الدخول بالبصمة",
                                        modifier = Modifier.size(40.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    "الدخول بالبصمة",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                biometricMessage?.let {
                                    Text(
                                        it,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Text(
                "طُوِّر بواسطة لؤي خالد",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
            )
            Spacer(Modifier.height(Spacing.lg))
        }
    }

    // Wave C task 6: PIN recovery dialog (unlock branch only — the
    // entry button above is what opens it). Verification is a FRESH
    // activation code for this shop, checked by
    // LicenseManager.verifyIdentityOnly: the code is never redeemed
    // and no paid day is granted or consumed, so the same code stays
    // usable for activation afterwards. On MATCH the PIN is replaced
    // (or cleared when the new-PIN field is blank); the old PIN is
    // never displayed, logged or put in a backup — it is simply
    // overwritten, exactly like the Settings PIN change.
    if (showPinRecovery) {
        AppDialog(
            onDismissRequest = { if (!recoveryBusy) showPinRecovery = false },
            title = "استعادة رمز PIN",
            confirmText = "استعادة",
            confirmEnabled = !recoveryBusy,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    Text(
                        "أدخل كود تفعيل جديداً لمحلك (لم يُستخدم من قبل) — " +
                            "يثبت الكود هويتك ويعيد تعيين رمز PIN دون المساس " +
                            "بأيام اشتراكك: الكود يبقى صالحاً للتفعيل بعدها. " +
                            "ليس لديك كود؟ اطلبه من المطوّر عبر واتساب.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    // Same support channel as the activation sheet:
                    // the request carries the stored shop name + phone
                    // EXACTLY, because codes are generated from them.
                    current?.let { profile ->
                        TextButton(onClick = {
                            val message = "طلب كود استعادة رمز PIN — متجري POS\n" +
                                "اسم المحل: ${profile.storeName}\n" +
                                "الرقم: ${profile.ownerPhone}"
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://wa.me/963992705838?text=" + Uri.encode(message))
                            )
                            runCatching { context.startActivity(intent) }
                                .onFailure { recoveryError = "تعذّر فتح واتساب" }
                        }) { Text("طلب كود عبر واتساب 0992705838") }
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        PremiumTextField(
                            value = recoveryCode,
                            onValueChange = { recoveryCode = it; recoveryError = null },
                            label = "كود الاستعادة",
                            keyboardType = KeyboardType.Ascii
                        )
                    }
                    PremiumTextField(
                        value = recoveryPin,
                        onValueChange = {
                            recoveryPin = Numbers.sanitizeInteger(it).take(6); recoveryError = null
                        },
                        label = "رمز PIN الجديد (4 إلى 6 أرقام — فارغاً لإلغاء القفل)",
                        keyboardType = KeyboardType.NumberPassword,
                        isPassword = true
                    )
                    recoveryError?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            },
            onConfirm = {
                        when {
                            recoveryCode.isBlank() -> recoveryError = "أدخل كود الاستعادة"
                            recoveryPin.isNotEmpty() && recoveryPin.length !in 4..6 ->
                                recoveryError = "رمز PIN: من 4 إلى 6 أرقام"
                            else -> {
                                recoveryBusy = true
                                scope.launch {
                                    when (val result =
                                        container.licenseManager.verifyIdentityOnly(recoveryCode.trim())) {
                                        IdentityCheckResult.MATCH -> {
                                            sessionRepository.setPin(recoveryPin)
                                            if (recoveryPin.isEmpty() && securityEnabled) {
                                                container.settingsRepository.setSecurityEnabled(false)
                                            }
                                            container.soundManager.play(com.louay.storepos.util.SoundEvent.UNLOCK)
                                            sessionRepository.unlock()
                                            recoveryBusy = false
                                            showPinRecovery = false
                                        }
                                        IdentityCheckResult.NO_MATCH -> {
                                            recoveryError = "كود غير صحيح"
                                            recoveryBusy = false
                                        }
                                        IdentityCheckResult.ALREADY_USED -> {
                                            recoveryError = "هذا الكود استُخدم من قبل — اطلب كوداً جديداً"
                                            recoveryBusy = false
                                        }
                                        is IdentityCheckResult.LOCKED -> {
                                            recoveryError =
                                                "محاولات كثيرة — أعد المحاولة بعد ${result.minutesLeft} دقيقة"
                                            recoveryBusy = false
                                        }
                                        IdentityCheckResult.NO_PROFILE -> {
                                            recoveryError = "تعذّرت قراءة هوية المحل"
                                            recoveryBusy = false
                                        }
                                    }
                                }
                            }
                        }
            }
        )
    }
}
