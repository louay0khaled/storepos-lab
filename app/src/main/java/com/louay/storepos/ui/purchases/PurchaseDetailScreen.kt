package com.louay.storepos.ui.purchases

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.PurchaseWithItems
import com.louay.storepos.data.local.SupplierPaymentEntity
import com.louay.storepos.data.repo.SupplierLedger
import com.louay.storepos.data.session.ThermalPrinterSettings
import com.louay.storepos.ui.customers.SupplierSettleDialog
import com.louay.storepos.ui.designsystem.EmptyState
import com.louay.storepos.ui.designsystem.BalanceChip
import com.louay.storepos.ui.designsystem.MoneyText
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.PurchasePdfGenerator
import com.louay.storepos.util.SoundEvent
import com.louay.storepos.util.ThermalPrinter
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 * Purchase invoice detail — design v4 mirror of the sales InvoiceScreen
 * («دافئ حرفي»): ONE paper receipt WarmCard on the cream background
 * (Baloo serial + status chip, supplier, lines with unit costs, dashed
 * dividers, totals with a Baloo grand total, USD snapshot block on
 * USD-issued purchases), actions as a row of sand-circle icon buttons
 * (print / thermal / PDF / WhatsApp / settle). DB v11: the remaining
 * figures are the shared supplier ledger's truth (after the supplier's
 * later settlements, FIFO) — the stored pair is the purchase-time record.
 */
