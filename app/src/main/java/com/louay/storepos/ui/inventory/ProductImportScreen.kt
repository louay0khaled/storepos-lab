package com.louay.storepos.ui.inventory

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.louay.storepos.AppContainer
import com.louay.storepos.data.repo.ImportAction
import com.louay.storepos.data.repo.ImportPreview
import com.louay.storepos.data.repo.ImportResult
import com.louay.storepos.ui.designsystem.AnimatedIconButton
import com.louay.storepos.ui.designsystem.ArtisanBottomBar
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.SandButton
import com.louay.storepos.ui.designsystem.WarmCard
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.launch

/** The import flow's phases — one screen, explicit states, no navigation surprises. */
private sealed interface ImportPhase {
    data object Idle : ImportPhase
    data object Parsing : ImportPhase
    data class Preview(val preview: ImportPreview) : ImportPhase
    data object Applying : ImportPhase
    data class Done(val result: ImportResult) : ImportPhase
    data class Failed(val message: String) : ImportPhase
}

private const val XLSX_MIME =
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

/** The F switch colors: sand track off / terracotta on, paper-cream thumbs. */
@Composable
private fun artisanSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedBorderColor = Color.Transparent,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedThumbColor = MaterialTheme.colorScheme.surface,
    uncheckedBorderColor = Color.Transparent
)

/** Dashed warm border for the drop-zone card (drawn, not a BorderStroke). */
private fun Modifier.dashedWarmBorder(color: Color): Modifier = drawBehind {
    val stroke = Stroke(
        width = 1.5.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
    )
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(28.dp.toPx(), 28.dp.toPx()),
        style = stroke
    )
}

/** One plan-count card of the preview summary: tinted by verdict kind. */
@Composable
private fun ImportStatCard(
    label: String,
    value: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = container
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = content.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = content,
                maxLines = 1
            )
        }
    }
}

/**
 * استيراد المنتجات من إكسل (v1.11): pick a file → parse + plan against the
 * live catalog → per-row preview (إنشاء/تحديث/تخطٍّ مع السبب) → confirm →
 * ONE transaction. Design v4 skin («دافئ حرفي»): large Baloo title, a sand
 * dashed drop-zone card, tinted plan-count cards (جديد peach / تحديث olive
 * / تخطٍّ sand / خطأ brick), paper verdict rows, confirm in the attached
 * deep-earth ArtisanBottomBar. The stock of existing products is never
 * touched unless the owner explicitly enables the replacement toggle
 * (default OFF).
 */
