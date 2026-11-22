package com.louay.storepos.ui.dashboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.DayRevenueRow
import com.louay.storepos.data.local.DebtorRow
import com.louay.storepos.data.local.PeriodFigures
import com.louay.storepos.data.local.PurchasePeriodFigures
import com.louay.storepos.data.local.TopProductRow
import com.louay.storepos.data.repo.LowStockEntry
import com.louay.storepos.data.repo.PurchaseRepository
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.data.repo.computeLowStockEntries
import com.louay.storepos.data.session.SessionRepository
import com.louay.storepos.data.session.LicenseStatus
import com.louay.storepos.data.session.SettingsRepository
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Store
import com.louay.storepos.ui.designsystem.ArtisanHeaderBand
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.LocalAnimationsEnabled
import com.louay.storepos.ui.designsystem.LogoImage
import com.louay.storepos.ui.designsystem.MoneyHero
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.SecondaryButton
import com.louay.storepos.ui.activation.ActivationSheet
import com.louay.storepos.ui.auth.IdentityRequiredSheet
import com.louay.storepos.ui.auth.rememberIdentityGate
import com.louay.storepos.ui.onboarding.BackupFolderIntroScreen
import androidx.compose.ui.window.Dialog
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.SegmentedGroup
import com.louay.storepos.ui.designsystem.ShimmerBox
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.StatusBadge
import com.louay.storepos.ui.designsystem.entranceRise
import com.louay.storepos.ui.theme.LocalSemanticColors
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.ui.theme.ThmanyahShopNameFamily
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardStats(
    val productCount: Int,
    val customerCount: Int,
    /** Σ POSITIVE customer balances only (v1.8.1 shared ledger model). */
    val outstandingDebts: Double,
    /** Σ |NEGATIVE customer balances| — money the shop owes its customers. */
    val customerCredits: Double = 0.0
)

/** Filter for the dashboard's low-stock section (moved here with it in v1.7). */
enum class LowStockFilter(val label: String) { ALL("الكل"), LOW("منخفض"), OUT("نافد") }

/** The three study periods of the dashboard's economic overview (v1.8). */
enum class StudyPeriod(val label: String) { TODAY("اليوم"), WEEK("هذا الأسبوع"), MONTH("هذا الشهر") }

