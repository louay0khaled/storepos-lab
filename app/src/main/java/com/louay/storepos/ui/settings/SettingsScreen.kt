package com.louay.storepos.ui.settings

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.ui.activation.ActivationSheet
import com.louay.storepos.ui.activation.licenseStatusLabel
import com.louay.storepos.ui.auth.IdentityRequiredSheet
import com.louay.storepos.ui.auth.rememberIdentityGate
import com.louay.storepos.data.session.LicenseStatus
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.data.session.ThemeMode
import com.louay.storepos.data.session.ThermalPrinterSettings
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.AppDialogKind
import com.louay.storepos.ui.designsystem.AnimatedIconButton
import com.louay.storepos.ui.designsystem.BrandMark
import com.louay.storepos.ui.designsystem.GradientButton
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.SandButton
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.ui.theme.LocalSemanticColors
import com.louay.storepos.ui.designsystem.LogoImage
import com.louay.storepos.ui.navigation.BOTTOM_BAR_SHORTCUT_CATALOG
import com.louay.storepos.ui.navigation.DEFAULT_BOTTOM_BAR_SHORTCUT_KEYS
import com.louay.storepos.ui.navigation.decodeBottomBarShortcuts
import com.louay.storepos.ui.navigation.encodeBottomBarShortcutKeys
import androidx.compose.material3.OutlinedTextField
import com.louay.storepos.ui.designsystem.PremiumTextField
import com.louay.storepos.ui.designsystem.LocalAnimationsEnabled
import com.louay.storepos.ui.designsystem.PressSpec
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.rememberAppVersionName
import com.louay.storepos.util.BiometricAuth
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.ImageStore
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.RateQuote
import com.louay.storepos.util.ShopShortcut
import com.louay.storepos.util.ThermalPrinter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private enum class PinAction { SET, CHANGE, REMOVE }

/**
 * USD rate-fetch test state (v1.2, Phase-0 prototype): idle shows the
 * last persisted quote (if any); failure carries the fetcher's Arabic
 * reason verbatim — failures are shown, never swallowed.
 */
private sealed interface RateFetchUiState {
    data object Idle : RateFetchUiState
    data object Loading : RateFetchUiState
    data class Success(val quote: RateQuote) : RateFetchUiState
    data class Failure(val reason: String) : RateFetchUiState
}

/** AI assistant «اختبار الاتصال» state (Gemini Wave 1). */
private sealed interface AiTestUiState {
    data object Idle : AiTestUiState
    data object Loading : AiTestUiState
    data class Success(val reply: String) : AiTestUiState
    data class Failure(val reason: String) : AiTestUiState
}

// ---------------------------------------------------------------------------
// 1.5 design round — Settings structure: the nine sections as an accordion
// with a sticky index chip row, in-screen search over the Arabic row/block
// labels, and deep links that land the owner AT a section. Presentation and
// navigation structure only — every setting's storage, keys, defaults and
// behavior are exactly what they were on the old endless scroll.
// ---------------------------------------------------------------------------

/** The nine Settings sections, in the screen's own order. */
enum class SettingsSectionId {
    SHOP, APPEARANCE, SECURITY, SOUNDS, BACKUP, PRINTER, EXCHANGE, ASSISTANT, KIOSK, ABOUT
}

/**
 * Deep-link intent holder for Settings. Any surface that routes the owner
 * into Settings «at a section» (gate cards, wizards…) calls [request] with
 * the target section right before navigating here; [SettingsScreen]
 * consumes the pending target once on entry — expanding that section and
 * scrolling it into view. No pending target → plain Settings, as before.
 */
object SettingsDeepLink {
    private var pending by mutableStateOf<SettingsSectionId?>(null)

    fun request(section: SettingsSectionId) {
        pending = section
    }

    internal fun consume(): SettingsSectionId? {
        val target = pending
        pending = null
        return target
    }
}

/** The normalized Settings search query broadcast to rows/blocks ("" = idle). */
private val LocalSettingsSearchQuery = compositionLocalOf { "" }

/**
 * Search normalization for Arabic labels: folds ة→ه, the alef forms
 * (أ/إ/آ/ٱ) → ا, ى→ي, ؤ→و, ئ→ي, and strips tatweel and harakat — so
 * «طابعه» finds «الطابعة» and «اعدادات» style typing still lands.
 */
private fun normalizeSettingsSearch(raw: String): String =
    raw.lowercase()
        .replace('ة', 'ه')
        .replace('أ', 'ا')
        .replace('إ', 'ا')
        .replace('آ', 'ا')
        .replace('ٱ', 'ا')
        .replace('ى', 'ي')
        .replace('ؤ', 'و')
        .replace('ئ', 'ي')
        .replace("ـ", "")
        .replace(Regex("[\u064B-\u065F\u0670]"), "")
        .trim()

/** True when every whitespace-separated query token appears in [label]. */
private fun settingsSearchMatches(label: String, normalizedQuery: String): Boolean {
    if (normalizedQuery.isBlank()) return true
    val haystack = normalizeSettingsSearch(label)
    return normalizedQuery.split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .all { token -> haystack.contains(token) }
}

/**
 * Search gate for a whole block inside a section (a fields group, a radio
 * block, a buttons block…): composed only while idle, or while any of its
 * [labels] matches the active query. Rows gate themselves by their own
 * label (see V3SettingsRow); sections gate by their keyword union.
 */
@Composable
private fun SettingsSearchBlock(
    labels: List<String>,
    content: @Composable () -> Unit
) {
    val activeQuery = LocalSettingsSearchQuery.current
    if (labels.any { settingsSearchMatches(it, activeQuery) }) content()
}

/** One Settings section: identity, caption, search keyword union, body. */
private class SettingsSectionDef(
    val id: SettingsSectionId,
    val caption: String,
    val searchLabels: List<String>,
    val content: @Composable ColumnScope.() -> Unit
)

// ---------------------------------------------------------------------------
// Design v4 settings anatomy («دافئ حرفي»): Baloo section captions, ONE
// grouped paper WarmCard per section, 56dp rows (sand squircle icon +
// Baloo SemiBold label + control). Labels and values only — no prose.
// ---------------------------------------------------------------------------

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

/**
 * One accordion section (1.5): the v4 caption becomes a tappable header
 * row (caption + rotating chevron); the grouped paper WarmCard shows only
 * while expanded. The header is a real control, not a label (owner report
 * on build #105: the accordion was invisible on device): the whole row is
 * a ≥48dp touch target riding the shared PressSpec press spring — the
 * exact WarmCard wiring (interaction source + animatedPress, no ripple) —
 * and the chevron is larger, full-strength onSurface, and ROTATES on that
 * same spring (rotation only: the card itself appears with no size
 * animation, keeping LazyColumn measurement stable). The chevron's
 * direction is the state cue: pointing down = collapsed/can open,
 * flipped up = open. While searching, expansion is forced by the caller
 * and the chevron is hidden ([showChevron] = false) — headers are inert
 * then.
 */
@Composable
private fun V3SettingsSection(
    caption: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    showChevron: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val animationsOn = LocalAnimationsEnabled.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (animationsOn) {
            spring(
                dampingRatio = PressSpec.DampingRatio,
                stiffness = PressSpec.Stiffness
            )
        } else {
            snap()
        },
        label = "settingsSectionChevron"
    )
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .then(
                    if (showChevron) {
                        Modifier
                            .animatedPress(interaction, pressedScale = PressSpec.Card)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = onToggle
                            )
                    } else {
                        Modifier
                    }
                )
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                caption,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = ThmanyahFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (showChevron) {
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "طيّ القسم" else "توسيع القسم",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(26.dp)
                        .rotate(chevronRotation)
                )
            }
        }
        if (expanded) {
            WarmCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp)
            ) {
                Column(content = content)
            }
        }
    }
}

@Composable
private fun V3SettingsDivider() {
    // While searching, the hairlines hide with their non-matching
    // neighbours — filtered results stack without orphaned separators.
    if (LocalSettingsSearchQuery.current.isNotBlank()) return
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        modifier = Modifier.padding(horizontal = Spacing.md)
    )
}

@Composable
private fun V3SettingsRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    searchable: Boolean = true,
    supportingText: String? = null,
    trailing: @Composable () -> Unit = {}
) {
    // Search gate: while a query is active, a row whose own Arabic label
    // doesn't match hides itself. [searchable] = false opts out — for rows
    // nested inside a SettingsSearchBlock that already gates as a unit.
    val activeQuery = LocalSettingsSearchQuery.current
    if (searchable && !settingsSearchMatches(label, activeQuery)) return
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.md, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        // A long VALUE text must never ride in [trailing]: unweighted
        // trailing children are measured before the weighted label, so a
        // long value (the license status sentence) claimed the whole row
        // and starved the label into a letter-by-letter vertical column
        // (owner screenshot on build 178). Rows with a long value pass it
        // as [supportingText] instead — the label keeps its natural
        // width and the value gets its own full-width line beneath it.
        if (supportingText != null) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = ThmanyahFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Text(
                    supportingText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = ThmanyahFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                modifier = Modifier.weight(1f)
            )
        }
        trailing()
    }
}

@Composable
private fun V3SettingsSwitchRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    searchable: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    V3SettingsRow(icon = icon, label = label, searchable = searchable) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = artisanSwitchColors()
        )
    }
}

/**
 * Picker hue per identity, read from the REAL scheme the picker applies
 * (1.5 — the old hand-typed hex list had drifted from the schemes: red
 * promised #D32F2F but applied #BA1A1A, blue #1E88E5 vs #1565C0…). The
 * swatch shows the light scheme's primary — the hue the owner picks.
 */
private fun themeSwatchColor(theme: com.louay.storepos.data.session.AppTheme): Color =
    com.louay.storepos.ui.theme.BrandIdentities.getValue(theme).exactLight?.primary
        ?: com.louay.storepos.ui.theme.BrandIdentities.getValue(theme).light.primary

/** The check-mark tint on a swatch: that scheme's own onPrimary. */
private fun themeSwatchOnColor(theme: com.louay.storepos.data.session.AppTheme): Color =
    com.louay.storepos.ui.theme.BrandIdentities.getValue(theme).exactLight?.onPrimary
        ?: com.louay.storepos.ui.theme.BrandIdentities.getValue(theme).light.onPrimary

private fun themeArabicName(theme: com.louay.storepos.data.session.AppTheme): String = when (theme) {
    com.louay.storepos.data.session.AppTheme.EXPRESSIVE -> "أزرق عصري"
    com.louay.storepos.data.session.AppTheme.WARM_ARTISAN -> "دافئ حرفي"
    com.louay.storepos.data.session.AppTheme.RAINBOW_RED -> "أحمر"
    com.louay.storepos.data.session.AppTheme.RAINBOW_ORANGE -> "برتقالي"
    com.louay.storepos.data.session.AppTheme.RAINBOW_YELLOW -> "أصفر"
    com.louay.storepos.data.session.AppTheme.RAINBOW_GREEN -> "أخضر"
    com.louay.storepos.data.session.AppTheme.RAINBOW_BLUE -> "أزرق"
    com.louay.storepos.data.session.AppTheme.RAINBOW_INDIGO -> "نيلي"
    com.louay.storepos.data.session.AppTheme.RAINBOW_VIOLET -> "بنفسجي"
}

/**
 * One cell of the «لون التطبيق» grid (1.4-dev.7): a 44dp hue disc — ringed
 * in the theme's own color when selected, check-marked — over its Arabic
 * name. The base identity's cell carries the «الأساسي» marker.
 */
