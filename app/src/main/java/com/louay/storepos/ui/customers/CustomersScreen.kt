package com.louay.storepos.ui.customers

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.SupplierBalanceRow
import com.louay.storepos.data.local.SupplierEntity
import com.louay.storepos.data.repo.ExportRepository
import com.louay.storepos.data.repo.ExportedFile
import com.louay.storepos.data.repo.PurchaseRepository
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.CustomerFormDialog
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.MoneyText
import com.louay.storepos.ui.designsystem.PremiumTextField
import com.louay.storepos.ui.designsystem.SearchPill
import com.louay.storepos.ui.designsystem.SegmentedGroup
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.SoundEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CustomersViewModel(
    private val storeRepository: StoreRepository,
    private val exportRepository: ExportRepository,
    salesRepository: SalesRepository,
    private val purchaseRepository: PurchaseRepository
) : ViewModel() {
    // Hardened with the crash trap: a DAO throw degrades to an empty list + recorded
    // evidence instead of an uncaught flow exception killing the process.
    // 1.5-A1: loading ≠ empty + distinct error states for both segments.
    val customersLoaded = MutableStateFlow(false)
    val customersError = MutableStateFlow<String?>(null)
    val suppliersLoaded = MutableStateFlow(false)
    val suppliersError = MutableStateFlow<String?>(null)

    val customers = storeRepository.observeCustomers()
        .onEach {
            customersLoaded.value = true
            customersError.value = null
        }
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "customers_list")
            customersError.value = "تعذّر تحميل الزبائن"
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Segment summary (customers): Σ positive shared-ledger balances. */
    val customersOutstanding: StateFlow<Double> = salesRepository.observeCustomerBalances()
        .map { rows -> rows.sumOf { maxOf(0.0, it.balance) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    /**
     * Per-customer signed balances (v3 list chips) — the SAME shared-ledger
     * rows behind [customersOutstanding], keyed by customer id. Positive =
     * the customer owes the shop; negative = credit in his favour.
     */
    val customerBalances: StateFlow<Map<Long, Double>> = salesRepository.observeCustomerBalances()
        .map { rows -> rows.associate { it.customerId to it.balance } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // ---- Suppliers (moved here in dev.5 — they live WITH the customers) ----
    val suppliers: StateFlow<List<SupplierEntity>> = purchaseRepository.observeSuppliers()
        .onEach {
            suppliersLoaded.value = true
            suppliersError.value = null
        }
        .catch { e ->
            if (e is CancellationException) throw e
            CrashTrap.recordNonFatal(e, "suppliers_list")
            suppliersError.value = "تعذّر تحميل المورّدين"
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Per-supplier SIGNED balances from the shared supplier ledger
     * (DB v11) — the same rows behind the segment summary. Positive =
     * the shop owes the supplier; negative = an advance in the shop's
     * favour, exactly like [customerBalances].
     */
    val supplierBalances: StateFlow<List<SupplierBalanceRow>> =
        purchaseRepository.observeSupplierBalances()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Wave C task 3: the dialog-only supplier streams + settlement above
    // are deleted with the retired SupplierAccountDialog (grep-proven
    // zero references) — SupplierDetailViewModel now owns those streams,
    // and the list-level settlement moved onto the detail screen.

    fun save(customer: CustomerEntity) {
        viewModelScope.launch {
            if (customer.id == 0L) storeRepository.addCustomer(customer)
            else storeRepository.updateCustomer(customer)
        }
    }

    /**
     * Delete refusals (dev.7): the repositories throw when the party has
     * invoices or a balance — surfaced to the screen as a one-shot message
     * instead of dying silently inside the launch.
     */
    private val _deleteError = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val deleteError: SharedFlow<String> = _deleteError.asSharedFlow()

    fun delete(customer: CustomerEntity) {
        viewModelScope.launch {
            runCatching { storeRepository.deleteCustomer(customer) }
                .onFailure { _deleteError.tryEmit(it.message ?: "تعذر الحذف") }
        }
    }

    fun saveSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            if (supplier.id == 0L) purchaseRepository.addSupplier(supplier)
            else purchaseRepository.updateSupplier(supplier)
        }
    }

    fun deleteSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            runCatching { purchaseRepository.deleteSupplier(supplier) }
                .onFailure { _deleteError.tryEmit(it.message ?: "تعذر الحذف") }
        }
    }

    suspend fun exportCustomers(): ExportedFile = exportRepository.exportCustomers()
}

