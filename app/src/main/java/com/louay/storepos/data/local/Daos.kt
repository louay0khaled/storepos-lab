package com.louay.storepos.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Insert
    suspend fun insert(product: ProductEntity): Long

    @Insert
    suspend fun insertAll(products: List<ProductEntity>): List<Long>

    @Update
    suspend fun update(product: ProductEntity)

    @Delete
    suspend fun delete(product: ProductEntity)

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode LIMIT 1")
    suspend fun getByBarcode(barcode: String): ProductEntity?

    /** Detaches every product from a category (category delete semantics, v1.6). */
    @Query("UPDATE products SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun detachCategory(categoryId: Long)

    @Query("SELECT * FROM products ORDER BY id DESC")
    fun observeAll(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY id DESC")
    suspend fun getAllOnce(): List<ProductEntity>

    @Query("SELECT COUNT(*) FROM products")
    fun observeCount(): Flow<Int>

    @Query(
        "SELECT p.id AS id, p.name AS name, p.unit AS unit, p.purchasePrice AS purchasePrice, " +
            "p.sellPrice AS sellPrice, p.usdSellPrice AS usdSellPrice, " +
            "p.usdBuyPrice AS usdBuyPrice, " +
            "p.imagePath AS imagePath, p.createdAt AS createdAt, " +
            "p.barcode AS barcode, p.categoryId AS categoryId, " +
            "(SELECT COUNT(*) FROM product_variants v WHERE v.productId = p.id) AS variantCount, " +
            // Effective sellable stock: variants' sum when the product has variants.
            "CASE WHEN EXISTS (SELECT 1 FROM product_variants v WHERE v.productId = p.id) " +
            "THEN (SELECT COALESCE(SUM(v.quantity), 0) FROM product_variants v WHERE v.productId = p.id) " +
            "ELSE COALESCE(i.quantity, 0) END AS quantity, " +
            "(SELECT COALESCE(SUM(ii.quantity), 0) FROM invoice_items ii WHERE ii.productId = p.id) AS soldQty " +
            "FROM products p LEFT JOIN inventory i ON i.productId = p.id ORDER BY p.id DESC"
    )
    fun observeWithStock(): Flow<List<ProductWithStock>>
}

@Dao
interface CategoryDao {
    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Insert
    suspend fun insertAll(categories: List<CategoryEntity>): List<Long>

    @Update
    suspend fun update(category: CategoryEntity)

    @Delete
    suspend fun delete(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): CategoryEntity?

    @Query("SELECT * FROM categories ORDER BY name ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun getAllOnce(): List<CategoryEntity>
}

@Dao
interface VariantDao {
    @Insert
    suspend fun insert(variant: ProductVariantEntity): Long

    @Insert
    suspend fun insertAll(variants: List<ProductVariantEntity>): List<Long>

    @Update
    suspend fun update(variant: ProductVariantEntity)

    @Delete
    suspend fun delete(variant: ProductVariantEntity)

    @Query("DELETE FROM product_variants WHERE productId = :productId")
    suspend fun deleteByProduct(productId: Long)

    @Query("SELECT * FROM product_variants WHERE id = :id")
    suspend fun getById(id: Long): ProductVariantEntity?

    /** Exact variant barcode lookup — resolved BEFORE product barcodes at the till. */
    @Query("SELECT * FROM product_variants WHERE barcode = :barcode LIMIT 1")
    suspend fun getByBarcode(barcode: String): ProductVariantEntity?

    @Query("SELECT * FROM product_variants WHERE productId = :productId ORDER BY id ASC")
    suspend fun getByProduct(productId: Long): List<ProductVariantEntity>

    @Query("SELECT * FROM product_variants WHERE productId = :productId ORDER BY id ASC")
    fun observeByProduct(productId: Long): Flow<List<ProductVariantEntity>>

    @Query("SELECT * FROM product_variants ORDER BY productId ASC, id ASC")
    fun observeAll(): Flow<List<ProductVariantEntity>>

    @Query("SELECT * FROM product_variants ORDER BY id ASC")
    suspend fun getAllOnce(): List<ProductVariantEntity>

    @Query("UPDATE product_variants SET quantity = :quantity WHERE id = :variantId")
    suspend fun setQuantity(variantId: Long, quantity: Double)
}

@Dao
interface InventoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: InventoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<InventoryEntity>)

    @Query("SELECT quantity FROM inventory WHERE productId = :productId")
    suspend fun getQuantity(productId: Long): Double?

    @Query("UPDATE inventory SET quantity = :quantity WHERE productId = :productId")
    suspend fun setQuantity(productId: Long, quantity: Double)

    @Query("SELECT * FROM inventory")
    fun observeAll(): Flow<List<InventoryEntity>>

    @Query("SELECT * FROM inventory")
    suspend fun getAllOnce(): List<InventoryEntity>

    /**
     * Stock value at purchase prices. Variant-less products value their inventory
     * row; variant-managed products value Σ variant stock at each variant's own
     * purchase price, falling back to the product's (v1.6 stock semantics).
     */
    @Query(
        "SELECT " +
            "COALESCE((SELECT SUM(i.quantity * p.purchasePrice) FROM inventory i " +
            "JOIN products p ON p.id = i.productId " +
            "WHERE NOT EXISTS (SELECT 1 FROM product_variants v WHERE v.productId = p.id)), 0) + " +
            "COALESCE((SELECT SUM(v.quantity * COALESCE(v.purchasePrice, p.purchasePrice)) " +
            "FROM product_variants v JOIN products p ON p.id = v.productId), 0)"
    )
    fun observeInventoryValue(): Flow<Double>

    /**
     * Stock value at SELL prices (v1.8) — the mirror of [observeInventoryValue]
     * with sell prices, shown side-by-side with the cost value on the dashboard
     * so the two figures can never be confused again.
     */
    @Query(
        "SELECT " +
            "COALESCE((SELECT SUM(i.quantity * p.sellPrice) FROM inventory i " +
            "JOIN products p ON p.id = i.productId " +
            "WHERE NOT EXISTS (SELECT 1 FROM product_variants v WHERE v.productId = p.id)), 0) + " +
            "COALESCE((SELECT SUM(v.quantity * COALESCE(v.sellPrice, p.sellPrice)) " +
            "FROM product_variants v JOIN products p ON p.id = v.productId), 0)"
    )
    fun observeInventorySaleValue(): Flow<Double>
}

