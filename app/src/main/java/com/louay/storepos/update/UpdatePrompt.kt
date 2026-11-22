package com.louay.storepos.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.louay.storepos.AppContainer
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.AppSheet
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.SecondaryButton
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.TertiaryTextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * 1.5 Stage C2: the update prompt host — the updater's only UI.
 *
 * Hosted once by the app shell. On entry it runs the throttled,
 * fully-silent check ([UpdateChecker.checkIfDue]); only a real offer
 * ever renders anything:
 *
 * - **Normal offer** → the design system's bottom sheet: what's new
 *   (the manifest's Arabic notes), [حدّث الآن] [لاحقًا]
 *   [تخطَّ هذه النسخة]. Later = ask again after the 24h throttle;
 *   skip = never offer THIS version again.
 * - **Forced offer** (installed below the manifest's minVersionCode)
 *   → a blocking dialog with the update action only.
 *
 * Download runs inside the prompt with visible progress; on completion
 * the APK is handed to the system installer (auto-opened when Android
 * already allows installs from this app; otherwise the flow walks the
 * owner through the one-time «السماح من هذا المصدر» detour in clear
 * Arabic and the [تثبيت الآن] tap finishes it). Android always keeps
 * the final install confirmation in the user's hands — the flow's job
 * is to make that one tap obvious.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatePromptHost(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val checker = remember {
        UpdateChecker(context.applicationContext, container.settingsRepository)
    }

    var offer by remember { mutableStateOf<UpdateOffer?>(null) }
    var phase by remember { mutableStateOf<Phase>(Phase.Idle) }
    var installerOpened by remember { mutableStateOf(false) }
    var permissionDetour by remember { mutableStateOf(false) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    val progress = remember { MutableStateFlow(0) }
    val progressValue by progress.collectAsState()

    LaunchedEffect(Unit) {
        // After the first frame; the checker is silent on every failure.
        offer = runCatching { checker.checkIfDue() }.getOrNull()
    }

    // 1.5.1 (workstream D): MANUAL checks — Settings' «التحقق من
    // التحديثات» row bumps the container counter. The check ignores
    // the 24h throttle ([UpdateChecker.checkNow]); an offer renders
    // through the same prompt state as an automatic one, and a
    // no-offer result is reported back through the container so
    // Settings can confirm it. The automatic behavior above is
    // untouched.
    val manualRequests by container.manualUpdateCheckRequests.collectAsState()
    LaunchedEffect(manualRequests) {
        if (manualRequests <= 0) return@LaunchedEffect
        when (val result = runCatching { checker.checkNow() }.getOrNull()) {
            is ManualCheckResult.OfferFound -> {
                offer = result.offer
                container.manualUpdateCheckOutcome.value = ManualUpdateOutcome.OfferShown
            }
            ManualCheckResult.UpToDate ->
                container.manualUpdateCheckOutcome.value = ManualUpdateOutcome.UpToDate
            ManualCheckResult.Unreachable, null ->
                container.manualUpdateCheckOutcome.value = ManualUpdateOutcome.Unreachable
        }
    }

    val current = offer ?: return
    val manifest = current.manifest

    fun startDownload() {
        phase = Phase.Downloading
        progress.value = 0
        downloadJob = scope.launch {
            val file = checker.downloadApk(manifest, progress)
            if (file != null) {
                phase = Phase.Downloaded(file)
                // Permission already granted: open the installer right
                // away — the system's own «تثبيت» is the one tap left.
                if (checker.canRequestInstall()) {
                    installerOpened = runCatching {
                        context.startActivity(checker.installIntent(file))
                    }.isSuccess
                }
            } else {
                phase = Phase.Failed
            }
        }
    }

    fun onInstallTap(file: File) {
        if (checker.canRequestInstall()) {
            installerOpened = runCatching {
                context.startActivity(checker.installIntent(file))
            }.isSuccess
        } else {
            // One-time Android detour: «السماح من هذا المصدر». The
            // guidance text in the prompt tells the owner exactly what
            // to do there and to come back for the install tap.
            permissionDetour = true
            runCatching { context.startActivity(checker.installPermissionIntent()) }
        }
    }

    fun dismiss() {
        downloadJob?.cancel()
        downloadJob = null
        offer = null
        phase = Phase.Idle
        installerOpened = false
        permissionDetour = false
    }

    fun skipVersion() {
        scope.launch { container.settingsRepository.setSkippedUpdateVersion(manifest.versionCode) }
        dismiss()
    }

    if (current.forced) {
        // ---- Blocking variant: a dialog that cannot be waved away. ----
        AppDialog(
            onDismissRequest = { /* forced: no dismiss route */ },
            title = "تحديث مطلوب",
            confirmText = when (phase) {
                Phase.Idle -> "حدّث الآن"
                Phase.Downloading -> "جارٍ التنزيل…"
                is Phase.Downloaded -> "تثبيت الآن"
                Phase.Failed -> "حاول مجدداً"
            },
            onConfirm = {
                when (val p = phase) {
                    Phase.Idle, Phase.Failed -> startDownload()
                    is Phase.Downloaded -> onInstallTap(p.file)
                    Phase.Downloading -> Unit
                }
            },
            confirmEnabled = phase != Phase.Downloading,
            dismissText = null,
            message = when (phase) {
                Phase.Idle ->
                    "إصدارك الحالي أقدم من الحد الأدنى المدعوم. " +
                        "حدّث إلى متجري POS ${manifest.versionName} للمتابعة." +
                        if (manifest.notesAr.isNotBlank()) "\n\n${manifest.notesAr}" else ""
                is Phase.Downloaded -> installGuidance(installerOpened, permissionDetour)
                Phase.Failed -> "تعذّر تنزيل التحديث. تحقّق من الاتصال ثم حاول مجدداً."
                Phase.Downloading -> null
            },
            content = if (phase == Phase.Downloading) {
                {
                    LinearProgressIndicator(
                        progress = { progressValue / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "جارٍ التنزيل… $progressValue%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                null
            }
        )
        return
    }

    // ---- Normal variant: the design-system bottom sheet. ----
    AppSheet(onDismissRequest = { dismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (val p = phase) {
                Phase.Idle -> {
                    SectionHeader("تحديث جديد متوفر")
                    Text(
                        "متجري POS ${manifest.versionName}",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (manifest.notesAr.isNotBlank()) {
                        Text(
                            manifest.notesAr,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "بياناتك واشتراكك يبقيان كما هما بعد التحديث.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PrimaryButton(
                        text = "حدّث الآن",
                        onClick = { startDownload() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryButton(
                        text = "لاحقًا",
                        onClick = { dismiss() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TertiaryTextButton(
                        text = "تخطَّ هذه النسخة",
                        onClick = { skipVersion() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Phase.Downloading -> {
                    SectionHeader("جارٍ تنزيل التحديث")
                    LinearProgressIndicator(
                        progress = { progressValue / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "جارٍ التنزيل… $progressValue%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SecondaryButton(
                        text = "لاحقًا",
                        onClick = { dismiss() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is Phase.Downloaded -> {
                    SectionHeader("التحديث جاهز للتثبيت")
                    Text(
                        installGuidance(installerOpened, permissionDetour),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PrimaryButton(
                        text = "تثبيت الآن",
                        onClick = { onInstallTap(p.file) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryButton(
                        text = "لاحقًا",
                        onClick = { dismiss() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Phase.Failed -> {
                    SectionHeader("تعذّر تنزيل التحديث")
                    Text(
                        "تحقّق من الاتصال بالإنترنت ثم حاول مجدداً.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PrimaryButton(
                        text = "حاول مجدداً",
                        onClick = { startDownload() },
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryButton(
                        text = "لاحقًا",
                        onClick = { dismiss() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/** The install-step guidance, switched by how far the owner got. */
private fun installGuidance(installerOpened: Boolean, permissionDetour: Boolean): String =
    when {
        permissionDetour ->
            "في الشاشة التي فُتحت، فعّل خيار «السماح من هذا المصدر» لمتجري POS، " +
                "ثم ارجع هنا واضغط «تثبيت الآن»."
        installerOpened ->
            "فُتح مثبّت أندرويد — اضغط «تثبيت» هناك لإتمام التحديث. " +
                "بياناتك واشتراكك محفوظان."
        else ->
            "اكتمل التنزيل. اضغط «تثبيت الآن» وسيفتح مثبّت أندرويد — " +
                "اضغط «تثبيت» هناك لإتمام التحديث. بياناتك واشتراكك محفوظان."
    }

/** The prompt's phases; [Phase.Downloaded] carries the downloaded APK. */
private sealed interface Phase {
    data object Idle : Phase
    data object Downloading : Phase
    data class Downloaded(val file: File) : Phase
    data object Failed : Phase
}
