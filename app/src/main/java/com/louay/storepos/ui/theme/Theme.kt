package com.louay.storepos.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.louay.storepos.data.session.AppTheme

/**
 * Design system v4 — «دافئ حرفي» (Warm Artisan, spec 2026-10-24).
 *
 * The product's BASE identity is [AppTheme.WARM_ARTISAN]: the
 * owner-chosen direction F — cream/sand world, terracotta + amber,
 * deep-earth bars — recorded EXACTLY from spec §1 (its light and dark
 * schemes are literal, not derived: [artisanLightScheme] /
 * [artisanDarkScheme]). The eight v1.9 brand identities were deleted by
 * owner order. 1.4-dev.7 adds seven ADDITIVE rainbow themes beside the
 * base (RAINBOW_* — full standalone hue-family schemes, rebuilt in
 * dev.7.1 after the accent-only derivation was rejected on device; see
 * the rainbow section below). [schemeFor]
 * returns each identity's exact scheme for the mode. The 450ms color
 * crossfade on mode switches is kept.
 */
// 1.5-A1: the retired v3 palette constants (PrimaryTeal/Deep/Dark,
// SecondarySlate, HairlineLight/Dark) are deleted — grep-verified zero
// call sites anywhere in the codebase. (The documents' teal constants
// live inside the PDF/Excel generators themselves, not here.)
//
// 1.5-B semantic colors — per-mode success/warning/danger tokens.
//
// The old single-value tokens below FAILED WCAG ≥ 4.5:1 on the surfaces
// they are drawn on as text/icons (WCAG relative-luminance formula,
// measured against the Warm Artisan surfaces; the tour report's numbers
// reproduce exactly): AccentRed on dark surface 2.92:1, AccentGreen on
// light surface 3.41:1, AccentAmber on light 4.17:1 AND on dark 3.88:1.
// No single value can pass both modes (a color dark enough for a
// near-white surface is too dark for a near-black one, and vice versa),
// so each meaning now has a light value and a dark value, in the same
// hue family as the original — the Warm Artisan identity is unchanged,
// and the seven rainbow themes' primaries are untouched (meaning colors
// are theme-independent, exactly like the error family, which the file
// already copies verbatim across all rainbow schemes).
//
// Contract surface set (where these tokens are actually used: status
// text, stock chips, debt figures): surface, background, surfaceVariant
// and surfaceContainer of the mode. Every new value clears ≥ 4.5:1 on
// all four; the two dark values additionally clear the whole dark
// container ladder, and the light values clear containerHigh too.
// RESIDUAL GAP — CLOSED by 1.5-C (below): the gap recorded here
// (direct text on the darkest light container, surfaceContainerHighest
// #EAD09E: success 4.37, warning 4.08, danger 4.38) is gone with the
// 1.5-C values — direct text there now reads 5.84 / 5.79 / 6.01, and
// the badge model that motivated 1.5-C (text on a 14% tint of itself
// composited over the card) clears ≥ 4.5:1 on EVERY container of both
// modes (worst case 4.75:1, per-token tables below). No call-site
// surface ban is needed anymore.
//
// The legacy single-value vals are kept UNCHANGED so existing call
// sites still compile, but are deprecated: new code must read
// LocalSemanticColors.current, which StorePosTheme provides per mode.
// Migrating the existing call sites (Components.kt, DashboardScreen.kt,
// SettingsScreen.kt) to the local is a follow-up that touches files
// outside this file's scope and is NOT done here.
@Deprecated("Use LocalSemanticColors.current.success — this single value fails contrast in light mode (3.41:1).")
val AccentGreen = Color(0xFF1F9D63)
@Deprecated("Use LocalSemanticColors.current.warning — this single value fails contrast in both modes (light 4.17:1, dark 3.88:1).")
val AccentAmber = Color(0xFFB26A00)
@Deprecated("Use LocalSemanticColors.current.danger — this single value fails contrast in dark mode (2.92:1).")
val AccentRed = Color(0xFFC62828)

/** Success / warning / danger text+icon colors for one mode. */
data class SemanticColors(
    val success: Color,
    val warning: Color,
    val danger: Color
)

// Light mode: each value deepened one-to-two steps inside its hue family
// vs the original until it clears ≥ 4.5:1 on surface, background,
// surfaceVariant and surfaceContainer (see contrast table in the 1.5-B report).
// 1.5-C (badge fix, recomputed from these values, WCAG luminance +
// alpha compositing): a status badge does NOT sit on the bare card —
// its text sits on a 14% tint of ITSELF over the card (StatusBadge /
// StockChip, Components.kt), and the 1.5-B values collapsed there:
// on surfaceContainer 4.48 / 4.23 / 4.37 and on surfaceContainerHighest
// 3.64 / 3.45 / 3.57 (all < 4.5). Deepened ~20% further inside the same
// hue families, the badge ratios become: surfaceContainer
// 5.85 / 5.83 / 5.88, surfaceContainerHighest 4.75 / 4.75 / 4.79 —
// ≥ 4.5:1 on every light container, tint included.
val AccentGreenLight = Color(0xFF105633)
val AccentAmberLight = Color(0xFF6E4100)
val AccentRedLight = Color(0xFF911616)
val LightSemanticColors = SemanticColors(
    success = AccentGreenLight,
    warning = AccentAmberLight,
    danger = AccentRedLight
)

// Dark mode: each value lightened inside its hue family until it clears
// ≥ 4.5:1 on every dark surface, including surfaceContainerHighest.
// 1.5-C (badge fix, same recomputation as the light block): direct
// text passed (4.93 / 5.04 / 5.07 on surfaceContainerHighest) but the
// 14% self-tint badge on that darkest card fell to 3.98 / 3.89 / 3.92.
// Lightened toward white inside the same hue families, the badge on
// surfaceContainerHighest now reads 4.77 / 4.77 / 4.77 and direct text
// 6.30 / 6.50 / 6.49 — ≥ 4.5:1 on every dark container, tint included.
val AccentGreenDark = Color(0xFF89DDB2)
val AccentAmberDark = Color(0xFFF5C882)
val AccentRedDark = Color(0xFFFFC0B3)
val DarkSemanticColors = SemanticColors(
    success = AccentGreenDark,
    warning = AccentAmberDark,
    danger = AccentRedDark
)

/** The active mode's semantic colors — provided per mode by [StorePosTheme]. */
val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