@Composable
private fun ThemeSwatchCell(
    theme: com.louay.storepos.data.session.AppTheme,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val hue = themeSwatchColor(theme)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .then(
                    if (selected) Modifier.border(2.5.dp, hue, CircleShape)
                    else Modifier
                )
                .padding(4.dp)
                .clip(CircleShape)
                .background(hue),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "مختار",
                    tint = themeSwatchOnColor(theme),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            themeArabicName(theme),
            style = com.louay.storepos.ui.designsystem.ChipTextStyle,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
        if (theme == com.louay.storepos.data.session.AppTheme.EXPRESSIVE) {
            Text(
                "الأساسي",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** In-card subhead for a block inside a grouped section card (Baloo, v4). */
@Composable
private fun V3BlockTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(fontFamily = ThmanyahFamily),
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * Settings — design v4 composition («دافئ حرفي»): large Baloo title,
 * then the ordered sections (المحل، المظهر، الأمان، الأصوات، النسخ
 * الاحتياطي، الطابعة، سعر الصرف، حول التطبيق) as grouped paper
 * WarmCards of 56dp sand-squircle rows. EVERY
 * control from the dev.6 page survives with its exact behavior; the ONLY
 * long-gone removal remains the v1.5 cloud-share backup card (superseded
 * by the automatic folder backup) — manual file export/import stays, it
 * is the restore path.
 *
 * 1.5 structure (this round): the sections render as an ACCORDION in a
 * LazyColumn (one item per section; bodies unchanged) under a fixed
 * header carrying an in-screen search over the Arabic labels and a
 * sticky section-index chip row. Expanded state is session-remembered;
 * search forces matching sections open and hides non-matching rows and
 * blocks (see LocalSettingsSearchQuery); [SettingsDeepLink] can land
 * the owner directly at a section.
 */
@Composable
fun SettingsScreen(container: AppContainer) {
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    val themeMode by container.settingsRepository.themeMode
        .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
    // 1.4-dev.7 — chosen identity: base WARM_ARTISAN + 7 rainbow accents.
    val appTheme by container.settingsRepository.appTheme
        .collectAsStateWithLifecycle(initialValue = com.louay.storepos.data.session.AppTheme.EXPRESSIVE)
    val securityEnabled by container.settingsRepository.securityEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val biometricEnabled by container.settingsRepository.biometricEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    // v1.10 — auto-backup + sound/motion settings state.
    val autoBackupEnabled by container.settingsRepository.autoBackupEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    val autoBackupFolderName by container.settingsRepository.autoBackupFolderName
        .collectAsStateWithLifecycle(initialValue = "")
    val lastAutoBackupAt by container.settingsRepository.lastAutoBackupAt
        .collectAsStateWithLifecycle(initialValue = 0L)
    val autoBackupStatus by container.settingsRepository.autoBackupStatus
        .collectAsStateWithLifecycle(initialValue = 0)
    val soundEnabled by container.settingsRepository.soundEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    // v1.2 — chosen sound pack (0 = «احترافية هادئة», 1 = «كاشير كلاسيكية», 2 = «واقعية»).
    val soundPack by container.settingsRepository.soundPack
        .collectAsStateWithLifecycle(initialValue = 0)
    val animationsEnabled by container.settingsRepository.animationsEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    // Bottom-bar customization (owner orders 2026-11-02), «المظهر» section.
    val bottomBarVisible by container.settingsRepository.bottomBarVisible
        .collectAsStateWithLifecycle(initialValue = true)
    val bottomBarLiveSwitch by container.settingsRepository.bottomBarLiveSwitch
        .collectAsStateWithLifecycle(initialValue = true)
    val bottomBarLongPressMs by container.settingsRepository.bottomBarLongPressMs
        .collectAsStateWithLifecycle(
            initialValue = SettingsRepository.DEFAULT_BOTTOM_BAR_LONG_PRESS_MS
        )
    val bottomBarLensEnabled by container.settingsRepository.bottomBarLensEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    // The owner's ordered bar shortcuts (2026-11-02 refinement): the
    // stored encoded string, its resolved form for the «المظهر»
    // editor, and which picker the editor asked for (null = closed,
    // -1 = «add», >= 0 = «replace the shortcut at this index»).
    val bottomBarShortcutsEncoded by container.settingsRepository.bottomBarShortcutsEncoded
        .collectAsStateWithLifecycle(initialValue = "")
    val bottomBarShortcuts = decodeBottomBarShortcuts(bottomBarShortcutsEncoded)
    var shortcutPickerTarget by remember { mutableStateOf<Int?>(null) }
    val thermal by container.settingsRepository.thermalPrinter
        .collectAsStateWithLifecycle(initialValue = ThermalPrinterSettings())
    // v1.2 (Phase-0) — USD rate-fetch prototype state.
    val lastRateQuote by container.settingsRepository.lastRateQuote
        .collectAsStateWithLifecycle(initialValue = null)
    // v1.2-dev.2 — automatic refresh: the owner's on/off preference and
    // the cached quote's provenance («يدوي» / «تلقائي»).
    val rateAutoRefresh by container.settingsRepository.rateAutoRefresh
        .collectAsStateWithLifecycle(initialValue = true)
    // v1.2-dev.3 — dual-currency master switch (default OFF).
    val usdEnabled by container.settingsRepository.usdEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    // v1.3 — display denomination («عملة العرض»), default NEW lira.
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val lastRateSource by container.settingsRepository.lastRateSource
        .collectAsStateWithLifecycle(initialValue = "")
    var rateFetchState by remember { mutableStateOf<RateFetchUiState>(RateFetchUiState.Idle) }
    // v1.3-dev.5 — Telegram cloud backup state.
    val cloudEnabled by container.settingsRepository.cloudEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val cloudBotUsername by container.settingsRepository.cloudBotUsername
        .collectAsStateWithLifecycle(initialValue = "")
    val cloudOwnerName by container.settingsRepository.cloudOwnerName
        .collectAsStateWithLifecycle(initialValue = "")
    val cloudChatId by container.settingsRepository.cloudChatId
        .collectAsStateWithLifecycle(initialValue = 0L)
    val cloudKeyB64 by container.settingsRepository.cloudKeyB64
        .collectAsStateWithLifecycle(initialValue = "")
    val cloudLastOkAt by container.settingsRepository.cloudLastOkAt
        .collectAsStateWithLifecycle(initialValue = 0L)
    val cloudLastError by container.settingsRepository.cloudLastError
        .collectAsStateWithLifecycle(initialValue = "")
    // AI assistant (Gemini BYOK, Wave 1) — settings state. The key draft
    // is null while untouched (the field then mirrors the stored key);
    // «حفظ» writes it and clears the draft. The stored key NEVER leaves
    // this screen except to GeminiClient — backups whitelist their
    // fields and cannot see it (see SettingsRepository Keys note).
    val aiEnabled by container.settingsRepository.aiEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val aiStoredKey by container.settingsRepository.aiApiKey
        .collectAsStateWithLifecycle(initialValue = "")
    val aiStoredModel by container.settingsRepository.aiModel
        .collectAsStateWithLifecycle(initialValue = SettingsRepository.DEFAULT_AI_MODEL)
    val aiRequestsToday by container.settingsRepository.aiRequestsToday
        .collectAsStateWithLifecycle(initialValue = 0)
    var aiKeyDraft by remember { mutableStateOf<String?>(null) }
    var aiModelDraft by remember { mutableStateOf<String?>(null) }
    var aiShowAdvanced by remember { mutableStateOf(false) }
    var aiTestState by remember { mutableStateOf<AiTestUiState>(AiTestUiState.Idle) }
    var showAiWizard by remember { mutableStateOf(false) }
    var showCloudLink by remember { mutableStateOf(false) }
    var showCloudRestore by remember { mutableStateOf(false) }
    var showCloudPasswordChange by remember { mutableStateOf(false) }
    // Manual-restore detour for encrypted .spcb files picked by hand.
    var pendingCloudBytes by remember { mutableStateOf<ByteArray?>(null) }
    var cloudFilePassword by remember { mutableStateOf("") }
    var cloudFilePasswordError by remember { mutableStateOf<String?>(null) }
    // 1.5.1 (C): the auto-backup folder is finally READ — our backups
    // found inside it (scan in AutoBackupManager), refreshed when the
    // folder changes and after every auto-backup write (a restore pings
    // the bus, which rewrites the folder copy and moves
    // lastAutoBackupAt, so the list follows restores too).
    val autoBackupTreeUri by container.settingsRepository.autoBackupTreeUri
        .collectAsStateWithLifecycle(initialValue = "")
    var folderBackups by remember {
        mutableStateOf<List<com.louay.storepos.data.backup.FolderBackup>>(emptyList())
    }
    // Set right after a folder pick that found existing backups:
    // the «استعادة الأحدث؟» prompt (null = closed).
    var folderPickFound by remember {
        mutableStateOf<List<com.louay.storepos.data.backup.FolderBackup>?>(null)
    }
    LaunchedEffect(autoBackupTreeUri, lastAutoBackupAt) {
        folderBackups = if (autoBackupTreeUri.isBlank()) {
            emptyList()
        } else {
            container.autoBackupManager.listFolderBackups(autoBackupTreeUri)
        }
    }
    // 1.5.1 (A/T4): POS tile density — «مدمجة» default, «مريحة» = the
    // pre-1.5.1 rich tile, chosen in «المظهر».
    val posDensity by container.settingsRepository.posTileDensity
        .collectAsStateWithLifecycle(
            initialValue = com.louay.storepos.data.session.PosTileDensity.COMPACT
        )
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val appVersion = rememberAppVersionName()
    var exportingAll by remember { mutableStateOf(false) }
    // 1.5.1 (D): manual update check — the «حول التطبيق» row bumps the
    // container counter; UpdatePromptHost runs the unthrottled check
    // and either shows its usual offer or reports the no-offer outcome
    // back through the container for the confirmation below.
    var updateCheckBusy by remember { mutableStateOf(false) }
    val manualUpdateOutcome by container.manualUpdateCheckOutcome
        .collectAsStateWithLifecycle()
    LaunchedEffect(manualUpdateOutcome) {
        when (manualUpdateOutcome) {
            com.louay.storepos.update.ManualUpdateOutcome.UpToDate -> {
                updateCheckBusy = false
                container.manualUpdateCheckOutcome.value = null
                snackbar.showSnackbar("أنت على أحدث نسخة — الإصدار $appVersion هو الأحدث")
            }
            com.louay.storepos.update.ManualUpdateOutcome.Unreachable -> {
                updateCheckBusy = false
                container.manualUpdateCheckOutcome.value = null
                snackbar.showSnackbar("تعذّر التحقق الآن — تحقق من الاتصال وحاول مجددًا")
            }
            com.louay.storepos.update.ManualUpdateOutcome.OfferShown -> {
                // The update prompt itself is the surface — just
                // re-enable the row.
                updateCheckBusy = false
                container.manualUpdateCheckOutcome.value = null
            }
            null -> Unit
        }
    }

    var storeName by remember { mutableStateOf("") }
    var ownerPhone by remember { mutableStateOf("") }
    var profileLoaded by remember { mutableStateOf(false) }
    var profileError by remember { mutableStateOf<String?>(null) }
    // M1: a shop-identity edit that would change the activation identity
    // (license has history) waits on this confirm dialog before saving.
    var showProfileIdentityConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(session) {
        val s = session
        if (s != null && !profileLoaded) {
            storeName = s.storeName
            ownerPhone = s.ownerPhone
            profileLoaded = true
        }
    }

    var pinAction by remember { mutableStateOf<PinAction?>(null) }
    // Subscription (activation system): status line + the shared sheet.
    val licenseStatus by container.licenseManager.state.collectAsStateWithLifecycle()
    val identityGate = rememberIdentityGate()
    var showActivation by remember { mutableStateOf(false) }
    // Set when the security switch was flipped ON with no PIN yet: after the
    // owner completes the create-PIN dialog, the switch turns itself on.
    var enableSecurityAfterPinSet by remember { mutableStateOf(false) }

    // ---- Home-screen shortcut (v1.9.2) ----
    // Best-effort refresh of the pinned shortcut after name/logo changes,
    // and the pin action itself. All silent-on-failure (see ShopShortcut).
    var pinningShortcut by remember { mutableStateOf(false) }
    fun shortcutLogoBitmap(logoPath: String): android.graphics.Bitmap? =
        if (logoPath.isBlank()) null
        else ImageStore.decodeSampled(logoPath, 192)
    fun refreshShopShortcut(name: String, logoPath: String) {
        scope.launch {
            val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { shortcutLogoBitmap(logoPath) }.getOrNull()
            }
            ShopShortcut.update(context, name, bmp)
        }
        // v1.10: name/logo changes are data changes — the auto-backup
        // snapshot (which carries the profile + logo) refreshes too.
        container.dataChangeBus.ping()
    }

    /** The «بيانات المحل» save itself (profile + shortcut + snackbar). */
    fun saveShopProfile() {
        scope.launch {
            container.sessionRepository.updateProfile(storeName.trim(), ownerPhone)
            refreshShopShortcut(storeName.trim(), session?.logoPath.orEmpty())
            snackbar.showSnackbar("تم حفظ بيانات المحل")
        }
    }
    fun pinShopShortcut() {
        val name = session?.storeName.orEmpty()
        val logoPath = session?.logoPath.orEmpty()
        pinningShortcut = true
        scope.launch {
            val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { shortcutLogoBitmap(logoPath) }.getOrNull()
            }
            val accepted = ShopShortcut.requestPin(context, name, bmp)
            snackbar.showSnackbar(
                if (accepted) "تم طلب تثبيت الاختصار"
                else "تعذّر طلب التثبيت — مشغّل الشاشة لا يدعمه"
            )
            pinningShortcut = false
        }
    }

    // ---- Owner logo (v1.9) ----
    var logoBusy by remember { mutableStateOf(false) }
    val logoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            logoBusy = true
            scope.launch {
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        container.imageStore.importLogo(uri)
                    }
                }.onSuccess { path ->
                    container.sessionRepository.setLogoPath(path)
                    refreshShopShortcut(session?.storeName.orEmpty(), path)
                    snackbar.showSnackbar("تم حفظ شعار المحل")
                }.onFailure {
                    snackbar.showSnackbar("تعذّر استيراد الشعار: ${it.message}")
                }
                logoBusy = false
            }
        }
    }

    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var showImportConfirm by remember { mutableStateOf(false) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            showImportConfirm = true
        }
    }

    // v1.10: SAF folder picker for the automatic backup. ONE pick grants a
    // persistable read/write permission on that folder only — the app
    // requests NO broad storage permission for this feature.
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
                    // 1.5.1: look inside the folder BEFORE the first
                    // write — if the owner pointed us at a folder that
                    // already holds our backups (the classic new-phone
                    // case), offer the newest one for restore instead
                    // of silently starting the rotation over it.
                    val found = container.autoBackupManager
                        .listFolderBackups(uri.toString())
                    // Produce a first auto-backup in the new folder right away.
                    container.dataChangeBus.ping()
                    if (found.isNotEmpty()) {
                        folderPickFound = found
                    } else {
                        snackbar.showSnackbar("تم اختيار المجلد")
                    }
                }.onFailure {
                    snackbar.showSnackbar("تعذّر اعتماد هذا المجلد: ${it.message}")
                }
            }
        }
    }

    // ---- Thermal printer picker (v1.6) ----
    var showPrinterPicker by remember { mutableStateOf(false) }
    var testingPrinter by remember { mutableStateOf(false) }
    fun persistThermal(updated: ThermalPrinterSettings) {
        scope.launch { container.settingsRepository.setThermalPrinter(updated) }
    }
    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showPrinterPicker = true
        } else {
            Toast.makeText(
                context,
                "يلزم منح إذن البلوتوث لاختيار الطابعة الحرارية",
                Toast.LENGTH_LONG
            ).show()
        }
    }
    fun openPrinterPicker() {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.BLUETOOTH_CONNECT
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            showPrinterPicker = true
        }
    }

    val current = session
    // Responsive pass (2026-10-30): on medium/expanded windows the whole
    // settings page reads as ONE centered column (max ~720dp) instead of
    // stretching edge to edge across a tablet; phones are untouched.
    val settingsSizeClass = com.louay.storepos.ui.theme.rememberSizeClass()

    // ---- 1.5 structure state: search, accordion, deep links ----
    // ALL browsing state on this screen (search text, expanded sections,
    // scroll position) is plain `remember` — deliberately NOT
    // rememberSaveable. The drawer navigates with popUpTo(saveState) +
    // restoreState, and rememberSaveable values ride exactly that
    // save/restore channel — so a saveable expanded-set came back intact
    // on every return (owner report on build #105: «الاقسام التي افتحها
    // لا تغلق لوحدها اذا خرجت من صفحة الاعدادات»). Plain remember lives
    // only in this destination's composition, which is disposed the
    // moment the owner leaves Settings — every visit therefore starts
    // fresh: search idle, only «المحل» expanded, list at the top. (The
    // scroll state is part of the same reset on purpose: a restored
    // offset was measured against the previously expanded layout and
    // would drop the owner mid-list among collapsed headers.) A pending
    // deep-link request still wins on arrival — the LaunchedEffect
    // below consumes it AFTER this fresh state initializes and expands
    // its target section.
    var searchQuery by remember { mutableStateOf("") }
    // 1.5.2 (committee item 8 — Android-style settings): null = the index
    // page (a row per section); a section id = that section's own page.
    // Search still renders every matching section inline, as before.
    var openSectionId by remember { mutableStateOf<SettingsSectionId?>(null) }
    val normalizedQuery = remember(searchQuery) { normalizeSettingsSearch(searchQuery) }
    val searching = normalizedQuery.isNotBlank()
    val listState = remember { LazyListState() }
    var expandedCsv by remember { mutableStateOf(SettingsSectionId.SHOP.name) }
    val expandedIds: Set<SettingsSectionId> = remember(expandedCsv) {
        expandedCsv.split(',')
            .mapNotNull { name ->
                runCatching { SettingsSectionId.valueOf(name.trim()) }.getOrNull()
            }
            .toSet()
    }
    fun setSectionExpanded(id: SettingsSectionId, expanded: Boolean) {
        val next = if (expanded) expandedIds + id else expandedIds - id
        expandedCsv = next.joinToString(",") { it.name }
    }

    // The nine sections as data: SAME bodies, SAME order, SAME controls —
    // only the emission changes (accordion items in a LazyColumn below).
    // Each section's searchLabels are the union of its rows'/blocks'
    // labels, used to decide section visibility while searching.
    val sections: List<SettingsSectionDef> = listOf(
        // ================= ١) المحل =================
        SettingsSectionDef(
            SettingsSectionId.SHOP, "المحل",
            listOf(
                "المحل", "بيانات المحل", "اسم المحل التجاري", "رقم هاتف صاحب المحل",
                "شعار المحل", "اختيار شعار من المعرض", "تغيير الشعار", "إزالة الشعار",
                "اختصار الشاشة الرئيسية", "تثبيت الاختصار", "الاشتراك والتفعيل"
            )
        ) {
                // ---- بيانات المحل ----
                SettingsSearchBlock(
                    listOf("بيانات المحل", "اسم المحل التجاري", "رقم هاتف صاحب المحل")
                ) {
                Column(
                    Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    V3BlockTitle("بيانات المحل")
                    PremiumTextField(
                        value = storeName,
                        onValueChange = { storeName = it; profileError = null },
                        label = "اسم المحل التجاري",
                        leadingIcon = Icons.Filled.Storefront
                    )
                    PremiumTextField(
                        value = ownerPhone,
                        onValueChange = { ownerPhone = Numbers.sanitizePhone(it); profileError = null },
                        label = "رقم هاتف صاحب المحل",
                        leadingIcon = Icons.Filled.Phone,
                        keyboardType = KeyboardType.Phone
                    )
                    profileError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    PrimaryButton(
                        text = "حفظ",
                        onClick = {
                            when {
                                storeName.isBlank() -> profileError = "أدخل اسم المحل التجاري"
                                !Numbers.isValidPhone(ownerPhone) ->
                                    profileError = "أدخل رقم هاتف صحيح (7 إلى 15 رقمًا)"
                                else -> {
                                    // M1: name + phone ARE the activation
                                    // identity. Once the license has any
                                    // history (a paid window, an expired
                                    // one, or a started trial against an
                                    // existing profile), changing them is
                                    // confirmed first; a first-time or
                                    // unchanged save goes straight through.
                                    val stored = current
                                    val changed = stored == null ||
                                        storeName.trim() != stored.storeName.trim() ||
                                        ownerPhone.trim() != stored.ownerPhone.trim()
                                    val licenseHasState = when (val s = licenseStatus) {
                                        is LicenseStatus.Active -> true
                                        is LicenseStatus.Expired -> true
                                        is LicenseStatus.Trial -> stored != null &&
                                            (stored.storeName.isNotBlank() || stored.ownerPhone.isNotBlank())
                                    }
                                    if (changed && licenseHasState) {
                                        showProfileIdentityConfirm = true
                                    } else {
                                        saveShopProfile()
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                }

                V3SettingsDivider()

                // ---- شعار المحل (v1.9) ----
                SettingsSearchBlock(
                    listOf("شعار المحل", "اختيار شعار من المعرض", "تغيير الشعار", "إزالة الشعار")
                ) {
                Column(
                    Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    V3BlockTitle("شعار المحل")
                    val logoPath = current?.logoPath.orEmpty()
                    if (logoPath.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LogoImage(
                                path = logoPath,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            Spacer(Modifier.width(Spacing.sm))
                            Column {
                                TextButton(
                                    enabled = !logoBusy,
                                    onClick = { logoLauncher.launch("image/*") }
                                ) { Text("تغيير الشعار") }
                                TextButton(
                                    enabled = !logoBusy,
                                    onClick = {
                                        scope.launch {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                runCatching { java.io.File(logoPath).delete() }
                                            }
                                            container.sessionRepository.setLogoPath("")
                                            refreshShopShortcut(session?.storeName.orEmpty(), "")
                                            snackbar.showSnackbar("تمت إزالة الشعار")
                                        }
                                    }
                                ) {
                                    Text("إزالة الشعار", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    } else {
                        GradientButton(
                            text = if (logoBusy) "جارٍ الاستيراد…" else "اختيار شعار من المعرض",
                            onClick = { logoLauncher.launch("image/*") },
                            enabled = !logoBusy,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                }

                V3SettingsDivider()

                // ---- اختصار الشاشة الرئيسية (v1.9.2) ----
                SettingsSearchBlock(
                    listOf("اختصار الشاشة الرئيسية", "اختصار باسم محلك", "تثبيت الاختصار")
                ) {
                Column(
                    Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    V3BlockTitle("اختصار باسم محلك على الشاشة الرئيسية")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val logoPath = current?.logoPath.orEmpty()
                        if (logoPath.isNotBlank()) {
                            LogoImage(
                                path = logoPath,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    // 1.5: scheme colors in every theme —
                                    // the old near-black + gold tile was a
                                    // leftover of the retired luxury identity.
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                BrandMark(
                                    modifier = Modifier.size(32.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.width(Spacing.sm))
                        Text(
                            current?.storeName?.takeIf { it.isNotBlank() } ?: "متجري POS",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (ShopShortcut.isSupported(context)) {
                        GradientButton(
                            text = if (pinningShortcut) "جارٍ الطلب…" else "تثبيت الاختصار",
                            onClick = { pinShopShortcut() },
                            enabled = !pinningShortcut,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            "مشغّل الشاشة الرئيسية (Launcher) في هاتفك لا يدعم تثبيت الاختصارات.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                }

                V3SettingsDivider()
                V3SettingsRow(
                    icon = Icons.Filled.WorkspacePremium,
                    label = "الاشتراك والتفعيل",
                    modifier = Modifier.clickable { identityGate.run(session?.hasProfile == true) { showActivation = true } },
                    supportingText = licenseStatusLabel(licenseStatus)
                )
            },

            // ================= ٢) المظهر =================
            SettingsSectionDef(
                SettingsSectionId.APPEARANCE, "المظهر",
                listOf(
                    "المظهر", "وضع العرض", "فاتح", "داكن", "حسب النظام",
                    "لون التطبيق", "الثيم", "دافئ حرفي", "أحمر", "برتقالي",
                    "أصفر", "أخضر", "أزرق", "نيلي", "بنفسجي",
                    "حركات الأيقونات والأزرار",
                    "كثافة شبكة نقطة البيع", "مدمجة", "مريحة", "شبكة المنتجات",
                    "الشريط السفلي", "إظهار الشريط السفلي",
                    "التبديل المباشر أثناء الزحلقة", "مدة الضغطة المطولة",
                    "عدسة التكبير أثناء الزحلقة",
                    "اختصارات الشريط السفلي", "إضافة اختصار", "استعادة الافتراضي"
                )
            ) {
                // وضع العرض (فاتح / داكن / حسب النظام).
                SettingsSearchBlock(
                    listOf("وضع العرض", "فاتح", "داكن", "حسب النظام")
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    V3BlockTitle("وضع العرض")
                    ThemeMode.entries.forEach { mode ->
                        val label = when (mode) {
                            ThemeMode.LIGHT -> "فاتح"
                            ThemeMode.DARK -> "داكن"
                            ThemeMode.SYSTEM -> "حسب النظام"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    scope.launch { container.settingsRepository.setThemeMode(mode) }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = themeMode == mode,
                                onClick = {
                                    scope.launch { container.settingsRepository.setThemeMode(mode) }
                                }
                            )
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                }

                V3SettingsDivider()

                // لون التطبيق (1.4-dev.7): الثيم الأساسي «دافئ حرفي» +
                // سبعة ألوان قوس قزح إضافية — اللون يلوّن التطبيق فقط،
                // والمستندات (PDF/حرارية/Excel) تبقى بهوية الأساسي دائمًا.
                SettingsSearchBlock(
                    listOf(
                        "لون التطبيق", "الثيم", "دافئ حرفي", "أحمر", "برتقالي",
                        "أصفر", "أخضر", "أزرق", "نيلي", "بنفسجي"
                    )
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    V3BlockTitle("لون التطبيق")
                    com.louay.storepos.data.session.AppTheme.entries.chunked(4).forEach { rowThemes ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            rowThemes.forEach { theme ->
                                ThemeSwatchCell(
                                    theme = theme,
                                    selected = appTheme == theme,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        scope.launch { container.settingsRepository.setAppTheme(theme) }
                                    }
                                )
                            }
                            repeat(4 - rowThemes.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Text(
                        "الثيم الأساسي هو «دافئ حرفي»؛ بقية الألوان إضافات تلوّن واجهة التطبيق فقط — الفواتير والمستندات تبقى بالهوية الأساسية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                }

                V3SettingsDivider()

                // مفتاح الحركات الرئيسي (مع المظهر).
                V3SettingsSwitchRow(
                    icon = Icons.Filled.Animation,
                    label = "حركات الأيقونات والأزرار",
                    checked = animationsEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { container.settingsRepository.setAnimationsEnabled(enabled) }
                    }
                )

                V3SettingsDivider()

                // كثافة شبكة نقطة البيع (1.5.1 — تصميم A، قرار المالك
                // T4): «مدمجة» هي الافتراضية للجميع (3 أعمدة — أصناف
                // أكثر بكثير في الشاشة)؛ «مريحة» تُبقي بلاطة ما قبل
                // 1.5.1 الغنية خيارًا حقيقيًا لمن يفضّل بطاقات أكبر.
                SettingsSearchBlock(
                    listOf("كثافة شبكة نقطة البيع", "مدمجة", "مريحة", "شبكة المنتجات")
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    V3BlockTitle("كثافة شبكة نقطة البيع")
                    com.louay.storepos.data.session.PosTileDensity.entries.forEach { density ->
                        val label = when (density) {
                            com.louay.storepos.data.session.PosTileDensity.COMPACT ->
                                "مدمجة — منتجات أكثر في الشاشة"
                            com.louay.storepos.data.session.PosTileDensity.COMFORTABLE ->
                                "مريحة — بطاقات أكبر"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    scope.launch {
                                        container.settingsRepository.setPosTileDensity(density)
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = posDensity == density,
                                onClick = {
                                    scope.launch {
                                        container.settingsRepository.setPosTileDensity(density)
                                    }
                                }
                            )
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                }

                V3SettingsDivider()

                // الشريط السفلي (أوامر المالك 2026-11-02): الإظهار
                // وسلوك إيماءة الزحلقة. القيم تُحفظ في مخزن التفضيلات
                // ويقرؤها غلاف التطبيق حية — لا إعادة تشغيل.
                V3SettingsSwitchRow(
                    icon = Icons.Filled.Visibility,
                    label = "إظهار الشريط السفلي",
                    checked = bottomBarVisible,
                    onCheckedChange = { enabled ->
                        scope.launch { container.settingsRepository.setBottomBarVisible(enabled) }
                    }
                )
                if (bottomBarVisible) {
                    V3SettingsSwitchRow(
                        icon = Icons.Filled.Swipe,
                        label = "التبديل المباشر أثناء الزحلقة",
                        checked = bottomBarLiveSwitch,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                container.settingsRepository.setBottomBarLiveSwitch(enabled)
                            }
                        }
                    )
                    V3SettingsSwitchRow(
                        icon = Icons.Filled.ZoomIn,
                        label = "عدسة التكبير أثناء الزحلقة",
                        checked = bottomBarLensEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                container.settingsRepository.setBottomBarLensEnabled(enabled)
                            }
                        }
                    )
                    SettingsSearchBlock(
                        listOf(
                            "مدة الضغطة المطولة",
                            "0.3 ثانية", "0.5 ثانية", "0.7 ثانية"
                        )
                    ) {
                    Column(
                        Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        V3BlockTitle("مدة الضغطة المطولة")
                        listOf(
                            300L to "0.3 ثانية",
                            500L to "0.5 ثانية",
                            700L to "0.7 ثانية"
                        ).forEach { (ms, label) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        scope.launch {
                                            container.settingsRepository
                                                .setBottomBarLongPressMs(ms)
                                        }
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = bottomBarLongPressMs == ms,
                                    onClick = {
                                        scope.launch {
                                            container.settingsRepository
                                                .setBottomBarLongPressMs(ms)
                                        }
                                    }
                                )
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    }
                    // محرّر اختصارات الشريط (تحسين المالك 2026-11-02):
                    // المستخدم يضيف/يستبدل/يحذف/يرتّب خلايا الشريط
                    // بنفسه — القائمة مرتبة (1..5) وتُحفظ في مخزن
                    // التفضيلات ويقرؤها الشريط حياً من الغلاف.
                    SettingsSearchBlock(
                        listOf(
                            "اختصارات الشريط السفلي",
                            "إضافة اختصار", "استعادة الافتراضي"
                        )
                    ) {
                    Column(
                        Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        fun saveShortcutKeys(keys: List<String>) {
                            scope.launch {
                                container.settingsRepository.setBottomBarShortcutsEncoded(
                                    encodeBottomBarShortcutKeys(keys)
                                )
                            }
                        }
                        V3BlockTitle("اختصارات الشريط السفلي")
                        bottomBarShortcuts.forEachIndexed { index, item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            MaterialTheme.colorScheme.primary
                                                .copy(alpha = 0.10f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        item.icon, null,
                                        Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    item.fullLabel,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontFamily = ThmanyahFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    enabled = index > 0,
                                    onClick = {
                                        val keys = bottomBarShortcuts.map { it.key }
                                            .toMutableList()
                                        keys.add(index - 1, keys.removeAt(index))
                                        saveShortcutKeys(keys)
                                    }
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowUp, "رفع")
                                }
                                IconButton(
                                    enabled = index < bottomBarShortcuts.lastIndex,
                                    onClick = {
                                        val keys = bottomBarShortcuts.map { it.key }
                                            .toMutableList()
                                        keys.add(index + 1, keys.removeAt(index))
                                        saveShortcutKeys(keys)
                                    }
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowDown, "خفض")
                                }
                                IconButton(
                                    onClick = { shortcutPickerTarget = index }
                                ) {
                                    Icon(Icons.Filled.SwapHoriz, "استبدال")
                                }
                                IconButton(
                                    enabled = bottomBarShortcuts.size > 1,
                                    onClick = {
                                        saveShortcutKeys(
                                            bottomBarShortcuts.map { it.key } - item.key
                                        )
                                    }
                                ) {
                                    Icon(
                                        Icons.Filled.Delete, "حذف",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (bottomBarShortcuts.size < 5) {
                                TextButton(onClick = { shortcutPickerTarget = -1 }) {
                                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("إضافة اختصار")
                                }
                            }
                            TextButton(
                                onClick = {
                                    saveShortcutKeys(DEFAULT_BOTTOM_BAR_SHORTCUT_KEYS)
                                }
                            ) {
                                Text("استعادة الافتراضي")
                            }
                        }
                    }
                    }
                }
            },

            // ================= ٣) الأمان =================
            SettingsSectionDef(
                SettingsSectionId.SECURITY, "الأمان",
                listOf(
                    "الأمان", "قفل التطبيق", "الدخول بالبصمة", "الرقم السري",
                    "تعيين رقم سري", "تغيير الرقم السري", "إزالة الرقم السري"
                )
            ) {
                // ---- الأمان (v1.9: مفتاح رئيسي + بصمة؛ v1.9.2: القفل عند الإغلاق فقط) ----
                V3SettingsSwitchRow(
                    icon = Icons.Filled.Lock,
                    label = "قفل التطبيق",
                    checked = securityEnabled,
                    onCheckedChange = { wantOn ->
                        if (wantOn && current?.pin.isNullOrEmpty()) {
                            // Security needs a PIN first: route through
                            // the create-PIN flow, then switch on.
                            enableSecurityAfterPinSet = true
                            pinAction = PinAction.SET
                        } else {
                            scope.launch {
                                container.settingsRepository.setSecurityEnabled(wantOn)
                            }
                        }
                    }
                )
                if (securityEnabled && BiometricAuth.canAuthenticate(context)) {
                    V3SettingsSwitchRow(
                        icon = Icons.Filled.Fingerprint,
                        label = "الدخول بالبصمة",
                        checked = biometricEnabled,
                        onCheckedChange = { wantBio ->
                            scope.launch {
                                container.settingsRepository.setBiometricEnabled(wantBio)
                            }
                        }
                    )
                }
                V3SettingsDivider()
                SettingsSearchBlock(
                    listOf(
                        "الرقم السري", "تعيين رقم سري", "تغيير الرقم السري",
                        "إزالة الرقم السري", "لا يوجد رقم سري"
                    )
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (current?.pin.isNullOrEmpty()) {
                        Text(
                            "لا يوجد رقم سري",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { pinAction = PinAction.SET }) {
                            Icon(Icons.Filled.Lock, contentDescription = null)
                            Spacer(Modifier.width(Spacing.xs))
                            Text("تعيين رقم سري")
                        }
                    } else {
                        Text(
                            if (securityEnabled) "الرقم السري مفعّل"
                            else "الرقم السري محفوظ — القفل متوقّف",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row {
                            TextButton(onClick = { pinAction = PinAction.CHANGE }) {
                                Icon(Icons.Filled.Lock, contentDescription = null)
                                Spacer(Modifier.width(Spacing.xs))
                                Text("تغيير الرقم السري")
                            }
                            TextButton(onClick = { pinAction = PinAction.REMOVE }) {
                                Text("إزالة الرقم السري", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                }
            },

            // ================= ٤) الأصوات =================
            SettingsSectionDef(
                SettingsSectionId.SOUNDS, "الأصوات",
                listOf("الأصوات", "تشغيل الأصوات", "حزمة الأصوات") +
                    com.louay.storepos.util.SoundEvent.entries.map { it.label }
            ) {
                // ---- الأصوات (v1.10) ----
                V3SettingsSwitchRow(
                    icon = Icons.Filled.VolumeUp,
                    label = "تشغيل الأصوات",
                    checked = soundEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { container.settingsRepository.setSoundEnabled(enabled) }
                    }
                )
                if (soundEnabled) {
                    V3SettingsDivider()
                    SettingsSearchBlock(
                        listOf("حزمة الأصوات") +
                            com.louay.storepos.util.SoundEvent.entries.map { it.label }
                    ) {
                    Column(
                        Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        V3BlockTitle("حزمة الأصوات")
                        // 1.4-dev.7: THREE packs now — the row scrolls
                        // horizontally so no chip clips at fontScale 1.3.
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            com.louay.storepos.util.SoundManager.PACK_LABELS.forEachIndexed { index, label ->
                                FilterChip(
                                    selected = soundPack == index,
                                    onClick = {
                                        scope.launch {
                                            container.settingsRepository.setSoundPack(index)
                                        }
                                    },
                                    modifier = Modifier.height(com.louay.storepos.ui.designsystem.ChipTokens.Height),
                                    label = {
                                        Text(
                                            label,
                                            style = com.louay.storepos.ui.designsystem.ChipTextStyle,
                                            maxLines = 1
                                        )
                                    },
                                    colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = soundPack == index,
                                        borderColor = Color.Transparent,
                                        selectedBorderColor = Color.Transparent,
                                        borderWidth = 0.dp,
                                        selectedBorderWidth = 0.dp
                                    )
                                )
                            }
                        }
                        com.louay.storepos.util.SoundEvent.entries.forEach { event ->
                            SoundEventRow(
                                container = container,
                                event = event
                            )
                        }
                    }
                    }
                }
            },

            // ================= ٥) النسخ الاحتياطي =================
            SettingsSectionDef(
                SettingsSectionId.BACKUP, "النسخ الاحتياطي",
                listOf(
                    "النسخ الاحتياطي", "التشغيل التلقائي", "مجلد النسخ",
                    "آخر نسخة تلقائية", "نسخة يدوية", "تصدير نسخة", "استيراد نسخة",
                    "النسخ الاحتياطي السحابي", "تيليجرام", "ربط تيليجرام",
                    "استعادة من تيليجرام", "كلمة المرور", "تغيير كلمة المرور",
                    "إلغاء الربط", "انسخ الآن", "تشغيل الخلفية دون قيود",
                    "التصدير الشامل", "ملف إكسل شامل", "إكسل"
                )
            ) {
                // ---- النسخ الاحتياطي التلقائي (v1.10) ----
                V3SettingsSwitchRow(
                    icon = Icons.Filled.Backup,
                    label = "التشغيل التلقائي",
                    checked = autoBackupEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch {
                            container.settingsRepository.setAutoBackupEnabled(enabled)
                        }
                        if (enabled) container.dataChangeBus.ping()
                    }
                )
                V3SettingsRow(icon = Icons.Filled.FolderOpen, label = "مجلد النسخ") {
                    Text(
                        if (autoBackupFolderName.isBlank()) "لم يُختر بعد" else autoBackupFolderName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { folderPickerLauncher.launch(null) }) {
                        Text(if (autoBackupFolderName.isBlank()) "اختيار" else "تغيير")
                    }
                }
                SettingsSearchBlock(listOf("آخر نسخة تلقائية")) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)
                ) {
                    when {
                        lastAutoBackupAt <= 0L -> Text(
                            "آخر نسخة تلقائية: لم تُكتب بعد",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        autoBackupStatus == 2 -> Text(
                            "آخر نسخة تلقائية: ${Numbers.formatDateTime(lastAutoBackupAt)} — " +
                                "تنبيه: المجلد المختار غير متاح؛ النسخة الداخلية محدّثة.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = LocalSemanticColors.current.warning
                        )
                        autoBackupStatus == 1 -> Text(
                            "آخر نسخة تلقائية: ${Numbers.formatDateTime(lastAutoBackupAt)} — في المجلد المختار.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        else -> Text(
                            "آخر نسخة تلقائية: ${Numbers.formatDateTime(lastAutoBackupAt)} — داخل التطبيق.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                }

                // ---- نسخ المجلد القابلة للاستعادة (1.5.1) ----
                // Before 1.5.1 the granted folder was write-only from
                // the owner's point of view: the app never looked
                // inside it, so a folder full of backups looked empty
                // and restore stayed a manual file hunt. Every copy
                // the scan finds is now one tap from restore — through
                // the SAME confirm dialog as a hand-picked file, so
                // encrypted .spcb copies detour to the password prompt
                // inside that very flow.
                if (folderBackups.isNotEmpty()) {
                    SettingsSearchBlock(
                        listOf("نسخ موجودة في المجلد", "استعادة نسخة", "استعادة الأحدث")
                    ) {
                    Column(
                        Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        V3BlockTitle("نسخ موجودة في المجلد")
                        folderBackups.forEach { backup ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        backup.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        buildString {
                                            if (backup.modifiedAt > 0L) {
                                                append(Numbers.formatDateTime(backup.modifiedAt))
                                            }
                                            if (backup.sizeBytes > 0L) {
                                                if (isNotEmpty()) append(" · ")
                                                append(formatBackupSize(backup.sizeBytes))
                                            }
                                            if (backup.encrypted) append(" · مشفرة")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = {
                                    pendingImportUri = backup.uri
                                    showImportConfirm = true
                                }) { Text("استعادة") }
                            }
                        }
                    }
                    }
                }

                V3SettingsDivider()

                // ---- النسخ الاحتياطي اليدوي (تصدير / استيراد) ----
                SettingsSearchBlock(
                    listOf("نسخة يدوية", "تصدير نسخة", "استيراد نسخة")
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    V3BlockTitle("نسخة يدوية")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SandButton(
                            text = "تصدير نسخة",
                            icon = Icons.Filled.Backup,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    runCatching { container.backupRepository.exportToDownloads() }
                                        .onSuccess { location ->
                                            container.soundManager.play(
                                                com.louay.storepos.util.SoundEvent.BACKUP_DONE
                                            )
                                            snackbar.showSnackbar("تم حفظ النسخة الاحتياطية في $location")
                                        }
                                        .onFailure { snackbar.showSnackbar("فشل التصدير: ${it.message}") }
                                }
                            }
                        )
                        SandButton(
                            text = "استيراد نسخة",
                            icon = Icons.Filled.Restore,
                            modifier = Modifier.weight(1f),
                            onClick = { importLauncher.launch(arrayOf("application/json", "application/octet-stream")) }
                        )
                    }
                }
                }

                V3SettingsDivider()

                // ---- النسخ الاحتياطي السحابي — تيليجرام (v1.3-dev.5) ----
                SettingsSearchBlock(
                    listOf(
                        "النسخ الاحتياطي السحابي", "تيليجرام", "ربط تيليجرام",
                        "استعادة من تيليجرام", "كلمة المرور", "تغيير كلمة المرور",
                        "إلغاء الربط", "انسخ الآن", "تشغيل الخلفية دون قيود"
                    )
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    V3BlockTitle("النسخ الاحتياطي السحابي — تيليجرام")
                    V3SettingsSwitchRow(
                        icon = Icons.Filled.CloudUpload,
                        label = "التفعيل",
                        // Nested inside the cloud block: the BLOCK gates
                        // this row's visibility as one unit, so the row
                        // itself opts out of label gating (otherwise a
                        // «تيليجرام» search would show the block without
                        // its own enable switch).
                        searchable = false,
                        checked = cloudEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                container.settingsRepository.setCloudEnabled(enabled)
                            }
                            if (enabled) container.cloudBackupManager.backupNow()
                        }
                    )
                    val cloudReady = cloudBotUsername.isNotBlank() && cloudChatId != 0L && cloudKeyB64.isNotBlank()
                    Text(
                        when {
                            cloudBotUsername.isBlank() -> "غير مربوط — اربط بوت تيليجرام للبدء"
                            cloudChatId == 0L -> "البوت محفوظ — أكمل ربط حسابك من المعالج"
                            cloudKeyB64.isBlank() -> "مربوط — اضبط كلمة مرور النسخ من المعالج"
                            else -> "مربوط: @$cloudBotUsername · $cloudOwnerName"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (cloudReady) {
                        Text(
                            if (cloudLastOkAt > 0L) {
                                "آخر نسخة سحابية: ${Numbers.formatDateTime(cloudLastOkAt)}"
                            } else {
                                "آخر نسخة سحابية: لا يوجد بعد"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (cloudLastError.isNotBlank()) {
                        Text(
                            "آخر خطأ: $cloudLastError",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    // Battery exemption (v1.3-dev.7, owner): Android does
                    // not let an app exempt ITSELF — the official system
                    // dialog is one tap away here, and once granted the
                    // background uploads stop being frozen by Doze/OEM
                    // battery managers. Re-read on every resume.
                    var batteryTick by remember { mutableStateOf(0) }
                    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) batteryTick++
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    val ignoringBattery = remember(batteryTick) {
                        (context.getSystemService(android.content.Context.POWER_SERVICE)
                            as android.os.PowerManager)
                            .isIgnoringBatteryOptimizations(context.packageName)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (ignoringBattery) {
                                "تشغيل الخلفية دون قيود: مفعّل"
                            } else {
                                "تشغيل الخلفية دون قيود: غير مفعّل"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (!ignoringBattery) {
                            TextButton(onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings
                                                .ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                                        ).apply {
                                            data = Uri.parse("package:" + context.packageName)
                                        }
                                    )
                                }.onFailure {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                android.provider.Settings
                                                    .ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
                                            )
                                        )
                                    }
                                }
                            }) { Text("تفعيل") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SandButton(
                            text = "ربط تيليجرام",
                            icon = Icons.Filled.CloudUpload,
                            modifier = Modifier.weight(1f),
                            onClick = { showCloudLink = true }
                        )
                        SandButton(
                            text = "استعادة من تيليجرام",
                            icon = Icons.Filled.Restore,
                            modifier = Modifier.weight(1f),
                            onClick = { showCloudRestore = true }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                container.cloudBackupManager.backupNow()
                                scope.launch { snackbar.showSnackbar("بدأ النسخ السحابي") }
                            },
                            enabled = cloudReady
                        ) { Text("انسخ الآن") }
                        TextButton(
                            onClick = { showCloudPasswordChange = true },
                            enabled = cloudBotUsername.isNotBlank()
                        ) { Text("تغيير كلمة المرور") }
                        TextButton(
                            onClick = {
                                scope.launch {
                                    container.settingsRepository.clearCloudLink()
                                    snackbar.showSnackbar("تم إلغاء الربط")
                                }
                            },
                            enabled = cloudBotUsername.isNotBlank()
                        ) { Text("إلغاء الربط") }
                    }
                }
                }

                V3SettingsDivider()

                // ---- التصدير الشامل ----
                SettingsSearchBlock(
                    listOf("التصدير الشامل", "ملف إكسل شامل", "إكسل")
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    V3BlockTitle("التصدير الشامل")
                    if (exportingAll) {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    } else {
                        PrimaryButton(
                            text = "إنشاء ملف إكسل شامل لكل الأقسام",
                            icon = Icons.Filled.FileDownload,
                            onClick = {
                                exportingAll = true
                                scope.launch {
                                    runCatching { container.exportRepository.exportAll() }
                                        .onSuccess { exported ->
                                            Toast.makeText(
                                                context,
                                                "تم حفظ الملف في ${exported.downloadsLabel}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                            val intent = container.exportRepository.shareIntent(exported.file)
                                            context.startActivity(
                                                Intent.createChooser(intent, "مشاركة ملف الإكسل الشامل")
                                            )
                                        }
                                        .onFailure {
                                            Toast.makeText(
                                                context,
                                                "فشل التصدير: ${it.message}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    exportingAll = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                }
            },

            // ================= ٦) الطابعة =================
            SettingsSectionDef(
                SettingsSectionId.PRINTER, "الطابعة",
                listOf(
                    "الطابعة", "الطابعة الحرارية", "عرض الورق", "58 مم", "80 مم",
                    "طباعة تلقائية بعد البيع", "فتح درج الكاش عند الطباعة",
                    "طباعة تجريبية"
                )
            ) {
                // ---- الطابعة الحرارية (بلوتوث ESC/POS) — v1.6 ----
                V3SettingsRow(icon = Icons.Filled.Print, label = "الطابعة الحرارية") {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            thermal.name ?: "لم يتم الاختيار بعد",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        thermal.mac?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(onClick = { openPrinterPicker() }) {
                        Text(if (thermal.configured) "تغيير" else "اختيار")
                    }
                }
                V3SettingsDivider()
                SettingsSearchBlock(
                    listOf("عرض الورق", "58 مم", "80 مم")
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    V3BlockTitle("عرض الورق")
                    Row {
                        listOf(
                            "58 مم" to ThermalPrinterSettings.WIDTH_58MM,
                            "80 مم" to ThermalPrinterSettings.WIDTH_80MM
                        ).forEach { (label, dots) ->
                            Row(
                                modifier = Modifier
                                    .clickable { persistThermal(thermal.copy(widthDots = dots)) }
                                    .padding(vertical = Spacing.xs, horizontal = Spacing.xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = thermal.widthDots == dots,
                                    onClick = { persistThermal(thermal.copy(widthDots = dots)) }
                                )
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
                }
                V3SettingsDivider()
                V3SettingsSwitchRow(
                    icon = Icons.Filled.Print,
                    label = "طباعة تلقائية بعد البيع",
                    checked = thermal.autoPrint,
                    onCheckedChange = { persistThermal(thermal.copy(autoPrint = it)) }
                )
                V3SettingsSwitchRow(
                    icon = Icons.Filled.AttachMoney,
                    label = "فتح درج الكاش عند الطباعة",
                    checked = thermal.drawerPulse,
                    onCheckedChange = { persistThermal(thermal.copy(drawerPulse = it)) }
                )
                SettingsSearchBlock(listOf("طباعة تجريبية", "صفحة الاختبار")) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)
                ) {
                    TextButton(
                        enabled = thermal.configured && !testingPrinter,
                        onClick = {
                            testingPrinter = true
                            container.soundManager.play(com.louay.storepos.util.SoundEvent.PRINT)
                            scope.launch {
                                ThermalPrinter.printTest(
                                    context, thermal, session?.storeName ?: "متجري"
                                ).onSuccess {
                                    Toast.makeText(context, "تم إرسال صفحة الاختبار", Toast.LENGTH_SHORT).show()
                                }.onFailure { e ->
                                    Toast.makeText(
                                        context,
                                        e.message ?: "فشلت الطباعة التجريبية",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                testingPrinter = false
                            }
                        }
                    ) {
                        Text(if (testingPrinter) "جارٍ الطباعة…" else "طباعة تجريبية")
                    }
                    if (!thermal.configured) {
                        Text(
                            "اختر طابعة مقترنة أولًا",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                }
            },

            // ================= ٧) سعر الصرف =================
            SettingsSectionDef(
                SettingsSectionId.EXCHANGE, "سعر الصرف",
                listOf(
                    "سعر الصرف", "سعر صرف الدولار", "الليرة اليوم",
                    "تفعيل الدولار", "عملة العرض", "الليرة الجديدة",
                    "الليرة القديمة", "تحديث تلقائي كل 30 دقيقة",
                    "جلب السعر الآن", "آخر سعر محفوظ", "مسح السعر المحفوظ", "دولار"
                )
            ) {
                // ---- سعر الدولار من «الليرة اليوم» (v1.2) ----
                // Hidden-WebView fetch exactly as the owner specified; the
                // card keeps numbers, source, timestamp and buttons only.
                SettingsSearchBlock(
                    listOf("سعر صرف الدولار", "الليرة اليوم")
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)
                ) {
                    V3BlockTitle("سعر صرف الدولار — «الليرة اليوم»")
                }
                }
                // تفعيل الدولار (v1.2-dev.3): المفتاح الرئيسي للعملتين.
                V3SettingsSwitchRow(
                    icon = Icons.Filled.CurrencyExchange,
                    label = "تفعيل الدولار (USD)",
                    checked = usdEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { container.settingsRepository.setUsdEnabled(enabled) }
                    }
                )
                // عملة العرض (v1.3): وحدة الليرة الواحدة لكل الشاشات
                // والحقول والملفات — الافتراضي هي الجديدة، والتغيير فوري
                // بلا إعادة تشغيل (نفس نمط صفوف اختيار «وضع العرض»).
                SettingsSearchBlock(
                    listOf("عملة العرض", "الليرة الجديدة", "الليرة القديمة")
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    V3BlockTitle("عملة العرض")
                    DisplayUnit.entries.forEach { unit ->
                        val label = when (unit) {
                            DisplayUnit.NEW -> "الليرة الجديدة"
                            DisplayUnit.OLD -> "الليرة القديمة"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    scope.launch {
                                        container.settingsRepository.setDisplayUnit(unit)
                                    }
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = displayUnit == unit,
                                onClick = {
                                    scope.launch {
                                        container.settingsRepository.setDisplayUnit(unit)
                                    }
                                }
                            )
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                }
                // التحديث التلقائي (v1.2-dev.2): عامل خلفي كل 30 دقيقة
                // + تحديث عند فتح التطبيق إذا كان السعر أقدم من ذلك.
                V3SettingsSwitchRow(
                    icon = Icons.Filled.Refresh,
                    label = "تحديث تلقائي كل 30 دقيقة",
                    checked = rateAutoRefresh,
                    onCheckedChange = { enabled ->
                        scope.launch { container.settingsRepository.setRateAutoRefresh(enabled) }
                    }
                )
                SettingsSearchBlock(
                    listOf("جلب السعر الآن", "سعر الصرف", "آخر سعر محفوظ", "مسح السعر المحفوظ")
                ) {
                Column(
                    Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val fetching = rateFetchState is RateFetchUiState.Loading
                    PrimaryButton(
                        text = if (fetching) "جارٍ الجلب…" else "جلب السعر الآن",
                        onClick = {
                            rateFetchState = RateFetchUiState.Loading
                            scope.launch {
                                container.exchangeRateFetcher.fetch(context)
                                    .onSuccess { quote ->
                                        container.settingsRepository.setLastRateQuote(
                                            quote,
                                            SettingsRepository.RATE_SOURCE_MANUAL
                                        )
                                        rateFetchState = RateFetchUiState.Success(quote)
                                    }
                                    .onFailure { error ->
                                        rateFetchState = RateFetchUiState.Failure(
                                            error.message ?: "فشل جلب سعر الصرف لسبب غير معروف"
                                        )
                                    }
                            }
                        },
                        enabled = !fetching,
                        modifier = Modifier.fillMaxWidth()
                    )
                    when (val state = rateFetchState) {
                        RateFetchUiState.Loading -> Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                "جارٍ الجلب…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is RateFetchUiState.Success -> RateQuoteLines(
                            state.quote,
                            "تم الجلب بنجاح",
                            source = SettingsRepository.RATE_SOURCE_MANUAL
                        )
                        is RateFetchUiState.Failure -> SelectionContainer {
                            Text(
                                "فشل الجلب: ${state.reason}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        RateFetchUiState.Idle -> {
                            val saved = lastRateQuote
                            if (saved != null) {
                                RateQuoteLines(
                                    saved,
                                    "آخر سعر محفوظ",
                                    source = lastRateSource.takeIf { it.isNotBlank() }
                                )
                                // مسح السعر المحفوظ (v1.2-dev.2): إثبات
                                // المالك أن لا سعر مُدخلًا مسبقًا في
                                // التطبيق — بعد المسح لا تعرض البطاقة
                                // شيئًا حتى يحدث جلب فعلي.
                                TextButton(onClick = {
                                    scope.launch { container.settingsRepository.clearLastRateQuote() }
                                }) {
                                    Text("مسح السعر المحفوظ", color = MaterialTheme.colorScheme.error)
                                }
                            } else {
                                Text(
                                    "لم يتم جلب السعر بعد على هذا الجهاز.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                }
            },

            // ================= ٨) المساعد الذكي (Gemini — Wave 1) =================
            // طبقة اختيارية تعمل بمفتاح صاحب المحل نفسه (BYOK): التفعيل،
            // المفتاح، اختبار اتصال حقيقي، عدّاد طلبات اليوم، ونص الخصوصية.
            SettingsSectionDef(
                SettingsSectionId.ASSISTANT, "المساعد الذكي",
                listOf(
                    "المساعد الذكي", "تفعيل المساعد الذكي", "مفتاح Gemini",
                    "Gemini", "حفظ المفتاح", "شرح إنشاء المفتاح",
                    "اختبار الاتصال", "طلبات اليوم", "اسم النموذج", "متقدم",
                    "خصوصية", "مفتاح"
                )
            ) {
                V3SettingsSwitchRow(
                    icon = Icons.Filled.AutoAwesome,
                    label = "تفعيل المساعد الذكي",
                    checked = aiEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { container.settingsRepository.setAiEnabled(enabled) }
                    }
                )
                SettingsSearchBlock(
                    listOf(
                        "مفتاح Gemini", "Gemini", "حفظ المفتاح", "شرح إنشاء المفتاح",
                        "اختبار الاتصال", "طلبات اليوم", "اسم النموذج", "متقدم", "خصوصية"
                    )
                ) {
                Column(
                    Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "مساعد محادثة يجيب عن أسئلة محلك من بيانات التطبيق نفسه " +
                            "(المخزون، الديون، المبيعات، الفواتير). يعمل بمفتاح Gemini " +
                            "الخاص بك — تنشئه مجانًا من Google AI Studio، ولا يوجد أي " +
                            "مفتاح مدمج في التطبيق.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PremiumTextField(
                        value = aiKeyDraft ?: aiStoredKey,
                        onValueChange = { aiKeyDraft = it },
                        label = "مفتاح Gemini API",
                        leadingIcon = Icons.Filled.Key,
                        isPassword = true,
                        supportingText = "يبدأ عادة بـ AIza… — الصقه كما هو بدون فراغات"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            text = "حفظ المفتاح",
                            onClick = {
                                val draft = aiKeyDraft ?: return@PrimaryButton
                                scope.launch {
                                    container.settingsRepository.setAiApiKey(draft)
                                    aiKeyDraft = null
                                    aiTestState = AiTestUiState.Idle
                                    snackbar.showSnackbar("تم حفظ مفتاح Gemini")
                                }
                            },
                            enabled = aiKeyDraft != null && aiKeyDraft != aiStoredKey,
                            modifier = Modifier.weight(1f)
                        )
                        SandButton(
                            text = "شرح إنشاء المفتاح",
                            onClick = { showAiWizard = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val aiTesting = aiTestState is AiTestUiState.Loading
                    PrimaryButton(
                        text = if (aiTesting) "جارٍ الاختبار…" else "اختبار الاتصال",
                        onClick = {
                            aiTestState = AiTestUiState.Loading
                            scope.launch {
                                // Test what the owner SEES: an edited-but-
                                // unsaved key is saved first, then tested.
                                val draft = aiKeyDraft
                                if (draft != null && draft != aiStoredKey) {
                                    container.settingsRepository.setAiApiKey(draft)
                                    aiKeyDraft = null
                                }
                                // Authoritative one-shot read of the stored key.
                                val key = container.settingsRepository.aiApiKey.first()
                                val model = aiModelDraft?.trim()?.takeIf { it.isNotBlank() }
                                    ?: aiStoredModel
                                if (key.isBlank()) {
                                    aiTestState = AiTestUiState.Failure(
                                        "لا يوجد مفتاح بعد — الصق مفتاحك أولًا ثم اختبر الاتصال."
                                    )
                                } else {
                                    runCatching {
                                        container.geminiClient.testConnection(
                                            apiKey = key,
                                            model = model,
                                            onRequest = {
                                                container.settingsRepository
                                                    .incrementAiRequestCount()
                                            }
                                        )
                                    }.onSuccess { outcome ->
                                        // 1.4-dev.2: the probe reports
                                        // WHICH model served; if a
                                        // fallback answered, say so and
                                        // point at the fix (make it the
                                        // default in «متقدم»).
                                        aiTestState = AiTestUiState.Success(
                                            if (outcome.servedModel == model) {
                                                outcome.reply
                                            } else {
                                                "${outcome.reply} — تنبيه: النموذج «$model» " +
                                                    "غير متاح لهذا المفتاح الآن، فردّ البديل " +
                                                    "«${outcome.servedModel}». يُنصح بضبطه " +
                                                    "افتراضيًا من «متقدم: اسم النموذج» بالأسفل."
                                            }
                                        )
                                    }.onFailure { error ->
                                        aiTestState = AiTestUiState.Failure(
                                            error.message ?: "فشل اختبار الاتصال لسبب غير معروف"
                                        )
                                    }
                                }
                            }
                        },
                        enabled = !aiTesting,
                        modifier = Modifier.fillMaxWidth()
                    )
                    when (val state = aiTestState) {
                        AiTestUiState.Loading -> Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.sm))
                            Text(
                                "جارٍ الاتصال بـ Gemini…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is AiTestUiState.Success -> Text(
                            "مبروك! المفتاح يعمل والمساعد جاهز (ردّ النموذج: «${state.reply}»). " +
                                "افتح «المساعد الذكي» من القائمة واسأله عن محلك.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        is AiTestUiState.Failure -> SelectionContainer {
                            Text(
                                state.reason,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        AiTestUiState.Idle -> Unit
                    }
                    Text(
                        "طلبات اليوم: $aiRequestsToday (تُصفَّر تلقائيًا كل يوم). " +
                            "الحصة المجانية: النموذج الافتراضي Flash-Lite نحو 500 طلب/يوم. " +
                            "أما نماذج Flash الرائدة (مثل 3.8) فحصّتها المجانية صغيرة جدًا " +
                            "(نحو 20 طلبًا/يوم) وقد تردّ «ضغط عالٍ» في أوقات الذروة — " +
                            "لذلك Flash-Lite هو الموصى به.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { aiShowAdvanced = !aiShowAdvanced }) {
                        Text(if (aiShowAdvanced) "إخفاء المتقدم" else "متقدم: اسم النموذج")
                    }
                    if (aiShowAdvanced) {
                        PremiumTextField(
                            value = aiModelDraft ?: aiStoredModel,
                            onValueChange = { aiModelDraft = it },
                            label = "اسم نموذج Gemini",
                            supportingText = "الافتراضي: ${SettingsRepository.DEFAULT_AI_MODEL}"
                        )
                        PrimaryButton(
                            text = "حفظ النموذج",
                            onClick = {
                                val draft = aiModelDraft ?: return@PrimaryButton
                                scope.launch {
                                    container.settingsRepository.setAiModel(draft)
                                    aiModelDraft = null
                                    snackbar.showSnackbar("تم حفظ اسم النموذج")
                                }
                            },
                            enabled = aiModelDraft != null && aiModelDraft != aiStoredModel,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    // نص الخصوصية (spec §7) — يُعرض كما هو قبل التفعيل وبعده.
                    Text(
                        "خصوصية: أسئلتك وإجابات المساعد تمرّ عبر خوادم Google. أسماء الزبائن " +
                            "والموردين لا تُرسل في الاستعلامات المعتادة إلا إذا ذكرتَ اسمًا في " +
                            "سؤالك. مفتاحك يبقى على جهازك ولا يدخل أي نسخة احتياطية.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                }
            },

            // ================= ٩) حول التطبيق =================
            SettingsSectionDef(
                SettingsSectionId.KIOSK, "وضع التابلت",
                listOf(
                    "وضع التابلت", "كيوسك", "جهاز مخصص", "قفل التابلت",
                    "مالك الجهاز", "تابلت"
                )
            ) {
                SettingsSearchBlock(
                    listOf(
                        "وضع التابلت", "كيوسك", "جهاز مخصص", "قفل التابلت",
                        "مالك الجهاز", "تابلت"
                    )
                ) {
                    // Tablet 1.0 (experimental): the dedicated-device
                    // surface — provisioning guide, arm/lock, PIN-gated
                    // maintenance exit and full removal. Self-contained
                    // in KioskSettingsBlock (it reads DPM state live).
                    KioskSettingsBlock(container)
                }
            },
            SettingsSectionDef(
                SettingsSectionId.ABOUT, "حول التطبيق",
                listOf(
                    "حول التطبيق", "الإصدار", "متجري POS", "لؤي خالد",
                    "التحقق من التحديثات", "تحديث"
                )
            ) {
                SettingsSearchBlock(
                    listOf(
                        "حول التطبيق", "الإصدار", "متجري POS", "لؤي خالد",
                        "التحقق من التحديثات", "تحديث"
                    )
                ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Info, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            "متجري POS — الإصدار $appVersion",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "طُوِّر بواسطة لؤي خالد",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                // 1.5.1 (D): manual update check — the automatic check
                // stays throttled at once per 24h; this row forces one
                // NOW (the updater's prompt appears if a newer build
                // exists; otherwise a confirmation says so).
                V3SettingsRow(icon = Icons.Filled.Update, label = "التحقق من التحديثات") {
                    TextButton(
                        enabled = !updateCheckBusy,
                        onClick = {
                            updateCheckBusy = true
                            container.manualUpdateCheckRequests.value += 1
                        }
                    ) {
                        Text(if (updateCheckBusy) "جارٍ التحقق…" else "تحقق الآن")
                    }
                }
                }
            }
    )

    val visibleSections = if (!searching) sections else sections.filter { def ->
        settingsSearchMatches(def.caption, normalizedQuery) ||
            def.searchLabels.any { settingsSearchMatches(it, normalizedQuery) }
    }

    // The section owning the top of the viewport drives the index
    // chips' highlight; null until the first layout pass names one.
    // Ownership needs a full section header's worth of the section
    // still under the top edge (60.dp = the 48.dp header row plus its
    // vertical padding): a shorter leftover of the previous section is
    // a sliver, not ownership, and the highlight moves on to the
    // section below it. (The old first-visible-item rule kept the
    // previous chip lit until its item had scrolled COMPLETELY out of
    // the viewport — one full section behind the content actually
    // displayed at the top, e.g. after a chip tap landed the tapped
    // section at the top with only the previous section's tail left.)
    val spyOwnedPx = with(LocalDensity.current) { 60.dp.roundToPx() }
    val activeSectionId by remember(spyOwnedPx) {
        derivedStateOf {
            val visible = listState.layoutInfo.visibleItemsInfo
            val sectionItems = visible.filter {
                (it.key as? String)?.startsWith("section-") == true
            }
            val topIndex = visible.firstOrNull()?.index
            val owner = sectionItems.firstOrNull { item ->
                // Height of this item below the viewport's top edge:
                // the topmost item is partly scrolled off by
                // firstVisibleItemScrollOffset; every later item lies
                // fully below the edge, so its whole size counts.
                val belowTop = if (item.index == topIndex) {
                    item.size - listState.firstVisibleItemScrollOffset
                } else {
                    item.size
                }
                belowTop >= spyOwnedPx
            } ?: sectionItems.firstOrNull()
            (owner?.key as? String)?.removePrefix("section-")?.let { name ->
                runCatching { SettingsSectionId.valueOf(name) }.getOrNull()
            }
        }
    }

    fun scrollToSection(id: SettingsSectionId) {
        setSectionExpanded(id, true)
        // 1.5.2: the composed list is the FILTERED one while searching.
        val index = (if (searching) visibleSections else sections)
            .indexOfFirst { it.id == id }
        if (index >= 0) {
            scope.launch {
                // Let a just-cleared search land before measuring, then
                // glide to the section's item.
                androidx.compose.runtime.withFrameNanos { }
                listState.animateScrollToItem(index)
            }
        }
    }

    // Deep-link arrival: consume a pending target once — 1.5.2: it opens
    // the target section's own page directly. No pending target → nothing.
    LaunchedEffect(Unit) {
        SettingsDeepLink.consume()?.let { target ->
            openSectionId = target
        }
    }

    // System back on a section page returns to the index, not out of
    // Settings (Android settings behavior).
    BackHandler(enabled = openSectionId != null && !searching) {
        openSectionId = null
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = com.louay.storepos.ui.theme.contentMaxWidth(settingsSizeClass))
        ) {
            // Header (fixed). 1.5.2 (committee items 3+8): on the index the
            // duplicated «الإعدادات» title is gone (the TopAppBar names the
            // screen) and only the search field remains; on a section page
            // the header becomes a back row with the section's name.
            Column(
                modifier = Modifier.padding(
                    start = 20.dp, end = 20.dp, top = Spacing.md, bottom = Spacing.sm
                )
            ) {
                val openDef = if (!searching) sections.firstOrNull { it.id == openSectionId } else null
                if (openDef != null) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { openSectionId = null }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع إلى الإعدادات"
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            openDef.caption,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("ابحث في الإعدادات…") },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null)
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "مسح البحث"
                                )
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                } // else (index header: search field)
            }

            // Sticky section index — 1.5.2: only while SEARCHING (it jumps
            // between the inline search results); the idle index page below
            // replaces it, and a section page needs no chips.
            if (searching) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                sections.forEach { def ->
                    val isActive = activeSectionId == def.id
                    FilterChip(
                        selected = isActive,
                        onClick = {
                            if (searching) searchQuery = ""
                            scrollToSection(def.id)
                        },
                        modifier = Modifier.height(
                            com.louay.storepos.ui.designsystem.ChipTokens.Height
                        ),
                        label = {
                            Text(
                                def.caption,
                                style = com.louay.storepos.ui.designsystem.ChipTextStyle,
                                maxLines = 1
                            )
                        },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        border = androidx.compose.material3.FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isActive,
                            borderColor = Color.Transparent,
                            selectedBorderColor = Color.Transparent,
                            borderWidth = 0.dp,
                            selectedBorderWidth = 0.dp
                        )
                    )
                }
            }
            } // if (searching) — index chips

            CompositionLocalProvider(LocalSettingsSearchQuery provides normalizedQuery) {
                when {
                    // 1.5.2: a section's own page — the section body,
                    // expanded, exactly the accordion's rendering path.
                    !searching && openSectionId != null -> {
                        val openDef = sections.first { it.id == openSectionId }
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = 20.dp, end = 20.dp, top = Spacing.sm, bottom = Spacing.md
                            ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
                        ) {
                            item(key = "section-page-" + openDef.id.name) {
                                V3SettingsSection(
                                    caption = openDef.caption,
                                    expanded = true,
                                    onToggle = {},
                                    showChevron = false
                                ) {
                                    openDef.content(this)
                                }
                            }
                        }
                    }
                    // 1.5.2: the index page — one row per section, then
                    // the logout action (it lived at the old list's end).
                    !searching -> {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = 20.dp, end = 20.dp, top = Spacing.sm, bottom = Spacing.md
                            ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.md)
                        ) {
                            sections.forEach { def ->
                                item(key = "index-" + def.id.name) {
                                    SettingsIndexRow(
                                        caption = def.caption,
                                        summary = settingsSectionSummary(def.id),
                                        onClick = { openSectionId = def.id }
                                    )
                                }
                            }
                            item(key = "settings-logout") {
                                Button(
                                    onClick = { scope.launch { container.sessionRepository.logout() } },
                                    modifier = Modifier.fillMaxWidth().height(52.dp),
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
                                ) {
                                    Icon(Icons.Filled.Logout, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("تسجيل الخروج", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    // Searching: the original inline results list, unchanged.
                    else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        start = 20.dp, end = 20.dp, top = Spacing.sm, bottom = Spacing.md
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.lg)
                ) {
                    visibleSections.forEach { def ->
                        item(key = "section-" + def.id.name) {
                            V3SettingsSection(
                                caption = def.caption,
                                expanded = searching || def.id in expandedIds,
                                onToggle = {
                                    setSectionExpanded(def.id, def.id !in expandedIds)
                                },
                                showChevron = !searching
                            ) {
                                def.content(this)
                            }
                        }
                    }
                    if (searching && visibleSections.isEmpty()) {
                        item(key = "settings-no-results") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.lg),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                            ) {
                                Text(
                                    "لا نتائج مطابقة في الإعدادات",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = { searchQuery = "" }) {
                                    Text("إعادة تعيين البحث")
                                }
                            }
                        }
                    }
                    if (!searching) {
                        item(key = "settings-logout") {
            Button(
                onClick = { scope.launch { container.sessionRepository.logout() } },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
            ) {
                Icon(Icons.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("تسجيل الخروج", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
                        }
                    }
                }
                } // when (settings shell: section page / index / search)
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.md))
    }

    if (identityGate.sheetVisible) {
        IdentityRequiredSheet(
            container = container,
            onCompleted = { identityGate.onSheetCompleted() },
            onDismissRequest = { identityGate.onSheetDismissed() }
        )
    }

    if (showActivation) {
        ActivationSheet(
            manager = container.licenseManager,
            onDismissRequest = { showActivation = false },
            onActivated = { showActivation = false }
        )
    }

    if (showAiWizard) {
        com.louay.storepos.ui.assistant.AiSetupWizardDialog(
            onDismiss = { showAiWizard = false },
            container = container
        )
    }

    // Shortcut picker for the bar editor (2026-11-02 refinement):
    // target -1 adds a new cell, target >= 0 replaces that cell.
    // Destinations already on the bar are shown disabled — no
    // duplicates, ever.
    shortcutPickerTarget?.let { target ->
        val currentKeys = bottomBarShortcuts.map { it.key }
        AppDialog(
            onDismissRequest = { shortcutPickerTarget = null },
            title = if (target >= 0) "استبدال الاختصار" else "إضافة اختصار",
            confirmText = "إلغاء",
            onConfirm = { shortcutPickerTarget = null },
            dismissText = null,
            content = {
                Column {
                    BOTTOM_BAR_SHORTCUT_CATALOG.forEach { candidate ->
                        val alreadyOnBar = candidate.key in currentKeys
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !alreadyOnBar) {
                                    val newKeys = if (target >= 0) {
                                        currentKeys.toMutableList().also {
                                            it[target] = candidate.key
                                        }
                                    } else {
                                        currentKeys + candidate.key
                                    }
                                    scope.launch {
                                        container.settingsRepository
                                            .setBottomBarShortcutsEncoded(
                                                encodeBottomBarShortcutKeys(newKeys)
                                            )
                                    }
                                    shortcutPickerTarget = null
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                candidate.icon, null,
                                Modifier.size(22.dp),
                                tint = if (alreadyOnBar) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                        .copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                candidate.fullLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (alreadyOnBar) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                        .copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (alreadyOnBar) {
                                Text(
                                    "موجود في الشريط",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                        .copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                }
            }
        )
    }

    if (showPrinterPicker) {
        val devices = remember(showPrinterPicker) {
            runCatching {
                @Suppress("DEPRECATION")
                BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.toList().orEmpty()
            }.getOrDefault(emptyList())
        }
        AppDialog(
            onDismissRequest = { showPrinterPicker = false },
            title = "اختر الطابعة المقترنة",
            confirmText = "إغلاق",
            onConfirm = { showPrinterPicker = false },
            dismissText = null,
            content = {
                Column {
                    if (devices.isEmpty()) {
                        Text(
                            "لا توجد أجهزة بلوتوث مقترنة",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    devices.forEach { device ->
                        val deviceName = runCatching { device.name }.getOrNull()
                            ?: "جهاز بلوتوث"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    persistThermal(
                                        thermal.copy(mac = device.address, name = deviceName)
                                    )
                                    showPrinterPicker = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(deviceName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    device.address,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (thermal.configured) {
                        TextButton(onClick = {
                            persistThermal(thermal.copy(mac = null, name = null))
                            showPrinterPicker = false
                        }) {
                            Text("إلغاء اختيار الطابعة", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        )
    }

    pinAction?.let { action ->
        PinDialog(
            action = action,
            currentPin = current?.pin ?: "",
            onDismiss = {
                pinAction = null
                enableSecurityAfterPinSet = false
            },
            onApply = { newPin ->
                pinAction = null
                val enableAfter = enableSecurityAfterPinSet
                enableSecurityAfterPinSet = false
                scope.launch {
                    container.sessionRepository.setPin(newPin)
                    when {
                        // PIN removed while the lock was on: the lock cannot
                        // outlive its PIN — switch security off with it
                        // (setSecurityEnabled also clears the biometric flag).
                        newPin.isEmpty() -> {
                            if (securityEnabled) {
                                container.settingsRepository.setSecurityEnabled(false)
                            }
                            snackbar.showSnackbar("تمت إزالة الرقم السري")
                        }
                        // The switch was flipped on with no PIN: now that one
                        // exists, complete the owner's original intent.
                        enableAfter -> {
                            container.settingsRepository.setSecurityEnabled(true)
                            snackbar.showSnackbar("تم حفظ الرقم السري وتفعيل قفل التطبيق")
                        }
                        else -> snackbar.showSnackbar("تم حفظ الرقم السري")
                    }
                }
            }
        )
    }

    if (showImportConfirm) {
        AppDialog(
            onDismissRequest = { showImportConfirm = false },
            title = "استيراد نسخة احتياطية",
            message = "سيتم حذف جميع البيانات الحالية (المنتجات والزبائن والفواتير) واستبدالها بمحتوى النسخة المختارة. وسيتم اعتماد اسم المحل ورقم الهاتف وإعدادات النسخة الاحتياطية كهوية جديدة للتطبيق. هل أنت متأكد؟",
            confirmText = "نعم، استيراد وحذف الحالي",
            onConfirm = {
                showImportConfirm = false
                val uri = pendingImportUri
                if (uri != null) {
                    scope.launch {
                        // Encrypted cloud files (.spcb) picked by hand
                        // detour through a password prompt first.
                        val pickedBytes = kotlinx.coroutines.withContext(
                            kotlinx.coroutines.Dispatchers.IO
                        ) {
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.readBytes()
                            }.getOrNull()
                        }
                        if (pickedBytes != null &&
                            com.louay.storepos.data.cloud.CloudCrypto.isCloudBackup(pickedBytes)
                        ) {
                            pendingCloudBytes = pickedBytes
                            cloudFilePassword = ""
                            cloudFilePasswordError = null
                        } else {
                            runCatching { container.backupRepository.importFrom(uri) }
                                .onSuccess {
                                    container.soundManager.play(
                                        com.louay.storepos.util.SoundEvent.BACKUP_DONE
                                    )
                                    // The restored data is itself a change:
                                    // snapshot it with the auto-backup too.
                                    container.dataChangeBus.ping()
                                    snackbar.showSnackbar("تم استيراد النسخة الاحتياطية")
                                }
                                .onFailure { snackbar.showSnackbar("فشل الاستيراد: ${it.message}") }
                        }
                    }
                }
            },
            kind = AppDialogKind.Danger
        )
    }

    // 1.5.1 (C): a just-picked folder that already holds our backups —
    // offer the newest instead of making the owner hunt for it. The
    // restore itself goes through the standard import confirm above.
    if (folderPickFound != null) {
        val found = folderPickFound!!
        AppDialog(
            onDismissRequest = { folderPickFound = null },
            title = "نسخ احتياطية موجودة",
            message = "وجدنا ${found.size} نسخة احتياطية في هذا المجلد. هل تريد استعادة الأحدث منها الآن؟",
            confirmText = "استعادة الأحدث",
            dismissText = "ليس الآن",
            onConfirm = {
                val latest = found.first()
                folderPickFound = null
                pendingImportUri = latest.uri
                showImportConfirm = true
            }
        )
    }

    if (showProfileIdentityConfirm) {
        AppDialog(
            onDismissRequest = { showProfileIdentityConfirm = false },
            title = "تغيير هوية التفعيل",
            message = "تغيير اسم المحل أو رقم الهاتف يغيّر هوية التفعيل. أيام اشتراكك الحالية تبقى، لكن أكواد التفعيل القادمة يجب أن تُصدر للاسم والرقم الجديدين بالضبط.",
            confirmText = "تأكيد",
            onConfirm = {
                showProfileIdentityConfirm = false
                saveShopProfile()
            }
        )
    }

    // ---- Telegram cloud backup dialogs (v1.3-dev.5) ----
    if (showCloudLink) {
        com.louay.storepos.ui.cloud.CloudLinkDialog(
            container = container,
            onDismiss = { showCloudLink = false }
        )
    }
    if (showCloudRestore) {
        com.louay.storepos.ui.cloud.CloudRestoreDialog(
            container = container,
            onDismiss = { showCloudRestore = false },
            onRestored = {
                showCloudRestore = false
                scope.launch { snackbar.showSnackbar("تم استيراد النسخة الاحتياطية") }
            }
        )
    }
    if (showCloudPasswordChange) {
        CloudPasswordChangeDialog(
            onDismiss = { showCloudPasswordChange = false },
            onSave = { newPassword ->
                showCloudPasswordChange = false
                scope.launch {
                    val salt = com.louay.storepos.data.cloud.CloudCrypto.newSaltB64()
                    val key = com.louay.storepos.data.cloud.CloudCrypto.deriveKey(newPassword, salt)
                    container.settingsRepository.setCloudKey(
                        salt,
                        com.louay.storepos.data.cloud.CloudCrypto.keyToB64(key)
                    )
                    container.cloudBackupManager.backupNow()
                    snackbar.showSnackbar("تم تغيير كلمة مرور النسخ")
                }
            }
        )
    }
    if (pendingCloudBytes != null) {
        AppDialog(
            onDismissRequest = { pendingCloudBytes = null },
            title = "نسخة سحابية مشفرة",
            confirmText = "فك التشفير واستيراد",
            onConfirm = {
                val bytes = pendingCloudBytes
                if (bytes != null) {
                    scope.launch {
                        runCatching {
                            val plain = com.louay.storepos.data.cloud.CloudCrypto
                                .decryptWithPassword(bytes, cloudFilePassword)
                            container.cloudBackupManager.restoreJson(
                                plain.toString(Charsets.UTF_8)
                            )
                        }.onSuccess {
                            pendingCloudBytes = null
                            container.soundManager.play(
                                com.louay.storepos.util.SoundEvent.BACKUP_DONE
                            )
                            container.dataChangeBus.ping()
                            snackbar.showSnackbar("تم استيراد النسخة الاحتياطية")
                        }.onFailure {
                            cloudFilePasswordError = "كلمة المرور غير صحيحة أو الملف تالف"
                        }
                    }
                }
            },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text("هذا الملف نسخة سحابية مشفرة. أدخل كلمة مرور النسخ لفك تشفيره واستيراده.")
                    OutlinedTextField(
                        value = cloudFilePassword,
                        onValueChange = { cloudFilePassword = it; cloudFilePasswordError = null },
                        label = { Text("كلمة المرور") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    cloudFilePasswordError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        )
    }
}

/** Human file size, Western digits only (1.5.1 folder-backup list). */
/** 1.5.2: one-line summary per section for the settings index rows. */
private fun settingsSectionSummary(id: SettingsSectionId): String = when (id) {
    SettingsSectionId.SHOP -> "بيانات المتجر والاشتراك والتفعيل"
    SettingsSectionId.APPEARANCE -> "السمة والمظهر والشريط السفلي"
    SettingsSectionId.SECURITY -> "رمز PIN والقفل التلقائي"
    SettingsSectionId.SOUNDS -> "أصوات العمليات والتنبيهات"
    SettingsSectionId.BACKUP -> "النسخ الاحتياطي والاستعادة والنسخ السحابي"
    SettingsSectionId.PRINTER -> "الطابعة الحرارية وقوالب الفواتير"
    SettingsSectionId.EXCHANGE -> "سعر صرف الدولار والعملة"
    SettingsSectionId.ASSISTANT -> "مفتاح Gemini وأدوات المساعد الذكي"
    SettingsSectionId.KIOSK -> "وضع التابلت وقفل الكيوسك"
    SettingsSectionId.ABOUT -> "إصدار التطبيق والتحقق من التحديثات"
}

/**
 * 1.5.2 (committee item 8): one settings INDEX row — caption + summary +
 * a disclosure arrow; tapping opens the section's own page (the Android
 * settings pattern the owner asked for).
 */
@Composable
private fun SettingsIndexRow(
    caption: String,
    summary: String,
    onClick: () -> Unit
) {
    WarmCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    caption,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatBackupSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 ->
        String.format(java.util.Locale.US, "%.1f ميغابايت", bytes / 1048576.0)
    bytes >= 1024 ->
        String.format(java.util.Locale.US, "%.0f كيلوبايت", bytes / 1024.0)
    else -> "$bytes بايت"
}

/** Change-password dialog for the cloud backup key (v1.3-dev.5). */
@Composable
private fun CloudPasswordChangeDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = "تغيير كلمة مرور النسخ",
        confirmText = "حفظ",
        onConfirm = {
            when {
                password.length < 4 -> error = "كلمة المرور قصيرة"
                password != confirm -> error = "كلمتا المرور غير متطابقتين"
                else -> onSave(password)
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("النسخ السحابية القادمة تُشفَّر بكلمة المرور الجديدة. النسخ السابقة تبقى بكلمتها القديمة حتى تُستبدل.")
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = { Text("كلمة المرور الجديدة") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; error = null },
                    label = { Text("تأكيد كلمة المرور") },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    )
}

/**
 * The fetched USD quote in both lira scales (v1.2, Phase-0 — the owner
 * approved «عرض السعرين بالليرة القديمة و الجديدة»): headline [title],
 * then buy/sell on the OLD scale (the app's working scale), buy/sell on
 * the NEW scale exactly as the site prints them, and the fetch time.
 * All figures go through [Numbers] — English numerals only.
 */
@Composable
private fun RateQuoteLines(quote: RateQuote, title: String, source: String? = null) {
    // The quote rides a PEACH card (v4): the rate is a money figure, it
    // gets the money surface.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ThmanyahFamily),
                fontWeight = FontWeight.Bold
            )
        Text(
            "بالليرة القديمة — شراء: ${Numbers.money(quote.buyOld)} / مبيع: ${Numbers.money(quote.sellOld)}",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "بالليرة الجديدة — شراء: ${Numbers.money(quote.buyNew)} / مبيع: ${Numbers.money(quote.sellNew)}",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            // With provenance (v1.2-dev.2): «آخر جلب: <time> — <source>»;
            // without it, the plain fetch-time line as before.
            if (source.isNullOrBlank()) {
                "وقت الجلب: ${Numbers.formatDateTime(quote.fetchedAt)}"
            } else {
                "آخر جلب: ${Numbers.formatDateTime(quote.fetchedAt)} — $source"
            },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * One sound event's Settings row (v1.2): the Arabic event label plus a
 * preview button that plays the event in the currently selected pack.
 * Preview-only — pack selection replaced the v1.10 per-event variant
 * chips, so there is nothing to pick per event anymore.
 */
@Composable
private fun SoundEventRow(
    container: AppContainer,
    event: com.louay.storepos.util.SoundEvent
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            event.label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        AnimatedIconButton(
            onClick = { container.soundManager.preview(event) },
            playClick = false
        ) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "تجربة الصوت",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun PinDialog(
    action: PinAction,
    currentPin: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    var currentText by remember { mutableStateOf("") }
    var newText by remember { mutableStateOf("") }
    var confirmText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val title = when (action) {
        PinAction.SET -> "تعيين رقم سري"
        PinAction.CHANGE -> "تغيير الرقم السري"
        PinAction.REMOVE -> "إزالة الرقم السري"
    }

    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmText = if (action == PinAction.REMOVE) "إزالة" else "حفظ",
        onConfirm = {
            when {
                action != PinAction.SET && currentText != currentPin ->
                    error = "الرقم السري الحالي غير صحيح"
                action != PinAction.REMOVE && newText.length !in 4..6 ->
                    error = "الرقم السري يجب أن يكون من 4 إلى 6 أرقام"
                action != PinAction.REMOVE && newText != confirmText ->
                    error = "تأكيد الرقم السري لا يطابق الجديد"
                else -> onApply(if (action == PinAction.REMOVE) "" else newText)
            }
        },
        kind = if (action == PinAction.REMOVE) AppDialogKind.Danger else AppDialogKind.Confirm,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (action != PinAction.SET) {
                    PremiumTextField(
                        value = currentText,
                        onValueChange = { currentText = Numbers.sanitizeInteger(it).take(6); error = null },
                        label = "الرقم السري الحالي",
                        leadingIcon = Icons.Filled.Lock,
                        keyboardType = KeyboardType.NumberPassword,
                        isPassword = true
                    )
                }
                if (action != PinAction.REMOVE) {
                    PremiumTextField(
                        value = newText,
                        onValueChange = { newText = Numbers.sanitizeInteger(it).take(6); error = null },
                        label = "الرقم السري الجديد (4 إلى 6 أرقام)",
                        leadingIcon = Icons.Filled.Lock,
                        keyboardType = KeyboardType.NumberPassword,
                        isPassword = true
                    )
                    PremiumTextField(
                        value = confirmText,
                        onValueChange = { confirmText = Numbers.sanitizeInteger(it).take(6); error = null },
                        label = "تأكيد الرقم السري الجديد",
                        leadingIcon = Icons.Filled.Lock,
                        keyboardType = KeyboardType.NumberPassword,
                        isPassword = true
                    )
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    )
}
