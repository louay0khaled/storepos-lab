package com.louay.storepos.ui.customers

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.PurchaseInvoiceEntity
import com.louay.storepos.data.local.SupplierEntity
import com.louay.storepos.data.local.SupplierPaymentEntity
import com.louay.storepos.data.repo.PurchaseRepository
import com.louay.storepos.data.repo.SupplierLedger
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.MoneyChip
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.util.CrashTrap
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.SoundEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class SupplierDetailState(
    val loading: Boolean = true,
    val supplier: SupplierEntity? = null,
    val purchases: List<PurchaseInvoiceEntity> = emptyList(),
    val payments: List<SupplierPaymentEntity> = emptyList(),
    /** The shared supplier ledger (DB v11) — the ONLY source of balance figures here. */
    val ledger: SupplierLedger? = null
) {
    /** Signed balance: positive = shop owes the supplier, negative = advance in the shop's favour. NEVER clamped. */
    val balance: Double get() = ledger?.rawBalance ?: 0.0

    /** What the shop still owes this supplier (0 while holding a credit). */
    val outstanding: Double get() = ledger?.outstanding ?: 0.0
    val creditAmount: Double get() = ledger?.creditAmount ?: 0.0
    val purchaseCount: Int get() = purchases.size
}

class SupplierDetailViewModel(
    private val supplierId: Long,
    private val purchaseRepository: PurchaseRepository
) : ViewModel() {

    val state = MutableStateFlow(SupplierDetailState(loading = true))

    init {
        viewModelScope.launch {
            // Same hardening as CustomerDetailViewModel: a data-layer throw
            // degrades the screen instead of killing the process, and each
            // stream updates only its own field.
            val supplier = try {
                purchaseRepository.getSupplier(supplierId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CrashTrap.recordNonFatal(e, "supplier_detail_load")
                state.value = SupplierDetailState(loading = false, supplier = null)
                return@launch
            }
            if (supplier == null) {
                state.value = SupplierDetailState(loading = false, supplier = null)
            } else {
                state.value = SupplierDetailState(loading = false, supplier = supplier)
                launch {
                    purchaseRepository.observePurchasesBySupplier(supplierId)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            CrashTrap.recordNonFatal(e, "supplier_purchases")
                            emit(emptyList())
                        }
                        .collect { list ->
                            state.value = state.value.copy(purchases = list)
                        }
                }
                launch {
                    purchaseRepository.observeSupplierPayments(supplierId)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            CrashTrap.recordNonFatal(e, "supplier_payments")
                            emit(emptyList())
                        }
                        .collect { list ->
                            state.value = state.value.copy(payments = list)
                        }
                }
                launch {
                    purchaseRepository.observeSupplierLedger(supplierId)
                        .catch { e ->
                            if (e is CancellationException) throw e
                            CrashTrap.recordNonFatal(e, "supplier_ledger")
                            emit(SupplierLedger(0.0, 0.0, 0.0, emptyMap()))
                        }
                        .collect { ledger ->
                            state.value = state.value.copy(ledger = ledger)
                        }
                }
            }
        }
    }

    fun recordPayment(amount: Double) {
        viewModelScope.launch { purchaseRepository.recordSupplierPayment(supplierId, amount) }
    }
}

/**
 * Supplier detail (Wave C task 3) — the full-screen parallel of
 * [CustomerDetailScreen], replacing the retired text-only supplier account dialog
 * (retired from CustomersScreen): DEEP inverse hero balance card, ledger
 * tiles from the shared [SupplierLedger], one dominant settlement action,
 * purchase history with truthful per-invoice remaining, and the
 * settlements history. All figures come from the shared ledger, never
 * from the stored per-purchase remaining.
 */