/** The two segments of the people page (dev.5): customers / suppliers. */
private enum class PeopleTab(val label: String) {
    CUSTOMERS("الزبائن"),
    SUPPLIERS("الموردون")
}

// ---------------------------------------------------------------------------
// Design v4 screen-local anatomy («دافئ حرفي»): sand avatar with Baloo
// initials, a kind chip (زبون peach / مورّد olive) and a sand-circle icon
// action. Search + segmented control come from the shared v4 contract.
// ---------------------------------------------------------------------------

/** Avatar circle with the person's initials (first letters of the first two words). */
@Composable
private fun WarmAvatar(name: String, supplier: Boolean = false) {
    val initials = remember(name) {
        name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            .take(2).joinToString("") { it.first().toString() }
            .ifBlank { "؟" }
    }
    val container = if (supplier) MaterialTheme.colorScheme.tertiaryContainer
    else MaterialTheme.colorScheme.surfaceContainer
    val content = if (supplier) MaterialTheme.colorScheme.onTertiaryContainer
    else MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Text(
            initials,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = ThmanyahFamily,
                fontWeight = FontWeight.Bold
            ),
            color = content
        )
    }
}

/** Sand-circle icon action (v4): 44dp sand disc, brown icon. */
@Composable
private fun SandIconAction(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) { content() }
    }
}

