package com.louay.storepos.ui.lab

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.ProductVariantEntity
import com.louay.storepos.data.local.ProductWithStock
import com.louay.storepos.data.repo.CartLine
import com.louay.storepos.ui.pos.PosViewModel
import com.louay.storepos.util.Currency
import com.louay.storepos.util.Numbers
import kotlinx.coroutines.launch

/**
 * The lab POS: ONE engine ([PosViewModel] + SalesRepository checkout,
 * untouched), three bodies. Cash sale is two taps in every body:
 * product tap → «إتمام نقدي». Debt sale lives in the cart sheet
 * (customer picker → CREDIT checkout) in all three.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabPosScreen(container: AppContainer, design: LabDesign) {
    val posVm: PosViewModel = viewModel(factory = viewModelFactory {
        initializer { PosViewModel(container.storeRepository, container.salesRepository) }
    })
    val allProducts by posVm.products.collectAsStateWithLifecycle()
    val products by posVm.visibleProducts.collectAsStateWithLifecycle()
    val customers by posVm.customers.collectAsStateWithLifecycle()
    val categories by posVm.categories.collectAsStateWithLifecycle()
    val allVariants by posVm.variants.collectAsStateWithLifecycle()
    val categoryFilter by posVm.categoryFilter.collectAsStateWithLifecycle()
    val cart by posVm.cart.collectAsStateWithLifecycle()
    val total by posVm.cartTotal.collectAsStateWithLifecycle()
    val itemCount by posVm.cartItemCount.collectAsStateWithLifecycle()
    val query by posVm.query.collectAsStateWithLifecycle()

    val theme = labTheme(design)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var cartSheet by remember { mutableStateOf(false) }
    var customerPicker by remember { mutableStateOf(false) }
    var variantProduct by remember { mutableStateOf<ProductWithStock?>(null) }

    fun announce(result: Result<Long>) {
        scope.launch {
            snackbar.showSnackbar(
                if (result.isSuccess) "تم البيع بنجاح"
                else "فشل البيع: ${result.exceptionOrNull()?.message ?: "خطأ غير معروف"}"
            )
        }
    }

    fun cashCheckout() {
        if (cart.isEmpty()) return
        posVm.checkout(null, PaymentModes.FULL, total, onResult = { announce(it) })
    }

    fun onProductTap(product: ProductWithStock) {
        if (product.hasVariants) variantProduct = product else posVm.addOne(product)
    }

    Box(Modifier.fillMaxSize()) {
        when (design) {
            LabDesign.EXPRESSIVE -> ExpressivePos(
                products, categories, categoryFilter, query,
                onQuery = { posVm.query.value = it },
                onCategory = { posVm.categoryFilter.value = it },
                onTap = ::onProductTap,
                cartCount = itemCount, total = total,
                onCash = ::cashCheckout,
                onOpenCart = { cartSheet = true }
            )
            LabDesign.SQUARE -> SquarePos(
                products, categories, categoryFilter, query,
                onQuery = { posVm.query.value = it },
                onCategory = { posVm.categoryFilter.value = it },
                onTap = ::onProductTap,
                cart = cart, total = total,
                onCash = ::cashCheckout,
                onOpenCart = { cartSheet = true },
                onCredit = { customerPicker = true }
            )
            LabDesign.FAMILIAR -> FamiliarPos(
                products, query,
                onQuery = { posVm.query.value = it },
                onTap = ::onProductTap,
                cartCount = itemCount, total = total,
                onCash = ::cashCheckout,
                onOpenCart = { cartSheet = true }
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
    }

    if (cartSheet) {
        ModalBottomSheet(onDismissRequest = { cartSheet = false }) {
            CartSheetContent(
                cart = cart,
                total = total,
                payColor = theme.payColor,
                productOf = { id -> allProducts.firstOrNull { it.id == id } },
                variantOf = { id -> allVariants.firstOrNull { it.id == id } },
                stepOf = { p -> posVm.stepFor(p.unit) },
                onSetQty = { p, v, q -> posVm.setQuantity(p, v, q) },
                onRemove = { line -> posVm.removeLine(line.productId, line.variantId) },
                onClear = { posVm.clearCart() },
                onCash = { cartSheet = false; cashCheckout() },
                onCredit = { cartSheet = false; customerPicker = true }
            )
        }
    }

    if (customerPicker) {
        CustomerPickerDialog(
            customers = customers,
            onDismiss = { customerPicker = false },
            onPick = { customer ->
                customerPicker = false
                if (cart.isNotEmpty()) {
                    posVm.checkout(customer, PaymentModes.CREDIT, 0.0, onResult = { announce(it) })
                }
            }
        )
    }

    variantProduct?.let { product ->
        VariantPickerDialog(
            product = product,
            variants = allVariants.filter { it.productId == product.id },
            onDismiss = { variantProduct = null },
            onPick = { variant ->
                variantProduct = null
                posVm.addOne(product, variant)
            }
        )
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
private fun LabSearch(
    query: String,
    onQuery: (String) -> Unit,
    hint: String = "دوّر على صنف أو باركود"
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        shape = MaterialTheme.shapes.large
    )
}

@Composable
private fun CategoryChips(
    categories: List<com.louay.storepos.data.local.CategoryEntity>,
    selected: Long?,
    onSelect: (Long?) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            FilterChip(
                selected = selected == null,
                onClick = { onSelect(null) },
                label = { Text("الكل") }
            )
        }
        items(categories, key = { it.id }) { category ->
            FilterChip(
                selected = selected == category.id,
                onClick = { onSelect(category.id) },
                label = { Text(category.name) }
            )
        }
    }
}

@Composable
private fun CartSheetContent(
    cart: List<CartLine>,
    total: Double,
    payColor: Color,
    productOf: (Long) -> ProductWithStock?,
    variantOf: (Long?) -> ProductVariantEntity?,
    stepOf: (ProductWithStock) -> Double,
    onSetQty: (ProductWithStock, ProductVariantEntity?, Double) -> Unit,
    onRemove: (CartLine) -> Unit,
    onClear: () -> Unit,
    onCash: () -> Unit,
    onCredit: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("سلة البيع", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.weight(1f))
            if (cart.isNotEmpty()) {
                TextButton(onClick = onClear) { Text("إفراغ") }
            }
        }
        if (cart.isEmpty()) {
            Text(
                "السلة فارغة — المس أي صنف ليُضاف هنا.",
                modifier = Modifier.padding(vertical = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(Modifier.height(320.dp)) {
                items(cart, key = { it.productId to it.variantId }) { line ->
                    val product = productOf(line.productId)
                    val variant = variantOf(line.variantId)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(line.displayName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(labMoney(line.lineTotal), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = {
                            if (product != null) onSetQty(product, variant, line.quantity - (product?.let(stepOf) ?: 1.0))
                        }) { Icon(Icons.Filled.Remove, contentDescription = "إنقاص") }
                        Text(Numbers.qty(line.quantity), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        IconButton(onClick = {
                            if (product != null) onSetQty(product, variant, line.quantity + (product?.let(stepOf) ?: 1.0))
                        }) { Icon(Icons.Filled.Add, contentDescription = "زيادة") }
                        IconButton(onClick = { onRemove(line) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("المجموع", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Text(labMoney(total), style = LabPriceStyle, color = payColor)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onCash,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                colors = ButtonDefaults.buttonColors(containerColor = payColor),
                shape = MaterialTheme.shapes.large
            ) { Text("بيع نقدي", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onCredit,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.large
            ) { Text("على الحساب (دين)", fontSize = 17.sp) }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun CustomerPickerDialog(
    customers: List<CustomerEntity>,
    onDismiss: () -> Unit,
    onPick: (CustomerEntity) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اختر الزبون") },
        text = {
            if (customers.isEmpty()) {
                Text("لا زبائن بعد — أضف زبونًا من النسخة الكاملة أولًا.")
            } else {
                LazyColumn(Modifier.height(320.dp)) {
                    items(customers, key = { it.id }) { customer ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(customer) }
                                .padding(vertical = 12.dp)
                        ) {
                            Column {
                                Text(customer.name, fontWeight = FontWeight.Bold)
                                if (customer.phone.isNotBlank()) {
                                    Text(customer.phone, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun VariantPickerDialog(
    product: ProductWithStock,
    variants: List<ProductVariantEntity>,
    onDismiss: () -> Unit,
    onPick: (ProductVariantEntity) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(product.name) },
        text = {
            LazyColumn(Modifier.height(280.dp)) {
                items(variants, key = { it.id }) { variant ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(variant) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(variant.name, fontWeight = FontWeight.Bold)
                            Text(
                                "المتبقي: ${Numbers.qty(variant.quantity)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            labMoney(Currency.effectiveSellPrice(product, variant, null)),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

private fun priceOf(product: ProductWithStock): Double =
    Currency.effectiveSellPrice(product, null, null)

// ---------------------------------------------------------------- EXPRESSIVE

@Composable
private fun ExpressivePos(
    products: List<ProductWithStock>,
    categories: List<com.louay.storepos.data.local.CategoryEntity>,
    categoryFilter: Long?,
    query: String,
    onQuery: (String) -> Unit,
    onCategory: (Long?) -> Unit,
    onTap: (ProductWithStock) -> Unit,
    cartCount: Int,
    total: Double,
    onCash: () -> Unit,
    onOpenCart: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LabSearch(query, onQuery)
        CategoryChips(categories, categoryFilter, onCategory)
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(products, key = { it.id }) { product ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    modifier = Modifier.clickable { onTap(product) }
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Box(
                            Modifier.fillMaxWidth().height(58.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                product.name.take(1),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(product.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
                        Text(labMoney(priceOf(product)), style = LabPriceStyle, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "المتبقي: ${Numbers.qty(product.quantity)}",
                            color = if (product.quantity <= 0.0) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("$cartCount صنف في السلة", color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(labMoney(total), style = LabPriceStyle, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                OutlinedButton(onClick = onOpenCart, enabled = cartCount > 0) { Text("السلة") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onCash,
                    enabled = cartCount > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = labTheme(LabDesign.EXPRESSIVE).payColor)
                ) { Text("إتمام نقدي", fontWeight = FontWeight.ExtraBold) }
            }
        }
    }
}

// ---------------------------------------------------------------- SQUARE

private val SquareStripColors = listOf(
    Color(0xFF1D6FB8), Color(0xFF0E7A3D), Color(0xFFB85A1A), Color(0xFF7A4FA3),
    Color(0xFF0F766E), Color(0xFFB3261E), Color(0xFF8A6D1A), Color(0xFF38618C)
)

@Composable
private fun SquarePos(
    products: List<ProductWithStock>,
    categories: List<com.louay.storepos.data.local.CategoryEntity>,
    categoryFilter: Long?,
    query: String,
    onQuery: (String) -> Unit,
    onCategory: (Long?) -> Unit,
    onTap: (ProductWithStock) -> Unit,
    cart: List<CartLine>,
    total: Double,
    onCash: () -> Unit,
    onOpenCart: () -> Unit,
    onCredit: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LabSearch(query, onQuery)
        CategoryChips(categories, categoryFilter, onCategory)
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(products, key = { it.id }) { product ->
                val strip = SquareStripColors[((product.categoryId ?: 0L) % SquareStripColors.size).toInt()]
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable { onTap(product) }
                ) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(6.dp).background(strip))
                        Column(Modifier.padding(9.dp)) {
                            Text(product.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
                            Text(labMoney(priceOf(product)), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            Text(
                                "بقي ${Numbers.qty(product.quantity)}",
                                fontSize = 11.sp,
                                color = if (product.quantity <= 0.0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                if (cart.isEmpty()) {
                    Text(
                        "السلة فارغة — المس صنفًا للبيع",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                } else {
                    Text(
                        cart.takeLast(2).joinToString("  •  ") { "${it.displayName} ×${Numbers.qty(it.quantity)}" },
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("المجموع", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(labMoney(total), style = LabPriceStyle, color = labTheme(LabDesign.SQUARE).payColor)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onOpenCart) { Text("السلة") }
                        TextButton(onClick = onCredit) { Text("على الحساب") }
                    }
                }
                Button(
                    onClick = onCash,
                    enabled = cart.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(60.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = labTheme(LabDesign.SQUARE).payColor),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        if (cart.isEmpty()) "دفع نقدي" else "دفع نقدي — ${labMoney(total)}",
                        fontSize = 19.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- FAMILIAR

@Composable
private fun FamiliarPos(
    products: List<ProductWithStock>,
    query: String,
    onQuery: (String) -> Unit,
    onTap: (ProductWithStock) -> Unit,
    cartCount: Int,
    total: Double,
    onCash: () -> Unit,
    onOpenCart: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LabSearch(query, onQuery, hint = "دوّر على صنف")
        LazyColumn(Modifier.weight(1f)) {
            items(products, key = { it.id }) { product ->
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), shape = MaterialTheme.shapes.medium) {
                    Row(
                        Modifier.fillMaxWidth().clickable { onTap(product) }.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                product.name.take(1),
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(product.name, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${labMoney(priceOf(product))}  •  بقي ${Numbers.qty(product.quantity)}",
                                color = if (product.quantity <= 0.0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                            Icon(
                                Icons.Filled.Add, contentDescription = "أضف للبيع",
                                tint = Color.White, modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("المجموع", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(labMoney(total), style = LabPriceStyle, color = labTheme(LabDesign.FAMILIAR).payColor)
                }
                IconButton(onClick = onOpenCart, enabled = cartCount > 0) {
                    BadgedBox(badge = { if (cartCount > 0) Badge { Text("$cartCount") } }) {
                        Icon(Icons.Filled.ShoppingCart, contentDescription = "السلة")
                    }
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = onCash,
                    enabled = cartCount > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = labTheme(LabDesign.FAMILIAR).payColor),
                    shape = MaterialTheme.shapes.extraLarge
                ) { Text("بيع نقدي", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp) }
            }
        }
    }
}