/** One bar of the 7-day revenue strip: Arabic weekday label + that day's revenue. */
data class DayBar(val label: String, val revenue: Double)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    storeRepository: StoreRepository,
    salesRepository: SalesRepository,
    sessionRepository: SessionRepository,
    private val settingsRepository: SettingsRepository,
    purchaseRepository: PurchaseRepository
) : ViewModel() {

    // ---- Period boundaries: local day / ISO week (Monday) / calendar month.
    private data class Bounds(val from: Long, val to: Long)

    private fun startOfToday(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun bounds(period: StudyPeriod): Bounds {
        val cal = startOfToday()
        when (period) {
            StudyPeriod.TODAY -> Unit
            StudyPeriod.WEEK -> {
                // Days since Monday (ISO week start): Mon=0 … Sun=6.
                val shift = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
                cal.add(Calendar.DAY_OF_YEAR, -shift)
            }
            StudyPeriod.MONTH -> cal.set(Calendar.DAY_OF_MONTH, 1)
        }
        val from = cal.timeInMillis
        val toCal = (cal.clone() as Calendar).apply {
            when (period) {
                StudyPeriod.TODAY -> add(Calendar.DAY_OF_YEAR, 1)
                StudyPeriod.WEEK -> add(Calendar.DAY_OF_YEAR, 7)
                StudyPeriod.MONTH -> add(Calendar.MONTH, 1)
            }
        }
        return Bounds(from, toCal.timeInMillis)
    }

    // Period bounds are derived from the CURRENT date at every emission
    // (dev.7 audit): the pre-fix bounds were frozen vals computed once at
    // ViewModel creation, so a dashboard left open across midnight studied
    // yesterday forever. A one-minute ticker re-derives them; every
    // period-driven flow below flatMapLatests on this state.
    private data class AllBounds(val today: Bounds, val week: Bounds, val month: Bounds)

    private fun allBounds() = AllBounds(
        bounds(StudyPeriod.TODAY), bounds(StudyPeriod.WEEK), bounds(StudyPeriod.MONTH)
    )

    private val boundsState = MutableStateFlow(allBounds())

    init {
        viewModelScope.launch {
            while (true) {
                delay(60_000)
                boundsState.value = allBounds()
            }
        }
    }

    // ---- Dashboard load state (state contract, slice-08 item D):
    // error != loading != empty. Every repository flow below is guarded
    // the POS/Inventory way (.catch + CrashTrap) and reports into these
    // flags, and every flow re-runs from [retryTick]: a failure completes
    // its guarded flow, so only a fresh subscription through the SAME
    // builders can load again — [retry] bumps the tick and flatMapLatest
    // does the rest. The error is STICKY: cleared only by retry(), never
    // by a sibling flow's success, so one dead flow can never be masked
    // by another flow still emitting.
    private val retryTick = MutableStateFlow(0)

    /** True once any guarded dashboard flow has emitted real data. */
    val dashboardLoaded = MutableStateFlow(false)

    /** Non-null = the dashboard's data could not be loaded. */
    val dashboardError = MutableStateFlow<String?>(null)

    fun retry() {
        dashboardError.value = null
        dashboardLoaded.value = false
        retryTick.value += 1
    }

    private fun <T> Flow<T>.dashboardGuard(tag: String): Flow<T> =
        onEach { dashboardLoaded.value = true }
            .catch { e ->
                if (e is CancellationException) throw e
                CrashTrap.recordNonFatal(e, tag)
                dashboardError.value = "تعذّر تحميل بيانات اليوم"
            }

    // Debts vs customer credits (v1.8.1): the two signed sides of the shared
    // per-customer balances (PaymentDao.observeCustomerBalances — returns
    // deducted, lump مرتجع rows excluded, refunded cash added back). Debts
    // sum the POSITIVE balances only; credits sum the absolute NEGATIVE
    // ones. No single clamped figure anywhere.
    val stats: StateFlow<DashboardStats?> = retryTick.flatMapLatest {
        combine(
            storeRepository.observeProductCount(),
            storeRepository.observeCustomerCount(),
            salesRepository.observeCustomerBalances()
        ) { products, customers, balances ->
            DashboardStats(
                productCount = products,
                customerCount = customers,
                outstandingDebts = balances.sumOf { maxOf(0.0, it.balance) },
                customerCredits = balances.sumOf { maxOf(0.0, -it.balance) }
            )
        }.dashboardGuard("dashboard_stats")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val session = sessionRepository.session

    /** Figures for TODAY / WEEK / MONTH, indexed by [StudyPeriod.ordinal]. */
    val figures: StateFlow<List<PeriodFigures>?> = retryTick.flatMapLatest {
        boundsState.flatMapLatest { b ->
            combine(
                salesRepository.observePeriodFigures(b.today.from, b.today.to),
                salesRepository.observePeriodFigures(b.week.from, b.week.to),
                salesRepository.observePeriodFigures(b.month.from, b.month.to)
            ) { today, week, month -> listOf(today, week, month) }
        }.dashboardGuard("dashboard_figures")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // ---- Buying side (v1.2-dev.4): what the shop owes its suppliers, and
    // today's purchasing volume — the payables half of the hero row. ----
    /**
     * Σ outstanding supplier balances under the shared supplier ledger
     * (DB v11): the POSITIVE side of the signed per-supplier balances —
     * a supplier the shop overpaid never offsets another's payable.
     */
    val supplierPayables: StateFlow<Double> = retryTick.flatMapLatest {
        purchaseRepository.observeSupplierBalances()
            .map { rows -> rows.sumOf { maxOf(0.0, it.balance) } }
            .dashboardGuard("dashboard_supplier_payables")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /** Today's purchase count + total (DB v6 period aggregate). */
    val todayPurchases: StateFlow<PurchasePeriodFigures?> = retryTick.flatMapLatest {
        boundsState.flatMapLatest { b ->
            purchaseRepository.observePurchasePeriodFigures(b.today.from, b.today.to)
        }.dashboardGuard("dashboard_today_purchases")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** The period the owner is currently studying (drives both money cards). */
    val period = MutableStateFlow(StudyPeriod.TODAY)

    /** Best sellers of the current calendar month. */
    val topProducts: StateFlow<List<TopProductRow>> = retryTick.flatMapLatest {
        boundsState.flatMapLatest { b ->
            salesRepository.observeTopProducts(b.month.from, b.month.to)
        }.dashboardGuard("dashboard_top_products")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Biggest debtors across all time (shared ledger balances, v1.8.1). */
    val topDebtors: StateFlow<List<DebtorRow>> = retryTick.flatMapLatest {
        salesRepository.observeTopDebtors().dashboardGuard("dashboard_top_debtors")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Revenue of the last 7 local days (oldest → today), zero-filled. */
    val weekBars: StateFlow<List<DayBar>> = retryTick.flatMapLatest {
        boundsState.flatMapLatest { b ->
            salesRepository.observeDailyRevenue(b.today.from - 6 * 86_400_000L, b.today.to)
        }.map { rows -> buildDayBars(rows) }
            .dashboardGuard("dashboard_week_bars")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Stock valuation (dev.7): BOTH figures sum the ONE shared pool model
    // (StockValuation) — variant pools at the variants' own prices, pegged
    // pools resolved at the current quote — identical to the Inventory
    // header and the Excel summary by construction. (The old SQL
    // aggregates stay in the DAO but are no longer consumed anywhere.)
    private val poolsWithRate = retryTick.flatMapLatest {
        combine(
            storeRepository.observeStockPools(),
            settingsRepository.usdEnabled,
            settingsRepository.lastRateQuote
        ) { pools, usdOn, quote -> pools to (if (usdOn) quote else null) }
    }

    /** Inventory value at cost (purchase prices), over the shared pools — buy-peg-aware (DB v10). */
    val inventoryCostValue: StateFlow<Double?> = retryTick.flatMapLatest {
        poolsWithRate
            .map { (pools, quote) -> pools.sumOf { it.costValue(quote?.buyOld) } }
            .dashboardGuard("dashboard_inventory_cost")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Inventory value at sell prices beside the cost — peg-aware (DB v8). */
    val inventorySaleValue: StateFlow<Double?> = retryTick.flatMapLatest {
        poolsWithRate
            .map { (pools, quote) -> pools.sumOf { it.saleValue(quote?.sellOld) } }
            .dashboardGuard("dashboard_inventory_sale")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private fun buildDayBars(rows: List<DayRevenueRow>): List<DayBar> {
        val byDay = rows.associate { it.day to it.revenue }
        val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayNames = mapOf(
            Calendar.SUNDAY to "الأحد",
            Calendar.MONDAY to "الاثنين",
            Calendar.TUESDAY to "الثلاثاء",
            Calendar.WEDNESDAY to "الأربعاء",
            Calendar.THURSDAY to "الخميس",
            Calendar.FRIDAY to "الجمعة",
            Calendar.SATURDAY to "السبت"
        )
        return (6 downTo 0).map { daysBack ->
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysBack) }
            DayBar(
                label = dayNames[cal.get(Calendar.DAY_OF_WEEK)] ?: "",
                revenue = byDay[keyFormat.format(cal.time)] ?: 0.0
            )
        }
    }

    // Low-stock section (v1.7 — relocated from its standalone v1.6 page by
    // owner request). SAME single source as before: computeLowStockEntries
    // over products+variants with the settings threshold; the section's count
    // chip counts exactly this list, like the old drawer badge did.
    val lowStockThreshold: StateFlow<Double> = settingsRepository.lowStockThreshold
        .stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000),
            SettingsRepository.DEFAULT_LOW_STOCK_THRESHOLD
        )

    val lowStockEntries: StateFlow<List<LowStockEntry>> = retryTick.flatMapLatest {
        combine(
            storeRepository.observeProductsWithStock(),
            storeRepository.observeAllVariants(),
            lowStockThreshold
        ) { products, variants, t -> computeLowStockEntries(products, variants, t) }
            .dashboardGuard("dashboard_low_stock")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lowStockFilter = MutableStateFlow(LowStockFilter.ALL)

    fun setLowStockThreshold(value: Double) {
        viewModelScope.launch { settingsRepository.setLowStockThreshold(value) }
    }
}

@Composable
fun DashboardScreen(
    container: AppContainer,
    onEditProduct: (Long) -> Unit,
    onOpenCustomer: (Long) -> Unit,
    onOpenPos: () -> Unit = {},
    onCreatePurchase: () -> Unit = {},
    onAddProduct: () -> Unit = {},
    onOpenInvoices: () -> Unit = {},
    onOpenCustomers: () -> Unit = {}
) {
    val viewModel: DashboardViewModel = viewModel(factory = viewModelFactory {
        initializer {
            DashboardViewModel(
                container.storeRepository,
                container.salesRepository,
                container.sessionRepository,
                container.settingsRepository,
                container.purchaseRepository
            )
        }
    })
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val dashboardLoaded by viewModel.dashboardLoaded.collectAsStateWithLifecycle()
    val dashboardError by viewModel.dashboardError.collectAsStateWithLifecycle()
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val session by viewModel.session.collectAsStateWithLifecycle(initialValue = null)
    val figures by viewModel.figures.collectAsStateWithLifecycle()
    val period by viewModel.period.collectAsStateWithLifecycle()
    val topProducts by viewModel.topProducts.collectAsStateWithLifecycle()
    val topDebtors by viewModel.topDebtors.collectAsStateWithLifecycle()
    val weekBars by viewModel.weekBars.collectAsStateWithLifecycle()
    val supplierPayables by viewModel.supplierPayables.collectAsStateWithLifecycle()
    val todayPurchases by viewModel.todayPurchases.collectAsStateWithLifecycle()
    val inventoryCost by viewModel.inventoryCostValue.collectAsStateWithLifecycle()
    val inventorySale by viewModel.inventorySaleValue.collectAsStateWithLifecycle()
    val lowStockEntries by viewModel.lowStockEntries.collectAsStateWithLifecycle()
    val lowThreshold by viewModel.lowStockThreshold.collectAsStateWithLifecycle()
    val lowFilter by viewModel.lowStockFilter.collectAsStateWithLifecycle()
    val seenKeys = remember { mutableSetOf<Any>() }

    // Responsive pass (2026-10-30): shared width model — on tablets the
    // study reads as a centered column (side padding grows with the
    // window instead of restructuring the root), and below ~360dp the
    // KPI rows stack instead of squeezing (money strings never clip).
    val dashSizeClass = com.louay.storepos.ui.theme.rememberSizeClass()
    val dashWindowWidth = com.louay.storepos.ui.theme.rememberWindowWidthDp()
    val dashSidePad = when (dashSizeClass) {
        com.louay.storepos.ui.theme.SizeClass.Expanded ->
            ((dashWindowWidth - 760) / 2).coerceAtLeast(20).dp
        com.louay.storepos.ui.theme.SizeClass.Medium ->
            ((dashWindowWidth - 640) / 2).coerceAtLeast(20).dp
        com.louay.storepos.ui.theme.SizeClass.Compact -> 20.dp
    }
    val dashNarrow = dashWindowWidth < 360

    val visibleLowStock = remember(lowStockEntries, lowFilter) {
        when (lowFilter) {
            LowStockFilter.ALL -> lowStockEntries
            LowStockFilter.LOW -> lowStockEntries.filter { !it.isOut }
            LowStockFilter.OUT -> lowStockEntries.filter { it.isOut }
        }
    }
    val current = figures?.getOrNull(period.ordinal)

    // State contract (slice-08, item D): the error branch comes FIRST —
    // before any data section — so a failed load can never render as
    // perpetual shimmer, as silent zeros, or as a legitimate empty day.
    // The shop header stays for context and the app's bottom navigation
    // (outside this screen) stays alive; the retry button calls
    // [DashboardViewModel.retry], which re-runs the very same guarded
    // flows through retryTick (no decorative button).
    if (dashboardError != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = dashSidePad, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Box(Modifier.fillMaxWidth()) {
                ArtisanHeaderBand(Modifier.fillMaxWidth())
                WarmCard(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .offset(y = 24.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    ShopHeaderBand(
                        storeName = session?.storeName?.ifBlank { "متجري" } ?: "متجري",
                        phone = session?.ownerPhone ?: "",
                        logoPath = session?.logoPath ?: ""
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            EmptyState(
                icon = Icons.Filled.ErrorOutline,
                title = dashboardError ?: "تعذّر تحميل بيانات اليوم",
                hint = "حدث خطأ أثناء قراءة بيانات المحل — اضغط «إعادة المحاولة»، وإذا تكرّر الخطأ فأعد تشغيل التطبيق",
                modifier = Modifier.weight(1f)
            )
            PrimaryButton(
                text = "إعادة المحاولة",
                onClick = { viewModel.retry() },
                icon = Icons.Filled.Refresh,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = dashSidePad, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Shop header (v4 — the F reference): the caramel band with the
        // floating paper identity card over it, like the POS.
        Box(Modifier.fillMaxWidth()) {
            ArtisanHeaderBand(Modifier.fillMaxWidth())
            WarmCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .offset(y = 24.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
            ) {
                ShopHeaderBand(
                    storeName = session?.storeName?.ifBlank { "متجري" } ?: "متجري",
                    phone = session?.ownerPhone ?: "",
                    logoPath = session?.logoPath ?: ""
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        // ---------------- 1.5 flow-sprint strips ----------------
        // Trial countdown, demo-data banner and the backup reminder
        // (the step that left session one) — each renders only in its
        // own state; see DashboardFlowStrips at the end of this file.
        DashboardFlowStrips(
            container = container,
            onOpenPos = onOpenPos
        )

        // ---------------- Money card (v4) ----------------
        // TODAY's sales as THE dominant figure (MoneyHero, Baloo 40) on
        // PAPER, with the collected cash + estimated profit as peach
        // chips and invoice count + today's purchases as mini figures.
        // Always TODAY — the period selector below studies other windows.
        // «المقبوضات» is the v9 figure: it includes walk-in cash sales.
        val todayFigures = figures?.getOrNull(StudyPeriod.TODAY.ordinal)
        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(20.dp)
        ) {
            if (todayFigures == null) {
                ShimmerBox(Modifier.fillMaxWidth().height(84.dp))
            } else {
                Text(
                    "مبيعات اليوم",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MoneyHero(value = todayFigures.revenue, unit = displayUnit)
                Spacer(Modifier.height(12.dp))
                // Narrow phones: the two no-wrap chips stack vertically
                // so long money strings can never overflow the card.
                if (dashWindowWidth < 380) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DashPeachChip(
                            label = "المقبوضات",
                            value = Currency.displayMoney(todayFigures.paymentsCollected, displayUnit)
                        )
                        DashPeachChip(
                            label = "الربح التقديري",
                            value = Currency.displayMoney(todayFigures.estimatedProfit, displayUnit)
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DashPeachChip(
                            label = "المقبوضات",
                            value = Currency.displayMoney(todayFigures.paymentsCollected, displayUnit)
                        )
                        DashPeachChip(
                            label = "الربح التقديري",
                            value = Currency.displayMoney(todayFigures.estimatedProfit, displayUnit)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "فواتير اليوم",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            Numbers.int(todayFigures.invoiceCount),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "مشتريات اليوم",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            Currency.displayMoney(todayPurchases?.purchasesTotal ?: 0.0, displayUnit),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // -------- Receivables / payables row (v3) --------
        // The two debt directions side by side: what customers owe the shop
        // (shared-ledger positive side, on the INVERSE card) vs what the
        // shop owes its suppliers (supplier-ledger outstanding, tonal card).
        if (stats == null) {
            // Loading: a shimmer placeholder — never 0.0 dues read as data.
            ShimmerBox(Modifier.fillMaxWidth().height(112.dp))
        } else if (dashNarrow) {
            // ~320dp phones: full-width stacked cards (titleLarge money
            // in a half-width card would clip on the smallest screens).
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DuesCard(
                    title = "ديون لي — على الزبائن",
                    value = Currency.displayMoney(stats?.outstandingDebts ?: 0.0, displayUnit),
                    icon = Icons.Filled.People,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenCustomers
                )
                DuesCard(
                    title = "ديون عليّ — للمورّدين",
                    value = Currency.displayMoney(supplierPayables, displayUnit),
                    icon = Icons.Filled.LocalShipping,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onOpenCustomers
                )
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DuesCard(
                    title = "ديون لي — على الزبائن",
                    value = Currency.displayMoney(stats?.outstandingDebts ?: 0.0, displayUnit),
                    icon = Icons.Filled.People,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenCustomers
                )
                DuesCard(
                    title = "ديون عليّ — للمورّدين",
                    value = Currency.displayMoney(supplierPayables, displayUnit),
                    icon = Icons.Filled.LocalShipping,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenCustomers
                )
            }
        }

        // ------- Low-stock section (v1.7: relocated here from its standalone
        // page at the owner's request — same computation, same rows). -------
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = LocalSemanticColors.current.danger,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.size(8.dp))
            Text(
                "المخزون المنخفض",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (lowStockEntries.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .height(com.louay.storepos.ui.designsystem.ChipTokens.HeightCompact)
                        .clip(com.louay.storepos.ui.designsystem.ChipTokens.Shape)
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = com.louay.storepos.ui.designsystem.ChipTokens.HorizontalPaddingCompact),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${Numbers.int(lowStockEntries.size)} صنف",
                        style = com.louay.storepos.ui.designsystem.ChipTextStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Threshold editor («حد التنبيه» — persisted settings key, as in v1.6).
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "حدّ تنبيه الانخفاض",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = {
                    viewModel.setLowStockThreshold((lowThreshold - 1).coerceAtLeast(1.0))
                },
                enabled = lowThreshold > 1.0
            ) {
                Icon(Icons.Filled.Remove, contentDescription = "إنقاص الحد")
            }
            Text(
                Numbers.qty(lowThreshold),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            IconButton(
                onClick = {
                    viewModel.setLowStockThreshold((lowThreshold + 1).coerceAtMost(999.0))
                }
            ) {
                Icon(Icons.Filled.Add, contentDescription = "زيادة الحد")
            }
        }

        if (!dashboardLoaded) {
            // Loading is not «all stock is fine»: shimmer until data lands.
            ShimmerBox(Modifier.fillMaxWidth().height(48.dp))
        } else if (lowStockEntries.isEmpty()) {
            Text(
                "كل المخزون فوق حد التنبيه",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SegmentedGroup(
                    options = LowStockFilter.entries.map { it.label },
                    selectedIndex = lowFilter.ordinal,
                    onSelect = { index -> viewModel.lowStockFilter.value = LowStockFilter.entries[index] },
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${Numbers.int(visibleLowStock.size)} صنف",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (visibleLowStock.isEmpty()) {
                Text(
                    "لا نتائج في هذا التصفية",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                visibleLowStock.forEachIndexed { index, entry ->
                    WarmCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .entranceRise(entry.listKey, index, seenKeys),
                        onClick = { onEditProduct(entry.productId) },
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    entry.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "المتبقي: ${Numbers.qty(entry.quantity)} ${entry.unit}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusBadge(entry.quantity, lowThreshold)
                        }
                    }
                }
            }
        }
        // -------- Quick actions grid (v3) --------
        // Tonal tiles: the moves the owner makes all day, one tap from
        // the dashboard. «نقطة البيع» is where a sale is made;
        // «فاتورة شراء» opens the purchase creator directly.
        // 1.5-A1: the duplicate «فاتورة بيع» tile (same POS destination
        // as «نقطة البيع») is removed — one destination, one tile.
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader("إجراءات سريعة")
            // Responsive pass: 3-across on normal widths, 2-across on
            // ~320dp phones so «الزبائن والموردون» never clips its tile.
            val quickActions = listOf(
                Triple(Icons.Filled.PointOfSale, "نقطة البيع", onOpenPos),
                Triple(Icons.Filled.ShoppingBag, "فاتورة شراء", onCreatePurchase),
                Triple(Icons.Filled.Add, "منتج جديد", onAddProduct),
                Triple(Icons.Filled.People, "الزبائن والموردون", onOpenCustomers),
                Triple(Icons.Filled.ReceiptLong, "الفواتير", onOpenInvoices)
            )
            val quickPerRow = if (dashNarrow) 2 else 3
            quickActions.chunked(quickPerRow).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowItems.forEach { (icon, label, action) ->
                        QuickActionTile(
                            icon = icon,
                            label = label,
                            modifier = Modifier.weight(1f),
                            onClick = action
                        )
                    }
                    repeat(quickPerRow - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // One period selector drives the whole money study below.
        SegmentedGroup(
            options = StudyPeriod.entries.map { it.label },
            selectedIndex = period.ordinal,
            onSelect = { index -> viewModel.period.value = StudyPeriod.entries[index] },
            modifier = Modifier.fillMaxWidth()
        )

        // ---------------- المبيعات والربح ----------------
        StudySection(title = "المبيعات والربح") {
            if (current == null) {
                ShimmerBox(Modifier.fillMaxWidth().height(120.dp))
            } else {
                // 1.5-B dedupe: the hero money card already shows TODAY's
                // revenue + estimated profit — the study repeats them only
                // for WEEK/MONTH, where they are genuinely new figures.
                if (period != StudyPeriod.TODAY) {
                    FigureRow(
                        label = "إيراد المبيعات",
                        value = Currency.displayMoney(current.revenue, displayUnit),
                        valueColor = MaterialTheme.colorScheme.primary
                    )
                }
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "عدد الفواتير",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            Numbers.int(current.invoiceCount),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "متوسط قيمة الفاتورة",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            Currency.displayMoney(current.averageInvoice, displayUnit),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                if (period != StudyPeriod.TODAY) {
                    FigureRow(
                        label = "الربح التقديري",
                        value = Currency.displayMoney(current.estimatedProfit, displayUnit)
                    )
                }
                FigureRow(
                    label = "مرتجعات الفترة",
                    value = Currency.displayMoney(current.returnsTotal, displayUnit)
                )
            }
        }

        // ---------------- إيراد آخر 7 أيام ----------------
        StudySection(title = "إيراد آخر 7 أيام") {
            if (!dashboardLoaded) {
                ShimmerBox(Modifier.fillMaxWidth().height(120.dp))
            } else {
                WeekBarStrip(bars = weekBars, unit = displayUnit)
            }
        }

        // ---------------- النقد والديون ----------------
        // 1.5-B dedupe: the dues card above is the single source for the
        // outstanding-debts figure (and it is tappable) — this study no
        // longer repeats it; likewise today's collections live in the hero
        // chips, so the payments row appears only for WEEK/MONTH.
        StudySection(title = "النقد والديون") {
            if (current == null) {
                ShimmerBox(Modifier.fillMaxWidth().height(60.dp))
            } else if (period != StudyPeriod.TODAY) {
                FigureRow(
                    label = "المقبوضات (${period.label})",
                    value = Currency.displayMoney(current.paymentsCollected, displayUnit)
                )
            }
            // v1.8.1: the other side of the ledger — credits customers hold
            // with the shop (overpayments and returns kept as credit). Shown
            // only when such money actually exists.
            val customerCredits = stats?.customerCredits ?: 0.0
            if (customerCredits > 0.0) {
                FigureRow(
                    label = "أرصدة دائنة للزبائن",
                    value = Currency.displayMoney(customerCredits, displayUnit),
                    valueColor = MaterialTheme.colorScheme.primary
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Text(
                "أكبر المدينين",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (!dashboardLoaded) {
                ShimmerBox(Modifier.fillMaxWidth().height(48.dp))
            } else if (topDebtors.isEmpty()) {
                Text(
                    "لا ديون معلّقة",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                topDebtors.forEachIndexed { index, debtor ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // 1.5-B: ≥48dp GUARANTEED (heightIn floor, not
                            // just padding arithmetic) for every debtor row.
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenCustomer(debtor.customerId) }
                            .padding(horizontal = 6.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RankDisc(index + 1)
                        Text(
                            debtor.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            Currency.displayMoney(debtor.balance, displayUnit),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = LocalSemanticColors.current.danger
                        )
                    }
                }
            }
        }

        // ---------------- الأكثر مبيعًا ----------------
        StudySection(title = "الأكثر مبيعًا — هذا الشهر") {
            if (!dashboardLoaded) {
                ShimmerBox(Modifier.fillMaxWidth().height(80.dp))
            } else if (topProducts.isEmpty()) {
                Text(
                    "لا مبيعات هذا الشهر",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                topProducts.forEachIndexed { index, product ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RankDisc(index + 1)
                        Column(Modifier.weight(1f)) {
                            Text(
                                product.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "الكمية المباعة: ${Numbers.qty(product.soldQty)} • الإيراد: ${Currency.displayMoney(product.revenue, displayUnit)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // ---------------- قيمة المخزون ----------------
        StudySection(title = "قيمة المخزون") {
            val cost = inventoryCost
            val sale = inventorySale
            if (cost == null || sale == null) {
                ShimmerBox(Modifier.fillMaxWidth().height(80.dp))
            } else {
                FigureRow(
                    label = "قيمة المخزون بسعر الشراء (التكلفة)",
                    value = Currency.displayMoney(cost, displayUnit)
                )
                FigureRow(
                    label = "قيمة المخزون بسعر البيع",
                    value = Currency.displayMoney(sale, displayUnit),
                    valueColor = MaterialTheme.colorScheme.primary
                )
                FigureRow(
                    label = "الهامش المتوقع عند بيع الكل",
                    value = Currency.displayMoney(sale - cost, displayUnit)
                )
                Text(
                    "عدد المنتجات: ${Numbers.int(stats?.productCount ?: 0)} صنف • عدد الزبائن: ${Numbers.int(stats?.customerCount ?: 0)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Shop identity row (v4): lives INSIDE the floating paper card over the
 * caramel band — logo in a sand disc, store name in Baloo (headline
 * role), phone + today's date as the caption (Arabic weekday +
 * yyyy/MM/dd with ENGLISH numerals via the shared [Numbers] formatter,
 * per the owner's numeric-date law).
 */
@Composable
private fun ShopHeaderBand(storeName: String, phone: String, logoPath: String) {
    val weekdayNames = listOf(
        "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"
    )
    val now = Calendar.getInstance()
    val todayLabel = "${weekdayNames[now.get(Calendar.DAY_OF_WEEK) - 1]} • " +
        Numbers.formatDate(now.timeInMillis)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            if (logoPath.isNotBlank()) {
                LogoImage(
                    path = logoPath,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                )
            } else {
                Icon(
                    Icons.Filled.Store,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                storeName,
                style = MaterialTheme.typography.headlineSmall,
                // dev.6: the shop name is the ONE text in the app set
                // in Thmanyah Black.
                fontFamily = ThmanyahShopNameFamily,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
            val caption = listOf(phone, todayLabel).filter { it.isNotBlank() }.joinToString(" • ")
            Text(
                caption,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * One quick-action tile (v4): a WarmCard with a big icon in a PEACH
 * squircle (primaryContainer, 16dp radius) over a short label. Whole
 * tile taps.
 */
@Composable
private fun QuickActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    WarmCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 16.dp)
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(25.dp)
                )
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/** One titled group of the economic study: section title + a WarmCard of rows. */
@Composable
private fun StudySection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(title)
        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

/** Label on the start side, money value (Baloo, bold) on the end side. */
@Composable
private fun FigureRow(label: String, value: String, valueColor: Color? = null) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
            fontWeight = FontWeight.ExtraBold,
            color = valueColor ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Peach stat chip of the money card (v4): label + Baloo value on primaryContainer. */
@Composable
private fun DashPeachChip(label: String, value: String) {
    Row(
        modifier = Modifier
            .height(com.louay.storepos.ui.designsystem.ChipTokens.Height)
            .clip(com.louay.storepos.ui.designsystem.ChipTokens.Shape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = com.louay.storepos.ui.designsystem.ChipTokens.HorizontalPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "$label ",
            style = com.louay.storepos.ui.designsystem.ChipTextStyle,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            softWrap = false
        )
        Text(
            value,
            style = com.louay.storepos.ui.designsystem.ChipTextStyle,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Hand-drawn 7-day revenue bars (no chart library): proportional columns
 * with fully rounded caps that GROW on entry (spring of the strip's single
 * progress value), today in full primary, earlier days faded. Values use
 * [Numbers.qty] (grouped, no forced decimals) so they stay compact.
 */
@Composable
private fun WeekBarStrip(bars: List<DayBar>, unit: DisplayUnit) {
    if (bars.isEmpty() || bars.all { it.revenue <= 0.0 }) {
        Text(
            "لا مبيعات في آخر 7 أيام",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    val animationsOn = LocalAnimationsEnabled.current
    val progress = remember(bars) { Animatable(if (animationsOn) 0f else 1f) }
    LaunchedEffect(bars) {
        if (animationsOn) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
        } else {
            progress.snapTo(1f)
        }
    }
    val maxRevenue = bars.maxOf { it.revenue }.coerceAtLeast(1.0)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(154.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        bars.forEachIndexed { index, bar ->
            val isToday = index == bars.lastIndex
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (bar.revenue > 0.0) Numbers.qty(Currency.toDisplay(bar.revenue, unit)) else "",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .width(30.dp)
                        .height(
                            (106.0 * (bar.revenue / maxRevenue) * progress.value)
                                .dp.coerceAtLeast(4.dp)
                        )
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isToday) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        )
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    bar.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// v4 screen-local primitives («Warm Artisan»): the rank disc and the
// dues cards. Everything else composes from the shared v4 components.
// ---------------------------------------------------------------------------

/** Rank marker for ranked rows: the number in a small SAND disc. */
@Composable
private fun RankDisc(rank: Int) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(
            Numbers.int(rank),
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = ThmanyahFamily),
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * One side of the dues row (v4): a WarmCard — icon in a PEACH squircle,
 * the balance as a Baloo ExtraBold figure, short title under it. Both
 * directions (receivables / payables) wear the same paper anatomy.
 */
@Composable
private fun DuesCard(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    // 1.5-A1: the whole card is a door to the people page.
    onClick: () -> Unit
) {
    WarmCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                value,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = ThmanyahFamily),
                fontWeight = FontWeight.ExtraBold,
                // 1.5-A1: ONE debt-colour rule for this screen — every
                // owed figure wears LocalSemanticColors.current.danger (study FigureRow + debtor
                // rows already did; the dues cards now match).
                color = LocalSemanticColors.current.danger,
                maxLines = 1
            )
            Text(
                title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/**
 * 1.5 flow-sprint strips, hosted directly under the dashboard's shop
 * header. Three independent states, three possible strips:
 *
 * 1. **Trial countdown** — while the licence is a trial, the days left
 *    are visible from day 1 with the $3/$30 prices and an activation
 *    action (the trial previously ambushed the owner at day 3 with no
 *    warning anywhere). Activation is an identity moment: the shared
 *    [IdentityGate] demands the shop name + phone first when the setup
 *    was skipped.
 * 2. **Demo banner** — while the built-in demo set is live: what it is,
 *    a jump into the POS to try a sale, and the one-tap deletion.
 * 3. **Backup reminder** — the backup-folder step LEFT session one in
 *    this release; until it is answered (folder chosen or «لاحقاً») it
 *    lives here as a quiet card, and tapping it hosts the very same
 *    BackupFolderIntroScreen in a full-screen dialog. Once answered it
 *    never renders again.
 */
@Composable
private fun DashboardFlowStrips(
    container: AppContainer,
    onOpenPos: () -> Unit
) {
    val licenseStatus by container.licenseManager.state.collectAsStateWithLifecycle()
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    val demoActive by container.settingsRepository.demoActive
        .collectAsStateWithLifecycle(initialValue = false)
    val autoBackupTreeUri by container.settingsRepository.autoBackupTreeUri
        .collectAsStateWithLifecycle(initialValue = "")
    val backupIntroDone by container.settingsRepository.backupIntroDone
        .collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    val identityGate = rememberIdentityGate()
    var showActivation by remember { mutableStateOf(false) }
    var showBackupIntro by remember { mutableStateOf(false) }

    // The backup step answers itself (folder picked, or «لاحقاً») —
    // when it does, the dialog closes on its own.
    LaunchedEffect(backupIntroDone) {
        if (backupIntroDone) showBackupIntro = false
    }

    if (licenseStatus is LicenseStatus.Trial) {
        val daysLeft = (licenseStatus as LicenseStatus.Trial).daysLeft
        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(20.dp)
        ) {
            Text(
                "تجربة مجانية",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                when {
                    daysLeft <= 0 -> "اليوم آخر يوم من التجربة"
                    daysLeft == 1 -> "بقي يوم واحد من التجربة"
                    daysLeft == 2 -> "بقي يومان من التجربة"
                    else -> "بقي $daysLeft أيام من التجربة"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "الاشتراك $3 شهرياً أو $30 سنوياً — فعّل قبل انتهائها حتى لا يتوقّف البيع.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = "فعّل الآن",
                onClick = {
                    identityGate.run(session?.hasProfile == true) { showActivation = true }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (demoActive) {
        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(20.dp)
        ) {
            SectionHeader("أنت تتصفّح بيانات تجريبية")
            Text(
                "6 منتجات وزبون واحد للتعليم — جرّب البيع والدفع والطباعة بها، " +
                    "ثم احذفها وابدأ ببيانات محلك متى شئت.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = "افتح نقطة البيع وجرّب بيعة",
                onClick = onOpenPos,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = "حذف البيانات التجريبية",
                onClick = {
                    scope.launch { runCatching { container.demoData.deleteDemoData() } }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (autoBackupTreeUri.isBlank() && !backupIntroDone) {
        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(20.dp)
        ) {
            SectionHeader("فعّل النسخ الاحتياطي التلقائي")
            Text(
                "اختر مجلداً تُحفظ فيه نسخة من بياناتك عند كل عملية — " +
                    "إن حُذف التطبيق بالخطأ أو تعطّل هاتفك، تسترجع كل شيء.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            SecondaryButton(
                text = "اختيار مجلد النسخ الاحتياطي",
                onClick = { showBackupIntro = true },
                modifier = Modifier.fillMaxWidth()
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
    if (showActivation) {
        ActivationSheet(
            manager = container.licenseManager,
            onDismissRequest = { showActivation = false },
            onActivated = { showActivation = false }
        )
    }
    if (showBackupIntro) {
        Dialog(onDismissRequest = { showBackupIntro = false }) {
            BackupFolderIntroScreen(container)
        }
    }
}
