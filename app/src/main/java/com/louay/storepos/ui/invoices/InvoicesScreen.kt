package com.louay.storepos.ui.invoices

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.InvoiceEntity
import com.louay.storepos.data.local.PurchaseInvoiceEntity
import com.louay.storepos.data.repo.ExportRepository
import com.louay.storepos.data.repo.ExportedFile
import com.louay.storepos.data.repo.PurchaseRepository
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.KindBadge
import com.louay.storepos.ui.designsystem.ListSkeleton
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.MoneyChip
import com.louay.storepos.ui.designsystem.MoneyText
import com.louay.storepos.ui.designsystem.SearchPill
import com.louay.storepos.ui.designsystem.SegmentedGroup
import com.louay.storepos.ui.designsystem.StatTile
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.theme.MoneyRowStyle
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The three faces of the unified invoices register (dev.5). */
enum class InvoiceKindFilter(val label: String) {
    ALL("الكل"), SALES("مبيعات"), PURCHASES("مشتريات")
}

/** 1.5-B debt-findability sort: newest first, or biggest remaining first. */
enum class InvoiceSort(val label: String) {
    NEWEST("الأحدث"), HIGHEST_DEBT("الأكثر ديناً أولاً")
}

/** One row of the mixed register: a sale OR a purchase, in one timeline. */
sealed interface InvoiceListEntry {
    val createdAt: Long
    val stableKey: String

    data class Sale(val invoice: InvoiceEntity, val remaining: Double) : InvoiceListEntry {
        override val createdAt: Long get() = invoice.createdAt
        override val stableKey: String get() = "sale_${invoice.id}"
    }

    data class Purchase(val purchase: PurchaseInvoiceEntity, val remaining: Double) : InvoiceListEntry {
        override val createdAt: Long get() = purchase.createdAt
        override val stableKey: String get() = "purchase_${purchase.id}"
    }
}

