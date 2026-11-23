package com.louay.storepos.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.session.AppTheme
import com.louay.storepos.ui.theme.LocalSemanticColors
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.ui.theme.MoneyHeroStyle
import com.louay.storepos.ui.theme.LocalAppTheme
import com.louay.storepos.ui.theme.LocalDarkTheme
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.ImageStore
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.RateQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The v4 shadow — the Warm Artisan signature (spec §4): a soft shadow
 * TINTED by the theme (terracotta/amber/earth), never neutral gray. This
 * replaces v3's flat tonal depth: paper edges are defined by warm light,
 * not borders. [tint] is usually the primary (cards), the secondary
 * (amber CTAs) or the inverseSurface (bars).
 */
fun Modifier.warmShadow(
    elevation: Dp,
    shape: Shape,
    tint: Color,
    spotAlpha: Float = 0.24f,
    ambientAlpha: Float = 0.16f
): Modifier = this.shadow(
    elevation = elevation,
    shape = shape,
    clip = false,
    ambientColor = tint.copy(alpha = ambientAlpha),
    spotColor = tint.copy(alpha = spotAlpha)
)

/**
 * The v4 paper card (spec §7): the identity's paper surface at a 28dp
 * radius with an 8dp warm shadow tinted by the primary — NO border.
 * Content sits in a padded Column; clickable cards ride the shared
 * press spring.
 */
@Composable
fun WarmCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(28.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed = if (onClick != null) {
        modifier.animatedPress(interaction, pressedScale = PressSpec.Card)
    } else {
        modifier
    }
    val base = pressed
        .warmShadow(8.dp, shape, MaterialTheme.colorScheme.primary)
        .clip(shape)
        .background(MaterialTheme.colorScheme.surface)
    val clickable = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick
        )
    } else {
        Modifier
    }
    Column(
        modifier = base.then(clickable).padding(contentPadding),
        content = content
    )
}

/**
 * Design card, v4 skin («دافئ حرفي»): the paper surface at a 28dp radius
 * with the warm primary-tinted shadow — no border, no tonal flatness.
 * One treatment for ALL identities; identities change colors, not
 * geometry. Name and signature are frozen — eighteen files call this.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    val shape = RoundedCornerShape(28.dp)
    if (onClick != null) {
        // Clickable cards everywhere get the shared bouncy press scale
        // (Motion.kt) — one adoption point, app-wide coverage.
        val interaction = remember { MutableInteractionSource() }
        Card(
            modifier = modifier
                .animatedPress(interaction, pressedScale = PressSpec.Card)
                .warmShadow(8.dp, shape, MaterialTheme.colorScheme.primary),
            shape = shape, colors = colors, elevation = elevation,
            onClick = onClick, interactionSource = interaction
        ) { content() }
    } else {
        Card(
            modifier = modifier.warmShadow(8.dp, shape, MaterialTheme.colorScheme.primary),
            shape = shape, colors = colors, elevation = elevation
        ) { content() }
    }
}

/**
 * Spacing scale (v1.2-dev.4 UI overhaul): the ONLY spacing values screens
 * should use — a strict 8pt grid with a 4dp half-step. The overhaul's core
 * diagnosis was composition, not color: identical rhythm everywhere is
 * what makes the app read as one designed product instead of assembled
 * screens. New screens (purchases) are built on these tokens from birth;
 * existing screens adopt them as they are touched.
 */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp

    /** The standard screen edge inset (20dp). */
    val screen = 20.dp

    /** The standard gap between sections (24dp — same step as [lg]). */
    val section = 24.dp
}

/**
 * Chip tokens (1.4-dev.7 chips pass — «الشرائح وتصميمها وقياساتها
 * وظهور النص فيها»): ONE anatomy for every chip/pill/badge in the app,
 * replacing the per-screen copies that had drifted apart (17sp
 * labelLarge text squeezed into content-sized pills of random heights).
 *
 * Heights are FIXED, never content-driven: [Height] for standalone and
 * interactive chips (category pills, money/balance chips, filter chips,
 * suggestion chips), [HeightCompact] for non-interactive badges riding
 * inside rows and tiles (stock/status/kind badges). Radius is always
 * the full pill ([Shape]); horizontal padding 12dp / 9dp compact.
 *
 * Text is [ChipTextStyle] — the dev.6-proven recipe built from scratch
 * (NOT a copied type role): 13sp whose 19sp line box (1.46em) contains
 * Thmanyah's full 1.25em intrinsic em box with slack, platform font
 * padding OFF, em box centered and trimmed. At fontScale 1.3 the line
 * box grows to 24.7dp — still inside even the compact 28dp height — so
 * chip text can never clip or overflow at either scale.
 */
