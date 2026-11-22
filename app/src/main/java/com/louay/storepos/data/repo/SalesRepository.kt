package com.louay.storepos.data.repo

import androidx.room.withTransaction
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.Currencies
import com.louay.storepos.data.local.CustomerBalanceRow
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.DayRevenueRow
import com.louay.storepos.data.local.DebtEntity
import com.louay.storepos.data.local.DebtorRow
import com.louay.storepos.data.local.HeldSaleEntity
import com.louay.storepos.data.local.InventoryEntity
import com.louay.storepos.data.local.InvoiceEntity
import com.louay.storepos.data.local.InvoiceItemEntity
import com.louay.storepos.data.local.InvoiceWithItems
import com.louay.storepos.data.local.PaymentEntity
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.PeriodFigures
import com.louay.storepos.data.local.ReturnEntity
import com.louay.storepos.data.local.SettingEntity
import com.louay.storepos.data.local.TopProductRow
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DataChangeBus
import com.louay.storepos.util.HeldSaleLine
import com.louay.storepos.util.HeldSaleLines
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/** One cart line at checkout time (product snapshot + chosen quantity). */
data class CartLine(
    val productId: Long,
    val productName: String,
    val unit: String,
    val unitPrice: Double,
    val quantity: Double,
    /** Variant identity (v1.6): lines merge by (productId, variantId), never by product alone. */
    val variantId: Long? = null,
    val variantName: String? = null
) {
    val lineTotal: Double get() = unitPrice * quantity

    /** Display name: «product — variant» when a variant was sold. */
    val displayName: String
        get() = if (variantName.isNullOrBlank()) productName else "$productName — $variantName"

    /** The stock-pool identity of this line. */
    val stockKey: StockLineKey get() = StockLineKey(productId, variantId)
}

/**
 * Identity of one stock pool line: a product, optionally narrowed to one of its
 * variants (v1.6). Cart merging, checkout stock checks and refund accounting all
 * key on this — the same product in two variants is two different pools.
 */
data class StockLineKey(val productId: Long, val variantId: Long?)

class InsufficientStockException(val productName: String) :
    Exception("الكمية غير كافية للمنتج: $productName")

/**
 * One refunded line, decoded from [ReturnEntity.itemsJson]
 * ({productId, name, qty, price} + v1.6's variantId/variantName).
 * [name] is the composed display snapshot («product — variant»).
 */
data class ReturnLine(
    val productId: Long,
    val name: String,
    val qty: Double,
    val price: Double,
    val variantId: Long? = null,
    val variantName: String? = null
) {
    val lineTotal: Double get() = qty * price
    val stockKey: StockLineKey get() = StockLineKey(productId, variantId)
}

/** Decodes a returns row's item snapshots; a corrupt payload degrades to no lines. */
fun parseReturnItems(itemsJson: String): List<ReturnLine> = runCatching {
    val array = JSONArray(itemsJson)
    (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        ReturnLine(
            productId = o.getLong("productId"),
            name = o.optString("name", ""),
            qty = o.getDouble("qty"),
            price = o.getDouble("price"),
            // Pre-1.6 payloads have no variant keys — they decode as variant-less.
            variantId = if (o.has("variantId") && !o.isNull("variantId")) o.getLong("variantId") else null,
            variantName = if (o.has("variantName") && !o.isNull("variantName")) {
                o.getString("variantName")
            } else null
        )
    }
}.getOrDefault(emptyList())

/**
 * The refund split ([ReturnSplit] / [computeReturnSplit]) lives in
 * CustomerLedger.kt since v1.8.1: it is computed against the customer's
 * shared-model balance, not against one invoice's linked payments — debt
 * payments are customer-level money, so an invoice-local split understated
 * the excess a return owes back to the customer.
 */

/**
 * Total returned quantity per stock pool (product + variant) across a set of
 * refund rows — two variants of one product never share a returned total (v1.6).
 */
fun returnedQuantities(returns: List<ReturnEntity>): Map<StockLineKey, Double> {
    val map = HashMap<StockLineKey, Double>()
    returns.forEach { ret ->
        parseReturnItems(ret.itemsJson).forEach { line ->
            map[line.stockKey] = (map[line.stockKey] ?: 0.0) + line.qty
        }
    }
    return map
}

