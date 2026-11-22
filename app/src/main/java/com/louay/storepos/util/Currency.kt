package com.louay.storepos.util

import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.ProductWithStock
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Dual-currency core (v1.2-dev.3) — the SINGLE source for every SYP/USD
 * conversion and format in the app. No screen, renderer or export does its
 * own FX math; they all call here.
 *
 * The model (dual-currency spec, owner-approved 2026-10-24):
 *  - OLD Syrian pounds are the canonical accounting currency: every ledger,
 *    debt, report and stored total/paid/remaining in the DB is SYP-old.
 *  - The NEW lira is a pure display scale: new = old ÷ 100 (the site's own
 *    relation, and the fetcher's parse sanity check).
 *  - USD figures derive from the SAVED quote ([RateQuote]): display and
 *    sales convert at the quote's SELL-old rate, purchase costs at its
 *    BUY-old rate. An invoice issued in USD snapshots both rates (plus its
 *    USD total) at issue time, so its figures never drift with later rates.
 *
 * Rounding rule: USD amounts are rounded to cents (2dp, HALF_UP) at the
 * moment they are DISPLAYED or ENTERED. The canonical SYP values are never
 * rounded through USD: a payment typed in USD converts back at the same
 * captured rate (usd × rate) and is stored in SYP at full precision, so
 * total − paid − remaining always reconciles exactly in SYP; a displayed
 * USD remainder is derived from the stored SYP remainder at the invoice's
 * own captured rate, never from subtracting rounded USD figures.
 *
 * DISPLAY UNIT (v1.3, owner order): the shop picks ONE denomination for
 * every screen, entry field and produced file — [DisplayUnit.NEW] (the
 * default) or [DisplayUnit.OLD] — beside the USD switch in Settings, so
 * neither seller nor customer ever has to guess which lira a figure is
 * in. This layer is presentation + entry-boundary ONLY: stored values,
 * peg resolutions, invoice snapshots and USD figures keep their canonical
 * OLD-lira meaning forever. Conversions are exact BigDecimal decimal
 * shifts ([toDisplay] / [fromDisplay]) — no raw ×100/÷100 Double math
 * anywhere outside this object.
 */
object Currency {

    /** Stored invoice currency codes (DB v7 `currency` column). */
    const val SYP = "SYP"
    const val USD = "USD"

    /** OLD → NEW lira (display scale only). */
    fun sypToNew(sypOld: Double): Double = sypOld / 100.0

    /** OLD lira → USD at [sellOldRate] (SYP-old per 1 USD); null on a missing/implausible rate. */
    fun sypToUsd(sypOld: Double, sellOldRate: Double?): Double? =
        if (sellOldRate != null && sellOldRate > 0.0) sypOld / sellOldRate else null

    /** USD → OLD lira at [rate] (whichever side's captured rate applies). */
    fun usdToSyp(usd: Double, rate: Double): Double = usd * rate

    /** Rounds a USD figure to cents — the only USD precision the app ever shows or stores. */
    fun roundUsd(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    /** «$1,234.56» — dollar sign + the app's standard 2dp grouped number. */
    fun moneyUsd(value: Double): String = "$" + Numbers.money(roundUsd(value))

    /** A USD amount converted from OLD lira at [sellOldRate], formatted; null when no rate. */
    fun moneyUsdFromSyp(sypOld: Double, sellOldRate: Double?): String? =
        sypToUsd(sypOld, sellOldRate)?.let { moneyUsd(it) }

    /** OLD lira shown on the NEW scale: «1,234.56 ل.س جديدة». */
    fun moneyNew(sypOld: Double): String = Numbers.money(sypToNew(sypOld)) + " ل.س جديدة"

    // ------------------------------------------------------------------
    // Display unit (v1.3) — see the object KDoc. NEW is the default.
    // ------------------------------------------------------------------

    /**
     * Canonical OLD lira → the shop's display denomination, as an exact
     * decimal shift (NEW = movePointLeft(2)). Display/entry boundary only.
     */
    fun toDisplay(sypOld: Double, unit: DisplayUnit): Double = when (unit) {
        DisplayUnit.OLD -> sypOld
        DisplayUnit.NEW -> BigDecimal.valueOf(sypOld).movePointLeft(2).toDouble()
    }

    /**
     * A figure typed/shown in the display denomination → canonical OLD
     * lira, as an exact decimal shift (NEW = movePointRight(2)). The exact
     * inverse of [toDisplay]: a stored 15,050 old displays as 150.50 and
     * parses back to exactly 15,050.
     */
    fun fromDisplay(value: Double, unit: DisplayUnit): Double = when (unit) {
        DisplayUnit.OLD -> value
        DisplayUnit.NEW -> BigDecimal.valueOf(value).movePointRight(2).toDouble()
    }

    /** The unit word for field labels and document strips: «ل.س» / «ل.س جديدة». */
    fun displayUnitLabel(unit: DisplayUnit): String = when (unit) {
        DisplayUnit.OLD -> "ل.س"
        DisplayUnit.NEW -> "ل.س جديدة"
    }

    /** A canonical OLD amount formatted WITH its unit word, in the display unit. */
    fun displayMoney(sypOld: Double, unit: DisplayUnit): String = when (unit) {
        DisplayUnit.OLD -> Numbers.money(sypOld) + " ل.س"
        DisplayUnit.NEW -> moneyNew(sypOld)
    }

    /**
     * A canonical OLD amount formatted in the display unit WITHOUT the
     * unit word — for table cells and other spots where the unit is
     * carried by a header/label beside the figure (exactly like the raw
     * [Numbers.money] cells on the pre-v1.3 documents).
     */
    fun displayNumber(sypOld: Double, unit: DisplayUnit): String =
        Numbers.money(toDisplay(sypOld, unit))

    /**
     * THE USD-peg resolution (DB v8, v1.2-dev.6 — owner: prices must FOLLOW
     * the dollar). A product/variant whose [usdPrice] is set is priced FROM
     * the dollar: its effective sell price is usdPrice × [sellOldRate],
     * rounded to the NEAREST 10 old lira (HALF_UP) — the only place peg
     * rounding happens. With no peg, or no usable rate, the stored manual
     * [sypPrice] is returned untouched. Resolution happens AT READ TIME
     * against the CURRENT saved quote; no stored row is ever rewritten by
     * a rate move, so the 30-minute auto-refresh reprices the whole shop
     * on its own, and a price already snapshotted into a cart/invoice line
     * never drifts.
     */
    fun effectiveSellPrice(sypPrice: Double, usdPrice: Double?, sellOldRate: Double?): Double {
        if (usdPrice == null || sellOldRate == null || sellOldRate <= 0.0) return sypPrice
        // Decimal purity (dev.7 audit): the product is computed FULLY in
        // BigDecimal — valueOf(usd) × valueOf(rate), ÷10 at scale 0 HALF_UP,
        // ×10. Doing the multiply in Double first (2.30 × 14,150 =
        // 32,544.999…) rounded a hair under the half and yielded 32,540
        // instead of 32,550.
        return BigDecimal.valueOf(usdPrice)
            .multiply(BigDecimal.valueOf(sellOldRate))
            .divide(BigDecimal.TEN, 0, RoundingMode.HALF_UP)
            .multiply(BigDecimal.TEN)
            .toDouble()
    }

    /**
     * Line-level resolution for the till: a variant that carries its OWN
     * price or peg ([ProductVariantEntity.sellPrice] / usdSellPrice set)
     * resolves from the variant's pair — its USD peg winning while a rate
     * exists, its SYP override otherwise (falling back to the product's SYP
     * when only the peg is set); a variant with neither inherits the
     * product's pair whole, exactly like the pre-v8 override rule.
     */
    fun effectiveSellPrice(
        product: ProductWithStock,
        variant: ProductVariantEntity?,
        sellOldRate: Double?
    ): Double {
        if (variant != null && (variant.usdSellPrice != null || variant.sellPrice != null)) {
            return effectiveSellPrice(
                variant.sellPrice ?: product.sellPrice, variant.usdSellPrice, sellOldRate
            )
        }
        return effectiveSellPrice(product.sellPrice, product.usdSellPrice, sellOldRate)
    }

    /**
     * Entity-level twin of the [ProductWithStock] overload above — the same
     * pair-resolution rule (variant's own price/peg wins, else the product's
     * pair whole) for consumers that hold catalog entities rather than the
     * stock projection (the shared StockValuation pools).
     */
    fun effectiveSellPrice(
        product: ProductEntity,
        variant: ProductVariantEntity?,
        sellOldRate: Double?
    ): Double {
        if (variant != null && (variant.usdSellPrice != null || variant.sellPrice != null)) {
            return effectiveSellPrice(
                variant.sellPrice ?: product.sellPrice, variant.usdSellPrice, sellOldRate
            )
        }
        return effectiveSellPrice(product.sellPrice, product.usdSellPrice, sellOldRate)
    }

    /**
     * THE buy-side USD-peg resolution (DB v10, v1.3) — the exact mirror of
     * [effectiveSellPrice] for COSTS: a product/variant whose [usdPrice] is
     * set is costed FROM the dollar at the quote's BUY rate ([buyOldRate]),
     * rounded to the NEAREST 10 old lira (HALF_UP) in full BigDecimal,
     * exactly like the sell peg. With no peg, or no usable rate, the stored
     * manual [sypPrice] is returned untouched. Resolution happens AT READ
     * TIME (stock valuation, checkout cost snapshots) against the CURRENT
     * saved quote; stored rows are never rewritten by a rate move, and
     * cost figures already snapshotted into invoice items never drift.
     */
    fun effectivePurchasePrice(sypPrice: Double, usdPrice: Double?, buyOldRate: Double?): Double {
        if (usdPrice == null || buyOldRate == null || buyOldRate <= 0.0) return sypPrice
        return BigDecimal.valueOf(usdPrice)
            .multiply(BigDecimal.valueOf(buyOldRate))
            .divide(BigDecimal.TEN, 0, RoundingMode.HALF_UP)
            .multiply(BigDecimal.TEN)
            .toDouble()
    }

    /**
     * Pair resolution for costs, mirroring the [ProductWithStock] sell
     * overload: a variant that carries its OWN purchase price or buy peg
     * ([ProductVariantEntity.purchasePrice] / usdBuyPrice set) resolves
     * from the variant's pair — its USD peg winning while a rate exists,
     * its SYP override otherwise (falling back to the product's SYP when
     * only the peg is set); a variant with neither inherits the product's
     * pair whole.
     */
    fun effectivePurchasePrice(
        product: ProductWithStock,
        variant: ProductVariantEntity?,
        buyOldRate: Double?
    ): Double {
        if (variant != null && (variant.usdBuyPrice != null || variant.purchasePrice != null)) {
            return effectivePurchasePrice(
                variant.purchasePrice ?: product.purchasePrice, variant.usdBuyPrice, buyOldRate
            )
        }
        return effectivePurchasePrice(product.purchasePrice, product.usdBuyPrice, buyOldRate)
    }

    /**
     * Entity-level twin of the [ProductWithStock] overload above — the
     * same pair-resolution rule for consumers that hold catalog entities
     * rather than the stock projection (the shared StockValuation pools
     * and the checkout cost snapshot).
     */
    fun effectivePurchasePrice(
        product: ProductEntity,
        variant: ProductVariantEntity?,
        buyOldRate: Double?
    ): Double {
        if (variant != null && (variant.usdBuyPrice != null || variant.purchasePrice != null)) {
            return effectivePurchasePrice(
                variant.purchasePrice ?: product.purchasePrice, variant.usdBuyPrice, buyOldRate
            )
        }
        return effectivePurchasePrice(product.purchasePrice, product.usdBuyPrice, buyOldRate)
    }

    /**
     * Secondary line for a PEGGED product: the OTHER lira's equivalent of
     * the [effectiveSellPrice] actually charged, then the stored USD base
     * itself — «≈ 707.50 ل.س جديدة • $5.00» under the OLD display unit,
     * «≈ 70,750.00 ل.س • $5.00» under NEW — so the owner sees the peg the
     * price follows, not a back-computed equivalent.
     */
    fun pegSecondaryLine(effectiveSyp: Double, usdBase: Double, unit: DisplayUnit): String =
        "≈ ${displayMoney(effectiveSyp, otherUnit(unit))} • ${moneyUsd(usdBase)}"

    /**
     * The compact secondary price line shown under a price when the USD
     * feature is on and a quote exists: the OTHER lira's equivalent first,
     * then the USD equivalent — «≈ 756.00 ل.س جديدة • $5.34» under the OLD
     * display unit; under NEW the first figure is the old-lira equivalent.
     * Null when there is no usable rate (callers then render exactly the
     * pre-dev.3 single-price display — no invented numbers, ever).
     */
    fun secondaryLine(sypOld: Double, unit: DisplayUnit, sellOldRate: Double?): String? {
        val usd = moneyUsdFromSyp(sypOld, sellOldRate) ?: return null
        return "≈ ${displayMoney(sypOld, otherUnit(unit))} • $usd"
    }

    /** The denomination a secondary line shows: always the one NOT in use. */
    private fun otherUnit(unit: DisplayUnit): DisplayUnit = when (unit) {
        DisplayUnit.OLD -> DisplayUnit.NEW
        DisplayUnit.NEW -> DisplayUnit.OLD
    }
}

/**
 * The shop's single display denomination (v1.3, Settings → beside the USD
 * switch). [NEW] is the default — every fresh install and every install
 * that never touched the setting displays new lira everywhere.
 */
enum class DisplayUnit { NEW, OLD }
