package com.louay.storepos.data.repo

import com.louay.storepos.data.local.InvoiceEntity
import com.louay.storepos.data.local.PaymentEntity
import com.louay.storepos.data.local.ReturnEntity

/**
 * ============================================================================
 * THE shared customer-balance model (v1.8.1 accounting fix).
 *
 * Before this file existed, every surface derived a balance as
 * (Σ invoice totals) − (Σ payments) CLAMPED at 0, while a return posted ONE
 * lump credit «payment» of its full value — so a return silently inflated
 * «إجمالي المدفوع», a genuine customer credit (overpayment) was clamped
 * away, and an invoice row kept quoting its sale-time remaining forever.
 *
 * The single formula every surface now uses (CustomerDetail, Dashboard,
 * invoice rows everywhere, Excel export — and verbatim in SQL in
 * [com.louay.storepos.data.local.PaymentDao.observeCustomerBalances]):
 *
 *   الرصيد = إجمالي الفواتير − إجمالي المرتجعات − المدفوع نقدًا + المردود نقدًا
 *
 * • المدفوع نقدًا = cash payments ONLY (sale-time payments + debt payments).
 *   The lump «مرتجع» credit row a return posts into the payments table is a
 *   bookkeeping note kept for history — it is NEVER cash and NEVER counted.
 * • المرتجعات = Σ returns.total for the customer (the returns table).
 * • المردود نقدًا = Σ returns.cashRefunded — the B half of the return split,
 *   persisted on the returns row since DB v4. Legacy returns (pre-v1.8.1)
 *   have cashRefunded = 0: they land on the visible-credit branch, never
 *   double-counted (their lump row is excluded from cash) and never hidden
 *   (the balance goes truthfully negative and displays as customer credit).
 * • NO CLAMPING: a negative balance is a real state — the shop owes the
 *   customer — and surfaces display it as «رصيد دائن لصالح الزبون».
 * ============================================================================
 */

/**
 * Note prefix of the lump credit row [SalesRepository.processReturn] posts
 * into the payments ledger for a return («مرتجع — فاتورة #INV-0001»).
 *
 * This prefix is the ONE discriminator between cash payments and return
 * credits. It is robust because payment notes are written ONLY by the app
 * itself, from fixed templates — checkout writes «دفعة عند البيع - …»,
 * debt settlement writes «تسديد دفعة», returns write this prefix — and no
 * user-facing flow lets a free-text note be entered. PaymentDao's balance
 * SQL excludes rows with `note LIKE 'مرتجع%'` using this same literal;
 * keep the two in step.
 */
const val RETURN_CREDIT_NOTE_PREFIX = "مرتجع"

/** True when this payments-table row is a return's lump credit note, not cash. */
fun PaymentEntity.isReturnCredit(): Boolean = note.startsWith(RETURN_CREDIT_NOTE_PREFIX)

/**
 * One customer's complete ledger position under the shared model.
 * [invoiceRemaining] is the DISPLAY remaining per invoice (PINNED model,
 * see [buildCustomerLedger]: sale-time payments never migrate between
 * invoices) — each entry is already clamped at 0; any excess lives here
 * at customer level as [creditAmount], never inside an invoice.
 */
data class CustomerLedger(
    /** Σ invoice totals (المشتريات). */
    val totalPurchases: Double,
    /** Σ returns totals (المرتجعات). */
    val totalReturns: Double,
    /** Σ cash payments only — return credit rows excluded (المدفوع نقدًا). */
    val cashPaid: Double,
    /** Σ returns.cashRefunded (المردود نقدًا). */
    val cashRefunded: Double,
    /** Truthful remaining per invoice id (display-only, each ≥ 0). */
    val invoiceRemaining: Map<Long, Double>
) {
    /** Signed balance: positive = customer owes the shop; negative = shop owes the customer. */
    val balance: Double get() = totalPurchases - totalReturns - cashPaid + cashRefunded

    /** What the customer still owes (0 when in credit). */
    val debtAmount: Double get() = maxOf(0.0, balance)

    /** What the shop owes the customer (0 when in debt). */
    val creditAmount: Double get() = maxOf(0.0, -balance)

    /** Display remaining of one invoice (0 when unknown or fully settled). */
    fun remainingFor(invoiceId: Long): Double = invoiceRemaining[invoiceId] ?: 0.0
}

