package com.louay.storepos.ui.inventory

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.ProductWithStock
import com.louay.storepos.data.local.Units
import com.louay.storepos.data.repo.ExportRepository
import com.louay.storepos.data.repo.ExportedFile
import com.louay.storepos.data.repo.LowStockEntry
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.data.repo.computeLowStockEntries
import com.louay.storepos.data.session.SettingsRepository
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.louay.storepos.ui.designsystem.ArtisanBottomBar
import com.louay.storepos.ui.designsystem.BarcodeScannerDialog
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.GridSkeleton
import com.louay.storepos.ui.designsystem.ListSkeleton
import com.louay.storepos.ui.designsystem.IconActionButton
import com.louay.storepos.ui.designsystem.MoneyText
import com.louay.storepos.ui.designsystem.ProductImage
import com.louay.storepos.ui.designsystem.SandButton
import com.louay.storepos.ui.designsystem.SearchPill
import com.louay.storepos.ui.designsystem.SecondaryButton
import com.louay.storepos.ui.designsystem.StatusBadge
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.entranceRise
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.SoundEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class InventorySort(val label: String) {
    LATEST("آخر إضافة"),
    NAME("الاسم أبجديًا"),
    LOWEST_QTY("الأقل كمية"),
    BEST_SELLING("الأكثر مبيعًا"),
    HIGHEST_VALUE("حسب القيمة الإجمالية")
}

