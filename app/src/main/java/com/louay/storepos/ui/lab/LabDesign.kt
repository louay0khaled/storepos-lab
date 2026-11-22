package com.louay.storepos.ui.lab

import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.louay.storepos.ui.theme.ThmanyahFamily

/**
 * Design Lab (trial build only): the three candidate design systems the
 * owner will try side by side in ONE app and approve one of.
 *
 *  - [EXPRESSIVE] Material 3 Expressive, lightened (Google's current
 *    Android language): pill nav indicator, large rounded cards,
 *    signature blue seed, Thmanyah type.
 *  - [SQUARE] Cashier grid in the Square / Shopify POS mould: flat
 *    surfaces, dense product grid, permanent cart panel, one huge
 *    green pay action.
 *  - [FAMILIAR] The Syrian-familiar system: WhatsApp/banking patterns —
 *    big labelled rows, chat-style cart bar, zero learning curve.
 *
 * The engine (Room, repositories, PosViewModel, checkout) is untouched;
 * only this UI layer changes.
 */
enum class LabDesign(val title: String, val tagline: String) {
    EXPRESSIVE("Material 3 Expressive", "لغة Google الأحدث على أندرويد — بطاقات كبيرة مدوّرة وحركة خفيفة"),
    SQUARE("شبكة الكاشير — Square", "شاشة بيع مهيمنة: شبكة منتجات وسلة دائمة وزر دفع ضخم"),
    FAMILIAR("المألوف السوري", "أنماط واتساب والمصارف — صفوف كبيرة بكلمات واضحة، بلا تعلّم")
}

object LabDesignStore {
    private const val PREFS = "lab_design"
    private const val KEY = "design"

    fun get(context: Context): LabDesign? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            ?.let { runCatching { LabDesign.valueOf(it) }.getOrNull() }

    fun set(context: Context, design: LabDesign?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .apply {
                if (design == null) remove(KEY) else putString(KEY, design.name)
            }
            .apply()
    }
}

/** Per-design visual tokens on top of a Material 3 light scheme. */
class LabTheme(
    val colorScheme: ColorScheme,
    val shapes: Shapes,
    val typography: Typography,
    /** The one loud action color (cash checkout). */
    val payColor: Color,
    val onPayColor: Color = Color.White,
    /** Navigation bar container; null = scheme default. */
    val navContainer: Color? = null
)

private fun labTypography(): Typography {
    val base = Typography()
    fun style(s: TextStyle, weight: FontWeight = FontWeight.Normal): TextStyle =
        s.copy(fontFamily = ThmanyahFamily, fontWeight = weight)
    return Typography(
        headlineMedium = style(base.headlineMedium, FontWeight.ExtraBold),
        titleLarge = style(base.titleLarge, FontWeight.Bold),
        titleMedium = style(base.titleMedium, FontWeight.Bold),
        bodyLarge = style(base.bodyLarge),
        bodyMedium = style(base.bodyMedium),
        bodySmall = style(base.bodySmall),
        labelLarge = style(base.labelLarge, FontWeight.Bold),
        labelMedium = style(base.labelMedium, FontWeight.Bold)
    )
}

fun labTheme(design: LabDesign): LabTheme = when (design) {
    LabDesign.EXPRESSIVE -> LabTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF1D6FB8),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD8EAF9),
            onPrimaryContainer = Color(0xFF0B3D66),
            secondary = Color(0xFFB85A1A),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFFBE3D3),
            background = Color(0xFFF6F8FB),
            onBackground = Color(0xFF17222C),
            surface = Color.White,
            onSurface = Color(0xFF17222C),
            surfaceVariant = Color(0xFFE7EEF5),
            onSurfaceVariant = Color(0xFF51606D),
            error = Color(0xFFB3261E)
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(36.dp)
        ),
        typography = labTypography(),
        payColor = Color(0xFF1D6FB8),
        navContainer = Color(0xFFEFF4F9)
    )

    LabDesign.SQUARE -> LabTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF111417),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE8EAEC),
            onPrimaryContainer = Color(0xFF111417),
            secondary = Color(0xFF0E7A3D),
            onSecondary = Color.White,
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF111417),
            surface = Color.White,
            onSurface = Color(0xFF111417),
            surfaceVariant = Color(0xFFF1F2F3),
            onSurfaceVariant = Color(0xFF5A636B),
            error = Color(0xFFB3261E)
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(4.dp),
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(10.dp),
            large = RoundedCornerShape(12.dp),
            extraLarge = RoundedCornerShape(16.dp)
        ),
        typography = labTypography(),
        payColor = Color(0xFF0E7A3D),
        navContainer = Color(0xFFF7F7F7)
    )

    LabDesign.FAMILIAR -> LabTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF0F766E),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD3ECE8),
            onPrimaryContainer = Color(0xFF07332E),
            secondary = Color(0xFFB85A1A),
            onSecondary = Color.White,
            background = Color(0xFFF3EFE7),
            onBackground = Color(0xFF1C2422),
            surface = Color.White,
            onSurface = Color(0xFF1C2422),
            surfaceVariant = Color(0xFFE9E2D4),
            onSurfaceVariant = Color(0xFF5C665F),
            error = Color(0xFFB3261E)
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(6.dp),
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(18.dp),
            extraLarge = RoundedCornerShape(24.dp)
        ),
        typography = labTypography(),
        payColor = Color(0xFF0F766E),
        navContainer = Color.White
    )
}

/** Money in the lab: grouped Latin digits + the lira suffix, never shrunk. */
fun labMoney(value: Double): String = com.louay.storepos.util.Numbers.money(value) + " ل.س"

/** Big price style shared by the three POS variants. */
val LabPriceStyle = TextStyle(
    fontFamily = ThmanyahFamily,
    fontWeight = FontWeight.ExtraBold,
    fontSize = 20.sp
)