/**
 * Builds the ledger for ONE customer from their own rows (any order).
 *
 * Per-invoice remaining (display-only truth) — the PINNED model
 * (1.4-dev.7, the owner's law «كل شي لحال» — each invoice stands alone):
 *
 *   netTotal_i    = max(0, invoice.total − Σ returns against this invoice)
 *   ownPayments_i = Σ CASH payments whose invoiceId == i (the sale-time
 *                   «دفعة عند البيع» row checkout writes, plus any payment
 *                   recorded against that invoice; the lump مرتجع credit
 *                   rows are excluded — they are not cash)
 *   ownExcess_i   = max(0, ownPayments_i − netTotal_i) — sale-time money
 *                   left uncovered when a return shrank the invoice below
 *                   what was paid for it; ONLY this excess floats.
 *   pool          = max(0, Σ unlinked cash payments (invoiceId == null)
 *                   − cashRefunded + Σ ownExcess)
 *   remaining_i   = netTotal_i − ownPayments_i − alloc_i, where the pool
 *                   is allocated FIFO by (createdAt, id) ONLY over
 *                   invoices with unmet net (netTotal_i − ownPayments_i
 *                   > 0): alloc_i = min(pool, netTotal_i − ownPayments_i).
 *
 * Sale-time money is PINNED to its own invoice and NEVER migrates: an
 * invoice whose ownPayments ≥ netTotal ALWAYS displays remaining 0 —
 * even when the customer still owes on older invoices. (The model this
 * replaces pooled ALL cash and allocated it FIFO oldest-first, so 30,000
 * paid in full at the till for a NEW invoice was displayed as settling
 * the OLD 50,000 invoice, and the new invoice — paid in full — showed a
 * phantom remaining of 30,000. That was the owner's 1.4-dev.7 bug.)
 *
 * The customer BALANCE formula is untouched by the pinning:
 *   balance = totalPurchases − totalReturns − cashPaid + cashRefunded.
 *
 * Identity: Σ remaining == max(0, balance) whenever
 * pool_uncapped = unlinked − cashRefunded + Σ ownExcess ≥ 0, because
 * Σ unmet − Σ ownExcess == Σ netTotal − Σ ownPayments, so
 * balance == Σ unmet − pool_uncapped and
 * Σ remaining == Σ unmet − min(pool, Σ unmet).
 * Documented edge: when cashRefunded EXCEEDS the floatable cash
 * (unlinked + Σ ownExcess) — reachable only from legacy/restored data
 * where cash was handed back against sale-pinned money of an invoice
 * whose net did not shrink by the same amount — the pool floors at 0
 * and Σ remaining understates max(0, balance) by exactly that
 * shortfall. The header balance stays the signed truth, no invoice
 * ever shows a negative or a migrated remainder, and the same floor
 * existed in the pre-pinning model — accepted and unchanged.
 */