class InventoryViewModel(
    storeRepository: StoreRepository,
    private val exportRepository: ExportRepository,
    settingsRepository: SettingsRepository
) : ViewModel() {

    suspend fun exportInventory(): ExportedFile = exportRepository.exportInventory()

    val query = MutableStateFlow("")

    /**
     * The current quote's SELL-old rate, fed by the screen (dev.6 USD peg):
     * null whenever the USD switch is off or no quote exists. Header stats
     * and the value sort resolve pegged products through it, matching the
     * price blocks on the cards exactly.
     */
    val sellRate = MutableStateFlow<Double?>(null)

    /**
     * The current quote's BUY-old rate (DB v10 buy peg), fed by the screen
     * beside [sellRate]: the header's cost value resolves buy-pegged pools
     * through it, matching the Dashboard and the Excel summary exactly.
     */
    val buyRate = MutableStateFlow<Double?>(null)

    val unitFilter = MutableStateFlow<String?>(null)
    val categoryFilter = MutableStateFlow<Long?>(null)
    val lowStockOnly = MutableStateFlow(false)
    val sort = MutableStateFlow(InventorySort.LATEST)
    val gridMode = MutableStateFlow(true)

    // 1.5-A1: loading ≠ empty + a distinct error state (same contract as POS).
    val productsLoaded = MutableStateFlow(false)
    val productsError = MutableStateFlow<String?>(null)

    val allProducts: StateFlow<List<ProductWithStock>> = storeRepository.observeProductsWithStock()
        .onEach {
            productsLoaded.value = true
            productsError.value = null
        }
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "inventory_products")
            productsError.value = "تعذّر تحميل المنتجات"
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Stock pools of the ONE shared valuation (dev.7) — see StockValuation. */
    val stockPools: StateFlow<List<com.louay.storepos.data.repo.StockPool>> =
        storeRepository.observeStockPools()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Header stats strip inputs: Σ over ALL products, unfiltered —
     * summed over the shared valuation's pools (dev.7), so variant pools
     * price at the VARIANT's prices and the header matches the Dashboard
     * and the Excel summary exactly.
     *
     * dev.5 fix — these MUST be collected StateFlows, not plain
     * functions reading stockPools.value: [stockPools] is a
     * stateIn(WhileSubscribed) flow, so with NO collector anywhere it
     * never started and its value stayed the initial emptyList forever
     * — the old function form therefore summed an empty list on every
     * composition and the header showed 0.00 while the Dashboard (whose
     * pools StateFlows ARE collected) showed the real figures. These
     * combines subscribe to [stockPools] as soon as the screen collects
     * them, exactly like DashboardViewModel.poolsWithRate.
     */
    val inventoryCostValue: StateFlow<Double> =
        combine(stockPools, buyRate) { pools, rate -> pools.sumOf { it.costValue(rate) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /** Header sale value: the same pools at the SELL rate — see [inventoryCostValue]. */
    val inventorySaleValue: StateFlow<Double> =
        combine(stockPools, sellRate) { pools, rate -> pools.sumOf { it.saleValue(rate) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /**
     * M4: THE shared low-stock model (same single source as the Dashboard):
     * the persisted settings threshold, and per-POOL entries via
     * [computeLowStockEntries] — variants counted individually. The old
     * header count hardcoded 5.0 at product level, so it disagreed with
     * the Dashboard and the settings threshold alike.
     */
    val lowStockThreshold: StateFlow<Double> = settingsRepository.lowStockThreshold
        .stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000),
            SettingsRepository.DEFAULT_LOW_STOCK_THRESHOLD
        )

    val allVariants: StateFlow<List<ProductVariantEntity>> =
        storeRepository.observeAllVariants()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lowStockEntries: StateFlow<List<LowStockEntry>> =
        combine(allProducts, allVariants, lowStockThreshold) { products, variants, t ->
            computeLowStockEntries(products, variants, t)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // dev.5: no lowStockCount() reader — the screen COLLECTS
    // lowStockEntries directly. A plain function reading .value here
    // had the same dead-flow bug as the valuation header (an
    // uncollected WhileSubscribed stateIn never starts, so .value
    // would have stayed the initial emptyList).

    val categories = storeRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private data class Filters(
        val q: String,
        val unit: String?,
        val categoryId: Long?,
        val lowOnly: Boolean,
        val sortBy: InventorySort
    )

    private val filters = combine(query, unitFilter, categoryFilter, lowStockOnly, sort) { q, unit, cat, low, s ->
        Filters(q, unit, cat, low, s)
    }

    val products: StateFlow<List<ProductWithStock>> = combine(
        allProducts, filters, sellRate, allVariants, lowStockThreshold
    ) { all, f, rate, variants, threshold ->
        var result = all
        if (f.q.isNotBlank()) {
            val qt = f.q.trim()
            result = result.filter {
                it.name.contains(qt, ignoreCase = true) ||
                    (it.barcode?.contains(qt) == true)
            }
        }
        if (f.unit != null) result = result.filter { it.unit == f.unit }
        if (f.categoryId != null) result = result.filter { it.categoryId == f.categoryId }
        if (f.lowOnly) {
            // M4: pool truth from the shared model — a product passes when
            // ANY of its pools (itself, or any single variant) is low.
            val lowIds = computeLowStockEntries(all, variants, threshold)
                .map { it.productId }.toSet()
            result = result.filter { it.id in lowIds }
        }
        result = when (f.sortBy) {
            InventorySort.LATEST -> result.sortedByDescending { it.id }
            InventorySort.NAME -> result.sortedBy { it.name }
            InventorySort.LOWEST_QTY -> result.sortedBy { it.quantity }
            InventorySort.BEST_SELLING -> result.sortedByDescending { it.soldQty }
            InventorySort.HIGHEST_VALUE -> result.sortedByDescending {
                it.quantity * com.louay.storepos.util.Currency.effectiveSellPrice(
                    it.sellPrice, it.usdSellPrice, rate
                )
            }
        }
        result
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    container: AppContainer,
    onEditProduct: (Long) -> Unit,
    onAddProduct: () -> Unit,
    onManageCategories: () -> Unit,
    onImportProducts: () -> Unit,
    onCreatePurchase: () -> Unit = {}
) {
    // Responsive pass (2026-10-30): same shared width model as POS —
    // 2 columns on phones, 3 medium, 4+ expanded tablets.
    val invSizeClass = com.louay.storepos.ui.theme.rememberSizeClass()
    val invWindowWidth = com.louay.storepos.ui.theme.rememberWindowWidthDp()
    val invColumns = com.louay.storepos.ui.theme.gridColumns(invSizeClass, invWindowWidth)
    val viewModel: InventoryViewModel = viewModel(factory = viewModelFactory {
        initializer {
            InventoryViewModel(
                container.storeRepository, container.exportRepository,
                container.settingsRepository
            )
        }
    })
    val products by viewModel.products.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()
    val productsLoaded by viewModel.productsLoaded.collectAsStateWithLifecycle()
    val productsError by viewModel.productsError.collectAsStateWithLifecycle()
    // dev.5: collecting these two is what actually starts the shared
    // stock-pools flow behind them (see InventoryViewModel).
    val invCostValue by viewModel.inventoryCostValue.collectAsStateWithLifecycle()
    val invSaleValue by viewModel.inventorySaleValue.collectAsStateWithLifecycle()
    val invLowStockEntries by viewModel.lowStockEntries.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val query by viewModel.query.collectAsStateWithLifecycle()
    val unitFilter by viewModel.unitFilter.collectAsStateWithLifecycle()
    val categoryFilter by viewModel.categoryFilter.collectAsStateWithLifecycle()
    val lowOnly by viewModel.lowStockOnly.collectAsStateWithLifecycle()
    val lowThreshold by viewModel.lowStockThreshold.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val gridMode by viewModel.gridMode.collectAsStateWithLifecycle()
    // 1.5.2 (committee item 5): the LIST is the default view on compact
    // phones (4–5 products per screen, prices never squeezed); the grid
    // stays the default on wider windows. Session-only VM state, so a
    // one-time initial alignment suffices — the toggle stays free after.
    var gridDefaultApplied by remember { mutableStateOf(false) }
    LaunchedEffect(invSizeClass) {
        if (!gridDefaultApplied) {
            gridDefaultApplied = true
            if (invSizeClass == com.louay.storepos.ui.theme.SizeClass.Compact) {
                viewModel.gridMode.value = false
            }
        }
    }
    // v1.2-dev.3 — dual currency: the effective quote exists ONLY when the
    // master switch is on AND a rate was actually fetched; otherwise the
    // cards below render exactly the pre-dev.3 single-price layout.
    val usdEnabled by container.settingsRepository.usdEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val lastRateQuote by container.settingsRepository.lastRateQuote
        .collectAsStateWithLifecycle(initialValue = null)
    val rateQuote = if (usdEnabled) lastRateQuote else null
    // Feed the peg rates into the ViewModel (stats + value sort, dev.6;
    // the BUY rate joins it for the cost header in DB v10).
    LaunchedEffect(rateQuote) {
        viewModel.sellRate.value = rateQuote?.sellOld
        viewModel.buyRate.value = rateQuote?.buyOld
    }
    // 1.5-B: the ~370dp header collapses with scroll — the title + search
    // stay pinned, while the stats, actions and filter chips fold away
    // (AnimatedVisibility) once the list moves, and return on scroll-up.
    // Grid and list modes keep separate scroll states; the active one
    // drives the collapse.
    val invListState = rememberLazyListState()
    val invGridState = rememberLazyGridState()
    val invHeaderCollapsed by remember(gridMode) {
        derivedStateOf {
            if (gridMode) {
                invGridState.firstVisibleItemIndex > 0 ||
                    invGridState.firstVisibleItemScrollOffset > 0
            } else {
                invListState.firstVisibleItemIndex > 0 ||
                    invListState.firstVisibleItemScrollOffset > 0
            }
        }
    }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    // Entrance animation memory (v1.7): product keys that already animated once.
    val seenProductKeys = remember { mutableSetOf<Any>() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            // v4 — the inventory page IS the purchases home (owner's model):
            // the SearchPill, 4 stat WarmCards, the actions row, then filter
            // chips; the purchase CTA is the attached bottom bar below the
            // list. All figures come from the same ViewModel state as before
            // (shared StockValuation).
            // 1.5.2 (committee item 3): the in-content LargeTitle is gone —
            // the TopAppBar already names the section, so the header starts
            // with the search directly, like the other section screens.
            SearchPill(
                query,
                { viewModel.query.value = it },
                placeholder = "ابحث باسم المنتج أو الباركود…",
                modifier = Modifier.fillMaxWidth(),
                onScan = { showScanner = true }
            )
            Spacer(Modifier.height(12.dp))
            // 1.5-B: collapsible block — stats, actions, filter chips.
            AnimatedVisibility(
                visible = !invHeaderCollapsed,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
            Column {
            // 1.5.2 (committee item 2): the stats are a 2×2 grid with equal
            // heights per row (IntrinsicSize.Min + fillMaxHeight) and the
            // unit moved INTO the money labels, so each figure stays pure
            // on ONE line — the old quarter-row (~72dp tiles) wrapped long
            // values mid-number («71,386.25» class) and heights diverged.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                ) {
                    InvStatTile(
                        label = "المنتجات",
                        value = Numbers.int(allProducts.size),
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    InvStatTile(
                        label = "منخفض",
                        value = Numbers.int(invLowStockEntries.size),
                        valueColor = if (invLowStockEntries.isNotEmpty()) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                ) {
                    InvStatTile(
                        label = "قيمة التكلفة (${Currency.displayUnitLabel(displayUnit)})",
                        value = Currency.displayNumber(invCostValue, displayUnit),
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    InvStatTile(
                        label = "قيمة البيع (${Currency.displayUnitLabel(displayUnit)})",
                        value = Currency.displayNumber(invSaleValue, displayUnit),
                        valueColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            // Actions row: import stays a LABELED sand pill — the owner
            // could not find the old icon-only button. 1.5.2 (committee
            // item 5): export and category management move into the ⋮
            // menu, so the row carries only the daily actions (import,
            // sort, view toggle). Export keeps its exact logic (save to
            // Downloads + share chooser).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SandButton(
                    text = "استيراد من إكسل",
                    onClick = onImportProducts,
                    icon = Icons.Filled.FileUpload
                )
                if (exporting) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                }
                Spacer(Modifier.weight(1f))
                Box {
                    IconActionButton(
                        Icons.Filled.Sort, "ترتيب",
                        { sortMenuOpen = true },
                        Modifier, false
                    )
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        InventorySort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label + if (option == sort) " ✓" else "") },
                                onClick = {
                                    viewModel.sort.value = option
                                    sortMenuOpen = false
                                }
                            )
                        }
                    }
                }
                IconActionButton(
                    if (gridMode) Icons.Filled.ViewList else Icons.Filled.GridView,
                    "تبديل العرض",
                    { viewModel.gridMode.value = !gridMode },
                    Modifier, gridMode
                )
                Box {
                    IconActionButton(
                        Icons.Filled.MoreVert, "المزيد",
                        { moreMenuOpen = true },
                        Modifier, false
                    )
                    DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("تصدير إلى إكسل") },
                            onClick = {
                                moreMenuOpen = false
                                exporting = true
                                scope.launch {
                                    runCatching { viewModel.exportInventory() }
                                        .onSuccess { exported ->
                                            Toast.makeText(
                                                context,
                                                "تم حفظ ملف الإكسل في ${exported.downloadsLabel}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                            val intent = container.exportRepository.shareIntent(exported.file)
                                            context.startActivity(Intent.createChooser(intent, "مشاركة ملف المخزون"))
                                        }
                                        .onFailure {
                                            Toast.makeText(context, "فشل التصدير: ${it.message}", Toast.LENGTH_LONG).show()
                                        }
                                    exporting = false
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("إدارة الفئات") },
                            onClick = {
                                moreMenuOpen = false
                                onManageCategories()
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // 1.5.2 (committee item 5): ONE merged filter row — units,
            // categories and the low-stock chip in a single scrollable
            // LazyRow instead of three stacked rows.
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item(key = "inv_unit_all") {
                    InvChip(
                        label = "كل الوحدات",
                        selected = unitFilter == null,
                        onClick = { viewModel.unitFilter.value = null }
                    )
                }
                items(Units.ALL.size, key = { index -> "unit_${Units.ALL[index]}" }) { index ->
                    val unit = Units.ALL[index]
                    InvChip(
                        label = unit,
                        selected = unitFilter == unit,
                        onClick = { viewModel.unitFilter.value = if (unitFilter == unit) null else unit }
                    )
                }
                item(key = "inv_cat_all") {
                    InvChip(
                        label = "كل الفئات",
                        selected = categoryFilter == null,
                        onClick = { viewModel.categoryFilter.value = null }
                    )
                }
                items(categories.size, key = { index -> "cat_${categories[index].id}" }) { index ->
                    val category = categories[index]
                    InvChip(
                        label = category.name,
                        selected = categoryFilter == category.id,
                        onClick = {
                            viewModel.categoryFilter.value =
                                if (categoryFilter == category.id) null else category.id
                        }
                    )
                }
                item(key = "inv_low") {
                    InvChip(
                        label = "كمية منخفضة (<${Numbers.qty(lowThreshold)})",
                        selected = lowOnly,
                        onClick = { viewModel.lowStockOnly.value = !lowOnly }
                    )
                }
            }
            } // collapsible Column
            } // AnimatedVisibility
        }

        when {
            productsError != null -> EmptyState(
                icon = Icons.Filled.ErrorOutline,
                title = "تعذّر تحميل المنتجات",
                hint = "حدث خطأ أثناء قراءة المخزون — أعد فتح الشاشة، وإذا تكرّر فأعد تشغيل التطبيق",
                modifier = Modifier.weight(1f)
            )
            // Wave C task 4: structural skeleton in the product layout's
            // own shape (grid tiles / list rows) instead of a bare
            // spinner; the error branch above stays first — a skeleton
            // never masks a DB failure.
            !productsLoaded -> if (gridMode) GridSkeleton(
                columns = invColumns,
                modifier = Modifier.weight(1f)
            ) else ListSkeleton(
                modifier = Modifier.weight(1f)
            )
            allProducts.isEmpty() -> EmptyState(
                icon = Icons.Filled.Inventory,
                title = "المخزون فارغ",
                modifier = Modifier.weight(1f),
                // بند E: the empty state's own action slot carries the
                // add-product CTA (the screen's existing onAddProduct
                // route — the same one the FAB and the old standalone
                // button below used). Import stays reachable from the
                // header actions row («استيراد من إكسل»), so it is not
                // duplicated here.
                actionLabel = "إضافة أول منتج",
                onAction = onAddProduct,
                actionIcon = Icons.Filled.Add
            )
            products.isEmpty() -> EmptyState(
                icon = Icons.Filled.SearchOff,
                title = "لا نتائج مطابقة",
                modifier = Modifier.weight(1f)
            )
            gridMode -> LazyVerticalGrid(
                state = invGridState,
                columns = GridCells.Fixed(invColumns),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(
                    products,
                    key = { _, p -> p.id },
                    contentType = { _, _ -> "product_card" }
                ) { index, product ->
                    ProductGridCard(
                        product,
                        rateQuote = rateQuote,
                        displayUnit = displayUnit,
                        lowStockThreshold = lowThreshold,
                        categoryName = categories.firstOrNull { it.id == product.categoryId }?.name,
                        modifier = Modifier.entranceRise(product.id, index, seenProductKeys)
                    ) { onEditProduct(product.id) }
                }
            }
            else -> LazyColumn(
                state = invListState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                itemsIndexed(
                    products,
                    key = { _, p -> p.id },
                    contentType = { _, _ -> "product_row" }
                ) { index, product ->
                    ProductListRow(
                        product,
                        rateQuote = rateQuote,
                        displayUnit = displayUnit,
                        lowStockThreshold = lowThreshold,
                        categoryName = categories.firstOrNull { it.id == product.categoryId }?.name,
                        modifier = Modifier.entranceRise(product.id, index, seenProductKeys)
                    ) { onEditProduct(product.id) }
                }
            }
        }

        // The empty-store «إضافة أول منتج» CTA now lives INSIDE the
        // EmptyState above (its action slot, بند E) — the standalone
        // full-width PrimaryButton that used to sit here duplicated it
        // once the slot existed, so it was removed, not stacked.

        // The purchase CTA (v4): an attached deep-earth bar carrying the
        // terracotta pill — the purchase invoice is created FROM the
        // inventory page; it is how products AND stock enter the shop.
        ArtisanBottomBar(Modifier.fillMaxWidth()) {
            SecondaryButton(
                text = "فاتورة شراء جديدة",
                onClick = {
                    container.soundManager.play(SoundEvent.CLICK)
                    onCreatePurchase()
                },
                icon = Icons.Filled.ShoppingBag,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

        // Persistent add-product affordance (v1.8): the v1.7 screen only
        // offered the add button while the store was EMPTY — after the first
        // product there was no visible way to add another. This extended FAB
        // floats over the content, so it survives scrolling, both view modes
        // (grid/list) and any active filter/search state.
        if (allProducts.isNotEmpty()) {
            // v1.10: the FAB joins the shared press-bounce system.
            val fabInteraction = remember { MutableInteractionSource() }
            ExtendedFloatingActionButton(
                onClick = onAddProduct,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("منتج جديد") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                interactionSource = fabInteraction,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 100.dp)
                    .animatedPress(fabInteraction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Chip)
            )
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            continuous = false,
            onCode = { code -> viewModel.query.value = code },
            onDismiss = { showScanner = false }
        )
    }
}

@Composable
private fun ProductGridCard(
    product: ProductWithStock,
    rateQuote: com.louay.storepos.util.RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    lowStockThreshold: Double = SettingsRepository.DEFAULT_LOW_STOCK_THRESHOLD,
    categoryName: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // v4 tile: a WarmCard with the photo INSET at 20dp radius, name +
    // stock chip + category, then the price lines FLAT: effective sell
    // dominant (MoneyText), cost + secondary under it.
    WarmCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        ProductImage(
            path = product.imagePath,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.3f)
                .clip(RoundedCornerShape(20.dp)),
            placeholderIcon = Icons.Filled.Image
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                product.name,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1.5-A1: word-bearing stock status + the quantity beside it.
                StatusBadge(quantity = product.quantity, threshold = lowStockThreshold)
                Text(
                    "${Numbers.qty(product.quantity)} ${product.unit}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
                if (categoryName != null) {
                    Text(
                        categoryName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            // dev.6: the dominant sell figure is the EFFECTIVE price
            // (peg-resolved at the current rate); a pegged product's
            // secondary line names its USD base.
            val effectiveSell = com.louay.storepos.util.Currency.effectiveSellPrice(
                product.sellPrice, product.usdSellPrice, rateQuote?.sellOld
            )
            // DB v10: the buy figure resolves its peg at the BUY rate too.
            val effectiveBuy = com.louay.storepos.util.Currency.effectivePurchasePrice(
                product.purchasePrice, product.usdBuyPrice, rateQuote?.buyOld
            )
            Text(
                "بيع ${Currency.displayMoney(effectiveSell, displayUnit)}",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp)
            )
            Text(
                "شراء ${Currency.displayMoney(effectiveBuy, displayUnit)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val secondary = if (product.usdSellPrice != null && rateQuote != null) {
                Currency.pegSecondaryLine(
                    effectiveSell, product.usdSellPrice!!, displayUnit
                )
            } else {
                Currency.secondaryLine(
                    effectiveSell, displayUnit, rateQuote?.sellOld
                )
            }
            secondary?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ProductListRow(
    product: ProductWithStock,
    rateQuote: com.louay.storepos.util.RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    lowStockThreshold: Double = SettingsRepository.DEFAULT_LOW_STOCK_THRESHOLD,
    categoryName: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // v4 list row: a WarmCard — 64dp rounded thumb, the name in Baloo
    // SemiBold (titleSmall), the stock chip, and the price block
    // (MoneyText) on the trailing side.
    WarmCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            ProductImage(
                path = product.imagePath,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp)),
                placeholderIcon = Icons.Filled.Image
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    product.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = ThmanyahFamily),
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // 1.5-A1: word-bearing stock status + the quantity beside it.
                    StatusBadge(quantity = product.quantity, threshold = lowStockThreshold)
                    Text(
                        "${Numbers.qty(product.quantity)} ${product.unit}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (categoryName != null) {
                        Text(
                            categoryName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // dev.6: same peg resolution as the grid card.
                val effectiveSell = com.louay.storepos.util.Currency.effectiveSellPrice(
                    product.sellPrice, product.usdSellPrice, rateQuote?.sellOld
                )
                // DB v10: the buy figure resolves its peg at the BUY rate too.
                val effectiveBuy = com.louay.storepos.util.Currency.effectivePurchasePrice(
                    product.purchasePrice, product.usdBuyPrice, rateQuote?.buyOld
                )
                Text(
                    Currency.displayMoney(effectiveSell, displayUnit),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp)
                )
                Text(
                    "شراء ${Currency.displayMoney(effectiveBuy, displayUnit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val secondary = if (product.usdSellPrice != null && rateQuote != null) {
                    Currency.pegSecondaryLine(
                        effectiveSell, product.usdSellPrice!!, displayUnit
                    )
                } else {
                    Currency.secondaryLine(
                        effectiveSell, displayUnit, rateQuote?.sellOld
                    )
                }
                secondary?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// v4 screen-local primitives («Warm Artisan»): the header stat tile (a
// WarmCard) and the filter chip. Everything else composes from the
// shared v4 components.
// ---------------------------------------------------------------------------

/** One of the 4 header stat tiles: label over a Baloo ExtraBold value. */
@Composable
private fun InvStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    WarmCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            // بند B, container side: two of these tiles carry MONEY
            // (قيمة التكلفة / قيمة البيع) in a weight(1f) quarter-row —
            // maxLines = 1 clipped a wide figure silently. The tile now
            // grows a second line instead, with Visible as the explicit
            // last resort (same money law as MoneyText in Components).
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Visible
        )
    }
}

/** One filter chip (v4): selected = terracotta fill, otherwise sand, no border. */
@Composable
private fun InvChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
                .padding(horizontal = 15.dp),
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