class InvoicesViewModel(
    salesRepository: SalesRepository,
    purchaseRepository: PurchaseRepository,
    private val exportRepository: ExportRepository
) : ViewModel() {

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(InvoiceKindFilter.ALL)
    // 1.5-B debt findability: sort + unpaid-only filter, both plain
    // state — the ledger figures below are only READ, never redistributed
    // («كل شي لحال»: sale-time payments stay pinned to their invoice).
    val sort = MutableStateFlow(InvoiceSort.NEWEST)
    val unpaidOnly = MutableStateFlow(false)

    /**
     * The unified register: sales and purchases merged into ONE
     * chronological list (newest first). Search spans both kinds (serial
     * or party name); a sale's remaining is the shared customer-ledger
     * figure (v1.8.1), a purchase's remaining is the shared supplier-
     * ledger figure (DB v11) — neither is the stored sale/purchase-time
     * snapshot.
     */
    /** Both ledgers' per-invoice remaining maps, paired for the register combine below. */
    private val remainingMaps = combine(
        salesRepository.observeInvoiceRemaining(),
        purchaseRepository.observePurchaseRemaining()
    ) { salesRemaining, purchaseRemaining -> salesRemaining to purchaseRemaining }

    /**
     * The four register controls as ONE stream. kotlinx's typed [combine]
     * overloads stop at five flows, so the register pipeline below nests:
     * sales + purchases + remainingMaps + this holder = four typed inputs.
     * (A flat seven-flow combine silently resolves to the vararg
     * `Array<Any>` overload and every lambda parameter loses its type.)
     */
    private data class RegisterControls(
        val query: String,
        val kind: InvoiceKindFilter,
        val sortBy: InvoiceSort,
        val unpaid: Boolean
    )

    private val controls = combine(query, filter, sort, unpaidOnly) { q, kind, sortBy, unpaid ->
        RegisterControls(q, kind, sortBy, unpaid)
    }

    /** 1.5-A1: false until the merged ledger emits once — «لا فواتير بعد» never precedes data. */
    val entriesLoaded = MutableStateFlow(false)

    /**
     * Wave C task 4: the register's error state — this screen previously
     * had NO error branch, so a DB failure in the merged combine left
     * the spinner up forever (or, worse, read as «لا فواتير»). A
     * failure is now surfaced, never swallowed into an empty list:
     * [entries] `.catch` records it, sets this, and emits an empty
     * list only so the flow terminates — the screen branches on this
     * FIRST, before loading/empty, exactly like POS / Inventory.
     */
    val entriesError = MutableStateFlow<String?>(null)

    val entries: StateFlow<List<InvoiceListEntry>> = combine(
        salesRepository.observeInvoices(),
        purchaseRepository.observePurchases(),
        remainingMaps,
        controls
    ) { sales, purchases, remainingPair, ctl ->
        val (remaining, purchaseRemaining) = remainingPair
        val term = ctl.query.trim()
        val saleEntries = sales
            .filter {
                term.isBlank() || it.serial.contains(term, ignoreCase = true) ||
                    it.customerName.contains(term, ignoreCase = true)
            }
            .map { InvoiceListEntry.Sale(it, remaining[it.id] ?: it.remaining) }
        val purchaseEntries = purchases
            .filter {
                term.isBlank() || it.serial.contains(term, ignoreCase = true) ||
                    it.supplierName.contains(term, ignoreCase = true)
            }
            .map {
                InvoiceListEntry.Purchase(
                    it, purchaseRemaining[it.id] ?: maxOf(0.0, it.total - it.paid)
                )
            }
        var merged = when (ctl.kind) {
            InvoiceKindFilter.ALL -> saleEntries + purchaseEntries
            InvoiceKindFilter.SALES -> saleEntries
            InvoiceKindFilter.PURCHASES -> purchaseEntries
        }
        if (ctl.unpaid) {
            merged = merged.filter { entry ->
                val left = when (entry) {
                    is InvoiceListEntry.Sale -> entry.remaining
                    is InvoiceListEntry.Purchase -> entry.remaining
                }
                left > 0.0
            }
        }
        when (ctl.sortBy) {
            InvoiceSort.NEWEST -> merged.sortedByDescending { it.createdAt }
            InvoiceSort.HIGHEST_DEBT -> merged.sortedWith(
                compareByDescending<InvoiceListEntry> {
                    when (it) {
                        is InvoiceListEntry.Sale -> it.remaining
                        is InvoiceListEntry.Purchase -> it.remaining
                    }
                }.thenByDescending { it.createdAt }
            )
        }
    }.onEach {
        entriesLoaded.value = true
        entriesError.value = null
    }
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "invoices_entries")
            entriesError.value = "تعذّر تحميل الفواتير"
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** What customers still owe the shop (Σ positive shared-ledger balances). */
    val salesOutstanding: StateFlow<Double> = salesRepository.observeCustomerBalances()
        .map { rows -> rows.sumOf { maxOf(0.0, it.balance) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /** What the shop still owes its suppliers (Σ positive supplier-ledger balances). */
    val supplierOwed: StateFlow<Double> = purchaseRepository.observeSupplierBalances()
        .map { rows -> rows.sumOf { maxOf(0.0, it.balance) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /** The page's Excel action is the combined export-all, clearly labeled. */
    suspend fun exportAll(): ExportedFile = exportRepository.exportAll()
}

/**
 * «الفواتير» — ONE register for both invoice kinds (dev.5, owner's
 * information architecture). Design v4 composition («دافئ حرفي»): large
 * Baloo title, sand search pill, warm segmented group, per-segment
 * summary tiles, and WarmCard rows built on a kind-icon squircle
 * (بيع terracotta / شراء olive) + Baloo money totals + brick remaining.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InvoicesScreen(
    container: AppContainer,
    onOpenInvoice: (Long) -> Unit,
    onOpenPurchase: (Long) -> Unit
) {
    val viewModel: InvoicesViewModel = viewModel(factory = viewModelFactory {
        initializer {
            InvoicesViewModel(
                container.salesRepository,
                container.purchaseRepository,
                container.exportRepository
            )
        }
    })
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val entriesLoaded by viewModel.entriesLoaded.collectAsStateWithLifecycle()
    val entriesError by viewModel.entriesError.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val unpaidOnly by viewModel.unpaidOnly.collectAsStateWithLifecycle()
    // 1.5-B: date sections (chronological sort only — the debt sort is
    // a GLOBAL biggest-first order, so it deliberately has no sections).
    val groupedEntries: List<Pair<String, List<InvoiceListEntry>>> = remember(entries, sort) {
        if (sort != InvoiceSort.NEWEST) {
            emptyList()
        } else {
            listOf("اليوم", "أمس", "هذا الأسبوع", "أقدم").mapNotNull { bucket ->
                val list = entries.filter { debtDateBucket(it.createdAt) == bucket }
                if (list.isNotEmpty()) bucket to list else null
            }
        }
    }
    val salesOutstanding by viewModel.salesOutstanding.collectAsStateWithLifecycle()
    val supplierOwed by viewModel.supplierOwed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            // 1.5.2 (committee item 3): the in-content LargeTitle duplicated
            // the TopAppBar — a slim count row keeps the useful counter and
            // the export-all action.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (entriesLoaded) "${Numbers.int(entries.size)} فاتورة" else "",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (exporting) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                } else {
                    IconButton(onClick = {
                        exporting = true
                        scope.launch {
                            runCatching { viewModel.exportAll() }
                                .onSuccess { exported ->
                                    Toast.makeText(
                                        context,
                                        "تم حفظ التصدير الشامل في ${exported.downloadsLabel}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    val intent = container.exportRepository.shareIntent(exported.file)
                                    context.startActivity(
                                        Intent.createChooser(intent, "مشاركة التصدير الشامل")
                                    )
                                }
                                .onFailure {
                                    Toast.makeText(context, "فشل التصدير: ${it.message}", Toast.LENGTH_LONG).show()
                                }
                            exporting = false
                        }
                    }) {
                        Icon(Icons.Filled.FileDownload, contentDescription = "تصدير الكل (إكسل)")
                    }
                }
            }
            SearchPill(
                value = query,
                onValueChange = { viewModel.query.value = it },
                placeholder = "ابحث برقم الفاتورة أو الاسم…"
            )
            SegmentedGroup(
                options = InvoiceKindFilter.entries.map { it.label },
                selectedIndex = InvoiceKindFilter.entries.indexOf(filter),
                onSelect = { viewModel.filter.value = InvoiceKindFilter.entries[it] }
            )
            // 1.5-B debt-findability controls. 1.5.2 (committee item 6):
            // the two sort chips collapse into ONE sort button that shows
            // its current state; «غير مدفوعة فقط» stays a visible one-tap
            // chip — finding debts is a core job and is never buried.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    DebtChip(
                        label = "الفرز: ${sort.label} ▾",
                        selected = false,
                        onClick = { sortMenuOpen = true }
                    )
                    DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                        InvoiceSort.entries.forEach { option ->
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
                DebtChip(
                    label = "غير مدفوعة فقط",
                    selected = unpaidOnly,
                    onClick = { viewModel.unpaidOnly.value = !unpaidOnly }
                )
            }
            // Summary tiles for the visible segment: the money still owed,
            // in the direction(s) the segment shows. 1.5-B: each tile is
            // now a FILTER — tapping it shows only that direction's
            // unpaid invoices; tapping again clears the filter. (StatTile
            // itself takes no onClick, so the tile is wrapped in a
            // clickable box with a selected ring.)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (filter != InvoiceKindFilter.PURCHASES) {
                    val tileActive = filter == InvoiceKindFilter.SALES && unpaidOnly
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(28.dp))
                            .then(
                                if (tileActive) Modifier.border(
                                    2.dp,
                                    MaterialTheme.colorScheme.primary,
                                    RoundedCornerShape(28.dp)
                                ) else Modifier
                            )
                            .clickable {
                                if (tileActive) {
                                    viewModel.unpaidOnly.value = false
                                } else {
                                    viewModel.filter.value = InvoiceKindFilter.SALES
                                    viewModel.unpaidOnly.value = true
                                }
                            }
                    ) {
                        StatTile(
                            label = "مستحق من الزبائن",
                            value = Currency.displayMoney(salesOutstanding, displayUnit),
                            modifier = Modifier.fillMaxWidth(),
                            tint = MaterialTheme.colorScheme.primary,
                            icon = Icons.Filled.ReceiptLong
                        )
                    }
                }
                if (filter != InvoiceKindFilter.SALES) {
                    val tileActive = filter == InvoiceKindFilter.PURCHASES && unpaidOnly
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(28.dp))
                            .then(
                                if (tileActive) Modifier.border(
                                    2.dp,
                                    MaterialTheme.colorScheme.tertiary,
                                    RoundedCornerShape(28.dp)
                                ) else Modifier
                            )
                            .clickable {
                                if (tileActive) {
                                    viewModel.unpaidOnly.value = false
                                } else {
                                    viewModel.filter.value = InvoiceKindFilter.PURCHASES
                                    viewModel.unpaidOnly.value = true
                                }
                            }
                    ) {
                        StatTile(
                            label = "مستحق للمورّدين",
                            value = Currency.displayMoney(supplierOwed, displayUnit),
                            modifier = Modifier.fillMaxWidth(),
                            tint = MaterialTheme.colorScheme.tertiary,
                            icon = Icons.Filled.LocalShipping
                        )
                    }
                }
            }
        }

        when {
            // Wave C task 4: error FIRST (a DB failure is an error
            // state, never an empty register), then the structural
            // skeleton while loading, then the true empty states.
            entriesError != null -> EmptyState(
                icon = Icons.Filled.ErrorOutline,
                title = "تعذّر تحميل الفواتير",
                hint = "حدث خطأ أثناء قراءة الفواتير — أعد فتح الشاشة، وإذا تكرّر فأعد تشغيل التطبيق",
                modifier = Modifier.weight(1f)
            )
            !entriesLoaded -> ListSkeleton(
                modifier = Modifier.weight(1f)
            )
            entries.isEmpty() -> EmptyState(
                icon = if (query.isBlank() && !unpaidOnly) Icons.Filled.ReceiptLong
                else Icons.Filled.SearchOff,
                title = when {
                    query.isBlank() && !unpaidOnly -> "لا فواتير بعد"
                    query.isBlank() && unpaidOnly -> "لا فواتير غير مدفوعة"
                    else -> "لا نتائج مطابقة"
                },
                modifier = Modifier.weight(1f)
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (sort == InvoiceSort.HIGHEST_DEBT) {
                    // Global biggest-first order — no date sections.
                    items(entries, key = { it.stableKey }, contentType = { "invoice_entry" }) { entry ->
                        InvoiceEntryItem(
                            entry = entry,
                            displayUnit = displayUnit,
                            onOpenInvoice = onOpenInvoice,
                            onOpenPurchase = onOpenPurchase,
                            modifier = Modifier.animateItem(
                                placementSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                            )
                        )
                    }
                } else {
                    groupedEntries.forEach { (bucket, bucketEntries) ->
                        stickyHeader(key = "inv_section_$bucket") {
                            InvoiceDateSectionHeader(
                                label = bucket,
                                count = bucketEntries.size
                            )
                        }
                        items(
                            bucketEntries,
                            key = { it.stableKey },
                            contentType = { "invoice_entry" }
                        ) { entry ->
                            InvoiceEntryItem(
                                entry = entry,
                                displayUnit = displayUnit,
                                onOpenInvoice = onOpenInvoice,
                                onOpenPurchase = onOpenPurchase,
                                modifier = Modifier.animateItem(
                                    placementSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One register row (extracted 1.5-B so the flat debt-sorted list and the
 * date-sectioned list share one rendering — no duplicated row code). */
@Composable
private fun InvoiceEntryItem(
    entry: InvoiceListEntry,
    displayUnit: DisplayUnit,
    onOpenInvoice: (Long) -> Unit,
    onOpenPurchase: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    // The placement animation is applied by the CALLER via [modifier]:
    // animateItem is a LazyItemScope member, so it only resolves
    // inside the LazyColumn items block (the CustomersScreen pattern) —
    // not inside this extracted row composable.
    Box(modifier) {
        when (entry) {
            is InvoiceListEntry.Sale -> SaleInvoiceRow(
                invoice = entry.invoice,
                remaining = entry.remaining,
                displayUnit = displayUnit,
                onClick = { onOpenInvoice(entry.invoice.id) }
            )
            is InvoiceListEntry.Purchase -> PurchaseInvoiceRow(
                purchase = entry.purchase,
                remaining = entry.remaining,
                displayUnit = displayUnit,
                onClick = { onOpenPurchase(entry.purchase.id) }
            )
        }
    }
}

/** Sticky date-section header: bucket label + count, on a solid background
 * so rows sliding underneath never show through. */
@Composable
private fun InvoiceDateSectionHeader(label: String, count: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                Numbers.int(count),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Debt-findability chip (1.5-B): the shared chip anatomy — 48dp hit box,
 * terracotta fill when selected, sand otherwise. */
@Composable
private fun DebtChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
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
                maxLines = 1
            )
        }
    }
}

