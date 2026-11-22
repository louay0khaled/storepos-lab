package com.louay.storepos.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Units supported by the shop (Arabic display values stored as-is). */
object Units {
    const val BOX = "علبة"
    const val KILO = "كيلو"
    const val PIECE = "قطعة"
    val ALL = listOf(BOX, KILO, PIECE)
}

object PaymentModes {
    const val FULL = "FULL"       // paid in full
    const val PARTIAL = "PARTIAL" // partially paid, remainder is debt
    const val CREDIT = "CREDIT"   // nothing paid, full amount is debt

    /** Arabic display label for a stored mode (sales lists and Excel exports). */
    fun label(mode: String): String = when (mode) {
        FULL -> "مدفوع كاملًا"
        PARTIAL -> "دفع جزئي"
        CREDIT -> "آجل"
        else -> mode
    }
}

/**
 * Invoice currency codes (DB v7, app v1.2-dev.3). SYP (old lira) is the
 * canonical accounting currency — every total/paid/remaining in the DB is
 * SYP regardless of this code; USD only marks that the invoice was ISSUED
 * in dollars, with the captured rates + its USD total snapshotted on the
 * invoice itself (see [InvoiceEntity.rateSellOld]). Mirrors the constants
 * in util.Currency (kept string-identical; the data layer does not depend
 * on the util layer for its stored values).
 */
object Currencies {
    const val SYP = "SYP"
    const val USD = "USD"
}

/**
 * Owner-defined product category (v1.6, DB v3 — table #10). Deleting a category
 * only detaches its products (their categoryId is nulled); it never deletes a product.
 * No FK is declared on products.categoryId — the v3 migration SQL is the contract,
 * and detach-on-delete is handled explicitly in StoreRepository.
 */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "0") val createdAt: Long = System.currentTimeMillis()
)

/**
 * One simple, owner-named variant of a product (v1.6, DB v3 — table #11), e.g.
 * «أحمر — L». A variant carries its OWN stock ([quantity]); a product that has
 * variants is stocked exclusively through them. Price overrides are nullable:
 * null falls back to the parent product's price. Its own barcode resolves at
 * the till before the product's barcode. [usdSellPrice] (DB v8) is the
 * variant-level USD peg, mirroring [ProductEntity.usdSellPrice]: when set it
 * overrides the product's price AND its peg; when null the variant falls
 * back to the product's (price, peg) pair as a whole.
 */
@Entity(tableName = "product_variants", indices = [Index("productId"), Index("barcode")])
data class ProductVariantEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val name: String,
    val sellPrice: Double? = null,
    val purchasePrice: Double? = null,
    val barcode: String? = null,
    @ColumnInfo(defaultValue = "0") val quantity: Double = 0.0,
    @ColumnInfo(defaultValue = "0") val createdAt: Long = System.currentTimeMillis(),
    /** USD peg for this variant's sell price (DB v8); null = not pegged. */
    val usdSellPrice: Double? = null,
    /**
     * USD peg for this variant's purchase price (DB v10), mirroring
     * [ProductEntity.usdBuyPrice]: when set it overrides the product's cost
     * AND its peg; when null the variant falls back to the product's
     * (price, peg) pair as a whole.
     */
    val usdBuyPrice: Double? = null
) {
    /** Price actually charged: the variant's own price when set, else the product's. */
    fun effectiveSellPrice(productSellPrice: Double): Double = sellPrice ?: productSellPrice
    fun effectivePurchasePrice(productPurchasePrice: Double): Double =
        purchasePrice ?: productPurchasePrice
}

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val unit: String,
    val purchasePrice: Double,
    val sellPrice: Double,
    val imagePath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** EAN/UPC code scanned at the till (v1.5); null when the product has none. */
    val barcode: String? = null,
    /** Owner-defined category (v1.6); null = uncategorized («بدون فئة»). */
    val categoryId: Long? = null,
    /**
     * USD peg for the sell price (DB v8, app v1.2-dev.6 — owner: prices must
     * FOLLOW the dollar). When set, the effective sell price is resolved AT
     * READ TIME from this base × the current saved quote's sell rate (see
     * util.Currency.effectiveSellPrice), so a rate refresh reprices the whole
     * shop with NO stored row ever rewritten. [sellPrice] stays the manual
     * SYP price and the fallback whenever no usable rate exists; null here =
     * the product is priced manually in SYP exactly as before v8.
     */
    val usdSellPrice: Double? = null,
    /**
     * USD peg for the purchase price (DB v10, app v1.3) — the buy-side
     * mirror of [usdSellPrice]: when set, the effective purchase price is
     * resolved AT READ TIME from this base × the current saved quote's BUY
     * rate (see util.Currency.effectivePurchasePrice), so stock valuation
     * and profit cost snapshots follow the dollar with NO stored row ever
     * rewritten. [purchasePrice] stays the manual SYP price and the
     * fallback whenever no usable rate exists; null here = the product's
     * cost is priced manually in SYP exactly as before v10.
     */
    val usdBuyPrice: Double? = null
)