@Dao
interface CustomerDao {
    @Insert
    suspend fun insert(customer: CustomerEntity): Long

    @Insert
    suspend fun insertAll(customers: List<CustomerEntity>): List<Long>

    @Update
    suspend fun update(customer: CustomerEntity)

    @Delete
    suspend fun delete(customer: CustomerEntity)

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getById(id: Long): CustomerEntity?

    @Query("SELECT * FROM customers WHERE id = :id")
    fun observeById(id: Long): Flow<CustomerEntity?>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun observeAll(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY id ASC")
    suspend fun getAllOnce(): List<CustomerEntity>

    @Query("SELECT COUNT(*) FROM customers")
    fun observeCount(): Flow<Int>
}

@Dao
interface SupplierDao {
    @Insert
    suspend fun insert(supplier: SupplierEntity): Long

    @Insert
    suspend fun insertAll(suppliers: List<SupplierEntity>): List<Long>

    @Update
    suspend fun update(supplier: SupplierEntity)

    @Delete
    suspend fun delete(supplier: SupplierEntity)

    @Query("SELECT * FROM suppliers WHERE id = :id")
    suspend fun getById(id: Long): SupplierEntity?

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun observeAll(): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers WHERE name LIKE '%' || :query || '%' ORDER BY name ASC")
    fun searchByName(query: String): Flow<List<SupplierEntity>>

    @Query("SELECT * FROM suppliers ORDER BY id ASC")
    suspend fun getAllOnce(): List<SupplierEntity>

    @Query("SELECT COUNT(*) FROM suppliers")
    fun observeCount(): Flow<Int>
}

@Dao
interface InvoiceDao {
    @Insert
    suspend fun insert(invoice: InvoiceEntity): Long

    @Insert
    suspend fun insertAll(invoices: List<InvoiceEntity>): List<Long>

    @Query("SELECT * FROM invoices WHERE id = :id")
    suspend fun getById(id: Long): InvoiceEntity?

    /**
     * Demo-data cleanup ONLY (1.5 flow sprint). Invoices are otherwise
     * append-only in this app — nothing else may call this.
     */
    @Query("DELETE FROM invoices WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM invoices ORDER BY id DESC")
    fun observeAll(): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoices WHERE customerId = :customerId ORDER BY id DESC")
    fun observeByCustomer(customerId: Long): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoices WHERE customerId = :customerId ORDER BY id ASC")
    suspend fun getByCustomer(customerId: Long): List<InvoiceEntity>

