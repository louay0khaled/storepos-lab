package com.louay.storepos.data.repo

import com.louay.storepos.data.local.InventoryEntity
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.util.Currency

/**
 * THE shared stock valuation (dev.7 audit) — the ONE definition of what the
 * stock on the shelves is worth, consumed identically by the Inventory
 * header, the Dashboard and the Excel summary.
 *
 * A stock POOL is one (product, variant?) pair: a product WITH variants is
 * stocked exclusively through its variant rows (its inventory row is not a
 * pool); a variant-less product's pool is its inventory row. Per pool:
 *   cost = qty × Currency.effectivePurchasePrice(pool's resolved pair, BUY rate)
 *   sale = qty × Currency.effectiveSellPrice(pool's resolved pair, quote)
 * where both pairs resolve exactly like the till's (a variant carrying
 * its own price or peg resolves from the variant's pair, else the product's
 * pair, at the CURRENT saved quote — see the Currency overloads). Since
 * DB v10 the cost side is peg-aware too: a buy-pegged pool's cost follows
 * the dollar at the quote's BUY rate instead of freezing at the manual
 * purchase price.
 *
 * Before this helper, the Inventory header valued variant pools at the
 * PRODUCT's prices while the Dashboard used variant-aware SQL for cost and
 * a product-level figure for sale, so the two screens disagreed on any shop
 * with variant pricing (audit case: variants A 10@80 + B 5@120 with product
 * cost 100 must read 1,400 on BOTH screens, not 1,500 on one of them).
 */
data class StockPool(
    val product: ProductEntity,
    val variant: ProductVariantEntity?,
    val quantity: Double
) {
    /** Resolved unit cost of this pool at [buyOldRate] (variant's own pair wins; buy peg follows the dollar). */
    fun unitCost(buyOldRate: Double?): Double =
        Currency.effectivePurchasePrice(product, variant, buyOldRate)

    /** This pool's value at cost at [buyOldRate]. */
    fun costValue(buyOldRate: Double?): Double = quantity * unitCost(buyOldRate)

    /** Resolved unit sell price of this pool at [sellOldRate] (peg-aware). */
    fun unitSale(sellOldRate: Double?): Double =
        Currency.effectiveSellPrice(product, variant, sellOldRate)

    /** This pool's value at sell prices at [sellOldRate]. */
    fun saleValue(sellOldRate: Double?): Double = quantity * unitSale(sellOldRate)
}

/** Builds every stock pool from the catalog rows (products + variants + inventory). */
fun stockPools(
    products: List<ProductEntity>,
    variants: List<ProductVariantEntity>,
    inventoryRows: List<InventoryEntity>
): List<StockPool> {
    val variantsByProduct = variants.groupBy { it.productId }
    val qtyByProduct = inventoryRows.associate { it.productId to it.quantity }
    return products.flatMap { product ->
        val productVariants = variantsByProduct[product.id].orEmpty()
        if (productVariants.isNotEmpty()) {
            productVariants.map { variant -> StockPool(product, variant, variant.quantity) }
        } else {
            listOf(StockPool(product, null, qtyByProduct[product.id] ?: 0.0))
        }
    }
}

/** Total stock value under the shared model: (at cost, at sell prices at [sellOldRate]). */
data class StockValuation(val costValue: Double, val saleValue: Double)

/** Values the whole stock from the catalog rows at [sellOldRate] / [buyOldRate] (null = manual prices). */
fun valueStock(
    products: List<ProductEntity>,
    variants: List<ProductVariantEntity>,
    inventoryRows: List<InventoryEntity>,
    sellOldRate: Double?,
    buyOldRate: Double?
): StockValuation {
    val pools = stockPools(products, variants, inventoryRows)
    return StockValuation(
        costValue = pools.sumOf { it.costValue(buyOldRate) },
        saleValue = pools.sumOf { it.saleValue(sellOldRate) }
    )
}