@Composable
fun ProductImportScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // v1.3: preview prices are canonical OLD after parse — render them in
    // the shop's display denomination like every other figure.
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    var phase by remember { mutableStateOf<ImportPhase>(ImportPhase.Idle) }
    var replaceStock by remember { mutableStateOf(false) }
    var templateBusy by remember { mutableStateOf(false) }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            phase = ImportPhase.Parsing
            scope.launch {
                runCatching { container.productImporter.readAndPlan(uri) }
                    .onSuccess { preview ->
                        phase = if (preview.rows.isEmpty()) {
                            ImportPhase.Failed("الملف لا يحتوي على أي صف منتجات تحت العناوين")
                        } else {
                            ImportPhase.Preview(preview)
                        }
                    }
                    .onFailure { e ->
                        phase = ImportPhase.Failed(e.message ?: "تعذّرت قراءة الملف")
                    }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnimatedIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Spacer(Modifier.weight(1f))
        }
        Text(
            "استيراد المنتجات من إكسل",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(12.dp))

        when (val current = phase) {
            ImportPhase.Idle -> {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Drop-zone: sand card with a dashed warm border.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .dashedWarmBorder(MaterialTheme.colorScheme.outline)
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.FileUpload, contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        PrimaryButton(
                            text = "اختيار ملف إكسل",
                            icon = Icons.Filled.FileUpload,
                            onClick = {
                                fileLauncher.launch(arrayOf(XLSX_MIME, "application/octet-stream"))
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    SandButton(
                        text = if (templateBusy) "جارٍ إنشاء القالب…" else "تنزيل قالب الاستيراد",
                        icon = Icons.Filled.FileDownload,
                        enabled = !templateBusy,
                        onClick = {
                            templateBusy = true
                            scope.launch {
                                runCatching { container.exportRepository.exportImportTemplate() }
                                    .onSuccess { exported ->
                                        Toast.makeText(
                                            context,
                                            "تم حفظ القالب في ${exported.downloadsLabel}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        val intent =
                                            container.exportRepository.shareIntent(exported.file)
                                        context.startActivity(
                                            android.content.Intent.createChooser(
                                                intent, "مشاركة قالب الاستيراد"
                                            )
                                        )
                                    }
                                    .onFailure {
                                        Toast.makeText(
                                            context,
                                            "فشل إنشاء القالب: ${it.message}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                templateBusy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            ImportPhase.Parsing, ImportPhase.Applying -> {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (current == ImportPhase.Parsing) "جارٍ قراءة الملف…"
                        else "جارٍ تنفيذ الاستيراد…"
                    )
                }
            }

            is ImportPhase.Preview -> {
                val preview = current.preview
                Column(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ImportStatCard(
                                "جديد", Numbers.int(preview.createCount),
                                container = MaterialTheme.colorScheme.primaryContainer,
                                content = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            ImportStatCard(
                                "تحديث", Numbers.int(preview.updateCount),
                                container = MaterialTheme.colorScheme.tertiaryContainer,
                                content = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            ImportStatCard(
                                "يُتخطّى", Numbers.int(preview.skipCount),
                                container = MaterialTheme.colorScheme.surfaceContainer,
                                content = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            ImportStatCard(
                                "خطأ",
                                Numbers.int(preview.rows.count { it.parsed.error != null }),
                                container = MaterialTheme.colorScheme.errorContainer,
                                content = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        WarmCard(Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "استبدال كميات الموجود",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = replaceStock,
                                    onCheckedChange = { replaceStock = it },
                                    colors = artisanSwitchColors()
                                )
                            }
                        }
                    }
                    LazyColumn(
                        Modifier.weight(1f).padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(preview.rows, key = { it.parsed.rowNumber }) { row ->
                            ImportPreviewRowCard(row, displayUnit)
                        }
                    }
                    ArtisanBottomBar(Modifier.fillMaxWidth()) {
                            SandButton(
                                text = "إلغاء",
                                onClick = { phase = ImportPhase.Idle }
                            )
                            PrimaryButton(
                                text = "تأكيد الاستيراد (${Numbers.int(preview.applicableCount)} صف)",
                                enabled = preview.applicableCount > 0,
                                onClick = {
                                    phase = ImportPhase.Applying
                                    scope.launch {
                                        runCatching {
                                            container.productImporter.apply(preview, replaceStock)
                                        }
                                            .onSuccess { phase = ImportPhase.Done(it) }
                                            .onFailure { e ->
                                                phase = ImportPhase.Failed(
                                                    e.message ?: "فشل تنفيذ الاستيراد"
                                                )
                                            }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                    }
                }
            }

            is ImportPhase.Done -> {
                val result = current.result
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                    Text(
                        "اكتمل الاستيراد",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "أُنشئ ${Numbers.int(result.created)} منتج، وحُدّث " +
                            "${Numbers.int(result.updated)}، وتُخطّي ${Numbers.int(result.skipped)}.",
                        style = MaterialTheme.typography.bodyLarge
                    )
                    if (result.categoriesCreated.isNotEmpty()) {
                        Text(
                            "فئات جديدة أُنشئت: ${result.categoriesCreated.joinToString("، ")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (result.pegsSet > 0 || result.pegsCleared > 0) {
                        Text(
                            "روابط الدولار: عُيّن ${Numbers.int(result.pegsSet)}، " +
                                "وأُلغي ${Numbers.int(result.pegsCleared)}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    PrimaryButton(
                        text = "تم",
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            is ImportPhase.Failed -> {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.errorContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.ErrorOutline, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                    Text(
                        "تعذّر الاستيراد",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(current.message, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "لم يُكتب أي شيء في منتجاتك.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PrimaryButton(
                        text = "حاول مجددًا",
                        onClick = { phase = ImportPhase.Idle },
                        modifier = Modifier.fillMaxWidth()
                    )
                    SandButton(
                        text = "رجوع",
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/** One preview row: verdict icon in a tonal circle + name + the reason/note line. */
@Composable
private fun ImportPreviewRowCard(
    row: com.louay.storepos.data.repo.ImportPreviewRow,
    displayUnit: DisplayUnit
) {
    val parsed = row.parsed
    val (icon, verdict) = when (row.action) {
        ImportAction.CREATE -> Icons.Filled.FileUpload to "إنشاء جديد"
        ImportAction.UPDATE -> Icons.Filled.Update to "تحديث"
        ImportAction.SKIP -> Icons.Filled.SkipNext to "تخطٍّ"
    }
    val hasError = parsed.error != null
    val iconContainer = when {
        hasError -> MaterialTheme.colorScheme.errorContainer
        row.action == ImportAction.CREATE -> MaterialTheme.colorScheme.primaryContainer
        row.action == ImportAction.UPDATE -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val iconContent = when {
        hasError -> MaterialTheme.colorScheme.onErrorContainer
        row.action == ImportAction.CREATE -> MaterialTheme.colorScheme.onPrimaryContainer
        row.action == ImportAction.UPDATE -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    WarmCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconContent, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    parsed.name ?: "صف ${Numbers.int(parsed.rowNumber)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                val detail = when (row.action) {
                    ImportAction.SKIP -> row.note
                    else -> buildString {
                        append(verdict)
                        parsed.quantity?.let { append(" — الكمية: ${Numbers.qty(it)}") }
                        parsed.sellPrice?.let { append(" — البيع: ${Currency.displayMoney(it, displayUnit)}") }
                        parsed.barcode?.let { append(" — $it") }
                        if (row.note.isNotEmpty()) append(" — ${row.note}")
                    }
                }
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.action == ImportAction.SKIP) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Text(
                "صف ${Numbers.int(parsed.rowNumber)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