// ---------------------------------------------------------------- Identities

/** One appearance (day or night) of a brand identity — the raw palette record. */
data class IdentityColors(
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val outline: Color
)

/**
 * A visual identity: its day palette, its night palette, and the
 * EXACT spec schemes, which [schemeFor] returns verbatim instead of
 * deriving roles from the recorded colors.
 * WARM_ARTISAN is the base; the RAINBOW_* accents sit beside it (see
 * [BrandIdentities]).
 */
data class BrandIdentity(
    val light: IdentityColors,
    val dark: IdentityColors,
    val exactLight: ColorScheme? = null,
    val exactDark: ColorScheme? = null
)

/** Per-channel linear blend: [f] = 0 → [a], 1 → [b]. */
fun mixColors(a: Color, b: Color, f: Float): Color = Color(
    red = a.red + (b.red - a.red) * f,
    green = a.green + (b.green - a.green) * f,
    blue = a.blue + (b.blue - a.blue) * f,
    alpha = a.alpha + (b.alpha - a.alpha) * f
)

// ------------------------------------------------------- Warm Artisan (§1 exact)

private val ArtisanInk = Color(0xFF47260F)

/** Direction F, day — spec §1 verbatim. */
val artisanLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFFA34D1E),
    onPrimary = Color(0xFFFFF6E8),
    primaryContainer = Color(0xFFF6D9B8),
    onPrimaryContainer = Color(0xFF5A2C0D),
    secondary = Color(0xFFD9903F),
    onSecondary = Color(0xFF3A1E05),
    secondaryContainer = Color(0xFFF9E3BC),
    onSecondaryContainer = Color(0xFF6B3D0E),
    tertiary = Color(0xFF7C7A3F),
    onTertiary = Color(0xFFFFFBEF),
    tertiaryContainer = Color(0xFFECE9C8),
    onTertiaryContainer = Color(0xFF3E3D1C),
    background = Color(0xFFFAF2E3),
    onBackground = ArtisanInk,
    surface = Color(0xFFFFFDF7),
    onSurface = ArtisanInk,
    surfaceVariant = Color(0xFFF3E5C6),
    // 1.5-B: deepened one step inside the warm taupe family from #8A6A52
    // (3.95:1 vs surfaceVariant — failing) to #7A5A44 (4.99:1 — passing).
    onSurfaceVariant = Color(0xFF7A5A44),
    surfaceDim = Color(0xFFF2E5CB),
    surfaceBright = Color(0xFFFFFDF7),
    surfaceContainerLowest = Color(0xFFFFFDF7),
    surfaceContainerLow = Color(0xFFFCF6E9),
    surfaceContainer = Color(0xFFF7E9CF),
    surfaceContainerHigh = Color(0xFFF1DDB2),
    surfaceContainerHighest = Color(0xFFEAD09E),
    // 1.5-C: bar deepened one step inside the deep-earth family
    // (#7C3A12 → #6B3010) for the equivalent-currency line, which is
    // drawn in inverseOnSurface at 65% alpha over this bar: recomputed
    // 4.27:1 → 4.91:1 at that same 65% (at 75% it reads 5.99:1; the
    // solid total over the bar rises 7.75:1 → 9.31:1).
    inverseSurface = Color(0xFF6B3010),
    inverseOnSurface = Color(0xFFFFF3DF),
    inversePrimary = Color(0xFFEFAE5F),
    outline = Color(0xFFDEC9A4),
    outlineVariant = Color(0xFFEDDCBC),
    scrim = Color(0xFF331A06),
    error = Color(0xFFB23A26),
    onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2),
    onErrorContainer = Color(0xFF6E1F10)
)

/** Direction F, night — warm chocolate, spec §1 verbatim (gaps derived warm). */
val artisanDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFE09543),
    onPrimary = Color(0xFF331B05),
    primaryContainer = Color(0xFF5F3410),
    onPrimaryContainer = Color(0xFFF9DCB4),
    secondary = Color(0xFFE8A858),
    onSecondary = Color(0xFF2E1A04),
    secondaryContainer = Color(0xFF54360F),
    onSecondaryContainer = Color(0xFFF5D9AE),
    tertiary = Color(0xFFB9B96F),
    onTertiary = Color(0xFF23230C),
    tertiaryContainer = Color(0xFF46431C),
    onTertiaryContainer = Color(0xFFE3E3B0),
    background = Color(0xFF221407),
    onBackground = Color(0xFFF7E8CE),
    surface = Color(0xFF2E1B0B),
    onSurface = Color(0xFFF7E8CE),
    surfaceVariant = Color(0xFF402A12),
    onSurfaceVariant = Color(0xFFC8A97E),
    surfaceDim = Color(0xFF1E1005),
    surfaceBright = Color(0xFF3A2410),
    surfaceContainerLowest = Color(0xFF241305),
    surfaceContainerLow = Color(0xFF2A1708),
    surfaceContainer = Color(0xFF3A2410),
    surfaceContainerHigh = Color(0xFF4A2E13),
    surfaceContainerHighest = Color(0xFF5A3B17),
    inverseSurface = Color(0xFFF3E3C2),
    // 1.5-C: darkened inside the warm-brown family (#4A2A0E → #2E1804)
    // for the equivalent-currency line at 65% alpha over the light
    // inverseSurface bar: recomputed 3.95:1 → 4.80:1 at that same 65%
    // (at 75% it reads 6.53:1; the solid pair rises 10.18:1 → 13.28:1).
    inverseOnSurface = Color(0xFF2E1804),
    inversePrimary = Color(0xFF8F4517),
    outline = Color(0xFF6E4E26),
    outlineVariant = Color(0xFF4E3517),
    scrim = Color(0xFF331A06),
    error = Color(0xFFE88A73),
    onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418),
    onErrorContainer = Color(0xFFF5C4B2)
)

// --------------------------------- Expressive identity (design lab, 2026-11-23)
//
// Owner-adopted 2026-11-23 (design-lab verdict): Material 3 Expressive,
// lightened, on a fixed blue signature — the app's NEW DEFAULT identity.
// Full standalone schemes in the Material You tonal manner (like the
// rainbow themes): every role from the blue family. Warm Artisan and the
// rainbow themes remain selectable in Settings — additive, never removed.

