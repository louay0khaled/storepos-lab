package com.louay.storepos.ui.purchases

import android.widget.Toast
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.Currencies
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.ProductWithStock
import com.louay.storepos.data.local.SupplierEntity
import com.louay.storepos.data.local.Units
import com.louay.storepos.data.local.CategoryEntity
import com.louay.storepos.data.repo.NewProductSpec
import com.louay.storepos.data.repo.PurchaseLine
import com.louay.storepos.data.repo.PurchaseSellPriceUpdate
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.ArtisanBottomBar
import com.louay.storepos.ui.designsystem.BarcodeScannerDialog
import com.louay.storepos.ui.designsystem.IconActionButton
import com.louay.storepos.ui.designsystem.PriceEntryMode
import com.louay.storepos.ui.designsystem.PriceEntryState
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.UnifiedPriceField
import com.louay.storepos.ui.designsystem.SandButton
import com.louay.storepos.ui.designsystem.SearchPill
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.SegmentedGroup
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.RateQuote
import com.louay.storepos.util.SoundEvent
import kotlinx.coroutines.launch

/**
 * Add-time snapshot of a line's seeded sell entry (v1.3-dev.4): the text
 * and mode [PriceEntryState.seed] produced, plus the pool's then-current
 * effective sell price and peg. The confirm handler compares the live
 * entry against this snapshot — a difference means the owner edited the
 * sell price, and only then is a correction applied.
 */
private data class SellSeed(
    val text: String,
    val mode: PriceEntryMode,
    val effectiveSyp: Double,
    val peg: Double?
)

/** One editable purchase line on the create form (costs are ENTRY-currency text). */
private data class DraftLine(
    val key: Long,
    val productId: Long,
    val variantId: Long?,
    val productName: String,
    val variantName: String?,
    val unit: String,
    val qtyText: String,
    val costText: String,
    /** Non-null: the line defines a NEW product inline (dev.5, Part A). */
    val newProduct: NewProductSpec? = null,
    /**
     * Sell-price editor for the cost-threatens-sell case (v1.3-dev.4):
     * created and seeded at add-time for EXISTING products only (null on
     * new-product lines, whose sell price lives in their spec). The line
     * card renders it only while the line's cost reaches the pool's
     * current sell price; the state is kept regardless, so an owner edit
     * still applies on confirm even if the cost later drops back below.
     */
    val sellEntry: PriceEntryState? = null,
    /** The [sellEntry] seed snapshot — the confirm-time «was it edited?» baseline. */
    val sellSeed: SellSeed? = null
) {
    val displayName: String
        get() = if (variantName.isNullOrBlank()) productName else "$productName — $variantName"
    val quantity: Double get() = Numbers.parseDecimal(qtyText)
    val unitCost: Double get() = Numbers.parseDecimal(costText)
    val lineTotal: Double get() = quantity * unitCost
}

