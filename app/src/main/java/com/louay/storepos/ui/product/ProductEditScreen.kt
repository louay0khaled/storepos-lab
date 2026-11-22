package com.louay.storepos.ui.product

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.WarningAmber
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.CategoryEntity
import com.louay.storepos.data.local.ProductEntity
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.Units
import com.louay.storepos.data.repo.StoreRepository
import com.louay.storepos.ui.designsystem.AppDialog
import com.louay.storepos.ui.designsystem.AppDialogKind
import com.louay.storepos.ui.designsystem.ArtisanBottomBar
import com.louay.storepos.ui.designsystem.BarcodeScannerDialog
import com.louay.storepos.ui.designsystem.PriceEntryMode
import com.louay.storepos.ui.designsystem.PriceEntryState
import com.louay.storepos.ui.designsystem.PrimaryButton
import com.louay.storepos.ui.designsystem.UnifiedPriceField
import com.louay.storepos.ui.designsystem.ProductImage
import com.louay.storepos.ui.designsystem.SectionHeader
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.ImageStore
import com.louay.storepos.util.Numbers
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One editable variant row in the product form (v1.6). Numeric fields are kept
 * as TEXT and normalized with [Numbers.editable] when seeded — the same
 * init-once discipline that fixed the price-zeroing defect applies here.
 * Prices are unified entries (v1.3): one field per price with a [ل.س | $]
 * toggle ([PriceEntryState]); a blank entry means "no override" (the
 * product's price applies), a $-mode entry is this variant's own peg.
 */
class VariantDraft(
    val id: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    name: String = "",
    barcode: String = "",
    qtyText: String = ""
) {
    var name by mutableStateOf(name)
    var barcode by mutableStateOf(barcode)
    var qtyText by mutableStateOf(qtyText)
    /** Unified sell entry (v1.3); blank = no sell override. */
    val sellEntry = PriceEntryState()
    /** Unified purchase entry (v1.3); blank = no cost override. */
    val purchaseEntry = PriceEntryState()
    /**
     * Soft duplicate-barcode warning for THIS draft (never blocks saving):
     * the name of the product that already owns the typed code, mirroring
     * the product-level warning's state shape.
     */
    var barcodeOwnerName by mutableStateOf<String?>(null)
    /** 1.5-B: collapsed by the user; new drafts start expanded. */
    var expanded by mutableStateOf(true)
    /** 1.5-B: scroll target when this draft is the first validation error. */
    @OptIn(ExperimentalFoundationApi::class)
    val bringRequester = BringIntoViewRequester()

    /**
     * 1.5-B duplicate (نسخ): same name, stock and price entries, as a NEW
     * row (id 0). The barcode is deliberately left BLANK — copying it
     * would stamp a duplicate-code warning on the copy at once.
     * seededSyp stays null, correctly: the copy has no stored row yet.
     */
    fun copyDraft(): VariantDraft {
        val copy = VariantDraft(name = name, qtyText = qtyText)
        copy.sellEntry.text = sellEntry.text
        copy.sellEntry.mode = sellEntry.mode
        copy.purchaseEntry.text = purchaseEntry.text
        copy.purchaseEntry.mode = purchaseEntry.mode
        return copy
    }

    fun toEntity(
        productId: Long,
        displayUnit: DisplayUnit,
        sellRateOld: Double?,
        buyRateOld: Double?
    ): ProductVariantEntity = ProductVariantEntity(
        id = id,
        productId = productId,
        name = name.trim(),
        sellPrice = sellEntry.resolvedSyp(displayUnit, sellRateOld, isSell = true),
        purchasePrice = purchaseEntry.resolvedSyp(displayUnit, buyRateOld, isSell = false),
        barcode = barcode.trim().ifBlank { null },
        quantity = Numbers.parseDecimal(qtyText),
        createdAt = createdAt,
        usdSellPrice = sellEntry.resolvedPeg(),
        usdBuyPrice = purchaseEntry.resolvedPeg()
    )

    companion object {
        fun fromEntity(variant: ProductVariantEntity, displayUnit: DisplayUnit): VariantDraft {
            val draft = VariantDraft(
                id = variant.id,
                createdAt = variant.createdAt,
                name = variant.name,
                barcode = variant.barcode ?: "",
                qtyText = Numbers.editable(variant.quantity)
            )
            draft.sellEntry.seed(variant.sellPrice, variant.usdSellPrice, displayUnit)
            draft.purchaseEntry.seed(variant.purchasePrice, variant.usdBuyPrice, displayUnit)
            // Wave C task 6: saved variants load COLLAPSED behind their
            // summary line; new and copied drafts still open expanded
            // for immediate editing (see VariantDraft's default).
            draft.expanded = false
            return draft
        }
    }
}

/**
 * Wave C task 6: one-line summary shown while a variant row is
 * collapsed — stock, sell price (or «سعر المنتج» when the variant
 * carries no override) and barcode when set. Sell figures reuse the
 * entry's own typed text/mode, so no rate resolution happens here.
 */
private fun variantSummaryText(draft: VariantDraft, unit: String): String {
    val parts = mutableListOf<String>()
    parts += "الكمية: ${Numbers.qty(Numbers.parseDecimal(draft.qtyText))} $unit"
    parts += if (draft.sellEntry.hasValue) {
        if (draft.sellEntry.mode == PriceEntryMode.USD) "البيع: \$${draft.sellEntry.text}"
        else "البيع: ${draft.sellEntry.text} ل.س"
    } else "البيع: سعر المنتج"
    if (draft.barcode.isNotBlank()) parts += "الباركود: ${draft.barcode.trim()}"
    return parts.joinToString(" • ")
}

/**
 * The edit form's state, held by the ViewModel so it survives recomposition and
 * activity recreation (e.g. returning from the system camera app). It is filled
 * EXACTLY ONCE per product by [ProductEditViewModel.init]; afterwards, picking
 * an image or scanning a barcode mutates only the imagePath / barcode fields —
 * it can never re-initialize or clobber the price fields.
 */
class ProductFormState {
    /**
     * The display unit captured when the form was initialized: price texts
     * are seeded in this unit and converted back with it on save, so the
     * form stays self-consistent even if the setting changes elsewhere.
     */
    var displayUnit by mutableStateOf(DisplayUnit.NEW)
    var existing by mutableStateOf<ProductEntity?>(null)
    var name by mutableStateOf("")
    var barcode by mutableStateOf("")
    var unit by mutableStateOf(Units.PIECE)
    var quantityText by mutableStateOf("")
    /** Unified purchase entry (v1.3): one field + [ل.س | $] toggle. */
    val purchaseEntry = PriceEntryState()
    /** Unified sell entry (v1.3): one field + [ل.س | $] toggle. */
    val sellEntry = PriceEntryState()
    var imagePath by mutableStateOf<String?>(null)
    /** Chosen category (v1.6); null = «بدون فئة». */
    var categoryId by mutableStateOf<Long?>(null)
    /** Variant drafts (v1.6); while non-empty, stock is managed through them. */
    val variants = mutableStateListOf<VariantDraft>()
}

class ProductEditViewModel(
    private val storeRepository: StoreRepository,
    private val imageStore: ImageStore
) : ViewModel() {

    val form = ProductFormState()

    /** Owner-defined categories for the form's selector (v1.6). */
    val categories = storeRepository.observeCategories()

    private var initialized = false
    private var initializedFor: Long? = null

    /**
     * Guarded one-time initialization from the loaded product. Numeric fields
     * are seeded with [Numbers.editable] (no thousands grouping) so they parse
     * back exactly. Any later call for the same product is a no-op.
     */
    fun init(productId: Long?, displayUnit: DisplayUnit) {
        if (initialized && initializedFor == productId) return
        initialized = true
        initializedFor = productId
        form.displayUnit = displayUnit
        if (productId == null) return
        viewModelScope.launch {
            load(productId)?.let { (product, stock) ->
                form.existing = product
                form.name = product.name
                form.barcode = product.barcode ?: ""
                form.unit = product.unit
                form.quantityText = Numbers.editable(stock)
                form.purchaseEntry.seed(product.purchasePrice, product.usdBuyPrice, displayUnit)
                form.sellEntry.seed(product.sellPrice, product.usdSellPrice, displayUnit)
                form.imagePath = product.imagePath
                form.categoryId = product.categoryId
                // Variant drafts seeded once, like every other field (v1.6).
                form.variants.addAll(
                    storeRepository.variantsOf(productId).map { VariantDraft.fromEntity(it, displayUnit) }
                )
            }
        }
    }

    suspend fun load(productId: Long): Pair<ProductEntity, Double>? {
        val product = storeRepository.getProduct(productId) ?: return null
        return product to storeRepository.stockOf(productId)
    }

    /** The product that already owns [code], for the soft duplicate warning. */
    suspend fun productByBarcode(code: String): ProductEntity? =
        storeRepository.getByBarcode(code)

    /** The variant that already owns [code], for the variant duplicate warning. */
    suspend fun variantByBarcode(code: String): ProductVariantEntity? =
        storeRepository.getVariantByBarcode(code)

    /** A product's display name by id (names a variant's owning product). */
    suspend fun productName(productId: Long): String? =
        storeRepository.getProduct(productId)?.name

    suspend fun saveNew(
        product: ProductEntity,
        quantity: Double,
        variants: List<ProductVariantEntity>
    ): Long = storeRepository.addProductWithVariants(product, quantity, variants)

    suspend fun saveExisting(
        product: ProductEntity,
        quantity: Double?,
        variants: List<ProductVariantEntity>
    ) = storeRepository.updateProductWithVariants(product, quantity, variants)

    suspend fun delete(product: ProductEntity) {
        storeRepository.deleteProduct(product)
        imageStore.deleteImage(product.imagePath)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ProductEditScreen(
    container: AppContainer,
    productId: Long?,
    onDone: () -> Unit
) {
    val viewModel: ProductEditViewModel = viewModel(factory = viewModelFactory {
        initializer { ProductEditViewModel(container.storeRepository, container.imageStore) }
    })
    val scope = rememberCoroutineScope()
    val isEdit = productId != null

    // Form fields live in the ViewModel (initialized once — see ProductFormState).
    val form = viewModel.form
    val categories by viewModel.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    // USD surface (dev.6, unified v1.3): the price entries' [ل.س | $]
    // toggle renders only while the Settings master switch is on; the
    // live equivalents resolve against the saved quote, exactly like
    // POS/Inventory.
    val usdEnabled by container.settingsRepository.usdEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val lastRateQuote by container.settingsRepository.lastRateQuote
        .collectAsStateWithLifecycle(initialValue = null)
    val rateQuote = if (usdEnabled) lastRateQuote else null
    // Display unit: null until the stored value emits — init waits for it
    // so price texts are never seeded in the wrong unit.
    val displayUnit by container.settingsRepository.displayUnit
        .collectAsStateWithLifecycle(initialValue = null)
    var barcodeOwnerName by remember { mutableStateOf<String?>(null) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var unitMenuOpen by remember { mutableStateOf(false) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var scanTarget by remember { mutableStateOf<VariantDraft?>(null) }
    var deletingDraft by remember { mutableStateOf<VariantDraft?>(null) }
    // 1.5-B: hoisted scroll state + bring-into-view targets for the
    // scroll-to-first-error behaviour, and which field the error
    // belongs to ("name" / "quantity" / "price" / "variant:<i>").
    val scrollState = rememberScrollState()
    val nameRequester = remember { BringIntoViewRequester() }
    val priceRequester = remember { BringIntoViewRequester() }
    val quantityRequester = remember { BringIntoViewRequester() }
    var errorField by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(productId, displayUnit) {
        displayUnit?.let { viewModel.init(productId, it) }
    }

    // Camera/gallery (v1.8): NO crop-confirmation step — the owner picks or
    // shoots, and the app finishes the job itself: EXIF-normalized decode →
    // AUTOMATIC center-crop to 3:4 → the saveCropped compression pipeline →
    // the path lands straight on the form. One tap, done. Camera and gallery
    // take the identical path (ImageStore.import*AutoCrop, which internally
    // falls back to the legacy adopt/import if decoding ever fails).
    var pendingCapture by remember { mutableStateOf<File?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    val context = LocalContext.current
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val capture = pendingCapture
        pendingCapture = null
        if (success && capture != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) {
                    container.imageStore.importCameraAutoCrop(capture)
                }
                if (path != null) form.imagePath = path
            }
        }
    }
    // CAMERA gate (dev.9 crash fix): the manifest declares CAMERA for the
    // barcode scanner; while that permission is revoked, delegating
    // IMAGE_CAPTURE throws SecurityException on Xiaomi/MIUI — ask first,
    // launch the capture on grant, never crash on denial.
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val uri = pendingCaptureUri
        if (granted && uri != null) {
            runCatching { cameraLauncher.launch(uri) }
                .onFailure {
                    Toast.makeText(context, "تعذّر فتح الكاميرا", Toast.LENGTH_SHORT).show()
                }
        } else {
            pendingCapture = null
            pendingCaptureUri = null
            if (!granted) {
                Toast.makeText(context, "يلزم إذن الكاميرا لالتقاط صورة", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val path = withContext(Dispatchers.IO) {
                    container.imageStore.importGalleryAutoCrop(uri)
                }
                if (path != null) form.imagePath = path
            }
        }
    }

    // Soft duplicate-barcode warning (never blocks saving): scans resolve to the
    // first product owning the code, so the owner is warned before it happens.
    LaunchedEffect(form.barcode) {
        val code = form.barcode.trim()
        if (code.isBlank()) {
            barcodeOwnerName = null
            return@LaunchedEffect
        }
        delay(400)
        val owner = runCatching { viewModel.productByBarcode(code) }.getOrNull()
        barcodeOwnerName = if (owner != null && owner.id != (productId ?: -1L)) owner.name else null
    }

    // Unified price entries (v1.3): every figure below resolves from the
    // two entries — the peg each carries (or null in ل.س mode) and the
    // canonical OLD-lira SYP to store: the typed lira figure, or the peg
    // resolved at the quote (rounded to the nearest 10 by the peg
    // helpers), or — a $-mode edit with no quote — the previously stored
    // SYP kept untouched by PriceEntryState.resolvedSyp.
    val pegUsd = form.sellEntry.resolvedPeg()
    val pegBuyUsd = form.purchaseEntry.resolvedPeg()
    val storedSell = form.sellEntry.resolvedSyp(form.displayUnit, rateQuote?.sellOld, isSell = true)
    val storedPurchase = form.purchaseEntry.resolvedSyp(form.displayUnit, rateQuote?.buyOld, isSell = false)
    val showPriceWarning = form.sellEntry.hasValue && form.purchaseEntry.hasValue &&
        storedSell != null && storedPurchase != null && storedSell <= storedPurchase

    // Responsive pass (2026-10-30): the form centers at the shared
    // content width on tablets instead of stretching edge to edge.
    val editSidePad = com.louay.storepos.ui.theme.rememberContentSidePadding()

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = editSidePad, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
            }
            Text(
                if (isEdit) "تعديل منتج" else "منتج جديد",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        EditSection("بيانات أساسية") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EditField(
                    value = form.name,
                    onValueChange = { form.name = it; error = null; errorField = null },
                    label = "اسم المنتج",
                    modifier = Modifier.bringIntoViewRequester(nameRequester),
                    isError = errorField == "name",
                    supportingText = if (errorField == "name") error else null
                )

        // Barcode: typed (keyboards/HID scanners) or scanned with the camera.
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditField(
                value = form.barcode,
                onValueChange = { form.barcode = it; error = null; errorField = null },
                label = "الباركود (اختياري)",
                modifier = Modifier.weight(1f)
            )
            EditTonalButton(onClick = { showBarcodeScanner = true }) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text("مسح")
            }
        }
        barcodeOwnerName?.let { ownerName ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.WarningAmber, contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text(
                    "هذا الباركود مسجّل للمنتج «$ownerName»",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Category selector (v1.6) — «بدون فئة» is the default (null).
        ExposedDropdownMenuBox(
            expanded = categoryMenuOpen,
            onExpandedChange = { categoryMenuOpen = it },
            modifier = Modifier.fillMaxWidth()
        ) {
            EditField(
                value = categories.firstOrNull { it.id == form.categoryId }?.name ?: "بدون فئة",
                onValueChange = {},
                readOnly = true,
                label = "الفئة (اختياري)",
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryMenuOpen) },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("بدون فئة") },
                    onClick = { form.categoryId = null; categoryMenuOpen = false }
                )
                categories.forEach { category ->
                    DropdownMenuItem(
                        text = { Text(category.name) },
                        onClick = { form.categoryId = category.id; categoryMenuOpen = false }
                    )
                }
            }
        }
            }
        }

        EditSection("التسعير", Modifier.bringIntoViewRequester(priceRequester)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        UnifiedPriceField(
            state = form.purchaseEntry,
            label = "سعر الشراء",
            usdEnabled = usdEnabled,
            rateQuote = rateQuote,
            isSell = false,
            displayUnit = form.displayUnit,
            modifier = Modifier.fillMaxWidth(),
            onChanged = { error = null; errorField = null }
        )
        UnifiedPriceField(
            state = form.sellEntry,
            label = "سعر البيع",
            usdEnabled = usdEnabled,
            rateQuote = rateQuote,
            isSell = true,
            displayUnit = form.displayUnit,
            modifier = Modifier.fillMaxWidth(),
            onChanged = { error = null; errorField = null }
        )
        if (errorField == "price") {
            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        if (showPriceWarning) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.WarningAmber, contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text(
                    "سعر البيع لا يتجاوز سعر الشراء",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
            }
        }

        EditSection("المخزون") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (form.variants.isEmpty()) {
                EditField(
                    value = form.quantityText,
                    onValueChange = { form.quantityText = Numbers.sanitizeDecimal(it); error = null; errorField = null },
                    label = if (isEdit) "الكمية الحالية" else "الكمية الابتدائية",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.weight(1f).bringIntoViewRequester(quantityRequester),
                    isError = errorField == "quantity",
                    supportingText = if (errorField == "quantity") error else null
                )
            } else {
                // With variants, stock lives on the variant rows — the
                // product-level quantity field is replaced by this note.
                Column(Modifier.weight(1f)) {
                    Text(
                        "المخزون يُدار من المتغيرات",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "المجموع الحالي: ${Numbers.qty(form.variants.sumOf { Numbers.parseDecimal(it.qtyText) })} ${form.unit}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // Unit dropdown
            ExposedDropdownMenuBox(
                expanded = unitMenuOpen,
                onExpandedChange = { unitMenuOpen = it },
                modifier = Modifier.weight(1f)
            ) {
                EditField(
                    value = form.unit,
                    onValueChange = {},
                    readOnly = true,
                    label = "وحدة البيع",
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitMenuOpen) },
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = unitMenuOpen, onDismissRequest = { unitMenuOpen = false }) {
                    Units.ALL.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            onClick = { form.unit = option; unitMenuOpen = false }
                        )
                    }
                }
            }
        }
        }

        // Variants section (v1.6): one level, owner-named (أحمر — L …). Each
        // variant carries its own stock, optional price overrides and barcode.
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EditSectionTitle("المتغيرات (اختياري)")
                Spacer(Modifier.weight(1f))
                EditTonalButton(onClick = { form.variants.add(VariantDraft()); error = null; errorField = null }) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Text("إضافة متغير")
                }
            }
            form.variants.forEachIndexed { index, draft ->
                WarmCard(
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(draft.bringRequester),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 1.5-B: NUMBERED, collapsible header — «متغير 1/2/…»
                        // with the name as summary, نسخ (duplicate) and
                        // حذف. The fields below live inside if (expanded).
                        // Wave C task 6: the whole header row toggles —
                        // tap anywhere on it to expand/collapse; the
                        // chevron, نسخ and حذف buttons keep working.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                                .clickable { draft.expanded = !draft.expanded }
                        ) {
                            IconButton(onClick = { draft.expanded = !draft.expanded }) {
                                Icon(
                                    if (draft.expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (draft.expanded) "طي المتغير" else "فتح المتغير"
                                )
                            }
                            Text(
                                "متغير ${index + 1}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                draft.name.ifBlank { "بدون اسم" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                val at = form.variants.indexOf(draft) + 1
                                form.variants.add(at, draft.copyDraft())
                                error = null
                                errorField = null
                            }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ المتغير")
                            }
                            IconButton(onClick = { deletingDraft = draft }) {
                                Icon(
                                    Icons.Filled.Delete, contentDescription = "حذف المتغير",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        // Wave C task 6: collapsed rows show a summary
                        // line (stock • sell price • barcode) instead of
                        // hiding everything behind «متغير N».
                        if (!draft.expanded) {
                            Text(
                                variantSummaryText(draft, form.unit),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 48.dp)
                            )
                        }
                        if (draft.expanded) {
                            EditField(
                                value = draft.name,
                                onValueChange = { draft.name = it; error = null; errorField = null },
                                label = "اسم المتغير (مثال: أحمر — L)",
                                modifier = Modifier.fillMaxWidth(),
                                isError = errorField == "variant:$index",
                                supportingText = if (errorField == "variant:$index") error else null
                            )
                            UnifiedPriceField(
                                state = draft.purchaseEntry,
                                label = "سعر الشراء (اختياري)",
                                usdEnabled = usdEnabled,
                                rateQuote = rateQuote,
                                isSell = false,
                                displayUnit = form.displayUnit,
                                modifier = Modifier.fillMaxWidth()
                            )
                            UnifiedPriceField(
                                state = draft.sellEntry,
                                label = "سعر البيع (اختياري)",
                                usdEnabled = usdEnabled,
                                rateQuote = rateQuote,
                                isSell = true,
                                displayUnit = form.displayUnit,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                EditField(
                                    value = draft.barcode,
                                    onValueChange = { draft.barcode = it },
                                    label = "باركود المتغير (اختياري)",
                                    modifier = Modifier.weight(1f)
                                )
                                EditTonalButton(onClick = { scanTarget = draft }) {
                                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.padding(horizontal = 4.dp))
                                    Text("مسح")
                                }
                            }
                            // Soft duplicate-barcode warning for this variant —
                            // the exact mirror of the product-level check above:
                            // products AND variants are consulted; the draft's
                            // own saved row and the product barcode field being
                            // edited in this same form never warn.
                            LaunchedEffect(draft.barcode, form.barcode) {
                                val code = draft.barcode.trim()
                                if (code.isBlank() || code == form.barcode.trim()) {
                                    draft.barcodeOwnerName = null
                                    return@LaunchedEffect
                                }
                                delay(400)
                                val owner = runCatching {
                                    val productOwner = viewModel.productByBarcode(code)
                                    if (productOwner != null && productOwner.id != (productId ?: -1L)) {
                                        productOwner.name
                                    } else {
                                        viewModel.variantByBarcode(code)
                                            ?.takeIf { it.id != draft.id }
                                            ?.let { variant ->
                                                viewModel.productName(variant.productId) ?: variant.name
                                            }
                                    }
                                }.getOrNull()
                                draft.barcodeOwnerName = owner
                            }
                            draft.barcodeOwnerName?.let { ownerName ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.WarningAmber, contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(Modifier.padding(horizontal = 4.dp))
                                    Text(
                                        "هذا الباركود مسجّل للمنتج «$ownerName»",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                            EditField(
                                value = draft.qtyText,
                                onValueChange = { draft.qtyText = Numbers.sanitizeDecimal(it) },
                                label = "كمية هذا المتغير",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        // 1.5-B: the photo is a THUMBNAIL at the END of the form (after
        // stock/variants), not a ~340dp hero above the name — the name
        // used to sit below the fold on first open. 84x112dp keeps the
        // stored 3:4 frame; actions sit beside it, not under it.
        EditSection("الصورة") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProductImage(
                    path = form.imagePath,
                    modifier = Modifier
                        .size(84.dp, 112.dp)
                        .clip(RoundedCornerShape(20.dp)),
                    placeholderIcon = Icons.Filled.Image
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    EditTonalButton(onClick = {
                        val (file, uri) = container.imageStore.newCameraTarget()
                        pendingCapture = file
                        pendingCaptureUri = uri
                        if (ContextCompat.checkSelfPermission(
                                context, Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            runCatching { cameraLauncher.launch(uri) }
                                .onFailure {
                                    Toast.makeText(context, "تعذّر فتح الكاميرا", Toast.LENGTH_SHORT).show()
                                }
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text("التقاط صورة")
                    }
                    EditTonalButton(onClick = { galleryLauncher.launch("image/*") }) {
                        Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.padding(horizontal = 4.dp))
                        Text("من المعرض")
                    }
                    if (form.imagePath != null) {
                        EditTonalButton(onClick = { form.imagePath = null }) { Text("إزالة") }
                    }
                }
            }
        }

        }
        // Sticky bottom zone (v4): the validation error line sits ABOVE
        // the attached deep-earth bar — always visible, never covered by
        // the bar (the dev.7 flag) — then the bar itself: delete (edit
        // mode) + the one amber save action.
        error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 10.dp)
            )
        }
        ArtisanBottomBar(Modifier.fillMaxWidth()) {
                if (isEdit) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error)
                            .clickable { showDeleteConfirm = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Delete, contentDescription = "حذف المنتج",
                            tint = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                }
                PrimaryButton(
                    text = if (isEdit) "حفظ التعديلات" else "حفظ المنتج",
                    icon = Icons.Filled.Save,
                    onClick = {
                        val hasVariants = form.variants.isNotEmpty()
                        val qty = Numbers.parseDecimal(form.quantityText)
                        when {
                            form.name.isBlank() -> {
                                error = "اسم المنتج مطلوب"
                                errorField = "name"
                                scope.launch { nameRequester.bringIntoView() }
                            }
                            !hasVariants && form.quantityText.isBlank() -> {
                                error = "أدخل الكمية"
                                errorField = "quantity"
                                scope.launch { quantityRequester.bringIntoView() }
                            }
                            // Unified entries (v1.3): a price counts only in
                            // its chosen mode — a typed lira figure, or a
                            // positive dollar peg. A blank (or zero) entry
                            // in either mode is a missing price.
                            !form.purchaseEntry.hasValue || !form.sellEntry.hasValue -> {
                                error = "أدخل سعر الشراء وسعر البيع"
                                errorField = "price"
                                scope.launch { priceRequester.bringIntoView() }
                            }
                            // dev.7 guard, kept: CREATE + $ mode + NO rate
                            // quote — the peg has no stored SYP to fall back
                            // to and cannot resolve, so the product would
                            // price at 0. Block it: type the lira price, or
                            // fetch the rate first. On EDIT the previously
                            // stored SYP is kept instead (resolvedSyp), so
                            // no guard is needed there.
                            !isEdit && rateQuote == null &&
                                (form.sellEntry.mode == PriceEntryMode.USD ||
                                    form.purchaseEntry.mode == PriceEntryMode.USD) -> {
                                error = "أدخل سعر الليرة أو اجلب سعر الصرف"
                                errorField = "price"
                                scope.launch { priceRequester.bringIntoView() }
                            }
                            (storedPurchase ?: 0.0) < 0 || (storedSell ?: 0.0) < 0 ||
                                (!hasVariants && qty < 0) -> {
                                error = "لا يمكن إدخال قيم سالبة"
                                if (!hasVariants && qty < 0) {
                                    errorField = "quantity"
                                    scope.launch { quantityRequester.bringIntoView() }
                                } else {
                                    errorField = "price"
                                    scope.launch { priceRequester.bringIntoView() }
                                }
                            }
                            form.variants.any { it.name.isBlank() } -> {
                                error = "أدخل اسم كل متغير أو احذفه"
                                val firstBlank = form.variants.indexOfFirst { it.name.isBlank() }
                                errorField = "variant:$firstBlank"
                                if (firstBlank >= 0) {
                                    val target = form.variants[firstBlank]
                                    target.expanded = true
                                    scope.launch { target.bringRequester.bringIntoView() }
                                }
                            }
                            else -> scope.launch {
                                val variantEntities = form.variants.map {
                                    it.toEntity(
                                        productId ?: 0L, form.displayUnit,
                                        rateQuote?.sellOld, rateQuote?.buyOld
                                    )
                                }
                                if (isEdit) {
                                    val base = form.existing ?: return@launch
                                    viewModel.saveExisting(
                                        base.copy(
                                            name = form.name.trim(), unit = form.unit,
                                            purchasePrice = storedPurchase ?: 0.0, sellPrice = storedSell ?: 0.0,
                                            imagePath = form.imagePath,
                                            barcode = form.barcode.trim().ifBlank { null },
                                            categoryId = form.categoryId,
                                            usdSellPrice = pegUsd,
                                            usdBuyPrice = pegBuyUsd
                                        ),
                                        if (hasVariants) null else qty,
                                        variantEntities
                                    )
                                } else {
                                    viewModel.saveNew(
                                        ProductEntity(
                                            name = form.name.trim(), unit = form.unit,
                                            purchasePrice = storedPurchase ?: 0.0, sellPrice = storedSell ?: 0.0,
                                            imagePath = form.imagePath,
                                            barcode = form.barcode.trim().ifBlank { null },
                                            categoryId = form.categoryId,
                                            usdSellPrice = pegUsd,
                                            usdBuyPrice = pegBuyUsd
                                        ),
                                        if (hasVariants) 0.0 else qty,
                                        variantEntities
                                    )
                                }
                                onDone()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
        }
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            continuous = false,
            onCode = { code -> form.barcode = code },
            onDismiss = { showBarcodeScanner = false }
        )
    }

    // Single-shot scan into one variant draft's barcode field (v1.6).
    scanTarget?.let { draft ->
        BarcodeScannerDialog(
            continuous = false,
            onCode = { code -> draft.barcode = code },
            onDismiss = { scanTarget = null }
        )
    }

    deletingDraft?.let { draft ->
        AppDialog(
            onDismissRequest = { deletingDraft = null },
            title = "حذف المتغير",
            message = "سيُحذف المتغير «${draft.name.ifBlank { "بدون اسم" }}» ومخزونه " +
                "(${Numbers.qty(Numbers.parseDecimal(draft.qtyText))}) نهائيًا عند حفظ المنتج. " +
                "فواتير البيع السابقة تبقى كما هي.",
            confirmText = "حذف",
            onConfirm = {
                form.variants.remove(draft)
                deletingDraft = null
            },
            kind = AppDialogKind.Danger
        )
    }

    if (showDeleteConfirm) {
        AppDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = "حذف المنتج",
            message = "سيتم حذف «${form.name}» وسجل مخزونه. فواتير البيع السابقة تبقى محفوظة كما هي. متأكد؟",
            confirmText = "حذف",
            onConfirm = {
                showDeleteConfirm = false
                container.soundManager.play(com.louay.storepos.util.SoundEvent.DELETE)
                scope.launch {
                    form.existing?.let { viewModel.delete(it) }
                    onDone()
                }
            },
            kind = AppDialogKind.Danger
        )
    }
}

// ---------------------------------------------------------------------------
// v4 screen-local primitives («Warm Artisan»): grouped WarmCard sections
// under the shared SectionHeader, the F form field (label above, filled
// sand, 20dp radius — spec §6 form, kept local because the dropdown
// anchors need readOnly/trailingIcon), and the sand pill button for
// secondary form actions.
// ---------------------------------------------------------------------------

/** Small section caption: Baloo SemiBold (labels only, no descriptions). */
@Composable
private fun EditSectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
        fontWeight = FontWeight.SemiBold
    )
}

/** A titled form group: shared SectionHeader + WarmCard with 18dp inner padding. */
@Composable
private fun EditSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(title)
        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(18.dp),
            content = content
        )
    }
}

/**
 * Form field, v4 form (spec §6): the label sits ABOVE the field in Baloo
 * SemiBold brown; the field is filled sand (surfaceContainer) at 20dp
 * radius with NO outline. Same call shape as the v3 local field.
 */
@Composable
private fun EditField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    readOnly: Boolean = false,
    trailingIcon: @Composable (() -> Unit)? = null,
    // 1.5-B: error state + supporting text for scroll-to-first-error.
    isError: Boolean = false,
    supportingText: String? = null
) {
    Column(modifier = modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = ThmanyahFamily),
            fontWeight = FontWeight.SemiBold,
            color = if (isError) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            readOnly = readOnly,
            trailingIcon = trailingIcon,
            isError = isError,
            supportingText = if (supportingText != null) {
                {
                    Text(
                        supportingText,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else null,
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

/** Sand pill button for secondary form actions (photo, scan, add). */
@Composable
private fun EditTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.height(48.dp).animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Button),
        interactionSource = interaction,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        content = { content() }
    )
}