    @Query("SELECT * FROM invoices ORDER BY id ASC")
    suspend fun getAllOnce(): List<InvoiceEntity>

    @Query("SELECT COUNT(*) FROM invoices WHERE customerId = :customerId")
    fun observeCountByCustomer(customerId: Long): Flow<Int>

    /**
     * Dashboard study (v1.8): every money figure for the period [from, to) in
     * ONE aggregate statement — revenue + invoice count from invoices, cash
     * collected from payments (+ walk-in invoice.paid, dev.7), refunds from
     * returns, and the items-margin term of estimated profit from
     * invoice_items at the DB v9 cost snapshot (SalesRepository completes
     * the profit formula with the period's returns; see PeriodFigures).
     */
    @Query(
        "SELECT " +
            "(SELECT COALESCE(SUM(total), 0) FROM invoices " +
            "WHERE createdAt >= :from AND createdAt < :to) AS revenue, " +
            "(SELECT COUNT(*) FROM invoices " +
            "WHERE createdAt >= :from AND createdAt < :to) AS invoiceCount, " +
            // Cash collected (v1.8.1 + dev.7 audit): CASH payments only —
            // the lump مرتجع credit rows a return posts into payments are
            // bookkeeping, not cash through the till, so the note prefix
            // excludes them (the same discriminator CustomerLedger uses on
            // the Kotlin side) — PLUS walk-in cash: checkout writes payment
            // rows ONLY for registered customers, so a walk-in's money lives
            // solely in invoices.paid, frozen at sale time (no payment row
            // can ever attach to it later), and must be added here or every
            // walk-in cash sale is invisible to «المقبوضات».
            "(SELECT COALESCE(SUM(amount), 0) FROM payments " +
            "WHERE createdAt >= :from AND createdAt < :to AND note NOT LIKE 'مرتجع%') + " +
            "(SELECT COALESCE(SUM(paid), 0) FROM invoices " +
            "WHERE customerId IS NULL AND createdAt >= :from AND createdAt < :to) " +
            "AS paymentsCollected, " +
            "(SELECT COALESCE(SUM(total), 0) FROM returns " +
            "WHERE createdAt >= :from AND createdAt < :to) AS returnsTotal, " +
            // Items margin at the DB v9 cost SNAPSHOT (dev.7 audit). The
            // returns half of profit is valued in SalesRepository (return
            // items live in JSON) and always replaces this term there.
            "(SELECT COALESCE(SUM(ii.lineTotal - ii.quantity * ii.unitCost), 0) " +
            "FROM invoice_items ii JOIN invoices inv ON inv.id = ii.invoiceId " +
            "WHERE inv.createdAt >= :from AND inv.createdAt < :to) AS estimatedProfit"
    )
    fun observePeriodFigures(from: Long, to: Long): Flow<PeriodFigures>

    /** Revenue grouped by LOCAL calendar day (for the 7-day bar strip, v1.8). */
    @Query(
        "SELECT strftime('%Y-%m-%d', createdAt / 1000, 'unixepoch', 'localtime') AS day, " +
            "COALESCE(SUM(total), 0) AS revenue FROM invoices " +
            "WHERE createdAt >= :from AND createdAt < :to " +
            "GROUP BY day ORDER BY day ASC"
    )
    fun observeDailyRevenue(from: Long, to: Long): Flow<List<DayRevenueRow>>
}

@Dao
interface InvoiceItemDao {
    @Insert
    suspend fun insertAll(items: List<InvoiceItemEntity>)

    @Query("SELECT * FROM invoice_items WHERE invoiceId = :invoiceId ORDER BY id ASC")
    suspend fun getByInvoice(invoiceId: Long): List<InvoiceItemEntity>

    /** Demo-data cleanup ONLY (1.5 flow sprint): removes a seeded demo invoice's lines. */
    @Query("DELETE FROM invoice_items WHERE invoiceId = :invoiceId")
    suspend fun deleteByInvoice(invoiceId: Long)

    @Query("SELECT * FROM invoice_items ORDER BY id ASC")
    suspend fun getAllOnce(): List<InvoiceItemEntity>

