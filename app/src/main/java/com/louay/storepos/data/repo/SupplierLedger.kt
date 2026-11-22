package com.louay.storepos.data.repo

import com.louay.storepos.data.local.PurchaseInvoiceEntity
import com.louay.storepos.data.local.SupplierPaymentEntity

/**
 * ============================================================================
 * THE shared supplier-balance model (DB v11) — the deliberate mirror of
 * [CustomerLedger] on the buying side.
 *
 * Before this file existed, a supplier could never be settled after the
 * purchase: the only money record was each purchase invoice's stored
 * (paid / remaining) pair, frozen at purchase time, so the moment the
 * owner actually paid a supplier outside the app, every payable figure
 * (suppliers list, Dashboard, Excel) overstated what he owed — forever,
 * with no in-app way to correct it.
 *
 * The single formula every surface now uses (suppliers list, supplier
 * account, purchase detail, «الفواتير» register, Dashboard, Excel):
 *
 *   الرصيد = Σ فواتير الشراء (الإجمالي − المدفوع عند الشراء) − Σ التسديدات
 *
 * • المدفوع عند الشراء = Σ purchase.paid — the money recorded ON each
 *   invoice at creation (FULL / PARTIAL / CREDIT). The stored per-invoice
 *   `remaining` column stays exactly what it was written as — the
 *   purchase-time record — and is never displayed as live truth anymore.
 * • التسديدات = Σ supplier_payments.amount — post-purchase settlements
 *   recorded through [PurchaseRepository.recordSupplierPayment]. Like
 *   customer debt payments they are SUPPLIER-level money, never linked
 *   to one invoice.
 * • NO CLAMPING: a negative balance is a real state — the shop paid the
 *   supplier more than it owed (advance / رصيد لنا عند المورّد) — and
 *   surfaces display it truthfully instead of clamping it away.
 * ============================================================================
 */

/**
 * One supplier's complete ledger position under the shared model.
 * [invoiceRemaining] is the DISPLAY remaining per purchase invoice
 * (PINNED model, see [buildSupplierLedger]: purchase-time payments
 * never migrate between invoices) — each entry is already clamped at
 * 0; any excess settlement lives here at supplier level as
 * [creditAmount], never inside an invoice.
 */
data class SupplierLedger(
    /** Σ purchase invoice totals (إجمالي المشتريات). */
    val totalPurchases: Double,
    /** Σ paid AT purchase time, on the invoices themselves (المدفوع عند الشراء). */
    val paidAtPurchase: Double,
    /** Σ post-purchase settlements (التسديدات اللاحقة). */
    val settlements: Double,
    /** Truthful remaining per purchase invoice id (display-only, each ≥ 0). */
    val invoiceRemaining: Map<Long, Double>
) {
    /** Signed balance: positive = shop owes the supplier; negative = supplier owes the shop. */
    val rawBalance: Double get() = (totalPurchases - paidAtPurchase) - settlements

    /** What the shop still owes this supplier (0 when in credit). */
    val outstanding: Double get() = maxOf(0.0, rawBalance)

    /** What the supplier owes the shop — an advance overpaid (0 when in debt). */
    val creditAmount: Double get() = maxOf(0.0, -rawBalance)

    /** Display remaining of one purchase invoice (0 when unknown or fully settled). */
    fun remainingFor(purchaseId: Long): Double = invoiceRemaining[purchaseId] ?: 0.0
}

/**
 * Builds the ledger for ONE supplier from their own rows (any order).
 *
 * Per-invoice remaining (display-only truth) — the PINNED model
 * (1.4-dev.7), the deliberate mirror of [buildCustomerLedger]:
 * purchase-time money is pinned to its own purchase invoice BY
 * CONSTRUCTION — it lives in the invoice's own `paid` column (coerced
 * to [0, total] at creation in PurchaseRepository.createPurchase) and
 * no payment row is ever written for it, so it can never migrate to an
 * older purchase the way pooled customer cash once did. Each invoice
 * starts owed at owed_i = max(0, total_i − paid_i); the supplier's
 * settlements (supplier_payments — supplier-level money, never
 * invoice-linked) form ONE pool allocated FIFO by (createdAt, id) ONLY
 * over invoices with unmet owed: alloc_i = min(pool, owed_i),
 * remaining_i = owed_i − alloc_i. An invoice paid in full at purchase
 * (paid == total) therefore ALWAYS displays remaining 0. Any pool left
 * over after the last invoice is the supplier-level [creditAmount]; it
 * is never pushed into an invoice as a negative remaining. The
 * supplier BALANCE formula is untouched by the pinning
 * (rawBalance = (Σ totals − Σ paid-at-purchase) − Σ settlements), and
 * the identity Σ remaining == outstanding holds by construction:
 * Σ owed − min(settlements, Σ owed) == max(0, Σ owed − settlements).
 */
fun buildSupplierLedger(
    purchases: List<PurchaseInvoiceEntity>,
    payments: List<SupplierPaymentEntity>
): SupplierLedger {
    val totalPurchases = purchases.sumOf { it.total }
    val paidAtPurchase = purchases.sumOf { it.paid }
    val settlements = payments.sumOf { it.amount }

    var pool = settlements
    val remaining = LinkedHashMap<Long, Double>()
    for (purchase in purchases.sortedWith(compareBy({ it.createdAt }, { it.id }))) {
        val owed = maxOf(0.0, purchase.total - purchase.paid)
        val allocated = minOf(maxOf(pool, 0.0), owed)
        remaining[purchase.id] = owed - allocated
        pool -= allocated
    }

    return SupplierLedger(
        totalPurchases = totalPurchases,
        paidAtPurchase = paidAtPurchase,
        settlements = settlements,
        invoiceRemaining = remaining
    )
}

/**
 * Truthful remaining for EVERY purchase invoice (registered suppliers via
 * their ledgers; unregistered purchases as total − paid-at-purchase),
 * keyed by purchase id. Used by whole-register surfaces (the «الفواتير»
 * list, the Excel purchases sheet) that show purchases of many suppliers
 * at once — the mirror of [computeInvoiceRemainingMap].
 */
fun computePurchaseRemainingMap(
    purchases: List<PurchaseInvoiceEntity>,
    payments: List<SupplierPaymentEntity>
): Map<Long, Double> {
    val result = HashMap<Long, Double>()
    val paymentsBySupplier = payments.groupBy { it.supplierId }
    purchases.filter { it.supplierId != null }
        .groupBy { it.supplierId!! }
        .forEach { (supplierId, supplierPurchases) ->
            val ledger = buildSupplierLedger(
                supplierPurchases,
                paymentsBySupplier[supplierId].orEmpty()
            )
            result.putAll(ledger.invoiceRemaining)
        }
    purchases.filter { it.supplierId == null }.forEach { purchase ->
        result[purchase.id] = maxOf(0.0, purchase.total - purchase.paid)
    }
    return result
}