/** Expressive, day — blue signature #1D6FB8. */
val expressiveLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF1D6FB8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E6F7),
    onPrimaryContainer = Color(0xFF0B3556),
    secondary = Color(0xFF52637A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD9E2EE),
    onSecondaryContainer = Color(0xFF1C2A3A),
    tertiary = Color(0xFF147D74),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCDEAE4),
    onTertiaryContainer = Color(0xFF06332E),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF131A21),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF131A21),
    surfaceVariant = Color(0xFFE3EAF2),
    onSurfaceVariant = Color(0xFF44515F),
    surfaceDim = Color(0xFFDCE3EB),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F9),
    surfaceContainer = Color(0xFFEBF1F7),
    surfaceContainerHigh = Color(0xFFE2EAF2),
    surfaceContainerHighest = Color(0xFFD8E2ED),
    inverseSurface = Color(0xFF1B2733),
    inverseOnSurface = Color(0xFFEAF1F8),
    inversePrimary = Color(0xFF9CC3EC),
    outline = Color(0xFF75828F),
    outlineVariant = Color(0xFFC3CEDA),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26),
    onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2),
    onErrorContainer = Color(0xFF6E1F10)
)

/** Expressive, night — deep blue-grey world, bright blue signature. */
val expressiveDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF9CC3EC),
    onPrimary = Color(0xFF0B2C49),
    primaryContainer = Color(0xFF144A75),
    onPrimaryContainer = Color(0xFFD6E6F7),
    secondary = Color(0xFFB9C8DA),
    onSecondary = Color(0xFF24313F),
    secondaryContainer = Color(0xFF3A4A5C),
    onSecondaryContainer = Color(0xFFD9E2EE),
    tertiary = Color(0xFF8FD8CC),
    onTertiary = Color(0xFF06332E),
    tertiaryContainer = Color(0xFF0F4C44),
    onTertiaryContainer = Color(0xFFCDEAE4),
    background = Color(0xFF0E141A),
    onBackground = Color(0xFFDFE7EF),
    surface = Color(0xFF0E141A),
    onSurface = Color(0xFFDFE7EF),
    surfaceVariant = Color(0xFF3A4754),
    onSurfaceVariant = Color(0xFFC3CEDA),
    surfaceDim = Color(0xFF0E141A),
    surfaceBright = Color(0xFF333E49),
    surfaceContainerLowest = Color(0xFF090E13),
    surfaceContainerLow = Color(0xFF151D25),
    surfaceContainer = Color(0xFF19222B),
    surfaceContainerHigh = Color(0xFF232E38),
    surfaceContainerHighest = Color(0xFF2E3A45),
    inverseSurface = Color(0xFFDFE7EF),
    inverseOnSurface = Color(0xFF27313B),
    inversePrimary = Color(0xFF1D6FB8),
    outline = Color(0xFF8B98A5),
    outlineVariant = Color(0xFF3A4754),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73),
    onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418),
    onErrorContainer = Color(0xFFF5C4B2)
)

// ------------------------------------------- Rainbow themes (1.4-dev.7.1)
//
// Seven ADDITIVE themes beside the base identity (owner: «إضافة للثيم
// الأساسي وليس استبدالًا له»). dev.7 derived them from the artisan
// schemes by re-hueing ONLY the accent family — the owner device-tested
// that and rejected it («ثيمات فاشلة، ولا تطبق على كل الأسطح»): the
// world stayed artisan-brown under colored buttons, yellow rendered
// mustard-brown, dark blue clashed sky-on-chocolate. dev.7.1 therefore
// defines each rainbow theme as a FULL standalone ColorScheme in the
// Material You tonal manner: EVERY role — primary/secondary/tertiary,
// their containers, background, the whole surface-container ladder,
// inverse roles and outlines — is drawn from the theme's own hue
// family. Light mode: a pale hue-tinted world with a saturated
// tone-40 primary. Dark mode: a deep hue-ink world with a tone-80
// primary and a dark onPrimary. YELLOW is vivid amber in both modes
// (light #F5B800, dark #FFD740) with near-black on-colors — never
// brown, mustard or olive. The ERROR family is copied verbatim from
// the artisan scheme of the same mode in every rainbow theme:
// meaning-colors never re-hue.

val rainbowRedLight: ColorScheme = lightColorScheme(
    primary = Color(0xFFBA1A1A), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDAD6), onPrimaryContainer = Color(0xFF410002),
    secondary = Color(0xFF775651), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDAD6), onSecondaryContainer = Color(0xFF2C1512),
    tertiary = Color(0xFF705C2E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF8E19B), onTertiaryContainer = Color(0xFF241A00),
    background = Color(0xFFFFF8F6), onBackground = Color(0xFF251918),
    surface = Color(0xFFFFF8F6), onSurface = Color(0xFF251918),
    surfaceVariant = Color(0xFFF5DDDA), onSurfaceVariant = Color(0xFF534341),
    surfaceDim = Color(0xFFE8D6D3), surfaceBright = Color(0xFFFFF8F6),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFEF1EE),
    surfaceContainer = Color(0xFFFAEAE8),
    surfaceContainerHigh = Color(0xFFF5E2DF),
    surfaceContainerHighest = Color(0xFFEFDBD8),
    surfaceTint = Color(0xFFBA1A1A),
    inverseSurface = Color(0xFF362F2E), inverseOnSurface = Color(0xFFFBEDEB),
    inversePrimary = Color(0xFFFFB4AB),
    outline = Color(0xFF857370), outlineVariant = Color(0xFFD8C2BE),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26), onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2), onErrorContainer = Color(0xFF6E1F10)
)
val rainbowRedDark: ColorScheme = darkColorScheme(
    primary = Color(0xFFFFB4AB), onPrimary = Color(0xFF690005),
    primaryContainer = Color(0xFF93000A), onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = Color(0xFFE7BDB6), onSecondary = Color(0xFF442926),
    secondaryContainer = Color(0xFF5D3F3B), onSecondaryContainer = Color(0xFFFFDAD6),
    tertiary = Color(0xFFDEC48C), onTertiary = Color(0xFF3E2F04),
    tertiaryContainer = Color(0xFF574511), onTertiaryContainer = Color(0xFFF8E19B),
    background = Color(0xFF1A1110), onBackground = Color(0xFFF1DEDC),
    surface = Color(0xFF1A1110), onSurface = Color(0xFFF1DEDC),
    surfaceVariant = Color(0xFF534341), onSurfaceVariant = Color(0xFFD8C2BE),
    surfaceDim = Color(0xFF1A1110), surfaceBright = Color(0xFF423735),
    surfaceContainerLowest = Color(0xFF140B0A),
    surfaceContainerLow = Color(0xFF231918),
    surfaceContainer = Color(0xFF271D1B),
    surfaceContainerHigh = Color(0xFF322624),
    surfaceContainerHighest = Color(0xFF3E3230),
    surfaceTint = Color(0xFFFFB4AB),
    inverseSurface = Color(0xFFF1DEDC), inverseOnSurface = Color(0xFF392E2C),
    inversePrimary = Color(0xFFBA1A1A),
    outline = Color(0xFFA08C89), outlineVariant = Color(0xFF534341),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73), onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418), onErrorContainer = Color(0xFFF5C4B2)
)

