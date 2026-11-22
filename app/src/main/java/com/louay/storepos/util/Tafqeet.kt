package com.louay.storepos.util

import kotlin.math.roundToLong

/**
 * Tafqeet: converts a Syrian-pound amount into Arabic words for printed invoices
 * (e.g. 6000 → «ستة آلاف ليرة سورية»). Covers 0 .. 999,999,999.99; returns null
 * outside that range so the caller can omit the words line entirely.
 * The integer part takes the ليرة noun form by the standard last-two-digits rule;
 * a fractional part (قروش, 1..99) is appended with its own agreement.
 */
object Tafqeet {

    private const val MAX_INT = 999_999_999L

    private val ONES = arrayOf(
        "", "واحد", "اثنان", "ثلاثة", "أربعة", "خمسة", "ستة", "سبعة", "ثمانية", "تسعة",
        "عشرة", "أحد عشر", "اثنا عشر"
    )

    /** Masculine ones forms used before feminine plural nouns (ليرات / قروش). */
    private val ONES_FEM = arrayOf(
        "", "واحد", "اثنان", "ثلاث", "أربع", "خمس", "ست", "سبع", "ثماني", "تسع",
        "عشر", "أحد عشر", "اثنا عشر"
    )

    private val TENS = arrayOf(
        "", "", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون"
    )

    private val HUNDREDS = arrayOf(
        "", "مائة", "مائتان", "ثلاثمائة", "أربعمائة", "خمسمائة", "ستمائة", "سبعمائة",
        "ثمانمائة", "تسعمائة"
    )

    /** Words for the full amount including the currency noun, or null when out of range. */
    fun amountWords(amount: Double): String? {
        if (amount < 0) return null
        val totalQirsh = (amount * 100).roundToLong()
        val intPart = totalQirsh / 100
        val qirsh = (totalQirsh % 100).toInt()
        if (intPart > MAX_INT) return null
        if (intPart == 0L && qirsh == 0) return "صفر ليرة سورية"
        val parts = mutableListOf<String>()
        if (intPart > 0) parts += poundsWords(intPart)
        if (qirsh > 0) parts += qirshWords(qirsh)
        return parts.joinToString(" و")
    }

    /** Integer part + the ليرة noun form (last-two-digits agreement rule). */
    private fun poundsWords(n: Long): String = when {
        n == 1L -> "ليرة سورية واحدة"
        n == 2L -> "ليرتان سوريتان"
        (n % 100) in 3L..10L -> numberWords(n, feminineUnits = true) + " ليرات سورية"
        else -> numberWords(n, feminineUnits = false) + " ليرة سورية"
    }

    /** Fractional part (1..99 قروش) + the قرش noun form. */
    private fun qirshWords(q: Int): String = when {
        q == 1 -> "قرش واحد"
        q == 2 -> "قرشان"
        q in 3..10 -> twoDigits(q, feminine = true) + " قروش"
        else -> twoDigits(q, feminine = false) + " قرشًا"
    }

    /** Words for 1..999,999,999 with no currency noun attached. */
    private fun numberWords(n: Long, feminineUnits: Boolean): String {
        val parts = mutableListOf<String>()
        val millions = (n / 1_000_000L).toInt()
        val thousands = ((n / 1_000L) % 1_000L).toInt()
        val units = (n % 1_000L).toInt()
        // The currency noun attaches directly after the LAST group: a scale group in
        // that position takes the singular form («أحد عشر ألف ليرة»), not the accusative.
        val millionsLast = millions > 0 && thousands == 0 && units == 0
        val thousandsLast = thousands > 0 && units == 0
        if (millions > 0) {
            parts += groupWithScale(millions, "مليون", "مليونان", "ملايين", "مليونًا", millionsLast)
        }
        if (thousands > 0) {
            parts += groupWithScale(thousands, "ألف", "ألفان", "آلاف", "ألفًا", thousandsLast)
        }
        if (units > 0) parts += threeDigits(units, feminine = feminineUnits)
        return parts.joinToString(" و")
    }

    /** A 1..999 group word + its scale noun (ألف / مليون) with agreement by the group's last two digits. */
    private fun groupWithScale(
        m: Int,
        singular: String,
        dual: String,
        plural: String,
        accusative: String,
        beforeCurrency: Boolean
    ): String = when {
        m == 1 -> singular
        m == 2 -> dual
        else -> {
            val noun = when (m % 100) {
                in 3..10 -> plural
                in 11..99 -> if (beforeCurrency) singular else accusative
                else -> singular
            }
            threeDigits(m, feminine = false) + " " + noun
        }
    }

    /** Words for 1..999. [feminine] only reshapes a trailing 3..10 (before ليرات). */
    private fun threeDigits(n: Int, feminine: Boolean): String {
        val parts = mutableListOf<String>()
        val h = n / 100
        val rest = n % 100
        if (h > 0) parts += HUNDREDS[h]
        if (rest > 0) {
            parts += if (feminine && rest in 3..10) ONES_FEM[rest] else twoDigits(rest, feminine = false)
        }
        return parts.joinToString(" و")
    }

    /** Words for 1..99. */
    private fun twoDigits(n: Int, feminine: Boolean): String = when {
        n <= 0 -> ""
        n < 13 -> if (feminine) ONES_FEM[n] else ONES[n]
        n < 20 -> ONES[n - 10] + " عشر"
        else -> {
            val ones = n % 10
            val tens = TENS[n / 10]
            if (ones == 0) tens else ONES[ones] + " و" + tens
        }
    }
}
