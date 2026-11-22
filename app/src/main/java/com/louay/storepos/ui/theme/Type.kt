package com.louay.storepos.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.louay.storepos.R

/**
 * Type system — Thmanyah Serif Display ONLY (1.4-dev.4, calibrated
 * dev.6).
 *
 * The owner's standing rule («لا أريد أي استخدام لخطوط أخرى، أريد فقط
 * خطوط ثمانية») enters the app in dev.4: the previous two bundled
 * families — Baloo Bhaijaan 2 (the display voice) and Tajawal (the text
 * voice) — are retired, and EVERY role below speaks Thmanyah Serif
 * Display. The font binaries are the owner's own OTFs, materialized at
 * build time from app/fonts-b64 (see app/build.gradle.kts), so
 * R.font.thmanyah_serif_* resolve like any bundled font.
 *
 * Weight calibration (owner's binding dev.6 decision: «استخدم فقط
 * خطي ثمانية المتوسط والعادي أما الأسود فاستخدمه فقط في عرض اسم
 * المحل»): the app speaks ONLY the Regular and Medium files — EVERY
 * Compose weight resolves into those two (heavier requests land on
 * Medium, never on Black, never on synthetic bold). The Light file is
 * retired from generation entirely. The Black file survives in
 * exactly ONE place: [ThmanyahShopNameFamily], used solely where the
 * SHOP NAME itself is displayed (POS/dashboard/drawer/lock headers —
 * the non-Compose document headers take the same face through
 * util.AppFonts.black). The v4 scale itself (40/32 display, 24/20
 * headline, 17/15 title, 15/13 body, 13/12 label) is unchanged, and
 * the family's Latin digits keep the English-numerals rule intact.
 *
 * The retired Baloo/Tajawal names are GONE (1.5 Stage C sweep): every
 * call site now names [ThmanyahFamily] directly — the app has exactly
 * one font family, with no aliases left to hide behind.
 */
val ThmanyahFamily = FontFamily(
    Font(R.font.thmanyah_serif_regular, FontWeight.Light),
    Font(R.font.thmanyah_serif_regular, FontWeight.Normal),
    Font(R.font.thmanyah_serif_medium, FontWeight.Medium),
    Font(R.font.thmanyah_serif_medium, FontWeight.SemiBold),
    Font(R.font.thmanyah_serif_medium, FontWeight.Bold),
    Font(R.font.thmanyah_serif_medium, FontWeight.ExtraBold),
    Font(R.font.thmanyah_serif_medium, FontWeight.Black)
)

/**
 * The Black file, alone (dev.6): reserved EXCLUSIVELY for displaying
 * the shop name. Nothing else in the app may reference it — screens
 * showing the shop name set this family (at Normal weight: the file
 * IS the heavy cut) instead of asking [ThmanyahFamily] for bold.
 */
val ThmanyahShopNameFamily = FontFamily(
    Font(R.font.thmanyah_serif_black, FontWeight.Normal)
)

val StorePosTypography = Typography(
    // Money display roles: hero figures and totals — one notch up.
    displayLarge = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.ExtraBold,
        fontSize = 40.sp, lineHeight = 48.sp
    ),
    displayMedium = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp, lineHeight = 40.sp
    ),
    displaySmall = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
        fontSize = 28.sp, lineHeight = 36.sp
    ),
    // Screen large titles (in-content, never cramped in a top bar).
    headlineLarge = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
        fontSize = 24.sp, lineHeight = 32.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
        fontSize = 24.sp, lineHeight = 32.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
        fontSize = 20.sp, lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
        fontSize = 17.sp, lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Medium,
        fontSize = 17.sp, lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
        fontSize = 15.sp, lineHeight = 21.sp
    ),
    // Reading (body) roles — 1.5-F line-height floor: Arabic body text
    // sits at ≥ 1.5× its font size, target 1.6×. These three were
    // 22/22/19sp = 1.47×/1.47×/1.46× (under the floor); they are now
    // 24/24/21sp = 1.60×/1.60×/1.62×. Font sizes and the family are
    // unchanged. EXEMPT, deliberately: labelLarge/labelMedium/
    // labelSmall (single-line button/bar/caption labels — structural,
    // fixed-height hosts) and the display/headline/title roles
    // (single-line headings and row titles, not running text) keep
    // their lineHeights; the money styles below are single-line
    // figures and keep theirs too.
    bodyLarge = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 24.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 24.sp
    ),
    bodySmall = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 21.sp
    ),
    // The button-label role — the amber pill's voice.
    labelLarge = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
        fontSize = 17.sp, lineHeight = 22.sp
    ),
    labelMedium = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 18.sp
    ),
    // Caption role.
    labelSmall = TextStyle(
        fontFamily = ThmanyahFamily, fontWeight = FontWeight.Medium,
        fontSize = 12.sp, lineHeight = 16.sp
    )
)

/**
 * Wave C task 4 — the NAMED money scale. Money figures must use one of
 * these four styles instead of ad-hoc
 * `MaterialTheme.typography.X.copy(fontSize = ...)` improvisation at
 * call sites (the POS cart total, the checkout total, POS tile prices
 * and invoice row totals all did exactly that, each with its own size).
 *
 * All four speak [ThmanyahFamily] only (the owner's Thmanyah-only rule)
 * with the same weights the old call sites already used, so wiring a
 * call site onto a named style changes its identity, not its look:
 * - [MoneyHeroStyle] — the dominant figure (dashboard hero, 40/48,
 *   ExtraBold): identical to displayLarge, named for money.
 * - [MoneyCardStyle] — the cart/checkout total (28/36, ExtraBold):
 *   the old POS cart total (28sp) and checkout total (30sp) both land
 *   here; the 30sp outlier normalizes to 28sp.
 * - [MoneyTileStyle] — the POS product-tile price (19/26, Bold):
 *   the old tile price (titleLarge copied to 19sp) verbatim.
 * - [MoneyRowStyle] — a money figure inside a list row (17/24, Bold):
 *   the old invoice-row totals (titleLarge) verbatim.
 * Screens NOT wired yet keep their old styles — this scale is adopted
 * call site by call site, never by a sweeping reformat.
 */
val MoneyHeroStyle = TextStyle(
    fontFamily = ThmanyahFamily, fontWeight = FontWeight.ExtraBold,
    fontSize = 40.sp, lineHeight = 48.sp
)
val MoneyCardStyle = TextStyle(
    fontFamily = ThmanyahFamily, fontWeight = FontWeight.ExtraBold,
    fontSize = 28.sp, lineHeight = 36.sp
)
val MoneyTileStyle = TextStyle(
    fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
    fontSize = 19.sp, lineHeight = 26.sp
)
val MoneyRowStyle = TextStyle(
    fontFamily = ThmanyahFamily, fontWeight = FontWeight.Bold,
    fontSize = 17.sp, lineHeight = 24.sp
)
