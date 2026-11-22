package com.louay.storepos.ui.designsystem

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.louay.storepos.data.local.CustomerEntity
import com.louay.storepos.data.local.ProductWithStock
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.RateQuote

/**
 * Design-system facade — COMPOSITES (cards, headers, money display,
 * price entry, POS tile, quantity editor, customer form). Delegation
 * wrappers over ui.components — see Primitives.kt for the contract.
 */

import com.louay.storepos.ui.components.WarmCard as ComponentsWarmCard
import com.louay.storepos.ui.components.PremiumCard as ComponentsPremiumCard
import com.louay.storepos.ui.components.SectionHeader as ComponentsSectionHeader
import com.louay.storepos.ui.components.LargeTitle as ComponentsLargeTitle
import com.louay.storepos.ui.components.SearchPill as ComponentsSearchPill
import com.louay.storepos.ui.components.SegmentedGroup as ComponentsSegmentedGroup
import com.louay.storepos.ui.components.StatTile as ComponentsStatTile
import com.louay.storepos.ui.components.MoneyText as ComponentsMoneyText
import com.louay.storepos.ui.components.MoneyHero as ComponentsMoneyHero
import com.louay.storepos.ui.components.ProductImage as ComponentsProductImage
import com.louay.storepos.ui.components.LogoImage as ComponentsLogoImage
import com.louay.storepos.ui.components.ArtisanHeaderBand as ComponentsArtisanHeaderBand
import com.louay.storepos.ui.components.ArtisanBottomBar as ComponentsArtisanBottomBar
import com.louay.storepos.ui.components.FloatingBar as ComponentsFloatingBar
import com.louay.storepos.ui.components.UnifiedPriceField as ComponentsUnifiedPriceField
import com.louay.storepos.ui.components.CustomerFormDialog as ComponentsCustomerFormDialog
import com.louay.storepos.ui.components.PosProductTile as ComponentsPosProductTile
import com.louay.storepos.ui.components.PosProductTileCompact as ComponentsPosProductTileCompact
import com.louay.storepos.ui.components.PosSearchResultRow as ComponentsPosSearchResultRow
import com.louay.storepos.ui.components.PosTileStepper as ComponentsPosTileStepper
import com.louay.storepos.ui.components.QuantityEditorDialog as ComponentsQuantityEditorDialog
import com.louay.storepos.ui.components.TappableQuantityText as ComponentsTappableQuantityText

@Composable
fun WarmCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) = ComponentsWarmCard(modifier = modifier, onClick = onClick, contentPadding = contentPadding, content = content)

@Composable
fun PremiumCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) = ComponentsPremiumCard(modifier = modifier, onClick = onClick, content = content)

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) = ComponentsSectionHeader(title = title, modifier = modifier, actionLabel = actionLabel, onAction = onAction)

@Composable
fun LargeTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) = ComponentsLargeTitle(title = title, modifier = modifier, subtitle = subtitle, actions = actions)

@Composable
fun SearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "بحث",
    onScan: (() -> Unit)? = null
) = ComponentsSearchPill(value = value, onValueChange = onValueChange, modifier = modifier, placeholder = placeholder, onScan = onScan)

@Composable
fun SegmentedGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) = ComponentsSegmentedGroup(options = options, selectedIndex = selectedIndex, onSelect = onSelect, modifier = modifier)

@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    icon: ImageVector? = null
) = ComponentsStatTile(label = label, value = value, modifier = modifier, tint = tint, icon = icon)

@Composable
fun MoneyText(
    value: Double,
    unit: DisplayUnit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = Color.Unspecified
) = ComponentsMoneyText(value = value, unit = unit, modifier = modifier, style = style, color = color)

@Composable
fun MoneyHero(
    value: Double,
    unit: DisplayUnit,
    modifier: Modifier = Modifier,
    size: TextUnit = 40.sp,
    color: Color = Color.Unspecified
) = ComponentsMoneyHero(value = value, unit = unit, modifier = modifier, size = size, color = color)

