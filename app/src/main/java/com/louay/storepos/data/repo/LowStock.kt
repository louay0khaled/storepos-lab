package com.louay.storepos.data.repo

import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.ProductWithStock

/**
 * One row of the low-stock center (v1.6): either a variant-less product or one
 * single variant of a variant-managed product — variants are counted and listed
 * individually, never merged into their parent product.
 */
data class LowStockEntry(
    val productId: Long,
    val productName: String,
    val variantId: Long? = null,
    val variantName: String? = null,
    val unit: String,
    val quantity: Double
) {
    val displayName: String
        get() = if (variantName.isNullOrBlank()) productName else "$productName — $variantName"

    /** نافد (out) vs منخفض (low-but-positive), against the persisted threshold. */
    val isOut: Boolean get() = quantity <= 0.0

    /** Lazy-list key (prefixed per the app's key discipline). */
    val listKey: String get() = "ls_${productId}_${variantId ?: 0L}"
}

/**
 * THE single low-stock computation: the drawer badge count and the center's
 * list both come from this function, so they can never disagree. An entry is
 * any pool whose quantity is below [threshold] (out-of-stock pools included);
 * variant-managed products contribute one entry per low variant and no
 * product-level entry. Ordering: out first, then ascending quantity, then name.
 */
fun computeLowStockEntries(
    products: List<ProductWithStock>,
    variants: List<ProductVariantEntity>,
    threshold: Double
): List<LowStockEntry> {
    val variantsByProduct = variants.groupBy { it.productId }
    val entries = ArrayList<LowStockEntry>()
    for (product in products) {
        val productVariants = variantsByProduct[product.id].orEmpty()
        if (product.hasVariants && productVariants.isNotEmpty()) {
            for (variant in productVariants) {
                if (variant.quantity < threshold) {
                    entries += LowStockEntry(
                        productId = product.id,
                        productName = product.name,
                        variantId = variant.id,
                        variantName = variant.name,
                        unit = product.unit,
                        quantity = variant.quantity
                    )
                }
            }
        } else if (product.quantity < threshold) {
            entries += LowStockEntry(
                productId = product.id,
                productName = product.name,
                unit = product.unit,
                quantity = product.quantity
            )
        }
    }
    return entries.sortedWith(
        compareBy<LowStockEntry> { if (it.isOut) 0 else 1 }
            .thenBy { it.quantity }
            .thenBy { it.displayName }
    )
}
