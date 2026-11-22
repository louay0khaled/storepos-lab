package com.louay.storepos.data.repo

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.CategoryEntity
import com.louay.storepos.data.local.InventoryEntity
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.Units
import com.louay.storepos.util.DataChangeBus
import com.louay.storepos.util.XlsxReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What an import actually did, counted from real writes (not the plan). */
data class ImportResult(
    val created: Int,
    val updated: Int,
    val skipped: Int,
    val categoriesCreated: List<String>,
    /** USD pegs written by this import (sell + buy, sets and clears apart). */
    val pegsSet: Int = 0,
    val pegsCleared: Int = 0
)

/**
 * Excel product import — the Android/Room glue (v1.11) around the pure
 * planner in ProductImport.kt. Reads the picked file, plans against a
 * catalog snapshot, and on confirm applies every applicable row inside
 * ONE Room transaction: a half-finished import can never be observed,
 * and the auto-backup ping fires once, after the commit.
 */
class ProductImporter(
    private val context: Context,
    private val db: AppDatabase,
    private val dataChangeBus: DataChangeBus? = null
) {

    /**
     * Parses [uri] and plans it against the CURRENT catalog.
     * Throws XlsxReader.XlsxReadException / ProductSheetNotFoundException
     * with user-facing Arabic messages for unreadable or foreign files.
     */
    suspend fun readAndPlan(uri: Uri): ImportPreview = withContext(Dispatchers.IO) {
        val sheets = context.contentResolver.openInputStream(uri)?.use { XlsxReader.read(it) }
            ?: throw XlsxReader.XlsxReadException("تعذر فتح الملف المختار")
        val parsed = parseProductSheet(sheets)
        val variantCounts = db.variantDao().getAllOnce().groupingBy { it.productId }.eachCount()
        val catalog = db.productDao().getAllOnce().map { product ->
            CatalogProduct(
                id = product.id,
                name = product.name,
                barcode = product.barcode,
                hasVariants = (variantCounts[product.id] ?: 0) > 0
            )
        }
        val variantBarcodes = db.variantDao().getAllOnce()
            .mapNotNull { it.barcode?.takeIf { code -> code.isNotBlank() } }
            .toSet()
        ProductImportPlanner.plan(parsed.rows, catalog, variantBarcodes)
    }

    /**
     * Applies [preview] atomically. Stock rule (the owner's safety
     * default): an existing product's stock is replaced ONLY when
     * [replaceStock] is on AND the row carries a quantity AND the product
     * is not variant-managed (variant quantities are never touched —
     * there is no faithful way to spread one aggregate over variants).
     * New products are created WITH the sheet's quantity (or 0).
     * Descriptive fields and prices come from the sheet where present;
     * absent cells keep the stored values. Categories named in the sheet
     * are created on the fly. A category cell that is blank or «—» never
     * detaches an existing product's category.
     *
     * USD pegs are PRESENCE-based, unlike the prices above: a file with
     * NO peg column leaves every peg untouched (legacy files behave
     * exactly as before), while a file WITH the column applies it
     * literally — a value sets the peg, a blank cell clears it — on
     * create and on update. Product level only: variant rows in the
     * sheet are name:qty summaries without prices, so variant pegs are
     * never touched here.
     */
    suspend fun apply(preview: ImportPreview, replaceStock: Boolean): ImportResult =
        withContext(Dispatchers.IO) {
            var created = 0
            var updated = 0
            var vanished = 0
            var pegsSet = 0
            var pegsCleared = 0
            val categoriesCreated = ArrayList<String>()
            db.withTransaction {
                val categoryIdByName = db.categoryDao().getAllOnce()
                    .associate { it.name to it.id }
                    .toMutableMap()

                val variantProductIds = db.variantDao().getAllOnce()
                    .map { it.productId }
                    .toSet()

                for (row in preview.rows) {
                    val parsed = row.parsed
                    when (row.action) {
                        ImportAction.SKIP -> Unit
                        ImportAction.CREATE -> {
                            val name = parsed.name ?: continue
                            if (parsed.hasUsdSellColumn) {
                                if (parsed.usdSellPrice != null) pegsSet++ else pegsCleared++
                            }
                            if (parsed.hasUsdBuyColumn) {
                                if (parsed.usdBuyPrice != null) pegsSet++ else pegsCleared++
                            }
                            val productId = db.productDao().insert(
                                ProductEntity(
                                    name = name,
                                    unit = parsed.unit ?: Units.PIECE,
                                    purchasePrice = parsed.purchasePrice ?: 0.0,
                                    sellPrice = parsed.sellPrice ?: 0.0,
                                    // Peg columns present → applied literally
                                    // (blank = unpegged); absent → unpegged.
                                    usdSellPrice = if (parsed.hasUsdSellColumn) {
                                        parsed.usdSellPrice
                                    } else null,
                                    usdBuyPrice = if (parsed.hasUsdBuyColumn) {
                                        parsed.usdBuyPrice
                                    } else null,
                                    barcode = parsed.barcode,
                                    categoryId = categoryId(
                                        parsed.category, categoryIdByName, categoriesCreated
                                    )
                                )
                            )
                            db.inventoryDao().upsert(
                                InventoryEntity(productId, parsed.quantity ?: 0.0)
                            )
                            created++
                        }
                        ImportAction.UPDATE -> {
                            val productId = row.matchedProductId ?: continue
                            val existing = db.productDao().getById(productId)
                            if (existing == null) {
                                vanished++
                                continue
                            }
                            if (parsed.hasUsdSellColumn) {
                                if (parsed.usdSellPrice != null) pegsSet++ else pegsCleared++
                            }
                            if (parsed.hasUsdBuyColumn) {
                                if (parsed.usdBuyPrice != null) pegsSet++ else pegsCleared++
                            }
                            db.productDao().update(
                                existing.copy(
                                    name = parsed.name ?: existing.name,
                                    unit = parsed.unit ?: existing.unit,
                                    purchasePrice = parsed.purchasePrice ?: existing.purchasePrice,
                                    sellPrice = parsed.sellPrice ?: existing.sellPrice,
                                    // Peg columns present → applied literally
                                    // (blank CLEARS the peg); absent → stored peg kept.
                                    usdSellPrice = if (parsed.hasUsdSellColumn) {
                                        parsed.usdSellPrice
                                    } else existing.usdSellPrice,
                                    usdBuyPrice = if (parsed.hasUsdBuyColumn) {
                                        parsed.usdBuyPrice
                                    } else existing.usdBuyPrice,
                                    barcode = parsed.barcode ?: existing.barcode,
                                    categoryId = categoryId(
                                        parsed.category, categoryIdByName, categoriesCreated
                                    ) ?: existing.categoryId
                                )
                            )
                            if (replaceStock && parsed.quantity != null &&
                                productId !in variantProductIds
                            ) {
                                db.inventoryDao().upsert(
                                    InventoryEntity(productId, parsed.quantity)
                                )
                            }
                            updated++
                        }
                    }
                }
            }
            dataChangeBus?.ping()
            ImportResult(
                created = created,
                updated = updated,
                skipped = preview.skipCount + vanished,
                categoriesCreated = categoriesCreated,
                pegsSet = pegsSet,
                pegsCleared = pegsCleared
            )
        }

    /**
     * Resolves a sheet category name to a row id, creating the category on
     * the fly when missing (inside the caller's transaction). Blank → null.
     */
    private suspend fun categoryId(
        name: String?,
        byName: MutableMap<String, Long>,
        created: MutableList<String>
    ): Long? {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        byName[trimmed]?.let { return it }
        val id = db.categoryDao().insert(CategoryEntity(name = trimmed))
        byName[trimmed] = id
        created += trimmed
        return id
    }
}
