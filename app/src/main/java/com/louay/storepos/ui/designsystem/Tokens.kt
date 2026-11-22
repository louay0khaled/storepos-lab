package com.louay.storepos.ui.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle

/**
 * Design-system facade — TOKENS + shared state types.
 *
 * The token objects themselves (spacing scale, chip tokens, the press
 * spring spec) stay defined in ui.components / ui.theme; the facade
 * re-exports them under this package so app code has ONE import home
 * for the system. Typealiases keep them the very same objects — the
 * Warm Artisan literals and their golden tests are untouched.
 */
typealias Spacing = com.louay.storepos.ui.components.Spacing

typealias ChipTokens = com.louay.storepos.ui.components.ChipTokens

typealias PressSpec = com.louay.storepos.ui.components.PressSpec

typealias StockStatus = com.louay.storepos.ui.components.StockStatus

typealias PriceEntryMode = com.louay.storepos.ui.components.PriceEntryMode

typealias PriceEntryState = com.louay.storepos.ui.components.PriceEntryState

/** The shared chip text style (delegates to the components original). */
val ChipTextStyle: TextStyle
    get() = com.louay.storepos.ui.components.ChipTextStyle

/** Master animation switch local (the same CompositionLocal instance). */
val LocalAnimationsEnabled = com.louay.storepos.ui.components.LocalAnimationsEnabled

/** Sound-effects sink local (the same CompositionLocal instance). */
val LocalSoundEffects = com.louay.storepos.ui.components.LocalSoundEffects

/** Stock status of a quantity against the low-stock threshold. */
fun stockStatusOf(quantity: Double, threshold: Double = 5.0): StockStatus =
    com.louay.storepos.ui.components.stockStatusOf(quantity = quantity, threshold = threshold)

/** The running app's versionName (e.g. for the About row). */
@Composable
fun rememberAppVersionName(fallback: String = "1.3"): String =
    com.louay.storepos.ui.components.rememberAppVersionName(fallback = fallback)
