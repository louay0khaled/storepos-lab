package com.louay.storepos.util

import org.json.JSONArray
import org.json.JSONObject

/**
 * One parked cart line (v1.11, hold/resume sale). The snapshot stores the
 * stock-pool identity (productId + variantId) and the quantity ONLY —
 * prices are deliberately NOT stored: on resume they are read LIVE, so a
 * price changed while the sale was parked is the price the customer pays
 * (the held record keeps its hold-time total separately, labeled as such).
 * [productName]/[variantName] are display snapshots in the returns-table
 * tradition: if the product is deleted while parked, the resume notice can
 * still name what was dropped.
 */
data class HeldSaleLine(
    val productId: Long,
    val variantId: Long?,
    val qty: Double,
    val productName: String = "",
    val variantName: String? = null
) {
    /** Display name: «product — variant» when a variant was parked. */
    val displayName: String
        get() = if (variantName.isNullOrBlank()) productName else "$productName — $variantName"
}

/** Codec for [HeldSaleEntity.linesJson] — same org.json idiom as returns. */
object HeldSaleLines {

    fun encode(lines: List<HeldSaleLine>): String {
        val array = JSONArray()
        lines.forEach { line ->
            array.put(JSONObject().apply {
                put("productId", line.productId)
                put("variantId", line.variantId ?: JSONObject.NULL)
                put("qty", line.qty)
                put("productName", line.productName)
                put("variantName", line.variantName ?: JSONObject.NULL)
            })
        }
        return array.toString()
    }

    /** A corrupt payload degrades to no lines (the returns codec's rule). */
    fun parse(linesJson: String): List<HeldSaleLine> = runCatching {
        val array = JSONArray(linesJson)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            HeldSaleLine(
                productId = o.getLong("productId"),
                variantId = if (o.has("variantId") && !o.isNull("variantId")) {
                    o.getLong("variantId")
                } else null,
                qty = o.getDouble("qty"),
                productName = o.optString("productName", ""),
                variantName = if (o.has("variantName") && !o.isNull("variantName")) {
                    o.getString("variantName")
                } else null
            )
        }
    }.getOrDefault(emptyList())
}
