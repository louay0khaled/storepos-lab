package com.louay.storepos.data.repo

import androidx.room.withTransaction
import com.louay.storepos.data.local.AppDatabase
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.session.SettingsRepository
import com.louay.storepos.util.DataChangeBus
import kotlinx.coroutines.flow.first

/**
 * 1.5 flow sprint: the built-in demo data set.
 *
 * Why it exists (committee finding): a fresh trial opened on an EMPTY
 * shop — a wall of zeros and an empty POS — so the 3-day trial died
 * before the product could prove anything. A new install whose
 * catalogue is genuinely empty now receives a small, familiar Syrian
 * demo set (6 staple products + one debtor customer with one partly
 * paid credit sale), so the first session can sell, collect and print
 * within a minute.
 *
 * Isolation contract: the seeder is the ONLY writer of these rows; the
 * exact row ids are recorded in SettingsRepository (DEMO_RECORD) at
 * seed time; [deleteDemoData] removes exactly those rows — stock of
 * the demo sale is restored, its payments/debt/invoice/items are
 * removed inside one transaction — and nothing else in the books is
 * touched. The dashboard badges the state («بيانات تجريبية») and the
 * deletion is one tap. The set never re-seeds after the decision was
 * taken (seeded, skipped because a real catalogue exists, or deleted).
 *
 * 1.5.1 resurrection fix: the decision is persisted BEFORE any row is
 * inserted ([SettingsRepository.markDemoSeedStarted]) and the whole
 * seed (products + customer + demo sale) runs inside ONE Room
 * transaction — it lands complete or not at all. The pre-1.5.1 order
 * (record written last, no transaction) could die mid-seed — e.g. at
 * the demo checkout — leaving live demo rows behind an untaken
 * decision; emptying the shop by hand then re-triggered seeding and
 * the deleted set «came back».
 */
class DemoDataSeeder(
    private val db: AppDatabase,
    private val storeRepository: StoreRepository,
    private val salesRepository: SalesRepository,
    private val settingsRepository: SettingsRepository,
    private val dataChangeBus: DataChangeBus
) {

    private data class DemoProduct(
        val name: String,
        val unit: String,
        val purchasePrice: Double,
        val sellPrice: Double,
        val stock: Double
    )

    companion object {
        private val PRODUCTS = listOf(
            DemoProduct("سكر المونة", "كغ", 21_000.0, 25_500.0, 34.0),
            DemoProduct("زيت دوّار الشمس", "ل", 22_000.0, 26_500.0, 19.0),
            DemoProduct("رز الشعلان", "كغ", 15_500.0, 18_750.0, 27.0),
            DemoProduct("حليب مجفف", "علبة", 35_000.0, 41_500.0, 8.0),
            DemoProduct("صابون غار حلبي", "حبة", 6_200.0, 8_500.0, 52.0),
            DemoProduct("شاي الغزالين", "علبة", 26_500.0, 32_000.0, 12.0)
        )
        private const val CUSTOMER_NAME = "أبو سامر — زبون تجريبي"
        /** The demo credit sale: milk + soap = 50,000, of which 5,000 paid → 45,000 owed. */
        private const val DEMO_PAID = 5_000.0
    }

    /**
     * Seeds the set when (and only when) the decision was never taken
     * AND the shop is genuinely empty. When a real catalogue already
     * exists, records the decision as skipped so the check never runs
     * again. Safe to call on every shell entry.
     */
    suspend fun seedIfNeeded() {
        if (settingsRepository.demoSeeded.first()) return
        val products = storeRepository.observeProductCount().first()
        val customers = storeRepository.observeCustomerCount().first()
        if (products > 0 || customers > 0) {
            settingsRepository.markDemoSeedSkipped()
            return
        }
        // 1.5.1: the DECISION lands first, before a single row exists —
        // from here on the set can never resurrect, whatever happens.
        settingsRepository.markDemoSeedStarted()
        // …and the seed itself is atomic: products + customer + the
        // demo sale commit together or roll back together, so the
        // books never hold a half-seeded set.
        val (productIds, customerId, invoiceId) = db.withTransaction {
            val ids = PRODUCTS.map { demo ->
                storeRepository.addProduct(
                    ProductEntity(
                        name = demo.name,
                        unit = demo.unit,
                        purchasePrice = demo.purchasePrice,
                        sellPrice = demo.sellPrice
                    ),
                    initialQuantity = demo.stock
                )
            }
            val custId = storeRepository.addCustomer(
                CustomerEntity(name = CUSTOMER_NAME, phone = "")
            )
            val customer = storeRepository.getCustomer(custId)
                ?: throw IllegalStateException("demo customer missing mid-seed")
            // The debtor: one partly-paid credit sale (milk ×1 + soap ×1).
            val byName = PRODUCTS.zip(ids).toMap()
            val milk = PRODUCTS.first { it.name == "حليب مجفف" }
            val soap = PRODUCTS.first { it.name == "صابون غار حلبي" }
            val invId = salesRepository.checkout(
                lines = listOf(
                    CartLine(
                        productId = byName.getValue(milk),
                        productName = milk.name,
                        unit = milk.unit,
                        unitPrice = milk.sellPrice,
                        quantity = 1.0
                    ),
                    CartLine(
                        productId = byName.getValue(soap),
                        productName = soap.name,
                        unit = soap.unit,
                        unitPrice = soap.sellPrice,
                        quantity = 1.0
                    )
                ),
                customer = customer,
                paymentMode = PaymentModes.PARTIAL,
                paidInput = DEMO_PAID
            )
            Triple(ids, custId, invId)
        }
        settingsRepository.markDemoSeeded(
            record = productIds.joinToString(",") + "|" + customerId + "|" + invoiceId
        )
    }

    /**
     * One-tap deletion of exactly the seeded rows (see the class doc).
     * Stock the demo sale drew is returned to the demo products first,
     * then the products themselves are deleted through the repository
     * (which also clears their inventory rows), so no orphan stock of a
     * deleted product can survive.
     */
    suspend fun deleteDemoData() {
        val record = settingsRepository.demoRecord.first()
        if (record == null) {
            settingsRepository.markDemoDeleted()
            return
        }
        val parts = record.split("|")
        val productIds = parts.getOrNull(0)
            ?.split(",")?.mapNotNull { it.trim().toLongOrNull() } ?: emptyList()
        val customerId = parts.getOrNull(1)?.toLongOrNull() ?: -1L
        val invoiceId = parts.getOrNull(2)?.toLongOrNull() ?: -1L
        if (invoiceId > 0) {
            db.withTransaction {
                val items = db.invoiceItemDao().getByInvoice(invoiceId)
                for (item in items) {
                    // Variant pools are separate stock; the demo sale
                    // never uses variants, so only the product pool is
                    // restored here.
                    if (item.variantId == null) {
                        val current = db.inventoryDao().getQuantity(item.productId) ?: 0.0
                        db.inventoryDao().setQuantity(item.productId, current + item.quantity)
                    }
                }
                db.invoiceItemDao().deleteByInvoice(invoiceId)
                db.paymentDao().deleteByInvoice(invoiceId)
                db.debtDao().deleteByInvoice(invoiceId)
                db.invoiceDao().deleteById(invoiceId)
            }
        }
        if (customerId > 0) {
            storeRepository.getCustomer(customerId)?.let { storeRepository.deleteCustomer(it) }
        }
        for (id in productIds) {
            storeRepository.getProduct(id)?.let { storeRepository.deleteProduct(it) }
        }
        settingsRepository.markDemoDeleted()
        dataChangeBus.ping()
    }
}
