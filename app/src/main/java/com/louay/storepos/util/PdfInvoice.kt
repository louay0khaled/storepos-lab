package com.louay.storepos.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.louay.storepos.data.local.InvoiceItemEntity
import com.louay.storepos.data.local.InvoiceWithItems
import com.louay.storepos.data.local.PaymentModes
import java.io.File
import java.io.FileOutputStream

/**
 * Normalizes a customer phone to the international digits wa.me expects:
 * strips separators, drops a leading "00", keeps a leading "963", and converts a
 * Syrian local number (09xxxxxxxx) to 9639xxxxxxxx. Null when not a plausible number.
 */
internal fun normalizeWhatsAppNumber(raw: String): String? {
    var digits = raw.filter { it in '0'..'9' }
    if (digits.startsWith("00")) digits = digits.drop(2)
    if (digits.startsWith("963")) {
        // already international — keep as is
    } else if (digits.startsWith("0")) {
        digits = "963" + digits.drop(1)
    }
    return if (digits.length in 10..15) digits else null
}

/**
 * Professional invoice rendering + printing (v1.2 redesign).
 *
 * ONE renderer ([InvoiceRenderer]) draws an invoice for ANY page size in points:
 *  - the share/save PDF generator uses it at A4 (595×842, margin 36),
 *  - the print adapter uses it at the printer's ACTUAL selected paper size and margins,
 *    and reports the real page count in onLayout.
 * Layout discipline: Arabic labels and Latin values are ALWAYS separate drawText runs
 * positioned via Paint.measureText — mixed-direction strings are never concatenated,
 * so the bidi algorithm can never scramble a date, a phone number, or an amount.
 * All numerals go through [Numbers] — English digits only, everywhere.
 */
object InvoiceRenderer {

    private const val BAND_H = 92f
    private const val TOP_GAP = 12f
    private const val META_H = 64f
    private const val TABLE_HEADER_H = 30f
    private const val ROW_H = 30f
    private const val TOTALS_H = 160f
    private const val USD_TOTALS_EXTRA_H = 52f
    private const val FOOTER_RESERVE = 104f

    // Document identity (1.5 round, A2): the shared Warm Artisan
    // [DocBrand] — this renderer no longer carries its own palette copy.
    private val INK = DocBrand.INK
    private val MUTED = DocBrand.MUTED
    private val WORDS_INK = DocBrand.WORDS_INK
    private val GRID = DocBrand.GRID
    private val ZEBRA = DocBrand.ZEBRA
    private val META_FILL = DocBrand.META_FILL
    private val TOTALS_FILL = DocBrand.TOTALS_FILL
    private val BAND = DocBrand.BAND
    private val BAND_DEEP = DocBrand.BAND_DEEP
    private val DEBT_RED = DocBrand.DEBT_RED
    private const val WHITE_DIM = 0xB3FFFFFF.toInt()

    private class Slice(val from: Int, val to: Int, val totals: Boolean)

    private fun tableTop(pageIndex: Int): Float =
        BAND_H + TOP_GAP + if (pageIndex == 0) META_H + 12f else 0f

    private fun bottomLimit(pageHeight: Float, margin: Float): Float =
        pageHeight - margin - FOOTER_RESERVE

    /**
     * Totals-block height for one invoice (v1.2-dev.3): a USD-issued
     * invoice's totals box carries two extra currency rows, so its block
     * is taller. SYP invoices keep the exact pre-dev.3 height — their
     * pagination and layout are byte-identical to before.
     */
    private fun totalsHeight(data: InvoiceWithItems): Float =
        if (data.invoice.isUsd) TOTALS_H + USD_TOTALS_EXTRA_H else TOTALS_H

    /** Row height for an item: one name line keeps the classic 30pt row;
     *  a wrapped two-line name grows by exactly one text line (16pt), so
     *  neighbouring columns stay vertically centred in the taller row. */
    private fun rowHeightFor(lineCount: Int): Float =
        if (lineCount <= 1) ROW_H else ROW_H + 16f

    /**
     * Per-item row heights for one invoice: the name column's width
     * (40% of the content width, minus cell padding) decides how many
     * lines each name wraps to. [namePaint] must be the paint the name
     * column is drawn with, or pagination and rendering can disagree.
     */
    private fun itemHeights(
        items: List<InvoiceItemEntity>,
        pageWidth: Float,
        margin: Float,
        namePaint: Paint
    ): List<Float> {
        val width = pageWidth - 2 * margin
        val nameMaxWidth = width * 0.40f - 16f
        return items.map { item ->
            rowHeightFor(DocHelpers.wrapName(namePaint, item.displayName, nameMaxWidth).size)
        }
    }