@Composable
fun SupplierDetailScreen(
    container: AppContainer,
    supplierId: Long,
    onBack: () -> Unit,
    onOpenPurchase: (Long) -> Unit
) {
    val viewModel: SupplierDetailViewModel = viewModel(factory = viewModelFactory {
        initializer {
            SupplierDetailViewModel(supplierId, container.purchaseRepository)
        }
    })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    var showPayDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Text(
                "ملف المورّد",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        val supplier = state.supplier
        if (state.loading) {
            Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }
        if (supplier == null) {
            EmptyState(
                icon = Icons.Filled.LocalShipping,
                title = "المورّد غير موجود",
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        val supplierDetailSidePad = com.louay.storepos.ui.theme.rememberContentSidePadding()
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = supplierDetailSidePad, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.inverseSurface
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val initials = remember(supplier.name) {
                                supplier.name.trim().split(Regex("\\s+"))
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
                                    supplier.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = com.louay.storepos.ui.theme.ThmanyahFamily
                                )
                                if (supplier.phone.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Phone, contentDescription = null,
                                            modifier = Modifier.size(15.dp),
                                            tint = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                                        )
                                        Text(
                                            " " + supplier.phone,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        val headerLedger = state.ledger
                        if (headerLedger != null && headerLedger.rawBalance < -0.001) {
                            // Supplier credit (DB v11): the shop overpaid —
                            // its own label and an amber display amount.
                            Text(
                                "رصيد لنا عند المورّد",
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
                                "المستحق للمورّد",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                            )
                            Text(
                                Currency.displayMoney(state.outstanding, displayUnit),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        if (headerLedger != null) {
                            Spacer(Modifier.height(10.dp))
                            when {
                                headerLedger.rawBalance < -0.001 ->
                                    MoneyChip("رصيد لنا عند المورّد", settled = true)
                                state.outstanding > 0.0 ->
                                    MoneyChip("مستحق للمورّد", debt = true)
                                else ->
                                    MoneyChip("مسدد بالكامل", settled = true)
                            }
                        }
                    }
                }
            }
            item {
                val ledger = state.ledger
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("ملخص الحساب")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SupplierLedgerStatCard(
                            "إجمالي المشتريات",
                            Currency.displayMoney(ledger?.totalPurchases ?: 0.0, displayUnit),
                            Modifier.weight(1f)
                        )
                        SupplierLedgerStatCard(
                            "المدفوع عند الشراء",
                            Currency.displayMoney(ledger?.paidAtPurchase ?: 0.0, displayUnit),
                            Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SupplierLedgerStatCard(
                            "تسديدات لاحقة",
                            Currency.displayMoney(ledger?.settlements ?: 0.0, displayUnit),
                            Modifier.weight(1f)
                        )
                        SupplierLedgerStatCard(
                            "عدد فواتير الشراء",
                            Numbers.int(state.purchaseCount),
                            Modifier.weight(1f)
                        )
                    }
                    if ((ledger?.creditAmount ?: 0.0) > 0.0) {
                        SupplierLedgerStatCard(
                            "رصيد لنا عند المورّد",
                            Currency.displayMoney(ledger?.creditAmount ?: 0.0, displayUnit),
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
                        enabled = state.outstanding > 0.0
                    )
                    // Debt-reminder contact actions: the shop owes this
                    // supplier (or holds an advance with him) — the
                    // message words the live ledger figure in each case.
                    if (supplier.phone.isNotBlank() &&
                        (state.outstanding > 0.0 || state.creditAmount > 0.0)
                    ) {
                        val message = if (state.outstanding > 0.0) {
                            supplierPayableReminderMessage(
                                supplier.name, state.outstanding, displayUnit
                            )
                        } else {
                            supplierCreditReminderMessage(
                                supplier.name, state.creditAmount, displayUnit
                            )
                        }
                        DebtReminderActions(
                            phone = supplier.phone,
                            message = message,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                SectionHeader("سجل فواتير الشراء")
            }
            val sortedPurchases = state.purchases.sortedByDescending { it.createdAt }
            if (sortedPurchases.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.ReceiptLong,
                        title = "لا فواتير شراء بعد",
                        modifier = Modifier.fillMaxWidth().height(220.dp)
                    )
                }
            } else {
                items(
                    sortedPurchases,
                    key = { "sup_pur_${it.id}" },
                    contentType = { "supplier_purchase" }
                ) { purchase ->
                    SupplierPurchaseRow(
                        purchase = purchase,
                        rowRemaining = state.ledger?.remainingFor(purchase.id) ?: 0.0,
                        displayUnit = displayUnit,
                        onClick = { onOpenPurchase(purchase.id) }
                    )
                }
            }
            if (state.payments.isNotEmpty()) {
                item {
                    SectionHeader("سجل الدفعات")
                }
                items(
                    state.payments,
                    key = { "sup_pay_${it.id}" },
                    contentType = { "supplier_payment" }
                ) { payment ->
                    WarmCard {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SupplierTimelineDot(Icons.Filled.Payments)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    payment.note.ifBlank { "دفعة" },
                                    style = MaterialTheme.typography.bodyLarge
                                )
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
        if (showPayDialog) {
            // Reuses the shared supplier settlement dialog (same package,
            // CustomersScreen.kt) — the field-for-field twin of the customer
            // settlement dialog, validated against the live outstanding.
            SupplierSettleDialog(
                supplierName = supplier.name,
                outstanding = state.outstanding,
                displayUnit = displayUnit,
                onDismiss = { showPayDialog = false },
                onConfirm = { amount ->
                    viewModel.recordPayment(amount)
                    container.soundManager.play(SoundEvent.PAYMENT)
                    showPayDialog = false
                }
            )
        }
    }
}

/** Timeline entry dot (local twin of the customer detail's private dot — that one is file-private). */
@Composable
private fun SupplierTimelineDot(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(21.dp)
        )
    }
}

/** One purchase row of the supplier's history: live ledger remaining, never the stored column. */
@Composable
private fun SupplierPurchaseRow(
    purchase: PurchaseInvoiceEntity,
    rowRemaining: Double,
    displayUnit: DisplayUnit,
    onClick: () -> Unit
) {
    WarmCard(onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SupplierTimelineDot(Icons.Filled.ReceiptLong)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(purchase.serial, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        Numbers.formatDate(purchase.createdAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val rowPaid = purchase.total - rowRemaining
                Text(
                    "المجموع ${Currency.displayNumber(purchase.total, displayUnit)} • المدفوع ${Currency.displayNumber(rowPaid, displayUnit)}",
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

/** One labelled figure of the supplier's ledger tiles (paper WarmCard, v4). */
@Composable
private fun SupplierLedgerStatCard(label: String, value: String, modifier: Modifier = Modifier) {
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