@Composable
private fun V3PhoneLine(phone: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Filled.Phone, contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            " " + phone,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * «الزبائن والموردون» (dev.5, owner's information architecture): ONE page
 * for every person the shop deals with. Design v4 composition («دافئ
 * حرفي»): large Baloo title, sand search pill, warm segmented group,
 * paper summary card, WarmCard avatar rows with Baloo money balances,
 * one dominant amber pill add-action per segment.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CustomersScreen(
    container: AppContainer,
    onOpenCustomer: (Long) -> Unit,
    // Wave C task 3: suppliers now open a full detail screen (like
    // customers) instead of the text-only account dialog. Default keeps
    // existing call sites compiling; AppNav passes the real navigation.
    onOpenSupplier: (Long) -> Unit = {}
) {
    val viewModel: CustomersViewModel = viewModel(factory = viewModelFactory {
        initializer {
            CustomersViewModel(
                container.storeRepository,
                container.exportRepository,
                container.salesRepository,
                container.purchaseRepository
            )
        }
    })
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val customers by viewModel.customers.collectAsStateWithLifecycle()
    val customersLoaded by viewModel.customersLoaded.collectAsStateWithLifecycle()
    val customersError by viewModel.customersError.collectAsStateWithLifecycle()
    val suppliersLoaded by viewModel.suppliersLoaded.collectAsStateWithLifecycle()
    val suppliersError by viewModel.suppliersError.collectAsStateWithLifecycle()
    val customersOutstanding by viewModel.customersOutstanding.collectAsStateWithLifecycle()
    val customerBalances by viewModel.customerBalances.collectAsStateWithLifecycle()
    val suppliers by viewModel.suppliers.collectAsStateWithLifecycle()
    val supplierBalances by viewModel.supplierBalances.collectAsStateWithLifecycle()
    val balanceBySupplier = remember(supplierBalances) {
        supplierBalances.associate { it.supplierId to it.balance }
    }
    // Σ of the POSITIVE side only: one supplier's advance never offsets
    // another's payable (the customer segment's rule, mirrored).
    val suppliersOwed = remember(supplierBalances) {
        supplierBalances.sumOf { maxOf(0.0, it.balance) }
    }

    var tab by remember { mutableStateOf(PeopleTab.CUSTOMERS) }
    var query by remember { mutableStateOf("") }
    // 1.5-B: the ~290dp header collapses with scroll — the title row +
    // search stay pinned, while the segmented control + summary card
    // fold away once the list moves, and return on scroll-up. Both
    // segments share one list state; switching tabs scrolls back to top.
    val peopleListState = rememberLazyListState()
    val peopleHeaderCollapsed by remember {
        derivedStateOf {
            peopleListState.firstVisibleItemIndex > 0 ||
                peopleListState.firstVisibleItemScrollOffset > 0
        }
    }
    var editing by remember { mutableStateOf<CustomerEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var editingSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var showSupplierDialog by remember { mutableStateOf(false) }
    // Wave C task 3: no list-level supplier settle state — settlement
    // lives on the supplier detail screen (reached by tapping a row).
    var exporting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Delete refusals from the repositories (party has invoices/balance).
    androidx.compose.runtime.LaunchedEffect(viewModel) {
        viewModel.deleteError.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    val filtered = remember(customers, query) {
        if (query.isBlank()) customers
        else customers.filter {
            it.name.contains(query.trim(), ignoreCase = true) || it.phone.contains(query.trim())
        }
    }
    val filteredSuppliers = remember(suppliers, query) {
        if (query.isBlank()) suppliers
        else suppliers.filter {
            it.name.contains(query.trim(), ignoreCase = true) || it.phone.contains(query.trim())
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = Spacing.sm)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        // 1.5.2 (committee item 3): the big in-content title
                        // duplicated the TopAppBar — the count line alone
                        // now heads the screen.
                        Text(
                            if (tab == PeopleTab.CUSTOMERS) "${Numbers.int(customers.size)} زبون"
                            else "${Numbers.int(suppliers.size)} مورّد",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (tab == PeopleTab.CUSTOMERS) {
                        if (exporting) {
                            CircularProgressIndicator(Modifier.size(28.dp))
                        } else {
                            SandIconAction(onClick = {
                                exporting = true
                                scope.launch {
                                    runCatching { viewModel.exportCustomers() }
                                        .onSuccess { exported ->
                                            Toast.makeText(
                                                context,
                                                "تم حفظ ملف الإكسل في ${exported.downloadsLabel}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                            val intent = container.exportRepository.shareIntent(exported.file)
                                            context.startActivity(Intent.createChooser(intent, "مشاركة ملف الزبائن"))
                                        }
                                        .onFailure {
                                            Toast.makeText(context, "فشل التصدير: ${it.message}", Toast.LENGTH_LONG).show()
                                        }
                                    exporting = false
                                }
                            }) {
                                Icon(Icons.Filled.FileDownload, contentDescription = "تصدير إكسل")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(Spacing.md))
                // 1.5.2 (committee item 4): the search sits directly under
                // the header row like every other section screen, and stays
                // pinned while the block below folds away on scroll.
                SearchPill(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = if (tab == PeopleTab.CUSTOMERS) "ابحث بالاسم أو الرقم…"
                    else "ابحث باسم المورّد أو رقمه…"
                )
                Spacer(Modifier.height(Spacing.md))
                // 1.5-B: collapsible block — segmented control + summary card.
                AnimatedVisibility(
                    visible = !peopleHeaderCollapsed,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                SegmentedGroup(
                    options = PeopleTab.entries.map { it.label },
                    selectedIndex = PeopleTab.entries.indexOf(tab),
                    onSelect = {
                        tab = PeopleTab.entries[it]
                        query = ""
                        scope.launch { peopleListState.scrollToItem(0) }
                    }
                )
                // Segment summary card: the money owed in this segment's direction.
                // 1.5.2 (committee item 4): the unpaid-accounts count fills
                // the card's previously empty side — the evening question
                // «how many still owe me?» next to the total itself.
                WarmCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (tab == PeopleTab.CUSTOMERS) "إجمالي المستحق من الزبائن"
                                else "إجمالي المستحق للمورّدين",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            MoneyText(
                                value = if (tab == PeopleTab.CUSTOMERS) customersOutstanding else suppliersOwed,
                                unit = displayUnit,
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "حسابات غير مسددة",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                Numbers.int(
                                    if (tab == PeopleTab.CUSTOMERS)
                                        customerBalances.values.count { it > 0.0 }
                                    else supplierBalances.count { it.balance > 0.0 }
                                ),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
                } // collapsible Column
                } // AnimatedVisibility
            }

            when (tab) {
                PeopleTab.CUSTOMERS -> {
                    when {
                        customersError != null -> EmptyState(
                            icon = Icons.Filled.ErrorOutline,
                            title = "تعذّر تحميل الزبائن",
                            hint = "حدث خطأ أثناء القراءة — أعد فتح الشاشة، وإذا تكرّر فأعد تشغيل التطبيق",
                            modifier = Modifier.weight(1f)
                        )
                        !customersLoaded -> Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                        customers.isEmpty() -> EmptyState(
                            icon = Icons.Filled.People,
                            title = "لا زبائن بعد",
                            modifier = Modifier.weight(1f)
                        )
                        filtered.isEmpty() -> EmptyState(
                            icon = Icons.Filled.Search,
                            title = "لا نتائج",
                            modifier = Modifier.weight(1f)
                        )
                        else -> LazyColumn(
                            state = peopleListState,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = Spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(filtered, key = { "customer_${it.id}" }, contentType = { "customer_row" }) { customer ->
                                Box(
                                    Modifier.animateItem(
                                        placementSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                                    )
                                ) {
                                    WarmCard(onClick = { onOpenCustomer(customer.id) }) {
                                        val balance = customerBalances[customer.id] ?: 0.0
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            WarmAvatar(customer.name)
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                // 1.5.2 (committee item 4): the
                                                // «زبون» kind chip is gone — inside
                                                // the customers tab it carried zero
                                                // information and squeezed long names.
                                                Text(
                                                    customer.name,
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontFamily = ThmanyahFamily,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                )
                                                if (customer.phone.isNotBlank()) {
                                                    V3PhoneLine(customer.phone)
                                                }
                                            }
                                            when {
                                                balance > 0.0 -> Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        "عليه",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                    MoneyText(
                                                        value = balance,
                        unit = displayUnit,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                                balance < 0.0 -> Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        "له",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.tertiary
                                                    )
                                                    MoneyText(
                                                        value = -balance,
                        unit = displayUnit,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        color = MaterialTheme.colorScheme.tertiary
                                                    )
                                                }
                                                else -> Text(
                                                    "خالص",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.tertiary
                                                )
                                            }
                                            IconButton(onClick = { editing = customer; showDialog = true }) {
                                                Icon(Icons.Filled.Edit, contentDescription = "تعديل")
                                            }
                                        }
                                        // Wave C task 3: debtor rows carry call +
                                        // WhatsApp debt reminders (phone present only).
                                        if (balance > 0.0 && customer.phone.isNotBlank()) {
                                            Spacer(Modifier.height(8.dp))
                                            DebtReminderActions(
                                                phone = customer.phone,
                                                message = customerDebtReminderMessage(
                                                    customer.name, balance, displayUnit
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                PeopleTab.SUPPLIERS -> {
                    when {
                        suppliersError != null -> EmptyState(
                            icon = Icons.Filled.ErrorOutline,
                            title = "تعذّر تحميل المورّدين",
                            hint = "حدث خطأ أثناء القراءة — أعد فتح الشاشة، وإذا تكرّر فأعد تشغيل التطبيق",
                            modifier = Modifier.weight(1f)
                        )
                        !suppliersLoaded -> Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                        suppliers.isEmpty() -> EmptyState(
                            icon = Icons.Filled.LocalShipping,
                            title = "لا مورّدين بعد",
                            modifier = Modifier.weight(1f)
                        )
                        filteredSuppliers.isEmpty() -> EmptyState(
                            icon = Icons.Filled.Search,
                            title = "لا نتائج",
                            modifier = Modifier.weight(1f)
                        )
                        else -> LazyColumn(
                            state = peopleListState,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = Spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(
                                filteredSuppliers,
                                key = { "supplier_${it.id}" },
                                contentType = { "supplier_row" }
                            ) { supplier ->
                                Box(
                                    Modifier.animateItem(
                                        placementSpec = spring(dampingRatio = 0.82f, stiffness = 420f)
                                    )
                                ) {
                                    SupplierRow(
                                        supplier = supplier,
                                        balance = balanceBySupplier[supplier.id] ?: 0.0,
                                        displayUnit = displayUnit,
                                        onEdit = { editingSupplier = supplier; showSupplierDialog = true },
                                        onOpen = { onOpenSupplier(supplier.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ONE dominant add action, per segment — v4 amber pill FAB.
        when (tab) {
            PeopleTab.CUSTOMERS -> ExtendedFloatingActionButton(
                onClick = { editing = null; showDialog = true },
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                text = { Text("إضافة زبون") },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
            )
            PeopleTab.SUPPLIERS -> ExtendedFloatingActionButton(
                onClick = {
                    container.soundManager.play(SoundEvent.CLICK)
                    editingSupplier = null
                    showSupplierDialog = true
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("إضافة مورّد") },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
            )
        }
    }

    if (showDialog) {
        CustomerFormDialog(
            initial = editing,
            onDismiss = { showDialog = false },
            onSave = { customer ->
                viewModel.save(customer)
                showDialog = false
            },
            onDelete = editing?.let { customer ->
                {
                    container.soundManager.play(SoundEvent.DELETE)
                    viewModel.delete(customer)
                    showDialog = false
                }
            }
        )
    }

    if (showSupplierDialog) {
        SupplierFormDialog(
            initial = editingSupplier,
            onDismiss = { showSupplierDialog = false },
            onSave = { supplier ->
                viewModel.saveSupplier(supplier)
                showSupplierDialog = false
            },
            onDelete = editingSupplier?.let { supplier ->
                {
                    container.soundManager.play(SoundEvent.DELETE)
                    viewModel.deleteSupplier(supplier)
                    showSupplierDialog = false
                }
            }
        )
    }

    // Wave C task 3: the supplier account dialog is retired — tapping a
    // supplier row now opens SupplierDetailScreen, which owns the
    // settlement action (via the shared SupplierSettleDialog) itself.
    // No list-level settle state remains: it was reachable only through
    // the retired dialog.
}

@Composable
private fun SupplierRow(
    supplier: SupplierEntity,
    balance: Double,
    displayUnit: DisplayUnit,
    onEdit: () -> Unit,
    onOpen: () -> Unit
) {
    WarmCard(onClick = onOpen) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WarmAvatar(supplier.name, supplier = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                // 1.5.2: the «مورّد» kind chip removed, same as the customers tab.
                Text(
                    supplier.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = ThmanyahFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                )
                if (supplier.phone.isNotBlank()) {
                    V3PhoneLine(supplier.phone)
                }
            }
            when {
                balance > 0.0 -> Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "مستحق له",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    MoneyText(
                        value = balance,
                        unit = displayUnit,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                // Overpaid supplier (DB v11): the signed ledger balance is
                // shown truthfully as an advance in the shop's favour —
                // the mirror of the customer row's «له» credit branch.
                balance < 0.0 -> Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "لنا عنده",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    MoneyText(
                        value = -balance,
                        unit = displayUnit,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                else -> Text(
                    "لا مستحقات",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "تعديل")
            }
        }
        // Wave C task 3: rows with a live balance carry call + WhatsApp
        // contact actions (phone present only); the message words the
        // live ledger figure — payable owed, or advance held.
        if (balance != 0.0 && supplier.phone.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            DebtReminderActions(
                phone = supplier.phone,
                message = if (balance > 0.0) {
                    supplierPayableReminderMessage(supplier.name, balance, displayUnit)
                } else {
                    supplierCreditReminderMessage(supplier.name, -balance, displayUnit)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * «تسديد دفعة» for a supplier (DB v11) — the field-for-field twin of the
 * customer settlement dialog in CustomerDetailScreen: SYP amount only
 * (the customer dialog has no currency switching, so neither does this),
 * validated against the supplier's live outstanding. Shared by the
 * suppliers segment and the purchase detail screen — a settlement is
 * supplier-level money in both places, like the customer's.
 */
@Composable
fun SupplierSettleDialog(
    supplierName: String,
    outstanding: Double,
    displayUnit: DisplayUnit,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var payError by remember { mutableStateOf<String?>(null) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = "تسديد دفعة",
        confirmText = "تسجيل الدفعة",
        onConfirm = {
            // v1.3: the field is denominated in the display unit —
            // convert back to canonical OLD before validating/storing.
            val amount = Currency.fromDisplay(Numbers.parseDecimal(amountText), displayUnit)
            when {
                amount <= 0.0 -> payError = "أدخل مبلغًا صحيحًا أكبر من صفر"
                amount > outstanding + 0.001 -> payError = "المبلغ أكبر من المستحق الحالي"
                else -> onConfirm(amount)
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("المورّد: $supplierName")
                Text("المستحق الحالي: ${Currency.displayMoney(outstanding, displayUnit)}")
                // 1.5-A1: the settlement's scope is stated, not implied —
                // a supplier payment distributes over his OLDEST invoices
                // first (FIFO), exactly like the ledger does.
                Text(
                    "تُوزَّع الدفعة على فواتير المورّد الأقدم أولًا",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PremiumTextField(
                    value = amountText,
                    onValueChange = { amountText = Numbers.sanitizeDecimal(it); payError = null },
                    label = "مبلغ الدفعة (${Currency.displayUnitLabel(displayUnit)})",
                    keyboardType = KeyboardType.Decimal
                )
                // 1.5-A1: one-tap full settlement.
                TextButton(onClick = {
                    amountText = Numbers.editable(Currency.toDisplay(outstanding, displayUnit))
                    payError = null
                }) { Text("تسديد كامل") }
                payError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    )
}

/**
 * Add/edit supplier dialog — moved here WITH the suppliers segment in
 * dev.5 (identical behavior to its dev.4 purchases home): name required,
 * phone optional-but-validated, delete offered on edit. A purchase can
 * also type a NEW supplier inline at creation, so this registry dialog
 * never forces a phone.
 */
@Composable
fun SupplierFormDialog(
    initial: SupplierEntity?,
    onDismiss: () -> Unit,
    onSave: (SupplierEntity) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    AppDialog(
        onDismissRequest = onDismiss,
        title = if (initial == null) "إضافة مورّد" else "تعديل مورّد",
        confirmText = "حفظ",
        onConfirm = {
            when {
                name.isBlank() -> error = "اسم المورّد مطلوب"
                phone.isNotBlank() && !Numbers.isValidPhone(phone) ->
                    error = "أدخل رقم هاتف صحيح (7 إلى 15 رقمًا)"
                else -> onSave(
                    SupplierEntity(
                        id = initial?.id ?: 0,
                        name = name.trim(),
                        phone = phone,
                        createdAt = initial?.createdAt ?: System.currentTimeMillis()
                    )
                )
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PremiumTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = "اسم المورّد"
                )
                PremiumTextField(
                    value = phone,
                    onValueChange = { phone = Numbers.sanitizePhone(it); error = null },
                    label = "رقم الهاتف",
                    keyboardType = KeyboardType.Phone
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("حذف هذا المورّد", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    )
}
