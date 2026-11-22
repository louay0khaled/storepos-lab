package com.louay.storepos.ui.invoice

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.text.KeyboardOptions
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
import com.louay.storepos.data.local.InvoiceWithItems
import com.louay.storepos.data.local.PaymentEntity
import com.louay.storepos.data.local.ReturnEntity
import com.louay.storepos.data.repo.SalesRepository
import com.louay.storepos.data.repo.isReturnCredit
import com.louay.storepos.data.repo.parseReturnItems
import com.louay.storepos.data.session.SessionRepository
import com.louay.storepos.ui.auth.IdentityRequiredSheet
import com.louay.storepos.ui.auth.rememberIdentityGate
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.BalanceChip
import com.louay.storepos.ui.designsystem.MoneyText
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.SecondaryButton
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.util.InvoicePdfGenerator
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.ThermalPrinter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class InvoiceViewModel(
    private val invoiceId: Long,
    private val salesRepository: SalesRepository,
    private val sessionRepository: SessionRepository,
    private val pdfGenerator: InvoicePdfGenerator
) : ViewModel() {

    val data = MutableStateFlow<InvoiceWithItems?>(null)

    /** 1.5-A1: false until the load settles — «غير موجودة» never flashes during loading. */
    val dataLoaded = MutableStateFlow(false)
    val returns = MutableStateFlow<List<ReturnEntity>>(emptyList())

    /**
     * Wave C task 2: ONLY this invoice's pinned cash payments — the
     * sale-time «دفعة عند البيع» row plus later settlements recorded
     * against this invoice (SalesRepository.recordInvoicePayment).
     * Unlinked «تسديد دفعة» rows (invoiceId = null) are customer-level
     * pool money and deliberately excluded here; the lump مرتجع credit
     * rows are excluded too (PaymentEntity.isReturnCredit) — they are
     * bookkeeping notes, not cash. Empty for walk-ins (no ledger rows).
     */
    val invoicePayments = MutableStateFlow<List<PaymentEntity>>(emptyList())
    val storeName = MutableStateFlow("")
    val storePhone = MutableStateFlow("")

    /**
     * Truthful remaining of THIS invoice under the shared ledger (v1.8.1):
     * for a registered customer, the ledger's PINNED figure (returns + later
     * payments applied); for a walk-in, total − paid − its returns. Null
     * until computed — the screen falls back to the sale-time snapshot.
     */
    val remaining = MutableStateFlow<Double?>(null)

    init {
        viewModelScope.launch {
            data.value = salesRepository.loadInvoice(invoiceId)
            dataLoaded.value = true
            val session = sessionRepository.session.first()
            storeName.value = session.storeName
            storePhone.value = session.ownerPhone
        }
        viewModelScope.launch {
            salesRepository.observeReturnsByInvoice(invoiceId).collect { returns.value = it }
        }
        viewModelScope.launch {
            val loaded = salesRepository.loadInvoice(invoiceId) ?: return@launch
            val customerId = loaded.invoice.customerId ?: return@launch
            salesRepository.observePaymentsByCustomer(customerId).collect { all ->
                invoicePayments.value = all.filter {
                    it.invoiceId == invoiceId && !it.isReturnCredit()
                }
            }
        }
        viewModelScope.launch {
            val loaded = salesRepository.loadInvoice(invoiceId) ?: return@launch
            val customerId = loaded.invoice.customerId
            if (customerId != null) {
                salesRepository.observeCustomerLedger(customerId).collect { ledger ->
                    remaining.value = ledger.remainingFor(invoiceId)
                }
            } else {
                val invoice = loaded.invoice
                salesRepository.observeReturnsByInvoice(invoiceId).collect { rets ->
                    remaining.value = maxOf(
                        0.0,
                        invoice.total - invoice.paid - rets.sumOf { it.total }
                    )
                }
            }
        }
    }

    /**
     * Wave C task 2: settles THIS invoice only. The repository pins the
     * row to [invoiceId] and caps it at the live ledger remaining, so
     * the money can never migrate to another invoice («كل شي لحال»).
     * Walk-ins are refused here (no customer ledger row exists for them);
     * the screen hides the settle action for walk-ins, so this is a
     * backstop, not a reachable path. The ledger + payments flows above
     * re-emit from the DAO after the insert — no manual refresh.
     */
    suspend fun settleInvoice(amount: Double) {
        val loaded = data.value ?: throw IllegalStateException("الفاتورة غير محمّلة")
        val customerId = loaded.invoice.customerId
            ?: throw IllegalStateException("الزبون العابر لا تُسجَّل له دفعات لاحقة")
        salesRepository.recordInvoicePayment(customerId, invoiceId, amount)
    }

    /** (Re)generates the invoice PDF with the current shop identity. Returns the file. */
    suspend fun buildPdf(
        logo: android.graphics.Bitmap? = null,
        displayUnit: DisplayUnit = DisplayUnit.OLD
    ): File? = withContext(Dispatchers.IO) {
        val invoice = data.value ?: return@withContext null
        // v1.8.1: the PDF carries the same truthful remaining as the screen
        // (the live ledger figure once computed; the print / thermal /
        // WhatsApp actions read the state at tap time, so they are always
        // current even if this early cached file predates the computation).
        // v1.9: [logo] is the owner's shop logo for the header band.
        // dev.7: the PDF also carries the DERIVED display-paid + returns
        // total (total − returns − live remaining), so the shared file foots
        // exactly like the screen instead of the frozen sale-time paid.
        val returnsTotal = returns.value.sumOf { it.total }
        val liveRemaining = remaining.value ?: invoice.invoice.remaining
        val paidDisplay = invoice.invoice.total - returnsTotal - liveRemaining
        pdfGenerator.generate(
            invoice, storeName.value, storePhone.value, remaining.value, logo,
            paidOverride = paidDisplay, returnsTotal = returnsTotal,
            displayUnit = displayUnit
        )
    }
}