    /** Deterministic pagination shared by [pageCount] and [renderPage] — they can never disagree. */
    private fun layout(
        itemHeights: List<Float>,
        pageHeight: Float,
        margin: Float,
        totalsH: Float = TOTALS_H
    ): List<Slice> {
        val slices = mutableListOf<Slice>()
        var from = 0
        var page = 0
        fun heightsSum(until: Int): Float {
            var sum = 0f
            for (i in from until until) sum += itemHeights[i]
            return sum
        }
        fun fitCount(avail: Float): Int {
            var count = 0
            var used = 0f
            while (from + count < itemHeights.size &&
                used + itemHeights[from + count] <= avail
            ) {
                used += itemHeights[from + count]
                count++
            }
            return count
        }
        while (true) {
            val avail = bottomLimit(pageHeight, margin) - tableTop(page) - TABLE_HEADER_H
            val remaining = itemHeights.size - from
            when {
                remaining <= 0 -> {
                    slices += Slice(from, from, totals = true)
                    break
                }
                heightsSum(itemHeights.size) <= avail -> {
                    if (avail - heightsSum(itemHeights.size) >= totalsH) {
                        slices += Slice(from, itemHeights.size, totals = true)
                        break
                    }
                    val withTotals = fitCount(avail - totalsH)
                    if (withTotals in 1 until remaining) {
                        slices += Slice(from, from + withTotals, totals = false)
                        from += withTotals
                        page++
                    } else {
                        // No room for totals next to any items: fill the page, totals overflow.
                        val fill = fitCount(avail).coerceAtLeast(1)
                        slices += Slice(from, minOf(itemHeights.size, from + fill), totals = false)
                        from += fill
                        page++
                        if (from >= itemHeights.size) {
                            slices += Slice(from, from, totals = true)
                            break
                        }
                    }
                }
                else -> {
                    val fill = fitCount(avail).coerceAtLeast(1)
                    slices += Slice(from, minOf(itemHeights.size, from + fill), totals = false)
                    from += fill
                    page++
                }
            }
        }
        return slices
    }

    /** Total page count for the given page size — used by the print adapter's onLayout. */
    fun pageCount(
        data: InvoiceWithItems,
        pageWidth: Float,
        pageHeight: Float,
        margin: Float,
        emphasisTypeface: Typeface? = null
    ): Int = layout(
        itemHeights(data.items, pageWidth, margin, DocHelpers.namePaint(emphasisTypeface)),
        pageHeight, margin, totalsHeight(data)
    ).size