fun buildCustomerLedger(
    invoices: List<InvoiceEntity>,
    payments: List<PaymentEntity>,
    returns: List<ReturnEntity>
): CustomerLedger {
    val totalPurchases = invoices.sumOf { it.total }
    val totalReturns = returns.sumOf { it.total }
    val cashRefunded = returns.sumOf { it.cashRefunded }
    val cashPayments = payments.filterNot { it.isReturnCredit() }
    val cashPaid = cashPayments.sumOf { it.amount }

    val returnsByInvoice = returns.groupBy { it.invoiceId }
        .mapValues { entry -> entry.value.sumOf { it.total } }
    // Sale-time cash is pinned per invoice (invoiceId == i); only the
    // unlinked settlements and the per-invoice excesses float in the pool.
    val ownPaymentsByInvoice = cashPayments.filter { it.invoiceId != null }
        .groupBy { it.invoiceId!! }
        .mapValues { entry -> entry.value.sumOf { it.amount } }
    val ordered = invoices.sortedWith(compareBy({ it.createdAt }, { it.id }))
    val netTotalByInvoice = ordered.associate { invoice ->
        invoice.id to maxOf(0.0, invoice.total - (returnsByInvoice[invoice.id] ?: 0.0))
    }
    var pool = cashPayments.filter { it.invoiceId == null }.sumOf { it.amount } -
        cashRefunded +
        ordered.sumOf { invoice ->
            maxOf(
                0.0,
                (ownPaymentsByInvoice[invoice.id] ?: 0.0) - netTotalByInvoice.getValue(invoice.id)
            )
        }
    pool = maxOf(0.0, pool)
    val remaining = LinkedHashMap<Long, Double>()
    for (invoice in ordered) {
        val unmet = maxOf(
            0.0,
            netTotalByInvoice.getValue(invoice.id) - (ownPaymentsByInvoice[invoice.id] ?: 0.0)
        )
        val allocated = minOf(pool, unmet)
        remaining[invoice.id] = unmet - allocated
        pool -= allocated
    }

    return CustomerLedger(
        totalPurchases = totalPurchases,
        totalReturns = totalReturns,
        cashPaid = cashPaid,
        cashRefunded = cashRefunded,
        invoiceRemaining = remaining
    )
}

/**
 * Truthful remaining for EVERY invoice (registered customers via their
 * ledgers; walk-ins as total − paid-at-sale − their returns), keyed by
 * invoice id. Used by whole-register surfaces (sales list, Excel sales
 * sheet) that show invoices of many customers at once.
 */
fun computeInvoiceRemainingMap(
    invoices: List<InvoiceEntity>,
    payments: List<PaymentEntity>,
    returns: List<ReturnEntity>
): Map<Long, Double> {
    val result = HashMap<Long, Double>()
    val paymentsByCustomer = payments.groupBy { it.customerId }
    val returnsByCustomer = returns.filter { it.customerId != null }
        .groupBy { it.customerId!! }
    invoices.filter { it.customerId != null }
        .groupBy { it.customerId!! }
        .forEach { (customerId, customerInvoices) ->
            val ledger = buildCustomerLedger(
                customerInvoices,
                paymentsByCustomer[customerId].orEmpty(),
                returnsByCustomer[customerId].orEmpty()
            )
            result.putAll(ledger.invoiceRemaining)
        }
    val returnsByInvoice = returns.groupBy { it.invoiceId }
        .mapValues { entry -> entry.value.sumOf { it.total } }
    invoices.filter { it.customerId == null }.forEach { invoice ->
        result[invoice.id] = maxOf(
            0.0,
            invoice.total - invoice.paid - (returnsByInvoice[invoice.id] ?: 0.0)
        )
    }
    return result
}

/**
 * How one refund splits for the cashier: part of it extinguishes debt the
 * customer still owes, the rest is an excess over that debt.
 */
data class ReturnSplit(val debtExtinguished: Double, val cashBack: Double)

/**
 * Decomposes a refund of [refund] against the customer's SIGNED balance
 * immediately BEFORE this return (the shared [CustomerLedger.balance] —
 * customer-level, because debt payments are customer-level money, not
 * invoice-linked):
 *   A (debtExtinguished) = min(R, max(0, balanceBefore))
 *   B (cashBack)         = R − A
 * B is what the cashier must settle at confirm time — cash in hand now
 * (persisted as returns.cashRefunded = B) or kept as customer credit
 * (cashRefunded = 0 and the balance carries −B). B can never exceed the net
 * cash the shop actually holds from this customer: total returns are
 * quantity-capped at total purchases, so R + priorReturns ≤ purchases,
 * which (expanding the balance formula) gives
 * B ≤ cashPaid − cashRefunded whenever B > 0 — the repository asserts it.
 */
fun computeReturnSplit(customerBalanceBefore: Double, refund: Double): ReturnSplit {
    val debtExtinguished = minOf(refund, maxOf(0.0, customerBalanceBefore))
    return ReturnSplit(debtExtinguished = debtExtinguished, cashBack = refund - debtExtinguished)
}