@Composable
fun ProductImage(
    path: String?,
    modifier: Modifier = Modifier,
    placeholderIcon: ImageVector
) = ComponentsProductImage(path = path, modifier = modifier, placeholderIcon = placeholderIcon)

@Composable
fun LogoImage(
    path: String,
    modifier: Modifier = Modifier,
    maxSizePx: Int = 256
) = ComponentsLogoImage(path = path, modifier = modifier, maxSizePx = maxSizePx)

@Composable
fun ArtisanHeaderBand(modifier: Modifier = Modifier) = ComponentsArtisanHeaderBand(modifier = modifier)

@Composable
fun ArtisanBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) = ComponentsArtisanBottomBar(modifier = modifier, content = content)

@Composable
fun FloatingBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) = ComponentsFloatingBar(modifier = modifier, content = content)

@Composable
fun UnifiedPriceField(
    state: PriceEntryState,
    label: String,
    usdEnabled: Boolean,
    rateQuote: RateQuote?,
    isSell: Boolean,
    displayUnit: DisplayUnit,
    modifier: Modifier = Modifier,
    onChanged: () -> Unit = {}
) = ComponentsUnifiedPriceField(state = state, label = label, usdEnabled = usdEnabled, rateQuote = rateQuote, isSell = isSell, displayUnit = displayUnit, modifier = modifier, onChanged = onChanged)

@Composable
fun CustomerFormDialog(
    initial: CustomerEntity?,
    onDismiss: () -> Unit,
    onSave: (CustomerEntity) -> Unit,
    onDelete: (() -> Unit)? = null,
    requirePhone: Boolean = false
) = ComponentsCustomerFormDialog(initial = initial, onDismiss = onDismiss, onSave = onSave, onDelete = onDelete, requirePhone = requirePhone)

@Composable
fun PosProductTile(
    product: ProductWithStock,
    rateQuote: RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    inCartQty: Double,
    onTap: () -> Unit,
    onPlus: () -> Unit,
    onMinus: () -> Unit,
    onQtyTap: () -> Unit,
    modifier: Modifier = Modifier
) = ComponentsPosProductTile(product = product, rateQuote = rateQuote, displayUnit = displayUnit, inCartQty = inCartQty, onTap = onTap, onPlus = onPlus, onMinus = onMinus, onQtyTap = onQtyTap, modifier = modifier)

@Composable
fun PosProductTileCompact(
    product: ProductWithStock,
    rateQuote: RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    inCartQty: Double,
    onTap: () -> Unit,
    onPlus: () -> Unit,
    onMinus: () -> Unit,
    onQtyTap: () -> Unit,
    modifier: Modifier = Modifier
) = ComponentsPosProductTileCompact(product = product, rateQuote = rateQuote, displayUnit = displayUnit, inCartQty = inCartQty, onTap = onTap, onPlus = onPlus, onMinus = onMinus, onQtyTap = onQtyTap, modifier = modifier)

@Composable
fun PosSearchResultRow(
    product: ProductWithStock,
    rateQuote: RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    inCartQty: Double,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) = ComponentsPosSearchResultRow(product = product, rateQuote = rateQuote, displayUnit = displayUnit, inCartQty = inCartQty, onTap = onTap, modifier = modifier)

@Composable
fun PosTileStepper(
    quantity: Double,
    unit: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onQtyTap: () -> Unit,
    modifier: Modifier = Modifier
) = ComponentsPosTileStepper(quantity = quantity, unit = unit, onMinus = onMinus, onPlus = onPlus, onQtyTap = onQtyTap, modifier = modifier)

@Composable
fun QuantityEditorDialog(
    initial: Double,
    unit: String,
    maxQuantity: Double?,
    decimal: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) = ComponentsQuantityEditorDialog(initial = initial, unit = unit, maxQuantity = maxQuantity, decimal = decimal, onDismiss = onDismiss, onConfirm = onConfirm)

@Composable
fun TappableQuantityText(
    quantity: Double,
    unit: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    color: Color = Color.Unspecified
) = ComponentsTappableQuantityText(quantity = quantity, unit = unit, onClick = onClick, modifier = modifier, style = style, color = color)