    fun renderPage(
        canvas: Canvas,
        data: InvoiceWithItems,
        storeName: String,
        storePhone: String,
        pageIndex: Int,
        totalPages: Int,
        pageWidth: Float,
        pageHeight: Float,
        margin: Float,
        remainingOverride: Double? = null,
        logo: Bitmap? = null,
        paidOverride: Double? = null,
        returnsTotal: Double = 0.0,
        displayUnit: DisplayUnit = DisplayUnit.OLD,
        // Thmanyah faces from the caller (util.AppFonts); null keeps
        // the platform defaults. Bold paints take the Medium face
        // (emphasisTypeface) at creation; the shop-name title paint
        // alone takes the Black face (shopNameTypeface, dev.6
        // reservation); body paints are switched right below.
        regularTypeface: Typeface? = null,
        emphasisTypeface: Typeface? = null,
        shopNameTypeface: Typeface? = null,
        // 1.5 B: optional verification QR (serial + total + shop
        // phone) beside the totals box. Default off — the invoice
        // keeps its exact current shape for everyone who does not ask
        // for it; nothing moves when it is off.
        showQr: Boolean = false
    ) {
        val nameMaxWidthForItems = (pageWidth - 2 * margin) * 0.40f - 16f
        val slices = layout(
            itemHeights(data.items, pageWidth, margin, DocHelpers.namePaint(emphasisTypeface)),
            pageHeight, margin, totalsHeight(data)
        )
        val slice = slices.getOrElse(pageIndex) { slices.last() }
        val invoice = data.invoice
        // v1.8.1 outputs audit: «المتبقي» (and the status derived from it)
        // prints the TRUTHFUL shared-ledger figure the invoice screen shows —
        // never the invoice's stale sale-time snapshot. Null = the caller has
        // no live figure (a just-issued invoice, where snapshot == truth).
        val displayRemaining = remainingOverride ?: invoice.remaining
        // dev.7 audit: «المدفوع» is likewise the DERIVED display figure
        // (total − returns − live remaining) the screen shows — the stored
        // invoice.paid is frozen at sale time and stopped footing after any
        // later payment or return. Null override = just-issued invoice,
        // where the stored paid IS the truth.
        val displayPaid = paidOverride ?: invoice.paid

        val right = pageWidth - margin
        val left = margin
        val width = right - left

        val bandPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, pageWidth, 0f, BAND_DEEP, BAND, Shader.TileMode.CLAMP
            )
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 27f; typeface = shopNameTypeface ?: Typeface.DEFAULT_BOLD
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 12.5f }
        val serialLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE_DIM; textSize = 10f }
        val serialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 17f; typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
        }
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 11f }
        val metaLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK; textSize = 12.5f; typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
        }
        val metaValue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 12.5f }
        val metaValueBold = Paint(metaValue).apply { typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD }
        val metaFillPaint = Paint().apply { color = META_FILL }
        val headerCell = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 12f; typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 12f }
        val cellBold = Paint(cellPaint).apply { typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD }
        val bandFill = Paint().apply { color = BAND }
        val zebraPaint = Paint().apply { color = ZEBRA }
        val gridPaint = Paint().apply {
            color = GRID; strokeWidth = 1f; style = Paint.Style.STROKE
        }
        val totalsFillPaint = Paint().apply { color = TOTALS_FILL }
        val totalLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 12.5f }
        val totalValue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 12.5f }
        val stripLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 13.5f; typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
        }
        val stripValue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 15f; typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
        }
        val wordsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WORDS_INK; textSize = 11.5f }
        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK; textSize = 12f }
        val dashPaint = Paint().apply {
            color = MUTED; strokeWidth = 1f; style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MUTED; textSize = 10.5f; textAlign = Paint.Align.CENTER
        }
        val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MUTED; textSize = 9.5f }

        // Thmanyah (dev.4, calibrated dev.6): the body text paints
        // take the Regular face (the emphasis paints took the Medium
        // face at creation, the shop-name paint the Black face, and
        // paints derived later copy from these). Same sizes/layout.
        regularTypeface?.let { tf ->
            subPaint.typeface = tf
            serialLabelPaint.typeface = tf
            datePaint.typeface = tf
            metaValue.typeface = tf
            cellPaint.typeface = tf
            totalLabel.typeface = tf
            totalValue.typeface = tf
            wordsPaint.typeface = tf
            sigPaint.typeface = tf
            footerPaint.typeface = tf
            cornerPaint.typeface = tf
        }

        canvas.drawColor(Color.WHITE)

        // ---- Header band: store identity on the right, invoice meta on the left ----
        canvas.drawRect(0f, 0f, pageWidth, BAND_H, bandPaint)
        // Owner logo (v1.9), first page only: fitted into a fixed box at the
        // band's right edge (aspect preserved, never distorted — wide and
        // tall logos both land inside 118×58pt). The store-name anchor
        // shifts left of the logo; with no logo the layout is byte-identical
        // to v1.8.1.
        var titleRight = right
        if (logo != null && pageIndex == 0 && logo.width > 0 && logo.height > 0) {
            // 1.5 B: the shared white plate (DocHelpers) — the same
            // geometry the sales renderer drew inline since 1.5 A2.
            titleRight = DocHelpers.drawLogoPlate(canvas, logo, right, BAND_H)
        }
        titlePaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(storeName, titleRight, 46f, titlePaint)
        subPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("فاتورة مبيعات", titleRight, 74f, subPaint)
        if (storePhone.isNotBlank()) {
            val labelW = subPaint.measureText("فاتورة مبيعات")
            canvas.drawText("$storePhone •", titleRight - labelW - 10f, 74f, subPaint)
        }
        serialLabelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("رقم الفاتورة", left, 32f, serialLabelPaint)
        serialPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(invoice.serial, left, 56f, serialPaint)
        datePaint.textAlign = Paint.Align.LEFT
        canvas.drawText(Numbers.formatDateTime(invoice.createdAt), left, 78f, datePaint)

        // ---- Meta card (first page only): label/value pairs as separate measured runs ----
        if (pageIndex == 0) {
            val cardTop = BAND_H + TOP_GAP
            canvas.drawRoundRect(RectF(left, cardTop, right, cardTop + META_H), 12f, 12f, metaFillPaint)
            val labelRx = right - 14f
            val labelLx = left + width * 0.44f
            val row1 = cardTop + 27f
            val row2 = cardTop + 53f

            fun metaPair(
                label: String, value: String, anchorRight: Float, baseline: Float,
                valuePaint: Paint
            ) {
                DocHelpers.metaPair(canvas, metaLabel, label, value, anchorRight, baseline, valuePaint)
            }

            metaPair("الزبون:", invoice.customerName, labelRx, row1, metaValueBold)
            metaPair("طريقة الدفع:", PaymentModes.label(invoice.paymentMode), labelLx, row1, metaValue)
            if (invoice.customerPhone.isNotBlank()) {
                metaPair("الهاتف:", invoice.customerPhone, labelRx, row2, metaValue)
            }
            // 1.5 A2: an invoice on which nothing at all was paid is
            // «غير مدفوعة» — «متبقٍّ جزئيًا» only when part was paid.
            val status = when {
                displayRemaining == 0.0 -> "مدفوعة بالكامل"
                displayPaid == 0.0 -> "غير مدفوعة"
                else -> "متبقٍّ جزئيًا"
            }
            metaPair("الحالة:", status, labelLx, row2, metaValue)
        }

        // ---- Items table: full grid, RTL columns (المنتج rightmost … المجموع leftmost) ----
        val nameRight = right
        val unitRight = right - width * 0.40f
        val qtyRight = unitRight - width * 0.11f
        val priceRight = qtyRight - width * 0.13f
        val totalRight = priceRight - width * 0.18f

        val tableY = tableTop(pageIndex)
        // 1.5 B: each row is as tall as its wrapped name needs — one
        // line keeps the classic 30pt row (byte-identical to before),
        // two lines grow the row by one text line. The wrapped names
        // are measured once here with the exact drawing paint.
        val wrappedNames = data.items.map { item ->
            DocHelpers.wrapName(cellBold, item.displayName, nameMaxWidthForItems)
        }
        val rowHeights = wrappedNames.map { rowHeightFor(it.size) }
        val sliceHeights = (slice.from until slice.to).map { rowHeights[it] }
        val tableBottom = tableY + TABLE_HEADER_H + sliceHeights.sum()

        canvas.drawRect(left, tableY, right, tableY + TABLE_HEADER_H, bandFill)
        var zebraTop = tableY + TABLE_HEADER_H
        for (offset in sliceHeights.indices) {
            if (offset % 2 == 1) {
                canvas.drawRect(left, zebraTop, right, zebraTop + sliceHeights[offset], zebraPaint)
            }
            zebraTop += sliceHeights[offset]
        }

        val hy = tableY + 20f
        headerCell.textAlign = Paint.Align.RIGHT
        canvas.drawText("المنتج", nameRight - 8f, hy, headerCell)
        canvas.drawText("الوحدة", unitRight - 8f, hy, headerCell)
        headerCell.textAlign = Paint.Align.LEFT
        canvas.drawText("الكمية", priceRight + 8f, hy, headerCell)
        canvas.drawText("سعر الوحدة", totalRight + 8f, hy, headerCell)
        canvas.drawText("المجموع", left + 8f, hy, headerCell)

        var rowTop = tableY + TABLE_HEADER_H
        for (index in slice.from until slice.to) {
            val item = data.items[index]
            val rowH = rowHeights[index]
            val nameLines = wrappedNames[index]
            cellBold.textAlign = Paint.Align.RIGHT
            if (nameLines.size <= 1) {
                canvas.drawText(nameLines[0], nameRight - 8f, rowTop + 20f, cellBold)
            } else {
                // Two-line name: baselines one text line apart, inside
                // the grown row; the other cells centre on the row.
                canvas.drawText(nameLines[0], nameRight - 8f, rowTop + 17f, cellBold)
                canvas.drawText(nameLines[1], nameRight - 8f, rowTop + 33f, cellBold)
            }
            val valueBaseline = if (rowH <= ROW_H) rowTop + 20f else rowTop + rowH / 2f + 4f
            cellPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(item.unit, unitRight - 8f, valueBaseline, cellPaint)
            cellPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(Numbers.qty(item.quantity), priceRight + 8f, valueBaseline, cellPaint)
            canvas.drawText(Currency.displayNumber(item.unitPrice, displayUnit), totalRight + 8f, valueBaseline, cellPaint)
            canvas.drawText(Currency.displayNumber(item.lineTotal, displayUnit), left + 8f, valueBaseline, cellPaint)
            rowTop += rowH
        }

        // Grid lines: horizontals after the header and every row, verticals at every column edge.
        var lineY = tableY
        canvas.drawLine(left, lineY, right, lineY, gridPaint)
        lineY += TABLE_HEADER_H
        canvas.drawLine(left, lineY, right, lineY, gridPaint)
        for (rowH in sliceHeights) {
            lineY += rowH
            canvas.drawLine(left, lineY, right, lineY, gridPaint)
        }
        for (edge in listOf(left, totalRight, priceRight, qtyRight, unitRight, right)) {
            canvas.drawLine(edge, tableY, edge, tableBottom, gridPaint)
        }

        // ---- Totals box (last page), tafqeet, signatures ----
        if (slice.totals) {
            val boxLeft = left
            val boxRight = left + width * 0.46f
            val boxTop = tableBottom + 14f
            // v1.2-dev.3: USD invoices grow the rows area by exactly the
            // pagination reserve (USD_TOTALS_EXTRA_H) for two currency rows.
            // dev.7: an invoice with returns grows one more row («مرتجعات»)
            // so total − returns − paid = remaining visibly foots; the
            // pagination reserve (TOTALS_H) already absorbs it.
            val returnsShift = if (returnsTotal > 0.0) 24f else 0f
            val rowsH = (if (invoice.isUsd) 78f + USD_TOTALS_EXTRA_H else 78f) + returnsShift
            val stripH = 36f
            val boxH = rowsH + stripH
            val boxRect = RectF(boxLeft, boxTop, boxRight, boxTop + boxH)
            canvas.drawRoundRect(boxRect, 10f, 10f, totalsFillPaint)
            canvas.drawRoundRect(boxRect, 10f, 10f, gridPaint)
            val stripTop = boxTop + rowsH
            canvas.drawRoundRect(
                RectF(boxLeft, stripTop, boxRight, boxTop + boxH), 10f, 10f, bandFill
            )
            canvas.drawRect(boxLeft, stripTop, boxRight, stripTop + 10f, bandFill)

            fun totalRow(label: String, value: String, baseline: Float, valuePaint: Paint) {
                totalLabel.textAlign = Paint.Align.RIGHT
                canvas.drawText(label, boxRight - 12f, baseline, totalLabel)
                valuePaint.textAlign = Paint.Align.LEFT
                canvas.drawText(value, boxLeft + 12f, baseline, valuePaint)
            }
            totalRow("المجموع الكلي", Currency.displayNumber(invoice.total, displayUnit), boxTop + 26f, totalValue)
            if (returnsTotal > 0.0) {
                totalRow("مرتجعات", Currency.displayNumber(returnsTotal, displayUnit), boxTop + 50f, totalValue)
            }
            totalRow("المدفوع", Currency.displayNumber(displayPaid, displayUnit), boxTop + 50f + returnsShift, totalValue)
            val remainingPaint = Paint(totalValue).apply {
                color = if (displayRemaining > 0) DEBT_RED else INK
                typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
            }
            totalRow("المتبقي", Currency.displayNumber(displayRemaining, displayUnit), boxTop + 74f + returnsShift, remainingPaint)
            if (invoice.isUsd) {
                // Currency block (v1.2-dev.3): the frozen USD total and the
                // rate captured at issue — the SYP equivalent is the
                // canonical total printed directly above. Latin values stay
                // their own drawText runs, per this renderer's bidi rule.
                val usdTotal = invoice.totalCurrency
                    ?: Currency.sypToUsd(invoice.total, invoice.rateSellOld)
                if (usdTotal != null) {
                    totalRow("الإجمالي بالدولار", Currency.moneyUsd(usdTotal), boxTop + 98f + returnsShift, totalValue)
                }
                if (invoice.rateSellOld != null) {
                    totalRow(
                        "سعر الصرف (مبيع)",
                        Currency.displayMoney(invoice.rateSellOld, displayUnit) + "/$",
                        boxTop + 122f + returnsShift, totalValue
                    )
                }
            }

            // Grand-total strip: label right, amount left with «ل.س» immediately left of the digits.
            val stripBaseline = stripTop + 24f
            stripLabel.textAlign = Paint.Align.RIGHT
            canvas.drawText("الإجمالي المستحق", boxRight - 12f, stripBaseline, stripLabel)
            val amountText = Currency.displayNumber(invoice.total, displayUnit)
            val unitWord = Currency.displayUnitLabel(displayUnit)
            val currencyW = stripValue.measureText(unitWord)
            val amountX = boxLeft + 12f + currencyW + 7f
            stripValue.textAlign = Paint.Align.LEFT
            canvas.drawText(unitWord, boxLeft + 12f, stripBaseline, stripValue)
            canvas.drawText(amountText, amountX, stripBaseline, stripValue)

            // Amount in words (professional Arab invoices carry a tafqeet line).
            // v1.3: the words spell the amount ON THE PRINTED SCALE, so
            // they agree with the figures beside them in either unit.
            val words = Tafqeet.amountWords(Currency.toDisplay(invoice.total, displayUnit))
            if (words != null) {
                val line = "المبلغ بالأحرف: $words فقط لا غير"
                DocHelpers.fitTafqeetLine(wordsPaint, line, width)
                wordsPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(line, right, boxTop + boxH + 28f, wordsPaint)
            }

            // Signature row near the bottom, above the footer.
            val sigY = pageHeight - margin - 62f
            sigPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("توقيع البائع:", right, sigY, sigPaint)
            val sellerW = sigPaint.measureText("توقيع البائع:")
            canvas.drawLine(right - sellerW - 118f, sigY + 2f, right - sellerW - 10f, sigY + 2f, dashPaint)
            sigPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("توقيع المستلم:", left, sigY, sigPaint)
            val receiverW = sigPaint.measureText("توقيع المستلم:")
            canvas.drawLine(left + receiverW + 10f, sigY + 2f, left + receiverW + 118f, sigY + 2f, dashPaint)

            // 1.5 B optional QR: serial + total + shop phone, in the
            // free space right of the totals box. Drawn only when it
            // fits clear of the box, the tafqeet line and the signature
            // row — otherwise silently skipped, never overlapping.
            if (showQr) {
                val qrSize = 72f
                val qrLeft = right - qrSize
                if (qrLeft > boxRight + 8f && boxTop + qrSize + 16f <= sigY) {
                    val qrContent = buildString {
                        append("فاتورة: ").append(invoice.serial).append('\n')
                        append("الإجمالي: ")
                            .append(Currency.displayNumber(invoice.total, displayUnit)).append('\n')
                        if (storePhone.isNotBlank()) append("الهاتف: ").append(storePhone)
                    }
                    if (DocHelpers.drawQr(canvas, qrContent, qrLeft, boxTop, qrSize)) {
                        cornerPaint.textAlign = Paint.Align.CENTER
                        canvas.drawText(
                            "امسح للتحقق", qrLeft + qrSize / 2f,
                            boxTop + qrSize + 12f, cornerPaint
                        )
                    }
                }
            }
        }

        // ---- Footer ----
        val footerY = pageHeight - (margin * 0.55f).coerceAtLeast(16f)
        canvas.drawText("شكراً لتعاملكم معنا — $storeName", pageWidth / 2f, footerY, footerPaint)
        cornerPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(
            "صفحة ${Numbers.int(pageIndex + 1)} من ${Numbers.int(totalPages)}",
            left, footerY, cornerPaint
        )
        if (storePhone.isNotBlank()) {
            cornerPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(storePhone, right, footerY, cornerPaint)
        }
    }
}

