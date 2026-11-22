package com.louay.storepos.ui.customers

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.louay.storepos.data.local.InvoiceEntity
import com.louay.storepos.data.local.PaymentEntity
import com.louay.storepos.data.local.ReturnEntity
import com.louay.storepos.data.repo.CustomerLedger
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.MoneyChip
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.PremiumTextField
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class CustomerDetailState(
    val loading: Boolean = true,
    val customer: CustomerEntity? = null,
    val invoices: List<InvoiceEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    /** All returns against this customer's invoices (per-invoice paid derivation). */
    val returns: List<ReturnEntity> = emptyList(),
    /** The shared ledger (v1.8.1) — the ONLY source of balance figures here. */
    val ledger: CustomerLedger? = null
) {
    /** Returns total per invoice id — the invoice-row paid figure's input. */
    val returnsByInvoice: Map<Long, Double>
        get() = returns.groupBy { it.invoiceId }.mapValues { e -> e.value.sumOf { it.total } }
    /** Signed balance: positive = debt on the customer, negative = credit in his favour. NEVER clamped. */
    val balance: Double get() = ledger?.balance ?: 0.0

    /** What the customer still owes (0 while he holds a credit). */
    val debtAmount: Double get() = ledger?.debtAmount ?: 0.0
    val invoiceCount: Int get() = invoices.size
}

class CustomerDetailViewModel(
    private val customerId: Long,
    private val storeRepository: StoreRepository,
    private val salesRepository: SalesRepository
) : ViewModel() {

    val state = MutableStateFlow(CustomerDetailState(loading = true))

    init {
        viewModelScope.launch {
            // Hardened: a data-layer throw is recorded as evidence (CrashTrap) and degrades
            // the screen instead of killing the process — this is the crash path under
            // investigation, so every stream below also carries a .catch safety net.
            val customer = try {
                storeRepository.getCustomer(customerId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CrashTrap.recordNonFatal(e, "customer_detail_load")
                state.value = CustomerDetailState(loading = false, customer = null)
                return@launch
            }
            if (customer == null) {
                // Genuine not-found (never existed or was deleted) — only reached
                // after the one-shot load finishes, never during loading.
                state.value = CustomerDetailState(loading = false, customer = null)
            } else {
                state.value = CustomerDetailState(loading = false, customer = customer)
                // Each stream updates only its own field: a failure in one stream
                // can no longer blank the screen or hide the customer header.
                launch {
                    salesRepository.observeInvoicesByCustomer(customerId)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            CrashTrap.recordNonFatal(e, "customer_invoices")
                            emit(emptyList())
                        }
                        .collect { list ->
                            state.value = state.value.copy(invoices = list)
                        }
                }
                launch {
                    salesRepository.observePaymentsByCustomer(customerId)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            CrashTrap.recordNonFatal(e, "customer_payments")
                            emit(emptyList())
                        }
                        .collect { list ->
                            state.value = state.value.copy(payments = list)
                        }
                }
                launch {
                    salesRepository.observeReturnsByCustomer(customerId)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            CrashTrap.recordNonFatal(e, "customer_returns")
                            emit(emptyList())
                        }
                        .collect { list ->
                            state.value = state.value.copy(returns = list)
                        }
                }
                launch {
                    salesRepository.observeCustomerLedger(customerId)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            CrashTrap.recordNonFatal(e, "customer_ledger")
                            emit(CustomerLedger(0.0, 0.0, 0.0, 0.0, emptyMap()))
                        }
                        .collect { ledger ->
                            state.value = state.value.copy(ledger = ledger)
                        }
                }
            }
        }
    }

    fun recordPayment(amount: Double) {
        viewModelScope.launch { salesRepository.recordPayment(customerId, amount) }
    }
}