/** One action of the detail action row: tonal circle icon + short label. */
@Composable
private fun V3ActionButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon, contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(25.dp)
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** Dashed receipt divider (v4 receipt language): a warm hairline dash row. */
@Composable
private fun ReceiptDashedDivider() {
    val color = MaterialTheme.colorScheme.outline
    Canvas(Modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
        )
    }
}

/**
 * Sale invoice detail — design v4 («دافئ حرفي»): ONE paper receipt
 * WarmCard on the cream background: Baloo serial + status chip, party,
 * lines, dashed dividers, derived totals with a Baloo grand total, USD
 * snapshot block when the invoice was USD-issued; returns in their own
 * paper card; actions as a row of sand-circle icon buttons. Every figure
 * and output flow is unchanged from dev.6/dev.7 (derived display-paid +
 * returns row included).
 */
@Composable
fun InvoiceScreen(
    container: AppContainer,
    invoiceId: Long,
    onBack: () -> Unit,
    onRefund: (Long) -> Unit
) {
    val viewModel: InvoiceViewModel = viewModel(factory = viewModelFactory {
        initializer {
            InvoiceViewModel(
                invoiceId,
                container.salesRepository,
                container.sessionRepository,
                container.pdfGenerator
            )
        }
    })
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<InvoiceWithItems?>(null) }
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val returns by viewModel.returns.collectAsStateWithLifecycle()
    val invoicePayments by viewModel.invoicePayments.collectAsStateWithLifecycle()
    var showSettleDialog by remember { mutableStateOf(false) }
    val liveRemaining by viewModel.remaining.collectAsStateWithLifecycle()
    var pdfFile by remember { mutableStateOf<File?>(null) }
    val liveStoreName by viewModel.storeName.collectAsStateWithLifecycle()
    val liveStorePhone by viewModel.storePhone.collectAsStateWithLifecycle()
    // Owner logo (v1.9) for every output of this screen: PDF, framework
    // print, and the thermal receipt. Decoded off-thread; null = no logo.
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    // 1.5 Stage C: the change-due banner hand-off from the POS (the
    // blocking change dialog is gone) — taken into local state once,
    // cleared from the container immediately, dismissed by the owner.
    val pendingChange by container.pendingChangeBanner.collectAsStateWithLifecycle()
    var changeBanner by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingChange) {
        if (pendingChange != null) {
            changeBanner = pendingChange
            container.pendingChangeBanner.value = null
        }
    }
    val identityGate = rememberIdentityGate()
    val logoBitmap by produceState<android.graphics.Bitmap?>(null, session?.logoPath) {
        val path = session?.logoPath
        value = if (path.isNullOrBlank()) null
        else withContext(Dispatchers.IO) { container.imageStore.loadLogoBitmap(path) }
    }

    LaunchedEffect(invoiceId) {
        viewModel.data.collect { data = it }
    }
    var dataLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(invoiceId) {
        viewModel.dataLoaded.collect { dataLoaded = it }
    }
    // Keyed on the logo too: a logo decoded a beat after the invoice must
    // still land in the pre-generated share PDF.
    // Keyed on the live remaining as well (dev.7 audit): the pre-generated
    // share PDF used to be built once with the sale-time snapshot and never
    // rebuilt when the ledger figure arrived a beat later, so Share printed
    // different numbers from Print/thermal/WhatsApp.
    LaunchedEffect(data, logoBitmap, liveRemaining, displayUnit) {
        if (data != null) {
            pdfFile = runCatching { viewModel.buildPdf(logoBitmap, displayUnit) }.getOrNull()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Text(
                "تفاصيل الفاتورة",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        val invoiceData = data
        if (invoiceData == null && !dataLoaded) {
            // 1.5-A1: still loading — never flash «غير موجودة» first.
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }
        if (invoiceData == null) {
            EmptyState(
                icon = Icons.Filled.ReceiptLong,
                title = "الفاتورة غير موجودة",
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        val invoice = invoiceData.invoice
        // v1.8.1: the truthful remaining from the shared ledger once
        // computed (returns and later payments applied) — the invoice's
        // stored snapshot is only the pre-computation fallback. Hoisted
        // here so the header status chip and the totals card read the
        // same figure; the expression itself is unchanged.
        val displayRemaining = liveRemaining ?: invoice.remaining
        // dev.7 audit: ONE derived display-paid for every output of this
        // screen (totals card, PDF, print, thermal, WhatsApp):
        // paid = total − returns − live remaining. The stored invoice.paid
        // is frozen at sale time and stopped footing after later payments.
        val returnsTotalAll = returns.sumOf { it.total }
        val displayPaid = invoice.total - returnsTotalAll - displayRemaining
        // Responsive pass (2026-10-30): receipt column centers on tablets.
        val invoiceSidePad = com.louay.storepos.ui.theme.rememberContentSidePadding()
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = invoiceSidePad, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            // ===== Change-due banner (1.5): non-blocking, owner-dismissed =====
            if (changeBanner != null) {
                WarmCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Text(
                        "الباقي للزبون: $changeBanner",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "أعد هذا المبلغ للزبون إن لم تكن قد أعدته بعد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SecondaryButton(
                        text = "تم",
                        onClick = { changeBanner = null },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // ===== Receipt card: header + lines + totals in ONE card =====
            WarmCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(20.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            invoice.serial,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (displayRemaining > 0.0) {
                            BalanceChip("المتبقي: ${Currency.displayMoney(displayRemaining, displayUnit)}", debt = true)
                        } else {
                            BalanceChip("مدفوعة", settled = true)
                        }
                    }
                    Text(
                        invoice.customerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        Text(
                            Numbers.formatDateTime(invoice.createdAt),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (invoice.customerPhone.isNotBlank()) {
                            Text(
                                invoice.customerPhone,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    ReceiptDashedDivider()
                    invoiceData.items.forEach { item ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${item.displayName} × ${Numbers.qty(item.quantity)} ${item.unit}",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                Currency.displayMoney(item.lineTotal, displayUnit),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    ReceiptDashedDivider()
                    if (returnsTotalAll > 0.0) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("مرتجعات", style = MaterialTheme.typography.bodyMedium)
                            MoneyText(
                                value = returnsTotalAll,
                                unit = displayUnit,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("المدفوع", style = MaterialTheme.typography.bodyMedium)
                        MoneyText(
                            value = displayPaid,
                            unit = displayUnit,
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("المتبقي", style = MaterialTheme.typography.bodyMedium)
                        MoneyText(
                            value = displayRemaining,
                            unit = displayUnit,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (displayRemaining > 0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.tertiary
                        )
                    }
                    // v1.2-dev.3 — currency block, USD-issued invoices ONLY:
                    // the frozen USD total + its SYP equivalent (the canonical
                    // total above) + the rate captured at issue time. Figures
                    // derive from the invoice's own snapshot — later rates
                    // never rewrite this invoice. SYP invoices: nothing added.
                    if (invoice.isUsd) {
                        val capturedRate = invoice.rateSellOld
                        val usdTotal = invoice.totalCurrency
                            ?: com.louay.storepos.util.Currency.sypToUsd(invoice.total, capturedRate)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("الإجمالي بالدولار", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                usdTotal?.let { com.louay.storepos.util.Currency.moneyUsd(it) } ?: "—",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المدفوع بالدولار", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                com.louay.storepos.util.Currency.sypToUsd(displayPaid, capturedRate)
                                    ?.let { com.louay.storepos.util.Currency.moneyUsd(it) } ?: "—",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (capturedRate != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("سعر الصرف عند البيع (مبيع)", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    Currency.displayMoney(capturedRate, displayUnit) + "/$",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                    ReceiptDashedDivider()
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "المجموع",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        MoneyText(
                            value = invoice.total,
                            unit = displayUnit,
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Refunds recorded against this invoice + net amounts
            if (returns.isNotEmpty()) {
                val returnsTotal = returns.sumOf { it.total }
                WarmCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        SectionHeader("المرتجعات")
                        returns.forEach { ret ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    Numbers.formatDateTime(ret.createdAt),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    Currency.displayMoney(ret.total, displayUnit),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            parseReturnItems(ret.itemsJson).forEach { line ->
                                Text(
                                    "‏${line.name} × ${Numbers.qty(line.qty)} — ${Currency.displayMoney(line.lineTotal, displayUnit)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.xs))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("صافي المجموع بعد المرتجعات", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                            Text(
                                Currency.displayMoney(invoice.total - returnsTotal, displayUnit),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المردود نقدًا للزبون", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                // v1.8.1: the persisted cash half of this
                                // invoice's returns — what was physically
                                // handed back. The rest of the returns
                                // extinguished debt or stayed as credit.
                                Currency.displayMoney(returns.sumOf { it.cashRefunded }, displayUnit),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // ===== Payment history (Wave C task 2): this invoice ONLY =====
            // Pinned cash rows from the ledger (sale-time + per-invoice
            // settlements). For walk-ins there are no ledger rows, so the
            // sale-time amount comes from the invoice record itself.
            // The card NEVER shows unlinked customer-pool money: a
            // تسديد دفعة on the customer account is not this invoice's
            // payment, even when the ledger's FIFO pool covers part of
            // this invoice's display remaining — the footnote says so,
            // so the history sum and the header «المدفوع» can differ
            // exactly by that pool allocation, by design.
            WarmCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SectionHeader("سجل دفعات هذه الفاتورة")
                    if (invoice.customerId == null) {
                        if (invoice.paid > 0.0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "دفعة عند البيع — ${Numbers.formatDateTime(invoice.createdAt)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    Currency.displayMoney(invoice.paid, displayUnit),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Text(
                                "لا دفعات مسجلة على هذه الفاتورة",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            "زبون عابر: لا تُسجَّل دفعات لاحقة على فواتير الزبون العابر",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (invoicePayments.isEmpty()) {
                        Text(
                            "لا دفعات مسجلة على هذه الفاتورة بعد",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        invoicePayments.forEach { payment ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${payment.note.ifBlank { "دفعة" }} — ${Numbers.formatDateTime(payment.createdAt)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    Currency.displayMoney(payment.amount, displayUnit),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(Modifier.height(Spacing.xs))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("مجموع دفعات هذه الفاتورة", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                            Text(
                                Currency.displayMoney(invoicePayments.sumOf { it.amount }, displayUnit),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            "تسديدات حساب الزبون العام (غير المرتبطة بفاتورة) لا تظهر هنا؛ إن غطّت جزءًا من متبقي هذه الفاتورة فسيظهر ذلك في «المدفوع» أعلاه فقط",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // ===== Action row: return / print / thermal / PDF / WhatsApp =====
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                V3ActionButton(
                    icon = Icons.Filled.Undo,
                    label = "إرجاع",
                    modifier = Modifier.weight(1f),
                    onClick = { onRefund(invoiceId) }
                )
                // Wave C task 2: per-invoice settlement — registered
                // customers with something remaining only. The dialog
                // states the pinned scope; walk-ins get no button (their
                // payments cannot be recorded against a ledger row).
                if (invoice.customerId != null && displayRemaining > 0.0) {
                    V3ActionButton(
                        icon = Icons.Filled.Payments,
                        label = "تسديد",
                        modifier = Modifier.weight(1f),
                        onClick = { showSettleDialog = true }
                    )
                }
                V3ActionButton(
                    icon = Icons.Filled.Print,
                    label = "طباعة",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        identityGate.run(session?.hasProfile == true) {
                        // Print renders live at the printer's own paper size (no A4 copy),
                        // with the screen's truthful remaining (v1.8.1 parity).
                        container.soundManager.play(com.louay.storepos.util.SoundEvent.PRINT)
                        container.pdfGenerator.print(
                            context, invoiceData, liveStoreName, liveStorePhone, liveRemaining,
                            logo = logoBitmap,
                            paidOverride = displayPaid, returnsTotal = returnsTotalAll,
                            displayUnit = displayUnit
                        )
                        }
                    }
                )
                V3ActionButton(
                    icon = Icons.Filled.Receipt,
                    label = "حرارية",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        identityGate.run(session?.hasProfile == true) {
                        container.soundManager.play(com.louay.storepos.util.SoundEvent.PRINT)
                        scope.launch {
                            val settings = container.settingsRepository.thermalPrinter.first()
                            ThermalPrinter.printInvoice(
                                context, settings, invoiceData, liveStoreName, liveStorePhone,
                                liveRemaining, logo = logoBitmap,
                                paidOverride = displayPaid, returnsTotal = returnsTotalAll,
                                displayUnit = displayUnit
                            ).onSuccess {
                                Toast.makeText(context, "تم الإرسال إلى الطابعة الحرارية", Toast.LENGTH_SHORT).show()
                            }.onFailure { e ->
                                Toast.makeText(context, e.message ?: "فشلت الطباعة الحرارية", Toast.LENGTH_LONG).show()
                            }
                        }
                        }
                    }
                )
                V3ActionButton(
                    icon = Icons.Filled.Share,
                    label = "PDF",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        identityGate.run(session?.hasProfile == true) {
                        scope.launch {
                            val file = pdfFile ?: runCatching { viewModel.buildPdf(logoBitmap, displayUnit) }.getOrNull()
                            if (file != null) {
                                val intent = container.pdfGenerator.shareIntent(file)
                                context.startActivity(Intent.createChooser(intent, "مشاركة الفاتورة"))
                            } else {
                                Toast.makeText(context, "تعذر إنشاء ملف PDF", Toast.LENGTH_SHORT).show()
                            }
                        }
                        }
                    }
                )
                val waUri = InvoicePdfGenerator.whatsAppSummaryUri(
                    invoiceData, liveStoreName, liveRemaining,
                    paidOverride = displayPaid, returnsTotal = returnsTotalAll,
                    displayUnit = displayUnit
                )
                V3ActionButton(
                    icon = Icons.Filled.Chat,
                    label = "واتساب",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        identityGate.run(session?.hasProfile == true) {
                        if (waUri != null) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, waUri))
                            }.onFailure {
                                Toast.makeText(context, "تعذر فتح واتساب", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(context, "لا يوجد رقم هاتف صحيح لهذا الزبون", Toast.LENGTH_SHORT).show()
                        }
                        }
                    }
                )
            }
            Spacer(Modifier.height(Spacing.md))
        }
        if (identityGate.sheetVisible) {
            IdentityRequiredSheet(
                container = container,
                onCompleted = { identityGate.onSheetCompleted() },
                onDismissRequest = { identityGate.onSheetDismissed() }
            )
        }
        // Wave C task 2: the pinned-settlement dialog — the scope is stated
        // in the dialog itself («لهذه الفاتورة فقط»), never implied.
        if (showSettleDialog) {
            InvoiceSettleDialog(
                serial = invoice.serial,
                remaining = displayRemaining,
                displayUnit = displayUnit,
                onDismiss = { showSettleDialog = false },
                onConfirm = { amount ->
                    scope.launch {
                        runCatching { viewModel.settleInvoice(amount) }
                            .onSuccess {
                                container.soundManager.play(com.louay.storepos.util.SoundEvent.PAYMENT)
                            }
                            .onFailure { e ->
                                Toast.makeText(
                                    context, e.message ?: "تعذر تسجيل الدفعة", Toast.LENGTH_LONG
                                ).show()
                            }
                    }
                    showSettleDialog = false
                }
            )
        }
    }
}

/**
 * «تسديد دفعة» for ONE sale invoice (Wave C task 2) — the field-for-field
 * twin of the supplier settlement dialog, but with the opposite scope:
 * the amount is validated against THIS invoice's live remaining only
 * and the repository pins the row to the invoice (never pooled).
 * SYP amount only, in the display unit, converted back to canonical OLD
 * before validating/storing — the same denomination rule as the
 * supplier dialog. No currency switching, like the customer dialog.
 */
@Composable
private fun InvoiceSettleDialog(
    serial: String,
    remaining: Double,
    displayUnit: DisplayUnit,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var amountText by remember { mutableStateOf("") }
    var payError by remember { mutableStateOf<String?>(null) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = "تسديد دفعة لهذه الفاتورة",
        confirmText = "تسجيل الدفعة",
        onConfirm = {
            val amount = Currency.fromDisplay(Numbers.parseDecimal(amountText), displayUnit)
            when {
                amount <= 0.0 -> payError = "أدخل مبلغًا صحيحًا أكبر من صفر"
                amount > remaining + 0.001 -> payError = "المبلغ أكبر من المتبقي على هذه الفاتورة"
                else -> onConfirm(amount)
            }
        },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("الفاتورة: $serial")
                Text("المتبقي على هذه الفاتورة: ${Currency.displayMoney(remaining, displayUnit)}")
                Text(
                    "تُقيَّد الدفعة على هذه الفاتورة فقط ولا تُرحَّل إلى أي فاتورة أخرى",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = Numbers.sanitizeDecimal(it); payError = null },
                    label = { Text("مبلغ الدفعة (${Currency.displayUnitLabel(displayUnit)})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = {
                    amountText = Numbers.editable(Currency.toDisplay(remaining, displayUnit))
                    payError = null
                }) { Text("تسديد كامل") }
                payError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    )
}