/** Share/save PDF generator: renders the invoice at A4 through [InvoiceRenderer]. */
class InvoicePdfGenerator(private val context: Context) {

    fun generate(
        data: InvoiceWithItems,
        storeName: String,
        storePhone: String,
        remainingOverride: Double? = null,
        logo: Bitmap? = null,
        paidOverride: Double? = null,
        returnsTotal: Double = 0.0,
        displayUnit: DisplayUnit = DisplayUnit.OLD,
        showQr: Boolean = false
    ): File {
        val dir = File(context.filesDir, "invoices").apply { mkdirs() }
        val file = File(dir, "${data.invoice.serial}.pdf")
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val pages = InvoiceRenderer.pageCount(
            data, pageWidth.toFloat(), pageHeight.toFloat(), margin,
            emphasisTypeface = AppFonts.medium(context)
        )
        val doc = PdfDocument()
        for (pageIndex in 0 until pages) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
            val page = doc.startPage(pageInfo)
            InvoiceRenderer.renderPage(
                canvas = page.canvas,
                data = data,
                storeName = storeName,
                storePhone = storePhone,
                pageIndex = pageIndex,
                totalPages = pages,
                pageWidth = pageWidth.toFloat(),
                pageHeight = pageHeight.toFloat(),
                margin = margin,
                remainingOverride = remainingOverride,
                logo = logo,
                paidOverride = paidOverride,
                returnsTotal = returnsTotal,
                displayUnit = displayUnit,
                regularTypeface = AppFonts.regular(context),
                emphasisTypeface = AppFonts.medium(context),
                shopNameTypeface = AppFonts.black(context),
                showQr = showQr
            )
            doc.finishPage(page)
        }
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    /**
     * Prints through the Android Print Framework at the printer's ACTUAL paper size:
     * the adapter learns the media size in onLayout, reports the true page count,
     * and renders each page with [InvoiceRenderer] at that size and those margins.
     */
    fun print(
        context: Context,
        data: InvoiceWithItems,
        storeName: String,
        storePhone: String,
        remainingOverride: Double? = null,
        logo: Bitmap? = null,
        paidOverride: Double? = null,
        returnsTotal: Double = 0.0,
        displayUnit: DisplayUnit = DisplayUnit.OLD,
        showQr: Boolean = false
    ) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val jobName = data.invoice.serial
        manager.print(
            jobName,
            InvoicePrintAdapter(
                data, storeName, storePhone, jobName, remainingOverride, logo,
                paidOverride, returnsTotal, displayUnit,
                AppFonts.regular(context), AppFonts.medium(context), AppFonts.black(context),
                showQr
            ),
            null
        )
    }

    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    companion object {
        /** wa.me deep link with a formatted text summary (English numerals via [Numbers]). */
        fun whatsAppSummaryUri(
            data: InvoiceWithItems,
            storeName: String,
            remainingOverride: Double? = null,
            paidOverride: Double? = null,
            returnsTotal: Double = 0.0,
            displayUnit: DisplayUnit = DisplayUnit.OLD
        ): Uri? {
            val digits = normalizeWhatsAppNumber(data.invoice.customerPhone) ?: return null
            val sb = StringBuilder()
            sb.append("فاتورة ").append(data.invoice.serial).append(" — ").append(storeName).append('\n')
            sb.append("التاريخ: ").append(Numbers.formatDateTime(data.invoice.createdAt)).append('\n')
            sb.append("--------------------------").append('\n')
            data.items.forEach { item ->
                sb.append(item.displayName).append(" × ").append(Numbers.qty(item.quantity))
                    .append(" = ").append(Currency.displayNumber(item.lineTotal, displayUnit)).append('\n')
            }
            sb.append("--------------------------").append('\n')
            sb.append("المجموع: ").append(Currency.displayMoney(data.invoice.total, displayUnit)).append('\n')
            // dev.7 audit: same derived figures as every other output —
            // returns line when any, and المدفوع is the live display-paid,
            // not the sale-time snapshot.
            if (returnsTotal > 0.0) {
                sb.append("المرتجعات: ").append(Currency.displayMoney(returnsTotal, displayUnit)).append('\n')
            }
            sb.append("المدفوع: ").append(Currency.displayMoney(paidOverride ?: data.invoice.paid, displayUnit)).append('\n')
            // v1.8.1 outputs audit: the summary sent to the customer carries
            // the same truthful remaining as the screen and the PDF.
            sb.append("المتبقي: ").append(Currency.displayMoney(remainingOverride ?: data.invoice.remaining, displayUnit))
            // v1.2-dev.3: a USD-issued invoice's summary names its frozen
            // dollar total + captured rate; SYP summaries are unchanged.
            if (data.invoice.isUsd) {
                val usdTotal = data.invoice.totalCurrency
                    ?: Currency.sypToUsd(data.invoice.total, data.invoice.rateSellOld)
                if (usdTotal != null) {
                    sb.append('\n').append("الإجمالي بالدولار: ").append(Currency.moneyUsd(usdTotal))
                    data.invoice.rateSellOld?.let { rate ->
                        sb.append(" (بسعر صرف ").append(Currency.displayMoney(rate, displayUnit)).append("/$)")
                    }
                }
            }
            return Uri.parse("https://wa.me/$digits?text=${Uri.encode(sb.toString())}")
        }
    }
}