val rainbowOrangeLight: ColorScheme = lightColorScheme(
    primary = Color(0xFFB45700), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCBF), onPrimaryContainer = Color(0xFF4A2700),
    secondary = Color(0xFF815D2F), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF9DFBB), onSecondaryContainer = Color(0xFF2E1E05),
    tertiary = Color(0xFF5E6B1E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE4EBB0), onTertiaryContainer = Color(0xFF1C2400),
    background = Color(0xFFFFF8F1), onBackground = Color(0xFF27190A),
    surface = Color(0xFFFFF8F1), onSurface = Color(0xFF27190A),
    surfaceVariant = Color(0xFFF3DFC8), onSurfaceVariant = Color(0xFF584226),
    surfaceDim = Color(0xFFEDDCC4), surfaceBright = Color(0xFFFFF8F1),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFEF2E4),
    surfaceContainer = Color(0xFFFBEBD7),
    surfaceContainerHigh = Color(0xFFF6E2C6),
    surfaceContainerHighest = Color(0xFFF0D8B4),
    surfaceTint = Color(0xFFB45700),
    inverseSurface = Color(0xFF3A2C1B), inverseOnSurface = Color(0xFFFBEEDD),
    inversePrimary = Color(0xFFFFB877),
    outline = Color(0xFF8C7355), outlineVariant = Color(0xFFDEC2A2),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26), onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2), onErrorContainer = Color(0xFF6E1F10)
)
val rainbowOrangeDark: ColorScheme = darkColorScheme(
    primary = Color(0xFFFFB877), onPrimary = Color(0xFF6B3A00),
    primaryContainer = Color(0xFF7C4A03), onPrimaryContainer = Color(0xFFFFDCBF),
    secondary = Color(0xFFE3C09A), onSecondary = Color(0xFF4A3312),
    secondaryContainer = Color(0xFF63471F), onSecondaryContainer = Color(0xFFFBE3C2),
    tertiary = Color(0xFFC3CE7E), onTertiary = Color(0xFF2E3600),
    tertiaryContainer = Color(0xFF454E12), onTertiaryContainer = Color(0xFFE4EBB0),
    background = Color(0xFF1D1307), onBackground = Color(0xFFF4E3CE),
    surface = Color(0xFF1D1307), onSurface = Color(0xFFF4E3CE),
    surfaceVariant = Color(0xFF584226), onSurfaceVariant = Color(0xFFDEC2A2),
    surfaceDim = Color(0xFF1D1307), surfaceBright = Color(0xFF453619),
    surfaceContainerLowest = Color(0xFF170D03),
    surfaceContainerLow = Color(0xFF271A0C),
    surfaceContainer = Color(0xFF2C1F0E),
    surfaceContainerHigh = Color(0xFF372815),
    surfaceContainerHighest = Color(0xFF43311B),
    surfaceTint = Color(0xFFFFB877),
    inverseSurface = Color(0xFFF4E3CE), inverseOnSurface = Color(0xFF3A2B16),
    inversePrimary = Color(0xFFB45700),
    outline = Color(0xFFA68A68), outlineVariant = Color(0xFF584226),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73), onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418), onErrorContainer = Color(0xFFF5C4B2)
)

val rainbowYellowLight: ColorScheme = lightColorScheme(
    primary = Color(0xFFF5B800), onPrimary = Color(0xFF211B00),
    primaryContainer = Color(0xFFFFECB3), onPrimaryContainer = Color(0xFF3A2A00),
    secondary = Color(0xFFC08A00), onSecondary = Color(0xFF1F1800),
    secondaryContainer = Color(0xFFFBE9B7), onSecondaryContainer = Color(0xFF3A2C00),
    tertiary = Color(0xFF6B7A1F), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE6EDB4), onTertiaryContainer = Color(0xFF202600),
    background = Color(0xFFFFFBEB), onBackground = Color(0xFF211C05),
    surface = Color(0xFFFFFBEB), onSurface = Color(0xFF211C05),
    surfaceVariant = Color(0xFFF1E3AC), onSurfaceVariant = Color(0xFF544D24),
    surfaceDim = Color(0xFFEFE0A8), surfaceBright = Color(0xFFFFFBEB),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF3D3),
    surfaceContainer = Color(0xFFF8EEC4),
    surfaceContainerHigh = Color(0xFFF3E5AE),
    surfaceContainerHighest = Color(0xFFEDDC97),
    surfaceTint = Color(0xFFF5B800),
    inverseSurface = Color(0xFF37310F), inverseOnSurface = Color(0xFFF7EFBE),
    inversePrimary = Color(0xFFFFD54F),
    outline = Color(0xFF857C52), outlineVariant = Color(0xFFD8CC92),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26), onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2), onErrorContainer = Color(0xFF6E1F10)
)
val rainbowYellowDark: ColorScheme = darkColorScheme(
    primary = Color(0xFFFFD740), onPrimary = Color(0xFF221B00),
    primaryContainer = Color(0xFF5F4C00), onPrimaryContainer = Color(0xFFFFECB3),
    secondary = Color(0xFFFFCA28), onSecondary = Color(0xFF221B00),
    secondaryContainer = Color(0xFF574500), onSecondaryContainer = Color(0xFFFFE082),
    tertiary = Color(0xFFC5D66A), onTertiary = Color(0xFF263000),
    tertiaryContainer = Color(0xFF3F4C0E), onTertiaryContainer = Color(0xFFE6EDB4),
    background = Color(0xFF191405), onBackground = Color(0xFFF3EBC8),
    surface = Color(0xFF191405), onSurface = Color(0xFFF3EBC8),
    surfaceVariant = Color(0xFF4C4524), onSurfaceVariant = Color(0xFFD8CC92),
    surfaceDim = Color(0xFF191405), surfaceBright = Color(0xFF413A1C),
    surfaceContainerLowest = Color(0xFF120E02),
    surfaceContainerLow = Color(0xFF221C07),
    surfaceContainer = Color(0xFF27200A),
    surfaceContainerHigh = Color(0xFF322A10),
    surfaceContainerHighest = Color(0xFF3E3416),
    surfaceTint = Color(0xFFFFD740),
    inverseSurface = Color(0xFFF3EBC8), inverseOnSurface = Color(0xFF35300F),
    inversePrimary = Color(0xFFF5B800),
    outline = Color(0xFFA2986C), outlineVariant = Color(0xFF4C4524),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73), onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418), onErrorContainer = Color(0xFFF5C4B2)
)