@Entity(
    tableName = "inventory",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("productId")]
)
data class InventoryEntity(
    @PrimaryKey val productId: Long,
    val quantity: Double
)

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * A supplier the shop buys stock from (DB v6 — table #13). The mirror of
 * [CustomerEntity] on the buying side: purchase invoices snapshot the
 * supplier's name/phone at purchase time, so editing a supplier later never
 * rewrites purchase history.
 */
@Entity(tableName = "suppliers")
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "invoices")
data class InvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serial: String,
    val customerId: Long? = null,
    val customerName: String,
    val customerPhone: String,
    val total: Double,
    val paid: Double,
    val remaining: Double,
    val paymentMode: String,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Issue currency (DB v7): [Currencies.SYP] for every pre-dev.3 invoice
     * and every lira sale; [Currencies.USD] when the sale was rung up in
     * dollars. [total]/[paid]/[remaining] stay SYP-canonical in BOTH cases
     * — the fields below are the frozen display/entry snapshot only.
     */
    @ColumnInfo(defaultValue = "SYP") val currency: String = Currencies.SYP,
    /** Captured SELL-old rate (SYP per $1) at issue time; null on SYP invoices. */
    val rateSellOld: Double? = null,
    /** Captured BUY-old rate at issue time; null on SYP invoices. */
    val rateBuyOld: Double? = null,
    /** The invoice total in its issue currency (USD, cents-rounded); null on SYP invoices. */
    val totalCurrency: Double? = null
) {
    /** True when this invoice was issued in USD (its SYP figures stay canonical). */
    val isUsd: Boolean get() = currency == Currencies.USD
}

@Entity(
    tableName = "invoice_items",
    foreignKeys = [
        ForeignKey(
            entity = InvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("invoiceId"), Index("productId")]
)
data class InvoiceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val productId: Long,
    val productName: String,
    val unit: String,
    val quantity: Double,
    val unitPrice: Double,
    val lineTotal: Double,
    /**
     * Cost snapshot (DB v9): the resolved purchase price (variant's own when
     * set, else the product's) AT SALE TIME, written by checkout. Profit is
     * computed from this snapshot, never from the product's current purchase
     * price, so later price edits never rewrite history. Pre-v9 rows are
     * backfilled by the migration from the then-current prices (best effort).
     */
    @ColumnInfo(defaultValue = "0") val unitCost: Double = 0.0,
    /** Variant snapshot (v1.6): which variant was sold, under its name at sale time. */
    val variantId: Long? = null,
    val variantName: String? = null
) {
    /** Display name used by invoice/PDF/WhatsApp/exports: «product — variant». */
    val displayName: String
        get() = if (variantName.isNullOrBlank()) productName else "$productName — $variantName"
}