object ChipTokens {
    val Height = 36.dp
    val HeightCompact = 28.dp
    val HorizontalPadding = 12.dp
    val HorizontalPaddingCompact = 9.dp
    val Shape: Shape = CircleShape
}

/** The one text style for chip content — see [ChipTokens]. */
val ChipTextStyle = TextStyle(
    fontFamily = ThmanyahFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 13.sp,
    lineHeight = 19.sp,
    letterSpacing = 0.sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

/**
 * Section title (v4): ONE treatment for every screen's group headings —
 * Baloo ExtraBold 20sp (headlineSmall), ink. An optional terracotta
 * «عرض الكل»-style action rides the same row. Screens must not invent
 * local title styles anymore.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    // Round 3 (2026-11-23): under EXPRESSIVE a small signature-blue
    // bar leads the title — one accent that repeats across screens.
    // Other identities render the header exactly as before.
    val expressive = LocalAppTheme.current == AppTheme.EXPRESSIVE
    if (actionLabel != null && onAction != null) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (expressive) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f)
            )
            TertiaryTextButton(text = actionLabel, onClick = onAction)
        }
    } else if (expressive) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold
            )
        }
    } else {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            modifier = modifier
        )
    }
}

/**
 * Paid/remaining status chips for invoice-style rows: the sales list's
 * language, shared — a neutral «المدفوع» chip, a red debt chip while
 * money is outstanding, a settled chip when it is not. Used by the sales
 * and purchases lists alike so both sides of the shop speak the same
 * visual dialect. Soft-tint discipline: a semantic color washed to a
 * quiet tint, never a saturated fill.
 */
@Composable
fun MoneyChip(text: String, debt: Boolean = false, settled: Boolean = false) {
    val color = when {
        debt -> LocalSemanticColors.current.danger
        settled -> LocalSemanticColors.current.success
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .height(ChipTokens.Height)
            .clip(ChipTokens.Shape)
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = ChipTokens.HorizontalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = ChipTextStyle,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * The header band (v4, spec §7): a gradient cap with 28dp bottom
 * corners — for the base identity, amber melting into light caramel by
 * day and chocolate tiers by night (spec-literal). Screens place a
 * floating paper card overlapping it (POS + Dashboard headers).
 * dev.7.1: under a RAINBOW theme the light band melts inside the
 * theme's own hue family instead (secondary → primaryContainer) — the
 * hardcoded caramel endpoint never leaks into a themed world; the
 * dark branch was already scheme-routed for every theme.
 */
@Composable
fun ArtisanHeaderBand(modifier: Modifier = Modifier) {
    val dark = LocalDarkTheme.current
    val colors = MaterialTheme.colorScheme
    val artisan = LocalAppTheme.current == AppTheme.WARM_ARTISAN
    val expressive = LocalAppTheme.current == AppTheme.EXPRESSIVE
    val brush = if (dark) {
        Brush.verticalGradient(listOf(colors.surfaceContainerHigh, colors.background))
    } else if (artisan) {
        Brush.verticalGradient(listOf(colors.secondary, Color(0xFFE8B06F)))
    } else if (expressive) {
        // Round 3 (2026-11-23): the Expressive band is the signature
        // blue itself melting into its container — the boldest header
        // treatment in the app (POS + Dashboard).
        Brush.verticalGradient(listOf(colors.primary, colors.primaryContainer))
    } else {
        Brush.verticalGradient(listOf(colors.secondary, colors.primaryContainer))
    }
    Box(
        modifier = modifier
            .height(118.dp)
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(brush)
    )
}

/**
 * The attached bottom bar (v4, spec §5): full-width deep-earth bar with
 * 28dp top corners and a heavy warm shadow — the POS cart bar and the
 * sticky save/payment bars. Content reads in inverseOnSurface; the one
 * hero action inside it is an amber [PrimaryButton].
 */
@Composable
fun ArtisanBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Row(
        modifier = modifier
            .warmShadow(16.dp, shape, MaterialTheme.colorScheme.inverseSurface, spotAlpha = 0.35f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.inverseSurface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * The owner's shop logo (v1.9), decoded off the main thread through the
 * ImageStore cache and fitted inside [modifier]'s bounds. Renders nothing
 * while loading or when the file is gone — callers pair it with a brand-mark
 * fallback if they need a guaranteed visual.
 */
@Composable
fun LogoImage(
    path: String,
    modifier: Modifier = Modifier,
    maxSizePx: Int = 256
) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { ImageStore.decodeSampled(path, maxSizePx) }
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    }
}

/** The real versionName from the package manager (never a hardcoded string). */
@Composable
fun rememberAppVersionName(fallback: String = "1.3"): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: fallback
    }
}

/**
 * The hero action button, v4 skin: a 56dp AMBER full pill with warm ink
 * text (Baloo Bold — the labelLarge role) and an amber-tinted warm
 * shadow. The one dominant action per screen wears this.
 *
 * Deprecated-internal: this body was byte-identical to [PrimaryButton];
 * the name is kept for its call sites and now delegates, so the button
 * is implemented exactly once.
 */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    PrimaryButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        icon = icon
    )
}