val rainbowGreenLight: ColorScheme = lightColorScheme(
    primary = Color(0xFF2E7D32), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDEBCE), onPrimaryContainer = Color(0xFF0C3A13),
    secondary = Color(0xFF4E6B4A), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E8D3), onSecondaryContainer = Color(0xFF1A2E12),
    tertiary = Color(0xFF2F6B5E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCDEAE1), onTertiaryContainer = Color(0xFF0C332A),
    background = Color(0xFFF4FBF2), onBackground = Color(0xFF182418),
    surface = Color(0xFFF4FBF2), onSurface = Color(0xFF182418),
    surfaceVariant = Color(0xFFDDEBD8), onSurfaceVariant = Color(0xFF424D3E),
    surfaceDim = Color(0xFFDEEAD6), surfaceBright = Color(0xFFF4FBF2),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEDF6EA),
    surfaceContainer = Color(0xFFE6F2E1),
    surfaceContainerHigh = Color(0xFFD9EDD2),
    surfaceContainerHighest = Color(0xFFCDE3BE),
    surfaceTint = Color(0xFF2E7D32),
    inverseSurface = Color(0xFF2C352A), inverseOnSurface = Color(0xFFEAF3E4),
    inversePrimary = Color(0xFFA5D6A7),
    outline = Color(0xFF727D6E), outlineVariant = Color(0xFFC2CDB9),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26), onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2), onErrorContainer = Color(0xFF6E1F10)
)
val rainbowGreenDark: ColorScheme = darkColorScheme(
    primary = Color(0xFF6FCF7E), onPrimary = Color(0xFF0B3814),
    primaryContainer = Color(0xFF14501F), onPrimaryContainer = Color(0xFFC9F2D2),
    secondary = Color(0xFFA9CFA0), onSecondary = Color(0xFF1E3316),
    secondaryContainer = Color(0xFF354D2C), onSecondaryContainer = Color(0xFFD7E8D3),
    tertiary = Color(0xFF6FBFA9), onTertiary = Color(0xFF0C332A),
    tertiaryContainer = Color(0xFF1D4A3E), onTertiaryContainer = Color(0xFFCDEAE1),
    background = Color(0xFF0E1509), onBackground = Color(0xFFDEEDD6),
    surface = Color(0xFF0E1509), onSurface = Color(0xFFDEEDD6),
    surfaceVariant = Color(0xFF424D3E), onSurfaceVariant = Color(0xFFC2CDB9),
    surfaceDim = Color(0xFF0E1509), surfaceBright = Color(0xFF37452E),
    surfaceContainerLowest = Color(0xFF090F05),
    surfaceContainerLow = Color(0xFF16220E),
    surfaceContainer = Color(0xFF1A2811),
    surfaceContainerHigh = Color(0xFF22331A),
    surfaceContainerHighest = Color(0xFF2C4022),
    surfaceTint = Color(0xFF6FCF7E),
    inverseSurface = Color(0xFFDEEDD6), inverseOnSurface = Color(0xFF2C352A),
    inversePrimary = Color(0xFF2E7D32),
    outline = Color(0xFF8B9784), outlineVariant = Color(0xFF424D3E),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73), onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418), onErrorContainer = Color(0xFFF5C4B2)
)

val rainbowBlueLight: ColorScheme = lightColorScheme(
    primary = Color(0xFF1565C0), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E6F7), onPrimaryContainer = Color(0xFF0B2C52),
    secondary = Color(0xFF40657F), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E5F2), onSecondaryContainer = Color(0xFF0E2A3D),
    tertiary = Color(0xFF565D9E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDFE0F7), onTertiaryContainer = Color(0xFF1B1B45),
    background = Color(0xFFF2F7FE), onBackground = Color(0xFF131C26),
    surface = Color(0xFFF2F7FE), onSurface = Color(0xFF131C26),
    surfaceVariant = Color(0xFFD9E4F2), onSurfaceVariant = Color(0xFF3E4A5C),
    surfaceDim = Color(0xFFDCE8F4), surfaceBright = Color(0xFFF2F7FE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEAF2FC),
    surfaceContainer = Color(0xFFE2EDFA),
    surfaceContainerHigh = Color(0xFFD6E5F6),
    surfaceContainerHighest = Color(0xFFC8DBF1),
    surfaceTint = Color(0xFF1565C0),
    inverseSurface = Color(0xFF2A3441), inverseOnSurface = Color(0xFFEAF1FA),
    inversePrimary = Color(0xFFA8CDF5),
    outline = Color(0xFF6E7B8E), outlineVariant = Color(0xFFBECBDC),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26), onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2), onErrorContainer = Color(0xFF6E1F10)
)
val rainbowBlueDark: ColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA), onPrimary = Color(0xFF0A305F),
    primaryContainer = Color(0xFF174B8F), onPrimaryContainer = Color(0xFFD6E6F7),
    secondary = Color(0xFFA9C3DC), onSecondary = Color(0xFF12334D),
    secondaryContainer = Color(0xFF2C4A63), onSecondaryContainer = Color(0xFFD3E5F2),
    tertiary = Color(0xFFB9BCE8), onTertiary = Color(0xFF262A52),
    tertiaryContainer = Color(0xFF3C4070), onTertiaryContainer = Color(0xFFDFE0F7),
    background = Color(0xFF0A1220), onBackground = Color(0xFFDBE7F7),
    surface = Color(0xFF0A1220), onSurface = Color(0xFFDBE7F7),
    surfaceVariant = Color(0xFF3E4A5C), onSurfaceVariant = Color(0xFFBECBDC),
    surfaceDim = Color(0xFF0A1220), surfaceBright = Color(0xFF323F55),
    surfaceContainerLowest = Color(0xFF060C16),
    surfaceContainerLow = Color(0xFF101A2C),
    surfaceContainer = Color(0xFF142134),
    surfaceContainerHigh = Color(0xFF1E2C44),
    surfaceContainerHighest = Color(0xFF283750),
    surfaceTint = Color(0xFFA8C7FA),
    inverseSurface = Color(0xFFDBE7F7), inverseOnSurface = Color(0xFF2A3441),
    inversePrimary = Color(0xFF1565C0),
    outline = Color(0xFF8794A8), outlineVariant = Color(0xFF3E4A5C),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73), onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418), onErrorContainer = Color(0xFFF5C4B2)
)