    @Query("SELECT * FROM invoice_items ORDER BY id ASC")
    fun observeAll(): Flow<List<InvoiceItemEntity>>

    /** Items of invoices issued in the period [from, to) — the profit formula's input (DB v9). */
    @Query(
        "SELECT ii.* FROM invoice_items ii JOIN invoices inv ON inv.id = ii.invoiceId " +
            "WHERE inv.createdAt >= :from AND inv.createdAt < :to ORDER BY ii.id ASC"
    )
    fun observeByPeriod(from: Long, to: Long): Flow<List<InvoiceItemEntity>>

    /** Best sellers of a period (v1.8): top 5 products by units sold, then revenue. */
    @Query(
        "SELECT ii.productId AS productId, ii.productName AS name, " +
            "COALESCE(SUM(ii.quantity), 0) AS soldQty, " +
            "COALESCE(SUM(ii.lineTotal), 0) AS revenue " +
            "FROM invoice_items ii JOIN invoices inv ON inv.id = ii.invoiceId " +
            "WHERE inv.createdAt >= :from AND inv.createdAt < :to " +
            "GROUP BY ii.productId, ii.productName " +
            "ORDER BY soldQty DESC, revenue DESC LIMIT 5"
    )
    fun observeTopProducts(from: Long, to: Long): Flow<List<TopProductRow>>

    /**
     * Units sold per product in the period [from, to) (1.5.1, Design A
     * ordering) — the POS grid sorts most-sold-first from this map.
     * Deliberately NO cancelled-invoice filter: it matches the shipped
     * [observeTopProducts] semantics exactly.
     */
    @Query("""
        SELECT ii.productId AS productId, COALESCE(SUM(ii.quantity), 0) AS soldQty
        FROM invoice_items ii JOIN invoices inv ON inv.id = ii.invoiceId
        WHERE inv.createdAt >= :from AND inv.createdAt < :to
        GROUP BY ii.productId
    """)
    fun observeSoldQtyByProduct(from: Long, to: Long): Flow<List<ProductSoldQtyRow>>
}

@Dao
interface PurchaseDao {
    @Insert
    suspend fun insert(purchase: PurchaseInvoiceEntity): Long

    @Insert
    suspend fun insertAll(purchases: List<PurchaseInvoiceEntity>): List<Long>

    @Query("SELECT * FROM purchase_invoices WHERE id = :id")
    suspend fun getById(id: Long): PurchaseInvoiceEntity?

    @Query("SELECT * FROM purchase_invoices ORDER BY id DESC")
    fun observeAll(): Flow<List<PurchaseInvoiceEntity>>

    @Query("SELECT * FROM purchase_invoices WHERE supplierId = :supplierId ORDER BY id DESC")
    fun observeBySupplier(supplierId: Long): Flow<List<PurchaseInvoiceEntity>>

    @Query("SELECT * FROM purchase_invoices WHERE supplierId = :supplierId ORDER BY id ASC")
    suspend fun getBySupplier(supplierId: Long): List<PurchaseInvoiceEntity>

    @Query("SELECT * FROM purchase_invoices ORDER BY id ASC")
    suspend fun getAllOnce(): List<PurchaseInvoiceEntity>

    /**
     * Every supplier's purchase-time balance in ONE aggregate statement
     * (DB v6): balance = Σ remaining over the supplier's purchase invoices.
     * NOTE (DB v11): this is the PURCHASE-TIME figure only — post-purchase
     * settlements live in `supplier_payments`, so live balances come from
     * the shared supplier ledger (PurchaseRepository.observeSupplierBalances),
     * not from this aggregate.
     */
    @Query(
        "SELECT s.id AS supplierId, s.name AS name, " +
            "COALESCE((SELECT SUM(p.remaining) FROM purchase_invoices p " +
            "WHERE p.supplierId = s.id), 0) AS balance " +
            "FROM suppliers s ORDER BY s.name ASC"
    )
    fun observeSupplierBalances(): Flow<List<SupplierBalanceRow>>

    /** Purchase count + total for the period [from, to) in ONE aggregate (DB v6). */
    @Query(
        "SELECT " +
            "(SELECT COUNT(*) FROM purchase_invoices " +
            "WHERE createdAt >= :from AND createdAt < :to) AS purchaseCount, " +
            "(SELECT COALESCE(SUM(total), 0) FROM purchase_invoices " +
            "WHERE createdAt >= :from AND createdAt < :to) AS purchasesTotal"
    )
    fun observePeriodFigures(from: Long, to: Long): Flow<PurchasePeriodFigures>
}

@Dao
interface PurchaseItemDao {
    @Insert
    suspend fun insertAll(items: List<PurchaseItemEntity>)

