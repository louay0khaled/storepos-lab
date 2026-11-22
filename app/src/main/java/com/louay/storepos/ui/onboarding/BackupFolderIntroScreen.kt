package com.louay.storepos.ui.onboarding

import android.content.Intent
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.louay.storepos.AppContainer
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.GradientButton
import com.louay.storepos.ui.designsystem.PremiumCard
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import kotlinx.coroutines.launch

/**
 * First-launch backup-folder step (v1.3-dev.4, owner: an owner who works
 * a month without ever seeing the Settings backup section, then deletes
 * the app by accident, must not find «no backup exists»). AppRoot shows
 * this ONCE — profile in, not locked, no auto-backup folder stored, step
 * unanswered — between setup/lock and the shell. Picking a folder runs
 * the Settings picker's exact sequence (persistable read/write
 * permission, folder persisted, a DataChangeBus ping so the auto-backup
 * writes into the new folder right away, the step marked answered);
 * «لاحقاً» only marks the step answered. Either way the gate re-reads
 * its flows and the shell follows on its own — this screen navigates
 * nowhere itself.
 */
@Composable
fun BackupFolderIntroScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    // 1.5.1: a just-picked folder that already holds our backups, and
    // the restore-in-flight flag for the prompt below (null = closed).
    var foundBackups by remember {
        mutableStateOf<List<com.louay.storepos.data.backup.FolderBackup>?>(null)
    }
    var restoring by remember { mutableStateOf(false) }

    // The Settings folder picker, verbatim (SettingsScreen): ONE pick
    // grants a persistable read/write permission on that folder only —
    // no broad storage permission is requested here either.
    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(uri, flags)
                    val name = androidx.documentfile.provider.DocumentFile
                        .fromTreeUri(context, uri)?.name ?: "مجلد مختار"
                    container.settingsRepository.setAutoBackupFolder(uri.toString(), name)
                    // 1.5.1: look inside BEFORE the first write — a
                    // folder that already holds our backups (the
                    // new-phone case) offers its newest restorable
                    // copy instead of being silently rotated over.
                    val existing = container.autoBackupManager
                        .listFolderBackups(uri.toString())
                    // Produce a first auto-backup in the new folder right away.
                    container.dataChangeBus.ping()
                    existing
                }.onSuccess { existing ->
                    when {
                        existing.any { !it.encrypted } -> foundBackups = existing
                        existing.isNotEmpty() -> {
                            // Only encrypted copies: those need the
                            // backup password, which lives in Settings —
                            // say exactly where and stay on this step
                            // (the owner continues with «لاحقاً»).
                            error = "وجدنا نسخًا احتياطية مشفرة في المجلد — " +
                                "يمكنك استعادتها من الإعدادات ← النسخ الاحتياطي"
                        }
                        else -> container.settingsRepository.markBackupIntroDone()
                    }
                }.onFailure {
                    error = "تعذّر اعتماد هذا المجلد"
                }
            }
        }
    }

    // The AuthScreen stage (v4): the full-bleed caramel gradient, a sand
    // disc, and the paper card floating on it.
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
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Backup,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "النسخ الاحتياطي",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.height(28.dp))

            PremiumCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    SectionHeader("مجلد النسخ الاحتياطي")
                    // 1.5 A2: three short bullets that carry the real
                    // stakes (the 1.3.0 lesson: an owner who never picks
                    // a folder loses everything on an accidental delete).
                    Text(
                        "• إذا حذفت التطبيق بالخطأ أو تعطّل هاتفك، تبقى بياناتك محفوظة في هذا المجلد ويمكنك استرجاعها كاملة.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "• النسخ تلقائي بالكامل: تُحفظ نسخة جديدة عند كل عملية، دون أن تفعل شيئًا.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "• اختر مجلدًا ظاهرًا يسهل عليك الوصول إليه، مثل مجلد «التنزيلات».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    GradientButton(
                        text = "اختيار مجلد النسخ الاحتياطي",
                        onClick = { folderPickerLauncher.launch(null) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            scope.launch { container.settingsRepository.markBackupIntroDone() }
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(
                            "لاحقاً",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // 1.5 A2: «لاحقاً» must not read as "never" — name
                    // the exact place the step can be completed later.
                    Text(
                        "يمكنك إكمال هذا لاحقاً من الإعدادات ← النسخ الاحتياطي",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
            Spacer(Modifier.height(Spacing.lg))
        }

        // 1.5.1: the picked folder already holds our backups — offer
        // the newest restorable one right here, before the app starts
        // writing its own rotation into the folder. Restoring goes
        // through BackupRepository.importFrom, the exact Settings
        // restore path; the step is marked answered only after the
        // owner decides.
        if (foundBackups != null) {
            val found = foundBackups!!
            val latest = found.firstOrNull { !it.encrypted }
            if (latest != null) {
                AppDialog(
                    onDismissRequest = { /* answered by the two actions below */ },
                    title = "نسخ احتياطية موجودة",
                    message = "وجدنا ${found.size} نسخة احتياطية في هذا المجلد. " +
                        "هل تريد استعادة الأحدث منها الآن؟",
                    confirmText = if (restoring) "جارٍ الاستعادة…" else "استعادة الأحدث",
                    confirmEnabled = !restoring,
                    dismissText = "ابدأ من الصفر",
                    onDismiss = {
                        foundBackups = null
                        scope.launch { container.settingsRepository.markBackupIntroDone() }
                    },
                    onConfirm = {
                        restoring = true
                        scope.launch {
                            runCatching { container.backupRepository.importFrom(latest.uri) }
                                .onSuccess {
                                    container.dataChangeBus.ping()
                                    foundBackups = null
                                    container.settingsRepository.markBackupIntroDone()
                                }
                                .onFailure {
                                    restoring = false
                                    foundBackups = null
                                    error = "تعذّرت الاستعادة — يمكنك المحاولة من " +
                                        "الإعدادات ← النسخ الاحتياطي"
                                    container.settingsRepository.markBackupIntroDone()
                                }
                        }
                    }
                )
            }
        }
    }
}