/** Invoices, payments and debts — the money side of the store. */
class SalesRepository(
    private val db: AppDatabase,
    private val dataChangeBus: DataChangeBus? = null
) {

    /** v1.10: every successful mutation pings the auto-backup trigger. */
    private fun changed() = dataChangeBus?.ping()

    private val invoiceDao = db.invoiceDao()
    private val itemDao = db.invoiceItemDao()
    private val paymentDao = db.paymentDao()
    private val debtDao = db.debtDao()
    private val inventoryDao = db.inventoryDao()
    private val settingDao = db.settingDao()
    private val returnDao = db.returnDao()
    private val productDao = db.productDao()
    private val variantDao = db.variantDao()
    private val heldSaleDao = db.heldSaleDao()

    fun observeInvoices(): Flow<List<InvoiceEntity>> = invoiceDao.observeAll()

    fun observeInvoicesByCustomer(customerId: Long): Flow<List<InvoiceEntity>> =
        invoiceDao.observeByCustomer(customerId)

    fun observePaymentsByCustomer(customerId: Long): Flow<List<PaymentEntity>> =
        paymentDao.observeByCustomer(customerId)

    fun observeInvoiceCountByCustomer(customerId: Long): Flow<Int> =
        invoiceDao.observeCountByCustomer(customerId)

    // ---- Shared customer ledger (v1.8.1) — the ONE balance model, see
    // CustomerLedger.kt. Every surface reads balances from here (or from the
    // matching SQL in PaymentDao.observeCustomerBalances).

    /** Live ledger for one customer, rebuilt from their invoices/payments/returns. */
    fun observeCustomerLedger(customerId: Long): Flow<CustomerLedger> = combine(
        invoiceDao.observeByCustomer(customerId),
        paymentDao.observeByCustomer(customerId),
        returnDao.observeByCustomer(customerId)
    ) { invoices, payments, returns -> buildCustomerLedger(invoices, payments, returns) }

    /** One-shot ledger for one customer (return flow, detail loads). */
    suspend fun loadCustomerLedger(customerId: Long): CustomerLedger = buildCustomerLedger(
        invoiceDao.getByCustomer(customerId),
        paymentDao.getByCustomer(customerId),
        returnDao.getByCustomer(customerId)
    )

    /** Every customer's signed balance (SQL aggregate — Dashboard debts/credits). */
    fun observeCustomerBalances(): Flow<List<CustomerBalanceRow>> =
        paymentDao.observeCustomerBalances()

    /** Truthful remaining per invoice id across ALL invoices (sales register). */
    fun observeInvoiceRemaining(): Flow<Map<Long, Double>> = combine(
        invoiceDao.observeAll(),
        paymentDao.observeAll(),
        returnDao.observeAll()
    ) { invoices, payments, returns -> computeInvoiceRemainingMap(invoices, payments, returns) }

    // Dashboard economic study (v1.8) — SQL aggregates, see the DAOs, with
    // the profit term completed here (dev.7 audit): the DAO's SQL computes
    // the items margin only; [observePeriodProfit] is the ONE profit
    // definition (snapshot costs + returns valued at their original lines)
    // and its value always replaces the SQL term before any consumer reads
    // the figures.
    fun observePeriodFigures(from: Long, to: Long): Flow<PeriodFigures> = combine(
        invoiceDao.observePeriodFigures(from, to),
        observePeriodProfit(from, to)
    ) { figures, profit -> figures.copy(estimatedProfit = profit) }

    /**
     * Period profit (DB v9, dev.7 audit) — the single formula every profit
     * consumer reads:
     *   Σ_items(lineTotal − qty × unitCost snapshot)
     *   − Σ_returnItems(qty × (originalLine.unitPrice − originalLine.unitCost))
     * over the period (sales by invoice date, refunds by return date). The
     * cost is the snapshot frozen at sale time, so editing a product's
     * purchase price today never rewrites yesterday's profit — the pre-v9
     * formula valued history at CURRENT prices. A return line whose
     * original invoice line no longer exists falls back to its JSON price
     * with cost 0 (full margin handed back).
     */
    fun observePeriodProfit(from: Long, to: Long): Flow<Double> = combine(
        itemDao.observeByPeriod(from, to),
        returnDao.observeByPeriod(from, to),
        itemDao.observeAll()
    ) { periodItems, periodReturns, allItems ->
        var profit = periodItems.sumOf { it.lineTotal - it.quantity * it.unitCost }
        val originalsByInvoice = allItems.groupBy { it.invoiceId }
            .mapValues { entry -> entry.value.groupBy { StockLineKey(it.productId, it.variantId) } }
        for (ret in periodReturns) {
            val originals = originalsByInvoice[ret.invoiceId].orEmpty()
            for (line in parseReturnItems(ret.itemsJson)) {
                val original = originals[line.stockKey]?.firstOrNull()
                val unitPrice = original?.unitPrice ?: line.price
                val unitCost = original?.unitCost ?: 0.0
                profit -= line.qty * (unitPrice - unitCost)
            }
        }
        profit
    }

    fun observeDailyRevenue(from: Long, to: Long): Flow<List<DayRevenueRow>> =
        invoiceDao.observeDailyRevenue(from, to)

    fun observeTopProducts(from: Long, to: Long): Flow<List<TopProductRow>> =
        itemDao.observeTopProducts(from, to)

    /** Units sold per product id in [from, to) — the POS most-sold ordering (1.5.1). */
    fun observeSoldQtyByProduct(from: Long, to: Long): Flow<Map<Long, Double>> =
        db.invoiceItemDao().observeSoldQtyByProduct(from, to)
            .map { rows -> rows.associate { it.productId to it.soldQty } }

    /**
     * Biggest debtors (v1.8.1): the positive side of the shared balances —
     * a customer in credit (negative balance) can never appear here, and the
     * figures now deduct returns and refunded cash like every other surface.
     */
    fun observeTopDebtors(): Flow<List<DebtorRow>> =
        observeCustomerBalances().map { balances ->
            balances.filter { it.balance > 0.01 }
                .sortedByDescending { it.balance }
                .take(5)
                .map { DebtorRow(it.customerId, it.name, it.balance) }
        }

    suspend fun loadInvoice(invoiceId: Long): InvoiceWithItems? {
        val invoice = invoiceDao.getById(invoiceId) ?: return null
        return InvoiceWithItems(invoice, itemDao.getByInvoice(invoiceId))
    }

    // ---- Held sales (v1.11): parked carts. Deliberately NOT sales — a
    // hold writes ONLY a held_sales row: no stock movement, no invoice,
    // no payment, no debt; the Dashboard aggregates read invoices /
    // payments / returns only, so a parked cart is invisible to them.
    // Resuming loads the lines back into the POS cart (the record is then
    // consumed by the POS) and checkout remains the one and only place a
    // real sale — with stock validation — happens.

    fun observeHeldSales(): Flow<List<HeldSaleEntity>> = heldSaleDao.observeAll()

    /**
     * Parks the current cart. [totalAtHold] is computed from the cart's
     * live line prices at this moment and stored as information only —
     * resume re-reads prices live (see HeldSaleLine).
     */
    suspend fun holdSale(label: String, customerId: Long?, lines: List<CartLine>): Long {
        val held = HeldSaleEntity(
            label = label.trim(),
            customerId = customerId,
            linesJson = HeldSaleLines.encode(
                lines.map { line ->
                    HeldSaleLine(
                        productId = line.productId,
                        variantId = line.variantId,
                        qty = line.quantity,
                        productName = line.productName,
                        variantName = line.variantName
                    )
                }
            ),
            totalAtHold = lines.sumOf { it.lineTotal }
        )
        val id = heldSaleDao.insert(held)
        changed()
        return id
    }

    suspend fun getHeldSale(id: Long): HeldSaleEntity? = heldSaleDao.getById(id)

    /** Deletes a parked sale (explicit discard, or consumption on resume). */
    suspend fun deleteHeldSale(held: HeldSaleEntity) {
        heldSaleDao.delete(held)
        changed()
    }

    fun observeReturnsByInvoice(invoiceId: Long): Flow<List<ReturnEntity>> =
        returnDao.observeByInvoice(invoiceId)

    fun observeReturnsByCustomer(customerId: Long): Flow<List<ReturnEntity>> =
        returnDao.observeByCustomer(customerId)

    suspend fun loadReturns(invoiceId: Long): List<ReturnEntity> =
        returnDao.getByInvoice(invoiceId)

    /** The customer's signed balance BEFORE any new return — the refund split's input. */
    suspend fun customerBalanceBefore(customerId: Long): Double =
        loadCustomerLedger(customerId).balance

    /**
     * Atomic refund against an existing invoice, all inside ONE Room transaction:
     *  (a) inserts the returns row (item snapshots as org.json) WITH the split's
     *      cash half persisted on it ([ReturnEntity.cashRefunded]),
     *  (b) restores stock for every returned line whose product still exists,
     *  (c) for a registered customer, posts the refund to the payments ledger as
     *      a lump «مرتجع» credit note — a HISTORY entry: since v1.8.1 the shared
     *      balance (CustomerLedger.kt) never counts it as cash; balances derive
     *      from the returns table and the cash-only payments instead.
     *
     * The split (see [computeReturnSplit]) is computed against the customer's
     * signed balance BEFORE this return: A extinguishes debt still owed, B is
     * the excess. [settleExcessAsCash] is the cashier's explicit choice in the
     * return flow (only meaningful when B > 0): true → B is handed back now
     * and persisted as cashRefunded = B; false → B stays as customer credit
     * (cashRefunded = 0, the balance carries −B). The owner's rule is asserted
     * before anything is written: cash handed back never exceeds the net cash
     * the shop actually holds from this customer.
     * Quantities are re-validated inside the transaction against sold − already
     * returned, so two partial returns can never over-return a line.
     * Returns the new returns-row id.
     *
     * Currency note (v1.2-dev.3): returns stay SYP-canonical even against
     * a USD-issued invoice — refund values derive from the invoice's own
     * SYP line snapshots and settle through the SYP ledger, with NO FX
     * re-conversion at return time (the captured invoice rate is a display
     * snapshot, never a re-pricing source).
     */
    suspend fun processReturn(
        invoiceId: Long,
        quantities: Map<StockLineKey, Double>,
        settleExcessAsCash: Boolean = true
    ): Long {
        return db.withTransaction {
            val invoice = invoiceDao.getById(invoiceId)
                ?: throw IllegalStateException("الفاتورة غير موجودة")
            val items = itemDao.getByInvoice(invoiceId)
            // Sold / snapshotted per stock pool (product + variant): a variant line
            // and its sibling variant are separate refundable pools (v1.6).
            val soldByKey = items.groupBy { StockLineKey(it.productId, it.variantId) }
                .mapValues { entry -> entry.value.sumOf { it.quantity } }
            val snapshotByKey = items.associateBy { StockLineKey(it.productId, it.variantId) }
            val priorReturnRows = returnDao.getByInvoice(invoiceId)
            val alreadyReturned = returnedQuantities(priorReturnRows)

            val lines = ArrayList<ReturnLine>()
            for ((key, qty) in quantities) {
                if (qty <= EPSILON) continue
                val snapshot = snapshotByKey[key]
                    ?: throw IllegalStateException("بند غير موجود في الفاتورة")
                val remaining = (soldByKey[key] ?: 0.0) -
                    (alreadyReturned[key] ?: 0.0)
                if (qty > remaining + EPSILON) {
                    throw IllegalStateException(
                        "الكمية المرجعة أكبر من القابلة للإرجاع للمنتج: ${snapshot.displayName}"
                    )
                }
                lines += ReturnLine(
                    productId = key.productId,
                    name = snapshot.displayName,
                    qty = qty,
                    price = snapshot.unitPrice,
                    variantId = key.variantId,
                    variantName = snapshot.variantName
                )
            }
            require(lines.isNotEmpty()) { "اختر منتجًا واحدًا على الأقل للإرجاع" }

            // DB v9 (dev.7 audit): the refund total is the EXACT
            // Σ qty × snapshot unitPrice — no per-event whole-pound rounding
            // (0.5-unit returns used to over-refund on every event).
            val total = lines.sumOf { it.lineTotal }
            require(total > 0.0) { "مبلغ المرتجع صفر" }
            val now = System.currentTimeMillis()

            // The split, against the customer's shared-model balance BEFORE
            // this return is written (the ledger load below reads only rows
            // that already exist, inside this same transaction). The cashier's
            // settlement choice decides what persists as cashRefunded.
            val customerId = invoice.customerId
            val cashRefunded: Double = if (customerId != null) {
                val ledgerBefore = loadCustomerLedger(customerId)
                val split = computeReturnSplit(ledgerBefore.balance, total)
                if (settleExcessAsCash) {
                    // Owner's rule, made executable: cash handed back may
                    // never exceed the net cash the shop actually holds from
                    // this customer (cash paid minus cash already refunded).
                    val netCashHeld = maxOf(0.0, ledgerBefore.cashPaid - ledgerBefore.cashRefunded)
                    if (split.cashBack > netCashHeld + 0.001) {
                        throw IllegalStateException(
                            "قيمة المرتجع النقدية (${split.cashBack}) تتجاوز صافي ما دفعه الزبون فعليًا ($netCashHeld)"
                        )
                    }
                    split.cashBack
                } else {
                    // Kept as customer credit: nothing is handed back, and the
                    // shared balance carries the −B credit on its own.
                    0.0
                }
            } else {
                // Walk-in sale: no account exists to hold a credit — the whole
                // refund is physically handed back at the till.
                total
            }

            // (a) the returns row, with invoice-line snapshots
            val itemsJson = JSONArray().apply {
                lines.forEach { line ->
                    put(JSONObject().apply {
                        put("productId", line.productId)
                        put("name", line.name)
                        put("qty", line.qty)
                        put("price", line.price)
                        put("variantId", line.variantId ?: JSONObject.NULL)
                        put("variantName", line.variantName ?: JSONObject.NULL)
                    })
                }
            }.toString()
            val returnId = returnDao.insert(
                ReturnEntity(
                    invoiceId = invoiceId,
                    customerId = invoice.customerId,
                    total = total,
                    itemsJson = itemsJson,
                    createdAt = now,
                    cashRefunded = cashRefunded
                )
            )

            // (b) restore stock to the SAME pool the sale drew from: variant lines
            // go back to their variant row, plain lines to the product's inventory.
            // A variant (or product) deleted since the sale skips the stock restore
            // — its pool is gone and must not be resurrected — while the returns
            // row and the ledger credit above still stand.
            for (line in lines) {
                val variantId = line.variantId
                if (variantId != null) {
                    val variant = variantDao.getById(variantId)
                    if (variant != null) {
                        variantDao.setQuantity(variantId, variant.quantity + line.qty)
                    }
                } else if (productDao.getById(line.productId) != null) {
                    val current = inventoryDao.getQuantity(line.productId)
                    if (current == null) {
                        inventoryDao.upsert(InventoryEntity(line.productId, line.qty))
                    } else {
                        inventoryDao.setQuantity(line.productId, current + line.qty)
                    }
                }
            }

            // (c) lump credit note in the payments ledger for registered
            // customers (walk-ins: none). KEPT as a history entry — the
            // customer's file shows the return happened here — but since
            // v1.8.1 no balance anywhere sums it as cash (see
            // RETURN_CREDIT_NOTE_PREFIX); the money truth lives in the
            // returns row above (total + cashRefunded).
            if (customerId != null) {
                paymentDao.insert(
                    PaymentEntity(
                        customerId = customerId,
                        invoiceId = invoiceId,
                        amount = total,
                        createdAt = now,
                        note = "مرتجع — فاتورة #${invoice.serial}"
                    )
                )
            }
            returnId
        }.also { changed() }
    }

    /**
     * Atomic checkout, all inside ONE Room transaction:
     * verifies stock, decrements inventory, writes the invoice (serial INV-0001…),
     * its items, the payment (when any money was paid) and the debt record (when a remainder exists).
     * Walk-in customers (customer == null) must pay in full — enforced by the UI.
     * Returns the new invoice id.
     *
     * Dual currency (v1.2-dev.3): [paidInput] is ALWAYS SYP — the POS
     * converts a USD-typed payment at the captured rate before calling.
     * When [currency] is [Currencies.USD], the caller must also pass the
     * captured [rateSellOld]/[rateBuyOld] snapshot and [totalCurrency]
     * (the cart total in USD, cents-rounded); they are frozen onto the
     * invoice and never re-derived. total/paid/remaining, the payment row
     * and the debt row stay SYP-canonical exactly as for a lira sale, so
     * the shared customer ledger needs no currency awareness at all.
     *
     * [buyOldRate] (DB v10) is the LIVE quote's buy-old rate — independent
     * of the invoice's own currency — used only to resolve buy-pegged
     * products' unitCost snapshots at this sale's moment; null (or an
     * unpegged product) snapshots the stored SYP purchase price as before.
     */
    suspend fun checkout(
        lines: List<CartLine>,
        customer: CustomerEntity?,
        paymentMode: String,
        paidInput: Double,
        currency: String = Currencies.SYP,
        rateSellOld: Double? = null,
        rateBuyOld: Double? = null,
        totalCurrency: Double? = null,
        buyOldRate: Double? = null
    ): Long {
        if (currency == Currencies.USD) {
            require(rateSellOld != null && rateSellOld > 0.0) {
                "بيع بالدولار يتطلب سعر صرف مبيع ملتقطًا"
            }
            // A zero-total USD sale (a fully free cart) has a legitimately
            // zero dollar total: the figure's PRESENCE is always required,
            // its positivity only while the SYP total is positive.
            val sypTotal = lines.sumOf { it.lineTotal }
            require(totalCurrency != null && (sypTotal <= 0.0 || totalCurrency > 0.0)) {
                "بيع بالدولار يتطلب إجمالي الفاتورة بالدولار"
            }
        }
        require(lines.isNotEmpty()) { "السلة فارغة" }
        return db.withTransaction {
            // 1) verify stock for every stock pool before changing anything.
            // Pools are keyed by (productId, variantId): a variant line draws ONLY
            // from its variant row — the product total looking healthy can never
            // mask an oversold variant (v1.6).
            val requestedByKey = lines.groupBy { it.stockKey }
                .mapValues { entry -> entry.value.sumOf { it.quantity } }
            val nameByKey = lines.associate { it.stockKey to it.displayName }
            val stockSnapshot = HashMap<StockLineKey, Double>()
            for ((key, requested) in requestedByKey) {
                val available = if (key.variantId != null) {
                    variantDao.getById(key.variantId)?.quantity ?: 0.0
                } else {
                    inventoryDao.getQuantity(key.productId) ?: 0.0
                }
                if (requested > available + EPSILON) {
                    throw InsufficientStockException(nameByKey[key] ?: "")
                }
                stockSnapshot[key] = available
            }

            val total = lines.sumOf { it.lineTotal }
            val paid = when (paymentMode) {
                PaymentModes.FULL -> total
                PaymentModes.PARTIAL -> paidInput.coerceIn(0.0, total)
                else -> 0.0 // CREDIT
            }
            val remaining = (total - paid).coerceAtLeast(0.0)
            val now = System.currentTimeMillis()
            val serial = nextSerialLocked()

            // 2) invoice + items
            val invoiceId = invoiceDao.insert(
                InvoiceEntity(
                    serial = serial,
                    customerId = customer?.id,
                    customerName = customer?.name ?: WALK_IN_NAME,
                    customerPhone = customer?.phone ?: "",
                    total = total,
                    paid = paid,
                    remaining = remaining,
                    paymentMode = paymentMode,
                    createdAt = now,
                    // v1.2-dev.3: the frozen currency snapshot (all four
                    // stay at their SYP defaults for a lira sale).
                    currency = currency,
                    rateSellOld = rateSellOld,
                    rateBuyOld = rateBuyOld,
                    totalCurrency = totalCurrency
                )
            )
            itemDao.insertAll(
                lines.map { line ->
                    // DB v9 cost snapshot: the resolved purchase price AT
                    // SALE TIME (the variant's own pair when set, else the
                    // product's) — profit is computed from this forever,
                    // never from whatever the product costs later. DB v10:
                    // the pair resolves through the buy peg at the live
                    // quote's BUY rate ([buyOldRate]); with no peg/rate it
                    // is exactly the stored SYP price, as before.
                    val product = productDao.getById(line.productId)
                    val variant = line.variantId?.let { variantDao.getById(it) }
                    val unitCost = when {
                        product != null ->
                            Currency.effectivePurchasePrice(product, variant, buyOldRate)
                        else -> variant?.purchasePrice ?: 0.0
                    }
                    InvoiceItemEntity(
                        invoiceId = invoiceId,
                        productId = line.productId,
                        productName = line.productName,
                        unit = line.unit,
                        quantity = line.quantity,
                        unitPrice = line.unitPrice,
                        lineTotal = line.lineTotal,
                        unitCost = unitCost,
                        variantId = line.variantId,
                        variantName = line.variantName
                    )
                }
            )

            // 3) decrement each pool exactly once (per key, not per cart line)
            for ((key, requested) in requestedByKey) {
                val remainingQty = (stockSnapshot.getValue(key) - requested).coerceAtLeast(0.0)
                if (key.variantId != null) {
                    variantDao.setQuantity(key.variantId, remainingQty)
                } else {
                    inventoryDao.setQuantity(key.productId, remainingQty)
                }
            }

            // 4) payment + debt ledger for registered customers
            if (customer != null) {
                if (paid > 0.0) {
                    paymentDao.insert(
                        PaymentEntity(
                            customerId = customer.id,
                            invoiceId = invoiceId,
                            amount = paid,
                            createdAt = now,
                            note = "دفعة عند البيع - $serial"
                        )
                    )
                }
                if (remaining > 0.0) {
                    debtDao.insert(
                        DebtEntity(
                            customerId = customer.id,
                            invoiceId = invoiceId,
                            amount = remaining,
                            createdAt = now
                        )
                    )
                }
            }
            invoiceId
        }.also { changed() }
    }

    /** Records a debt-settlement payment ("تسديد دفعة") for a customer. */
    suspend fun recordPayment(customerId: Long, amount: Double) {
        require(amount > 0.0) { "المبلغ يجب أن يكون أكبر من صفر" }
        paymentDao.insert(
            PaymentEntity(customerId = customerId, invoiceId = null, amount = amount, note = "تسديد دفعة")
        )
        changed()
    }

    /**
     * Records a settlement PINNED to ONE sale invoice (Wave C task 2 —
     * the owner's law «كل شي لحال»). Unlike [recordPayment], which writes
     * invoiceId = null (customer-level money that the ledger pools FIFO),
     * this writes invoiceId = [invoiceId], so
     * [buildCustomerLedger] counts it as that invoice's OWN payment and
     * it never migrates to an older invoice — paying this invoice's
     * display remaining zeroes exactly this invoice. The amount is
     * capped at the invoice's live ledger remaining, so a pinned payment
     * can never create an excess that would float into the pool; the
     * invoice must belong to [customerId] (walk-ins, customerId = null,
     * have no ledger row and cannot use this — the UI hides settling
     * for them instead of inventing a row).
     */
    suspend fun recordInvoicePayment(customerId: Long, invoiceId: Long, amount: Double) {
        require(amount > 0.0) { "المبلغ يجب أن يكون أكبر من صفر" }
        val invoice = invoiceDao.getById(invoiceId)
            ?: throw IllegalStateException("الفاتورة غير موجودة")
        require(invoice.customerId == customerId) { "الفاتورة لا تخص هذا الزبون" }
        val remaining = loadCustomerLedger(customerId).remainingFor(invoiceId)
        require(amount <= remaining + 0.001) { "المبلغ أكبر من المتبقي على هذه الفاتورة" }
        paymentDao.insert(
            PaymentEntity(
                customerId = customerId,
                invoiceId = invoiceId,
                amount = amount,
                note = "تسديد دفعة لفاتورة ${invoice.serial}"
            )
        )
        changed()
    }

    /** Must only be called inside a transaction: reads and bumps the invoice counter in `settings`. */
    private suspend fun nextSerialLocked(): String {
        val current = settingDao.getValue(KEY_INVOICE_COUNTER)?.toIntOrNull() ?: 0
        val next = current + 1
        settingDao.put(SettingEntity(KEY_INVOICE_COUNTER, next.toString()))
        return String.format(Locale.US, "INV-%04d", next)
    }

    companion object {
        private const val KEY_INVOICE_COUNTER = "invoice_counter"
        private const val EPSILON = 1e-9
        const val WALK_IN_NAME = "زبون عابر"
    }
}
