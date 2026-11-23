package com.louay.storepos.ui.pos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.CategoryEntity
import com.louay.storepos.data.local.Currencies
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.HeldSaleEntity
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.ProductWithStock
import com.louay.storepos.data.local.Units
import com.louay.storepos.data.repo.CartLine
import com.louay.storepos.data.repo.InsufficientStockException
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.data.session.LicenseStatus
import com.louay.storepos.data.session.PosTileDensity
import com.louay.storepos.data.session.ThermalPrinterSettings
import com.louay.storepos.data.session.canSell
import com.louay.storepos.util.ThermalPrinter
import com.louay.storepos.ui.designsystem.AddButton
import com.louay.storepos.ui.designsystem.AnimatedIconButton
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.AppDialogKind
import com.louay.storepos.ui.designsystem.AppSheet
import com.louay.storepos.ui.designsystem.ArtisanHeaderBand
import com.louay.storepos.ui.designsystem.BarcodeScannerDialog
import com.louay.storepos.ui.designsystem.CustomerFormDialog
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.GridSkeleton
import com.louay.storepos.ui.designsystem.MoneyText
import com.louay.storepos.ui.designsystem.PosProductTile
import com.louay.storepos.ui.designsystem.PosProductTileCompact
import com.louay.storepos.ui.designsystem.PosSearchResultRow
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.ProductImage
import com.louay.storepos.ui.activation.ActivationSheet
import com.louay.storepos.ui.activation.licenseStatusLabel
import com.louay.storepos.ui.auth.IdentityRequiredSheet
import com.louay.storepos.ui.auth.rememberIdentityGate
import com.louay.storepos.ui.designsystem.SandButton
import com.louay.storepos.ui.designsystem.SearchPill
import com.louay.storepos.ui.designsystem.SegmentedGroup
import com.louay.storepos.ui.designsystem.StockChip
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.entranceRise
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.ui.theme.MoneyCardStyle
import com.louay.storepos.ui.theme.ThmanyahShopNameFamily
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.HeldSaleLines
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.RateQuote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What a resume did, for the screen's notice + customer restore (v1.11). */
data class ResumeOutcome(
    val droppedNames: List<String>,
    val reducedNotes: List<String>,
    val customerId: Long?,
    val restoredLines: Int
)

