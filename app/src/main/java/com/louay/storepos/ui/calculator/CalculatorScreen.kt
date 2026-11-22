package com.louay.storepos.ui.calculator

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.louay.storepos.ui.designsystem.LocalSoundEffects
import com.louay.storepos.ui.designsystem.Spacing
import com.louay.storepos.ui.designsystem.TonalButton
import com.louay.storepos.ui.designsystem.WarmCard
import com.louay.storepos.ui.designsystem.animatedPress
import com.louay.storepos.ui.designsystem.warmShadow
import com.louay.storepos.util.SoundEvent
import java.text.NumberFormat
import java.util.Locale

/** Professional calculator: basic ops, %, memory (M+/M-/MR/MC), history, +/-, decimals — English numerals only. */
class CalculatorState {
    var display by mutableStateOf("0")
    var expression by mutableStateOf("")
    var memory by mutableStateOf(0.0)
    var history by mutableStateOf<List<String>>(emptyList())

    private var accumulator: Double? = null
    private var pendingOp: String? = null
    private var waitingForNext = false

    fun fmt(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "خطأ"
        return NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 8
        }.format(value)
    }

    private fun currentValue(): Double = display.toDoubleOrNull() ?: 0.0

    fun inputDigit(d: Char) {
        if (display == "خطأ" || waitingForNext) {
            display = d.toString()
            waitingForNext = false
        } else {
            display = if (display == "0") d.toString() else display + d
        }
    }

    fun inputDot() {
        if (waitingForNext) {
            display = "0."
            waitingForNext = false
        } else if (!display.contains(".")) {
            display += "."
        }
    }

    fun toggleSign() {
        if (display.startsWith("-")) display = display.drop(1)
        else if (display != "0") display = "-$display"
    }

    fun backspace() {
        if (waitingForNext) return
        display = if (display.length <= 1 || (display.length == 2 && display.startsWith("-"))) "0"
        else display.dropLast(1)
    }

    fun clearAll() {
        display = "0"
        expression = ""
        accumulator = null
        pendingOp = null
        waitingForNext = false
    }

    /**
     * 1.5-B: % works on the ACCUMULATOR, not just the typed figure.
     * With a pending op, the typed figure is a percentage OF the
     * accumulator for +/− (200 + 10% → 200 + 20, then = gives 220),
     * and a plain hundredth for ×/÷ (200 × 10% → 200 × 0.1). With no
     * pending op it stays the old divide-by-100. No-op on «خطأ» and
     * while waiting for an operand (nothing typed yet to take % of).
     */
    fun percent() {
        if (display == "خطأ") return
        // Waiting for an operand with a pending op: nothing typed yet
        // to take % of. (After =, accumulator is null, so % still
        // applies to the shown result below.)
        if (waitingForNext && accumulator != null) return
        val acc = accumulator
        val op = pendingOp
        val value = currentValue()
        display = if (acc != null && op != null) {
            when (op) {
                "+", "−" -> fmt(acc * value / 100.0)
                else -> fmt(value / 100.0)
            }
        } else {
            fmt(value / 100.0)
        }
    }

    private fun compute(a: Double, b: Double, op: String): Double = when (op) {
        "+" -> a + b
        "−" -> a - b
        "×" -> a * b
        "÷" -> if (b == 0.0) Double.NaN else a / b
        else -> b
    }

    fun applyOp(op: String) {
        val value = currentValue()
        val acc = accumulator
        if (acc != null && pendingOp != null && !waitingForNext) {
            val result = compute(acc, value, pendingOp!!)
            accumulator = result
            display = fmt(result)
            history = (listOf("${fmt(acc)} ${pendingOp} ${fmt(value)} = ${fmt(result)}") + history).take(20)
        } else {
            accumulator = value
        }
        pendingOp = op
        expression = "${fmt(accumulator ?: value)} $op"
        waitingForNext = true
    }

    fun equals() {
        val acc = accumulator ?: return
        val op = pendingOp ?: return
        val value = currentValue()
        val result = compute(acc, value, op)
        history = (listOf("${fmt(acc)} $op ${fmt(value)} = ${fmt(result)}") + history).take(20)
        display = fmt(result)
        expression = ""
        accumulator = null
        pendingOp = null
        waitingForNext = true
    }

    fun memoryPlus() { memory += currentValue() }
    fun memoryMinus() { memory -= currentValue() }
    fun memoryRecall() {
        display = fmt(memory)
        waitingForNext = true
    }
    fun memoryClear() { memory = 0.0 }
}

