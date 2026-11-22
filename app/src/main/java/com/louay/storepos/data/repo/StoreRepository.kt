package com.louay.storepos.data.repo

import androidx.room.withTransaction
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.CategoryEntity
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.InventoryEntity
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.ProductWithStock
import com.louay.storepos.util.DataChangeBus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Products, stock and customers — the catalog side of the store. */
class StoreRepository(
    private val db: AppDatabase,
    private val dataChangeBus: DataChangeBus? = null
) {

    /** v1.10: every successful mutation pings the auto-backup trigger. */
    private fun changed() = dataChangeBus?.ping()

    private val productDao = db.productDao()
    private val inventoryDao = db.inventoryDao()
    private val customerDao = db.customerDao()
    private val categoryDao = db.categoryDao()
    private val variantDao = db.variantDao()
    private val invoiceDao = db.invoiceDao()
    private val paymentDao = db.paymentDao()
    private val returnDao = db.returnDao()

    // ---- Products + inventory ----

    fun observeProductsWithStock(): Flow<List<ProductWithStock>> = productDao.observeWithStock()

    fun observeProductCount(): Flow<Int> = productDao.observeCount()

    fun observeInventoryValue(): Flow<Double> = inventoryDao.observeInventoryValue()

    /** Stock value at sell prices (v1.8) — shown next to the cost value on the dashboard. */
    fun observeInventorySaleValue(): Flow<Double> = inventoryDao.observeInventorySaleValue()

    /**
     * Every stock pool under the ONE shared valuation (see StockValuation):
     * the Inventory header, the Dashboard and the Excel summary all sum
     * these pools, so their stock figures can never diverge again.
     */
    fun observeStockPools(): Flow<List<StockPool>> = combine(
        productDao.observeAll(),
        variantDao.observeAll(),
        inventoryDao.observeAll()
    ) { products, variants, rows -> stockPools(products, variants, rows) }

    suspend fun getProduct(id: Long): ProductEntity? = productDao.getById(id)

    /** Exact barcode lookup (POS scan, inventory scan, duplicate-code warning). */
    suspend fun getByBarcode(barcode: String): ProductEntity? =
        productDao.getByBarcode(barcode.trim())

    /** Creates the product and its linked inventory row atomically. Returns the new product id. */
    suspend fun addProduct(product: ProductEntity, initialQuantity: Double): Long {
        val id = db.withTransaction {
            val newId = productDao.insert(product)
            inventoryDao.upsert(InventoryEntity(productId = newId, quantity = initialQuantity))
            newId
        }
        changed()
        return id
    }

    /** Updates product fields; when [newQuantity] is given the stock row is overwritten too. */
    suspend fun updateProduct(product: ProductEntity, newQuantity: Double?) {
        db.withTransaction {
            productDao.update(product)
            if (newQuantity != null) {
                inventoryDao.upsert(InventoryEntity(productId = product.id, quantity = newQuantity))
            }
        }
        changed()
    }

    /**
     * Deletes the product; its inventory row goes away via the FK cascade and its
     * variants are removed explicitly (variants declare no FK by design — the v3
     * migration SQL is the schema contract).
     */
    suspend fun deleteProduct(product: ProductEntity) {
        db.withTransaction {
            variantDao.deleteByProduct(product.id)
            productDao.delete(product)
        }
        changed()
    }

    suspend fun stockOf(productId: Long): Double = inventoryDao.getQuantity(productId) ?: 0.0

    // ---- Categories (v1.6) ----

    fun observeCategories(): Flow<List<CategoryEntity>> = categoryDao.observeAll()

    suspend fun addCategory(name: String): Long {
        val id = categoryDao.insert(CategoryEntity(name = name))
        changed()
        return id
    }

    suspend fun renameCategory(category: CategoryEntity) {
        categoryDao.update(category)
        changed()
    }

    /**
     * Deletes a category WITHOUT touching its products: they are detached
     * (categoryId = null) in the same transaction, never deleted.
     */
    suspend fun deleteCategory(category: CategoryEntity) {
        db.withTransaction {
            productDao.detachCategory(category.id)
            categoryDao.delete(category)
        }
        changed()
    }

    // ---- Variants (v1.6) ----

    fun observeVariants(productId: Long): Flow<List<ProductVariantEntity>> =
        variantDao.observeByProduct(productId)

    fun observeAllVariants(): Flow<List<ProductVariantEntity>> = variantDao.observeAll()

    suspend fun variantsOf(productId: Long): List<ProductVariantEntity> =
        variantDao.getByProduct(productId)

    suspend fun getVariant(id: Long): ProductVariantEntity? = variantDao.getById(id)

    /** Exact variant barcode lookup — resolved BEFORE product barcodes at the till. */
    suspend fun getVariantByBarcode(barcode: String): ProductVariantEntity? =
        variantDao.getByBarcode(barcode.trim())

    /**
     * Creates a product, its inventory row and its variants atomically.
     * [initialQuantity] seeds the inventory row (meaningful only without variants;
     * a variant-managed product's stock lives in its variant rows).
     */
    suspend fun addProductWithVariants(
        product: ProductEntity,
        initialQuantity: Double,
        variants: List<ProductVariantEntity>
    ): Long {
        val id = db.withTransaction {
            val newId = productDao.insert(product)
            inventoryDao.upsert(InventoryEntity(productId = newId, quantity = initialQuantity))
            if (variants.isNotEmpty()) {
                variantDao.insertAll(variants.map { it.copy(id = 0, productId = newId) })
            }
            newId
        }
        changed()
        return id
    }

    /**
     * Updates a product and reconciles its variant set atomically: rows absent
     * from [variants] are deleted (their stock goes with them), new rows (id = 0)
     * are inserted, the rest are updated. [newQuantity] overwrites the inventory
     * row when given (variant-managed products pass null and keep stock in variants).
     */
    suspend fun updateProductWithVariants(
        product: ProductEntity,
        newQuantity: Double?,
        variants: List<ProductVariantEntity>
    ) {
        db.withTransaction {
            productDao.update(product)
            if (newQuantity != null) {
                inventoryDao.upsert(InventoryEntity(productId = product.id, quantity = newQuantity))
            }
            val existing = variantDao.getByProduct(product.id)
            val incomingIds = variants.map { it.id }.toSet()
            existing.filter { it.id !in incomingIds }.forEach { variantDao.delete(it) }
            variants.forEach { variant ->
                val normalized = variant.copy(productId = product.id)
                if (variant.id == 0L) variantDao.insert(normalized) else variantDao.update(normalized)
            }
        }
        changed()
    }

    // ---- Customers ----

    fun observeCustomers(): Flow<List<CustomerEntity>> = customerDao.observeAll()

    fun observeCustomerCount(): Flow<Int> = customerDao.observeCount()

    fun observeCustomer(id: Long): Flow<CustomerEntity?> = customerDao.observeById(id)

    suspend fun getCustomer(id: Long): CustomerEntity? = customerDao.getById(id)

    suspend fun addCustomer(customer: CustomerEntity): Long {
        val id = customerDao.insert(customer)
        changed()
        return id
    }

    suspend fun updateCustomer(customer: CustomerEntity) {
        customerDao.update(customer)
        changed()
    }

    /**
     * Deletes a customer ONLY when they have no history and no money open
     * (dev.7 audit): a customer with invoices — or a non-zero shared-ledger
     * balance (e.g. a lone settlement payment) — is refused, because the
     * aggregates derive their balance from their invoices/returns/payments
     * and deleting the row would erase a real debt from every total while
     * the invoices kept pointing at a ghost.
     */
    suspend fun deleteCustomer(customer: CustomerEntity) {
        db.withTransaction {
            val invoices = invoiceDao.getByCustomer(customer.id)
            val balance = buildCustomerLedger(
                invoices,
                paymentDao.getByCustomer(customer.id),
                returnDao.getByCustomer(customer.id)
            ).balance
            if (invoices.isNotEmpty() || kotlin.math.abs(balance) > 0.001) {
                throw IllegalStateException("لا يمكن حذف زبون له فواتير أو رصيد")
            }
            customerDao.delete(customer)
        }
        changed()
    }
}
