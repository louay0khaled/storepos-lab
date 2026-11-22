package com.louay.storepos.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.unit.dp
import com.louay.storepos.util.Numbers

/**
 * Shared manual quantity entry (v1.7) — THE one implementation reused by every
 * stepper in the app (POS cart/tile, returns, …). Tapping a quantity number
 * opens this editor; +/− steppers remain untouched beside it.
 *
 * Semantics mirror the steppers exactly: the confirmed value is CLAMPED to
 * [0, maxQuantity] (stock caps in POS/returns; ≥ 0 when [maxQuantity] is
 * null), never an error dead-end. [decimal] follows the unit's step rules:
 * true for kilo (fractional quantities), false for piece/box (whole numbers).
 * Digits are English only, like every number in the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuantityEditorDialog(
    initial: Double,
    unit: String,
    maxQuantity: Double?,
    decimal: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    // 1.5 Stage C (committee): the queue-blocking modal DIALOG is gone.
    // Quantity entry is now a BOTTOM-ANCHORED SHEET with an in-app
    // numeric keypad (≥56dp keys) — the screen behind stays visible,
    // no system keyboard ever covers the sale, and the semantics are
    // unchanged: the confirmed value is clamped to [0, maxQuantity].
    var text by remember {
        mutableStateOf(if (initial == 0.0) "" else Numbers.editable(initial))
    }

    fun press(key: String) {
        text = when (key) {
            "⌫" -> text.dropLast(1)
            "." -> if (!decimal || text.contains(".")) text else if (text.isEmpty()) "0." else text + "."
            else -> {
                val candidate = text + key
                if (candidate.length > 9) text
                else if (decimal) Numbers.sanitizeDecimal(candidate)
                else Numbers.sanitizeInteger(candidate)
            }
        }
    }

    AppSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader("إدخال الكمية")
            if (maxQuantity != null) {
                Text(
                    "المتاح: ${Numbers.qty(maxQuantity)} $unit",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = (text.ifEmpty { "0" }) + " " + unit,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            if (maxQuantity != null) {
                SandButton(
                    text = "الحد الأقصى: ${Numbers.qty(maxQuantity)}",
                    onClick = { text = Numbers.editable(maxQuantity) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf(if (decimal) "." else "", "0", "⌫")
            )
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { key ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (key.isEmpty()) Color.Transparent
                                    else MaterialTheme.colorScheme.surfaceContainer
                                )
                                .then(
                                    if (key.isEmpty()) Modifier
                                    else Modifier.clickable { press(key) }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (key.isNotEmpty()) {
                                Text(
                                    key,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
            PrimaryButton(
                text = "تأكيد",
                onClick = {
                    val parsed = if (text.isBlank()) 0.0 else (text.toDoubleOrNull() ?: 0.0)
                    val clamped = parsed.coerceAtLeast(0.0).let {
                        if (maxQuantity != null) it.coerceAtMost(maxQuantity) else it
                    }
                    onConfirm(clamped)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * The tappable quantity number sitting between a stepper's − and + buttons.
 * Visually identical to the static text it replaces (same style/padding),
 * with a clip + ripple so the tap target reads as interactive.
 * 1.5-A1: the HIT box is at least 48dp tall (the number alone measured
 * ~30dp) — the glyphs keep their size, the tap target does not shrink.
 */
@Composable
fun TappableQuantityText(
    quantity: Double,
    unit: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    color: Color = Color.Unspecified
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${Numbers.qty(quantity)} $unit",
            style = style,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}