@Composable
fun CalculatorScreen() {
    val calc = remember { CalculatorState() }

    // 1.5-B: FULL LTR — keypad and display alike, exactly like the
    // ActivationSheet code field (CompositionLocalProvider Ltr). The
    // app is RTL globally, so without this the keypad rows mirror and
    // the digit order reads backwards. Numerals stay Western (fmt
    // uses Locale.US); only direction changes. Inner indentation is
    // deliberately left unshifted to keep the diff surgical.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        // 1.5-B: AUTO-SHRINK — long figures step down (48 → 36 → 28 →
        // 20sp) instead of clipping; ellipsis is the last-resort guard.
        val displayFontSize = when {
            calc.display.length <= 9 -> 48.sp
            calc.display.length <= 13 -> 36.sp
            calc.display.length <= 18 -> 28.sp
            else -> 20.sp
        }
        // Display zone (v4 blueprint): a PAPER WarmCard — history and the
        // pending expression whisper above a huge Baloo figure, end-aligned.
        WarmCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)
        ) {
            Spacer(Modifier.weight(1f))
            if (calc.history.isNotEmpty()) {
                LazyColumn(
                    Modifier.heightIn(max = 74.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    itemsIndexed(calc.history.take(3), key = { index, entry -> "$index:$entry" }) { _, entry ->
                        Text(
                            entry,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            if (calc.expression.isNotEmpty()) {
                Text(
                    calc.expression,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                calc.display,
                style = MaterialTheme.typography.displayLarge.copy(fontSize = displayFontSize),
                // 1.5-A1: an error reads as an error — «خطأ» wears the
                // error colour, not the figure colour.
                color = if (calc.display == "خطأ") MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (calc.memory != 0.0) {
                Text(
                    "الذاكرة: ${calc.fmt(calc.memory)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Memory row: tonal pills.
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), modifier = Modifier.fillMaxWidth()) {
            TonalButton("MC", { calc.memoryClear() }, Modifier.weight(1f))
            TonalButton("MR", { calc.memoryRecall() }, Modifier.weight(1f))
            TonalButton("M-", { calc.memoryMinus() }, Modifier.weight(1f))
            TonalButton("M+", { calc.memoryPlus() }, Modifier.weight(1f))
        }

        val keys: List<List<KeyDef>> = listOf(
            listOf(
                KeyDef.Text("C", KeyKind.DANGER) { calc.clearAll() },
                KeyDef.Icon(Icons.AutoMirrored.Filled.Backspace, KeyKind.OPERATOR, "مسح") { calc.backspace() },
                KeyDef.Text("%", KeyKind.OPERATOR) { calc.percent() },
                KeyDef.Text("÷", KeyKind.OPERATOR) { calc.applyOp("÷") }
            ),
            listOf(
                KeyDef.Text("7", KeyKind.DIGIT) { calc.inputDigit('7') },
                KeyDef.Text("8", KeyKind.DIGIT) { calc.inputDigit('8') },
                KeyDef.Text("9", KeyKind.DIGIT) { calc.inputDigit('9') },
                KeyDef.Text("×", KeyKind.OPERATOR) { calc.applyOp("×") }
            ),
            listOf(
                KeyDef.Text("4", KeyKind.DIGIT) { calc.inputDigit('4') },
                KeyDef.Text("5", KeyKind.DIGIT) { calc.inputDigit('5') },
                KeyDef.Text("6", KeyKind.DIGIT) { calc.inputDigit('6') },
                KeyDef.Text("−", KeyKind.OPERATOR) { calc.applyOp("−") }
            ),
            listOf(
                KeyDef.Text("1", KeyKind.DIGIT) { calc.inputDigit('1') },
                KeyDef.Text("2", KeyKind.DIGIT) { calc.inputDigit('2') },
                KeyDef.Text("3", KeyKind.DIGIT) { calc.inputDigit('3') },
                KeyDef.Text("+", KeyKind.OPERATOR) { calc.applyOp("+") }
            ),
            listOf(
                KeyDef.Text("+/-", KeyKind.OPERATOR) { calc.toggleSign() },
                // 1.5-A1: «0» is DOUBLE-WIDTH — no spacer hole in the grid.
                KeyDef.Text("0", KeyKind.DIGIT, wide = true) { calc.inputDigit('0') },
                KeyDef.Text(".", KeyKind.DIGIT) { calc.inputDot() }
            )
        )
        keys.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                row.forEach { key ->
                    val wide = (key as? KeyDef.Text)?.wide == true
                    CalcKey(key, Modifier.weight(if (wide) 2f else 1f))
                }
                // A short row WITHOUT a wide key keeps the 4-column rhythm
                // with a spacer (the last row's wide «0» fills it instead).
                if (row.size == 3 && row.none { (it as? KeyDef.Text)?.wide == true }) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        // The equals key (v4): a full-width AMBER pill under the grid.
        EqualsPill { calc.equals() }
        Spacer(Modifier.height(Spacing.sm))
    }
    }
}

private enum class KeyKind { DIGIT, OPERATOR, DANGER }

private sealed interface KeyDef {
    val kind: KeyKind
    val action: () -> Unit

    data class Text(
        val label: String,
        override val kind: KeyKind,
        val wide: Boolean = false,
        override val action: () -> Unit
    ) : KeyDef

    data class Icon(
        val icon: ImageVector,
        override val kind: KeyKind,
        // 1.5-A1: icon keys carry a spoken label (مسح) — never a null
        // contentDescription on an interactive key.
        val description: String,
        override val action: () -> Unit
    ) : KeyDef
}

/**
 * The equals pill (v4): full-width AMBER, warm ink glyph, amber-tinted
 * warm shadow — the calculator's one hero action. Spring press + CLICK.
 */
@Composable
private fun EqualsPill(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val sounds = LocalSoundEffects.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Card)
            .warmShadow(
                6.dp, CircleShape, MaterialTheme.colorScheme.secondary, spotAlpha = 0.40f
            )
            .height(56.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondary)
            .clickable(interactionSource = interaction, indication = null) {
                sounds(SoundEvent.CLICK)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            "=",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSecondary
        )
    }
}

/**
 * One keypad key (v4 blueprint): a CIRCLE — digits on SAND, operators in
 * full TERRACOTTA with cream glyphs, clear in the error container.
 * Spring press + the shared CLICK sound, exactly like the app's other
 * buttons.
 */
@Composable
private fun CalcKey(def: KeyDef, modifier: Modifier = Modifier) {
    val colors = when (def.kind) {
        KeyKind.DIGIT -> MaterialTheme.colorScheme.surfaceContainer to
            MaterialTheme.colorScheme.onSurface
        KeyKind.OPERATOR -> MaterialTheme.colorScheme.primary to
            MaterialTheme.colorScheme.onPrimary
        KeyKind.DANGER -> MaterialTheme.colorScheme.errorContainer to
            MaterialTheme.colorScheme.onErrorContainer
    }
    val interaction = remember { MutableInteractionSource() }
    val sounds = LocalSoundEffects.current
    // 1.5-A1: a wide key is a 2:1 PILL (the CircleShape clip rounds it).
    val wide = (def as? KeyDef.Text)?.wide == true
    Box(
        modifier = modifier
            .aspectRatio(if (wide) 2f else 1f)
            .clip(CircleShape)
            .background(colors.first)
            .animatedPress(interaction, pressedScale = com.louay.storepos.ui.designsystem.PressSpec.Icon)
            .clickable(interactionSource = interaction, indication = null) {
                sounds(SoundEvent.CLICK)
                def.action()
            },
        contentAlignment = Alignment.Center
    ) {
        when (def) {
            is KeyDef.Text -> Text(
                def.label,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp),
                fontWeight = FontWeight.SemiBold,
                color = colors.second
            )
            is KeyDef.Icon -> Icon(
                def.icon,
                contentDescription = def.description,
                tint = colors.second,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
