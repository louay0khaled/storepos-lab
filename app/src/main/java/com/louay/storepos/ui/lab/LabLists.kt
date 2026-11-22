package com.louay.storepos.ui.lab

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.louay.storepos.AppContainer
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.util.Currency
import com.louay.storepos.util.Numbers

/**
 * The three list screens of the lab (inventory, invoices, debts) — same
 * repository flows as the shipped app, three bodies chosen by [design]:
 * EXPRESSIVE = roomy cards, SQUARE = flat divided rows, FAMILIAR =
 * chat-style rows. Read-mostly by design: the lab judges look and flow,
 * editing stays in the full app until a direction is approved.
 */

@Composable
fun LabInventoryScreen(container: AppContainer, design: LabDesign) {
    val products by container.storeRepository.observeProductsWithStock()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    var query by remember { mutableStateOf("") }
    val shown = remember(products, query) {
        if (query.isBlank()) products
        else products.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        LabListSearch(query, { query = it }, "دوّر في البضاعة")
        when (design) {
            LabDesign.EXPRESSIVE -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(shown, key = { it.id }) { product ->
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, shadowElevation = 1.dp) {
                        Column(Modifier.padding(14.dp)) {
                            Text(product.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
                            Text(
                                labMoney(Currency.effectiveSellPrice(product, null, null)),
                                style = LabPriceStyle, color = MaterialTheme.colorScheme.primary
                            )
                            StockLine(product.quantity)
                        }
                    }
                }
            }
            LabDesign.SQUARE -> LazyColumn {
                items(shown, key = { it.id }) { product ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(product.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Column(horizontalAlignment = Alignment.End) {
                            Text(labMoney(Currency.effectiveSellPrice(product, null, null)), fontWeight = FontWeight.ExtraBold)
                            StockLine(product.quantity)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
            LabDesign.FAMILIAR -> LazyColumn {
                items(shown, key = { it.id }) { product ->
                    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(product.name.take(1), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(product.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StockLine(product.quantity)
                            }
                            Text(labMoney(Currency.effectiveSellPrice(product, null, null)), fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LabInvoicesScreen(container: AppContainer, design: LabDesign) {
    val invoices by container.salesRepository.observeInvoices()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        if (invoices.isEmpty()) {
            item { EmptyNote("لا فواتير بعد — أول بيعة من شاشة البيع بتظهر هون.") }
        }
        items(invoices, key = { it.id }) { invoice ->
            val card = design != LabDesign.SQUARE
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = if (card) MaterialTheme.shapes.large else MaterialTheme.shapes.extraSmall,
                shadowElevation = if (card) 1.dp else 0.dp,
                modifier = Modifier.padding(horizontal = if (card) 12.dp else 0.dp, vertical = 5.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(invoice.serial, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            PaymentModes.label(invoice.paymentMode),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp
                        )
                        Spacer(Modifier.weight(1f))
                        Text(Numbers.formatDate(invoice.createdAt), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(invoice.customerName.ifBlank { "زبون نقدي" }, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(labMoney(invoice.total), fontWeight = FontWeight.ExtraBold)
                    }
                    if (invoice.remaining > 0.001) {
                        Text(
                            "بقي عليه: ${labMoney(invoice.remaining)}",
                            color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (!card) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}

@Composable
fun LabCustomersScreen(container: AppContainer, design: LabDesign) {
    val balances by container.salesRepository.observeCustomerBalances()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val debtors = remember(balances) { balances.filter { it.balance > 0.001 } }
    val totalDebt = remember(debtors) { debtors.sumOf { it.balance } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.padding(14.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("مجموع الديون برا", color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(labMoney(totalDebt), style = LabPriceStyle, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 26.sp)
                Text("${debtors.size} زبون عليه دين", color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        LazyColumn {
            if (balances.isEmpty()) {
                item { EmptyNote("لا زبائن بعد.") }
            }
            items(balances, key = { it.customerId }) { row ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = if (design == LabDesign.SQUARE) MaterialTheme.shapes.extraSmall else MaterialTheme.shapes.large,
                    shadowElevation = if (design == LabDesign.SQUARE) 0.dp else 1.dp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(row.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        when {
                            row.balance > 0.001 -> Text(
                                "عليه ${labMoney(row.balance)}",
                                color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.ExtraBold
                            )
                            row.balance < -0.001 -> Text(
                                "إلو ${labMoney(-row.balance)}",
                                color = Color(0xFF0E7A3D), fontWeight = FontWeight.ExtraBold
                            )
                            else -> Text("خالص", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (design == LabDesign.SQUARE) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }
}

@Composable
private fun StockLine(quantity: Double) {
    Text(
        if (quantity <= 0.0) "نفدت الكمية" else "المتبقي: ${Numbers.qty(quantity)}",
        color = if (quantity <= 0.0) MaterialTheme.colorScheme.error
        else MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp
    )
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(28.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun LabListSearch(query: String, onQuery: (String) -> Unit, hint: String) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        placeholder = { Text(hint) },
        singleLine = true,
        shape = MaterialTheme.shapes.large
    )
}