val rainbowIndigoLight: ColorScheme = lightColorScheme(
    primary = Color(0xFF3949AB), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDE1F5), onPrimaryContainer = Color(0xFF131B4D),
    secondary = Color(0xFF4A5585), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDBE0F7), onSecondaryContainer = Color(0xFF16204A),
    tertiary = Color(0xFF7A4E8C), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF0DCF7), onTertiaryContainer = Color(0xFF35124A),
    background = Color(0xFFF4F5FE), onBackground = Color(0xFF14152A),
    surface = Color(0xFFF4F5FE), onSurface = Color(0xFF14152A),
    surfaceVariant = Color(0xFFDEE0F2), onSurfaceVariant = Color(0xFF42455E),
    surfaceDim = Color(0xFFDFE2F3), surfaceBright = Color(0xFFF4F5FE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEDEFFB),
    surfaceContainer = Color(0xFFE5E8F9),
    surfaceContainerHigh = Color(0xFFD9DEF5),
    surfaceContainerHighest = Color(0xFFCBD2F0),
    surfaceTint = Color(0xFF3949AB),
    inverseSurface = Color(0xFF2C2E42), inverseOnSurface = Color(0xFFEDEDFB),
    inversePrimary = Color(0xFFB3BCE8),
    outline = Color(0xFF74778E), outlineVariant = Color(0xFFC3C5DC),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26), onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2), onErrorContainer = Color(0xFF6E1F10)
)
val rainbowIndigoDark: ColorScheme = darkColorScheme(
    primary = Color(0xFF9FA8DA), onPrimary = Color(0xFF131B4D),
    primaryContainer = Color(0xFF2A3468), onPrimaryContainer = Color(0xFFDDE1F5),
    secondary = Color(0xFFB9C0E8), onSecondary = Color(0xFF1B2450),
    secondaryContainer = Color(0xFF38406E), onSecondaryContainer = Color(0xFFDBE0F7),
    tertiary = Color(0xFFD8A8E8), onTertiary = Color(0xFF35124A),
    tertiaryContainer = Color(0xFF4E2A63), onTertiaryContainer = Color(0xFFF0DCF7),
    background = Color(0xFF0C0E1E), onBackground = Color(0xFFDEE0F5),
    surface = Color(0xFF0C0E1E), onSurface = Color(0xFFDEE0F5),
    surfaceVariant = Color(0xFF42455E), onSurfaceVariant = Color(0xFFC3C5DC),
    surfaceDim = Color(0xFF0C0E1E), surfaceBright = Color(0xFF363A5C),
    surfaceContainerLowest = Color(0xFF080A15),
    surfaceContainerLow = Color(0xFF141830),
    surfaceContainer = Color(0xFF181C36),
    surfaceContainerHigh = Color(0xFF21264A),
    surfaceContainerHighest = Color(0xFF2A2F59),
    surfaceTint = Color(0xFF9FA8DA),
    inverseSurface = Color(0xFFDEE0F5), inverseOnSurface = Color(0xFF2C2E42),
    inversePrimary = Color(0xFF3949AB),
    outline = Color(0xFF8E90A8), outlineVariant = Color(0xFF42455E),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73), onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418), onErrorContainer = Color(0xFFF5C4B2)
)

val rainbowVioletLight: ColorScheme = lightColorScheme(
    primary = Color(0xFF7B1FA2), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF0DBF7), onPrimaryContainer = Color(0xFF35094A),
    secondary = Color(0xFF7C5585), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF1DCF7), onSecondaryContainer = Color(0xFF2C1140),
    tertiary = Color(0xFFA83E63), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF9DCE6), onTertiaryContainer = Color(0xFF470F22),
    background = Color(0xFFFBF4FE), onBackground = Color(0xFF20102A),
    surface = Color(0xFFFBF4FE), onSurface = Color(0xFF20102A),
    surfaceVariant = Color(0xFFEDDEF2), onSurfaceVariant = Color(0xFF524257),
    surfaceDim = Color(0xFFEBDEF3), surfaceBright = Color(0xFFFBF4FE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6EBFB),
    surfaceContainer = Color(0xFFF1E2F8),
    surfaceContainerHigh = Color(0xFFEAD4F4),
    surfaceContainerHighest = Color(0xFFE2C4EF),
    surfaceTint = Color(0xFF7B1FA2),
    inverseSurface = Color(0xFF372A3E), inverseOnSurface = Color(0xFFF4EBF9),
    inversePrimary = Color(0xFFE1A8EC),
    outline = Color(0xFF827089), outlineVariant = Color(0xFFD3C2DC),
    scrim = Color(0xFF000000),
    error = Color(0xFFB23A26), onError = Color(0xFFFFF3EC),
    errorContainer = Color(0xFFF8DCD2), onErrorContainer = Color(0xFF6E1F10)
)
val rainbowVioletDark: ColorScheme = darkColorScheme(
    primary = Color(0xFFCE93D8), onPrimary = Color(0xFF35094A),
    primaryContainer = Color(0xFF4E1D63), onPrimaryContainer = Color(0xFFF3D9FA),
    secondary = Color(0xFFDDB3E8), onSecondary = Color(0xFF3A1A4A),
    secondaryContainer = Color(0xFF553063), onSecondaryContainer = Color(0xFFF1DCF7),
    tertiary = Color(0xFFF0A6C0), onTertiary = Color(0xFF470F22),
    tertiaryContainer = Color(0xFF5E2438), onTertiaryContainer = Color(0xFFF9DCE6),
    background = Color(0xFF150A1E), onBackground = Color(0xFFEFDEF7),
    surface = Color(0xFF150A1E), onSurface = Color(0xFFEFDEF7),
    surfaceVariant = Color(0xFF524257), onSurfaceVariant = Color(0xFFD3C2DC),
    surfaceDim = Color(0xFF150A1E), surfaceBright = Color(0xFF413153),
    surfaceContainerLowest = Color(0xFF0F0616),
    surfaceContainerLow = Color(0xFF1F1129),
    surfaceContainer = Color(0xFF24152F),
    surfaceContainerHigh = Color(0xFF30203E),
    surfaceContainerHighest = Color(0xFF3C2A4C),
    surfaceTint = Color(0xFFCE93D8),
    inverseSurface = Color(0xFFEFDEF7), inverseOnSurface = Color(0xFF372A3E),
    inversePrimary = Color(0xFF7B1FA2),
    outline = Color(0xFF9D8AA8), outlineVariant = Color(0xFF524257),
    scrim = Color(0xFF000000),
    error = Color(0xFFE88A73), onError = Color(0xFF3A1408),
    errorContainer = Color(0xFF5A2418), onErrorContainer = Color(0xFFF5C4B2)
)