/**
 * One purchase invoice (DB v6 — table #14): stock the shop bought IN from a
 * supplier. The mirror of [InvoiceEntity] on the buying side — serial
 * «PUR-0001…», supplier name/phone snapshots, and the same money triple
 * (total / paid / remaining) under the same [PaymentModes]: [remaining] is
 * what the SHOP still owes the supplier. A null [supplierId] is an
 * unregistered supplier («بدون مورّد»); the snapshots still carry the name.
 */
@Entity(tableName = "purchase_invoices")
data class PurchaseInvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serial: String,
    val supplierId: Long? = null,
    val supplierName: String,
    val supplierPhone: String,
    val total: Double,
    val paid: Double,
    val remaining: Double,
    val paymentMode: String,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Issue currency (DB v7), the exact mirror of [InvoiceEntity.currency]:
     * [total]/[paid]/[remaining] stay SYP-canonical; a USD purchase carries
     * the captured rates + its USD total as a frozen snapshot. Item unit
     * costs are stored SYP too (entered in USD × the captured buy rate).
     */
    @ColumnInfo(defaultValue = "SYP") val currency: String = Currencies.SYP,
    /** Captured SELL-old rate (SYP per $1) at purchase time; null on SYP purchases. */
    val rateSellOld: Double? = null,
    /** Captured BUY-old rate at purchase time — the rate USD costs were converted at. */
    val rateBuyOld: Double? = null,
    /** The purchase total in its issue currency (USD, cents-rounded); null on SYP purchases. */
    val totalCurrency: Double? = null
) {
    /** True when this purchase was issued in USD (its SYP figures stay canonical). */
    val isUsd: Boolean get() = currency == Currencies.USD
}

/**
 * One line of a purchase invoice (DB v6 — table #15), mirroring
 * [InvoiceItemEntity]: product/unit snapshots plus [unitCost] — the purchase
 * price per unit AT PURCHASE TIME. Later purchases overwrite the product's
 * live purchasePrice (last purchase price wins), but this snapshot is what
 * keeps old purchase invoices truthful.
 */
@Entity(
    tableName = "purchase_items",
    foreignKeys = [
        ForeignKey(
            entity = PurchaseInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("invoiceId"), Index("productId")]
)
data class PurchaseItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val productId: Long,
    val productName: String,
    val unit: String,
    val quantity: Double,
    val unitCost: Double,
    val lineTotal: Double,
    /** Variant snapshot: which variant was bought in, under its name at purchase time. */
    val variantId: Long? = null,
    val variantName: String? = null
) {
    /** Display name, composed exactly like a sales line: «product — variant». */
    val displayName: String
        get() = if (variantName.isNullOrBlank()) productName else "$productName — $variantName"
}

@Entity(tableName = "payments", indices = [Index("customerId")])
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val invoiceId: Long? = null,
    val amount: Double,
    val createdAt: Long = System.currentTimeMillis(),
    val note: String = ""
)

/**
 * One settlement the SHOP paid a supplier AFTER the purchase (DB v11 —
 * table #16). The exact mirror of [PaymentEntity] on the buying side:
 * a payment is supplier-level money, never invoice-linked — the shared
 * supplier ledger (see data.repo.SupplierLedger) allocates settlements
 * FIFO over the supplier's purchase invoices for display, exactly like
 * customer debt payments. Before this table existed a supplier could
 * never be settled: every payable display froze at purchase time.
 */
@Entity(tableName = "supplier_payments", indices = [Index("supplierId")])
data class SupplierPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplierId: Long,
    val amount: Double,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "debts", indices = [Index("customerId")])
data class DebtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val invoiceId: Long,
    val amount: Double,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String
)

/** Lifecycle states of one AI-assistant action in the audit log (DB v12). */
object AiActionStatus {
    const val EXECUTED = "EXECUTED"
    const val CANCELLED = "CANCELLED"
    const val FAILED = "FAILED"
    const val UNDONE = "UNDONE"
}

