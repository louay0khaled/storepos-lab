package com.louay.storepos.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * EVERY number shown or typed in the app goes through here.
 * Formatting always uses Locale.US so digits are English (0-9) only,
 * even though the UI language is Arabic.
 */
object Numbers {

    fun money(value: Double): String {
        // 1.5-A1: whole amounts render WITHOUT the forced «.00» tail
        // (1,250,000 ل.س, not 1,250,000.00 ل.س); fractional amounts keep
        // exactly two digits. The figure is rounded ONCE at cent precision
        // (HALF_UP — dev.7 audit: NumberFormat's default HALF_EVEN
        // disagreed with Tafqeet's rounding on exact .005 figures), then
        // formatted from the rounded value so the wholeness test and the
        // printed digits can never disagree.
        val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)
        val whole = rounded.stripTrailingZeros().scale() <= 0
        return NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = if (whole) 0 else 2
            maximumFractionDigits = 2
            roundingMode = RoundingMode.HALF_UP
        }.format(rounded.toDouble())
    }

    /** Quantities: grouping, up to 3 decimals, trailing zeros trimmed (2.5 كيلو، 10 علبة). DISPLAY ONLY. */
    fun qty(value: Double): String =
        NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 3
        }.format(value)

    /**
     * Same trimming as [qty] but WITHOUT thousands grouping — the only format
     * allowed to initialize an editable text field. Grouped display text
     * ("5,000") is not parseable back by [parseDecimal] and silently became 0.
     */
    fun editable(value: Double): String =
        NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = false
            minimumFractionDigits = 0
            maximumFractionDigits = 3
        }.format(value)

    /**
     * Like [editable] but keeps FOUR fraction digits — the USD purchase-cost
     * prefill (dev.7 audit): a SYP cost ÷ buy rate prefilled at cent
     * precision (roundUsd) lost up to ~70 SYP per unit when re-accepted
     * (100,000 @ 14,150 = $7.0671…, not $7.07); at 4 decimals the round-trip
     * error is under 1 SYP.
     */
    fun editableUsd(value: Double): String =
        NumberFormat.getNumberInstance(Locale.US).apply {
            isGroupingUsed = false
            minimumFractionDigits = 0
            maximumFractionDigits = 4
            roundingMode = RoundingMode.HALF_UP
        }.format(value)

    fun int(value: Int): String = NumberFormat.getNumberInstance(Locale.US).apply {
        maximumFractionDigits = 0
    }.format(value)

    /** Keeps digits and at most one decimal dot; strips everything else (incl. Arabic-Indic digits). */
    fun sanitizeDecimal(input: String): String {
        val sb = StringBuilder()
        var dotSeen = false
        for (ch in input) {
            when {
                ch in '0'..'9' -> sb.append(ch)
                ch == '.' && !dotSeen -> {
                    sb.append(ch)
                    dotSeen = true
                }
            }
        }
        return sb.toString()
    }

    /** Keeps digits only (quantities typed as whole numbers, counts, PIN). */
    fun sanitizeInteger(input: String): String = input.filter { it in '0'..'9' }

    /** Keeps digits and one leading '+'; used for phone numbers (English numerals only). */
    fun sanitizePhone(input: String): String {
        val digits = input.filter { it in '0'..'9' }
        return if (input.trimStart().startsWith("+")) "+$digits" else digits
    }

    /**
     * Parses user/form numeric text. Grouping commas are stripped first so a
     * value that round-tripped through a formatted string can never silently
     * degrade to 0 (the v1.5.1 price-zeroing defect).
     */
    fun parseDecimal(input: String): Double =
        input.replace(",", "").trim().toDoubleOrNull() ?: 0.0

    fun isValidPhone(phone: String): Boolean {
        val digits = phone.filter { it in '0'..'9' }
        return digits.length in 7..15
    }

    fun formatDateTime(timestamp: Long): String =
        SimpleDateFormat("yyyy/MM/dd - hh:mm a", Locale.US).format(Date(timestamp))

    fun formatDate(timestamp: Long): String =
        SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(timestamp))

    /**
     * Calendar day (epoch-day, as the licensing core counts) in the ONE
     * display format the owner allows: yyyy/MM/dd, English digits, no
     * month names anywhere (owner law, 2026-11-02). Built from LocalDate
     * fields so no timezone can shift the day.
     */
    fun formatEpochDay(epochDay: Long): String {
        val d = java.time.LocalDate.ofEpochDay(epochDay)
        return "%04d/%02d/%02d".format(Locale.US, d.year, d.monthValue, d.dayOfMonth)
    }

    fun todayFileStamp(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
}