    @Query("SELECT * FROM purchase_items WHERE invoiceId = :invoiceId ORDER BY id ASC")
    suspend fun getByInvoice(invoiceId: Long): List<PurchaseItemEntity>

    @Query("SELECT * FROM purchase_items ORDER BY id ASC")
    suspend fun getAllOnce(): List<PurchaseItemEntity>
}

@Dao
interface PaymentDao {
    @Insert
    suspend fun insert(payment: PaymentEntity): Long

    @Insert
    suspend fun insertAll(payments: List<PaymentEntity>): List<Long>

    @Query("SELECT * FROM payments WHERE customerId = :customerId ORDER BY id DESC")
    fun observeByCustomer(customerId: Long): Flow<List<PaymentEntity>>

    /** Demo-data cleanup ONLY (1.5 flow sprint): removes a seeded demo invoice's payments. */
    @Query("DELETE FROM payments WHERE invoiceId = :invoiceId")
    suspend fun deleteByInvoice(invoiceId: Long)

    @Query("SELECT * FROM payments WHERE customerId = :customerId ORDER BY id ASC")
    suspend fun getByCustomer(customerId: Long): List<PaymentEntity>

    @Query("SELECT * FROM payments ORDER BY id ASC")
    fun observeAll(): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments ORDER BY id ASC")
    suspend fun getAllOnce(): List<PaymentEntity>

    /**
     * Every customer's SIGNED balance under the shared v1.8.1 ledger model
     * (see data.repo.CustomerLedger — this SQL is the same formula):
     *   balance = Σ invoices − Σ returns − Σ CASH payments + Σ returns.cashRefunded
     * The lump مرتجع credit rows a return posts into payments are NOT cash, so
     * the note prefix excludes them from the payments sum (the discriminator
     * is the exact note convention SalesRepository.processReturn writes;
     * CustomerLedger.RETURN_CREDIT_NOTE_PREFIX is the same literal on the
     * Kotlin side — keep the two in step). Positive = debtor, negative =
     * the shop owes the customer (رصيد دائن). NOT clamped, by design.
     */
    @Query(
        "SELECT c.id AS customerId, c.name AS name, " +
            "(SELECT COALESCE(SUM(i.total), 0) FROM invoices i WHERE i.customerId = c.id) - " +
            "(SELECT COALESCE(SUM(r.total), 0) FROM returns r WHERE r.customerId = c.id) - " +
            "(SELECT COALESCE(SUM(p.amount), 0) FROM payments p WHERE p.customerId = c.id " +
            "AND p.note NOT LIKE 'مرتجع%') + " +
            "(SELECT COALESCE(SUM(r2.cashRefunded), 0) FROM returns r2 WHERE r2.customerId = c.id) " +
            "AS balance FROM customers c ORDER BY c.name ASC"
    )
    fun observeCustomerBalances(): Flow<List<CustomerBalanceRow>>
}

/**
 * Supplier settlements (DB v11) — the mirror of [PaymentDao] on the buying
 * side: rows the SHOP paid a supplier after the purchase, feeding the
 * shared supplier ledger (see data.repo.SupplierLedger).
 */
@Dao
interface SupplierPaymentDao {
    @Insert
    suspend fun insert(payment: SupplierPaymentEntity): Long

    @Insert
    suspend fun insertAll(payments: List<SupplierPaymentEntity>): List<Long>

    @Query("SELECT * FROM supplier_payments WHERE supplierId = :supplierId ORDER BY id DESC")
    fun observeBySupplier(supplierId: Long): Flow<List<SupplierPaymentEntity>>

    @Query("SELECT * FROM supplier_payments WHERE supplierId = :supplierId ORDER BY id ASC")
    suspend fun getBySupplier(supplierId: Long): List<SupplierPaymentEntity>

    @Query("SELECT * FROM supplier_payments ORDER BY id ASC")
    fun observeAll(): Flow<List<SupplierPaymentEntity>>

