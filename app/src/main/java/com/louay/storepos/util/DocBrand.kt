package com.louay.storepos.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * DocBrand — the ONE Warm Artisan document identity (1.5 design round, A2).
 *
 * Every customer-facing output — the sales PDF ([InvoiceRenderer]), the
 * purchase PDF ([PurchaseRenderer]) and the Excel exports ([XlsxWriter]) —
 * reads its colours from here, so the paper a customer holds always wears
 * the same terracotta/amber/cream family as the app itself. Before this
 * object, both PDF renderers carried their own duplicated copy of the
 * retired v3 teal palette (0xFF0B7A5C…) and the workbook header hardcoded
 * the same teal a third time; the documents no longer looked like the app
 * and every identity fix had to be made in three places.
 *
 * Values are drawn verbatim from the Warm Artisan light scheme in
 * ui/theme/Theme.kt (documents always render on white, so the light
 * family is the document family):
 *  - [BAND]      = theme primary (terracotta) — band end, table headers,
 *                  the grand-total strip, the Excel header fill.
 *  - [BAND_DEEP] = theme inverseSurface (deep earth) — band start.
 *  - [ACCENT]    = theme secondary (amber) — reserved accent.
 *  - [INK]       = theme onSurface — body ink.
 *  - [MUTED]     = theme onSurfaceVariant — secondary text.
 *  - [WORDS_INK] = theme onSecondaryContainer — the tafqeet line.
 *  - [GRID]      = theme outline — table rules.
 *  - [ZEBRA]     = theme background (cream) — alternating rows.
 *  - [META_FILL] = theme surfaceContainer — the meta card.
 *  - [TOTALS_FILL] = theme surfaceContainerLow — the totals box.
 *  - [DEBT_RED]  = theme error — remaining/debt figures only.
 *
 * Android colour ints serve the Canvas painters; [BAND_HEX] is the same
 * [BAND] in OOXML ARGB-hex form for styles.xml.
 */
object DocBrand {
    val BAND: Int = 0xFFA34D1E.toInt()
    val BAND_DEEP: Int = 0xFF7C3A12.toInt()
    val ACCENT: Int = 0xFFD9903F.toInt()

    val INK: Int = 0xFF47260F.toInt()
    val MUTED: Int = 0xFF8A6A52.toInt()
    val WORDS_INK: Int = 0xFF6B3D0E.toInt()
    val GRID: Int = 0xFFDEC9A4.toInt()
    val ZEBRA: Int = 0xFFFAF2E3.toInt()
    val META_FILL: Int = 0xFFF7E9CF.toInt()
    val TOTALS_FILL: Int = 0xFFFCF6E9.toInt()
    val DEBT_RED: Int = 0xFFB23A26.toInt()

    /** [BAND] as an OOXML ARGB hex string (styles.xml fills). */
    const val BAND_HEX: String = "FFA34D1E"
}

/**
 * Shared drawing helpers for the two PDF renderers (1.5 design round, B).
 *
 * The sales and purchase renderers used to carry their own copies of the
 * logo plate, the name truncation, the meta-card pair and the tafqeet
 * shrink loop; every fix had to be made twice and the two documents
 * drifted (the purchase renderer never got the sales renderer's white
 * logo plate). These helpers are the single copy now — both renderers
 * call them, so the documents cannot drift again. Nothing here changes
 * any drawn shape for inputs that previously fit: single-line names,
 * the logo plate geometry and the tafqeet sizes are byte-identical to
 * the old inline code.
 */
object DocHelpers {

