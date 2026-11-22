package com.louay.storepos.data.repo

import androidx.room.withTransaction
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.Currencies
import com.louay.storepos.data.local.InventoryEntity
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.PurchaseInvoiceEntity
import com.louay.storepos.data.local.PurchaseItemEntity
import com.louay.storepos.data.local.PurchasePeriodFigures
import com.louay.storepos.data.local.PurchaseWithItems
import com.louay.storepos.data.local.SettingEntity
import com.louay.storepos.data.local.SupplierBalanceRow
import com.louay.storepos.data.local.SupplierEntity
import com.louay.storepos.data.local.SupplierPaymentEntity
import com.louay.storepos.data.local.Units
import com.louay.storepos.licensing.LicenseCore
import com.louay.storepos.util.DataChangeBus
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * A brand-new product defined INLINE on a purchase line (v1.2-dev.5) — the
 * owner's model: the purchase invoice is how products enter the shop, so a
 * restock of something the shop has never carried carries the product's
 * definition with it. [PurchaseRepository.createPurchase] creates the
 * product (and its inventory row) inside the purchase transaction, then
 * stocks it in from the same line. [sellPrice] and [purchasePrice] are
 * always canonical SYP (the shop's canonical scale); the dialog's
 * purchase price seeds the created line's unit cost, and the product's
 * purchasePrice then follows the line (last-cost rule).
 * [sellUsdPrice] (DB v10) is the optional USD sell peg, exactly as typed
 * in the product form — the created product follows the dollar on its
 * sell side from birth instead of starting unpegged. [purchaseUsdPrice]
 * (v1.3) is its buy-side twin from the dialog's unified purchase entry.
 */
data class NewProductSpec(
    val name: String,
    val unit: String,
    val sellPrice: Double,
    /** Canonical SYP purchase price defined in the dialog (v1.3); seeds the created line's cost. */
    val purchasePrice: Double,
    val barcode: String? = null,
    val categoryId: Long? = null,
    /** USD sell peg for the created product (DB v10); null = not pegged. */
    val sellUsdPrice: Double? = null,
    /** USD buy peg defined in the dialog (v1.3); null = not pegged. */
    val purchaseUsdPrice: Double? = null
)

/** One purchase line at entry time (product snapshot + quantity + unit cost). */
data class PurchaseLine(
    /** 0 when this line defines a NEW product inline (see [newProduct]). */
    val productId: Long = 0,
    val productName: String,
    val unit: String,
    val unitCost: Double,
    val quantity: Double,
    /** Variant identity: lines stock into (productId, variantId) pools, exactly like sales. */
    val variantId: Long? = null,
    val variantName: String? = null,
    /**
     * The line's unit cost AS ENTERED IN USD (DB v10): null on SYP-entered
     * lines; the USD conversion inside [createPurchase] stamps it onto the
     * converted copy (whose [unitCost] is the SYP figure), so the peg the
     * owner actually typed survives conversion and becomes the created
     * product's / pool's buy peg.
     */
    val unitCostUsd: Double? = null,
    /** Non-null: this line CREATES the product inside the purchase transaction. */
    val newProduct: NewProductSpec? = null
) {
    val lineTotal: Double get() = unitCost * quantity

    /** Display name: «product — variant» when a variant was bought. */
    val displayName: String
        get() = if (variantName.isNullOrBlank()) productName else "$productName — $variantName"

    /** The stock-pool identity of this line (shared with sales, see [StockLineKey]). */
    val stockKey: StockLineKey get() = StockLineKey(productId, variantId)
}

/**
 * A sell-price correction collected on a purchase line (v1.3-dev.4): when
 * a restock's new cost reaches the pool's current sell price, the purchase
 * form surfaces a sell-price editor on the line itself, and an owner edit
 * there becomes one of these. [sellPrice] is canonical SYP and
 * [usdSellPrice] the USD peg — the exact pair ProductEdit's save stores
 * (peg in $ mode, null when the price was entered in lira). Applied via
 * [PurchaseRepository.applySellPriceUpdates] ONLY after the purchase
 * itself has succeeded.
 */
data class PurchaseSellPriceUpdate(
    val productId: Long,
    /** Null = the product's own price pair; non-null = that variant's pair. */
    val variantId: Long?,
    val sellPrice: Double,
    val usdSellPrice: Double?
)

/**
 * Suppliers and purchase invoices — the buying side of the store (DB v6).
 * The deliberate mirror of [SalesRepository]: where a sale takes stock OUT
 * and records what a customer owes the shop, a purchase puts stock IN and
 * records what the shop owes a supplier.
 */
class PurchaseRepository(
    private val db: AppDatabase,
    private val dataChangeBus: DataChangeBus? = null
) {

    /** Every successful mutation pings the auto-backup trigger. */
    private fun changed() = dataChangeBus?.ping()

    private val supplierDao = db.supplierDao()
    private val purchaseDao = db.purchaseDao()
    private val purchaseItemDao = db.purchaseItemDao()
    private val supplierPaymentDao = db.supplierPaymentDao()
    private val inventoryDao = db.inventoryDao()
    private val productDao = db.productDao()
    private val variantDao = db.variantDao()
    private val settingDao = db.settingDao()

    // ---- Suppliers (mirror of the StoreRepository customer section) ----

    fun observeSuppliers(): Flow<List<SupplierEntity>> = supplierDao.observeAll()

    fun searchSuppliers(query: String): Flow<List<SupplierEntity>> =
        supplierDao.searchByName(query.trim())

    fun observeSupplierCount(): Flow<Int> = supplierDao.observeCount()

    suspend fun getSupplier(id: Long): SupplierEntity? = supplierDao.getById(id)

    suspend fun addSupplier(supplier: SupplierEntity): Long {
        val id = supplierDao.insert(supplier)
        changed()
        return id
    }

    suspend fun updateSupplier(supplier: SupplierEntity) {
        supplierDao.update(supplier)
        changed()
    }

    /**
     * Deletes a supplier ONLY when they have no purchase history, no
     * settlement history and no outstanding balance (dev.7 audit, extended
     * DB v11) — the mirror of the customer guard: a supplier with invoices
     * or settlements IS a balance, and deleting the row would erase a real
     * payable (or a real advance) from every aggregate.
     */
    suspend fun deleteSupplier(supplier: SupplierEntity) {
        db.withTransaction {
            val purchases = purchaseDao.getBySupplier(supplier.id)
            val payments = supplierPaymentDao.getBySupplier(supplier.id)
            val balance = buildSupplierLedger(purchases, payments).rawBalance
            if (purchases.isNotEmpty() || payments.isNotEmpty() ||
                kotlin.math.abs(balance) > 0.001
            ) {
                throw IllegalStateException("لا يمكن حذف مورّد له فواتير أو رصيد")
            }
            supplierDao.delete(supplier)
        }
        changed()
    }

    // ---- Purchases ----

    fun observePurchases(): Flow<List<PurchaseInvoiceEntity>> = purchaseDao.observeAll()

    fun observePurchasesBySupplier(supplierId: Long): Flow<List<PurchaseInvoiceEntity>> =
        purchaseDao.observeBySupplier(supplierId)

    // ---- Supplier settlements + shared ledger (DB v11) — the mirror of
    // the SalesRepository customer-ledger section: every surface reads
    // supplier balances from here, never from the stored remaining. ----

    fun observeSupplierPayments(supplierId: Long): Flow<List<SupplierPaymentEntity>> =
        supplierPaymentDao.observeBySupplier(supplierId)

    /** Live ledger for one supplier, rebuilt from their purchases/settlements. */
    fun observeSupplierLedger(supplierId: Long): Flow<SupplierLedger> = combine(
        purchaseDao.observeBySupplier(supplierId),
        supplierPaymentDao.observeBySupplier(supplierId)
    ) { purchases, payments -> buildSupplierLedger(purchases, payments) }

    /** One-shot ledger for one supplier (detail loads, exports). */
    suspend fun loadSupplierLedger(supplierId: Long): SupplierLedger = buildSupplierLedger(
        purchaseDao.getBySupplier(supplierId),
        supplierPaymentDao.getBySupplier(supplierId)
    )

    /**
     * Records a post-purchase settlement to a supplier — the exact mirror
     * of [SalesRepository.recordPayment]: supplier-level money (never tied
     * to one invoice; the ledger allocates it FIFO for display).
     */
    suspend fun recordSupplierPayment(supplierId: Long, amount: Double) {
        require(amount > 0.0) { "المبلغ يجب أن يكون أكبر من صفر" }
        val supplier = supplierDao.getById(supplierId)
            ?: throw IllegalStateException("المورّد غير موجود")
        supplierPaymentDao.insert(
            SupplierPaymentEntity(
                supplierId = supplier.id, amount = amount, note = "تسديد دفعة"
            )
        )
        changed()
    }

    /**
     * Every supplier's SIGNED ledger balance (name-ordered, like the old
     * SQL aggregate it replaces): positive = the shop owes the supplier,
     * negative = an advance the supplier owes the shop. Consumers split
     * it into payables vs credits, exactly like customer balances.
     */
    fun observeSupplierBalances(): Flow<List<SupplierBalanceRow>> = combine(
        supplierDao.observeAll(),
        purchaseDao.observeAll(),
        supplierPaymentDao.observeAll()
    ) { suppliers, purchases, payments ->
        val paymentsBySupplier = payments.groupBy { it.supplierId }
        suppliers.map { supplier ->
            val ledger = buildSupplierLedger(
                purchases.filter { it.supplierId == supplier.id },
                paymentsBySupplier[supplier.id].orEmpty()
            )
            SupplierBalanceRow(supplier.id, supplier.name, ledger.rawBalance)
        }
    }

    /**
     * Truthful display remaining for EVERY purchase invoice (see
     * [computePurchaseRemainingMap]) — the mirror of
     * SalesRepository.observeInvoiceRemaining for whole-register surfaces.
     */
    fun observePurchaseRemaining(): Flow<Map<Long, Double>> = combine(
        purchaseDao.observeAll(),
        supplierPaymentDao.observeAll()
    ) { purchases, payments -> computePurchaseRemainingMap(purchases, payments) }

    fun observePurchasePeriodFigures(from: Long, to: Long): Flow<PurchasePeriodFigures> =
        purchaseDao.observePeriodFigures(from, to)

    suspend fun purchaseWithItems(purchaseId: Long): PurchaseWithItems? {
        val purchase = purchaseDao.getById(purchaseId) ?: return null
        return PurchaseWithItems(purchase, purchaseItemDao.getByInvoice(purchaseId))
    }

    /**
     * Atomic purchase, all inside ONE Room transaction — the exact inverse of
     * [SalesRepository.checkout]:
     *  (a) resolves the supplier: an existing [supplierId] is verified, a NEW
     *      supplier (null id + non-blank name) is inserted first, inside the
     *      same transaction; a blank name stays an unregistered purchase.
     *  (b) writes the purchase invoice (serial PUR-0001…) with supplier
     *      name/phone snapshots and its items (unit-cost snapshots).
     *  (c) INCREASES stock per pool: variant lines into their variant row,
     *      plain lines into the product's inventory row (created when the
     *      product has none yet).
     *  (d) updates each bought product's purchasePrice to the line's unit
     *      cost — the owner's model: last purchase price wins. A variant
     *      line updates the VARIANT's purchasePrice instead, mirroring how
     *      variant prices override the product's everywhere else.
     * Paid follows the checkout rules: FULL pays the whole total, PARTIAL
     * clamps [paid] into [0, total], CREDIT pays nothing; remaining is what
     * the shop still owes the supplier. Returns the new purchase invoice id.
     *
     * Dual currency (v1.2-dev.3): when [currency] is [Currencies.USD], each
     * line's [PurchaseLine.unitCost] arrives ENTERED IN USD and is stored
     * as SYP (× the captured [rateBuyOld]) — the product's last-cost price,
     * the line totals and the invoice total all derive from the converted
     * SYP costs, exactly like a lira purchase. [paid] stays SYP-canonical
     * (the future purchase UI converts at the captured buy rate before
     * calling, the same contract as the sales POS). The invoice freezes
     * [currency], both captured rates, and [totalCurrency] — its total in
     * USD, derived as the converted SYP total ÷ buy rate (equivalently,
     * the sum of the USD-entered line costs, cents-rounded).
     */
    suspend fun createPurchase(
        supplierId: Long?,
        supplierName: String,
        supplierPhone: String,
        lines: List<PurchaseLine>,
        paid: Double,
        paymentMode: String,
        currency: String = Currencies.SYP,
        rateBuyOld: Double? = null,
        rateSellOld: Double? = null
    ): Long {
        require(lines.isNotEmpty()) { "فاتورة الشراء فارغة" }
        lines.forEach { line ->
            require(line.quantity > 0.0) { "كمية غير صالحة للمنتج: ${line.displayName}" }
            require(line.unitCost >= 0.0) { "سعر شراء غير صالح للمنتج: ${line.displayName}" }
            val spec = line.newProduct
            if (spec != null) {
                // Inline NEW product (dev.5): same discipline as the product
                // form — a name, a known unit, a non-negative sell price.
                require(spec.name.isNotBlank()) { "اسم المنتج الجديد مطلوب" }
                require(spec.unit in Units.ALL) { "وحدة غير صالحة للمنتج الجديد: ${spec.name}" }
                require(spec.sellPrice >= 0.0) { "سعر بيع غير صالح للمنتج الجديد: ${spec.name}" }
                require(spec.purchasePrice >= 0.0) { "سعر شراء غير صالح للمنتج الجديد: ${spec.name}" }
                require(spec.sellUsdPrice == null || spec.sellUsdPrice >= 0.0) {
                    "سعر بيع بالدولار غير صالح للمنتج الجديد: ${spec.name}"
                }
                require(spec.purchaseUsdPrice == null || spec.purchaseUsdPrice >= 0.0) {
                    "سعر شراء بالدولار غير صالح للمنتج الجديد: ${spec.name}"
                }
                require(line.variantId == null) { "المنتج الجديد لا يمكن أن يكون متغيرًا" }
            } else {
                require(line.productId > 0) { "منتج غير معروف في فاتورة الشراء" }
            }
        }
        // USD entry → SYP storage: convert the unit costs ONCE, here, so
        // every figure below (stock-in price updates, totals, balances)
        // is computed from the same converted lines.
        val effectiveLines: List<PurchaseLine>
        val totalCurrency: Double?
        if (currency == Currencies.USD) {
            val buyRate = rateBuyOld
                ?: throw IllegalArgumentException("شراء بالدولار يتطلب سعر صرف شراء ملتقطًا")
            require(buyRate > 0.0) { "شراء بالدولار يتطلب سعر صرف شراء ملتقطًا" }
            effectiveLines = lines.map { line ->
                // DB v10: the converted copy ALSO carries the pre-conversion
                // USD cost — it is the buy peg this purchase sets.
                line.copy(unitCost = line.unitCost * buyRate, unitCostUsd = line.unitCost)
            }
            totalCurrency = com.louay.storepos.util.Currency.roundUsd(
                effectiveLines.sumOf { it.lineTotal } / buyRate
            )
        } else {
            effectiveLines = lines
            totalCurrency = null
        }
        return db.withTransaction {
            // (a) supplier resolution + snapshots
            var resolvedSupplierId = supplierId
            var snapshotName = supplierName.trim()
            var snapshotPhone = supplierPhone.trim()
            if (resolvedSupplierId != null) {
                val supplier = supplierDao.getById(resolvedSupplierId)
                    ?: throw IllegalStateException("المورّد غير موجود")
                if (snapshotName.isBlank()) snapshotName = supplier.name
                if (snapshotPhone.isBlank()) snapshotPhone = supplier.phone
            } else if (snapshotName.isNotBlank()) {
                // M5: an inline-typed supplier that already exists (same
                // normalized name + phone) is REUSED — re-typing the same
                // supplier on every purchase used to mint duplicate rows
                // and split his balance across them.
                val existing = supplierDao.getAllOnce().firstOrNull {
                    it.name.trim() == snapshotName &&
                        LicenseCore.normalizePhone(it.phone) ==
                        LicenseCore.normalizePhone(snapshotPhone)
                }
                resolvedSupplierId = existing?.id ?: supplierDao.insert(
                    SupplierEntity(name = snapshotName, phone = snapshotPhone)
                )
            }
            if (snapshotName.isBlank()) snapshotName = NO_SUPPLIER_NAME

            // (a2) Inline NEW products (dev.5): create each distinct spec
            // ONCE inside this same transaction — the exact mirror of
            // StoreRepository.addProduct (product row + its inventory row
            // at 0) — then point the line at the new id so the stock-in
            // below treats it like any restock. The product's purchasePrice
            // starts at the line's (converted) cost; the stock-in step
            // re-affirms it as the last-cost price.
            val resolvedLines = ArrayList<PurchaseLine>(effectiveLines.size)
            val newProductIds = mutableMapOf<NewProductSpec, Long>()
            for (line in effectiveLines) {
                val spec = line.newProduct
                if (spec == null) {
                    resolvedLines += line
                    continue
                }
                val createdId = newProductIds[spec] ?: run {
                    val newId = productDao.insert(
                        ProductEntity(
                            name = spec.name.trim(),
                            unit = spec.unit,
                            purchasePrice = line.unitCost,
                            sellPrice = spec.sellPrice,
                            barcode = spec.barcode?.trim()?.ifBlank { null },
                            categoryId = spec.categoryId,
                            // DB v10: born pegged on BOTH sides — the sell
                            // peg from the dialog; the buy peg from this
                            // line's USD-entered cost, falling back to the
                            // dialog's own dollar purchase entry (v1.3) so
                            // a $ cost typed there pegs the product even
                            // when the invoice itself is lira-entered.
                            usdSellPrice = spec.sellUsdPrice,
                            usdBuyPrice = line.unitCostUsd ?: spec.purchaseUsdPrice
                        )
                    )
                    inventoryDao.upsert(InventoryEntity(productId = newId, quantity = 0.0))
                    newProductIds[spec] = newId
                    newId
                }
                resolvedLines += line.copy(productId = createdId, productName = spec.name.trim())
            }

            val total = resolvedLines.sumOf { it.lineTotal }
            val paidAmount = when (paymentMode) {
                PaymentModes.FULL -> total
                PaymentModes.PARTIAL -> paid.coerceIn(0.0, total)
                else -> 0.0 // CREDIT
            }
            val remaining = (total - paidAmount).coerceAtLeast(0.0)
            val now = System.currentTimeMillis()
            val serial = nextPurchaseSerialLocked()

            // (b) purchase invoice + items
            val purchaseId = purchaseDao.insert(
                PurchaseInvoiceEntity(
                    serial = serial,
                    supplierId = resolvedSupplierId,
                    supplierName = snapshotName,
                    supplierPhone = snapshotPhone,
                    total = total,
                    paid = paidAmount,
                    remaining = remaining,
                    paymentMode = paymentMode,
                    createdAt = now,
                    // v1.2-dev.3: the frozen currency snapshot (SYP
                    // defaults for a lira purchase).
                    currency = currency,
                    rateSellOld = rateSellOld,
                    rateBuyOld = rateBuyOld,
                    totalCurrency = totalCurrency
                )
            )
            purchaseItemDao.insertAll(
                resolvedLines.map { line ->
                    PurchaseItemEntity(
                        invoiceId = purchaseId,
                        productId = line.productId,
                        productName = line.productName,
                        unit = line.unit,
                        quantity = line.quantity,
                        unitCost = line.unitCost,
                        lineTotal = line.lineTotal,
                        variantId = line.variantId,
                        variantName = line.variantName
                    )
                }
            )

            // (c)+(d) stock-in + last-cost price update, once per pool: two
            // lines on the same pool sum their quantities, and the LAST
            // line's cost is the one that wins. DB v10: a USD-entered
            // winning line ALSO moves the pool's buy peg to its USD cost;
            // an SYP-entered winner leaves any existing peg untouched.
            val qtyByKey = resolvedLines.groupBy { it.stockKey }
                .mapValues { entry -> entry.value.sumOf { it.quantity } }
            val winByKey = resolvedLines.groupBy { it.stockKey }
                .mapValues { entry -> entry.value.last() }
            for ((key, qty) in qtyByKey) {
                val win = winByKey.getValue(key)
                val cost = win.unitCost
                val variantId = key.variantId
                if (variantId != null) {
                    val variant = variantDao.getById(variantId)
                        ?: throw IllegalStateException("المتغير غير موجود")
                    variantDao.update(
                        variant.copy(
                            quantity = variant.quantity + qty,
                            purchasePrice = cost,
                            usdBuyPrice = win.unitCostUsd ?: variant.usdBuyPrice
                        )
                    )
                } else {
                    val product = productDao.getById(key.productId)
                        ?: throw IllegalStateException("المنتج غير موجود")
                    val current = inventoryDao.getQuantity(key.productId)
                    if (current == null) {
                        inventoryDao.upsert(InventoryEntity(key.productId, qty))
                    } else {
                        inventoryDao.setQuantity(key.productId, current + qty)
                    }
                    productDao.update(
                        product.copy(
                            purchasePrice = cost,
                            usdBuyPrice = win.unitCostUsd ?: product.usdBuyPrice
                        )
                    )
                }
            }
            purchaseId
        }.also { changed() }
    }

    /**
     * Applies the purchase form's sell-price corrections (v1.3-dev.4) —
     * the sell-side twin of [createPurchase]'s last-cost rule, called by
     * the form ONLY after the purchase succeeded. Each update rewrites
     * exactly one pool's (sellPrice, usdSellPrice) pair — the variant's
     * row for a variant pool, the product's row otherwise — the same
     * copy-and-update writes ProductEdit's save performs through
     * StoreRepository.updateProductWithVariants, minus the variant-set
     * reconciliation (a purchase never adds or removes variants). A pool
     * that vanished in the meantime is skipped, never an error.
     */
    suspend fun applySellPriceUpdates(updates: List<PurchaseSellPriceUpdate>) {
        if (updates.isEmpty()) return
        db.withTransaction {
            for (update in updates) {
                val variantId = update.variantId
                if (variantId != null) {
                    val variant = variantDao.getById(variantId) ?: continue
                    variantDao.update(
                        variant.copy(
                            sellPrice = update.sellPrice,
                            usdSellPrice = update.usdSellPrice
                        )
                    )
                } else {
                    val product = productDao.getById(update.productId) ?: continue
                    productDao.update(
                        product.copy(
                            sellPrice = update.sellPrice,
                            usdSellPrice = update.usdSellPrice
                        )
                    )
                }
            }
        }
        changed()
    }

    /** Must only be called inside a transaction: reads and bumps the purchase counter in `settings`. */
    private suspend fun nextPurchaseSerialLocked(): String {
        val current = settingDao.getValue(KEY_PURCHASE_COUNTER)?.toIntOrNull() ?: 0
        val next = current + 1
        settingDao.put(SettingEntity(KEY_PURCHASE_COUNTER, next.toString()))
        return String.format(Locale.US, "PUR-%04d", next)
    }

    companion object {
        private const val KEY_PURCHASE_COUNTER = "purchase_counter"
        const val NO_SUPPLIER_NAME = "بدون مورّد"
    }
}