/**
 * Date bucket of a timestamp for the register sections (local calendar):
 * today, yesterday, the current ISO week (Monday start, excluding today
 * and yesterday), anything older. Week boundaries match the Dashboard's
 * study periods.
 */
private fun debtDateBucket(createdAt: Long): String {
    val startOfDay: (Calendar) -> Calendar = { cal ->
        cal.apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    val today = startOfDay(Calendar.getInstance())
    val day = startOfDay(Calendar.getInstance().apply { timeInMillis = createdAt })
    if (day == today) return "اليوم"
    val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (day == yesterday) return "أمس"
    val weekStart = (today.clone() as Calendar).apply {
        add(Calendar.DAY_OF_YEAR, -((get(Calendar.DAY_OF_WEEK) + 5) % 7))
    }
    if (!day.before(weekStart)) return "هذا الأسبوع"
    return "أقدم"
}

/** Kind-icon squircle (v4): sale = peach/terracotta, purchase = olive. */
@Composable
private fun KindCircle(isSale: Boolean) {
    val container = if (isSale) MaterialTheme.colorScheme.primaryContainer
    else MaterialTheme.colorScheme.tertiaryContainer
    val content = if (isSale) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onTertiaryContainer
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (isSale) Icons.Filled.PointOfSale else Icons.Filled.LocalShipping,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun SaleInvoiceRow(
    invoice: InvoiceEntity,
    remaining: Double,
    displayUnit: DisplayUnit,
    onClick: () -> Unit
) {
    WarmCard(onClick = onClick) {
        // Layout law (build-165 device defect): the meta column and the
        // amounts column must NOT share one Row. In a Row the unweighted
        // amounts column is measured first, and its no-wrap texts (the
        // total, and «المتبقي…» with softWrap = false) claim their full
        // intrinsic width, leaving the weighted meta column a sliver in
        // which the serial and the date wrapped letter-by-letter. So:
        // header row on top (kind circle + meta at the full remaining
        // width), the amounts block below it at full card width, and
        // the serial/date pinned to a single non-wrapping line each.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            KindCircle(isSale = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    invoice.serial,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    invoice.customerName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1
                )
                Text(
                    Numbers.formatDateTime(invoice.createdAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MoneyText(
                value = invoice.total,
                unit = displayUnit,
                // Wave C task 4: the row total is MoneyRowStyle.
                style = MoneyRowStyle
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1.5-A1: the kind is a WORD, not only a colour.
                KindBadge("بيع", purchase = false)
                if (invoice.isUsd) MoneyChip("بالدولار $")
                if (remaining > 0.0) {
                    Text(
                        "المتبقي: ${Currency.displayMoney(remaining, displayUnit)}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(
                        "مدفوعة",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun PurchaseInvoiceRow(
    displayUnit: DisplayUnit,
    purchase: PurchaseInvoiceEntity,
    remaining: Double,
    onClick: () -> Unit
) {
    WarmCard(onClick = onClick) {
        // Same layout law as SaleInvoiceRow above: header row (kind
        // circle + meta at full remaining width, serial/date pinned to
        // one non-wrapping line each), amounts block below at full
        // card width — never side-by-side in one Row, where the
        // amounts' no-wrap texts starved the meta column to a sliver.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            KindCircle(isSale = false)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    purchase.serial,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    purchase.supplierName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1
                )
                Text(
                    Numbers.formatDateTime(purchase.createdAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MoneyText(
                value = purchase.total,
                unit = displayUnit,
                // Wave C task 4: the row total is MoneyRowStyle.
                style = MoneyRowStyle
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // 1.5-A1: the kind is a WORD, not only a colour.
                KindBadge("شراء", purchase = true)
                if (purchase.isUsd) MoneyChip("بالدولار $")
                if (remaining > 0.0) {
                    Text(
                        "المتبقي للمورّد: ${Currency.displayMoney(remaining, displayUnit)}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(
                        "مدفوعة",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }
    }
}