    @Query("SELECT * FROM supplier_payments ORDER BY id ASC")
    suspend fun getAllOnce(): List<SupplierPaymentEntity>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM supplier_payments WHERE supplierId = :supplierId")
    suspend fun sumBySupplier(supplierId: Long): Double
}

@Dao
interface DebtDao {
    @Insert
    suspend fun insert(debt: DebtEntity): Long

    @Insert
    suspend fun insertAll(debts: List<DebtEntity>): List<Long>

    @Query("SELECT * FROM debts WHERE customerId = :customerId ORDER BY id DESC")
    fun observeByCustomer(customerId: Long): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY id ASC")
    suspend fun getAllOnce(): List<DebtEntity>

    /** Demo-data cleanup ONLY (1.5 flow sprint): removes a seeded demo invoice's debt rows. */
    @Query("DELETE FROM debts WHERE invoiceId = :invoiceId")
    suspend fun deleteByInvoice(invoiceId: Long)
}

@Dao
interface ReturnDao {
    @Insert
    suspend fun insert(ret: ReturnEntity): Long

    @Insert
    suspend fun insertAll(returns: List<ReturnEntity>): List<Long>

    @Query("SELECT * FROM returns WHERE invoiceId = :invoiceId ORDER BY id ASC")
    suspend fun getByInvoice(invoiceId: Long): List<ReturnEntity>

    @Query("SELECT * FROM returns WHERE invoiceId = :invoiceId ORDER BY id DESC")
    fun observeByInvoice(invoiceId: Long): Flow<List<ReturnEntity>>

    @Query("SELECT * FROM returns WHERE customerId = :customerId ORDER BY id ASC")
    fun observeByCustomer(customerId: Long): Flow<List<ReturnEntity>>

    @Query("SELECT * FROM returns WHERE customerId = :customerId ORDER BY id ASC")
    suspend fun getByCustomer(customerId: Long): List<ReturnEntity>

    @Query("SELECT * FROM returns ORDER BY id ASC")
    fun observeAll(): Flow<List<ReturnEntity>>

    @Query("SELECT * FROM returns ORDER BY id ASC")
    suspend fun getAllOnce(): List<ReturnEntity>

    /** Refund events inside the period [from, to) — the profit formula's returns input. */
    @Query("SELECT * FROM returns WHERE createdAt >= :from AND createdAt < :to ORDER BY id ASC")
    fun observeByPeriod(from: Long, to: Long): Flow<List<ReturnEntity>>

    @Query("SELECT COALESCE(SUM(total), 0) FROM returns")
    suspend fun sumAllOnce(): Double
}

@Dao
interface HeldSaleDao {
    @Insert
    suspend fun insert(held: HeldSaleEntity): Long

    @Insert
    suspend fun insertAll(held: List<HeldSaleEntity>): List<Long>

    @Delete
    suspend fun delete(held: HeldSaleEntity)

    @Query("SELECT * FROM held_sales WHERE id = :id")
    suspend fun getById(id: Long): HeldSaleEntity?

    /** Newest first — the POS list shows the most recently parked sale on top. */
    @Query("SELECT * FROM held_sales ORDER BY id DESC")
    fun observeAll(): Flow<List<HeldSaleEntity>>

    /** Backup order (oldest first, matching every other table's export). */
    @Query("SELECT * FROM held_sales ORDER BY id ASC")
    suspend fun getAllOnce(): List<HeldSaleEntity>
}

/**
 * AI-assistant audit log (DB v12) — see [AiActionEntity]. Append-only in
 * this wave (the Wave-4 «أفعال المساعد» screen reads it and flips a row
 * to UNDONE); no update/delete is exposed yet on purpose.
 */
@Dao
interface AiActionDao {
    @Insert
    suspend fun insert(action: AiActionEntity): Long

    @Insert
    suspend fun insertAll(actions: List<AiActionEntity>): List<Long>

    @Query("SELECT * FROM ai_actions ORDER BY id DESC")
    fun observeAll(): Flow<List<AiActionEntity>>

    /** Backup order (oldest first, matching every other table's export). */
    @Query("SELECT * FROM ai_actions ORDER BY id ASC")
    suspend fun getAllOnce(): List<AiActionEntity>
}

@Dao
interface SettingDao {
    @Query("SELECT value FROM settings WHERE key = :key")
    suspend fun getValue(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(setting: SettingEntity)

    @Query("SELECT * FROM settings ORDER BY key ASC")
    suspend fun getAllOnce(): List<SettingEntity>
}