    /** The paint the items-table name column is drawn (and measured) with. */
    fun namePaint(emphasisTypeface: Typeface?): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f
            typeface = emphasisTypeface ?: Typeface.DEFAULT_BOLD
        }

    /**
     * Word-wraps [text] to at most [maxLines] lines within [maxWidth],
     * breaking only on spaces — except a single word wider than the
     * column, which is char-broken. Text that still overflows the last
     * line is ellipsized there («…»); text that fits returns untouched
     * as one line. Arabic words are never split mid-word by this wrap.
     */
    fun wrapName(paint: Paint, text: String, maxWidth: Float, maxLines: Int = 2): List<String> {
        if (maxWidth <= 0f || paint.measureText(text) <= maxWidth) return listOf(text)
        val words = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
        val lines = mutableListOf<String>()
        var current = ""
        var index = 0
        var truncated = false
        while (index < words.size) {
            if (lines.size >= maxLines) {
                truncated = true
                break
            }
            val word = words[index]
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
                index++
            } else if (current.isEmpty()) {
                val count = paint.breakText(word, true, maxWidth, null)
                if (count <= 0) {
                    index++
                    continue
                }
                lines += word.take(count)
                val remainder = word.drop(count)
                if (remainder.isEmpty()) index++ else words[index] = remainder
            } else {
                lines += current
                current = ""
            }
        }
        if (!truncated && current.isNotEmpty()) {
            if (lines.size < maxLines) lines += current else truncated = true
        }
        if (truncated && lines.isNotEmpty()) {
            var last = lines.last()
            while (last.isNotEmpty() && paint.measureText(last + "…") > maxWidth) {
                last = last.dropLast(1)
            }
            lines[lines.lastIndex] = last + "…"
        }
        return lines.ifEmpty { listOf(text) }
    }

    /**
     * Draws [logo] fitted into a 118×58pt box at the band's right edge
     * (aspect preserved, never upscaled past 2.5×) over a white rounded
     * plate, so a transparent or dark logo never turns to mud on the
     * terracotta band gradient. Returns the x the store-name title must
     * anchor to (left of the plate); callers pass a valid logo only.
     */
    fun drawLogoPlate(canvas: Canvas, logo: android.graphics.Bitmap, right: Float, bandH: Float): Float {
        val fit = minOf(118f / logo.width, 58f / logo.height).coerceAtMost(2.5f)
        val logoW = logo.width * fit
        val logoH = logo.height * fit
        val logoLeft = right - logoW
        val logoTop = (bandH - logoH) / 2f
        val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRoundRect(
            RectF(logoLeft - 6f, logoTop - 6f, right, logoTop + logoH + 6f),
            8f, 8f, platePaint
        )
        canvas.drawBitmap(logo, null, RectF(logoLeft, logoTop, right, logoTop + logoH), null)
        return logoLeft - 12f
    }

    /**
     * One meta-card pair: Arabic [label] flush right at [anchorRight],
     * its [value] immediately left of the label — separate measured runs,
     * so the bidi algorithm never touches a mixed label/value string.
     */
    fun metaPair(
        canvas: Canvas,
        labelPaint: Paint,
        label: String,
        value: String,
        anchorRight: Float,
        baseline: Float,
        valuePaint: Paint
    ) {
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(label, anchorRight, baseline, labelPaint)
        val labelW = labelPaint.measureText(label)
        valuePaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(value, anchorRight - labelW - 6f, baseline, valuePaint)
    }

    /**
     * Shrinks [paint] from 11.5pt down (never below 8pt) until [line]
     * fits [maxWidth] — the tafqeet line's long-amount rule, shared by
     * both renderers.
     */
    fun fitTafqeetLine(paint: Paint, line: String, maxWidth: Float) {
        var size = 11.5f
        paint.textSize = size
        while (paint.measureText(line) > maxWidth && size > 8f) {
            size -= 0.5f
            paint.textSize = size
        }
    }

    /**
     * Draws [content] as a QR code inside a white [size]×[size] square
     * at ([left], [top]) — black modules, error correction M, UTF-8.
     * Returns false (drawing nothing) when encoding fails, so a QR
     * problem can never break an invoice. The white square is drawn
     * first so the code reads on the totals area's cream fill too.
     */
    fun drawQr(canvas: Canvas, content: String, left: Float, top: Float, size: Float): Boolean {
        if (content.isBlank() || size <= 0f) return false
        return try {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
            val whitePaint = Paint().apply { color = Color.WHITE }
            canvas.drawRect(left, top, left + size, top + size, whitePaint)
            val cell = size / matrix.width
            val blackPaint = Paint().apply { color = Color.BLACK }
            for (row in 0 until matrix.height) {
                for (col in 0 until matrix.width) {
                    if (matrix.get(col, row)) {
                        canvas.drawRect(
                            left + col * cell, top + row * cell,
                            left + (col + 1) * cell, top + (row + 1) * cell,
                            blackPaint
                        )
                    }
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
