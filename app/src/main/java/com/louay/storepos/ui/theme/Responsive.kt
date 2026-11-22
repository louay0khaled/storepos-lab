package com.louay.storepos.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Responsive foundation (owner round 2026-10-30): ONE shared width
 * model for the whole app — from the smallest Android phone (~320dp)
 * to the largest tablet — with NO new dependencies (manual Compose
 * patterns only, per the project's zero-extra-deps philosophy).
 *
 * Breakpoints (window width):
 * - [SizeClass.Compact]  < 600dp — phones (incl. ~320dp small phones)
 * - [SizeClass.Medium]   600–840dp — large phones / small tablets / landscape phones
 * - [SizeClass.Expanded] > 840dp — tablets
 *
 * Rules built on it:
 * - [gridColumns]: adaptive tile counts for POS / inventory grids
 *   (POS tiles keep the inventory card geometry exactly — only the
 *   COUNT changes with width).
 * - [contentMaxWidth]: readable centered content column on large
 *   screens instead of edge-to-edge stretching.
 */
enum class SizeClass { Compact, Medium, Expanded }

/** Current window size class, derived from the configuration width. */
@Composable
@ReadOnlyComposable
fun rememberSizeClass(): SizeClass {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return when {
        widthDp < 600 -> SizeClass.Compact
        widthDp <= 840 -> SizeClass.Medium
        else -> SizeClass.Expanded
    }
}

/** Current window width in dp (configuration-based; rotation-aware). */
@Composable
@ReadOnlyComposable
fun rememberWindowWidthDp(): Int = LocalConfiguration.current.screenWidthDp

/**
 * Adaptive grid column count for tile grids (POS products, inventory):
 * 2 on small/standard phones, 3 on medium, 4–5 on expanded tablets —
 * tiles keep a sane minimum width instead of stretching.
 */
fun gridColumns(sizeClass: SizeClass, windowWidthDp: Int): Int = when (sizeClass) {
    SizeClass.Compact -> if (windowWidthDp < 360) 2 else 2
    SizeClass.Medium -> 3
    SizeClass.Expanded -> (windowWidthDp / 220).coerceIn(4, 6)
}

/**
 * POS-ONLY column count for the COMPACT density (1.5.1, Design A):
 * 3 columns on phones — the ~106dp medallion tile at the committee's
 * 360dp reference width — widening by minimum tile width on larger
 * windows. This entry point exists because [gridColumns] is SHARED
 * with Inventory, whose geometry must not move; the POS COMFORTABLE
 * density keeps using [gridColumns] exactly as before.
 */
fun posGridColumns(sizeClass: SizeClass, windowWidthDp: Int): Int = when (sizeClass) {
    SizeClass.Compact -> 3
    SizeClass.Medium -> 4
    SizeClass.Expanded -> (windowWidthDp / 150).coerceIn(5, 9)
}

/**
 * Max width of a readable content column (forms, settings, chat,
 * detail screens): full width on phones, a centered column on larger
 * screens so text lines never stretch across a tablet.
 */
fun contentMaxWidth(sizeClass: SizeClass): Dp = when (sizeClass) {
    // Effectively unbounded on phones (no window is this wide), so
    // callers can always apply widthIn(max = ...) unconditionally.
    SizeClass.Compact -> 2400.dp
    SizeClass.Medium -> 640.dp
    SizeClass.Expanded -> 760.dp
}

/** True when the window is wide enough for side-by-side KPI/card rows. */
fun SizeClass.isWide(): Boolean = this != SizeClass.Compact

/**
 * Horizontal padding that CENTERS a screen's content at the shared
 * [contentMaxWidth] on medium/expanded windows: forms and detail
 * screens pass this instead of a flat 20.dp, so on tablets the content
 * column stays readable while the screen structure (scroll, bottom
 * bars) is untouched. On phones it resolves to exactly [minPadding].
 */
@Composable
@ReadOnlyComposable
fun rememberContentSidePadding(minPadding: Dp = 20.dp): Dp {
    val sizeClass = rememberSizeClass()
    val widthDp = rememberWindowWidthDp()
    val maxWidth = contentMaxWidth(sizeClass)
    if (sizeClass == SizeClass.Compact) return minPadding
    val computed = (widthDp.dp - maxWidth) / 2
    return if (computed > minPadding) computed else minPadding
}