@Composable
fun PurchaseDetailScreen(
    container: AppContainer,
    purchaseId: Long,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by container.sessionRepository.session
        .collectAsStateWithLifecycle(initialValue = null)
    val thermalSettings by container.settingsRepository.thermalPrinter
        .collectAsStateWithLifecycle(initialValue = ThermalPrinterSettings())
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    val storeName = session?.storeName ?: ""
    val storePhone = session?.ownerPhone ?: ""

    // 1.5-A1: false until the load settles — «غير موجودة» never flashes first.
    var dataLoaded by remember(purchaseId) { mutableStateOf(false) }
    val data by produceState<PurchaseWithItems?>(null, purchaseId) {
        value = container.purchaseRepository.purchaseWithItems(purchaseId)
        dataLoaded = true
    }
    // Supplier ledger (DB v11): reloaded after every settlement recorded
    // from this screen (settleTick). Null for unregistered purchases
    // («بدون مورّد») — their stored remaining stays the figure.
    var settleTick by remember { mutableStateOf(0) }
    var showSettleDialog by remember { mutableStateOf(false) }
    val supplierId = data?.purchase?.supplierId
    val ledger by produceState<SupplierLedger?>(null, supplierId, settleTick) {
        value = supplierId?.let { container.purchaseRepository.loadSupplierLedger(it) }
    }
    // Wave C task 2: this supplier's settlement history (supplier-level
    // money — observeSupplierPayments is the existing ledger source, the
    // same flow the supplier account dialog reads). Re-keyed on
    // settleTick so a settlement recorded from this screen refreshes it.
    // Empty for unregistered purchases («بدون مورّد»).
    val supplierPayments by produceState<List<SupplierPaymentEntity>>(
        emptyList(), supplierId, settleTick
    ) {
        value = supplierId?.let {
            container.purchaseRepository.observeSupplierPayments(it).first()
        } ?: emptyList()
    }
    // Owner logo for every output of this screen (PDF + thermal), like sales.
    val logoBitmap by produceState<android.graphics.Bitmap?>(null, session?.logoPath) {
        val path = session?.logoPath
        value = if (path.isNullOrBlank()) null
        else withContext(Dispatchers.IO) { container.imageStore.loadLogoBitmap(path) }
    }
    // Pre-generated share PDF, regenerated when the purchase, logo or
    // ledger lands — it carries the truthful ledger remaining (DB v11),
    // like the sales PDF carries its live remaining.
    val pdfFile by produceState<File?>(null, data, logoBitmap, ledger, displayUnit) {
        val loaded = data
        val liveRemaining = loaded?.let { current ->
            ledger?.remainingFor(current.purchase.id) ?: current.purchase.remaining
        }
        value = if (loaded == null) null else runCatching {
            withContext(Dispatchers.IO) {
                container.purchasePdfGenerator.generate(
                    loaded, storeName, storePhone, logoBitmap,
                    remainingOverride = liveRemaining,
                    displayUnit = displayUnit
                )
            }
        }.getOrNull()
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
                "تفاصيل فاتورة الشراء",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        val purchaseData = data
        if (purchaseData == null && !dataLoaded) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Column
        }
        if (purchaseData == null) {
            EmptyState(
                icon = Icons.Filled.ReceiptLong,
                title = "فاتورة الشراء غير موجودة",
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        val purchase = purchaseData.purchase
        // DB v11: the displayed remaining is the supplier ledger's FIFO
        // figure for this invoice (after later settlements) — the stored
        // pair remains only the purchase-time record / unregistered case.
        val displayRemaining = ledger?.remainingFor(purchase.id) ?: purchase.remaining
        // 1.5-A1 (sales parity): المدفوع is DERIVED from the live
        // remaining — the stored purchase.paid is frozen at purchase time
        // and stopped footing after any later supplier settlement.
        val displayPaid = (purchase.total - displayRemaining).coerceAtLeast(0.0)
        // Responsive pass (2026-10-30): receipt column centers on tablets.
        val detailSidePad = com.louay.storepos.ui.theme.rememberContentSidePadding()
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = detailSidePad, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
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
                            purchase.serial,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (displayRemaining > 0.0) {
                            BalanceChip("المتبقي للمورّد: ${Currency.displayMoney(displayRemaining, displayUnit)}", debt = true)
                        } else {
                            BalanceChip("مدفوعة", settled = true)
                        }
                    }
                    Text(
                        purchase.supplierName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        Text(
                            Numbers.formatDateTime(purchase.createdAt),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (purchase.supplierPhone.isNotBlank()) {
                            Text(
                                purchase.supplierPhone,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    ReceiptDashedDivider()
                    purchaseData.items.forEach { item ->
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
                        Text(
                            "سعر الشراء: ${Currency.displayMoney(item.unitCost, displayUnit)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ReceiptDashedDivider()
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
                        Text("المتبقي للمورّد", style = MaterialTheme.typography.bodyMedium)
                        MoneyText(
                            value = displayRemaining,
                            unit = displayUnit,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (displayRemaining > 0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.tertiary
                        )
                    }
                    // Supplier-level position (DB v11): this invoice's
                    // remaining lives inside the supplier's whole account —
                    // his total outstanding (or the shop's advance credit)
                    // is one tap of context away, never a second truth.
                    val supplierLedger = ledger
                    if (purchase.supplierId != null && supplierLedger != null) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("إجمالي المستحق للمورّد", style = MaterialTheme.typography.bodyMedium)
                            MoneyText(
                                value = supplierLedger.outstanding,
                            unit = displayUnit,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        if (supplierLedger.creditAmount > 0.0) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("رصيد لنا عند المورّد", style = MaterialTheme.typography.bodyMedium)
                                MoneyText(
                                    value = supplierLedger.creditAmount,
                            unit = displayUnit,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                    // Currency block, USD-issued purchases ONLY: the frozen
                    // USD total + paid equivalent + the BUY rate captured at
                    // purchase time (the rate the costs were converted at).
                    // Figures derive from this purchase's own snapshot.
                    if (purchase.isUsd) {
                        val buyRate = purchase.rateBuyOld
                        val usdTotal = purchase.totalCurrency
                            ?: buyRate?.let { rate ->
                                if (rate > 0.0) Currency.roundUsd(purchase.total / rate) else null
                            }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("الإجمالي بالدولار", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                usdTotal?.let { Currency.moneyUsd(it) } ?: "—",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المدفوع بالدولار", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                buyRate?.let { rate ->
                                    if (rate > 0.0) Currency.moneyUsd(displayPaid / rate) else null
                                } ?: "—",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (buyRate != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("سعر الصرف عند الشراء (شراء)", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    Currency.displayMoney(buyRate, displayUnit) + "/$",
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
                            value = purchase.total,
                            unit = displayUnit,
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // ===== Payment history (Wave C task 2) =====
            // The purchase-time payment is the invoice's own record
            // (purchase.paid — no payment row is ever written for it, by
            // construction); every later row is a supplier settlement
            // from the ledger. The displayed «المدفوع» above is NOT
            // recomputed here — it stays total − live remaining, exactly
            // as before; this card only lists the rows behind it.
            // Supplier settlements are supplier-level money (never pinned
            // to one invoice — the ledger allocates them FIFO), so the
            // footnote says so instead of implying this invoice alone
            // received them.
            WarmCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SectionHeader("سجل الدفعات")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "عند الشراء — ${Numbers.formatDateTime(purchase.createdAt)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            Currency.displayMoney(purchase.paid, displayUnit),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (purchase.supplierId == null) {
                        Text(
                            "فاتورة بدون مورّد مسجّل: لا توجد تسديدات لاحقة",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (supplierPayments.isEmpty()) {
                        Text(
                            "لا تسديدات لاحقة لهذا المورّد بعد",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        supplierPayments.forEach { payment ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "${payment.note.ifBlank { "تسديد دفعة" }} — ${Numbers.formatDateTime(payment.createdAt)}",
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
                            Text("مجموع تسديدات المورّد", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                            Text(
                                Currency.displayMoney(supplierPayments.sumOf { it.amount }, displayUnit),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            "تسديدات المورّد مال على مستوى حسابه كله، وتوزَّع على فواتيره الأقدم أولًا؛ وهي ليست دفعات مقيَّدة بهذه الفاتورة وحدها",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // ===== Action row: print / thermal / PDF / WhatsApp =====
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                V3ActionButton(
                    icon = Icons.Filled.Print,
                    label = "طباعة",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        container.soundManager.play(SoundEvent.PRINT)
                        container.purchasePdfGenerator.print(
                            context, purchaseData, storeName, storePhone, logo = logoBitmap,
                            remainingOverride = displayRemaining,
                            displayUnit = displayUnit
                        )
                    }
                )
                V3ActionButton(
                    icon = Icons.Filled.Receipt,
                    label = "حرارية",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        container.soundManager.play(SoundEvent.PRINT)
                        scope.launch {
                            ThermalPrinter.printPurchase(
                                context, thermalSettings, purchaseData, storeName, storePhone,
                                logo = logoBitmap, remainingOverride = displayRemaining,
                                displayUnit = displayUnit
                            ).onSuccess {
                                Toast.makeText(context, "تم الإرسال إلى الطابعة الحرارية", Toast.LENGTH_SHORT).show()
                            }.onFailure { e ->
                                Toast.makeText(context, e.message ?: "فشلت الطباعة الحرارية", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                )
                V3ActionButton(
                    icon = Icons.Filled.Share,
                    label = "PDF",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        scope.launch {
                            val file = pdfFile ?: runCatching {
                                withContext(Dispatchers.IO) {
                                    container.purchasePdfGenerator.generate(
                                        purchaseData, storeName, storePhone, logoBitmap,
                                        remainingOverride = displayRemaining,
                                        displayUnit = displayUnit
                                    )
                                }
                            }.getOrNull()
                            if (file != null) {
                                val intent = container.purchasePdfGenerator.shareIntent(file)
                                context.startActivity(Intent.createChooser(intent, "مشاركة فاتورة الشراء"))
                            } else {
                                Toast.makeText(context, "تعذر إنشاء ملف PDF", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
                val waUri = PurchasePdfGenerator.whatsAppSummaryUri(
                    purchaseData, storeName, remainingOverride = displayRemaining,
                    displayUnit = displayUnit
                )
                V3ActionButton(
                    icon = Icons.Filled.Chat,
                    label = "واتساب",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (waUri != null) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, waUri))
                            }.onFailure {
                                Toast.makeText(context, "تعذر فتح واتساب", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(context, "لا يوجد رقم هاتف صحيح لهذا المورّد", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                // Settlement (DB v11): supplier-level money, recorded
                // against the whole account — only for registered
                // suppliers with something outstanding.
                if (purchase.supplierId != null && (ledger?.outstanding ?: 0.0) > 0.0) {
                    V3ActionButton(
                        icon = Icons.Filled.Payments,
                        // 1.5-A1: the action names its scope — this is a
                        // SUPPLIER-level settlement, not a per-invoice one.
                        label = "تسديد للمورّد",
                        modifier = Modifier.weight(1f),
                        onClick = { showSettleDialog = true }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
        }
    }

    if (showSettleDialog) {
        val settlePurchase = data?.purchase
        val settleSupplierId = settlePurchase?.supplierId
        val settleLedger = ledger
        if (settlePurchase != null && settleSupplierId != null && settleLedger != null) {
            SupplierSettleDialog(
                supplierName = settlePurchase.supplierName,
                outstanding = settleLedger.outstanding,
                displayUnit = displayUnit,
                onDismiss = { showSettleDialog = false },
                onConfirm = { amount ->
                    scope.launch {
                        runCatching {
                            container.purchaseRepository.recordSupplierPayment(settleSupplierId, amount)
                        }.onSuccess {
                            container.soundManager.play(SoundEvent.PAYMENT)
                            settleTick++
                        }.onFailure { e ->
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
