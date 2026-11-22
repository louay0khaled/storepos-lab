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
import com.louay.storepos.data.local.PaymentModes
import com.louay.storepos.data.local.PurchaseItemEntity
import com.louay.storepos.data.local.PurchaseWithItems
import java.io.File
import java.io.FileOutputStream

/**
 * Purchase-invoice PDF rendering (v1.2-dev.4) — the deliberate parallel of
 * [InvoiceRenderer] for the BUYING side of the shop: same visual language
 * (identity band, meta card, full-grid items table, totals box, tafqeet,
 * signature row, footer), with supplier meta and a «فاتورة شراء» title.
 * It is a separate renderer on purpose: the sales renderer's output for
 * SYP invoices is a frozen, owner-approved artifact and must not move.
 *
 * Same layout discipline as the sales renderer: Arabic labels and Latin
 * values are always separate measured drawText runs (no bidi scrambling),
 * and every numeral goes through [Numbers] — English digits only.
 * Pagination is deterministic: [pageCount] and [renderPage] share one
 * layout function and can never disagree.
 */
object PurchaseRenderer {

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
     * Totals-block height for one purchase: a USD-issued purchase carries
     * two extra currency rows (frozen USD total + captured BUY rate), so
     * its block is taller — exactly the sales renderer's dev.3 rule.
     */
    private fun totalsHeight(data: PurchaseWithItems): Float =
        if (data.purchase.isUsd) TOTALS_H + USD_TOTALS_EXTRA_H else TOTALS_H

    /** Row height for an item: one name line keeps the classic 30pt row;
     *  a wrapped two-line name grows by exactly one text line (16pt), so
     *  neighbouring columns stay vertically centred in the taller row. */
    private fun rowHeightFor(lineCount: Int): Float =
        if (lineCount <= 1) ROW_H else ROW_H + 16f

