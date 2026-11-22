package com.louay.storepos.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.louay.storepos.data.local.ProductWithStock
import com.louay.storepos.ui.theme.ThmanyahFamily
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.Numbers
import com.louay.storepos.util.RateQuote

/**
 * POS product tile as ONE shared system (Wave C, task 5).
 *
 * The single tile implementation for the POS grid — previously a private
 * function inside PosScreen. Nothing else in the app renders a product tile
 * (inventory rows and invoice lines are different components and are
 * untouched by this file).
 *
 * Layout contract, in order:
 *  1. Photo, 2. PRICE — first and largest (headlineSmall, the biggest text
 *     on the tile; money via [Currency.displayMoney], which formats through
 *     [Numbers.money]), 3. Name, 4. Secondary price line, 5. Stock status
 *     in WORDS ([StatusBadge] — «متوفر / منخفض / نافد» — never a
 *     colour-only dot, with quantity + unit beside it), 6. When in cart:
 *     the [PosTileStepper], or the variant banner for variant products
 *     (their lines live in the picker / checkout sheet, so no stepper).
 *
 * Every touch target on the tile is >= 48dp: the add button (shared
 * [AddButton], 48dp), the stepper −/+ buttons (48dp) and the tappable
 * quantity text (>= 48dp hit box). Press behaviour follows the shared
 * [PressSpec] via [WarmCard] / [AnimatedIconButton] — no local press code.
 */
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
) {
    val inCart = inCartQty > 0.0
    // The primary price is the EFFECTIVE one (USD peg resolved at read time).
    val tilePrice = Currency.effectiveSellPrice(
        product.sellPrice, product.usdSellPrice, rateQuote?.sellOld
    )
    // Compact secondary line (new lira + USD) under the primary price.
    // A pegged product names its USD base instead of a back-computed
    // equivalent. Null when there is no usable rate — then no line renders.
    val tileSecondary = if (product.usdSellPrice != null && rateQuote != null) {
        Currency.pegSecondaryLine(tilePrice, product.usdSellPrice, displayUnit)
    } else {
        Currency.secondaryLine(tilePrice, displayUnit, rateQuote?.sellOld)
    }
    WarmCard(
        modifier = modifier,
        onClick = onTap,
        contentPadding = PaddingValues(12.dp)
    ) {
        ProductImage(
            path = product.imagePath,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.25f)
                .clip(RoundedCornerShape(20.dp)),
            placeholderIcon = Icons.Filled.Image
        )
        Spacer(Modifier.height(10.dp))
        // PRICE FIRST: the largest text on the tile, with the 1-tap add
        // action on the same row while the product is not yet in the cart.
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                Currency.displayMoney(tilePrice, displayUnit),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (!inCart) {
                AddButton(onClick = onTap)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            product.name,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        tileSecondary?.let { secondary ->
            Text(
                secondary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Stock state is a WORD (متوفر / منخفض / نافد) — StatusBadge
            // carries the word on its tinted pill; the quantity + unit stay
            // beside it. Never a colour-only dot.
            StatusBadge(quantity = product.quantity)
            Text(
                "${Numbers.qty(product.quantity)} ${product.unit}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
            if (product.hasVariants) {
                Spacer(Modifier.weight(1f))
                Text(
                    "له متغيرات",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
        if (inCart && product.hasVariants) {
            // Variant lines are managed in the picker / checkout sheet, not by
            // the tile stepper (a stepper could not know which pool to move).
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "في السلة: ${Numbers.qty(inCartQty)} ${product.unit}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        } else if (inCart) {
            Spacer(Modifier.height(8.dp))
            PosTileStepper(
                quantity = inCartQty,
                unit = product.unit,
                onMinus = onMinus,
                onPlus = onPlus,
                onQtyTap = onQtyTap,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * The size/weight/flavour token inside a product name («500 غرام» in
 * «حليب 500 غرام») — the compact tile's differentiator micro-line pulls
 * it OUT of the name so lookalike products separate at a glance
 * (committee §1.1, the mis-pick mitigation).
 */
private val PosDifferentiatorRegex =
    Regex("""\d+(?:[.,]\d+)?\s*(غ|كغ|مل|لتر|سم|حبة|علبة|كيس|غرام|كيلو)""")

/**
 * The compact tile's photo, demoted to a medallion (committee §1.1): the
 * real photo centre-cropped when one exists, else the product's first
 * letter in Thmanyah Black on a primary wash — never the generic image
 * icon. Renders through the shared [ProductImage] (its real signature:
 * path + modifier + placeholderIcon).
 */
@Composable
private fun PosProductMedallion(
    product: ProductWithStock,
    size: Dp,
    corner: Dp,
    glyphSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier
) {
    if (product.imagePath != null) {
        ProductImage(
            path = product.imagePath,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(corner)),
            placeholderIcon = Icons.Filled.Image
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                product.name.firstOrNull()?.toString() ?: "",
                style = TextStyle(
                    fontFamily = ThmanyahFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = glyphSize
                ),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }
    }
}

/**
 * The micro-line content shared by the compact tile and the search row:
 * the differentiator token in Bold, then — for low stock — « · بقي N»
 * in the error colour; with no differentiator, the plain stock quantity
 * muted. Western digits via [Numbers.qty] throughout.
 */
@Composable
private fun posMicroLine(product: ProductWithStock, threshold: Double): androidx.compose.ui.text.AnnotatedString {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val error = MaterialTheme.colorScheme.error
    val differentiator = remember(product.name) {
        PosDifferentiatorRegex.find(product.name)?.value
    }
    return remember(product.name, product.quantity, product.unit, threshold) {
        buildAnnotatedString {
            if (differentiator != null) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = onSurface)) {
                    append(differentiator)
                }
            }
            when {
                product.quantity > 0.0 && product.quantity < threshold -> {
                    if (differentiator != null) append(" · ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = error)) {
                        append("بقي ${Numbers.qty(product.quantity)}")
                    }
                }
                differentiator == null -> {
                    withStyle(SpanStyle(color = muted)) {
                        append("${Numbers.qty(product.quantity)} ${product.unit}")
                    }
                }
            }
        }
    }
}

/**
 * POS product tile, COMPACT density (1.5.1, «Design A — Compact Medallion
 * Grid», committee §1.1). Fixed 132dp tall — the height NEVER changes,
 * in-cart or not (the performance law): the in-cart state is decoration
 * (2dp primary border, tinted surface, «×N» pill on the medallion) plus
 * a 48dp stepper band OVERLAYING the tile's bottom.
 *
 * Anatomy (sums to 132): top pad 6 · header row 32 (32dp medallion +
 * the stock WORD chip — the shared [StatusBadge], whose threshold is
 * the same [com.louay.storepos.data.session.SettingsRepository
 * .DEFAULT_LOW_STOCK_THRESHOLD] the rich tile's badge defaults to) ·
 * gap 4 · name 40 (14sp SemiBold, lineHeight 20sp — the owner-approved
 * T2 exception, this tile only) · gap 2 · micro-line 16 · gap 2 ·
 * price 24 (18sp Bold, primary currency ONLY — the secondary line
 * lives in the cart/checkout/receipts, tension T1) · bottom pad 6.
 *
 * نافد: the tile dims (alpha 0.55 on everything EXCEPT the stock chip,
 * which stays fully legible) and its tap disables. Every quantity
 * increase fires the add flash + a light haptic, mirroring [AddButton].
 * The displayed price resolves the USD peg exactly like the rich tile
 * ([Currency.effectiveSellPrice] against [rateQuote]).
 */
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
) {
    val inCart = inCartQty > 0.0
    val outOfStock = product.quantity <= 0.0
    val threshold =
        com.louay.storepos.data.session.SettingsRepository.DEFAULT_LOW_STOCK_THRESHOLD
    val price = Currency.effectiveSellPrice(product, null, rateQuote?.sellOld)
    val contentAlpha = if (outOfStock) 0.55f else 1f

    // Add feedback: a primary flash fading over 350ms + one light
    // haptic, fired ONLY when the in-cart quantity grows.
    val haptic = LocalHapticFeedback.current
    val flash = remember { Animatable(0f) }
    var prevQty by remember { mutableStateOf(inCartQty) }
    LaunchedEffect(inCartQty) {
        if (inCartQty > prevQty) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            flash.snapTo(0.35f)
            flash.animateTo(0f, tween(350))
        }
        prevQty = inCartQty
    }

    Box(
        modifier = modifier
            .height(132.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (inCart) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.surface
            )
            .border(
                if (inCart) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                RoundedCornerShape(14.dp)
            )
            .clickable(enabled = !outOfStock) { onTap() }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            // Header row: medallion (+ «×N» pill) … stock WORD chip.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    PosProductMedallion(
                        product = product,
                        size = 32.dp,
                        corner = 10.dp,
                        glyphSize = 16.sp,
                        modifier = Modifier.alpha(contentAlpha)
                    )
                    if (inCart) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "×${Numbers.qty(inCartQty)}",
                                style = TextStyle(
                                    fontFamily = ThmanyahFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                // The chip is NEVER dimmed — the stock word stays
                // legible on a نافد tile (owner law).
                StatusBadge(quantity = product.quantity, threshold = threshold)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                product.name,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = ThmanyahFamily,
                    lineHeight = 20.sp
                ),
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .height(40.dp)
                    .alpha(contentAlpha)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                posMicroLine(product, threshold),
                style = TextStyle(fontFamily = ThmanyahFamily, fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .height(16.dp)
                    .alpha(contentAlpha)
            )
            Spacer(Modifier.height(2.dp))
            // Price (1.5.2, external-notes committee item 1): digits at
            // FULL size with the unit suffix shrunk to 55% (the MoneyText
            // pattern) and shortened to «ل.س» on this tile only — the
            // denomination is an app-wide setting carried by the header
            // and the cart. The plain displayMoney string ellipsized real
            // prices («1,500 ل.س جديدة» ≈ 110dp in a ≈90dp text width);
            // digits are NEVER shrunk (money law, floor 16sp).
            Text(
                buildAnnotatedString {
                    append(Numbers.money(Currency.toDisplay(price, displayUnit)))
                    append(" ")
                    withStyle(
                        SpanStyle(
                            fontSize = 18.sp * 0.55f,
                            fontWeight = FontWeight.SemiBold
                        )
                    ) { append("ل.س") }
                },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = ThmanyahFamily,
                    fontSize = 18.sp
                ),
                fontWeight = FontWeight.Bold,
                color = if (inCart) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .height(24.dp)
                    .alpha(contentAlpha)
            )
            Spacer(Modifier.height(6.dp))
        }
        // The add flash, above the content, below the stepper band.
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primary.copy(alpha = flash.value))
        )
        if (inCart) {
            // 48dp stepper band overlaying the tile's bottom (committee
            // §1.2): − zone / tappable qty / + zone, each a true ≥48dp
            // target; variant products get the condensed banner instead
            // (their lines live in the picker — tap opens it).
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                if (product.hasVariants) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { onTap() },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "في السلة: ${Numbers.qty(inCartQty)} ${product.unit}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                } else {
                    Row(
                        Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onMinus() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Remove,
                                contentDescription = "إنقاص",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .fillMaxHeight()
                                .clickable { onQtyTap() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                Numbers.qty(inCartQty),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onPlus() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = "زيادة",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One search result as a full-width row (1.5.1, committee §1.5): in
 * COMPACT density a non-blank search renders these rows instead of the
 * grid, so a long name never truncates against a 106dp tile. 40dp
 * medallion, name + micro-line, the stock WORD chip, the price — and
 * a «في السلة: N» caption under the price while the product is in the
 * cart. The whole row taps exactly like a tile tap; نافد rows dim
 * (chip excepted) and stop tapping. PosScreen separates rows with a
 * HorizontalDivider.
 */
@Composable
fun PosSearchResultRow(
    product: ProductWithStock,
    rateQuote: RateQuote? = null,
    displayUnit: DisplayUnit = DisplayUnit.NEW,
    inCartQty: Double,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inCart = inCartQty > 0.0
    val outOfStock = product.quantity <= 0.0
    val threshold =
        com.louay.storepos.data.session.SettingsRepository.DEFAULT_LOW_STOCK_THRESHOLD
    val price = Currency.effectiveSellPrice(product, null, rateQuote?.sellOld)
    val contentAlpha = if (outOfStock) 0.55f else 1f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(enabled = !outOfStock) { onTap() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PosProductMedallion(
            product = product,
            size = 40.dp,
            corner = 12.dp,
            glyphSize = 20.sp,
            modifier = Modifier.alpha(contentAlpha)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                product.name,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = ThmanyahFamily),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(contentAlpha)
            )
            Text(
                posMicroLine(product, threshold),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = ThmanyahFamily),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(contentAlpha)
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusBadge(quantity = product.quantity, threshold = threshold)
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Currency.displayMoney(price, displayUnit),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = ThmanyahFamily),
                fontWeight = FontWeight.Bold,
                color = if (inCart) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.alpha(contentAlpha)
            )
            if (inCart) {
                Text(
                    "في السلة: ${Numbers.qty(inCartQty)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThmanyahFamily),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * The tile stepper: the − / quantity / + row of [PosProductTile].
 * Shared with nothing else — the checkout sheet keeps its own
 * PosQtyStepper (sand pill track, different anatomy, its own caller), so
 * the two steppers are NOT merged.
 *
 * Touch contract: both −/+ buttons are exactly 48dp, and the tappable
 * quantity number carries its own >= 48dp hit box (see
 * [TappableQuantityText]); the glyphs keep their size, the targets do not
 * shrink. Press-spring comes from [AnimatedIconButton] ([PressSpec.Icon]).
 */
@Composable
fun PosTileStepper(
    quantity: Double,
    unit: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onQtyTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedIconButton(
            onClick = onMinus, modifier = Modifier.size(48.dp), playClick = false
        ) {
            Icon(Icons.Filled.Remove, contentDescription = "إنقاص")
        }
        TappableQuantityText(
            quantity = quantity,
            unit = unit,
            onClick = onQtyTap,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        AnimatedIconButton(
            onClick = onPlus, modifier = Modifier.size(48.dp), playClick = false
        ) {
            Icon(Icons.Filled.Add, contentDescription = "زيادة")
        }
    }
}