/**
 * Customer detail — design v4 («دافئ حرفي»): DEEP TERRACOTTA hero balance
 * card (inverseSurface, cream Baloo numbers, amber accents), ledger tiles
 * as paper WarmCards, one dominant amber payment action, and invoice/
 * payment history as paper timeline rows. All figures come from the
 * shared ledger state, unchanged from dev.6.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomerDetailScreen(
    container: AppContainer,
    customerId: Long,
    onBack: () -> Unit,
    onOpenInvoice: (Long) -> Unit
) {
    val viewModel: CustomerDetailViewModel = viewModel(factory = viewModelFactory {
        initializer {
            CustomerDetailViewModel(customerId, container.storeRepository, container.salesRepository)
        }
    })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    var showPayDialog by remember { mutableStateOf(false) }
    // 1.5-B debt findability on this customer's invoice history: sort +
    // unpaid-only filter. Ledger figures are only READ here, never
    // redistributed («كل شي لحال»).
    var detailDebtSort by remember { mutableStateOf(false) }
    var detailUnpaidOnly by remember { mutableStateOf(false) }
    // (invoice, live remaining) pairs: the ledger remaining is the same
    // truthful figure the rows already showed; the pair just lets the
    // sort/filter reuse it without recomputing per row.
    val detailDisplayedInvoices = remember(
        state.invoices, state.ledger, detailUnpaidOnly, detailDebtSort
    ) {
        val withRemaining = state.invoices.map { invoice ->
            invoice to (state.ledger?.remainingFor(invoice.id) ?: invoice.remaining)
        }
        val filtered = if (detailUnpaidOnly) {
            withRemaining.filter { it.second > 0.0 }
        } else {
            withRemaining
        }
        if (detailDebtSort) {
            filtered.sortedByDescending { it.second }
        } else {
            filtered.sortedByDescending { it.first.createdAt }
        }
    }
    // Date sections (chronological mode only — the debt sort is a global
    // biggest-first order, like the invoices register).
    val detailGroupedInvoices = remember(detailDisplayedInvoices, detailDebtSort) {
        if (detailDebtSort) {
            emptyList()
        } else {
            listOf("اليوم", "أمس", "هذا الأسبوع", "أقدم").mapNotNull { bucket ->
                val list = detailDisplayedInvoices.filter {
                    customerDetailDateBucket(it.first.createdAt) == bucket
                }
                if (list.isNotEmpty()) bucket to list else null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Text(
                "ملف الزبون",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        val customer = state.customer
        if (state.loading) {
            Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }
        if (customer == null) {
            EmptyState(
                icon = Icons.Filled.ReceiptLong,
                title = "الزبون غير موجود",
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        // Responsive pass (2026-10-30): detail column centers on tablets.
        val custDetailSidePad = com.louay.storepos.ui.theme.rememberContentSidePadding()
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = custDetailSidePad, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item {
                // Inverse hero: identity + the ONE balance figure, display type.
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.inverseSurface
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val initials = remember(customer.name) {
                                customer.name.trim().split(Regex("\\s+"))
                                    .filter { it.isNotBlank() }.take(2)
                                    .joinToString("") { it.first().toString() }
                                    .ifBlank { "؟" }
                            }
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.inversePrimary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    initials,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.inverseSurface
                                )
                            }
                            Spacer(Modifier.size(12.dp))
                            Column {
                                Text(
                                    customer.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = com.louay.storepos.ui.theme.ThmanyahFamily
                                )
                                if (customer.phone.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Phone, contentDescription = null,
                                            modifier = Modifier.size(15.dp),
                                            tint = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                                        )
                                        Text(
                                            " " + customer.phone,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        val headerLedger = state.ledger
                        if (headerLedger != null && headerLedger.balance < -0.001) {
                            // Customer credit (v1.8.1): the shop owes HIM money —
                            // its own label and an amber display amount; a
                            // negative balance is never clamped to «0.00».
                            Text(
                                "رصيد دائن لصالح الزبون",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                            )
                            Text(
                                Currency.displayMoney(headerLedger.creditAmount, displayUnit),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.inversePrimary,
                                fontWeight = FontWeight.ExtraBold
                            )
                        } else {
                            Text(
                                "الرصيد المستحق (الدين)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                            )
                            Text(
                                Currency.displayMoney(state.debtAmount, displayUnit),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        if (headerLedger != null) {
                            Spacer(Modifier.height(10.dp))
                            when {
                                headerLedger.balance < -0.001 ->
                                    MoneyChip("رصيد دائن لصالح الزبون", settled = true)
                                state.debtAmount > 0.0 ->
                                    MoneyChip("دين مستحق", debt = true)
                                else ->
                                    MoneyChip("مسدد بالكامل", settled = true)
                            }
                        }
                    }
                }
            }
            item {
                // Ledger tiles (v1.8.1): purchases / returns / CASH paid are
                // three separate figures — a return is never folded into
                // «paid». «المردود نقدًا» appears only when cash was
                // actually handed back for some return.
                val ledger = state.ledger
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("ملخص الحساب")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LedgerStatCard(
                            "إجمالي المشتريات",
                            Currency.displayMoney(ledger?.totalPurchases ?: 0.0, displayUnit),
                            Modifier.weight(1f)
                        )
                        LedgerStatCard(
                            "إجمالي المرتجعات",
                            Currency.displayMoney(ledger?.totalReturns ?: 0.0, displayUnit),
                            Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LedgerStatCard(
                            "إجمالي المدفوع نقدًا",
                            Currency.displayMoney(ledger?.cashPaid ?: 0.0, displayUnit),
                            Modifier.weight(1f)
                        )
                        LedgerStatCard(
                            "عدد الفواتير",
                            Numbers.int(state.invoiceCount),
                            Modifier.weight(1f)
                        )
                    }
                    if ((ledger?.cashRefunded ?: 0.0) > 0.0) {
                        LedgerStatCard(
                            "المردود نقدًا للزبون",
                            Currency.displayMoney(ledger?.cashRefunded ?: 0.0, displayUnit),
                            Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("الإجراءات")
                    PrimaryButton(
                        text = "تسديد دفعة",
                        icon = Icons.Filled.Payments,
                        onClick = { showPayDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.debtAmount > 0.0
                    )
                    // Wave C task 3: debt-reminder contact actions for a
                    // debtor with a phone — call + WhatsApp quoting the
                    // live ledger debt (same shared actions as the list).
                    if (state.debtAmount > 0.0 && customer.phone.isNotBlank()) {
                        DebtReminderActions(
                            phone = customer.phone,
                            message = customerDebtReminderMessage(
                                customer.name, state.debtAmount, displayUnit
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                // 1.5-B debt findability: sort + unpaid-only filter above
                // this customer's invoice history (same controls as the
                // unified register, scoped to this customer).
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("سجل الفواتير")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CustomerDetailDebtChip(
                            label = "الأحدث",
                            selected = !detailDebtSort,
                            onClick = { detailDebtSort = false }
                        )
                        CustomerDetailDebtChip(
                            label = "الأكثر ديناً أولاً",
                            selected = detailDebtSort,
                            onClick = { detailDebtSort = true }
                        )
                        CustomerDetailDebtChip(
                            label = "غير مدفوعة فقط",
                            selected = detailUnpaidOnly,
                            onClick = { detailUnpaidOnly = !detailUnpaidOnly }
                        )
                    }
                }
            }
            if (detailDisplayedInvoices.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.ReceiptLong,
                        title = if (state.invoices.isEmpty()) "لا فواتير بعد"
                        else "لا فواتير غير مدفوعة",
                        modifier = Modifier.fillMaxWidth().height(220.dp)
                    )
                }
            } else if (detailDebtSort) {
                // Global biggest-first order — no date sections.
                items(
                    detailDisplayedInvoices,
                    key = { "inv_${it.first.id}" },
                    contentType = { "customer_invoice" }
                ) { (invoice, rowRemaining) ->
                    CustomerInvoiceRow(
                        invoice = invoice,
                        rowRemaining = rowRemaining,
                        returnsTotal = state.returnsByInvoice[invoice.id] ?: 0.0,
                        displayUnit = displayUnit,
                        onClick = { onOpenInvoice(invoice.id) }
                    )
                }
            } else {
                detailGroupedInvoices.forEach { (bucket, bucketInvoices) ->
                    stickyHeader(key = "cust_inv_section_$bucket") {
                        CustomerDetailDateSectionHeader(
                            label = bucket,
                            count = bucketInvoices.size
                        )
                    }
                    items(
                        bucketInvoices,
                        key = { "inv_${it.first.id}" },
                        contentType = { "customer_invoice" }
                    ) { (invoice, rowRemaining) ->
                        CustomerInvoiceRow(
                            invoice = invoice,
                            rowRemaining = rowRemaining,
                            returnsTotal = state.returnsByInvoice[invoice.id] ?: 0.0,
                            displayUnit = displayUnit,
                            onClick = { onOpenInvoice(invoice.id) }
                        )
                    }
                }
            }
            if (state.payments.isNotEmpty()) {
                item {
                    SectionHeader("سجل الدفعات")
                }
                items(state.payments, key = { "pay_${it.id}" }, contentType = { "customer_payment" }) { payment ->
                    WarmCard {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TimelineDot(Icons.Filled.Payments, supplier = true)
                            Column(Modifier.weight(1f)) {
                                Text(payment.note.ifBlank { "دفعة" }, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    Numbers.formatDateTime(payment.createdAt),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                Currency.displayMoney(payment.amount, displayUnit),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(Spacing.sm)) }
        }
    }

    if (showPayDialog) {
        var amountText by remember { mutableStateOf("") }
        var payError by remember { mutableStateOf<String?>(null) }
        AppDialog(
            onDismissRequest = { showPayDialog = false },
            title = "تسديد دفعة",
            confirmText = "تسجيل الدفعة",
            onConfirm = {
                // v1.3: the field is denominated in the display unit —
                // convert back to canonical OLD before validating/storing.
                val amount = Currency.fromDisplay(Numbers.parseDecimal(amountText), displayUnit)
                when {
                    amount <= 0.0 -> payError = "أدخل مبلغًا صحيحًا أكبر من صفر"
                    amount > state.debtAmount + 0.001 -> payError = "المبلغ أكبر من الدين المستحق"
                    else -> {
                        viewModel.recordPayment(amount)
                        // v1.10: money received — the coin sound.
                        container.soundManager.play(
                            com.louay.storepos.util.SoundEvent.PAYMENT
                        )
                        showPayDialog = false
                    }
                }
            },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("الدين الحالي: ${Currency.displayMoney(state.debtAmount, displayUnit)}")
                    PremiumTextField(
                        value = amountText,
                        onValueChange = { amountText = Numbers.sanitizeDecimal(it); payError = null },
                        label = "مبلغ الدفعة (${Currency.displayUnitLabel(displayUnit)})",
                        keyboardType = KeyboardType.Decimal
                    )
                    // 1.5-A1: one-tap full settlement.
                    TextButton(onClick = {
                        amountText = Numbers.editable(Currency.toDisplay(state.debtAmount, displayUnit))
                        payError = null
                    }) { Text("تسديد كامل") }
                    payError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        )
    }
}

/** Timeline entry dot: a tonal circle carrying the entry kind's icon. */
@Composable
private fun TimelineDot(icon: ImageVector, supplier: Boolean = false) {
    val container = if (supplier) MaterialTheme.colorScheme.secondaryContainer
    else MaterialTheme.colorScheme.primaryContainer
    val content = if (supplier) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onPrimaryContainer
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(21.dp))
    }
}