    /**
     * Per-item row heights for one purchase: the name column's width
     * (40% of the content width, minus cell padding) decides how many
     * lines each name wraps to. [namePaint] must be the paint the name
     * column is drawn with, or pagination and rendering can disagree.
     */
    private fun itemHeights(
        items: List<PurchaseItemEntity>,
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

    /** Deterministic pagination shared by [pageCount] and [renderPage]. */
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
        data: PurchaseWithItems,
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
        data: PurchaseWithItems,
        storeName: String,
        storePhone: String,
        pageIndex: Int,
        totalPages: Int,
        pageWidth: Float,
        pageHeight: Float,
        margin: Float,
        logo: Bitmap? = null,
        remainingOverride: Double? = null,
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
        val purchase = data.purchase
        // DB v11: «المتبقي» prints the TRUTHFUL shared-ledger figure the
        // purchase screen shows (stored remaining minus the supplier's
        // later settlements, FIFO) when the caller passes it; the stored
        // purchase-time value is only the fallback. «المدفوع» then derives
        // as total − displayRemaining so the box visibly foots, exactly
        // like the sales renderer (stored paid + stored remaining).
        val displayRemaining = remainingOverride ?: purchase.remaining
        val displayPaid = if (remainingOverride != null) {
            purchase.total - displayRemaining
        } else {
            purchase.paid
        }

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

        // ---- Header band: store identity on the right, purchase meta on the left ----
        canvas.drawRect(0f, 0f, pageWidth, BAND_H, bandPaint)
        // Owner logo (same fit rule as the sales renderer), first page only.
        var titleRight = right
        if (logo != null && pageIndex == 0 && logo.width > 0 && logo.height > 0) {
            // 1.5 B: the shared white plate (DocHelpers) — the purchase
            // renderer never had one; a transparent or dark logo used
            // to turn to mud on the band gradient.
            titleRight = DocHelpers.drawLogoPlate(canvas, logo, right, BAND_H)
        }
        titlePaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(storeName, titleRight, 46f, titlePaint)
        subPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("فاتورة شراء", titleRight, 74f, subPaint)
        if (storePhone.isNotBlank()) {
            val labelW = subPaint.measureText("فاتورة شراء")
            canvas.drawText("$storePhone •", titleRight - labelW - 10f, 74f, subPaint)
        }
        serialLabelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("رقم فاتورة الشراء", left, 32f, serialLabelPaint)
        serialPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(purchase.serial, left, 56f, serialPaint)
        datePaint.textAlign = Paint.Align.LEFT
        canvas.drawText(Numbers.formatDateTime(purchase.createdAt), left, 78f, datePaint)

        // ---- Meta card (first page only): supplier / payment pairs ----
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

            metaPair("المورّد:", purchase.supplierName, labelRx, row1, metaValueBold)
            metaPair("طريقة الدفع:", PaymentModes.label(purchase.paymentMode), labelLx, row1, metaValue)
            if (purchase.supplierPhone.isNotBlank()) {
                metaPair("الهاتف:", purchase.supplierPhone, labelRx, row2, metaValue)
            }
            val status = if (displayRemaining == 0.0) "مدفوعة بالكامل" else "متبقٍّ للمورّد"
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
        canvas.drawText("سعر الشراء", totalRight + 8f, hy, headerCell)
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
            // Item costs are stored SYP-canonical even on USD purchases.
            canvas.drawText(Currency.displayNumber(item.unitCost, displayUnit), totalRight + 8f, valueBaseline, cellPaint)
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
            val rowsH = if (purchase.isUsd) 78f + USD_TOTALS_EXTRA_H else 78f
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
            totalRow("المجموع الكلي", Currency.displayNumber(purchase.total, displayUnit), boxTop + 26f, totalValue)
            totalRow("المدفوع", Currency.displayNumber(displayPaid, displayUnit), boxTop + 50f, totalValue)
            val remainingPaint = Paint(totalValue).apply {
                color = if (displayRemaining > 0) DEBT_RED else INK
                typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
            }
            totalRow("المتبقي للمورّد", Currency.displayNumber(displayRemaining, displayUnit), boxTop + 74f, remainingPaint)
            if (purchase.isUsd) {
                // Currency block: the frozen USD total and the BUY rate the
                // costs were converted at; the SYP equivalent is the
                // canonical total printed directly above.
                val usdTotal = purchase.totalCurrency
                    ?: purchase.rateBuyOld?.let { rate ->
                        if (rate > 0.0) Currency.roundUsd(purchase.total / rate) else null
                    }
                if (usdTotal != null) {
                    totalRow("الإجمالي بالدولار", Currency.moneyUsd(usdTotal), boxTop + 98f, totalValue)
                }
                if (purchase.rateBuyOld != null) {
                    totalRow(
                        "سعر الصرف (شراء)",
                        Currency.displayMoney(purchase.rateBuyOld, displayUnit) + "/$",
                        boxTop + 122f, totalValue
                    )
                }
            }

            // Grand-total strip: label right, amount left with «ل.س» immediately left of the digits.
            val stripBaseline = stripTop + 24f
            stripLabel.textAlign = Paint.Align.RIGHT
            canvas.drawText("إجمالي الشراء", boxRight - 12f, stripBaseline, stripLabel)
            val amountText = Currency.displayNumber(purchase.total, displayUnit)
            val unitWord = Currency.displayUnitLabel(displayUnit)
            val currencyW = stripValue.measureText(unitWord)
            val amountX = boxLeft + 12f + currencyW + 7f
            stripValue.textAlign = Paint.Align.LEFT
            canvas.drawText(unitWord, boxLeft + 12f, stripBaseline, stripValue)
            canvas.drawText(amountText, amountX, stripBaseline, stripValue)

            // Amount in words — the same tafqeet line professional invoices carry.
            // v1.3: the words spell the amount ON THE PRINTED SCALE, like sales.
            val words = Tafqeet.amountWords(Currency.toDisplay(purchase.total, displayUnit))
            if (words != null) {
                val line = "المبلغ بالأحرف: $words فقط لا غير"
                DocHelpers.fitTafqeetLine(wordsPaint, line, width)
                wordsPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(line, right, boxTop + boxH + 28f, wordsPaint)
            }

            // Signature row near the bottom, above the footer.
            val sigY = pageHeight - margin - 62f
            sigPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("توقيع المستلم:", right, sigY, sigPaint)
            val receiverW = sigPaint.measureText("توقيع المستلم:")
            canvas.drawLine(right - receiverW - 118f, sigY + 2f, right - receiverW - 10f, sigY + 2f, dashPaint)
            sigPaint.textAlign = Paint.Align.LEFT
            canvas.drawText("توقيع المورّد:", left, sigY, sigPaint)
            val supplierW = sigPaint.measureText("توقيع المورّد:")
            canvas.drawLine(left + supplierW + 10f, sigY + 2f, left + supplierW + 118f, sigY + 2f, dashPaint)

            // 1.5 B optional QR: serial + total + shop phone, in the
            // free space right of the totals box. Drawn only when it
            // fits clear of the box, the tafqeet line and the signature
            // row — otherwise silently skipped, never overlapping.
            if (showQr) {
                val qrSize = 72f
                val qrLeft = right - qrSize
                if (qrLeft > boxRight + 8f && boxTop + qrSize + 16f <= sigY) {
                    val qrContent = buildString {
                        append("فاتورة شراء: ").append(purchase.serial).append('\n')
                        append("الإجمالي: ")
                            .append(Currency.displayNumber(purchase.total, displayUnit)).append('\n')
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
        canvas.drawText("فاتورة شراء — $storeName", pageWidth / 2f, footerY, footerPaint)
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

/** Share/save PDF generator for purchases: renders at A4 through [PurchaseRenderer]. */
class PurchasePdfGenerator(private val context: Context) {

    fun generate(
        data: PurchaseWithItems,
        storeName: String,
        storePhone: String,
        logo: Bitmap? = null,
        remainingOverride: Double? = null,
        displayUnit: DisplayUnit = DisplayUnit.OLD,
        showQr: Boolean = false
    ): File {
        val dir = File(context.filesDir, "purchases").apply { mkdirs() }
        val file = File(dir, "${data.purchase.serial}.pdf")
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f
        val pages = PurchaseRenderer.pageCount(
            data, pageWidth.toFloat(), pageHeight.toFloat(), margin,
            emphasisTypeface = AppFonts.medium(context)
        )
        val doc = PdfDocument()
        for (pageIndex in 0 until pages) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex + 1).create()
            val page = doc.startPage(pageInfo)
            PurchaseRenderer.renderPage(
                canvas = page.canvas,
                data = data,
                storeName = storeName,
                storePhone = storePhone,
                pageIndex = pageIndex,
                totalPages = pages,
                pageWidth = pageWidth.toFloat(),
                pageHeight = pageHeight.toFloat(),
                margin = margin,
                logo = logo,
                remainingOverride = remainingOverride,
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

    /** Prints through the Android Print Framework at the printer's ACTUAL paper size. */
    fun print(
        context: Context,
        data: PurchaseWithItems,
        storeName: String,
        storePhone: String,
        logo: Bitmap? = null,
        remainingOverride: Double? = null,
        displayUnit: DisplayUnit = DisplayUnit.OLD,
        showQr: Boolean = false
    ) {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val jobName = data.purchase.serial
        manager.print(
            jobName,
            PurchasePrintAdapter(
                data, storeName, storePhone, jobName, logo, remainingOverride, displayUnit,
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
        /** wa.me deep link with a formatted purchase summary (English numerals via [Numbers]). */
        fun whatsAppSummaryUri(
            data: PurchaseWithItems,
            storeName: String,
            remainingOverride: Double? = null,
            displayUnit: DisplayUnit = DisplayUnit.OLD
        ): Uri? {
            val digits = normalizeWhatsAppNumber(data.purchase.supplierPhone) ?: return null
            val purchase = data.purchase
            val sb = StringBuilder()
            sb.append("فاتورة شراء ").append(purchase.serial).append(" — ").append(storeName).append('\n')
            sb.append("التاريخ: ").append(Numbers.formatDateTime(purchase.createdAt)).append('\n')
            sb.append("--------------------------").append('\n')
            data.items.forEach { item ->
                sb.append(item.displayName).append(" × ").append(Numbers.qty(item.quantity))
                    .append(" = ").append(Currency.displayNumber(item.lineTotal, displayUnit)).append('\n')
            }
            sb.append("--------------------------").append('\n')
            // DB v11: the summary carries the same truthful ledger figures
            // as the screen/PDF when the caller passes the live remaining —
            // paid derives as total − remaining so the three lines foot.
            val displayRemaining = remainingOverride ?: purchase.remaining
            val displayPaid = if (remainingOverride != null) {
                purchase.total - displayRemaining
            } else {
                purchase.paid
            }
            sb.append("المجموع: ").append(Currency.displayMoney(purchase.total, displayUnit)).append('\n')
            sb.append("المدفوع: ").append(Currency.displayMoney(displayPaid, displayUnit)).append('\n')
            sb.append("المتبقي: ").append(Currency.displayMoney(displayRemaining, displayUnit))
            if (purchase.isUsd) {
                val usdTotal = purchase.totalCurrency
                    ?: purchase.rateBuyOld?.let { rate ->
                        if (rate > 0.0) Currency.roundUsd(purchase.total / rate) else null
                    }
                if (usdTotal != null) {
                    sb.append('\n').append("الإجمالي بالدولار: ").append(Currency.moneyUsd(usdTotal))
                    purchase.rateBuyOld?.let { rate ->
                        sb.append(" (بسعر شراء ").append(Currency.displayMoney(rate, displayUnit)).append("/$)")
                    }
                }
            }
            return Uri.parse("https://wa.me/$digits?text=${Uri.encode(sb.toString())}")
        }
    }
}

/** Print adapter that re-renders the purchase at the printer's chosen paper size. */
class PurchasePrintAdapter(
    private val data: PurchaseWithItems,
    private val storeName: String,
    private val storePhone: String,
    private val jobName: String,
    private val logo: Bitmap? = null,
    private val remainingOverride: Double? = null,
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
        pageCount = PurchaseRenderer.pageCount(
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
                PurchaseRenderer.renderPage(
                    canvas = canvas,
                    data = data,
                    storeName = storeName,
                    storePhone = storePhone,
                    pageIndex = pageIndex,
                    totalPages = pageCount,
                    pageWidth = contentRect.width().toFloat(),
                    pageHeight = contentRect.height().toFloat(),
                    margin = CONTENT_MARGIN,
                    logo = logo,
                    remainingOverride = remainingOverride,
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