class PosViewModel(
    private val storeRepository: StoreRepository,
    private val salesRepository: SalesRepository
) : ViewModel() {

    // Upstreams hardened with the crash trap: a DAO throw emits the safe default and
    // records evidence instead of surfacing as an uncaught exception via stateIn.
    // 1.5-A1: loading ≠ empty, and a products failure is a DISTINCT error
    // state — the screen must never read «still loading» or «load failed»
    // as «لا منتجات بعد».
    val productsLoaded = MutableStateFlow(false)
    val productsError = MutableStateFlow<String?>(null)

    val products: StateFlow<List<ProductWithStock>> = storeRepository.observeProductsWithStock()
        .onEach {
            productsLoaded.value = true
            productsError.value = null
        }
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "pos_products")
            productsError.value = "تعذّر تحميل المنتجات"
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = storeRepository.observeCustomers()
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "pos_customers")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = storeRepository.observeCategories()
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "pos_categories")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Every variant of every product — feeds the picker and variant-barcode resolution. */
    val variants: StateFlow<List<ProductVariantEntity>> = storeRepository.observeAllVariants()
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "pos_variants")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val query = MutableStateFlow("")

    /**
     * The current quote's SELL-old rate, fed by the screen (dev.6 USD peg):
     * null whenever the USD master switch is off or no quote was fetched.
     * Cart lines are priced through [priceFor] — pegged products resolve
     * from their USD base at THIS rate at add time and snapshot into the
     * line; a later refresh reprices future adds only, never a line
     * already in the cart.
     */
    val sellRate = MutableStateFlow<Double?>(null)

    /** The price a new cart line snapshots for this (product, variant) pool. */
    private fun priceFor(product: ProductWithStock, variant: ProductVariantEntity?): Double =
        Currency.effectiveSellPrice(product, variant, sellRate.value)

    /** Selected category chip (null = الكل). */
    val categoryFilter = MutableStateFlow<Long?>(null)

    // 1.5.1 (Design A ordering, committee §1.5): units sold per product
    // over the last 30 days — the grid's default sort key. The window is
    // captured ONCE at ViewModel creation (a POS session is short-lived;
    // the +1 day on [soldTo] keeps «today» inside the window all day).
    // Hardened like every other upstream here: a failure emits the empty
    // map (ordering degrades to A–Z) and records evidence, never a crash.
    private val soldFrom = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
    private val soldTo = System.currentTimeMillis() + 24L * 60 * 60 * 1000
    val soldQty30d: StateFlow<Map<Long, Double>> =
        salesRepository.observeSoldQtyByProduct(soldFrom, soldTo)
            .catch { e ->
                if (e is CancellationException) throw e
                CrashTrap.recordNonFatal(e, "pos_sold_qty")
                emit(emptyMap())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Live-filtered product grid (filtering lives here, not in composition). */
    val visibleProducts: StateFlow<List<ProductWithStock>> =
        combine(products, query, categoryFilter, soldQty30d) { all, q, categoryId, sold ->
            var result = all
            if (categoryId != null) result = result.filter { it.categoryId == categoryId }
            if (q.isNotBlank()) {
                val needle = q.trim()
                result = result.filter {
                    it.name.contains(needle, ignoreCase = true) ||
                        (it.barcode != null && it.barcode == needle)
                }
            } else {
                // Default order (no search): most-sold (30d) first, then
                // A–Z — the day's staples sit on the first screen. Search
                // keeps the DAO order above, unchanged.
                result = result.sortedWith(
                    compareByDescending<ProductWithStock> { sold[it.id] ?: 0.0 }
                        .thenBy { it.name }
                )
            }
            result
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cart = MutableStateFlow<List<CartLine>>(emptyList())

    val cartTotal: StateFlow<Double> = cart.map { lines -> lines.sumOf { it.lineTotal } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val cartItemCount: StateFlow<Int> = cart.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** Stepper increment: whole units, half a kilo for weight-based products. */
    fun stepFor(unit: String): Double = if (unit == Units.KILO) 0.5 else 1.0

    /** Quantity of ONE stock pool in the cart — lines are keyed by (productId, variantId). */
    fun quantityInCart(productId: Long, variantId: Long? = null): Double =
        cart.value.firstOrNull { it.productId == productId && it.variantId == variantId }
            ?.quantity ?: 0.0

    /** Total quantity of a product across all its cart lines (tile badge for variant products). */
    fun productQuantityInCart(productId: Long): Double =
        cart.value.filter { it.productId == productId }.sumOf { it.quantity }

    /**
     * Sets a line's quantity, clamped to the pool's live stock (the variant's own
     * quantity for a variant line, the product's stock otherwise); zero removes
     * the line. Same (product, variant) merges; different variants stay separate.
     */
    fun setQuantity(product: ProductWithStock, variant: ProductVariantEntity?, quantity: Double) {
        val available = variant?.quantity ?: product.quantity
        val clamped = quantity.coerceIn(0.0, available)
        val current = cart.value.toMutableList()
        val index = current.indexOfFirst {
            it.productId == product.id && it.variantId == variant?.id
        }
        if (clamped <= 0.0) {
            if (index >= 0) current.removeAt(index)
        } else if (index >= 0) {
            current[index] = current[index].copy(quantity = clamped)
        } else {
            current += CartLine(
                productId = product.id,
                productName = product.name,
                unit = product.unit,
                unitPrice = priceFor(product, variant),
                quantity = clamped,
                variantId = variant?.id,
                variantName = variant?.name
            )
        }
        cart.value = current
    }

    fun addOne(product: ProductWithStock, variant: ProductVariantEntity? = null) {
        setQuantity(
            product, variant,
            quantityInCart(product.id, variant?.id) + stepFor(product.unit)
        )
    }

    fun removeLine(productId: Long, variantId: Long? = null) {
        cart.value = cart.value.filterNot { it.productId == productId && it.variantId == variantId }
    }

    /**
     * Post-sale thermal auto-print (v1.6): fire-and-forget on the VM scope (which
     * outlives the navigation to the invoice screen). Printing problems are
     * reported through [onError] and never affect the completed sale.
     */
    fun autoPrintThermal(
        context: android.content.Context,
        invoiceId: Long,
        settings: ThermalPrinterSettings,
        storeName: String,
        storePhone: String,
        logo: android.graphics.Bitmap? = null,
        displayUnit: DisplayUnit = DisplayUnit.OLD,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            val invoiceData = salesRepository.loadInvoice(invoiceId) ?: return@launch
            // 1.4-dev.7 surface unification: the receipt carries the
            // shared ledger's PINNED remaining for this invoice (a
            // customer carrying floatable credit can have part of a
            // fresh credit invoice covered by the pool) plus the derived
            // display-paid — the same figures InvoiceScreen shows a
            // moment later. A fresh invoice has no returns yet.
            val customerId = invoiceData.invoice.customerId
            val liveRemaining = if (customerId != null) {
                salesRepository.loadCustomerLedger(customerId).remainingFor(invoiceId)
            } else {
                invoiceData.invoice.remaining
            }
            ThermalPrinter.printInvoice(
                context.applicationContext, settings, invoiceData, storeName, storePhone,
                remainingOverride = liveRemaining,
                logo = logo,
                paidOverride = invoiceData.invoice.total - liveRemaining,
                displayUnit = displayUnit
            ).onFailure { e -> onError(e.message ?: "فشلت الطباعة الحرارية") }
        }
    }

    fun clearCart() {
        cart.value = emptyList()
    }

    /**
     * 1.5 Stage C (clear-cart undo): replaces the cart wholesale with a
     * snapshot taken just before a clear. In-memory only — no
     * repository call exists or is needed for cart state.
     */
    fun restoreCart(lines: List<CartLine>) {
        cart.value = lines
    }

    /**
     * 1.5 Stage C (direct-cash guard): display names of cart lines whose
     * requested quantity exceeds the LIVE stock of their pool (the
     * variant's own quantity for a variant line, the product's
     * otherwise) — the pre-flight mirror of the verification
     * SalesRepository.checkout performs (which throws
     * InsufficientStockException). Empty means the cart can complete
     * as-is. Reads only the flows this ViewModel already collects.
     */
    fun stockShortages(): List<String> {
        val requestedByKey = cart.value.groupBy { it.stockKey }
            .mapValues { entry -> entry.value.sumOf { it.quantity } }
        val shortages = ArrayList<String>()
        for ((key, requested) in requestedByKey) {
            val product = products.value.firstOrNull { it.id == key.productId }
            val available = if (key.variantId != null) {
                variants.value.firstOrNull { it.id == key.variantId }?.quantity ?: 0.0
            } else {
                product?.quantity ?: 0.0
            }
            if (requested > available + 0.0001) {
                val line = cart.value.firstOrNull { it.stockKey == key }
                shortages += (line?.displayName ?: product?.name ?: "")
            }
        }
        return shortages
    }

    // ---- Held sales (v1.11): park the cart, serve someone else, resume. ----

    val heldSales: StateFlow<List<HeldSaleEntity>> = salesRepository.observeHeldSales()
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "pos_held_sales")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Parks the current cart under [label] (blank → the attached customer's
     * name, which the screen pre-fills). A hold is NOT a sale: the
     * repository writes only a held_sales row — stock, ledger and
     * Dashboard never see it. The cart clears for the next customer.
     */
    fun holdSale(label: String, customer: CustomerEntity?, onDone: () -> Unit) {
        val lines = cart.value
        if (lines.isEmpty()) return
        viewModelScope.launch {
            salesRepository.holdSale(
                label = label.ifBlank { customer?.name ?: "" },
                customerId = customer?.id,
                lines = lines
            )
            clearCart()
            onDone()
        }
    }

    /**
     * Loads a parked sale back into the cart and consumes its record.
     * Lines whose product (or variant) was deleted while parked are
     * DROPPED and named in the outcome (from their snapshots); quantities
     * resume as held but clamp to the pool's CURRENT stock (a clamp is
     * reported, never silent); prices are read LIVE — the held total was
     * informational only. The caller guarantees the cart's fate was the
     * cashier's explicit choice (empty, or replace-after-warning).
     */
    fun resumeHeld(held: HeldSaleEntity): ResumeOutcome {
        val heldLines = HeldSaleLines.parse(held.linesJson)
        val dropped = ArrayList<String>()
        val reduced = ArrayList<String>()
        val restored = ArrayList<CartLine>()
        for (line in heldLines) {
            val snapshotName = line.displayName.ifBlank { "منتج محذوف" }
            val product = products.value.firstOrNull { it.id == line.productId }
            if (product == null) {
                dropped += snapshotName
                continue
            }
            val variant = line.variantId?.let { variantId ->
                variants.value.firstOrNull { it.id == variantId && it.productId == product.id }
            }
            if (line.variantId != null && variant == null) {
                dropped += snapshotName
                continue
            }
            val available = variant?.quantity ?: product.quantity
            if (available <= 0.0) {
                dropped += "$snapshotName (نفدت كميته)"
                continue
            }
            val qty = minOf(line.qty, available)
            if (qty < line.qty - 0.0001) {
                reduced += "$snapshotName: من ${Numbers.qty(line.qty)} إلى ${Numbers.qty(qty)}"
            }
            restored += CartLine(
                productId = product.id,
                productName = product.name,
                unit = product.unit,
                unitPrice = priceFor(product, variant),
                quantity = qty,
                variantId = variant?.id,
                variantName = variant?.name
            )
        }
        cart.value = restored
        viewModelScope.launch { salesRepository.deleteHeldSale(held) }
        return ResumeOutcome(dropped, reduced, held.customerId, restored.size)
    }

    /** Discards a parked sale for good (explicit delete in the held list). */
    fun deleteHeld(held: HeldSaleEntity) {
        viewModelScope.launch { salesRepository.deleteHeldSale(held) }
    }

    /** Quick-add inside checkout: inserts the customer and hands it back for auto-selection. */
    fun addCustomer(name: String, phone: String, onCreated: (CustomerEntity) -> Unit) {
        viewModelScope.launch {
            val customer = CustomerEntity(name = name, phone = phone)
            val id = storeRepository.addCustomer(customer)
            onCreated(customer.copy(id = id))
        }
    }

    fun checkout(
        customer: CustomerEntity?,
        paymentMode: String,
        paidInput: Double,
        onResult: (Result<Long>) -> Unit,
        currency: String = Currencies.SYP,
        rateSellOld: Double? = null,
        rateBuyOld: Double? = null,
        totalCurrency: Double? = null,
        buyOldRate: Double? = null
    ) {
        viewModelScope.launch {
            val result = runCatching {
                salesRepository.checkout(
                    cart.value, customer, paymentMode, paidInput,
                    currency = currency,
                    rateSellOld = rateSellOld,
                    rateBuyOld = rateBuyOld,
                    totalCurrency = totalCurrency,
                    buyOldRate = buyOldRate
                )
            }
            if (result.isSuccess) clearCart()
            onResult(result)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosScreen(
    container: AppContainer,
    onCheckoutDone: (Long) -> Unit,
    // Slice-01 E: the «لا منتجات بعد» empty state's exit. Optional and
    // host-wired exactly like DashboardScreen/InventoryScreen's
    // onAddProduct: the host passes it (Routes.productEdit()) and the
    // empty state grows its «إضافة منتج» action; while the host passes
    // nothing (null) the empty state renders exactly as before — no
    // dead button is ever shown.
    onAddProduct: (() -> Unit)? = null
) {
    // Responsive pass (2026-10-30): tile columns follow the shared
    // width model (2 phones / 3 medium / 4+ tablets); tile geometry
    // itself is unchanged (POS tiles keep the inventory card geometry).
    val posSizeClass = com.louay.storepos.ui.theme.rememberSizeClass()
    val posWindowWidth = com.louay.storepos.ui.theme.rememberWindowWidthDp()
    val posColumns = com.louay.storepos.ui.theme.gridColumns(posSizeClass, posWindowWidth)
    // 1.5.1 (Design A, committee §6 T4): tile density from Settings →
    // Appearance. COMPACT (the default) uses the POS-only column count
    // (posGridColumns — the shared gridColumns above stays untouched
    // for Inventory); COMFORTABLE keeps the rich tile + gridColumns
    // exactly as shipped in 1.5.
    val posDensity by container.settingsRepository.posTileDensity
        .collectAsStateWithLifecycle(initialValue = PosTileDensity.COMPACT)
    val compactPos = posDensity == PosTileDensity.COMPACT
    val effectivePosColumns = if (compactPos) {
        com.louay.storepos.ui.theme.posGridColumns(posSizeClass, posWindowWidth)
    } else {
        posColumns
    }
    // Tablet 1.0 (experimental, 2026-11-18 committee): on Expanded
    // windows the POS goes two-pane — the product column keeps every
    // behaviour above, and a permanent cart panel (TabletCartPanel)
    // replaces the peek bar: cart, total and payment are always
    // visible, and the two-tap cash sale is preserved verbatim
    // (tile tap → the panel's «نقدي» runs the same directCashCheckout).
    val tabletPos = posSizeClass == com.louay.storepos.ui.theme.SizeClass.Expanded
    val viewModel: PosViewModel = viewModel(factory = viewModelFactory {
        initializer { PosViewModel(container.storeRepository, container.salesRepository) }
    })
    val allProducts by viewModel.products.collectAsStateWithLifecycle()
    val productsLoaded by viewModel.productsLoaded.collectAsStateWithLifecycle()
    val productsError by viewModel.productsError.collectAsStateWithLifecycle()
    val products by viewModel.visibleProducts.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val allVariants by viewModel.variants.collectAsStateWithLifecycle()
    val categoryFilter by viewModel.categoryFilter.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val total by viewModel.cartTotal.collectAsStateWithLifecycle()
    val itemCount by viewModel.cartItemCount.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    val thermalSettings by container.settingsRepository.thermalPrinter
        .collectAsStateWithLifecycle(initialValue = ThermalPrinterSettings())
    // v1.2-dev.3 — dual currency: the effective quote exists ONLY when the
    // Settings master switch is on AND a rate was actually fetched. Every
    // USD surface below keys off this one value; null = exactly dev.2.
    val usdEnabled by container.settingsRepository.usdEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val lastRateQuote by container.settingsRepository.lastRateQuote
        .collectAsStateWithLifecycle(initialValue = null)
    val rateQuote: RateQuote? = if (usdEnabled) lastRateQuote else null
    // Owner logo for the thermal auto-print (v1.9); decoded off-thread once
    // per logo change, null when no logo is set.
    val logoBitmap by produceState<android.graphics.Bitmap?>(null, session?.logoPath) {
        val path = session?.logoPath
        value = if (path.isNullOrBlank()) null
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            container.imageStore.loadLogoBitmap(path)
        }
    }
    // Precomputed once per cart change — tiles must not scan the cart on every recomposition.
    val cartQtyByProduct = remember(cart) {
        cart.groupBy { it.productId }.mapValues { entry -> entry.value.sumOf { it.quantity } }
    }
    val variantsByProduct = remember(allVariants) { allVariants.groupBy { it.productId } }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var sheetOpen by remember { mutableStateOf(false) }
    // Subscription gate (activation system): selling locks when the trial
    // ends without a monthly code. Everything else on this screen — and in
    // the app — stays usable; only the two checkout actions consult this.
    val licenseStatus by container.licenseManager.state.collectAsStateWithLifecycle()
    val identityGate = rememberIdentityGate()
    var showActivation by remember { mutableStateOf(false) }
    var qtyEditProduct by remember { mutableStateOf<ProductWithStock?>(null) }
    // Entrance animation memory (v1.7): tile keys that already animated once.
    val seenTileKeys = remember { mutableSetOf<Any>() }
    var pickerProduct by remember { mutableStateOf<ProductWithStock?>(null) }

    // Continuous barcode scanning: decoded codes merge into the cart exactly like
    // tile taps (same step + stock cap), with a beep per accepted code.
    val context = LocalContext.current
    var showScanner by remember { mutableStateOf(false) }
    var scanFeedback by remember { mutableStateOf<String?>(null) }
    // v1.10: ADD_TO_CART fires from ONE place — whenever the cart TOTAL
    // grows, whichever path added it (tile tap, stepper, scan, variant
    // picker, quantity editor). The old ToneGenerator beep is retired:
    // the scanner dialog plays SCAN, this plays the add "pop".
    var lastCartTotal by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(total) {
        val previous = lastCartTotal
        lastCartTotal = total
        if (previous != null && total > previous) {
            container.soundManager.play(com.louay.storepos.util.SoundEvent.ADD_TO_CART)
        }
    }

    // 1.5.1 (Design A, committee §1.4 — the owner's collapse law): the
    // grid carries state so scroll direction can collapse the header
    // unit (shop card + title + search pill). Direction derives from
    // snapshotFlow deltas against an anchor that only moves once the
    // 24dp hysteresis is crossed, so the chrome never flickers at the
    // threshold; a live search or the very top force it visible.
    val gridState = rememberLazyGridState()
    var headerVisible by remember { mutableStateOf(true) }
    var lastScrollPos by remember { mutableStateOf(0) }
    LaunchedEffect(gridState, query) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val pos = index * 100_000 + offset
                when {
                    query.isNotBlank() || (index == 0 && offset == 0) -> {
                        headerVisible = true
                        lastScrollPos = pos
                    }
                    pos - lastScrollPos > 24 -> {
                        headerVisible = false
                        lastScrollPos = pos
                    }
                    lastScrollPos - pos > 24 -> {
                        headerVisible = true
                        lastScrollPos = pos
                    }
                }
            }
    }

    // 1.5.1 (committee §1.2/§1.3): last-added + undo for the peek bar.
    // [lastAdded] pairs the added line's display name with the cart AS
    // IT WAS BEFORE the add — undo restores that snapshot wholesale
    // through the same restoreCart the clear-cart undo uses. The diff
    // watches for a brand-new line or a quantity increase only, so
    // steppers-down, clears and checkouts never arm the undo.
    var lastAdded by remember { mutableStateOf<Pair<String, List<CartLine>>?>(null) }
    var prevCart by remember { mutableStateOf<List<CartLine>>(emptyList()) }
    LaunchedEffect(cart) {
        val addedLine = cart.firstOrNull { n ->
            prevCart.none { o -> o.productId == n.productId && o.variantId == n.variantId }
        } ?: cart.firstOrNull { n ->
            val o = prevCart.firstOrNull {
                it.productId == n.productId && it.variantId == n.variantId
            }
            o != null && n.quantity > o.quantity
        }
        if (addedLine != null && prevCart != cart) {
            lastAdded = addedLine.displayName to prevCart
        }
        prevCart = cart
    }
    LaunchedEffect(lastAdded) {
        if (lastAdded != null) {
            delay(4000)
            lastAdded = null
        }
    }

    fun tryAdd(product: ProductWithStock, variant: ProductVariantEntity?) {
        val step = viewModel.stepFor(product.unit)
        val inCart = viewModel.quantityInCart(product.id, variant?.id)
        val available = variant?.quantity ?: product.quantity
        if (inCart + step <= available + 0.0001) {
            viewModel.addOne(product, variant)
            val label = variant?.let { "${product.name} — ${it.name}" } ?: product.name
            scanFeedback = "أُضيف: $label — بالسلة ${Numbers.qty(inCart + step)} ${product.unit}"
        } else {
            scanFeedback = "الكمية المتاحة من «${product.name}» لا تكفي"
        }
    }

    /**
     * The ONE tile/row tap behaviour, shared verbatim by the rich tile,
     * the compact tile and the search-result row (extracted in 1.5.1
     * from the grid's inline lambda — behaviour unchanged): variant
     * products open the picker; anything else adds one step while the
     * pool's stock allows it, else names the shortage on the snackbar.
     */
    fun onProductTap(product: ProductWithStock, inCartQty: Double) {
        if (product.hasVariants) {
            pickerProduct = product
        } else {
            val step = viewModel.stepFor(product.unit)
            if (inCartQty + step <= product.quantity + 0.0001) {
                viewModel.addOne(product)
            } else {
                scope.launch {
                    snackbar.showSnackbar("الكمية المتاحة من «${product.name}» لا تكفي")
                }
            }
        }
    }

    fun onScanned(code: String) {
        // Resolution order (v1.6): a VARIANT barcode first, then the product's own.
        val variant = allVariants.firstOrNull { it.barcode != null && it.barcode == code }
        if (variant != null) {
            val product = allProducts.firstOrNull { it.id == variant.productId }
            if (product != null) {
                tryAdd(product, variant)
                return
            }
        }
        val product = allProducts.firstOrNull { it.barcode != null && it.barcode == code }
        if (product == null) {
            scanFeedback = "منتج غير معروف: $code"
            Toast.makeText(context, "منتج غير معروف", Toast.LENGTH_SHORT).show()
            return
        }
        if (product.hasVariants) {
            // The product's own barcode cannot pick a variant — the cashier chooses.
            pickerProduct = product
            showScanner = false
            scanFeedback = null
            return
        }
        tryAdd(product, null)
    }

    // Checkout state (hoisted so it survives the sheet opening/closing)
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var paymentMode by remember { mutableStateOf(PaymentModes.FULL) }
    var paidText by remember { mutableStateOf("") }
    // Slice-01 A (change due): the cash the customer PHYSICALLY handed
    // over, typed in the cart's entry currency exactly like paidText.
    // OPTIONAL — blank means «paid exact», the pre-A behaviour. It is a
    // till/display figure ONLY: it never reaches the repository, is
    // never stored, and the recorded payment stays capped at the amount
    // actually due (see the confirm handler and SalesRepository).
    var tenderedText by remember { mutableStateOf("") }
    // 1.5 Stage C: a completed sale that produced change no longer
    // pauses here — the formatted change text is handed to the invoice
    // screen through container.pendingChangeBanner (rendered there as
    // a non-blocking banner) and navigation is immediate. The old
    // blocking success-step state is gone; nothing is stored anywhere
    // (no tendered/change column exists or is added).
    // v1.2-dev.3 — the cart's ENTRY currency (Currencies.SYP/USD). The USD
    // side is reachable only while a rateQuote exists; if the quote or the
    // master switch disappears mid-cart, the cart falls back to SYP and
    // the typed paid amount (now in the wrong currency) is cleared.
    var cartCurrency by remember { mutableStateOf(Currencies.SYP) }
    LaunchedEffect(rateQuote) {
        // The ViewModel prices new cart lines at this rate (USD peg, dev.6);
        // rateQuote is already null whenever the master switch is off.
        viewModel.sellRate.value = rateQuote?.sellOld
        if (rateQuote == null && cartCurrency != Currencies.SYP) {
            cartCurrency = Currencies.SYP
            paidText = ""
            tenderedText = ""
        }
    }
    var checkoutError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Walk-in rule: partial/credit need a registered customer.
    LaunchedEffect(selectedCustomer) {
        if (selectedCustomer == null && paymentMode != PaymentModes.FULL) {
            paymentMode = PaymentModes.FULL
        }
    }

    // Held sales UI state (v1.11)
    val heldSales by viewModel.heldSales.collectAsStateWithLifecycle()
    var showHoldDialog by remember { mutableStateOf(false) }
    var holdLabel by remember { mutableStateOf("") }
    var showHeldList by remember { mutableStateOf(false) }
    var pendingResume by remember { mutableStateOf<HeldSaleEntity?>(null) }
    var pendingDeleteHeld by remember { mutableStateOf<HeldSaleEntity?>(null) }
    var resumeNotice by remember { mutableStateOf<String?>(null) }
    val heldLineCounts = remember(heldSales) {
        heldSales.associate { held -> held.id to HeldSaleLines.parse(held.linesJson).size }
    }

    /**
     * Resumes a parked sale into the cart (already cleared or explicitly
     * being replaced), restores its attached customer, and surfaces every
     * dropped/reduced line in a notice — nothing vanishes silently.
     */
    fun doResume(held: HeldSaleEntity) {
        container.soundManager.play(com.louay.storepos.util.SoundEvent.CLICK)
        val outcome = viewModel.resumeHeld(held)
        // The resumed sale's customer (or none) REPLACES the current
        // selection — a customer picked for the discarded cart must not
        // leak onto the resumed sale.
        selectedCustomer = outcome.customerId?.let { customerId ->
            customers.firstOrNull { it.id == customerId }
        }
        showHeldList = false
        val notes = outcome.droppedNames.map { "حُذف من السلة: $it" } +
            outcome.reducedNotes.map { "خُفّضت كميته: $it" }
        if (notes.isNotEmpty()) {
            resumeNotice = notes.joinToString("\n")
        } else {
            scope.launch { snackbar.showSnackbar("تمت استعادة البيعة المعلّقة") }
        }
    }

    // 1.5.1 note: the Stage C clear-cart-with-undo helper retired with
    // the tall cart bar — clearing now lives in the checkout sheet as a
    // plain viewModel.clearCart() (committee §1.3), and the peek bar's
    // «تراجع» covers the accidental-add case instead.

    /**
     * 1.5 Stage C: the guarded DIRECT cash completion behind the cart
     * bar's «نقدي • [total]» button — the cash sale in 2 taps. Reuses
     * the payment sheet confirm's completion call ([PosViewModel.checkout]
     * over SalesRepository.checkout) with the default cash inputs:
     * paymentMode FULL, paid = total, tendered = total (change 0)
     * unless an already-typed [tenderedText] says otherwise. Guards,
     * in order: non-empty cart and not already busy (the button is
     * disabled in both cases; rechecked here), the SAME license gate
     * the sheet path uses (diverts to activation identically), and a
     * live stock pre-check ([PosViewModel.stockShortages]) mirroring
     * checkout's InsufficientStockException verification — any
     * shortage diverts to the payment sheet instead of completing.
     * NO auto-print on this path (the invoice screen offers print).
     * Change due is handed to the invoice banner exactly like the
     * sheet path (Stage C target 2); navigation is immediate either
     * way. The attached customer (normally none at the cart bar; a
     * held-sale resume can attach one) is preserved, exactly as the
     * sheet's FULL confirm would pass it.
     */
    fun directCashCheckout() {
        if (cart.isEmpty() || busy) return
        if (!licenseStatus.canSell) {
            identityGate.run(session?.hasProfile == true) { showActivation = true }
            return
        }
        if (viewModel.stockShortages().isNotEmpty()) {
            checkoutError = null
            sheetOpen = true
            return
        }
        // The sheet confirm's FULL computation, mirrored exactly: the
        // entry currency is the cart's, conversion to canonical SYP
        // happens once at the captured sell rate, and the repository
        // only ever sees SYP money plus the frozen snapshot.
        val quote = rateQuote
        val inUsd = cartCurrency == Currencies.USD && quote != null
        val sellRate = quote?.sellOld
        val displayTotal = if (inUsd) {
            Currency.roundUsd(total / sellRate!!)
        } else total
        // Change due in displayTotal's own space, from the tendered
        // state when one was typed (the FULL applied amount is the
        // total itself, exactly as in the sheet's computation).
        val tenderedInSpace = if (tenderedText.isBlank()) {
            null
        } else if (inUsd) {
            Numbers.parseDecimal(tenderedText)
        } else {
            Currency.fromDisplay(Numbers.parseDecimal(tenderedText), displayUnit)
        }
        val changeInSpace = tenderedInSpace?.let {
            (it - displayTotal).coerceAtLeast(0.0)
        } ?: 0.0
        val changeSnapshot: String? = if (changeInSpace > 0.001) {
            if (inUsd) Currency.moneyUsd(changeInSpace)
            else Currency.displayMoney(changeInSpace, displayUnit)
        } else {
            null
        }
        busy = true
        checkoutError = null
        viewModel.checkout(
            customer = selectedCustomer,
            paymentMode = PaymentModes.FULL,
            paidInput = total,
            currency = if (inUsd) Currencies.USD else Currencies.SYP,
            rateSellOld = if (inUsd) sellRate else null,
            rateBuyOld = if (inUsd) quote?.buyOld else null,
            totalCurrency = if (inUsd) displayTotal else null,
            buyOldRate = quote?.buyOld,
            onResult = { result ->
                busy = false
                result
                    .onSuccess { invoiceId ->
                        // Same sale-complete sound as the sheet path.
                        container.soundManager.play(
                            com.louay.storepos.util.SoundEvent.SALE_COMPLETE
                        )
                        selectedCustomer = null
                        paidText = ""
                        tenderedText = ""
                        paymentMode = PaymentModes.FULL
                        cartCurrency = Currencies.SYP
                        // No thermal auto-print here by design (Stage
                        // C): the invoice screen offers print.
                        if (changeSnapshot != null) {
                            container.pendingChangeBanner.value = changeSnapshot
                        }
                        onCheckoutDone(invoiceId)
                    }
                    .onFailure { e ->
                        container.soundManager.play(
                            com.louay.storepos.util.SoundEvent.ERROR
                        )
                        checkoutError = when (e) {
                            is InsufficientStockException ->
                                "الكمية غير كافية في المخزون للمنتج: ${e.productName}"
                            else -> "فشل إتمام البيع: ${e.message}"
                        }
                        // Surface the failure in the sheet, where the
                        // cashier can adjust lines/quantities.
                        sheetOpen = true
                    }
            }
        )
    }

    // License strip visibility, hoisted in 1.5.1 so the snackbar's
    // bottom padding mirrors the strip EXACTLY (the strip renders
    // inside the Column below; the snackbar sits outside it).
    val showLicenseStrip = when (val s = licenseStatus) {
        is LicenseStatus.Trial -> s.daysLeft <= 1
        is LicenseStatus.Expired -> true
        is LicenseStatus.Active -> false
    }

    Box(Modifier.fillMaxSize()) {
        // Tablet 1.0: the Row only matters on Expanded (the cart panel
        // joins as a second child); on phones the weighted Column is
        // the only child and fills the row exactly as the old
        // full-size Column did.
        Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            // v4 header (the F reference): the caramel band with the
            // floating paper shop card over it — shop name as the title,
            // the date as its caption, and (with a live quote) the rate
            // as small plain text at the card's top-left (dev.4 — the
            // peach chip was retired by owner order). The POS VM exposes
            // no today's-sales figure, so the card carries name + rate
            // instead of inventing data.
            // 1.5.1: the WHOLE unit (band+card, title, search pill)
            // collapses on scroll-down and returns on scroll-up (the
            // owner's law, committee §1.4) — one AnimatedVisibility so
            // the card's 14dp protrusion + the 20dp spacer collapse
            // with it; the category chips below stay sticky, always
            // visible.
            AnimatedVisibility(
                visible = headerVisible,
                enter = expandVertically(tween(220)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(220)) + fadeOut(tween(120))
            ) {
                Column {
            Box(Modifier.fillMaxWidth()) {
                ArtisanHeaderBand(Modifier.fillMaxWidth())
                WarmCard(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        // Header compression (slice-01 H): the card's visual
                        // protrusion below the band drops 24 → 14dp and its
                        // vertical padding 14 → 10dp; the spacer after the
                        // header box shrinks in step (36 → 20dp = 14
                        // protrusion + 6 breathing room, as before).
                        .offset(y = 14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                session?.storeName?.ifBlank { "متجري" } ?: "متجري",
                                style = MaterialTheme.typography.titleLarge,
                                // dev.6: the shop name is the ONE text
                                // in the app set in Thmanyah Black.
                                fontFamily = ThmanyahShopNameFamily,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1
                            )
                            Text(
                                Numbers.formatDate(System.currentTimeMillis()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (rateQuote != null) {
                            // dev.4 (owner: the rate pill was «كبير ومزعج»):
                            // no chip, no background — one small plain
                            // line at the header's top corner. In this
                            // RTL Row the weighted name column pushes it
                            // to the visual LEFT edge, top-aligned.
                            Text(
                                "شراء ${Currency.displayNumber(rateQuote.buyOld, displayUnit)} • مبيع ${Currency.displayNumber(rateQuote.sellOld, displayUnit)} ${Currency.displayUnitLabel(displayUnit)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.align(Alignment.Top)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // 1.5.2 (committee item 3): the in-content «نقطة البيع» LargeTitle
            // duplicated the TopAppBar and its cart-count subtitle duplicates
            // the peek bar — removed; the search follows the header directly.
            // SearchPill + continuous-scan entry point. USB/Bluetooth HID
            // scanners type straight into this field (barcode matches exactly).
            SearchPill(
                query,
                { viewModel.query.value = it },
                placeholder = "ابحث عن منتج أو امسح باركود…",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                onScan = { scanFeedback = null; showScanner = true }
            )
            Spacer(Modifier.height(6.dp))
                }
            }

            // Category pills (owner-defined categories; hidden when none exist)
            if (categories.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 2.dp)
                ) {
                    item(key = "cat_all") {
                        PosCategoryPill(
                            label = "الكل",
                            selected = categoryFilter == null,
                            onClick = { viewModel.categoryFilter.value = null }
                        )
                    }
                    items(categories.size, key = { index -> "cat_${categories[index].id}" }) { index ->
                        val category = categories[index]
                        PosCategoryPill(
                            label = category.name,
                            selected = categoryFilter == category.id,
                            onClick = {
                                viewModel.categoryFilter.value =
                                    if (categoryFilter == category.id) null else category.id
                            }
                        )
                    }
                }
            }

            when {
                productsError != null -> EmptyState(
                    icon = Icons.Filled.ErrorOutline,
                    title = "تعذّر تحميل المنتجات",
                    hint = "حدث خطأ أثناء قراءة المنتجات — أعد فتح الشاشة، وإذا تكرّر فأعد تشغيل التطبيق",
                    modifier = Modifier.weight(1f)
                )
                !productsLoaded -> GridSkeleton(
                    columns = effectivePosColumns,
                    modifier = Modifier.weight(1f)
                )
                allProducts.isEmpty() -> EmptyState(
                    icon = Icons.Filled.PointOfSale,
                    title = "لا منتجات بعد",
                    modifier = Modifier.weight(1f),
                    // Slice-01 E: the exit renders ONLY when the host
                    // wired onAddProduct (EmptyState's action slot needs
                    // both a label and an action; both stay null here
                    // otherwise, leaving the state untouched).
                    actionLabel = if (onAddProduct != null) "إضافة منتج" else null,
                    onAction = onAddProduct,
                    actionIcon = if (onAddProduct != null) Icons.Filled.Add else null
                )
                products.isEmpty() -> EmptyState(
                    icon = Icons.Filled.SearchOff,
                    title = "لا نتائج مطابقة",
                    modifier = Modifier.weight(1f)
                )
                // 1.5.1 (committee §1.5): in COMPACT density a live
                // search renders full-width rows instead of the grid —
                // truncation is impossible there. An empty search still
                // lands on the «لا نتائج مطابقة» state above; COMFORTABLE
                // density always uses the grid.
                compactPos && query.isNotBlank() -> LazyColumn(
                    state = rememberLazyListState(),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(
                        products,
                        key = { _, p -> p.id },
                        contentType = { _, _ -> "pos_search_row" }
                    ) { index, product ->
                        val inCartQty = cartQtyByProduct[product.id] ?: 0.0
                        PosSearchResultRow(
                            product = product,
                            rateQuote = rateQuote,
                            displayUnit = displayUnit,
                            inCartQty = inCartQty,
                            onTap = { onProductTap(product, inCartQty) }
                        )
                        if (index < products.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
                else -> LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(effectivePosColumns),
                    contentPadding = if (compactPos) {
                        PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp)
                    } else {
                        PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp)
                    },
                    horizontalArrangement = Arrangement.spacedBy(if (compactPos) 8.dp else 14.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compactPos) 8.dp else 14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(
                        products,
                        key = { _, p -> p.id },
                        contentType = { _, _ -> "pos_tile" }
                    ) { index, product ->
                        val inCartQty = cartQtyByProduct[product.id] ?: 0.0
                        if (compactPos) {
                            PosProductTileCompact(
                                product = product,
                                rateQuote = rateQuote,
                                displayUnit = displayUnit,
                                inCartQty = inCartQty,
                                modifier = Modifier.entranceRise(product.id, index, seenTileKeys),
                                onTap = { onProductTap(product, inCartQty) },
                                onPlus = { viewModel.addOne(product) },
                                onMinus = {
                                    viewModel.setQuantity(
                                        product, null,
                                        inCartQty - viewModel.stepFor(product.unit)
                                    )
                                },
                                onQtyTap = { qtyEditProduct = product }
                            )
                        } else {
                            PosProductTile(
                                product = product,
                                rateQuote = rateQuote,
                                displayUnit = displayUnit,
                                inCartQty = inCartQty,
                                modifier = Modifier.entranceRise(product.id, index, seenTileKeys),
                                onTap = { onProductTap(product, inCartQty) },
                                onPlus = { viewModel.addOne(product) },
                                onMinus = {
                                    viewModel.setQuantity(
                                        product, null,
                                        inCartQty - viewModel.stepFor(product.unit)
                                    )
                                },
                                onQtyTap = { qtyEditProduct = product }
                            )
                        }
                    }
                }
            }

            // License strip: last trial day or expired — one slim line above
            // the cart bar with the activation entry point.
            if (showLicenseStrip) {
                val expiredStrip = licenseStatus is LicenseStatus.Expired
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (expiredStrip) MaterialTheme.colorScheme.errorContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        )
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        licenseStatusLabel(licenseStatus),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (expiredStrip) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    SandButton(text = "تفعيل", onClick = { identityGate.run(session?.hasProfile == true) { showActivation = true } })
                }
            }

            // Permanent cart dock (Round 2, 2026-11-23: the Square
            // pattern — always-visible cart summary + huge cash button;
            // hold / held-list / clear-cart / currency still live in the
            // checkout sheet, committee §1.3).
            if (!tabletPos) {
            CartSummaryBar(
                itemCount = itemCount,
                total = total,
                rateQuote = rateQuote,
                displayUnit = displayUnit,
                lastAddedName = if (cart.isNotEmpty()) lastAdded?.first else null,
                recentSummary = cart.takeLast(2)
                    .joinToString("  •  ") { "${it.displayName} ×${Numbers.qty(it.quantity)}" }
                    .ifEmpty { null },
                onUndoAdd = lastAdded?.let { added ->
                    {
                        // Clear BEFORE restoring: the restore re-fires
                        // the cart diff, which must not re-arm the undo.
                        lastAdded = null
                        viewModel.restoreCart(added.second)
                    }
                },
                heldCount = heldSales.size,
                onShowHeld = { showHeldList = true },
                onCheckout = {
                    // License gate #1: without an active subscription the
                    // payment-options action opens activation instead of
                    // the checkout sheet. The direct-cash button runs the
                    // identical gate inside directCashCheckout().
                    if (licenseStatus.canSell) {
                        checkoutError = null
                        sheetOpen = true
                    } else {
                        identityGate.run(session?.hasProfile == true) { showActivation = true }
                    }
                },
                onDirectCash = { directCashCheckout() },
                enabled = cart.isNotEmpty(),
                busy = busy
            )
            }
        }
        // Tablet 1.0: the permanent cart panel — sibling of the
        // product column inside the Row (in RTL it lands on the left,
        // the standard mirror for Arabic POS counters).
        if (tabletPos) {
            TabletCartPanel(
                cart = cart,
                total = total,
                itemCount = itemCount,
                displayUnit = displayUnit,
                rateQuote = rateQuote,
                busy = busy,
                onRemoveLine = { line -> viewModel.removeLine(line.productId, line.variantId) },
                onSetLineQuantity = { line, qty ->
                    val product = allProducts.firstOrNull { it.id == line.productId }
                    val variant = line.variantId?.let { variantId ->
                        allVariants.firstOrNull { it.id == variantId }
                    }
                    if (product != null) viewModel.setQuantity(product, variant, qty)
                },
                onClearCart = { viewModel.clearCart() },
                onDirectCash = { directCashCheckout() },
                onCheckout = {
                    // Identical license gate to the peek bar's checkout.
                    if (licenseStatus.canSell) {
                        checkoutError = null
                        sheetOpen = true
                    } else {
                        identityGate.run(session?.hasProfile == true) { showActivation = true }
                    }
                },
                modifier = Modifier.width(360.dp)
            )
        }
        }
        // 1.5.1: the snackbar rides just above the 64dp peek bar (76dp),
        // plus the license strip's height while it is visible (112dp) —
        // the old hard-coded 164dp belonged to the retired tall bar.
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (tabletPos) 16.dp else if (showLicenseStrip) 112.dp else 76.dp)
        )
    }

    // Precise quantity entry (e.g. 2.75 kg) — tap the quantity on a tile
    // stepper. v1.7: the SHARED QuantityEditorDialog (same component as the
    // returns screen); it clamps to live stock exactly like the stepper caps.
    qtyEditProduct?.let { product ->
        com.louay.storepos.ui.designsystem.QuantityEditorDialog(
            initial = viewModel.quantityInCart(product.id),
            unit = product.unit,
            maxQuantity = product.quantity,
            decimal = product.unit == Units.KILO,
            onDismiss = { qtyEditProduct = null },
            onConfirm = { qty ->
                viewModel.setQuantity(product, null, qty)
                qtyEditProduct = null
            }
        )
    }

    if (showScanner) {
        BarcodeScannerDialog(
            continuous = true,
            feedback = scanFeedback,
            onCode = { code -> onScanned(code) },
            onDismiss = { showScanner = false; scanFeedback = null }
        )
    }

    // Variant picker: tapping (or scanning the own barcode of) a variant-managed
    // product lands here — the cashier picks the concrete variant pool.
    pickerProduct?.let { product ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val productVariants = variantsByProduct[product.id].orEmpty()
        AppSheet(
            onDismissRequest = { pickerProduct = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "اختر متغير «${product.name}»",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                productVariants.forEach { variant ->
                    val inCartQty = viewModel.quantityInCart(product.id, variant.id)
                    val outOfStock = variant.quantity <= 0.0
                    WarmCard(
                        onClick = {
                            // 1.5 Stage C: one tap adds AND closes the
                            // picker — no second tap to dismiss.
                            if (!outOfStock) {
                                viewModel.addOne(product, variant)
                                pickerProduct = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    variant.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "السعر: ${Currency.displayMoney(Currency.effectiveSellPrice(product, variant, rateQuote?.sellOld), displayUnit)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (inCartQty > 0.0) {
                                Text(
                                    "بالسلة: ${Numbers.qty(inCartQty)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.size(10.dp))
                            }
                            StockChip(variant.quantity, product.unit)
                        }
                    }
                }
                if (productVariants.isEmpty()) {
                    Text(
                        "لا متغيرات لهذا المنتج",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SandButton(
                    text = "إغلاق",
                    onClick = { pickerProduct = null },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (sheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        AppSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = sheetState
        ) {
            CheckoutSheetContent(
                cart = cart,
                total = total,
                displayUnit = displayUnit,
                cartCurrency = cartCurrency,
                onCartCurrencyChange = { newCurrency ->
                    // A paid amount typed in one currency is meaningless in
                    // the other — switching clears it (never converts silently).
                    cartCurrency = newCurrency
                    paidText = ""
                    tenderedText = ""
                },
                rateQuote = rateQuote,
                customers = customers,
                selectedCustomer = selectedCustomer,
                onSelectCustomer = { selectedCustomer = it },
                paymentMode = paymentMode,
                onPaymentModeChange = { paymentMode = it },
                paidText = paidText,
                onPaidTextChange = { paidText = it },
                tenderedText = tenderedText,
                onTenderedTextChange = { tenderedText = it },
                checkoutError = checkoutError,
                busy = busy,
                onRemoveLine = { line -> viewModel.removeLine(line.productId, line.variantId) },
                imagePaths = remember(allProducts) {
                    allProducts.associate { it.id to it.imagePath }
                },
                onSetLineQuantity = { line, qty ->
                    val product = allProducts.firstOrNull { it.id == line.productId }
                    val variant = line.variantId?.let { variantId ->
                        allVariants.firstOrNull { it.id == variantId }
                    }
                    if (product != null) viewModel.setQuantity(product, variant, qty)
                },
                onAddCustomer = { name, phone ->
                    viewModel.addCustomer(name, phone) { created ->
                        selectedCustomer = created
                        scope.launch { snackbar.showSnackbar("تمت إضافة «${created.name}» واختياره") }
                    }
                },
                // 1.5.1: hold / held-list / clear-cart, moved from the
                // retired tall cart bar into this sheet (committee §1.3).
                onHold = {
                    sheetOpen = false
                    holdLabel = selectedCustomer?.name ?: ""
                    showHoldDialog = true
                },
                onShowHeld = { sheetOpen = false; showHeldList = true },
                heldCount = heldSales.size,
                onClearCart = { viewModel.clearCart(); sheetOpen = false },
                onConfirm = {
                    // v1.2-dev.3: validation happens in the cart's ENTRY
                    // currency (USD when the toggle is on $), conversion to
                    // canonical SYP happens ONCE, here, at the captured sell
                    // rate — the repository only ever sees SYP money plus
                    // the frozen snapshot (see Currency's rounding rule).
                    val quote = rateQuote
                    val inUsd = cartCurrency == Currencies.USD && quote != null
                    val sellRate = quote?.sellOld
                    val displayTotal = if (inUsd) {
                        Currency.roundUsd(total / sellRate!!)
                    } else total
                    // paidText is typed in the ENTRY currency: USD when the
                    // toggle is on $, otherwise the shop's DISPLAY unit.
                    val paidDisplay = when (paymentMode) {
                        PaymentModes.FULL -> displayTotal
                        PaymentModes.PARTIAL -> Numbers.parseDecimal(paidText)
                        else -> 0.0
                    }
                    val paidSyp = when (paymentMode) {
                        PaymentModes.FULL -> total
                        PaymentModes.PARTIAL ->
                            if (inUsd) Currency.usdToSyp(paidDisplay, sellRate!!)
                            else Currency.fromDisplay(paidDisplay, displayUnit)
                        else -> 0.0
                    }
                    // Slice-01 A — change due, computed in displayTotal's
                    // own space (USD when inUsd, canonical OLD lira
                    // otherwise) and SNAPSHOT as formatted text before the
                    // sale runs: after success the cart/currency state is
                    // reset, so the invoice banner reads this string, never
                    // a recomputation. The amount APPLIED to the invoice
                    // is capped at the total here exactly as the
                    // repository caps it again (FULL → total; PARTIAL →
                    // coerceIn(0, total)): any tendered/typed excess
                    // becomes change to hand back, NEVER a bigger
                    // payment, a smaller remaining, or pool credit —
                    // «كل شي لحال» is untouched.
                    val dueInSpace = when (paymentMode) {
                        PaymentModes.FULL -> displayTotal
                        PaymentModes.PARTIAL -> if (inUsd) paidDisplay else paidSyp
                        else -> 0.0
                    }
                    val appliedInSpace = minOf(dueInSpace, displayTotal)
                    val tenderedInSpace = if (tenderedText.isBlank() ||
                        paymentMode == PaymentModes.CREDIT
                    ) {
                        null
                    } else if (inUsd) {
                        Numbers.parseDecimal(tenderedText)
                    } else {
                        Currency.fromDisplay(Numbers.parseDecimal(tenderedText), displayUnit)
                    }
                    val changeInSpace = when {
                        paymentMode == PaymentModes.CREDIT -> 0.0
                        tenderedInSpace != null ->
                            (tenderedInSpace - appliedInSpace).coerceAtLeast(0.0)
                        else -> (dueInSpace - displayTotal).coerceAtLeast(0.0)
                    }
                    val changeSnapshot: String? = if (changeInSpace > 0.001) {
                        if (inUsd) Currency.moneyUsd(changeInSpace)
                        else Currency.displayMoney(changeInSpace, displayUnit)
                    } else {
                        null
                    }
                    when {
                        // License gate #2: a checkout sheet opened before the
                        // status flipped can never complete a sale — it hands
                        // over to activation instead.
                        !licenseStatus.canSell -> {
                            sheetOpen = false
                            identityGate.run(session?.hasProfile == true) { showActivation = true }
                        }
                        paymentMode != PaymentModes.FULL && selectedCustomer == null ->
                            checkoutError = "اختر زبونًا مسجلًا أولًا — الزبون العابر يدفع كاملًا فقط"
                        // Slice-01 A: over-total is no longer an error —
                        // the excess is change due (see changeInSpace
                        // above; the repository still caps the recorded
                        // payment at the total). Only a non-positive
                        // partial payment stays invalid.
                        paymentMode == PaymentModes.PARTIAL && paidSyp <= 0.0 ->
                            checkoutError = "في الدفع الجزئي يجب أن يكون المدفوع أكبر من صفر"
                        else -> {
                            busy = true
                            checkoutError = null
                            viewModel.checkout(
                                selectedCustomer, paymentMode, paidSyp,
                                currency = if (inUsd) Currencies.USD else Currencies.SYP,
                                rateSellOld = if (inUsd) sellRate else null,
                                rateBuyOld = if (inUsd) quote?.buyOld else null,
                                totalCurrency = if (inUsd) displayTotal else null,
                                // DB v10: the LIVE quote's buy rate (any invoice
                                // currency) resolves buy-pegged cost snapshots.
                                buyOldRate = quote?.buyOld,
                                onResult = { result ->
                                busy = false
                                result
                                    .onSuccess { invoiceId ->
                                        // v1.10: the cash-register sound — the sale is real now.
                                        container.soundManager.play(
                                            com.louay.storepos.util.SoundEvent.SALE_COMPLETE
                                        )
                                        sheetOpen = false
                                        selectedCustomer = null
                                        paidText = ""
                                        tenderedText = ""
                                        paymentMode = PaymentModes.FULL
                                        cartCurrency = Currencies.SYP
                                        // Thermal auto-print: fire-and-forget; a printer
                                        // problem can never hold back a completed sale.
                                        if (thermalSettings.configured && thermalSettings.autoPrint) {
                                            viewModel.autoPrintThermal(
                                                context = context,
                                                invoiceId = invoiceId,
                                                settings = thermalSettings,
                                                storeName = session?.storeName ?: "",
                                                storePhone = session?.ownerPhone ?: "",
                                                logo = logoBitmap,
                                                displayUnit = displayUnit
                                            ) { errorMessage ->
                                                Toast.makeText(
                                                    context,
                                                    "الطباعة الحرارية: $errorMessage",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                        // 1.5 Stage C: with change due,
                                        // the formatted snapshot is handed
                                        // to the invoice screen's
                                        // non-blocking banner via the
                                        // container (the old blocking
                                        // success step is gone); navigation
                                        // to the invoice is immediate
                                        // either way.
                                        if (changeSnapshot != null) {
                                            container.pendingChangeBanner.value = changeSnapshot
                                        }
                                        onCheckoutDone(invoiceId)
                                    }
                                    .onFailure { e ->
                                        container.soundManager.play(
                                            com.louay.storepos.util.SoundEvent.ERROR
                                        )
                                        checkoutError = when (e) {
                                            is InsufficientStockException ->
                                                "الكمية غير كافية في المخزون للمنتج: ${e.productName}"
                                            else -> "فشل إتمام البيع: ${e.message}"
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            )
        }
    }

    if (identityGate.sheetVisible) {
        IdentityRequiredSheet(
            container = container,
            onCompleted = { identityGate.onSheetCompleted() },
            onDismissRequest = { identityGate.onSheetDismissed() }
        )
    }

    // ---- Activation sheet (subscription gate for the two checkout actions). ----
    if (showActivation) {
        ActivationSheet(
            manager = container.licenseManager,
            onDismissRequest = { showActivation = false },
            onActivated = { showActivation = false }
        )
    }

    // ---- Hold dialog (v1.11): optional label, prefilled with the customer. ----
    if (showHoldDialog) {
        AppDialog(
            onDismissRequest = { showHoldDialog = false },
            title = "تعليق البيعة",
            confirmText = "تعليق",
            onConfirm = {
                container.soundManager.play(com.louay.storepos.util.SoundEvent.CLICK)
                val customerAtHold = selectedCustomer
                showHoldDialog = false
                viewModel.holdSale(holdLabel, customerAtHold) {
                    scope.launch { snackbar.showSnackbar("تم تعليق البيعة") }
                }
                selectedCustomer = null
                holdLabel = ""
            },
            content = {
                PosFormField(
                    value = holdLabel,
                    onValueChange = { holdLabel = it },
                    label = "اسم البيعة المعلّقة (اختياري)"
                )
            }
        )
    }

    // ---- Held sales list (v1.11): resume or discard each parked cart. ----
    if (showHeldList) {
        val heldSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        AppSheet(
            onDismissRequest = { showHeldList = false },
            sheetState = heldSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "البيعات المعلّقة",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (heldSales.isEmpty()) {
                    Text(
                        "لا توجد بيعات معلّقة حاليًا.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                heldSales.forEach { held ->
                    WarmCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        held.label.ifBlank { "بيعة بدون اسم" },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${Numbers.formatDateTime(held.createdAt)} — " +
                                            "${Numbers.int(heldLineCounts[held.id] ?: 0)} صنف",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "المجموع عند التعليق: ${Currency.displayMoney(held.totalAtHold, displayUnit)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AnimatedIconButton(
                                    onClick = { pendingDeleteHeld = held },
                                    playClick = false
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "حذف البيعة المعلّقة",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            PrimaryButton(
                                text = "استئناف",
                                icon = Icons.Filled.History,
                                onClick = {
                                    if (cart.isEmpty()) doResume(held)
                                    else pendingResume = held
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                SandButton(
                    text = "إغلاق",
                    onClick = { showHeldList = false },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Resume over a NON-empty cart: replace is an explicit choice, never a merge.
    pendingResume?.let { held ->
        AppDialog(
            onDismissRequest = { pendingResume = null },
            title = "السلة الحالية ليست فارغة",
            message = "استئناف «${held.label.ifBlank { "بيعة معلّقة" }}» سيستبدل سلة البيع " +
                "الحالية ويرمي أصنافها (${Numbers.int(cart.size)} صنف). لا دمج تلقائيًا أبدًا.",
            confirmText = "استبدال السلة الحالية",
            onConfirm = {
                pendingResume = null
                doResume(held)
            },
            kind = AppDialogKind.Danger
        )
    }

    // Delete a parked sale: destructive, so it confirms first.
    pendingDeleteHeld?.let { held ->
        AppDialog(
            onDismissRequest = { pendingDeleteHeld = null },
            title = "حذف بيعة معلّقة؟",
            message = "ستُحذف «${held.label.ifBlank { "بيعة بدون اسم" }}» " +
                "(${Currency.displayMoney(held.totalAtHold, displayUnit)} عند التعليق) نهائيًا.",
            confirmText = "حذف",
            onConfirm = {
                container.soundManager.play(com.louay.storepos.util.SoundEvent.CLICK)
                pendingDeleteHeld = null
                viewModel.deleteHeld(held)
                scope.launch { snackbar.showSnackbar("حُذفت البيعة المعلّقة") }
            },
            kind = AppDialogKind.Danger
        )
    }

    // Resume notice: every dropped or reduced line is named — never silent.
    resumeNotice?.let { notice ->
        AppDialog(
            onDismissRequest = { resumeNotice = null },
            title = "تنبيه عند الاستئناف",
            message = notice,
            confirmText = "تم",
            onConfirm = { resumeNotice = null },
            dismissText = null
        )
    }
}

/**
 * Design generalization Round 2 (owner-adopted 2026-11-23): the phone
 * cart dock — the Square pattern from the design lab, in the Expressive
 * skin. The cart is permanently visible at the foot of the POS screen:
 * a recent-lines summary (or the last-added + undo row), the total as
 * the largest figure, an «إتمام البيع» entry to the checkout sheet,
 * and a huge full-width cash button carrying the total in its label —
 * so the two-tap cash sale stays exactly two taps (product, then the
 * big button). All actions run the exact same gated callbacks as the
 * old 64dp peek bar; only the layout changed.
 *
 * While the cart is empty but parked sales exist, the dock instead
 * carries the held-resume affordance («استئناف»).
 */
@Composable
private fun CartSummaryBar(
    itemCount: Int,
    total: Double,
    rateQuote: RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    lastAddedName: String? = null,
    recentSummary: String? = null,
    onUndoAdd: (() -> Unit)? = null,
    heldCount: Int = 0,
    onShowHeld: () -> Unit = {},
    onCheckout: () -> Unit,
    onDirectCash: () -> Unit,
    enabled: Boolean,
    busy: Boolean = false
) {
    // The total pulses when it changes (committee §1.3) — the shared
    // pulse scale, honoring the motion master switch.
    val totalPulse = com.louay.storepos.ui.designsystem.rememberPulseScale(total)
    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (!enabled && heldCount > 0) {
            // Empty cart, parked sales waiting: the whole bar is the
            // resume affordance.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    "لديك بيع معلّق (${Numbers.int(heldCount)})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                PrimaryButton(
                    text = "استئناف",
                    onClick = onShowHeld,
                    modifier = Modifier.height(48.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!enabled) {
                    // Empty cart: one quiet hint line above the
                    // (disabled) pay button.
                    Text(
                        "السلة فارغة — المس صنفًا للبيع",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    // Top line: the last-added + undo row when armed
                    // (the existing behaviour), otherwise the two most
                    // recent cart lines as a quiet summary.
                    if (lastAddedName != null && onUndoAdd != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "أُضيف: $lastAddedName",
                                style = TextStyle(
                                    fontFamily = ThmanyahFamily,
                                    fontSize = 12.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            TextButton(
                                onClick = onUndoAdd,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(
                                    "تراجع",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else if (recentSummary != null) {
                        Text(
                            recentSummary,
                            style = TextStyle(
                                fontFamily = ThmanyahFamily,
                                fontSize = 12.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // Total row: cart cluster (tap opens the checkout
                    // sheet via onCheckout's license gate, as before),
                    // the total as the dock's largest figure, and the
                    // explicit «إتمام البيع» entry to the sheet for
                    // customer / partial / credit sales.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .clickable(enabled = enabled && !busy) { onCheckout() }
                                .padding(end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.ShoppingCart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                if (itemCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            Numbers.int(itemCount),
                                            style = TextStyle(
                                                fontFamily = ThmanyahFamily,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.size(8.dp))
                            Column {
                                Text(
                                    "المجموع",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    Currency.displayMoney(total, displayUnit),
                                    style = TextStyle(
                                        fontFamily = ThmanyahFamily,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = totalPulse
                                        scaleY = totalPulse
                                    }
                                )
                                Currency.secondaryLine(total, displayUnit, rateQuote?.sellOld)
                                    ?.let { secondary ->
                                        Text(
                                            secondary,
                                            style = TextStyle(
                                                fontFamily = ThmanyahFamily,
                                                fontSize = 12.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = onCheckout,
                            enabled = enabled && !busy
                        ) {
                            Text(
                                "إتمام البيع",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                // The dominant action: the huge full-width DIRECT cash
                // completion — «نقدي • [total]» keeps the total inside
                // the label (committee §1.3), so the 2-tap cash sale
                // reads exactly what will be charged. It runs the same
                // license-gated directCashCheckout as before.
                Button(
                    onClick = onDirectCash,
                    enabled = enabled && !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        if (enabled) "نقدي • ${Currency.displayMoney(total, displayUnit)}" else "نقدي",
                        style = TextStyle(
                            fontFamily = ThmanyahFamily,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
/**
 * Tablet 1.0 (experimental): the permanent cart panel shown instead of
 * the peek bar on Expanded windows. Everything is wired to the exact
 * same view-model operations and checkout paths as the phone flow:
 * «نقدي» runs the screen's directCashCheckout (the two-tap cash sale,
 * unchanged), and «إتمام البيع» opens the existing checkout sheet for
 * customer / partial / credit sales. The total is the largest figure
 * on the panel and never scrolls away; the payment buttons are pinned
 * below it, outside the lines list.
 */
@Composable
private fun TabletCartPanel(
    cart: List<CartLine>,
    total: Double,
    itemCount: Int,
    displayUnit: DisplayUnit,
    rateQuote: RateQuote?,
    busy: Boolean,
    onRemoveLine: (CartLine) -> Unit,
    onSetLineQuantity: (CartLine, Double) -> Unit,
    onClearCart: () -> Unit,
    onDirectCash: () -> Unit,
    onCheckout: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        tonalElevation = 2.dp,
        shadowElevation = 4.dp,
        modifier = modifier.fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "سلة البيع",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (itemCount > 0) {
                    Text(
                        "${Numbers.int(itemCount)} صنف",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onClearCart, enabled = cart.isNotEmpty()) {
                    Icon(
                        Icons.Filled.DeleteSweep,
                        contentDescription = "تفريغ السلة",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            HorizontalDivider()
            if (cart.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "السلة فارغة — اضغط أي منتج لإضافته",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(cart, key = { line -> "${line.productId}-${line.variantId}" }) { line ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    line.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2
                                )
                                Text(
                                    "${Currency.displayMoney(line.unitPrice, displayUnit)} × " +
                                        "${Numbers.qty(line.quantity)} = " +
                                        Currency.displayMoney(line.lineTotal, displayUnit),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            PosQtyStepper(
                                quantity = line.quantity,
                                unit = line.unit,
                                onQuantityChange = { qty -> onSetLineQuantity(line, qty) }
                            )
                            IconButton(onClick = { onRemoveLine(line) }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "حذف السطر"
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "المجموع",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    Currency.displayMoney(total, displayUnit),
                    style = MoneyCardStyle,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (rateQuote != null) {
                Currency.moneyUsdFromSyp(total, rateQuote.sellOld)?.let { usdText ->
                    Text(
                        "≈ $usdText",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(
                onClick = onDirectCash,
                enabled = cart.isNotEmpty() && !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Text("نقدي — إتمام فوري")
            }
            OutlinedButton(
                onClick = onCheckout,
                enabled = cart.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("إتمام البيع — زبون / جزئي / آجل")
            }
        }
    }
}

@Composable
private fun CheckoutSheetContent(
    cart: List<CartLine>,
    total: Double,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    cartCurrency: String = Currencies.SYP,
    onCartCurrencyChange: (String) -> Unit = {},
    rateQuote: RateQuote? = null,
    customers: List<CustomerEntity>,
    selectedCustomer: CustomerEntity?,
    onSelectCustomer: (CustomerEntity?) -> Unit,
    paymentMode: String,
    onPaymentModeChange: (String) -> Unit,
    paidText: String,
    onPaidTextChange: (String) -> Unit,
    // Slice-01 A: optional cash tendered (entry currency, like paidText).
    tenderedText: String = "",
    onTenderedTextChange: (String) -> Unit = {},
    checkoutError: String?,
    busy: Boolean,
    onRemoveLine: (CartLine) -> Unit,
    imagePaths: Map<Long, String?> = emptyMap(),
    onSetLineQuantity: (CartLine, Double) -> Unit = { _, _ -> },
    onAddCustomer: (String, String) -> Unit,
    // 1.5.1 (committee §1.3): the cart actions that left the peek bar —
    // hold this sale (the screen routes it through its hold dialog),
    // open the held list, clear the cart.
    onHold: () -> Unit = {},
    onShowHeld: () -> Unit = {},
    heldCount: Int = 0,
    onClearCart: () -> Unit = {},
    onConfirm: () -> Unit
) {
    var customerQuery by remember { mutableStateOf("") }
    var showQuickAdd by remember { mutableStateOf(false) }
    // Owner's fix round (build 165 verdict): the CART list is capped at
    // 3 visible rows behind an «عرض الجميع» reveal. 1.5 Stage C: the
    // CUSTOMER list is no longer capped — it scrolls inside a
    // max-height box, with recent-customer chips above it (below).
    var showAllLines by remember { mutableStateOf(false) }

    val customerResults = remember(customers, customerQuery) {
        if (customerQuery.isBlank()) customers
        else customers.filter {
            it.name.contains(customerQuery.trim(), ignoreCase = true) ||
                it.phone.contains(customerQuery.trim())
        }
    }
    val visibleLines = if (showAllLines) cart else cart.take(3)
    // 1.5 Stage C: recent customers for the quick chips — the most
    // recently ADDED customers (highest ids first) taken from the list
    // this sheet already receives; no new query is introduced. (The
    // POS collects no recent-invoice flow into this screen, so
    // invoice-based recency is unavailable here.)
    val recentCustomers = remember(customers) {
        customers.sortedByDescending { it.id }.take(3)
    }
    // v1.2-dev.3 — display currency: while the cart is on $, every figure
    // in this sheet (total, line prices, paid, remaining) is DERIVED from
    // the canonical SYP values at the saved sell rate; the SYP originals
    // stay visible as secondary text so nothing is hidden by the toggle.
    val inUsd = cartCurrency == Currencies.USD && rateQuote != null
    val sellRate = rateQuote?.sellOld
    fun displayMoney(syp: Double): String =
        if (inUsd) Currency.moneyUsdFromSyp(syp, sellRate) ?: ""
        else Currency.displayMoney(syp, displayUnit)
    // Cents-rounded, mirroring the parent's confirm logic exactly — the
    // sheet's remaining and the stored totalCurrency can never disagree.
    val displayTotal = if (inUsd) {
        Currency.roundUsd(Currency.sypToUsd(total, sellRate) ?: 0.0)
    } else total
    // paidText is typed in the DISPLAY unit (SYP mode) — convert back to
    // canonical OLD here so remaining compares canonical to canonical.
    val paidAmount = when (paymentMode) {
        PaymentModes.FULL -> displayTotal
        PaymentModes.PARTIAL ->
            if (inUsd) Numbers.parseDecimal(paidText)
            else Currency.fromDisplay(Numbers.parseDecimal(paidText), displayUnit)
        else -> 0.0
    }
    val remaining = (displayTotal - paidAmount).coerceAtLeast(0.0)
    val remainingText = if (inUsd) Currency.moneyUsd(remaining)
    else Currency.displayMoney(remaining, displayUnit)
    // Slice-01 A — LIVE change due, in the same comparison space as
    // [paidAmount]/[displayTotal] above (USD, or canonical OLD lira):
    // the amount applied to the invoice caps at the total, and change
    // is whatever cash came in above the APPLIED amount — from the
    // tendered field when one was typed, otherwise from a partial
    // field typed over the total (no longer an error). Display only:
    // the parent's confirm handler recomputes the same figure for the
    // invoice banner, and the repository records at most the total.
    val appliedPaid = minOf(paidAmount, displayTotal)
    val tenderedAmount: Double? = if (tenderedText.isBlank() ||
        paymentMode == PaymentModes.CREDIT
    ) {
        null
    } else if (inUsd) {
        Numbers.parseDecimal(tenderedText)
    } else {
        Currency.fromDisplay(Numbers.parseDecimal(tenderedText), displayUnit)
    }
    val changeAmount = when {
        paymentMode == PaymentModes.CREDIT -> 0.0
        tenderedAmount != null -> (tenderedAmount - appliedPaid).coerceAtLeast(0.0)
        else -> (paidAmount - displayTotal).coerceAtLeast(0.0)
    }
    val changeText = if (inUsd) Currency.moneyUsd(changeAmount)
    else Currency.displayMoney(changeAmount, displayUnit)

    // Owner's fix round (build 165 verdict): the sheet is a fixed frame —
    // a weight(1f) scrolling middle (header, cart, customer) and a PINNED
    // footer below. Payment + confirm used to be the LAST items of one
    // long scrolling Column, so a big cart pushed them out of reach; they
    // now live outside the scroll and stay visible at all times.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Big total header: title + the dominant figure (32sp ExtraBold).
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("إتمام البيع", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    displayMoney(total),
                    // Wave C task 4: the checkout total is MoneyCardStyle (the
                    // old 30sp outlier normalizes to the named 28sp card size).
                    style = MoneyCardStyle,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // 1.5.1 (committee §1.3): hold / resume / clear — the cart
            // actions that used to ride the always-visible bar now live
            // here, directly under the sheet title.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onHold,
                    enabled = cart.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("تعليق البيع")
                }
                if (heldCount > 0) {
                    OutlinedButton(
                        onClick = onShowHeld,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("المعلّقة (${Numbers.int(heldCount)})")
                    }
                }
                IconButton(onClick = onClearCart) {
                    Icon(
                        Icons.Filled.DeleteSweep,
                        contentDescription = "تفريغ السلة",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Currency toggle (v1.2-dev.3): exists ONLY with a saved quote
            // (the parent passes rateQuote = null whenever the master switch
            // is off or no fetch ever succeeded — no quote, no dollar option).
            if (rateQuote != null) {
                val currencies = listOf(
                    Currencies.SYP to Currency.displayUnitLabel(displayUnit),
                    Currencies.USD to "$ دولار"
                )
                SegmentedGroup(
                    options = currencies.map { it.second },
                    selectedIndex = currencies.indexOfFirst { it.first == cartCurrency }.coerceAtLeast(0),
                    onSelect = { index -> onCartCurrencyChange(currencies[index].first) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (inUsd) {
                    Text(
                        "سعر الصرف (مبيع): ${Currency.displayMoney(sellRate ?: 0.0, displayUnit)}/$ — " +
                            "المجموع بالليرة: ${Currency.displayMoney(total, displayUnit)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Cart lines (v4): ONE WarmCard of rows — thumbnail, name +
            // unit-price line, the sand quantity stepper (writes through the
            // same ViewModel.setQuantity the tiles use) and the line total.
            WarmCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                visibleLines.forEachIndexed { index, line ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                    Column(Modifier.padding(vertical = 9.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProductImage(
                                path = imagePaths[line.productId],
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                placeholderIcon = Icons.Filled.Image
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                line.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                displayMoney(line.lineTotal),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${displayMoney(line.unitPrice)} / ${line.unit}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            PosQtyStepper(
                                quantity = line.quantity,
                                unit = line.unit,
                                onQuantityChange = { qty -> onSetLineQuantity(line, qty) }
                            )
                            AnimatedIconButton(
                                onClick = { onRemoveLine(line) },
                                modifier = Modifier.size(48.dp),
                                playClick = false
                            ) {
                                Icon(
                                    Icons.Filled.Delete, contentDescription = "حذف من السلة",
                                    tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                if (cart.size > 3) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clickable { showAllLines = !showAllLines },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (showAllLines) "عرض أقل" else "عرض الجميع (${cart.size})",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            if (showAllLines) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Customer selector + quick-add
            Text("الزبون", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val customer = selectedCustomer
            if (customer != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.size(8.dp))
                    Text(
                        "${customer.name} — ${customer.phone}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    AnimatedIconButton(
                        onClick = { onSelectCustomer(null) }, modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "إزالة الزبون")
                    }
                }
            } else {
                SearchPill(
                    customerQuery,
                    { customerQuery = it },
                    placeholder = "ابحث عن زبون…",
                    modifier = Modifier.fillMaxWidth()
                )
                // 1.5 Stage C: with no search text entered, up to 3
                // recent customers ride above the list as quick chips.
                if (customerQuery.isBlank() && recentCustomers.isNotEmpty()) {
                    Text(
                        "الأخيرون",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(
                            recentCustomers.size,
                            key = { index -> "recent_${recentCustomers[index].id}" }
                        ) { index ->
                            val recent = recentCustomers[index]
                            PosCategoryPill(
                                label = recent.name,
                                selected = false,
                                onClick = { onSelectCustomer(recent) }
                            )
                        }
                    }
                }
                if (customerResults.isNotEmpty()) {
                    // 1.5 Stage C: no 3-row cap — the full result list
                    // scrolls inside a max-height box instead.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 264.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        customerResults.forEach { result ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectCustomer(result); customerQuery = "" }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(result.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        result.phone,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    Icons.Filled.Person, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Text(
                    "بدون اختيار = زبون عابر (دفع كامل فقط)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SandButton(
                text = "زبون جديد",
                onClick = { showQuickAdd = true },
                icon = Icons.Filled.PersonAdd,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // PINNED FOOTER — outside the scroll on purpose (owner's order):
        // the payment block and the confirm button never leave the screen,
        // however long the cart or the customer list grows above them.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Payment: modes as a segmented pill group; partial/credit stay
            // disabled until a registered customer is attached (walk-in rule).
            Text("طريقة الدفع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val modes = listOf(
                PaymentModes.FULL to "كامل",
                PaymentModes.PARTIAL to "جزئي",
                PaymentModes.CREDIT to "آجل"
            )
            PosSegmentedPills(
                labels = modes.map { it.second },
                selectedIndex = modes.indexOfFirst { it.first == paymentMode }.coerceAtLeast(0),
                onSelect = { index -> onPaymentModeChange(modes[index].first) },
                enabledFor = { index -> modes[index].first == PaymentModes.FULL || selectedCustomer != null },
                modifier = Modifier.fillMaxWidth()
            )
            if (paymentMode == PaymentModes.PARTIAL) {
                PosFormField(
                    value = paidText,
                    onValueChange = { onPaidTextChange(Numbers.sanitizeDecimal(it)) },
                    label = if (inUsd) "المبلغ المدفوع الآن ($)" else "المبلغ المدفوع الآن (${Currency.displayUnitLabel(displayUnit)})",
                    keyboardType = KeyboardType.Decimal
                )
            }
            // Slice-01 A: the tendered field — cash modes only, always
            // OPTIONAL (blank = exact payment, the sale is unchanged).
            if (paymentMode != PaymentModes.CREDIT) {
                PosFormField(
                    value = tenderedText,
                    onValueChange = { onTenderedTextChange(Numbers.sanitizeDecimal(it)) },
                    label = if (inUsd) "المبلغ المستلم (اختياري) ($)" else "المبلغ المستلم (اختياري) (${Currency.displayUnitLabel(displayUnit)})",
                    keyboardType = KeyboardType.Decimal
                )
                // 1.5 Stage C: quick tender keys (each ≥56dp tall).
                // Every key writes the SAME tenderedText state the
                // field above edits, so the live change-due below (and
                // the confirm handler's snapshot) derives from it
                // unchanged; the typed field stays as the fallback.
                // Fixed keys are canonical OLD lira amounts converted
                // into the field's entry space (the display unit, or
                // USD at the captured sell rate); labels are formatted
                // with the app's money formatter in that same space.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickTenderKey(label = "المبلغ تماماً") {
                        onTenderedTextChange(
                            if (inUsd) Numbers.editable(appliedPaid)
                            else Numbers.editable(Currency.toDisplay(appliedPaid, displayUnit))
                        )
                    }
                    listOf(50_000.0, 100_000.0, 200_000.0).forEach { amountOld ->
                        val rate = sellRate
                        val inSpace = if (inUsd && rate != null && rate > 0.0) {
                            Currency.roundUsd(amountOld / rate)
                        } else {
                            null
                        }
                        QuickTenderKey(
                            label = if (inSpace != null) Currency.moneyUsd(inSpace)
                            else Currency.displayMoney(amountOld, displayUnit)
                        ) {
                            onTenderedTextChange(
                                if (inSpace != null) Numbers.editable(inSpace)
                                else Numbers.editable(Currency.toDisplay(amountOld, displayUnit))
                            )
                        }
                    }
                }
            }
            // Slice-01 A (coordinator addition): in FULL mode a tendered
            // amount BELOW the total records nothing different (FULL
            // always books the total) — say so in place and point at
            // PARTIAL, instead of letting the cashier believe a short
            // payment was booked. Display-only guidance; no semantics.
            if (paymentMode == PaymentModes.FULL && tenderedAmount != null &&
                tenderedAmount < displayTotal - 0.001
            ) {
                Text(
                    "المبلغ المستلم أقل من الإجمالي — إن كان الدفع جزئيًا اختر «جزئي»",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (paymentMode != PaymentModes.FULL) {
                Text(
                    "سيصبح دينًا: $remainingText",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            // Slice-01 A: live change, recomputed on every keystroke
            // above; the figure wears the named MoneyCardStyle (28sp —
            // the checkout total's own money role), never an ad-hoc size.
            if (changeAmount > 0.001) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "الباقي للزبون",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        changeText,
                        style = MoneyCardStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            checkoutError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            PrimaryButton(
                text = "تأكيد البيع",
                icon = Icons.Filled.PointOfSale,
                enabled = !busy && cart.isNotEmpty(),
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showQuickAdd) {
        CustomerFormDialog(
            initial = null,
            requirePhone = paymentMode != PaymentModes.FULL,
            onDismiss = { showQuickAdd = false },
            onSave = { draft ->
                onAddCustomer(draft.name, draft.phone)
                showQuickAdd = false
            }
        )
    }
}

// ---------------------------------------------------------------------------
// v4 screen-local primitives («Warm Artisan»): the F form field (label
// above, filled sand, 20dp radius), the category pill, the segmented
// group with individually-disableable options (the walk-in payment rule),
// and the sand quantity stepper for checkout lines. Everything else on
// this screen composes from the shared v4 components.
// ---------------------------------------------------------------------------

/**
 * Form field, v4 form (spec §6): the label sits ABOVE the field in Baloo
 * SemiBold brown; the field itself is filled sand at 20dp radius with no
 * outline. Same call shape as the v3 local field it replaces.
 */
@Composable
private fun PosFormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    Column(modifier = modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = ThmanyahFamily),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        TextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                errorIndicatorColor = Color.Transparent,
                errorContainerColor = MaterialTheme.colorScheme.surfaceContainer
            )
        )
    }
}

/**
 * 1.5 Stage C quick tender key: a ≥56dp sand key in the checkout
 * sheet's cash path; tapping writes the tendered amount through the
 * same state the typed field edits.
 */
@Composable
private fun QuickTenderKey(label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .height(56.dp)
            .widthIn(min = 92.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Chip)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Sand quantity stepper for checkout lines (v4): a sand pill track with
 * PAPER circular −/+ buttons and the Baloo count between them. The step
 * matches the tile steppers (1 unit, 0.5 for kilo products); the parent
 * clamps through the ViewModel, and zero removes the line there.
 */
@Composable
private fun PosQtyStepper(
    quantity: Double,
    unit: String,
    onQuantityChange: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val step = if (unit == Units.KILO) 0.5 else 1.0
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PosStepperButton(icon = Icons.Filled.Remove, description = "إنقاص") {
            onQuantityChange(quantity - step)
        }
        Text(
            Numbers.qty(quantity),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 42.dp)
        )
        PosStepperButton(icon = Icons.Filled.Add, description = "زيادة") {
            onQuantityChange(quantity + step)
        }
    }
}

/** One paper circular button of [PosQtyStepper], press-spring included. */
@Composable
private fun PosStepperButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Icon),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(18.dp))
    }
}

/** One category pill (v4): selected = terracotta fill, otherwise sand. */
@Composable
private fun PosCategoryPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    // 1.5-A1: 48dp HIT box; the visible pill keeps its compact height.
    Box(
        modifier = Modifier
            .height(48.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Chip),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(com.louay.storepos.ui.designsystem.ChipTokens.Height)
                .widthIn(max = 200.dp)
                .clip(com.louay.storepos.ui.designsystem.ChipTokens.Shape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainer
                )
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                style = com.louay.storepos.ui.designsystem.ChipTextStyle,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Segmented pill group, v4 form: a SAND track; the selected segment is a
 * PAPER pill with a soft warm shadow and terracotta Baloo text (the same
 * anatomy as the shared SegmentedGroup). Kept local because options can
 * be individually disabled (dimmed, untappable) — the walk-in rule for
 * payment modes.
 */
@Composable
private fun PosSegmentedPills(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabledFor: (Int) -> Boolean = { true }
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val optionEnabled = enabledFor(index)
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .shadow(
                        if (selected) 3.dp else 0.dp,
                        CircleShape,
                        ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                    )
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (selected) MaterialTheme.colorScheme.surface
                        else Color.Transparent
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = optionEnabled,
                        onClick = { onSelect(index) }
                    )
                    .animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Button),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    style = com.louay.storepos.ui.designsystem.ChipTextStyle,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        selected -> MaterialTheme.colorScheme.primary
                        optionEnabled -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    },
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