/**
 * One invoice row of the customer's history (extracted 1.5-B so the flat
 * debt-sorted list and the date-sectioned list share one rendering).
 * Figures are unchanged from the pre-1.5-B row: المتبقي is the truthful
 * shared-ledger figure (PINNED model), and المدفوع is DERIVED exactly
 * like the invoice screen (total − this invoice's returns − live
 * remaining) — the stored invoice.paid is frozen at sale time.
 */
@Composable
private fun CustomerInvoiceRow(
    invoice: InvoiceEntity,
    rowRemaining: Double,
    returnsTotal: Double,
    displayUnit: DisplayUnit,
    onClick: () -> Unit
) {
    WarmCard(onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TimelineDot(Icons.Filled.ReceiptLong)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(invoice.serial, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        Numbers.formatDate(invoice.createdAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val rowPaid = invoice.total - returnsTotal - rowRemaining
                // 1.5-A1: المتبقي is its OWN element — the currency unit
                // prints ONCE per row (on the remaining line / chip row),
                // the total and paid ride number-only on the first line,
                // and a settled invoice says so in words.
                Text(
                    "المجموع ${Currency.displayNumber(invoice.total, displayUnit)} • المدفوع ${Currency.displayNumber(rowPaid, displayUnit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (rowRemaining > 0.0) {
                    Text(
                        "المتبقي ${Currency.displayMoney(rowRemaining, displayUnit)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    MoneyChip("مسدد", settled = true)
                }
            }
        }
    }
}

/** Sticky date-section header for the customer's invoice history. */
@Composable
private fun CustomerDetailDateSectionHeader(label: String, count: Int) {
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
private fun CustomerDetailDebtChip(label: String, selected: Boolean, onClick: () -> Unit) {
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
 * Date bucket of a timestamp (local calendar): today, yesterday, the
 * current ISO week (Monday start, excluding today and yesterday),
 * anything older — the same buckets as the invoices register.
 */
private fun customerDetailDateBucket(createdAt: Long): String {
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

/** One labelled figure of the customer's ledger tiles (paper WarmCard, v4). */
@Composable
private fun LedgerStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    WarmCard(modifier = modifier) {
        Column {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}