/** The v4 primary action: a 56dp AMBER full pill — see [GradientButton]. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    // Round 3 (2026-11-23): under EXPRESSIVE the primary action wears
    // the signature blue (primary) instead of the muted secondary —
    // every screen's main action turns blue at this one point. Other
    // identities keep their exact current treatment.
    val expressive = LocalAppTheme.current == AppTheme.EXPRESSIVE
    val container = if (expressive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    val content = if (expressive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .animatedPress(interaction, pressedScale = PressSpec.Button)
            .warmShadow(6.dp, CircleShape, container, spotAlpha = 0.40f)
            .height(56.dp),
        interactionSource = interaction,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container.copy(alpha = 0.4f),
            disabledContentColor = content
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** The v4 secondary action: a 52dp TERRACOTTA full pill, cream Baloo Bold text. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .animatedPress(interaction, pressedScale = PressSpec.Button)
            .warmShadow(6.dp, CircleShape, MaterialTheme.colorScheme.primary)
            .height(52.dp),
        interactionSource = interaction,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
            disabledContentColor = MaterialTheme.colorScheme.onPrimary
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/**
 * The v4 danger action (1.5 wave B): the SecondaryButton's twin in the
 * error family — a 52dp ERROR pill, onError text — worn ONLY by the
 * confirm button of destructive [AppDialog]s (deletes, discards), never
 * as a general screen action.
 */
@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .animatedPress(interaction, pressedScale = PressSpec.Button)
            .warmShadow(6.dp, CircleShape, MaterialTheme.colorScheme.error)
            .height(52.dp),
        interactionSource = interaction,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
            disabledContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
            disabledContentColor = MaterialTheme.colorScheme.onError
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** The v4 tertiary action: a 48dp SAND pill, brown Baloo SemiBold text. */
@Composable
fun SandButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(48.dp)
            .animatedPress(interaction, pressedScale = PressSpec.Button),
        interactionSource = interaction,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = ThmanyahFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
        )
    }
}

/** The v4 tonal action (frozen v3 signature): the SAND pill — same form as [SandButton]. */
@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(48.dp)
            .animatedPress(interaction, pressedScale = PressSpec.Button),
        interactionSource = interaction,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = ThmanyahFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
        )
    }
}

/** The v4 text action: terracotta Baloo Bold — the «عرض الكل» link voice. */
@Composable
fun TertiaryTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    TextButton(
        onClick = onClick,
        modifier = modifier.animatedPress(interaction, pressedScale = PressSpec.Button),
        enabled = enabled,
        interactionSource = interaction,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/**
 * The v4 icon action: a 48dp SAND CIRCLE (1.5-A1: the 48dp touch floor)
 * with a brown icon; [selected] fills it terracotta with a cream icon.
 * Press-spring included.
 */
@Composable
fun IconActionButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainer
            )
            .animatedPress(interaction, pressedScale = PressSpec.Icon)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            tint = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * The v4 add action (spec §5): a 42dp terracotta SQUIRCLE (16dp radius)
 * with a white plus — the product-tile button from the F reference.
 * Press-spring + a light haptic tick on tap.
 */
@Composable
fun AddButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .animatedPress(interaction, pressedScale = PressSpec.Icon)
            .warmShadow(6.dp, shape, MaterialTheme.colorScheme.primary)
            .size(48.dp)
            .clip(shape)
            .background(
                if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = "إضافة",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(24.dp)
        )
    }
}

/** The shared filled-sand field colors (v4, spec §6): sand fill, no outline, ink text. */
@Composable
private fun sandFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    errorContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = MaterialTheme.colorScheme.error,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
)

/**
 * Text field, v4 skin: a quiet SAND fill (surfaceContainer) at 20dp
 * radius with NO outline — the error color is the only line that ever
 * appears. Numeric variants filter input before it reaches state.
 * Signature frozen from v3.
 */
@Composable
fun PremiumTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    supportingText: String? = null,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = true,
    isPassword: Boolean = false
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        singleLine = singleLine,
        isError = isError,
        supportingText = supportingText?.let { msg -> { Text(msg) } },
        leadingIcon = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        colors = sandFieldColors()
    )
}

/** Stock status: green available / amber low (<threshold) / red out. Pill badge. */
enum class StockStatus { AVAILABLE, LOW, OUT }

fun stockStatusOf(quantity: Double, threshold: Double = 5.0): StockStatus = when {
    quantity <= 0.0 -> StockStatus.OUT
    quantity < threshold -> StockStatus.LOW
    else -> StockStatus.AVAILABLE
}