val BrandIdentities: Map<AppTheme, BrandIdentity> = mapOf(
    // Expressive — the NEW default identity (owner, design lab 2026-11-23).
    AppTheme.EXPRESSIVE to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFF1D6FB8), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF52637A),
            background = Color(0xFFF7F9FC), surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF131A21),
            surfaceVariant = Color(0xFFE3EAF2), onSurfaceVariant = Color(0xFF44515F),
            outline = Color(0xFF75828F)
        ),
        dark = IdentityColors(
            primary = Color(0xFF9CC3EC), onPrimary = Color(0xFF0B2C49),
            secondary = Color(0xFFB9C8DA),
            background = Color(0xFF0E141A), surface = Color(0xFF0E141A),
            onSurface = Color(0xFFDFE7EF),
            surfaceVariant = Color(0xFF3A4754), onSurfaceVariant = Color(0xFFC3CEDA),
            outline = Color(0xFF8B98A5)
        ),
        exactLight = expressiveLightScheme,
        exactDark = expressiveDarkScheme
    ),
    // Warm Artisan — the product's single identity. The record mirrors
    // §1's seed roles (the backdrop reads it); the schemes are exact.
    AppTheme.WARM_ARTISAN to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFFA34D1E), onPrimary = Color(0xFFFFF6E8),
            secondary = Color(0xFFD9903F),
            background = Color(0xFFFAF2E3), surface = Color(0xFFFFFDF7),
            onSurface = ArtisanInk,
            surfaceVariant = Color(0xFFF3E5C6), onSurfaceVariant = Color(0xFF7A5A44), // 1.5-B: mirrors artisanLightScheme
            outline = Color(0xFFDEC9A4)
        ),
        dark = IdentityColors(
            primary = Color(0xFFE09543), onPrimary = Color(0xFF331B05),
            secondary = Color(0xFFE8A858),
            background = Color(0xFF221407), surface = Color(0xFF2E1B0B),
            onSurface = Color(0xFFF7E8CE),
            surfaceVariant = Color(0xFF402A12), onSurfaceVariant = Color(0xFFC8A97E),
            outline = Color(0xFF6E4E26)
        ),
        exactLight = artisanLightScheme,
        exactDark = artisanDarkScheme
    ),
    // Rainbow themes (1.4-dev.7.1): the identity record mirrors each
    // full scheme's seed roles — the glass backdrop washes from THESE
    // colors, so the backdrop world is hue-family too, never brown.
    AppTheme.RAINBOW_RED to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFFBA1A1A), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF775651),
            background = Color(0xFFFFF8F6), surface = Color(0xFFFFF8F6),
            onSurface = Color(0xFF251918),
            surfaceVariant = Color(0xFFF5DDDA), onSurfaceVariant = Color(0xFF534341),
            outline = Color(0xFF857370)
        ),
        dark = IdentityColors(
            primary = Color(0xFFFFB4AB), onPrimary = Color(0xFF690005),
            secondary = Color(0xFFE7BDB6),
            background = Color(0xFF1A1110), surface = Color(0xFF1A1110),
            onSurface = Color(0xFFF1DEDC),
            surfaceVariant = Color(0xFF534341), onSurfaceVariant = Color(0xFFD8C2BE),
            outline = Color(0xFFA08C89)
        ),
        exactLight = rainbowRedLight, exactDark = rainbowRedDark
    ),
    AppTheme.RAINBOW_ORANGE to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFFB45700), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF815D2F),
            background = Color(0xFFFFF8F1), surface = Color(0xFFFFF8F1),
            onSurface = Color(0xFF27190A),
            surfaceVariant = Color(0xFFF3DFC8), onSurfaceVariant = Color(0xFF584226),
            outline = Color(0xFF8C7355)
        ),
        dark = IdentityColors(
            primary = Color(0xFFFFB877), onPrimary = Color(0xFF6B3A00),
            secondary = Color(0xFFE3C09A),
            background = Color(0xFF1D1307), surface = Color(0xFF1D1307),
            onSurface = Color(0xFFF4E3CE),
            surfaceVariant = Color(0xFF584226), onSurfaceVariant = Color(0xFFDEC2A2),
            outline = Color(0xFFA68A68)
        ),
        exactLight = rainbowOrangeLight, exactDark = rainbowOrangeDark
    ),
    AppTheme.RAINBOW_YELLOW to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFFF5B800), onPrimary = Color(0xFF211B00),
            secondary = Color(0xFFC08A00),
            background = Color(0xFFFFFBEB), surface = Color(0xFFFFFBEB),
            onSurface = Color(0xFF211C05),
            surfaceVariant = Color(0xFFF1E3AC), onSurfaceVariant = Color(0xFF544D24),
            outline = Color(0xFF857C52)
        ),
        dark = IdentityColors(
            primary = Color(0xFFFFD740), onPrimary = Color(0xFF221B00),
            secondary = Color(0xFFFFCA28),
            background = Color(0xFF191405), surface = Color(0xFF191405),
            onSurface = Color(0xFFF3EBC8),
            surfaceVariant = Color(0xFF4C4524), onSurfaceVariant = Color(0xFFD8CC92),
            outline = Color(0xFFA2986C)
        ),
        exactLight = rainbowYellowLight, exactDark = rainbowYellowDark
    ),
    AppTheme.RAINBOW_GREEN to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFF2E7D32), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF4E6B4A),
            background = Color(0xFFF4FBF2), surface = Color(0xFFF4FBF2),
            onSurface = Color(0xFF182418),
            surfaceVariant = Color(0xFFDDEBD8), onSurfaceVariant = Color(0xFF424D3E),
            outline = Color(0xFF727D6E)
        ),
        dark = IdentityColors(
            primary = Color(0xFF6FCF7E), onPrimary = Color(0xFF0B3814),
            secondary = Color(0xFFA9CFA0),
            background = Color(0xFF0E1509), surface = Color(0xFF0E1509),
            onSurface = Color(0xFFDEEDD6),
            surfaceVariant = Color(0xFF424D3E), onSurfaceVariant = Color(0xFFC2CDB9),
            outline = Color(0xFF8B9784)
        ),
        exactLight = rainbowGreenLight, exactDark = rainbowGreenDark
    ),
    AppTheme.RAINBOW_BLUE to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFF1565C0), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF40657F),
            background = Color(0xFFF2F7FE), surface = Color(0xFFF2F7FE),
            onSurface = Color(0xFF131C26),
            surfaceVariant = Color(0xFFD9E4F2), onSurfaceVariant = Color(0xFF3E4A5C),
            outline = Color(0xFF6E7B8E)
        ),
        dark = IdentityColors(
            primary = Color(0xFFA8C7FA), onPrimary = Color(0xFF0A305F),
            secondary = Color(0xFFA9C3DC),
            background = Color(0xFF0A1220), surface = Color(0xFF0A1220),
            onSurface = Color(0xFFDBE7F7),
            surfaceVariant = Color(0xFF3E4A5C), onSurfaceVariant = Color(0xFFBECBDC),
            outline = Color(0xFF8794A8)
        ),
        exactLight = rainbowBlueLight, exactDark = rainbowBlueDark
    ),
    AppTheme.RAINBOW_INDIGO to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFF3949AB), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF4A5585),
            background = Color(0xFFF4F5FE), surface = Color(0xFFF4F5FE),
            onSurface = Color(0xFF14152A),
            surfaceVariant = Color(0xFFDEE0F2), onSurfaceVariant = Color(0xFF42455E),
            outline = Color(0xFF74778E)
        ),
        dark = IdentityColors(
            primary = Color(0xFF9FA8DA), onPrimary = Color(0xFF131B4D),
            secondary = Color(0xFFB9C0E8),
            background = Color(0xFF0C0E1E), surface = Color(0xFF0C0E1E),
            onSurface = Color(0xFFDEE0F5),
            surfaceVariant = Color(0xFF42455E), onSurfaceVariant = Color(0xFFC3C5DC),
            outline = Color(0xFF8E90A8)
        ),
        exactLight = rainbowIndigoLight, exactDark = rainbowIndigoDark
    ),
    AppTheme.RAINBOW_VIOLET to BrandIdentity(
        light = IdentityColors(
            primary = Color(0xFF7B1FA2), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF7C5585),
            background = Color(0xFFFBF4FE), surface = Color(0xFFFBF4FE),
            onSurface = Color(0xFF20102A),
            surfaceVariant = Color(0xFFEDDEF2), onSurfaceVariant = Color(0xFF524257),
            outline = Color(0xFF827089)
        ),
        dark = IdentityColors(
            primary = Color(0xFFCE93D8), onPrimary = Color(0xFF35094A),
            secondary = Color(0xFFDDB3E8),
            background = Color(0xFF150A1E), surface = Color(0xFF150A1E),
            onSurface = Color(0xFFEFDEF7),
            surfaceVariant = Color(0xFF524257), onSurfaceVariant = Color(0xFFD3C2DC),
            outline = Color(0xFF9D8AA8)
        ),
        exactLight = rainbowVioletLight, exactDark = rainbowVioletDark
    )
)

