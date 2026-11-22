package com.louay.storepos.ui.invoice

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import com.louay.storepos.data.local.InvoiceWithItems
import com.louay.storepos.data.local.ReturnEntity
import com.louay.storepos.data.local.Units
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.StockLineKey
import com.louay.storepos.data.repo.computeReturnSplit
import com.louay.storepos.data.repo.returnedQuantities
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.FloatingBar
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class ReturnViewModel(
    private val invoiceId: Long,
    private val salesRepository: SalesRepository
) : ViewModel() {

    val data = MutableStateFlow<InvoiceWithItems?>(null)
    val returns = MutableStateFlow<List<ReturnEntity>>(emptyList())

    /**
     * The customer's SIGNED balance before this return (shared ledger model,
     * v1.8.1) — feeds the pre-confirm refund split. Null for walk-in invoices.
     */
    val customerBalance = MutableStateFlow<Double?>(null)

    init {
        viewModelScope.launch {
            val loaded = salesRepository.loadInvoice(invoiceId)
            data.value = loaded
            returns.value = salesRepository.loadReturns(invoiceId)
            loaded?.invoice?.customerId?.let { customerId ->
                customerBalance.value = salesRepository.customerBalanceBefore(customerId)
            }
        }
    }

    fun confirm(
        selections: Map<StockLineKey, Double>,
        settleExcessAsCash: Boolean,
        onResult: (Result<Long>) -> Unit
    ) {
        viewModelScope.launch {
            onResult(
                runCatching {
                    salesRepository.processReturn(invoiceId, selections, settleExcessAsCash)
                }
            )
        }
    }
}