@Composable
fun StatusBadge(quantity: Double, threshold: Double = 5.0) {
    val (label, color) = when (stockStatusOf(quantity, threshold)) {
        StockStatus.AVAILABLE -> "متوفر" to LocalSemanticColors.current.success
        StockStatus.LOW -> "منخفض" to LocalSemanticColors.current.warning
        StockStatus.OUT -> "نافد" to LocalSemanticColors.current.danger
    }
    Row(
        modifier = Modifier
            .height(ChipTokens.HeightCompact)
            .clip(ChipTokens.Shape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = ChipTokens.HorizontalPaddingCompact),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = ChipTextStyle,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Small stock pill used on POS tiles: quantity + unit, colored by status. */
@Composable
fun StockChip(quantity: Double, unit: String, modifier: Modifier = Modifier, threshold: Double = 5.0) {
    val color = when (stockStatusOf(quantity, threshold)) {
        StockStatus.AVAILABLE -> LocalSemanticColors.current.success
        StockStatus.LOW -> LocalSemanticColors.current.warning
        StockStatus.OUT -> LocalSemanticColors.current.danger
    }
    Row(
        modifier = modifier
            .height(ChipTokens.HeightCompact)
            .clip(ChipTokens.Shape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = ChipTokens.HorizontalPaddingCompact),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // maxLines = 1 + softWrap = false is a hard guarantee, not a hope: the
        // chip sizes to its content and the text can never wrap vertically
        // (v1.8 — the squeezed-chip defect in the owner's 1.7.2 screenshot).
        Text(
            "${Numbers.qty(quantity)} $unit",
            style = ChipTextStyle,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Empty state, v4 skin: a big soft SAND disc, a Baloo title, and an
 * optional one-line hint (the purge rule keeps hints rare and short).
 * Never a blank screen.
 *
 * Optional action slot: pass BOTH [actionLabel] and [onAction] (plus an
 * optional [actionIcon]) and a [PrimaryButton] renders under the hint.
 * The three params default to null and sit AFTER [modifier], so every
 * existing call site stays valid untouched and renders exactly as before.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    hint: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionIcon: ImageVector? = null
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (!hint.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = actionLabel,
                onClick = onAction,
                icon = actionIcon
            )
        }
    }
}

/**
 * Product photo from a local file path. Served from ImageStore's LruCache when possible
 * (instant on scroll rebinds), otherwise decoded off the main thread once.
 */
@Composable
fun ProductImage(
    path: String?,
    modifier: Modifier = Modifier,
    placeholderIcon: ImageVector
) {
    var bitmap by remember(path) {
        mutableStateOf(
            if (path.isNullOrBlank()) null
            else ImageStore.cachedBitmap(path)?.asImageBitmap()
        )
    }
    LaunchedEffect(path) {
        if (bitmap == null && !path.isNullOrBlank()) {
            bitmap = withContext(Dispatchers.IO) {
                ImageStore.decodeSampled(path)?.asImageBitmap()
            }
        }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                placeholderIcon, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

/**
 * Entrance (v1.7, re-specced by the 1.5 motion policy in
 * ui.designsystem.MotionPolicy): fade + a 24dp rise over 120ms,
 * NO stagger, capped at the first 8 items. Fires ONCE per [itemKey]
 * per screen (tracked by the caller-owned [seen] set), never on
 * scroll-back or recomposition. The motion master switch (the LOW
 * tier) renders entrances static — 0ms.
 */
@Composable
fun Modifier.entranceRise(itemKey: Any, index: Int, seen: MutableSet<Any>): Modifier {
    // 1.4-dev.7: the motion master switch means NO motion — no
    // exceptions: entrances render static when it is off.
    if (!LocalAnimationsEnabled.current) return this
    val firstComposition = remember(itemKey) { !seen.contains(itemKey) }
    if (!firstComposition || index >= 8) {
        if (firstComposition) seen += itemKey
        return this
    }
    val progress = remember(itemKey) { Animatable(0f) }
    LaunchedEffect(itemKey) {
        seen += itemKey
        progress.animateTo(1f, tween(120, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 24.dp.toPx()
    }
}

/** Soft pulsing placeholder used while lists load (v4: sand tier, tile radius). */
@Composable
fun ShimmerBox(modifier: Modifier = Modifier) {
    // Static mid-alpha when the motion master switch is off (1.4-dev.7):
    // the master switch means no motion anywhere, placeholders included.
    if (!LocalAnimationsEnabled.current) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "shimmerAlpha"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha))
    )
}

/**
 * Shared add/edit customer dialog — used by the Customers screen AND the POS checkout
 * sheet's quick-add, so a cashier can register a customer mid-sale for partial/credit.
 * Name is always required; when [requirePhone] is set (credit context) a valid phone is too,
 * otherwise a blank phone only shows a warning.
 */
@Composable
fun CustomerFormDialog(
    initial: CustomerEntity?,
    onDismiss: () -> Unit,
    onSave: (CustomerEntity) -> Unit,
    onDelete: (() -> Unit)? = null,
    requirePhone: Boolean = false
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    AppDialog(
        onDismissRequest = onDismiss,
        title = if (initial == null) "إضافة زبون" else "تعديل زبون",
        confirmText = "حفظ",
        onConfirm = {
            when {
                name.isBlank() -> error = "اسم الزبون مطلوب"
                requirePhone && phone.isBlank() ->
                    error = "رقم الهاتف مطلوب لإتمام بيع جزئي أو آجل"
                phone.isNotBlank() && !Numbers.isValidPhone(phone) ->
                    error = "أدخل رقم هاتف صحيح (7 إلى 15 رقمًا)"
                else -> onSave(
                    CustomerEntity(
                        id = initial?.id ?: 0,
                        name = name.trim(),
                        phone = phone,
                        createdAt = initial?.createdAt ?: System.currentTimeMillis()
                    )
                )
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PremiumTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = "اسم الزبون"
                )
                PremiumTextField(
                    value = phone,
                    onValueChange = { phone = Numbers.sanitizePhone(it); error = null },
                    label = if (requirePhone) "رقم الهاتف (مطلوب للبيع الآجل)" else "رقم الهاتف",
                    keyboardType = KeyboardType.Phone
                )
                if (phone.isBlank() && !requirePhone) {
                    Text(
                        "بدون رقم هاتف: لا إرسال واتساب",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LocalSemanticColors.current.warning
                    )
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("حذف هذا الزبون", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    )
}

// ================================================================
// Design v3 contract components — kept (names/signatures frozen) and
// re-skinned to the v4 Warm Artisan forms (spec 2026-10-24).
// ================================================================

/**
 * In-content screen header: the LARGE Baloo headline title living in
 * the content (never cramped in a top bar), an optional values-only
 * subtitle (a date, a count — never prose), and trailing actions.
 */
@Composable
fun LargeTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        actions()
    }
}

/** Search field, v4: a 52dp SAND full pill, borderless (the F reference search bar). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "بحث",
    onScan: (() -> Unit)? = null
) {
    // dev.6 — search text metrics, second (definitive) pass. dev.5
    // pinned ONE explicit style to input + placeholder, but it was
    // bodyLarge.copy(...): it KEPT the role's 15sp size and 22sp
    // lineHeight, left the platform font padding ON, and relaxed the
    // pill to a MINIMUM height — and on device the text still rendered
    // distorted, «أكبر من الحقل» (the owner, verbatim): bigger than
    // the field. The mechanism: Thmanyah Serif Display's intrinsic
    // line box is 1.25em (ascent 1000 / descent −250 on a 1000-upm em,
    // measured from the bundled OTF), so at 15sp the glyphs alone
    // demand 18.75dp before the role lineHeight and legacy font
    // padding stack on top — the line overflows the decoration box
    // the pill clips to. So this style is now built from scratch with
    // numbers that fit BY CONSTRUCTION, not copied from a role:
    // 14sp type whose 20sp line box (1.43em) CONTAINS the font's full
    // 1.25em intrinsic box (17.5dp at 1.0 scale) with slack; font
    // padding switched OFF so nothing stacks outside the line box;
    // the em box centered and trimmed inside the line. The pill
    // height is FIXED at 52dp again (a min-height let the field's
    // intrinsic measure win). At fontScale 1.3 the line box grows to
    // 26dp and the em box to 22.75dp — still contained, still one
    // line inside 52dp. Pill shape/icons unchanged; both the input
    // text and the placeholder use this ONE style object.
    val searchTextStyle = TextStyle(
        fontFamily = ThmanyahFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    )
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        textStyle = searchTextStyle,
        placeholder = {
            Text(
                placeholder,
                style = searchTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        },
        leadingIcon = {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingIcon = if (onScan != null) {
            {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable { onScan() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.QrCodeScanner,
                        contentDescription = "مسح باركود",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        } else null,
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

/**
 * Expressive segmented control (v4): connected pills on a SAND track;
 * the selected segment is a PAPER pill carrying a warm shadow and
 * terracotta Baloo Bold text. One row, equal weights, spring press on
 * every segment.
 */
@Composable
fun SegmentedGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            // 1.5-A1: the HIT box is 48dp tall; the visible pill keeps its
            // 40dp height inside it (nested — the look is unchanged).
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .animatedPress(interaction, pressedScale = PressSpec.Button)
                    .clickable(
                        interactionSource = interaction,
                        indication = null
                    ) { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .then(
                            if (selected) {
                                Modifier.warmShadow(
                                    4.dp, CircleShape, MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.surface
                            else Color.Transparent
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = ChipTextStyle,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Unified price entry (v1.3, owner-confirmed redesign): ONE field per price
// with a small [ل.س | $] denomination toggle — never two fields (lira +
// dollar) for the same price. Flipping the toggle converts the typed
// figure at the live quote, and in $ mode the live lira equivalent sits
// under the field, so a dollar price's lira value is never hidden.
// ---------------------------------------------------------------------------

/** The denomination a [PriceEntryState] is currently typed in. */
enum class PriceEntryMode { SYP, USD }

/**
 * State of ONE unified price entry: the typed [text] plus its [mode].
 *
 * Seeding (edit): a stored USD peg wins — mode $ with the peg as text —
 * otherwise mode ل.س with the stored SYP shown in the display unit. The
 * stored SYP is kept as [seededSyp]: a $-mode save with NO quote keeps
 * it untouched on an edit (a create has none, and its save is blocked by
 * the caller's guard instead — see [resolvedSyp]).
 */
class PriceEntryState {
    var text by mutableStateOf("")
    var mode by mutableStateOf(PriceEntryMode.SYP)

    /** The stored canonical SYP captured at [seed] (edit fallback); null on creates. */
    var seededSyp: Double? = null
        private set

    fun seed(sypPrice: Double?, usdPeg: Double?, displayUnit: DisplayUnit) {
        seededSyp = sypPrice
        if (usdPeg != null) {
            mode = PriceEntryMode.USD
            text = Numbers.editable(usdPeg)
        } else {
            mode = PriceEntryMode.SYP
            text = sypPrice?.let { Numbers.editable(Currency.toDisplay(it, displayUnit)) } ?: ""
        }
    }

    /** The typed figure in its own mode's denomination (0 when blank). */
    val value: Double get() = Numbers.parseDecimal(text)

    /** The USD peg this entry represents: only in $ mode with a positive figure. */
    val usdPeg: Double? get() =
        if (mode == PriceEntryMode.USD) value.takeIf { it > 0.0 } else null

    /** True when the entry carries a usable price in its chosen mode. */
    val hasValue: Boolean get() =
        if (mode == PriceEntryMode.USD) usdPeg != null else text.isNotBlank()

    /**
     * Flips the denomination, converting the typed figure at [rateOld]
     * (the side's quote rate) when one exists — typed 14,150 ل.س flips to
     * «1» $, typed $1 flips back to its display-unit lira equivalent (the
     * owner's "translate automatically"). With no quote the mode still
     * flips and the text restarts empty: figures are never converted
     * without a rate. The SYP → $ direction keeps 4 decimals (the dev.7
     * prefill discipline: a re-accepted value drifts by under 1 SYP).
     */
    fun toggle(rateOld: Double?, displayUnit: DisplayUnit) {
        val typed = text
        val rate = rateOld?.takeIf { it > 0.0 }
        if (mode == PriceEntryMode.SYP) {
            mode = PriceEntryMode.USD
            text = if (typed.isNotBlank() && rate != null) {
                Numbers.editableUsd(
                    Currency.fromDisplay(Numbers.parseDecimal(typed), displayUnit) / rate
                )
            } else ""
        } else {
            mode = PriceEntryMode.SYP
            text = if (typed.isNotBlank() && rate != null) {
                Numbers.editable(
                    Currency.toDisplay(Numbers.parseDecimal(typed) * rate, displayUnit)
                )
            } else ""
        }
    }

    /** The peg to store: [usdPeg] in $ mode, null in ل.س mode (the price is unpegged). */
    fun resolvedPeg(): Double? = usdPeg

    /**
     * The canonical OLD-lira SYP to store for this entry:
     *  - ل.س mode: the typed figure converted from the display unit
     *    (null when blank).
     *  - $ mode with a quote: the peg resolved at [rateOld] through the
     *    peg helpers (rounded to the nearest 10) — the same figure every
     *    read path computes from the stored pair.
     *  - $ mode with NO quote: [seededSyp] — an edit keeps its previously
     *    stored SYP untouched; a create has none (null) and the caller
     *    blocks the save with «أدخل سعر الليرة أو اجلب سعر الصرف».
     */
    fun resolvedSyp(displayUnit: DisplayUnit, rateOld: Double?, isSell: Boolean): Double? {
        if (mode == PriceEntryMode.SYP) {
            return if (text.isBlank()) null
            else Currency.fromDisplay(value, displayUnit)
        }
        val peg = usdPeg ?: return null
        if (rateOld != null && rateOld > 0.0) {
            return if (isSell) Currency.effectiveSellPrice(0.0, peg, rateOld)
            else Currency.effectivePurchasePrice(0.0, peg, rateOld)
        }
        return seededSyp
    }
}

/**
 * One unified price field (v1.3): label above, then the decimal field
 * with a compact [ل.س | $] toggle beside it (rendered only while the USD
 * feature is on; without it the field is a plain lira field), then — in
 * $ mode with a saved quote — the live lira equivalent «≈ …» under the
 * field. Styling is the v4 form field (label above, filled sand, 20dp
 * radius), identical to the screens' local form fields.
 */
@Composable
fun UnifiedPriceField(
    state: PriceEntryState,
    label: String,
    usdEnabled: Boolean,
    rateQuote: RateQuote?,
    isSell: Boolean,
    displayUnit: DisplayUnit,
    modifier: Modifier = Modifier,
    onChanged: () -> Unit = {}
) {
    val rateOld = if (isSell) rateQuote?.sellOld else rateQuote?.buyOld
    Column(modifier = modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = ThmanyahFamily),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextField(
                value = state.text,
                onValueChange = {
                    state.text = Numbers.sanitizeDecimal(it)
                    onChanged()
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(20.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    errorIndicatorColor = Color.Transparent,
                    errorContainerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
            if (usdEnabled) {
                PriceModeToggle(
                    mode = state.mode,
                    sypLabel = Currency.displayUnitLabel(displayUnit),
                    onSelect = { newMode ->
                        if (newMode != state.mode) {
                            state.toggle(rateOld, displayUnit)
                            onChanged()
                        }
                    }
                )
            }
        }
        // Live lira equivalent of a dollar price — always visible in $ mode.
        if (state.mode == PriceEntryMode.USD) {
            val peg = state.usdPeg
            if (peg != null && rateOld != null && rateOld > 0.0) {
                val equivalent = if (isSell) Currency.effectiveSellPrice(0.0, peg, rateOld)
                else Currency.effectivePurchasePrice(0.0, peg, rateOld)
                Spacer(Modifier.height(4.dp))
                Text(
                    "≈ ${Currency.displayMoney(equivalent, displayUnit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Compact [ل.س | $] denomination toggle — the SegmentedGroup pattern at field scale. */
@Composable
private fun PriceModeToggle(
    mode: PriceEntryMode,
    sypLabel: String,
    onSelect: (PriceEntryMode) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf(
            PriceEntryMode.SYP to sypLabel,
            PriceEntryMode.USD to "$"
        ).forEach { (option, label) ->
            val selected = mode == option
            // 1.5-A1: the HIT box is 48dp tall; the visible pill keeps its
            // compact 28dp height inside it (nested — look unchanged).
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clickable { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .height(ChipTokens.HeightCompact)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.surface
                            else Color.Transparent
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = ChipTextStyle,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * The floating bottom action bar (v4): a DEEP-EARTH pill (24dp radius)
 * floating over the content with a heavy warm shadow — the cart bar,
 * sticky save bars. Content reads in inverseOnSurface; actions inside
 * it (an amber PrimaryButton segment, chips) keep their own colors.
 */
@Composable
fun FloatingBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .warmShadow(16.dp, shape, MaterialTheme.colorScheme.inverseSurface, spotAlpha = 0.35f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.inverseSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Money figure (v4): the amount in a Baloo role with the unit suffix
 * sized down beside it — figures dominate, currency whispers.
 * [value] arrives in canonical OLD lira and renders in the shop's
 * [unit] display denomination (v1.3 — see util.Currency's display
 * layer); the suffix is that unit's word («ل.س» / «ل.س جديدة»).
 *
 * NEVER silently clipped (money law): a figure wider than its container
 * must show IN FULL or the layout adapts — a truncated amount reads as
 * a true, smaller amount on the counter. So wrapping is allowed
 * (softWrap on, no line cap: the amount + suffix flow onto extra lines
 * and the row/card grows), and as a documented last resort
 * [TextOverflow.Visible] draws even a single unbreakable figure wider
 * than its line in full instead of cutting digits. Font size is NOT
 * shrunk — the identity's sizes stand. (The old maxLines = 1 +
 * softWrap = false clipped silently; do not reintroduce it here.)
 */
@Composable
fun MoneyText(
    value: Double,
    unit: DisplayUnit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = Color.Unspecified
) {
    val suffix = Currency.displayUnitLabel(unit)
    val text = buildAnnotatedString {
        append(Numbers.money(Currency.toDisplay(value, unit)))
        if (suffix.isNotBlank()) {
            append(" ")
            withStyle(
                SpanStyle(
                    fontSize = style.fontSize * 0.55f,
                    fontWeight = FontWeight.SemiBold
                )
            ) { append(suffix) }
        }
    }
    Text(
        text,
        modifier = modifier,
        style = style,
        color = color,
        // Money law (see the doc above): wrap instead of clipping, and
        // Visible as the explicit last-resort overflow — never Clip or
        // Ellipsis, which would hide digits without any signal.
        softWrap = true,
        maxLines = Int.MAX_VALUE,
        overflow = TextOverflow.Visible
    )
}

/** The hero money figure (v4): [MoneyText] at [MoneyHeroStyle] — Wave C
 * task 4 names the style; a non-default [size] still resolves through
 * it so there is exactly one hero-money definition. */
@Composable
fun MoneyHero(
    value: Double,
    unit: DisplayUnit,
    modifier: Modifier = Modifier,
    size: TextUnit = 40.sp,
    color: Color = Color.Unspecified
) {
    MoneyText(
        value = value,
        unit = unit,
        modifier = modifier,
        style = if (size == 40.sp) MoneyHeroStyle else MoneyHeroStyle.copy(fontSize = size),
        color = color
    )
}

/** Compact stat (v4): a [WarmCard] with a PEACH squircle icon, Baloo value, caption. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    icon: ImageVector? = null
) {
    WarmCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    ) {
        if (icon != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon, contentDescription = null,
                    tint = tint ?: MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        Text(
            value,
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.ExtraBold,
            // Money law (same as MoneyText): StatTile's only call sites
            // carry money totals (InvoicesScreen's «مستحق من الزبائن» /
            // «مستحق للمورّدين»), so the value wraps instead of clipping
            // silently, with Visible as the explicit last resort.
            softWrap = true,
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Visible
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Shared soft-tint pill — the one anatomy under every semantic chip. */
@Composable
private fun SoftTintChip(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(ChipTokens.Height)
            .clip(ChipTokens.Shape)
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = ChipTokens.HorizontalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            style = ChipTextStyle,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Invoice-kind badge: purchases read amber, sales read green — soft tints only. */
@Composable
fun KindBadge(text: String, purchase: Boolean, modifier: Modifier = Modifier) {
    SoftTintChip(text, if (purchase) LocalSemanticColors.current.warning else LocalSemanticColors.current.success, modifier)
}

/** Balance chip: [MoneyChip]'s language in the soft-tint anatomy. */
@Composable
fun BalanceChip(
    text: String,
    modifier: Modifier = Modifier,
    debt: Boolean = false,
    settled: Boolean = false
) {
    val color = when {
        debt -> LocalSemanticColors.current.danger
        settled -> LocalSemanticColors.current.success
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    SoftTintChip(text, color, modifier)
}

/**
 * The shared bottom-sheet wrapper (v4): 32dp top corners and a SAND
 * drag handle, on the identity paper surface. Sheets put their
 * PrimaryButton at the bottom of [content].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        },
        content = content
    )
}

/** The two AppDialog voices: a normal confirmation, and a destructive one. */
enum class AppDialogKind { Confirm, Danger }

/**
 * THE shared dialog (1.5 wave B): every confirm/delete/form dialog in
 * the app rides this one component instead of a raw AlertDialog, so
 * dialogs stop improvising their own shapes and buttons.
 *
 * Warm Artisan skin: the identity paper surface at a 28dp radius with
 * the warm primary-tinted shadow (the WarmCard treatment), title in
 * titleLarge Bold, body in bodyMedium onSurfaceVariant. Buttons are
 * the unified family — [SandButton] to dismiss, [PrimaryButton] to
 * confirm, [DangerButton] when [kind] is [AppDialogKind.Danger] — so
 * they carry PressSpec and the master motion switch for free.
 *
 * Either [message] (plain text) or [content] (form fields, pickers,
 * custom rows) supplies the body; both may be given together. Pass
 * [dismissText] = null for single-action notices. Call-site state
 * stays OUTSIDE this call (as with AlertDialog before it), so
 * [onConfirm] can read the form state the dialog edits. Digits stay
 * Western: call sites format numbers with [Numbers] exactly as before.
 */
@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
    dismissText: String? = "إلغاء",
    onDismiss: (() -> Unit)? = null,
    kind: AppDialogKind = AppDialogKind.Confirm,
    confirmEnabled: Boolean = true
) {
    val shape = RoundedCornerShape(28.dp)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .warmShadow(8.dp, shape, MaterialTheme.colorScheme.primary)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            message?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            content?.let { it() }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dismissText != null) {
                    SandButton(
                        text = dismissText,
                        onClick = { (onDismiss ?: onDismissRequest)() },
                        modifier = Modifier.weight(1f)
                    )
                }
                when (kind) {
                    AppDialogKind.Confirm -> PrimaryButton(
                        text = confirmText,
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        modifier = Modifier.weight(1f)
                    )
                    AppDialogKind.Danger -> DangerButton(
                        text = confirmText,
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}