/**
 * One AI-assistant WRITE action in the audit log (DB v12 — table #17,
 * AI assistant spec §5). Written for every confirmed, cancelled or failed
 * write-tool proposal the assistant made: [commandText] is the owner's
 * original chat message, [argsJson] the model's proposed arguments
 * VERBATIM (never the app-computed figures — prices and canonical amounts
 * are the app's, and the card/result carry them), [resultSummary] the
 * human Arabic outcome line, and [reversibleJson] the prior values / ids
 * a later undo (Wave 4) needs, null when the tool defines no undo.
 * [relatedId] points at the created/affected row (invoice id for a sale
 * or a print, return-row id for a return). The log ENTERS backups
 * (accountability) — unlike the chat itself, which is never persisted.
 */
@Entity(tableName = "ai_actions")
data class AiActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val commandText: String,
    val toolName: String,
    val argsJson: String,
    val resultSummary: String = "",
    val status: String,
    val reversibleJson: String? = null,
    val relatedId: Long? = null
)

/**
 * One refund event against an existing invoice (v1.5, DB v2 — table #9).
 * [itemsJson] is an org.json array of {productId, name, qty, price} snapshots taken
 * from the invoice lines, so a return stays readable even if the product is later
 * edited or deleted. [total] is the EXACT Σ qty × snapshot unitPrice — a REAL
 * since DB v9 (it was a whole-pound-rounded INTEGER before, which over-refunded
 * fractional-quantity returns on every event).
 */
@Entity(tableName = "returns")
data class ReturnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val customerId: Long? = null,
    val total: Double,
    val itemsJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Cash physically handed back to the customer for this return (v1.8.1, DB v4).
     * This column is the durable record of the return split: at confirm time the
     * refund decomposes into A = debt it extinguishes and B = the excess over the
     * customer's remaining debt, and the cashier CHOOSES how B settles —
     * «ردّ نقدي للزبون الآن» stores B here; «إبقاؤها رصيدًا دائنًا للزبون» stores 0
     * and the shared balance (see CustomerLedger) then carries the −B credit.
     * No separate choice column exists: this value IS the choice, persisted.
     * Rows written before v1.8.1 (and rows restored from older backups) default
     * to 0 — legacy returns land on the visible-credit branch, never hidden.
     */
    @ColumnInfo(defaultValue = "0") val cashRefunded: Double = 0.0
)

/**
 * One PARKED sale (v1.11, DB v5 — table #12): a cart set aside at the till
 * («تعليق البيعة») so the cashier can serve someone else and resume it
 * later. It is NOT a sale: no stock moves, no invoice/payment/debt row is
 * created, and no Dashboard aggregate can see it — the row sits in its own
 * table until it is resumed (loaded back into the cart and consumed) or
 * deleted. [linesJson] is an org.json array of HeldSaleLine snapshots
 * (productId + variantId + qty, plus name snapshots for the resume notice;
 * prices are NOT stored — they re-read live on resume). [totalAtHold] is
 * the cart total at park time, informational only, always labeled
 * «عند التعليق» next to the live figures.
 */
@Entity(tableName = "held_sales")
data class HeldSaleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val label: String = "",
    val customerId: Long? = null,
    val linesJson: String,
    val totalAtHold: Double = 0.0
)

/**
 * Product joined with its live stock quantity and total sold quantity.
 * [quantity] is the EFFECTIVE sellable stock: for a product with variants it is
 * Σ variant quantities (the inventory row is not used); otherwise the inventory
 * row's quantity. [variantCount] > 0 marks a variant-managed product.
 */
data class ProductWithStock(
    val id: Long,
    val name: String,
    val unit: String,
    val purchasePrice: Double,
    val sellPrice: Double,
    /** USD peg carried through the projection (DB v8); null = manual SYP price. */
    val usdSellPrice: Double? = null,
    /** USD buy peg carried through the projection (DB v10); null = manual SYP cost. */
    val usdBuyPrice: Double? = null,
    val imagePath: String?,
    val createdAt: Long,
    val barcode: String? = null,
    val categoryId: Long? = null,
    val variantCount: Int = 0,
    val quantity: Double,
    val soldQty: Double
) {
    val hasVariants: Boolean get() = variantCount > 0
}