/** Stepper button on a sand circle (v4). */
@Composable
private fun StepperButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (enabled) MaterialTheme.colorScheme.surfaceContainer
                else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f)
            ),
        contentAlignment = Alignment.Center
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
            Icon(
                icon, contentDescription = description,
                tint = if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Refund flow for one invoice — design v4 skin («دافئ حرفي») over the
 * unchanged flow: paper WarmCard line rows, sand steppers, brick refund
 * accents, deep-earth floating bar with the amber confirm. Per line:
 * sold / already-returned / still-returnable, steppers bounded by the
 * remainder, live refund total. Confirming runs the atomic
 * repository transaction (returns row + stock back + ledger credit note).
 * The refund total stays the audit-fixed EXACT Σ qty × snapshot unitPrice.
 */
@Composable
fun ReturnScreen(
    container: AppContainer,
    invoiceId: Long,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    val viewModel: ReturnViewModel = viewModel(factory = viewModelFactory {
        initializer { ReturnViewModel(invoiceId, container.salesRepository) }
    })
    val context = LocalContext.current
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val data by viewModel.data.collectAsStateWithLifecycle()
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val customerBalance by viewModel.customerBalance.collectAsStateWithLifecycle()
    var selections by remember { mutableStateOf<Map<StockLineKey, Double>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    // v1.8.1 amendment: how the return's excess (B) settles when B > 0 —
    // cash back now (the default) vs kept as customer credit. The choice is
    // persisted as the return's cashRefunded (B or 0); no separate field.
    var excessAsCash by remember { mutableStateOf(true) }
    // v1.7: the line whose quantity number was tapped (manual entry dialog).
    var qtyEditLine by remember { mutableStateOf<ReturnableLine?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Text(
                "إرجاع منتجات",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        val invoiceData = data
        if (invoiceData == null) {
            EmptyState(
                icon = Icons.Filled.ReceiptLong,
                title = "الفاتورة غير موجودة",
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        val invoice = invoiceData.invoice
        // Sold / already-returned per stock pool — (productId, variantId) since
        // v1.6: the same product sold in two variants is two separate pools.
        val alreadyReturned = remember(returns) { returnedQuantities(returns) }
        val lines = remember(invoiceData, alreadyReturned) {
            invoiceData.items.groupBy { StockLineKey(it.productId, it.variantId) }
                .map { (key, group) ->
                    val first = group.first()
                    val sold = group.sumOf { it.quantity }
                    val returned = alreadyReturned[key] ?: 0.0
                    ReturnableLine(
                        key = key,
                        name = first.displayName,
                        unit = first.unit,
                        unitPrice = first.unitPrice,
                        sold = sold,
                        returned = returned
                    )
                }
        }
        // DB v9 (dev.7 audit): the refund is the EXACT Σ qty × snapshot
        // unitPrice — the same figure the repository stores; the old
        // whole-pound rounding made the preview and the ledger disagree
        // with the stored total on fractional returns.
        val refundTotal = lines.sumOf { line -> (selections[line.key] ?: 0.0) * line.unitPrice }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "فاتورة ${invoice.serial} — ${invoice.customerName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (lines.all { it.remaining <= 0.0 }) {
                EmptyState(
                    icon = Icons.Filled.Undo,
                    title = "لا بنود قابلة للإرجاع",
                    modifier = Modifier.fillMaxWidth().height(220.dp)
                )
            } else {
                lines.forEach { line ->
                    val selected = selections[line.key] ?: 0.0
                    val step = if (line.unit == Units.KILO) 0.5 else 1.0
                    // 1.5 Stage C (committee): tapping the line card
                    // selects the FULL returnable quantity; the
                    // steppers and the quantity editor still fine-tune
                    // (their own taps win over the card's).
                    WarmCard(
                        Modifier.fillMaxWidth(),
                        onClick = {
                            selections = selections + (line.key to line.remaining)
                        }
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    line.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${Currency.displayMoney(line.unitPrice, displayUnit)} / ${line.unit}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                "بيعت: ${Numbers.qty(line.sold)} • أُرجع سابقًا: ${Numbers.qty(line.returned)} • " +
                                    "قابلة للإرجاع: ${Numbers.qty(line.remaining)} ${line.unit}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StepperButton(
                                        icon = Icons.Filled.Remove,
                                        description = "إنقاص",
                                        enabled = selected > 0.0,
                                        onClick = {
                                            val next = (selected - step).coerceAtLeast(0.0)
                                            selections = selections + (line.key to next)
                                        }
                                    )
                                    com.louay.storepos.ui.designsystem.TappableQuantityText(
                                        quantity = selected,
                                        unit = line.unit,
                                        onClick = { qtyEditLine = line },
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    StepperButton(
                                        icon = Icons.Filled.Add,
                                        description = "زيادة",
                                        enabled = selected < line.remaining - 0.0001,
                                        onClick = {
                                            val next = (selected + step).coerceAtMost(line.remaining)
                                            selections = selections + (line.key to next)
                                        }
                                    )
                                }
                                Text(
                                    "مرتجع: ${Currency.displayMoney(selected * line.unitPrice, displayUnit)}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            // Where the refund goes, shown BEFORE confirming (v1.8.1): the
            // split is computed against the customer's shared-model balance —
            // A extinguishes debt still owed, B is the excess over that debt.
            // The repository recomputes and asserts the same numbers inside
            // the transaction.
            if (refundTotal > 0) {
                if (invoice.customerId != null) {
                    val split = remember(refundTotal, customerBalance) {
                        computeReturnSplit(customerBalance ?: 0.0, refundTotal)
                    }
                    WarmCard(Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("يُطفئ من الدين", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    Currency.displayMoney(split.debtExtinguished, displayUnit),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("فائض للزبون فوق الدين", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    Currency.displayMoney(split.cashBack, displayUnit),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    if (split.cashBack > 0.001) {
                        // Owner's amendment: when a return leaves an excess
                        // for the customer, the system ASKS how he prefers to
                        // settle it — impossible to miss, right in the summary.
                        // The choice is persisted as the return's
                        // cashRefunded: B for cash now, 0 for kept credit.
                        WarmCard(Modifier.fillMaxWidth()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "كيف تفضّل تسوية هذا الفائض؟",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                SettlementOptionRow(
                                    selected = excessAsCash,
                                    label = "ردّ نقدي للزبون الآن",
                                    onClick = { excessAsCash = true }
                                )
                                SettlementOptionRow(
                                    selected = !excessAsCash,
                                    label = "إبقاؤها رصيدًا دائنًا للزبون",
                                    onClick = { excessAsCash = false }
                                )
                            }
                        }
                    }
                } else {
                    WarmCard(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("يُعاد نقدًا للزبون", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                Currency.displayMoney(refundTotal, displayUnit),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // Floating deep-earth bar: live exact total + the amber confirm.
        FloatingBar(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        "إجمالي المرتجع",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                    )
                    Text(
                        Currency.displayMoney(refundTotal, displayUnit),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.inverseOnSurface
                    )
                }
                PrimaryButton(
                    text = "تأكيد الإرجاع",
                    icon = Icons.Filled.Undo,
                    enabled = !busy && refundTotal > 0,
                    onClick = {
                        busy = true
                        viewModel.confirm(selections, excessAsCash) { result ->
                            busy = false
                            result
                                .onSuccess {
                                    // v1.10: a return moves money/credit — the payment sound.
                                    container.soundManager.play(
                                        com.louay.storepos.util.SoundEvent.PAYMENT
                                    )
                                    Toast.makeText(context, "تم تسجيل المرتجع", Toast.LENGTH_SHORT).show()
                                    onDone()
                                }
                                .onFailure { e ->
                                    container.soundManager.play(
                                        com.louay.storepos.util.SoundEvent.ERROR
                                    )
                                    Toast.makeText(
                                        context,
                                        "فشل الإرجاع: ${e.message}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    }
                )
        }
    }

    // Manual quantity entry (v1.7): the SHARED dialog — clamped to the line's
    // returnable remainder, exactly like the stepper's + cap.
    qtyEditLine?.let { line ->
        com.louay.storepos.ui.designsystem.QuantityEditorDialog(
            initial = selections[line.key] ?: 0.0,
            unit = line.unit,
            maxQuantity = line.remaining,
            decimal = line.unit == Units.KILO,
            onDismiss = { qtyEditLine = null },
            onConfirm = { qty ->
                selections = selections + (line.key to qty)
                qtyEditLine = null
            }
        )
    }
}

/** One selectable settlement row (selected = primary-container fill). */
@Composable
private fun SettlementOptionRow(selected: Boolean, label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}


/**
 * One invoice line's refund position: what was sold vs what can still come
 * back. Keyed by the stock pool (productId + variantId) so a variant sale is
 * refunded against — and restocked to — its own variant.
 */
private data class ReturnableLine(
    val key: StockLineKey,
    val name: String,
    val unit: String,
    val unitPrice: Double,
    val sold: Double,
    val returned: Double
) {
    val remaining: Double get() = (sold - returned).coerceAtLeast(0.0)
}
