package com.louay.storepos.data.repo

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import android.graphics.BitmapFactory
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.InvoiceEntity
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.PurchaseInvoiceEntity
import com.louay.storepos.data.local.SupplierEntity
import com.louay.storepos.data.local.SupplierPaymentEntity
import com.louay.storepos.data.session.SessionRepository
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.XlsxCell
import com.louay.storepos.util.XlsxImage
import com.louay.storepos.util.XlsxNumFormat
import com.louay.storepos.util.XlsxSheet
import com.louay.storepos.util.XlsxWriter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** A generated export: the cache file (for sharing) and its user-facing Downloads location. */
data class ExportedFile(val file: File, val downloadsLabel: String)

/**
 * Builds print-ready .xlsx exports for every section from the existing DAOs.
 * Files are written to filesDir/exports/, mirrored into Downloads/StorePOS via MediaStore
 * (same pattern as BackupRepository), and shared through FileProvider.
 */
class ExportRepository(
    private val context: Context,
    private val db: AppDatabase
) {

    /**
     * Read-only settings access over the same context (DB v10): the
     * exports resolve buy-pegged stock values at the CURRENT saved quote,
     * exactly like the Inventory header and the Dashboard. The quote
     * exists ONLY with the USD master switch on — the same single gate
     * every screen applies.
     */
    private val settingsRepository = SettingsRepository(context)

    /** The effective quote's BUY-old rate for cost resolution; null = manual prices. */
    private suspend fun buyOldRate(): Double? =
        if (settingsRepository.usdEnabled.first()) {
            settingsRepository.lastRateQuote.first()?.buyOld
        } else {
            null
        }

    /**
     * The shop's display denomination (v1.3): every SYP money VALUE in
     * every workbook converts through [Currency.toDisplay] and every SYP
     * money column HEADER names the unit («… (ل.س جديدة)» / «… (ل.س)»),
     * so a file can never be misread in the other lira. USD peg columns
     * and the invoice-currency totals stay in their own named currency.
     */
    private suspend fun displayUnit(): DisplayUnit = settingsRepository.displayUnit.first()

    /** A money column header carrying the display unit, e.g. «سعر البيع (ل.س جديدة)». */
    private fun moneyHeader(base: String, unit: DisplayUnit): String =
        "$base (${Currency.displayUnitLabel(unit)})"

    /** المخزون: one sheet with stock levels and values at purchase price. */
    suspend fun exportInventory(): ExportedFile = withContext(Dispatchers.IO) {
        writeAndMirror("inventory_${Numbers.todayFileStamp()}.xlsx", inventorySheets())
    }

    /**
     * قالب الاستيراد (v1.11): the import format as a ready file — the exact
     * canonical headers (ImportHeaders.TEMPLATE_HEADERS, the same names the
     * stock export uses, plus «الباركود») and ONE clearly-marked example
     * row the owner deletes before filling. Written through the same
     * writer/mirror/share path as every other export.
     */
    suspend fun exportImportTemplate(): ExportedFile = withContext(Dispatchers.IO) {
        // v1.3: the template's two price headers declare the shop's
        // display unit and the example row is scaled to match, so prices
        // the owner types into this file are read back in that same unit
        // (the importer converts them to canonical OLD — see
        // ProductImport's unit-suffix rule). Canonical headers otherwise.
        val unit = displayUnit()
        val headers = ImportHeaders.TEMPLATE_HEADERS.map { header ->
            if (header == ImportHeaders.PURCHASE_PRICE || header == ImportHeaders.SELL_PRICE) {
                moneyHeader(header, unit)
            } else {
                header
            }
        }
        val sheet = XlsxSheet(
            name = "المنتجات",
            headers = headers,
            rows = listOf(
                listOf(
                    XlsxCell.Text("مثال: سكر 1كغ — احذف هذا الصف ثم املأ منتجاتك"),
                    XlsxCell.Text("مواد غذائية"),
                    XlsxCell.Text("علبة"),
                    XlsxCell.Num(40.0, XlsxNumFormat.QTY),
                    XlsxCell.Num(Currency.toDisplay(8500.0, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(10000.0, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text("6196039001234")
                )
            ),
            columnWidths = listOf(40.0, 16.0, 12.0, 12.0, 15.0, 15.0, 20.0)
        )
        writeAndMirror("products_import_template.xlsx", listOf(sheet))
    }

    /** Sheet builder for المخزون (stock levels and values at purchase price). */
    private suspend fun inventorySheets(): List<XlsxSheet> {
        val products = db.productDao().getAllOnce()
        val inventoryRows = db.inventoryDao().getAllOnce()
        val allVariants = db.variantDao().getAllOnce()
        val categoryName = db.categoryDao().getAllOnce().associate { it.id to it.name }
        val variantsByProduct = allVariants.groupBy { it.productId }
        // ONE shared valuation (dev.7): per-product stock + cost value are
        // sums over the product's pools — the same definition the Inventory
        // header and the Dashboard use.
        val poolsByProduct = stockPools(products, allVariants, inventoryRows)
            .groupBy { it.product.id }
        // DB v10: pool costs resolve through the buy peg at the saved
        // quote's BUY rate, like every other consumer of the valuation.
        val buyOld = buyOldRate()
        val unit = displayUnit()
        val rows = products.map { product ->
            val variants = variantsByProduct[product.id].orEmpty()
            val pools = poolsByProduct[product.id].orEmpty()
            val qty = pools.sumOf { it.quantity }
            val value = pools.sumOf { it.costValue(buyOld) }
            // A variant-managed product's own price columns are never
            // charged (its variants price themselves), so all four print
            // «—» and each variant's effective sell price rides inside
            // the summary instead: «name: qty @ price».
            val variantManaged = variants.isNotEmpty()
            val variantsSummary = if (!variantManaged) "—"
            else variants.joinToString(" • ") { v ->
                "${v.name}: ${Numbers.qty(v.quantity)} @ " +
                    Numbers.money(Currency.toDisplay(v.sellPrice ?: product.sellPrice, unit))
            }
            listOf(
                XlsxCell.Text(product.name),
                XlsxCell.Text(product.categoryId?.let { categoryName[it] } ?: "—"),
                XlsxCell.Text(product.unit),
                XlsxCell.Num(qty, XlsxNumFormat.QTY),
                if (variantManaged) XlsxCell.Text("—")
                else XlsxCell.Num(Currency.toDisplay(product.purchasePrice, unit), XlsxNumFormat.MONEY),
                if (variantManaged) XlsxCell.Text("—")
                else XlsxCell.Num(Currency.toDisplay(product.sellPrice, unit), XlsxNumFormat.MONEY),
                // dev.6: the stored USD peg base (DB v8), additive column —
                // «—» for manually priced products.
                if (variantManaged) XlsxCell.Text("—")
                else product.usdSellPrice?.let { XlsxCell.Num(it, XlsxNumFormat.MONEY) }
                    ?: XlsxCell.Text("—"),
                // DB v10: the buy-side peg base, right after the sell peg.
                if (variantManaged) XlsxCell.Text("—")
                else product.usdBuyPrice?.let { XlsxCell.Num(it, XlsxNumFormat.MONEY) }
                    ?: XlsxCell.Text("—"),
                XlsxCell.Num(Currency.toDisplay(value, unit), XlsxNumFormat.MONEY),
                XlsxCell.Text(variantsSummary)
            )
        }
        return listOf(
            XlsxSheet(
                name = "المخزون",
                headers = listOf(
                    "المنتج", "الفئة", "الوحدة", "الكمية",
                    moneyHeader("سعر الشراء", unit), moneyHeader("سعر البيع", unit),
                    "سعر البيع بالدولار", "سعر الشراء بالدولار",
                    moneyHeader("قيمة المخزون (بسعر الشراء)", unit),
                    "المتغيرات (الاسم: الكمية @ سعر البيع (${Currency.displayUnitLabel(unit)}))"
                ),
                rows = rows,
                columnWidths = listOf(34.0, 16.0, 12.0, 12.0, 15.0, 15.0, 16.0, 16.0, 24.0, 54.0),
                // 1.5 A2: register sheet — filter + totals over the
                // stock-value money column (price columns are not summed).
                autoFilter = true,
                totalsColumns = setOf(8),
                // Owner fix round: the variant summary WRAPS inside its
                // (widened) cell instead of spilling off the sheet edge.
                wrapColumns = setOf(9)
            )
        )
    }

    /** الزبائن: balances sheet + full payments ledger + debts ledger. */
    suspend fun exportCustomers(): ExportedFile = withContext(Dispatchers.IO) {
        writeAndMirror("customers_${Numbers.todayFileStamp()}.xlsx", customersSheets())
    }

    /** Sheet builder for الزبائن: balances + payments ledger + debts ledger. */
    private suspend fun customersSheets(): List<XlsxSheet> {
        val unit = displayUnit()
        val customers = db.customerDao().getAllOnce()
        val invoices = db.invoiceDao().getAllOnce()
        val payments = db.paymentDao().getAllOnce()
        val returns = db.returnDao().getAllOnce()

        val customerName = customers.associate { it.id to it.name }
        // v1.8.1: balances come from the ONE shared ledger model
        // (buildCustomerLedger) — returns are their own column (never folded
        // into «paid»), cash paid excludes the lump مرتجع credit rows, cash
        // handed back is its own column, and the balance is exported SIGNED:
        // a negative is marked «رصيد دائن لصالح الزبون», never clamped to 0.
        val invoicesByCustomer = invoices.filter { it.customerId != null }
            .groupBy { it.customerId!! }
        val paymentsByCustomer = payments.groupBy { it.customerId }
        val returnsByCustomer = returns.filter { it.customerId != null }
            .groupBy { it.customerId!! }
        val ledgerByCustomer = customers.associate { customer ->
            customer.id to buildCustomerLedger(
                invoicesByCustomer[customer.id].orEmpty(),
                paymentsByCustomer[customer.id].orEmpty(),
                returnsByCustomer[customer.id].orEmpty()
            )
        }

        val balanceSheet = XlsxSheet(
            name = "الزبائن",
            headers = listOf(
                "الاسم", "الهاتف", moneyHeader("إجمالي المشتريات", unit),
                moneyHeader("إجمالي المرتجعات", unit), moneyHeader("المدفوع نقدًا", unit),
                moneyHeader("المردود نقدًا", unit), moneyHeader("الرصيد", unit), "حالة الرصيد"
            ),
            rows = customers.map { customer ->
                val ledger = ledgerByCustomer.getValue(customer.id)
                val status = when {
                    ledger.balance > 0.01 -> "دين على الزبون"
                    ledger.balance < -0.01 -> "رصيد دائن لصالح الزبون"
                    else -> "مسدد بالكامل"
                }
                listOf(
                    XlsxCell.Text(customer.name),
                    XlsxCell.Text(customer.phone),
                    XlsxCell.Num(Currency.toDisplay(ledger.totalPurchases, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ledger.totalReturns, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ledger.cashPaid, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ledger.cashRefunded, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ledger.balance, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text(status)
                )
            },
            columnWidths = listOf(30.0, 18.0, 18.0, 18.0, 18.0, 18.0, 18.0, 24.0),
            // 1.5 A2: register sheet — filter + totals over all money columns.
            autoFilter = true,
            totalsColumns = setOf(2, 3, 4, 5, 6)
        )
        val paymentsSheet = XlsxSheet(
            name = "المدفوعات",
            headers = listOf("التاريخ", "الزبون", moneyHeader("المبلغ", unit), "ملاحظات"),
            autoFilter = true,
            totalsColumns = setOf(2),
            rows = payments.map { payment ->
                listOf(
                    XlsxCell.Date(payment.createdAt),
                    XlsxCell.Text(customerName[payment.customerId] ?: "—"),
                    XlsxCell.Num(Currency.toDisplay(payment.amount, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text(payment.note)
                )
            },
            columnWidths = listOf(24.0, 30.0, 16.0, 40.0),
            // Owner fix round: free-text notes wrap inside the cell.
            wrapColumns = setOf(3)
        )
        // dev.7 audit: «الديون» exports the CURRENT shared-ledger balances
        // (only customers who still owe, at the live amount) — the frozen
        // sale-time DebtEntity.amount rows overstated debts that returns or
        // later payments had already settled.
        val debtsSheet = XlsxSheet(
            name = "الديون",
            headers = listOf("الزبون", moneyHeader("الرصيد المستحق الحالي", unit)),
            rows = customers.mapNotNull { customer ->
                val balance = ledgerByCustomer.getValue(customer.id).balance
                if (balance > 0.01) {
                    listOf(
                        XlsxCell.Text(customer.name),
                        XlsxCell.Num(Currency.toDisplay(balance, unit), XlsxNumFormat.MONEY)
                    )
                } else null
            },
            columnWidths = listOf(30.0, 22.0),
            // 1.5 A2: register sheet — filter + total over the balance column.
            autoFilter = true,
            totalsColumns = setOf(1)
        )
        return listOf(balanceSheet, paymentsSheet, debtsSheet)
    }

    /** المبيعات: invoice register + line-items register. */
    suspend fun exportSales(): ExportedFile = withContext(Dispatchers.IO) {
        writeAndMirror("sales_${Numbers.todayFileStamp()}.xlsx", salesSheets())
    }

    /** Sheet builder for المبيعات: invoice register + line-items register. */
    private suspend fun salesSheets(): List<XlsxSheet> {
        val unit = displayUnit()
        val invoices = db.invoiceDao().getAllOnce()
        val items = db.invoiceItemDao().getAllOnce()
        val payments = db.paymentDao().getAllOnce()
        val returns = db.returnDao().getAllOnce()
        val serialById = invoices.associate { it.id to it.serial }
        // v1.8.1: «المتبقي» is the truthful shared-model figure (after returns
        // and later payments under the PINNED model), not the sale-time snapshot.
        val remainingByInvoice = computeInvoiceRemainingMap(invoices, payments, returns)

        // dev.7 audit: «المدفوع» is the DERIVED display-paid (total −
        // returns − live remaining), the same figure the invoice screen,
        // PDF and thermal receipt print — the stored invoice.paid is frozen
        // at sale time and stopped footing after any later payment/return.
        // «المرتجعات» sits between them so the row visibly foots.
        val returnsByInvoice = returns.groupBy { it.invoiceId }
            .mapValues { entry -> entry.value.sumOf { it.total } }
        val salesSheet = XlsxSheet(
            name = "المبيعات",
            // v1.2-dev.3: three currency columns appended additively — the
            // pre-dev.3 columns keep their order and meaning; a SYP invoice
            // shows its own total as the currency total and «—» for the rate.
            headers = listOf(
                "الرقم", "التاريخ", "الزبون", moneyHeader("الإجمالي", unit),
                moneyHeader("المرتجعات", unit), moneyHeader("المدفوع", unit),
                moneyHeader("المتبقي", unit), "طريقة الدفع",
                "عملة الفاتورة", "الإجمالي بعملة الفاتورة",
                moneyHeader("سعر الصرف الملتقط (مبيع)", unit)
            ),
            rows = invoices.map { invoice ->
                val liveRemaining = remainingByInvoice[invoice.id] ?: invoice.remaining
                val invoiceReturns = returnsByInvoice[invoice.id] ?: 0.0
                val paidDisplay = invoice.total - invoiceReturns - liveRemaining
                listOf(
                    XlsxCell.Text(invoice.serial),
                    XlsxCell.Date(invoice.createdAt),
                    XlsxCell.Text(invoice.customerName),
                    XlsxCell.Num(Currency.toDisplay(invoice.total, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(invoiceReturns, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(paidDisplay, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(liveRemaining, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text(PaymentModes.label(invoice.paymentMode)),
                    XlsxCell.Text(invoice.currency),
                    XlsxCell.Num(invoice.totalCurrency ?: invoice.total, XlsxNumFormat.MONEY),
                    if (invoice.rateSellOld != null) {
                        XlsxCell.Num(Currency.toDisplay(invoice.rateSellOld, unit), XlsxNumFormat.MONEY)
                    } else {
                        XlsxCell.Text("—")
                    }
                )
            },
            columnWidths = listOf(16.0, 24.0, 28.0, 15.0, 15.0, 15.0, 15.0, 16.0, 14.0, 20.0, 22.0),
            // 1.5 A2: register sheet — filter + totals over the SYP money
            // columns (the invoice-currency total mixes currencies and
            // the captured rate is not summed).
            autoFilter = true,
            totalsColumns = setOf(3, 4, 5, 6)
        )
        val itemsSheet = XlsxSheet(
            name = "بنود المبيعات",
            autoFilter = true,
            totalsColumns = setOf(5),
            headers = listOf(
                "الفاتورة", "المنتج", "الوحدة", "الكمية",
                moneyHeader("سعر الوحدة", unit), moneyHeader("المجموع", unit)
            ),
            rows = items.map { item ->
                listOf(
                    XlsxCell.Text(serialById[item.invoiceId] ?: "—"),
                    XlsxCell.Text(item.displayName),
                    XlsxCell.Text(item.unit),
                    XlsxCell.Num(item.quantity, XlsxNumFormat.QTY),
                    XlsxCell.Num(Currency.toDisplay(item.unitPrice, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(item.lineTotal, unit), XlsxNumFormat.MONEY)
                )
            },
            columnWidths = listOf(16.0, 32.0, 12.0, 12.0, 15.0, 15.0)
        )
        return listOf(salesSheet, itemsSheet, returnsSheet(invoices))
    }

    /** المرتجعات sheet: one row per refund event, items summarized from its snapshots. */
    private suspend fun returnsSheet(invoices: List<InvoiceEntity>): XlsxSheet {
        val unit = displayUnit()
        val returns = db.returnDao().getAllOnce()
        val invoiceById = invoices.associateBy { it.id }
        return XlsxSheet(
            name = "المرتجعات",
            headers = listOf(
                "التاريخ", "الفاتورة", "الزبون", moneyHeader("الإجمالي", unit),
                moneyHeader("المردود نقدًا", unit), "البنود المرجعة"
            ),
            rows = returns.map { ret ->
                val summary = parseReturnItems(ret.itemsJson)
                    .joinToString("، ") { line -> "${line.name} × ${Numbers.qty(line.qty)}" }
                listOf(
                    XlsxCell.Date(ret.createdAt),
                    XlsxCell.Text(invoiceById[ret.invoiceId]?.serial ?: "—"),
                    XlsxCell.Text(invoiceById[ret.invoiceId]?.customerName ?: "—"),
                    XlsxCell.Num(Currency.toDisplay(ret.total, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ret.cashRefunded, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text(summary)
                )
            },
            columnWidths = listOf(24.0, 16.0, 28.0, 15.0, 18.0, 60.0),
            // 1.5 A2: register sheet — filter + totals over both money columns.
            autoFilter = true,
            totalsColumns = setOf(3, 4),
            // Owner fix round: the returned-items summary wraps in-cell.
            wrapColumns = setOf(5)
        )
    }

    /** المشتريات: purchase register + purchase line-items register (v1.2-dev.4). */
    suspend fun exportPurchases(): ExportedFile = withContext(Dispatchers.IO) {
        writeAndMirror("purchases_${Numbers.todayFileStamp()}.xlsx", purchasesSheets())
    }

    /**
     * Sheet builder for المشتريات: invoice register + line-items register +
     * the supplier ledger sheets, mirroring the sales sheets. DB v11:
     * balances come from the ONE shared supplier ledger
     * (buildSupplierLedger) — per-invoice remaining is the live PINNED
     * figure after the supplier's settlements, and «المدفوع» derives as
     * total − live remaining (the stored pair is the purchase-time record
     * only). The currency columns are appended additively exactly like
     * sales (issue currency, its total, and the captured BUY rate — the
     * rate the USD costs were converted at).
     */
    private suspend fun purchasesSheets(): List<XlsxSheet> {
        val unit = displayUnit()
        val purchases = db.purchaseDao().getAllOnce()
        val items = db.purchaseItemDao().getAllOnce()
        val suppliers = db.supplierDao().getAllOnce()
        val supplierPayments = db.supplierPaymentDao().getAllOnce()
        val serialById = purchases.associate { it.id to it.serial }
        val remainingByPurchase = computePurchaseRemainingMap(purchases, supplierPayments)

        val purchasesSheet = XlsxSheet(
            name = "المشتريات",
            headers = listOf(
                "الرقم", "التاريخ", "المورّد", moneyHeader("الإجمالي", unit),
                moneyHeader("المدفوع", unit), moneyHeader("المتبقي للمورّد", unit), "طريقة الدفع",
                "عملة الفاتورة", "الإجمالي بعملة الفاتورة",
                moneyHeader("سعر الصرف الملتقط (شراء)", unit)
            ),
            rows = purchases.map { purchase ->
                val liveRemaining = remainingByPurchase[purchase.id] ?: purchase.remaining
                listOf(
                    XlsxCell.Text(purchase.serial),
                    XlsxCell.Date(purchase.createdAt),
                    XlsxCell.Text(purchase.supplierName),
                    XlsxCell.Num(Currency.toDisplay(purchase.total, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(purchase.total - liveRemaining, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(liveRemaining, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text(PaymentModes.label(purchase.paymentMode)),
                    XlsxCell.Text(purchase.currency),
                    XlsxCell.Num(purchase.totalCurrency ?: purchase.total, XlsxNumFormat.MONEY),
                    if (purchase.rateBuyOld != null) {
                        XlsxCell.Num(Currency.toDisplay(purchase.rateBuyOld, unit), XlsxNumFormat.MONEY)
                    } else {
                        XlsxCell.Text("—")
                    }
                )
            },
            columnWidths = listOf(16.0, 24.0, 28.0, 15.0, 15.0, 17.0, 16.0, 14.0, 20.0, 22.0),
            // 1.5 A2: register sheet — filter + totals over the SYP money
            // columns (currency total / captured rate not summed, as sales).
            autoFilter = true,
            totalsColumns = setOf(3, 4, 5)
        )
        val itemsSheet = XlsxSheet(
            name = "بنود المشتريات",
            autoFilter = true,
            totalsColumns = setOf(5),
            headers = listOf(
                "الفاتورة", "المنتج", "الوحدة", "الكمية",
                moneyHeader("سعر الشراء", unit), moneyHeader("المجموع", unit)
            ),
            rows = items.map { item ->
                listOf(
                    XlsxCell.Text(serialById[item.invoiceId] ?: "—"),
                    XlsxCell.Text(item.displayName),
                    XlsxCell.Text(item.unit),
                    XlsxCell.Num(item.quantity, XlsxNumFormat.QTY),
                    XlsxCell.Num(Currency.toDisplay(item.unitCost, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(item.lineTotal, unit), XlsxNumFormat.MONEY)
                )
            },
            columnWidths = listOf(16.0, 32.0, 12.0, 12.0, 15.0, 15.0)
        )
        return listOf(purchasesSheet, itemsSheet) +
            suppliersSheets(suppliers, purchases, supplierPayments, unit)
    }

    /**
     * Sheet builder for المورّدون (DB v11): ledger balances + settlements
     * register — the mirror of [customersSheets]' balance/payments pair.
     * The balance is exported SIGNED: a negative is marked «رصيد لنا عند
     * المورّد» (the shop overpaid), never clamped to 0.
     */
    private suspend fun suppliersSheets(
        suppliers: List<SupplierEntity>,
        purchases: List<PurchaseInvoiceEntity>,
        supplierPayments: List<SupplierPaymentEntity>,
        unit: DisplayUnit
    ): List<XlsxSheet> {
        val supplierName = suppliers.associate { it.id to it.name }
        val purchasesBySupplier = purchases.filter { it.supplierId != null }
            .groupBy { it.supplierId!! }
        val paymentsBySupplier = supplierPayments.groupBy { it.supplierId }
        val ledgerBySupplier = suppliers.associate { supplier ->
            supplier.id to buildSupplierLedger(
                purchasesBySupplier[supplier.id].orEmpty(),
                paymentsBySupplier[supplier.id].orEmpty()
            )
        }

        val balanceSheet = XlsxSheet(
            name = "المورّدون",
            headers = listOf(
                "الاسم", "الهاتف", moneyHeader("إجمالي المشتريات", unit),
                moneyHeader("المدفوع عند الشراء", unit), moneyHeader("تسديدات لاحقة", unit),
                moneyHeader("المستحق الحالي", unit), "حالة الرصيد"
            ),
            rows = suppliers.map { supplier ->
                val ledger = ledgerBySupplier.getValue(supplier.id)
                val status = when {
                    ledger.rawBalance > 0.01 -> "مستحق للمورّد"
                    ledger.rawBalance < -0.01 -> "رصيد لنا عند المورّد"
                    else -> "مسدد بالكامل"
                }
                listOf(
                    XlsxCell.Text(supplier.name),
                    XlsxCell.Text(supplier.phone),
                    XlsxCell.Num(Currency.toDisplay(ledger.totalPurchases, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ledger.paidAtPurchase, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ledger.settlements, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Num(Currency.toDisplay(ledger.outstanding, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text(status)
                )
            },
            columnWidths = listOf(30.0, 18.0, 18.0, 18.0, 18.0, 18.0, 24.0),
            // 1.5 A2: register sheet — filter + totals over all money columns.
            autoFilter = true,
            totalsColumns = setOf(2, 3, 4, 5)
        )
        val paymentsSheet = XlsxSheet(
            name = "دفعات المورّدين",
            headers = listOf("التاريخ", "المورّد", moneyHeader("المبلغ", unit), "ملاحظات"),
            autoFilter = true,
            totalsColumns = setOf(2),
            rows = supplierPayments.map { payment ->
                listOf(
                    XlsxCell.Date(payment.createdAt),
                    XlsxCell.Text(supplierName[payment.supplierId] ?: "—"),
                    XlsxCell.Num(Currency.toDisplay(payment.amount, unit), XlsxNumFormat.MONEY),
                    XlsxCell.Text(payment.note)
                )
            },
            columnWidths = listOf(24.0, 30.0, 16.0, 40.0),
            // Owner fix round: free-text notes wrap inside the cell.
            wrapColumns = setOf(3)
        )
        return listOf(balanceSheet, paymentsSheet)
    }

    /**
     * التصدير الشامل: ONE workbook with every section — a «ملخص» headline sheet first,
     * then المخزون, الزبائن/المدفوعات/الديون, المبيعات/بنود المبيعات and (v1.2-dev.4)
     * المشتريات/بنود المشتريات (the same sheet builders the per-section exports use).
     */
    suspend fun exportAll(): ExportedFile = withContext(Dispatchers.IO) {
        val sheets = summarySheets() + inventorySheets() + customersSheets() + salesSheets() +
            purchasesSheets()
        writeAndMirror("storepos_all_${Numbers.todayFileStamp()}.xlsx", sheets)
    }

    /** «ملخص» sheet: two-column label/value headline figures from one-shot DAO reads. */
    private suspend fun summarySheets(): List<XlsxSheet> {
        val unit = displayUnit()
        val u = "(${Currency.displayUnitLabel(unit)})"
        val products = db.productDao().getAllOnce()
        val inventory = db.inventoryDao().getAllOnce()
        val customers = db.customerDao().getAllOnce()
        val invoices = db.invoiceDao().getAllOnce()
        val payments = db.paymentDao().getAllOnce()
        val returnsTotal = db.returnDao().sumAllOnce()

        // ONE shared valuation (dev.7): the same pools the Inventory header
        // and the Dashboard sum — variants value themselves, at their own
        // purchase prices when set (buy pegs resolved at the quote, DB v10).
        val stockValue = stockPools(
            products, db.variantDao().getAllOnce(), inventory
        ).sumOf { it.costValue(buyOldRate()) }
        // v1.8.1 shared model (buildCustomerLedger): outstanding debts are
        // the POSITIVE side of the per-customer balances, customer credits
        // the negative side, and «paid» is cash only — the lump مرتجع credit
        // rows in payments never counted (they used to inflate this figure).
        val returns = db.returnDao().getAllOnce()
        val invoicesByCustomer = invoices.filter { it.customerId != null }
            .groupBy { it.customerId!! }
        val paymentsByCustomer = payments.groupBy { it.customerId }
        val returnsByCustomer = returns.filter { it.customerId != null }
            .groupBy { it.customerId!! }
        val ledgers = customers.map { customer ->
            buildCustomerLedger(
                invoicesByCustomer[customer.id].orEmpty(),
                paymentsByCustomer[customer.id].orEmpty(),
                returnsByCustomer[customer.id].orEmpty()
            )
        }
        val outstanding = ledgers.sumOf { it.debtAmount }
        val customerCredits = ledgers.sumOf { it.creditAmount }
        // dev.7 audit: «المدفوع نقدًا» must include WALK-IN cash — ledgers
        // only cover registered customers, and a walk-in's paid lives solely
        // in invoices.paid (checkout writes no payment row for them).
        val cashCollected = ledgers.sumOf { it.cashPaid } +
            invoices.filter { it.customerId == null }.sumOf { it.paid }

        fun row(label: String, value: XlsxCell) = listOf(XlsxCell.Text(label), value)
        val summaryRows = mutableListOf(
            row("تاريخ التقرير", XlsxCell.Date(System.currentTimeMillis())),
            row("عدد المنتجات", XlsxCell.Num(products.size.toDouble())),
            row("قيمة المخزون بسعر الشراء $u", XlsxCell.Num(Currency.toDisplay(stockValue, unit), XlsxNumFormat.MONEY)),
            row("عدد الزبائن", XlsxCell.Num(customers.size.toDouble())),
            row("إجمالي الفواتير", XlsxCell.Num(invoices.size.toDouble())),
            row("إجمالي المبيعات $u", XlsxCell.Num(Currency.toDisplay(invoices.sumOf { it.total }, unit), XlsxNumFormat.MONEY)),
            row("إجمالي المرتجعات $u", XlsxCell.Num(Currency.toDisplay(returnsTotal, unit), XlsxNumFormat.MONEY)),
            row(
                "صافي المبيعات $u",
                XlsxCell.Num(Currency.toDisplay(invoices.sumOf { it.total } - returnsTotal, unit), XlsxNumFormat.MONEY)
            ),
            row("إجمالي المدفوع نقدًا $u", XlsxCell.Num(Currency.toDisplay(cashCollected, unit), XlsxNumFormat.MONEY)),
            row("الديون المستحقة الحالية $u", XlsxCell.Num(Currency.toDisplay(outstanding, unit), XlsxNumFormat.MONEY))
        )
        if (customerCredits > 0.0) {
            summaryRows += row("أرصدة دائنة للزبائن $u", XlsxCell.Num(Currency.toDisplay(customerCredits, unit), XlsxNumFormat.MONEY))
        }
        // v1.2-dev.4 (additive rows, appended last): the buying side's
        // headline figures — purchase count, total bought in, and what the
        // shop still owes its suppliers. DB v11: the payable figure is the
        // shared supplier ledger's Σ outstanding (after settlements), not
        // the frozen Σ stored remaining.
        val purchases = db.purchaseDao().getAllOnce()
        val supplierPayments = db.supplierPaymentDao().getAllOnce()
        val purchasesBySupplier = purchases.filter { it.supplierId != null }
            .groupBy { it.supplierId!! }
        val paymentsBySupplier = supplierPayments.groupBy { it.supplierId }
        val supplierOutstanding = purchasesBySupplier.keys.sumOf { supplierId ->
            buildSupplierLedger(
                purchasesBySupplier[supplierId].orEmpty(),
                paymentsBySupplier[supplierId].orEmpty()
            ).outstanding
        } + purchases.filter { it.supplierId == null }.sumOf {
            maxOf(0.0, it.total - it.paid)
        }
        summaryRows += row("عدد فواتير الشراء", XlsxCell.Num(purchases.size.toDouble()))
        summaryRows += row(
            "إجمالي المشتريات $u",
            XlsxCell.Num(Currency.toDisplay(purchases.sumOf { it.total }, unit), XlsxNumFormat.MONEY)
        )
        summaryRows += row(
            "المستحق الحالي للمورّدين $u",
            XlsxCell.Num(Currency.toDisplay(supplierOutstanding, unit), XlsxNumFormat.MONEY)
        )
        val sheet = XlsxSheet(
            name = "ملخص",
            headers = listOf("البند", "القيمة"),
            rows = summaryRows,
            columnWidths = listOf(36.0, 24.0)
        )
        return listOf(sheet)
    }

    /** Share intent for a generated export file (FileProvider, xlsx MIME type). */
    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * The owner's logo as an embeddable image (v1.9): the stored PNG's bytes
     * + pixel size, or null when no logo is set / the file is unreadable —
     * in which case every workbook is EXACTLY the pre-v1.9 file.
     */
    private suspend fun logoImage(): XlsxImage? = runCatching {
        val path = SessionRepository(context).session.first().logoPath
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        XlsxImage(file.readBytes(), bounds.outWidth, bounds.outHeight)
    }.getOrNull()

    /** Writes the workbook into filesDir/exports/ and mirrors it into Downloads/StorePOS. */
    private suspend fun writeAndMirror(fileName: String, sheets: List<XlsxSheet>): ExportedFile {
        val dir = File(context.filesDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        // v1.9: the logo rides at the top of each workbook's FIRST sheet.
        val logo = logoImage()
        val branded = if (logo != null && sheets.isNotEmpty()) {
            sheets.mapIndexed { index, sheet ->
                if (index == 0) sheet.copy(headerImage = logo) else sheet
            }
        } else sheets
        XlsxWriter.write(file, branded)
        val label = copyToDownloads(file, fileName)
        return ExportedFile(file, label)
    }

    /** Same MediaStore pattern as BackupRepository.exportToDownloads. */
    private fun copyToDownloads(file: File, displayName: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(
                    MediaStore.Downloads.MIME_TYPE,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                )
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/StorePOS")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("تعذر إنشاء ملف التصدير")
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: error("تعذر كتابة ملف التصدير")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "StorePOS"
            ).apply { mkdirs() }
            file.copyTo(File(dir, displayName), overwrite = true)
        }
        return "Downloads/StorePOS/$displayName"
    }
}