/**
 * Print adapter that re-renders the invoice at the printer's chosen paper size.
 * onLayout stores the real media size + margins and reports the computed page count;
 * onWrite builds a fresh PdfDocument at exactly that size (never a copied A4 file).
 */
class InvoicePrintAdapter(
    private val data: InvoiceWithItems,
    private val storeName: String,
    private val storePhone: String,
    private val jobName: String,
    private val remainingOverride: Double? = null,
    private val logo: Bitmap? = null,
    private val paidOverride: Double? = null,
    private val returnsTotal: Double = 0.0,
    private val displayUnit: DisplayUnit = DisplayUnit.OLD,
    private val regularTypeface: Typeface? = null,
    private val emphasisTypeface: Typeface? = null,
    private val shopNameTypeface: Typeface? = null,
    private val showQr: Boolean = false
) : PrintDocumentAdapter() {

    private var pageWidthPt = 595
    private var pageHeightPt = 842
    private var contentRect = Rect(0, 0, 595, 842)
    private var pageCount = 1

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val media = newAttributes.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
        pageWidthPt = media.widthMils * 72 / 1000
        pageHeightPt = media.heightMils * 72 / 1000
        val margins = newAttributes.minMargins
        val l = (margins?.leftMils ?: 0) * 72 / 1000
        val t = (margins?.topMils ?: 0) * 72 / 1000
        val r = (margins?.rightMils ?: 0) * 72 / 1000
        val b = (margins?.bottomMils ?: 0) * 72 / 1000
        contentRect = Rect(l, t, pageWidthPt - r, pageHeightPt - b)
        pageCount = InvoiceRenderer.pageCount(
            data,
            contentRect.width().toFloat(),
            contentRect.height().toFloat(),
            CONTENT_MARGIN,
            emphasisTypeface = emphasisTypeface
        )
        val changed = oldAttributes == null ||
            oldAttributes.mediaSize != newAttributes.mediaSize ||
            oldAttributes.minMargins != newAttributes.minMargins
        val info = PrintDocumentInfo.Builder(jobName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pageCount)
            .build()
        callback.onLayoutFinished(info, changed)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val doc = PdfDocument()
        val written = mutableListOf<PageRange>()
        try {
            for (pageIndex in 0 until pageCount) {
                if (!shouldWrite(pages, pageIndex)) continue
                if (cancellationSignal?.isCanceled == true) {
                    doc.close()
                    callback.onWriteCancelled()
                    return
                }
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageIndex + 1)
                    .setContentRect(contentRect)
                    .create()
                val page = doc.startPage(pageInfo)
                val canvas = page.canvas
                canvas.save()
                canvas.translate(contentRect.left.toFloat(), contentRect.top.toFloat())
                InvoiceRenderer.renderPage(
                    canvas = canvas,
                    data = data,
                    storeName = storeName,
                    storePhone = storePhone,
                    pageIndex = pageIndex,
                    totalPages = pageCount,
                    pageWidth = contentRect.width().toFloat(),
                    pageHeight = contentRect.height().toFloat(),
                    margin = CONTENT_MARGIN,
                    remainingOverride = remainingOverride,
                    logo = logo,
                    paidOverride = paidOverride,
                    returnsTotal = returnsTotal,
                    displayUnit = displayUnit,
                    regularTypeface = regularTypeface,
                    emphasisTypeface = emphasisTypeface,
                    shopNameTypeface = shopNameTypeface,
                    showQr = showQr
                )
                canvas.restore()
                doc.finishPage(page)
                written += PageRange(pageIndex, pageIndex)
            }
            FileOutputStream(destination.fileDescriptor).use { doc.writeTo(it) }
            callback.onWriteFinished(written.toTypedArray())
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally {
            doc.close()
        }
    }

    private fun shouldWrite(pages: Array<out PageRange>, pageIndex: Int): Boolean {
        for (range in pages) {
            if (range == PageRange.ALL_PAGES) return true
            if (pageIndex in range.start..range.end) return true
        }
        return false
    }

    private companion object {
        /** Internal padding inside the printer's content rect. */
        const val CONTENT_MARGIN = 20f
    }
}