// Typography lives in Type.kt (Thmanyah Serif Display only, the v4 scale)
// and the shape scale in Shape.kt.

// ---------------------------------------------------------------- Locals

/** The active visual identity — a few components read it for gradient accents. */
val LocalAppTheme = staticCompositionLocalOf { AppTheme.EXPRESSIVE }

/** The resolved light/dark boolean (after ThemeMode is applied) — used by theme previews. */
val LocalDarkTheme = staticCompositionLocalOf { false }

/**
 * The scheme lookup: returns the identity's exact scheme for the mode
 * (the artisan schemes for the base identity, the full hue-family
 * schemes for a rainbow theme), falling back to the artisan scheme of the
 * mode if an identity ever lacked an exact scheme.
 */
private fun schemeFor(theme: AppTheme, dark: Boolean): ColorScheme {
    val identity = BrandIdentities.getValue(theme)
    val exact = if (dark) identity.exactDark else identity.exactLight
    if (exact != null) return exact
    return if (dark) artisanDarkScheme else artisanLightScheme
}

@Composable
fun StorePosTheme(
    appTheme: AppTheme = AppTheme.EXPRESSIVE,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val target = schemeFor(appTheme, darkTheme)
    // Theme switching crossfades the structural colors instead of snapping
    // (animateColorAsState on the handful of roles everything else derives from).
    val spec = tween<Color>(450)
    val background by animateColorAsState(target.background, spec, label = "bg")
    val surface by animateColorAsState(target.surface, spec, label = "surface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "surfaceVariant")
    val primary by animateColorAsState(target.primary, spec, label = "primary")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "onBg")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "onSurface")
    val scheme = target.copy(
        background = background,
        surface = surface,
        surfaceVariant = surfaceVariant,
        primary = primary,
        onBackground = onBackground,
        onSurface = onSurface
    )
    CompositionLocalProvider(
        LocalAppTheme provides appTheme,
        LocalDarkTheme provides darkTheme,
        // 1.5-B: semantic colors follow the mode, not the theme identity.
        LocalSemanticColors provides if (darkTheme) DarkSemanticColors else LightSemanticColors
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = StorePosTypography,
            shapes = StorePosShapes,
            content = content
        )
    }
}