/** Ready-made invoice with its items, for detail / PDF / sharing. */
data class InvoiceWithItems(
    val invoice: InvoiceEntity,
    val items: List<InvoiceItemEntity>
)

/** Ready-made purchase invoice with its items, for detail / PDF / sharing. */
data class PurchaseWithItems(
    val purchase: PurchaseInvoiceEntity,
    val items: List<PurchaseItemEntity>
)

// ---------------------------------------------------------------------------
// Dashboard economic-study aggregates (v1.8). Every figure below is produced
// by ONE SQL aggregate query in the DAOs — the dashboard never loads full
// tables to add numbers up in memory.
// ---------------------------------------------------------------------------

/**
 * All money figures for one period [from, to) in a single row.
 * [estimatedProfit] is revenue minus item cost at the DB v9 cost SNAPSHOT
 * (invoice_items.unitCost, frozen at sale time), minus the margin of the
 * period's returns valued at their ORIGINAL invoice lines' snapshots — the
 * returns half is computed in SalesRepository (return items live in JSON),
 * which always replaces the DAO's items-only term with the full formula.
 * Still labeled «ربح تقديري»: pre-v9 rows carry a best-effort backfilled cost.
 */
data class PeriodFigures(
    val revenue: Double,
    val invoiceCount: Int,
    val paymentsCollected: Double,
    val returnsTotal: Double,
    val estimatedProfit: Double
) {
    val averageInvoice: Double get() = if (invoiceCount > 0) revenue / invoiceCount else 0.0
}

/** One row of the dashboard's best-sellers list (aggregated over a period). */
data class TopProductRow(
    val productId: Long,
    val name: String,
    val soldQty: Double,
    val revenue: Double
)

/**
 * Units sold per product over a period (1.5.1, Design A ordering) — the
 * POS grid's most-sold-first sort key, aggregated by
 * [InvoiceItemDao.observeSoldQtyByProduct] with the same semantics as
 * [TopProductRow] (no cancelled-invoice filtering exists in either).
 */
data class ProductSoldQtyRow(
    val productId: Long,
    val soldQty: Double
)

/** One customer who still owes the shop money, biggest debtor first. */
data class DebtorRow(
    val customerId: Long,
    val name: String,
    val balance: Double
)

/**
 * One customer's SIGNED balance under the shared v1.8.1 ledger model
 * (see data.repo.CustomerLedger): positive = the customer owes the shop,
 * negative = the shop owes the customer (رصيد دائن لصالح الزبون). Computed by
 * ONE SQL aggregate in the DAOs; consumers split it into debts vs credits.
 */
data class CustomerBalanceRow(
    val customerId: Long,
    val name: String,
    val balance: Double
)

/**
 * One supplier's SIGNED balance under the shared supplier-ledger model
 * (see data.repo.SupplierLedger): Σ (total − paid) over their purchase
 * invoices − Σ supplier settlements. Positive = the shop still owes the
 * supplier; negative = the shop overpaid (رصيد لنا عند المورّد). Built by
 * [com.louay.storepos.data.repo.PurchaseRepository.observeSupplierBalances]
 * from the ledger, mirroring [CustomerBalanceRow]; consumers split it
 * into payables vs credits. NOT clamped, by design.
 */
data class SupplierBalanceRow(
    val supplierId: Long,
    val name: String,
    val balance: Double
)

/** Purchase figures for one period [from, to): count + total bought in (DB v6). */
data class PurchasePeriodFigures(
    val purchaseCount: Int,
    val purchasesTotal: Double
)

/** Revenue of one local calendar day; [day] is 'yyyy-MM-dd' in local time. */
data class DayRevenueRow(
    val day: String,
    val revenue: Double
)
