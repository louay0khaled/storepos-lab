package com.louay.storepos.ui.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType

/**
 * Design-system facade — PRIMITIVES (buttons, fields, chips, badges).
 *
 * 1.5 Stage C: app code imports the design system from
 * `ui.designsystem`, never from `ui.components` directly. These are
 * delegation wrappers over the existing, proven components (the Warm
 * Artisan implementations stay in ui.components); the facade is where
 * the system's public contract lives, so a future implementation swap
 * (e.g. real Material 3 Expressive when it stabilizes) touches one
 * package. Signatures are identical to the wrapped components.
 */

import com.louay.storepos.ui.components.GradientButton as ComponentsGradientButton
import com.louay.storepos.ui.components.PrimaryButton as ComponentsPrimaryButton
import com.louay.storepos.ui.components.SecondaryButton as ComponentsSecondaryButton
import com.louay.storepos.ui.components.DangerButton as ComponentsDangerButton
import com.louay.storepos.ui.components.SandButton as ComponentsSandButton
import com.louay.storepos.ui.components.TonalButton as ComponentsTonalButton
import com.louay.storepos.ui.components.TertiaryTextButton as ComponentsTertiaryTextButton
import com.louay.storepos.ui.components.IconActionButton as ComponentsIconActionButton
import com.louay.storepos.ui.components.AddButton as ComponentsAddButton
import com.louay.storepos.ui.components.PremiumTextField as ComponentsPremiumTextField
import com.louay.storepos.ui.components.MoneyChip as ComponentsMoneyChip
import com.louay.storepos.ui.components.StatusBadge as ComponentsStatusBadge
import com.louay.storepos.ui.components.StockChip as ComponentsStockChip
import com.louay.storepos.ui.components.KindBadge as ComponentsKindBadge
import com.louay.storepos.ui.components.BalanceChip as ComponentsBalanceChip

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) = ComponentsGradientButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled, icon = icon)

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) = ComponentsPrimaryButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled, icon = icon)

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) = ComponentsSecondaryButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled, icon = icon)

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) = ComponentsDangerButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled, icon = icon)

@Composable
fun SandButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) = ComponentsSandButton(text = text, onClick = onClick, modifier = modifier, icon = icon, enabled = enabled)

@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) = ComponentsTonalButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled, icon = icon)

@Composable
fun TertiaryTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) = ComponentsTertiaryTextButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled)

@Composable
fun IconActionButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true
) = ComponentsIconActionButton(icon = icon, contentDescription = contentDescription, onClick = onClick, modifier = modifier, selected = selected, enabled = enabled)

@Composable
fun AddButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) = ComponentsAddButton(onClick = onClick, modifier = modifier, enabled = enabled)

@Composable
fun PremiumTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    supportingText: String? = null,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = true,
    isPassword: Boolean = false
) = ComponentsPremiumTextField(value = value, onValueChange = onValueChange, label = label, modifier = modifier, keyboardType = keyboardType, isError = isError, supportingText = supportingText, leadingIcon = leadingIcon, singleLine = singleLine, isPassword = isPassword)

@Composable
fun MoneyChip(text: String, debt: Boolean = false, settled: Boolean = false) = ComponentsMoneyChip(text = text, debt = debt, settled = settled)

@Composable
fun StatusBadge(quantity: Double, threshold: Double = 5.0) = ComponentsStatusBadge(quantity = quantity, threshold = threshold)

@Composable
fun StockChip(quantity: Double, unit: String, modifier: Modifier = Modifier, threshold: Double = 5.0) = ComponentsStockChip(quantity = quantity, unit = unit, modifier = modifier, threshold = threshold)

@Composable
fun KindBadge(text: String, purchase: Boolean, modifier: Modifier = Modifier) = ComponentsKindBadge(text = text, purchase = purchase, modifier = modifier)

@Composable
fun BalanceChip(
    text: String,
    modifier: Modifier = Modifier,
    debt: Boolean = false,
    settled: Boolean = false
) = ComponentsBalanceChip(text = text, modifier = modifier, debt = debt, settled = settled)