/**
 * New purchase invoice (v1.2-dev.4): supplier + restock lines + payment,
 * mirroring the sales checkout sheet's discipline. The repository's
 * contract does the rest atomically (supplier resolution, stock-in,
 * last-cost update, PUR serial).
 *
 * Currency (dev.3 contract): while the entry currency is $, line costs
 * arrive at the repository ENTERED IN USD and are stored as SYP × the
 * captured BUY rate; [paid] must reach it in SYP, so a USD paid entry is
 * converted here at the same captured buy rate. Switching the entry
 * currency CLEARS every typed cost and the paid amount — figures are
 * never converted silently behind the owner's back (the POS rule).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseCreateScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCreated: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sounds = container.soundManager

    val products by container.storeRepository.observeProductsWithStock()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val variants by container.storeRepository.observeAllVariants()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val suppliers by container.purchaseRepository.observeSuppliers()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val categories by container.storeRepository.observeCategories()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var showNewProductDialog by remember { mutableStateOf(false) }
    // Effective quote exists ONLY with the master switch on AND a fetched
    // rate — the same single gate as the POS (dev.3).
    val usdEnabled by container.settingsRepository.usdEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = DisplayUnit.NEW)
    // SYP-mode figures on this form are ENTRY-unit values (typed in the
    // display unit): render them labeled in that same unit.
    fun sypEntryText(entryValue: Double): String =
        Currency.displayMoney(Currency.fromDisplay(entryValue, displayUnit), displayUnit)
    val lastRateQuote by container.settingsRepository.lastRateQuote
        .collectAsStateWithLifecycle(initialValue = null)
    val rateQuote: RateQuote? = if (usdEnabled) lastRateQuote else null

    var entryCurrency by remember { mutableStateOf(Currencies.SYP) }
    LaunchedEffect(rateQuote) {
        if (rateQuote == null && entryCurrency != Currencies.SYP) {
            entryCurrency = Currencies.SYP
        }
    }
    val inUsd = entryCurrency == Currencies.USD && rateQuote != null
    val buyRate = rateQuote?.buyOld

    // ---- Supplier state ----
    var selectedSupplier by remember { mutableStateOf<SupplierEntity?>(null) }
    var supplierQuery by remember { mutableStateOf("") }
    var newSupplierName by remember { mutableStateOf("") }
    var newSupplierPhone by remember { mutableStateOf("") }

    // ---- Lines state ----
    val lines = remember { mutableStateListOf<DraftLine>() }
    var nextKey by remember { mutableStateOf(1L) }
    var productQuery by remember { mutableStateOf("") }
    var pickerProduct by remember { mutableStateOf<ProductWithStock?>(null) }
    var showScanner by remember { mutableStateOf(false) }

    // ---- Payment state ----
    var paymentMode by remember { mutableStateOf(PaymentModes.FULL) }
    var paidText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val total = lines.sumOf { it.lineTotal }
    val variantsByProduct = remember(variants) { variants.groupBy { it.productId } }

    fun stepFor(unit: String): Double = if (unit == Units.KILO) 0.5 else 1.0

    /** Entry-currency text for a product's current SYP purchase price (prefill). */
    fun costPrefill(sypPrice: Double): String =
        if (inUsd && buyRate != null && buyRate > 0.0) {
            // 4-decimal precision (dev.7 audit): cent precision (roundUsd)
            // lost up to ~70 SYP per unit when the prefill was re-accepted
            // (100,000 @ buy 14,150 = $7.0671…, not $7.07); at 4 decimals
            // the round-trip changes the stored cost by less than 1 SYP.
            Numbers.editableUsd(sypPrice / buyRate)
        } else {
            Numbers.editable(Currency.toDisplay(sypPrice, displayUnit))
        }

    fun addLine(product: ProductWithStock, variant: ProductVariantEntity?) {
        val existingIndex = lines.indexOfFirst {
            it.productId == product.id && it.variantId == variant?.id
        }
        if (existingIndex >= 0) {
            val existing = lines[existingIndex]
            val bumped = existing.quantity + stepFor(product.unit)
            lines[existingIndex] = existing.copy(qtyText = Numbers.editable(bumped))
        } else {
            // M3: seed from the PEG-RESOLVED cost (DB v10 buy peg at the
            // live BUY rate) — the raw stored pair ignored the peg, so the
            // form, this picker and Inventory disagreed on pegged products.
            val sypCost = Currency.effectivePurchasePrice(product, variant, rateQuote?.buyOld)
            // v1.3-dev.4: seed the line's sell-price editor from the pool's
            // CURRENT price pair — the same pair resolution every read
            // path uses (Currency.effectiveSellPrice): the variant's own
            // pair when it carries one, the product's pair whole otherwise.
            // The editor renders only in the danger case (see the line
            // card), but it is seeded NOW so its toggle/seed discipline is
            // identical to every other unified price entry in the app.
            val sellPair = if (variant != null &&
                (variant.usdSellPrice != null || variant.sellPrice != null)
            ) {
                (variant.sellPrice ?: product.sellPrice) to variant.usdSellPrice
            } else {
                product.sellPrice to product.usdSellPrice
            }
            val sellEntry = PriceEntryState().apply {
                seed(sellPair.first, sellPair.second, displayUnit)
            }
            val sellSeed = SellSeed(
                text = sellEntry.text,
                mode = sellEntry.mode,
                effectiveSyp = Currency.effectiveSellPrice(product, variant, rateQuote?.sellOld),
                peg = sellPair.second
            )
            lines += DraftLine(
                key = nextKey++,
                productId = product.id,
                variantId = variant?.id,
                productName = product.name,
                variantName = variant?.name,
                unit = product.unit,
                qtyText = Numbers.editable(stepFor(product.unit)),
                costText = costPrefill(sypCost),
                sellEntry = sellEntry,
                sellSeed = sellSeed
            )
        }
        sounds.play(SoundEvent.ADD_TO_CART)
        error = null
    }

    /** Adds (or quantity-bumps) a line defining a NEW product inline (dev.5). */
    fun addNewProductLine(spec: NewProductSpec) {
        val existingIndex = lines.indexOfFirst {
            it.newProduct != null && it.newProduct.name.trim() == spec.name.trim()
        }
        if (existingIndex >= 0) {
            val existing = lines[existingIndex]
            lines[existingIndex] = existing.copy(
                qtyText = Numbers.editable(existing.quantity + stepFor(spec.unit))
            )
        } else {
            lines += DraftLine(
                key = nextKey++,
                productId = 0,
                variantId = null,
                productName = spec.name.trim(),
                variantName = null,
                unit = spec.unit,
                qtyText = Numbers.editable(stepFor(spec.unit)),
                // v1.3: the line's cost is SEEDED from the purchase price
                // defined in the dialog (converted into the entry currency
                // by costPrefill); it stays editable — the line remains
                // the single truth for what this purchase paid.
                costText = costPrefill(spec.purchasePrice),
                newProduct = spec
            )
        }
        sounds.play(SoundEvent.ADD_TO_CART)
        error = null
    }

    fun onScanned(code: String) {
        // Resolution order mirrors the POS: a VARIANT barcode first, then the product's.
        val variant = variants.firstOrNull { it.barcode != null && it.barcode == code }
        if (variant != null) {
            val product = products.firstOrNull { it.id == variant.productId }
            if (product != null) {
                addLine(product, variant)
                return
            }
        }
        val product = products.firstOrNull { it.barcode != null && it.barcode == code }
        if (product == null) {
            Toast.makeText(context, "منتج غير معروف: $code", Toast.LENGTH_SHORT).show()
            return
        }
        if (product.hasVariants) {
            pickerProduct = product
            showScanner = false
            return
        }
        addLine(product, null)
    }

    val productResults = remember(products, productQuery) {
        if (productQuery.isBlank()) emptyList()
        else products.filter {
            it.name.contains(productQuery.trim(), ignoreCase = true) ||
                (it.barcode != null && it.barcode == productQuery.trim())
        }.take(8)
    }
    val supplierResults = remember(suppliers, supplierQuery) {
        if (supplierQuery.isBlank()) suppliers.take(5)
        else suppliers.filter {
            it.name.contains(supplierQuery.trim(), ignoreCase = true) ||
                it.phone.contains(supplierQuery.trim())
        }.take(5)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Text(
                "فاتورة شراء جديدة",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Responsive pass (2026-10-30): the purchase form centers at
        // the shared content width on tablets.
        val purchaseSidePad = com.louay.storepos.ui.theme.rememberContentSidePadding()
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = purchaseSidePad, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // ---------- Currency toggle (exists only with a saved quote) ----------
            if (rateQuote != null) {
                val currencies = listOf(
                    Currencies.SYP to Currency.displayUnitLabel(displayUnit),
                    Currencies.USD to "$ دولار"
                )
                SegmentedGroup(
                    options = currencies.map { it.second },
                    selectedIndex = currencies.indexOfFirst { it.first == entryCurrency }.coerceAtLeast(0),
                    onSelect = { index ->
                        val code = currencies[index].first
                        if (entryCurrency != code) {
                            entryCurrency = code
                            // Never convert typed figures silently:
                            // costs + paid restart in the new currency.
                            for (i in lines.indices) {
                                lines[i] = lines[i].copy(costText = "")
                            }
                            paidText = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (inUsd) {
                    Text(
                        "سعر الصرف (شراء): ${Currency.displayMoney(buyRate ?: 0.0, displayUnit)}/$",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // ---------- Supplier ----------
            BuySection("المورّد") {
            val supplier = selectedSupplier
            if (supplier != null) {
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
                        "${supplier.name} — ${supplier.phone}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { selectedSupplier = null },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "إزالة المورّد")
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchPill(
                    supplierQuery,
                    { supplierQuery = it },
                    placeholder = "ابحث عن مورّد مسجل…",
                    modifier = Modifier.fillMaxWidth()
                )
                if (supplierResults.isNotEmpty()) {
                    Column {
                        supplierResults.forEach { result ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedSupplier = result
                                        supplierQuery = ""
                                    }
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
                                    Icons.Filled.LocalShipping, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Text(
                    "مورّد جديد",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                BuyField(
                    value = newSupplierName,
                    onValueChange = { newSupplierName = it },
                    label = "اسم المورّد الجديد"
                )
                BuyField(
                    value = newSupplierPhone,
                    onValueChange = { newSupplierPhone = Numbers.sanitizePhone(it) },
                    label = "هاتف المورّد الجديد",
                    keyboardType = KeyboardType.Phone
                )
                }
            }
            }

            // ---------- Product picker ----------
            BuySection("أصناف الشراء") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SearchPill(
                    productQuery,
                    { productQuery = it },
                    placeholder = "ابحث عن منتج للإضافة…",
                    modifier = Modifier.weight(1f)
                )
                IconActionButton(
                    Icons.Filled.QrCodeScanner, "مسح باركود",
                    { showScanner = true },
                    Modifier, false
                )
            }
            // dev.5 (owner's model): the purchase invoice is where products
            // are BORN — a product the shop has never carried is defined
            // right here and stocked in by this same invoice.
            SandButton(
                text = "منتج جديد",
                onClick = { showNewProductDialog = true },
                icon = Icons.Filled.Add,
                modifier = Modifier.fillMaxWidth()
            )
            if (productResults.isNotEmpty()) {
                Column {
                    productResults.forEach { product ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (product.hasVariants) pickerProduct = product
                                    else addLine(product, null)
                                    productQuery = ""
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(product.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "المخزون الحالي: ${Numbers.qty(product.quantity)} ${product.unit} • " +
                                        "آخر شراء: ${Currency.displayMoney(Currency.effectivePurchasePrice(product, null, rateQuote?.buyOld), displayUnit)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.Filled.ShoppingCart, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // ---------- Lines ----------
            if (lines.isEmpty()) {
                Text(
                    "لا أصناف بعد",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                lines.forEachIndexed { index, line ->
                    BuyLineCard(Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    line.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (line.newProduct != null) {
                                    Text(
                                        "منتج جديد • بيع ${Currency.displayMoney(line.newProduct.sellPrice, displayUnit)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(
                                    onClick = { lines.removeAt(index) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Delete, contentDescription = "حذف الصنف",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                BuyField(
                                    value = line.qtyText,
                                    onValueChange = { value ->
                                        lines[index] = line.copy(
                                            qtyText = Numbers.sanitizeDecimal(value)
                                        )
                                        error = null
                                    },
                                    label = "الكمية (${line.unit})",
                                    keyboardType = KeyboardType.Decimal,
                                    modifier = Modifier.weight(1f)
                                )
                                BuyField(
                                    value = line.costText,
                                    onValueChange = { value ->
                                        lines[index] = line.copy(
                                            costText = Numbers.sanitizeDecimal(value)
                                        )
                                        error = null
                                    },
                                    label = if (inUsd) "سعر الشراء ($)" else "سعر الشراء (${Currency.displayUnitLabel(displayUnit)})",
                                    keyboardType = KeyboardType.Decimal,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            // Sell price on the line (owner, clarified
                            // 2026-10-25 on dev.5: «يظهر لي فقط تعديل سعر
                            // الشراء… وهذا عيب»): restocking an existing
                            // product ALWAYS shows its sell price next to
                            // the purchase price — seeded with the current
                            // one — so both sides of the margin are edited
                            // in the same motion, not only when the new
                            // cost reaches the sell price (the dev.4
                            // danger-only rule he rejected). Confirm
                            // applies an edited value exactly as before
                            // (see the sellUpdates collection at confirm).
                            val lineSellEntry = line.sellEntry
                            if (line.newProduct == null && lineSellEntry != null) {
                                UnifiedPriceField(
                                    state = lineSellEntry,
                                    label = "سعر البيع",
                                    usdEnabled = usdEnabled,
                                    rateQuote = rateQuote,
                                    isSell = true,
                                    displayUnit = displayUnit,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Text(
                                "مجموع الصنف: " + (
                                    if (inUsd) Currency.moneyUsd(line.lineTotal)
                                    else sypEntryText(line.lineTotal)
                                    ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            }
            }

            // ---------- Payment ----------
            BuySection("الدفع") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val modes = listOf(
                PaymentModes.FULL to "كامل",
                PaymentModes.PARTIAL to "جزئي",
                PaymentModes.CREDIT to "آجل"
            )
            SegmentedGroup(
                options = modes.map { it.second },
                selectedIndex = modes.indexOfFirst { it.first == paymentMode }.coerceAtLeast(0),
                onSelect = { index -> paymentMode = modes[index].first; error = null },
                modifier = Modifier.fillMaxWidth()
            )
            if (paymentMode == PaymentModes.PARTIAL) {
                BuyField(
                    value = paidText,
                    onValueChange = { paidText = Numbers.sanitizeDecimal(it); error = null },
                    label = if (inUsd) "المبلغ المدفوع الآن ($)" else "المبلغ المدفوع الآن (${Currency.displayUnitLabel(displayUnit)})",
                    keyboardType = KeyboardType.Decimal
                )
            }
            if (paymentMode != PaymentModes.FULL) {
                val remainingEntry = when (paymentMode) {
                    PaymentModes.PARTIAL -> (total - Numbers.parseDecimal(paidText)).coerceAtLeast(0.0)
                    else -> total
                }
                Text(
                    "سيبقى للمورّد: " + (
                        if (inUsd) Currency.moneyUsd(remainingEntry)
                        else sypEntryText(remainingEntry)
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            }
            }
        }

        // Sticky action zone (v4): the error line above the attached
        // deep-earth bar — the live total + the one amber confirm action.
        error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 10.dp)
            )
        }
        ArtisanBottomBar(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "إجمالي الشراء",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                    )
                    Text(
                        if (inUsd) Currency.moneyUsd(total) else sypEntryText(total),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.inverseOnSurface
                    )
                    if (inUsd) {
                        Text(
                            "المعادل بالليرة: ${Currency.displayMoney(total * (buyRate ?: 0.0), displayUnit)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
                        )
                    }
                }
                PrimaryButton(
                    text = "تأكيد الشراء وترحيل المخزون",
                    icon = Icons.Filled.LocalShipping,
                    enabled = !busy && lines.isNotEmpty(),
                    onClick = {
                        // Validation happens in the ENTRY currency; the single
                        // conversion to canonical SYP happens here (paid) and
                        // in the repository (line costs), per the dev.3 contract.
                        val paidEntry = when (paymentMode) {
                            PaymentModes.FULL -> total
                            PaymentModes.PARTIAL -> Numbers.parseDecimal(paidText)
                            else -> 0.0
                        }
                        val hasSupplierIdentity = selectedSupplier != null || newSupplierName.isNotBlank()
                        error = when {
                            lines.isEmpty() -> "أضف صنفًا واحدًا على الأقل"
                            lines.any { it.quantity <= 0.0 } -> "كمية كل صنف يجب أن تكون أكبر من صفر"
                            lines.any { it.costText.isBlank() } -> "أدخل سعر شراء كل صنف"
                            // M5: the inline new-supplier phone gets the
                            // registry dialog's validation (blank = allowed).
                            selectedSupplier == null && newSupplierPhone.isNotBlank() &&
                                !Numbers.isValidPhone(newSupplierPhone) ->
                                "أدخل رقم هاتف صحيح (7 إلى 15 رقمًا)"
                            paymentMode == PaymentModes.PARTIAL &&
                                (paidEntry <= 0.0 || paidEntry >= total) ->
                                "في الدفع الجزئي يجب أن يكون المدفوع أكبر من صفر وأقل من المجموع"
                            paymentMode != PaymentModes.FULL && !hasSupplierIdentity ->
                                "المبلغ المتبقي يحتاج مورّدًا — اختر مورّدًا أو اكتب اسمه"
                            else -> null
                        }
                        if (error == null) {
                            busy = true
                            // v1.3-dev.4: the danger-case sell corrections,
                            // collected BEFORE the purchase runs and applied
                            // ONLY on its success. A line contributes when
                            // its seeded sell entry was actually EDITED
                            // (text or mode moved off the seed) and the
                            // resolved pair differs from the pool's seeded
                            // pair — an untouched entry, a cleared field,
                            // or a re-typed identical value never writes.
                            // Visibility is display-only: an edit counts
                            // even if the cost later dropped back below the
                            // sell price and hid the field again.
                            val sellUpdates = lines.mapNotNull { line ->
                                val entry = line.sellEntry
                                val seed = line.sellSeed
                                if (line.newProduct != null || entry == null || seed == null) {
                                    null
                                } else {
                                    val touched = entry.text != seed.text ||
                                        entry.mode != seed.mode
                                    val newSyp = if (touched && entry.hasValue) {
                                        entry.resolvedSyp(
                                            displayUnit, rateQuote?.sellOld, isSell = true
                                        )
                                    } else {
                                        null
                                    }
                                    val newPeg = entry.resolvedPeg()
                                    if (newSyp != null && newSyp >= 0.0 &&
                                        (kotlin.math.abs(newSyp - seed.effectiveSyp) > 0.001 ||
                                            newPeg != seed.peg)
                                    ) {
                                        PurchaseSellPriceUpdate(
                                            productId = line.productId,
                                            variantId = line.variantId,
                                            sellPrice = newSyp,
                                            usdSellPrice = newPeg
                                        )
                                    } else {
                                        null
                                    }
                                }
                            }
                            val paidSyp = when (paymentMode) {
                                PaymentModes.FULL -> 0.0 // repository forces FULL = total itself
                                PaymentModes.PARTIAL ->
                                    if (inUsd) Currency.usdToSyp(paidEntry, buyRate ?: 1.0)
                                    else Currency.fromDisplay(paidEntry, displayUnit)
                                else -> 0.0
                            }
                            scope.launch {
                                runCatching {
                                    container.purchaseRepository.createPurchase(
                                        supplierId = selectedSupplier?.id,
                                        supplierName = selectedSupplier?.name ?: newSupplierName,
                                        supplierPhone = selectedSupplier?.phone ?: newSupplierPhone,
                                        lines = lines.map { line ->
                                            PurchaseLine(
                                                productId = line.productId,
                                                productName = line.productName,
                                                unit = line.unit,
                                                unitCost = if (inUsd) line.unitCost
                                                else Currency.fromDisplay(line.unitCost, displayUnit),
                                                quantity = line.quantity,
                                                variantId = line.variantId,
                                                variantName = line.variantName,
                                                newProduct = line.newProduct
                                            )
                                        },
                                        paid = paidSyp,
                                        paymentMode = paymentMode,
                                        currency = if (inUsd) Currencies.USD else Currencies.SYP,
                                        rateBuyOld = if (inUsd) buyRate else null,
                                        rateSellOld = if (inUsd) rateQuote?.sellOld else null
                                    )
                                }.onSuccess { purchaseId ->
                                    // v1.3-dev.4: the purchase succeeded —
                                    // only NOW do the sell corrections land,
                                    // before navigation, so every surface the
                                    // owner reaches next already reads the
                                    // new prices. A failure here never
                                    // unmakes the purchase: it is swallowed
                                    // and the prices simply stay as they were.
                                    if (sellUpdates.isNotEmpty()) {
                                        runCatching {
                                            container.purchaseRepository
                                                .applySellPriceUpdates(sellUpdates)
                                        }
                                    }
                                    busy = false
                                    sounds.play(SoundEvent.SALE_COMPLETE)
                                    onCreated(purchaseId)
                                }.onFailure { e ->
                                    busy = false
                                    sounds.play(SoundEvent.ERROR)
                                    error = "فشل تسجيل الشراء: ${e.message}"
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1.4f)
                )
        }
    }

    // Variant chooser for a variant-managed product (mirrors the POS picker).
    pickerProduct?.let { product ->
        val productVariants = variantsByProduct[product.id].orEmpty()
        AppDialog(
            onDismissRequest = { pickerProduct = null },
            title = product.name,
            confirmText = "إلغاء",
            onConfirm = { pickerProduct = null },
            dismissText = null,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "اختر المتغير الذي اشتريته:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    productVariants.forEach { variant ->
                        TextButton(
                            onClick = {
                                addLine(product, variant)
                                pickerProduct = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "${variant.name} — مخزونه ${Numbers.qty(variant.quantity)}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
        )
    }

    if (showScanner) {
        BarcodeScannerDialog(
            continuous = false,
            onCode = { code ->
                showScanner = false
                onScanned(code)
            },
            onDismiss = { showScanner = false }
        )
    }

    if (showNewProductDialog) {
        NewProductDialog(
            categories = categories,
            usdEnabled = usdEnabled,
            rateQuote = rateQuote,
            displayUnit = displayUnit,
            onDismiss = { showNewProductDialog = false },
            onConfirm = { spec ->
                showNewProductDialog = false
                addNewProductLine(spec)
            }
        )
    }
}

/**
 * Compact inline definition of a brand-new product (dev.5): name, unit,
 * BOTH prices, optional barcode and optional category. The product is
 * created by the purchase transaction itself; quantity is entered on
 * the resulting line, whose unit cost is seeded from the purchase price
 * defined here (and stays editable there).
 * v1.3 unified entries (owner-confirmed): each price is ONE field with a
 * [ل.س | $] toggle — never a lira field plus a dollar field. A dollar
 * entry pegs that side of the product from birth (its canonical SYP
 * resolved at the captured quote); a lira entry is a plain canonical
 * price. A create has no stored fallback, so a $ entry with NO saved
 * quote is blocked, exactly like the product form's create guard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewProductDialog(
    categories: List<CategoryEntity>,
    usdEnabled: Boolean,
    rateQuote: RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    onDismiss: () -> Unit,
    onConfirm: (NewProductSpec) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(Units.PIECE) }
    val purchaseEntry = remember { PriceEntryState() }
    val sellEntry = remember { PriceEntryState() }
    var barcode by remember { mutableStateOf("") }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AppDialog(
        onDismissRequest = onDismiss,
        title = "منتج جديد",
        confirmText = "إضافة للفاتورة",
        onConfirm = {
            val buyRateOld = rateQuote?.buyOld
            val sellRateOld = rateQuote?.sellOld
            error = when {
                name.isBlank() -> "اسم المنتج مطلوب"
                // Unified entries (v1.3): each price counts only in
                // its chosen mode — typed lira, or a positive peg.
                !purchaseEntry.hasValue -> "أدخل سعر شراء المنتج"
                !sellEntry.hasValue -> "أدخل سعر بيع المنتج"
                // $ mode on a CREATE with no saved quote: the peg
                // has nothing to resolve against and no stored
                // fallback exists — same guard as the product form.
                rateQuote == null &&
                    (purchaseEntry.mode == PriceEntryMode.USD ||
                        sellEntry.mode == PriceEntryMode.USD) ->
                    "أدخل سعر الليرة أو اجلب سعر الصرف"
                (purchaseEntry.resolvedSyp(displayUnit, buyRateOld, isSell = false) ?: 0.0) < 0.0 ->
                    "سعر الشراء غير صالح"
                (sellEntry.resolvedSyp(displayUnit, sellRateOld, isSell = true) ?: 0.0) < 0.0 ->
                    "سعر البيع غير صالح"
                else -> null
            }
            if (error == null) {
                onConfirm(
                    NewProductSpec(
                        name = name.trim(),
                        unit = unit,
                        sellPrice = sellEntry.resolvedSyp(displayUnit, sellRateOld, isSell = true) ?: 0.0,
                        purchasePrice = purchaseEntry.resolvedSyp(displayUnit, buyRateOld, isSell = false) ?: 0.0,
                        barcode = barcode.trim().ifBlank { null },
                        categoryId = categoryId,
                        sellUsdPrice = sellEntry.resolvedPeg(),
                        purchaseUsdPrice = purchaseEntry.resolvedPeg()
                    )
                )
            }
        },
        content = {
            // AppDialog scrolls its own body, so this inner column does
            // not carry a second verticalScroll (nested scrolling).
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                BuyField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = "اسم المنتج"
                )
                SegmentedGroup(
                    options = Units.ALL,
                    selectedIndex = Units.ALL.indexOf(unit).coerceAtLeast(0),
                    onSelect = { index -> unit = Units.ALL[index] },
                    modifier = Modifier.fillMaxWidth()
                )
                UnifiedPriceField(
                    state = purchaseEntry,
                    label = "سعر الشراء",
                    usdEnabled = usdEnabled,
                    rateQuote = rateQuote,
                    isSell = false,
                    displayUnit = displayUnit,
                    onChanged = { error = null }
                )
                UnifiedPriceField(
                    state = sellEntry,
                    label = "سعر البيع",
                    usdEnabled = usdEnabled,
                    rateQuote = rateQuote,
                    isSell = true,
                    displayUnit = displayUnit,
                    onChanged = { error = null }
                )
                BuyField(
                    value = barcode,
                    onValueChange = { barcode = it; error = null },
                    label = "الباركود (اختياري)"
                )
                if (categories.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = categoryMenuOpen,
                        onExpandedChange = { categoryMenuOpen = it },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        BuyField(
                            value = categories.firstOrNull { it.id == categoryId }?.name ?: "بدون فئة",
                            onValueChange = {},
                            readOnly = true,
                            label = "الفئة (اختياري)",
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryMenuOpen)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = categoryMenuOpen,
                            onDismissRequest = { categoryMenuOpen = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("بدون فئة") },
                                onClick = { categoryId = null; categoryMenuOpen = false }
                            )
                            categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category.name) },
                                    onClick = { categoryId = category.id; categoryMenuOpen = false }
                                )
                            }
                        }
                    }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    )
}

// ---------------------------------------------------------------------------
// v4 screen-local primitives («Warm Artisan»): grouped WarmCard sections
// under the shared SectionHeader, purchase line cards (WarmCards), and
// the F form field (label above, filled sand, 20dp radius — spec §6
// form, kept local because the category dropdown anchor needs
// readOnly/trailingIcon). Everything else composes from the shared v4
// components (SegmentedGroup, SearchPill, SandButton, PrimaryButton,
// ArtisanBottomBar, IconActionButton).
// ---------------------------------------------------------------------------

/** A titled form group: shared SectionHeader + WarmCard with 18dp inner padding. */
@Composable
private fun BuySection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title)
        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(18.dp),
            content = content
        )
    }
}

/** One purchase line's card inside the items section: a WarmCard. */
@Composable
private fun BuyLineCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    WarmCard(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        content = content
    )
}

/**
 * Form field, v4 form (spec §6): the label sits ABOVE the field in Baloo
 * SemiBold brown; the field is filled sand (surfaceContainer) at 20dp
 * radius with NO outline. Same call shape as the v3 local field.
 */
@Composable
private fun BuyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    readOnly: Boolean = false,
    trailingIcon: @Composable (() -> Unit)? = null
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
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            readOnly = readOnly,
            trailingIcon = trailingIcon,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = RoundedCornerShape(20.dp),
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
