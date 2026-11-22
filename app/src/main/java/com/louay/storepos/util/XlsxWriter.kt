package com.louay.storepos.util

import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Number presentation for numeric cells, wired to styles.xml number formats. */
enum class XlsxNumFormat { PLAIN, MONEY, QTY }

/** One spreadsheet cell: text (inline string), a real number (formatted by Excel),
 * or a real date (an Excel serial with a date number format — sortable and
 * filterable as a date in Excel/Sheets, unlike a date-shaped text string). */
sealed interface XlsxCell {
    data class Text(val value: String) : XlsxCell
    data class Num(val value: Double, val format: XlsxNumFormat = XlsxNumFormat.PLAIN) : XlsxCell

    /**
     * A real date cell: [epochMs] is wall-clock milliseconds (device
     * timezone) rendered as an Excel serial, so the column sorts and
     * filters chronologically. [withTime] keeps the time-of-day part;
     * false renders a date-only cell (time truncated to midnight).
     */
    data class Date(val epochMs: Long, val withTime: Boolean = true) : XlsxCell
}

/**
 * An image embedded in a sheet (v1.9 — the owner's logo). Raw PNG bytes plus
 * their pixel dimensions; the writer caps the display size (see drawingXml).
 */
data class XlsxImage(
    val pngBytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int
) {
    override fun equals(other: Any?): Boolean =
        other is XlsxImage && widthPx == other.widthPx && heightPx == other.heightPx &&
            pngBytes.contentEquals(other.pngBytes)

    override fun hashCode(): Int =
        31 * (31 * pngBytes.contentHashCode() + widthPx) + heightPx
}

/** One worksheet: name, header labels, data rows and optional column widths (in characters). */
data class XlsxSheet(
    val name: String,
    val headers: List<String>,
    val rows: List<List<XlsxCell>>,
    val columnWidths: List<Double>? = null,
    /**
     * Optional header image (v1.9; reserved-band layout since v1.9.2): when
     * present, the writer reserves a band of empty rows at the top of the
     * sheet sized to the image's displayed height, anchors the image wholly
     * inside that band, and shifts the header + data rows below it — the
     * image can never overlap table data (the v1.9 layout floated it over
     * the header corner and the first data rows).
     */
    val headerImage: XlsxImage? = null,
    /**
     * Register sheets (1.5 round, A2): emit an AutoFilter over the header
     * row + data rows so the owner can filter the register in Excel.
     */
    val autoFilter: Boolean = false,
    /**
     * Register sheets (1.5 round, A2): 0-based indices of the money
     * columns a trailing totals row sums with real SUM formulas (the
     * computed value rides along as each formula's cached result). The
     * «المجموع» label rides in the first column. Empty = no totals row.
     */
    val totalsColumns: Set<Int> = emptySet(),
    /**
     * 0-based indices of free-text columns whose long values WRAP inside
     * the cell (the variant summary, the returned-items summary, payment
     * notes) instead of spilling across neighbouring cells and off the
     * printed page (the owner's «فاشل بامتياز» export: the variants text
     * ran past the sheet edge and was clipped mid-token).
     */
    val wrapColumns: Set<Int> = emptySet()
)

/**
 * Minimal hand-rolled OOXML (.xlsx) writer — ZipOutputStream + XML strings, no dependencies.
 * Print-ready output: bold white header row on the Warm Artisan band fill ([DocBrand]), frozen top row,
 * landscape + fit-to-page setup, and print titles repeating the header row on every page.
 * Every sheet is right-to-left, and numbers embedded in Arabic text cells are
 * LRM-protected so weak-bidi viewers cannot print them reversed (see protectNumbers).
 * Opens in Microsoft Excel and Google Sheets.
 */
object XlsxWriter {

    // Style indices in styles.xml cellXfs.
    private const val STYLE_DEFAULT = 0
    private const val STYLE_HEADER = 1
    private const val STYLE_NUMBER = 2 // #,##0
    private const val STYLE_QTY = 3    // #,##0.###
    private const val STYLE_MONEY = 4  // #,##0.00
    private const val STYLE_TOTAL_MONEY = 5 // bold #,##0.00 (totals row, 1.5 A2)
    private const val STYLE_TOTAL_LABEL = 6 // bold plain (totals label, 1.5 A2)
    private const val STYLE_DATE_TIME = 7 // yyyy/mm/dd hh:mm (owner numeric-date law)
    private const val STYLE_DATE = 8 // yyyy/mm/dd (owner numeric-date law)
    // Alternating-row (zebra) variants, 1.5 wave B: the same formats on
    // the cream stripe fill, so long registers stay readable row by row.
    private const val STYLE_TEXT_STRIPE = 9
    private const val STYLE_NUMBER_STRIPE = 10
    private const val STYLE_QTY_STRIPE = 11
    private const val STYLE_MONEY_STRIPE = 12
    private const val STYLE_DATE_TIME_STRIPE = 13
    private const val STYLE_DATE_STRIPE = 14
    // Wrapped-text variants (owner fix round): long free-text columns
    // (variant summaries, return summaries, notes) wrap inside the cell
    // with vertical centring instead of spilling/clipping.
    private const val STYLE_TEXT_WRAP = 15
    private const val STYLE_TEXT_WRAP_STRIPE = 16

    /** [DocBrand.ZEBRA] (cream) as an OOXML ARGB hex string for styles.xml. */
    private const val STRIPE_HEX: String = "FFFAF2E3"

    fun write(file: File, sheets: List<XlsxSheet>) {
        require(sheets.isNotEmpty()) { "لا توجد أوراق للتصدير" }
        file.parentFile?.mkdirs()
        // v1.9 image support: each image-bearing sheet gets its own drawing
        // part (drawing1..K in sheet order) referencing xl/media/imageK.png.
        // Sheets without an image produce EXACTLY the pre-v1.9 package.
        val drawingBySheet = mutableMapOf<Int, Int>()
        sheets.forEachIndexed { index, sheet ->
            if (sheet.headerImage != null) drawingBySheet[index] = drawingBySheet.size + 1
        }
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putEntry("[Content_Types].xml", contentTypes(sheets.size, drawingBySheet.size))
            zip.putEntry("_rels/.rels", rootRels())
            zip.putEntry("docProps/core.xml", coreProps())
            zip.putEntry("docProps/app.xml", appProps(sheets))
            zip.putEntry("xl/workbook.xml", workbook(sheets))
            zip.putEntry("xl/_rels/workbook.xml.rels", workbookRels(sheets.size))
            zip.putEntry("xl/styles.xml", styles())
            sheets.forEachIndexed { index, sheet ->
                zip.putEntry(
                    "xl/worksheets/sheet${index + 1}.xml",
                    worksheet(sheet, drawingBySheet.containsKey(index))
                )
                val drawingIndex = drawingBySheet[index]
                if (drawingIndex != null) {
                    zip.putEntry(
                        "xl/worksheets/_rels/sheet${index + 1}.xml.rels",
                        sheetRels(drawingIndex)
                    )
                }
            }
            drawingBySheet.entries.sortedBy { it.value }.forEach { (sheetIndex, drawingIndex) ->
                val image = sheets[sheetIndex].headerImage!!
                zip.putEntryBytes("xl/media/image$drawingIndex.png", image.pngBytes)
                zip.putEntry("xl/drawings/drawing$drawingIndex.xml", drawingXml(image))
                zip.putEntry(
                    "xl/drawings/_rels/drawing$drawingIndex.xml.rels",
                    drawingRels(drawingIndex)
                )
            }
        }
    }

    private fun ZipOutputStream.putEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun ZipOutputStream.putEntryBytes(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun contentTypes(sheetCount: Int, drawingCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        sb.append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        sb.append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (drawingCount > 0) {
            sb.append("""<Default Extension="png" ContentType="image/png"/>""")
        }
        sb.append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        for (i in 1..sheetCount) {
            sb.append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        for (i in 1..drawingCount) {
            sb.append("""<Override PartName="/xl/drawings/drawing$i.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>""")
        }
        sb.append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        sb.append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
        sb.append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
        sb.append("</Types>")
        return sb.toString()
    }

    /** Sheet → drawing relationship (the sheet's only rel when it has an image). */
    private fun sheetRels(drawingIndex: Int): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing$drawingIndex.xml"/>""" +
            """</Relationships>"""

    /** Drawing → image relationship. */
    private fun drawingRels(drawingIndex: Int): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/image$drawingIndex.png"/>""" +
            """</Relationships>"""

    /** Displayed size of [image] in pixels: aspect preserved, capped at 190×64 px. */
    private fun displaySizePx(image: XlsxImage): Pair<Int, Int> {
        val srcW = image.widthPx.coerceAtLeast(1)
        val srcH = image.heightPx.coerceAtLeast(1)
        var wPx = minOf(srcW, 190)
        var hPx = srcH * wPx / srcW
        if (hPx > 64) {
            hPx = 64
            wPx = srcW * hPx / srcH
        }
        return wPx to hPx
    }

    /** Height of one reserved band row, in points (SpreadsheetML row units). */
    private const val BAND_ROW_HEIGHT_PT = 20.0

    /**
     * Rows of reserved band a sheet with [image] needs above its table
     * (v1.9.2): their summed height — BAND_ROW_HEIGHT_PT points each, i.e.
     * ×96/72 px per point — covers the image's displayed height plus a
     * small breathing margin, so the anchored image ends strictly inside
     * the band rows (1..bandRows) and the header row (bandRows + 1) and
     * everything below it stay image-free by construction.
     */
    private fun bandRowCount(image: XlsxImage): Int {
        val (_, hPx) = displaySizePx(image)
        val bandRowPx = BAND_ROW_HEIGHT_PT * 96.0 / 72.0
        return kotlin.math.ceil((hPx + 2.0) / bandRowPx).toInt().coerceIn(1, 6)
    }

    /** 1-based row index of the sheet's header row (1 when there is no image band). */
    private fun headerRowOf(sheet: XlsxSheet): Int =
        sheet.headerImage?.let { bandRowCount(it) + 1 } ?: 1

    /**
     * The drawing part: the logo as a one-cell-anchored picture at the
     * sheet's top-left (A1), aspect preserved, display size capped at
     * 190×64 px (9525 EMU per pixel). Since v1.9.2 the anchor cell sits in
     * the reserved band above the table, so the picture occupies band rows
     * only — never the header or data rows (v1.9 floated it over them).
     */
    private fun drawingXml(image: XlsxImage): String {
        val (wPx, hPx) = displaySizePx(image)
        val cx = (wPx * 9525).toLong()
        val cy = (hPx * 9525).toLong()
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<xdr:oneCellAnchor>""" +
            """<xdr:from><xdr:col>0</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>0</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>""" +
            """<xdr:ext cx="$cx" cy="$cy"/>""" +
            """<xdr:pic>""" +
            """<xdr:nvPicPr><xdr:cNvPr id="1" name="Logo"/><xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr></xdr:nvPicPr>""" +
            """<xdr:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>""" +
            """<xdr:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr>""" +
            """</xdr:pic>""" +
            """<xdr:clientData/>""" +
            """</xdr:oneCellAnchor>""" +
            """</xdr:wsDr>"""
    }

    private fun rootRels(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
            """</Relationships>"""

    private fun coreProps(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
            """<dc:creator>StorePOS</dc:creator><cp:lastModifiedBy>StorePOS</cp:lastModifiedBy>""" +
            """</cp:coreProperties>"""

    private fun appProps(sheets: List<XlsxSheet>): String {
        val titles = sheets.joinToString("") { "<vt:lpstr>${escape(it.name)}</vt:lpstr>" }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">""" +
            """<Application>StorePOS</Application>""" +
            """<TitlesOfParts><vt:vector size="${sheets.size}" baseType="lpstr">$titles</vt:vector></TitlesOfParts>""" +
            """</Properties>"""
    }

    private fun workbook(sheets: List<XlsxSheet>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("""<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="20000" windowHeight="10000" rightToLeft="1"/></bookViews>""")
        sb.append("<sheets>")
        sheets.forEachIndexed { index, sheet ->
            sb.append("""<sheet name="${escape(sheet.name)}" sheetId="${index + 1}" r:id="rId${index + 1}"/>""")
        }
        sb.append("</sheets>")
        // Print titles: repeat the HEADER row on every printed page of every
        // sheet — row 1 normally, or the shifted header row (below the
        // reserved image band) on logo-bearing sheets (v1.9.2).
        sb.append("<definedNames>")
        sheets.forEachIndexed { index, sheet ->
            val headerRow = headerRowOf(sheet)
            sb.append(
                """<definedName name="_xlnm.Print_Titles" localSheetId="$index">'${escape(sheet.name)}'!${'$'}$headerRow:${'$'}$headerRow</definedName>"""
            )
        }
        sb.append("</definedNames>")
        sb.append("</workbook>")
        return sb.toString()
    }

    private fun workbookRels(sheetCount: Int): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            sb.append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        sb.append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun styles(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="5">""" +
            """<numFmt numFmtId="164" formatCode="#,##0"/>""" +
            """<numFmt numFmtId="165" formatCode="#,##0.###"/>""" +
            """<numFmt numFmtId="166" formatCode="#,##0.00"/>""" +
            """<numFmt numFmtId="167" formatCode="yyyy/mm/dd hh:mm"/>""" +
            """<numFmt numFmtId="168" formatCode="yyyy/mm/dd"/>""" +
            """</numFmts>""" +
            """<fonts count="3">""" +
            """<font><sz val="11"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/></font>""" +
            """</fonts>""" +
            """<fills count="4">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="${DocBrand.BAND_HEX}"/><bgColor rgb="${DocBrand.BAND_HEX}"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="$STRIPE_HEX"/><bgColor rgb="$STRIPE_HEX"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="17">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="166" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="166" fontId="2" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>""" +
            """<xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
            """<xf numFmtId="167" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="168" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>""" +
            """<xf numFmtId="0" fontId="0" fillId="3" borderId="0" xfId="0" applyFill="1"/>""" +
            """<xf numFmtId="164" fontId="0" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFill="1"/>""" +
            """<xf numFmtId="165" fontId="0" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFill="1"/>""" +
            """<xf numFmtId="166" fontId="0" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFill="1"/>""" +
            """<xf numFmtId="167" fontId="0" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFill="1"/>""" +
            """<xf numFmtId="168" fontId="0" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFill="1"/>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment wrapText="1" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="3" borderId="0" xfId="0" applyFill="1" applyAlignment="1"><alignment wrapText="1" vertical="center"/></xf>""" +
            """</cellXfs>""" +
            """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
            """</styleSheet>"""

    private fun worksheet(sheet: XlsxSheet, hasDrawing: Boolean = false): String {
        // v1.9.2 reserved image band: with a header image, bandRows empty
        // rows sit above the table and the header/data shift below them;
        // without one, headerRow = 1 and the sheet is exactly pre-v1.9.2.
        val headerRow = headerRowOf(sheet)
        val bandRows = headerRow - 1
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("""<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>""")
        // Freeze everything above the first data row (the band + header).
        val firstDataRow = headerRow + 1
        sb.append(
            """<sheetViews><sheetView workbookViewId="0" rightToLeft="1">""" +
                """<pane ySplit="$headerRow" topLeftCell="A$firstDataRow" activePane="bottomLeft" state="frozen"/>""" +
                """<selection pane="bottomLeft" activeCell="A$firstDataRow" sqref="A$firstDataRow"/>""" +
                """</sheetView></sheetViews>"""
        )
        sb.append("""<sheetFormatPr defaultRowHeight="15"/>""")
        val widths = sheet.columnWidths
        if (widths != null && widths.isNotEmpty()) {
            sb.append("<cols>")
            widths.forEachIndexed { index, width ->
                sb.append("""<col min="${index + 1}" max="${index + 1}" width="${formatNumber(width)}" customWidth="1"/>""")
            }
            sb.append("</cols>")
        }
        sb.append("<sheetData>")
        // Reserved band rows (logo only): empty, heights sized to the image.
        for (bandRow in 1..bandRows) {
            sb.append("""<row r="$bandRow" ht="${formatNumber(BAND_ROW_HEIGHT_PT)}" customHeight="1"/>""")
        }
        // Header row (ht fits two wrapped lines: the long Arabic headers
        // — «قيمة المخزون (بسعر الشراء) (ل.س جديدة)» — wrap instead of
        // running into their neighbours, the owner's crowding defect).
        sb.append("""<row r="$headerRow" ht="30" customHeight="1">""")
        sheet.headers.forEachIndexed { col, header ->
            sb.append(inlineStringCell(cellRef(col, headerRow), header, STYLE_HEADER))
        }
        sb.append("</row>")
        sheet.rows.forEachIndexed { rowIndex, row ->
            val r = headerRow + 1 + rowIndex
            // Zebra striping (1.5 wave B): every second data row rides
            // the cream fill; the header and totals rows never stripe.
            val striped = rowIndex % 2 == 1
            sb.append("""<row r="$r">""")
            row.forEachIndexed { col, cell ->
                sb.append(
                    when (cell) {
                        is XlsxCell.Text -> inlineStringCell(
                            cellRef(col, r), cell.value,
                            when {
                                col in sheet.wrapColumns && striped -> STYLE_TEXT_WRAP_STRIPE
                                col in sheet.wrapColumns -> STYLE_TEXT_WRAP
                                striped -> STYLE_TEXT_STRIPE
                                else -> STYLE_DEFAULT
                            }
                        )
                        is XlsxCell.Num -> numberCell(cellRef(col, r), cell, striped)
                        is XlsxCell.Date -> dateCell(cellRef(col, r), cell, striped)
                    }
                )
            }
            sb.append("</row>")
        }
        // Totals row (1.5 A2): real SUM formulas over the sheet's money
        // columns. Each formula carries its computed value as the cached
        // result, so a reader that does not recalculate on open still
        // shows the figure; the «المجموع» label rides in the first column.
        if (sheet.totalsColumns.isNotEmpty() && sheet.rows.isNotEmpty()) {
            val totalsRow = headerRow + 1 + sheet.rows.size
            val lastDataRow = headerRow + sheet.rows.size
            sb.append("""<row r="$totalsRow">""")
            if (0 !in sheet.totalsColumns) {
                sb.append(inlineStringCell(cellRef(0, totalsRow), "المجموع", STYLE_TOTAL_LABEL))
            }
            for (col in sheet.totalsColumns.sorted()) {
                val letters = columnLetters(col)
                val cached = sheet.rows.sumOf { row ->
                    (row.getOrNull(col) as? XlsxCell.Num)?.value ?: 0.0
                }
                sb.append(
                    """<c r="$letters$totalsRow" s="$STYLE_TOTAL_MONEY">""" +
                        """<f>SUM($letters$firstDataRow:$letters$lastDataRow)</f>""" +
                        """<v>${formatNumber(cached)}</v></c>"""
                )
            }
            sb.append("</row>")
        }
        sb.append("</sheetData>")
        // AutoFilter (1.5 A2) on register sheets: header row + data rows.
        if (sheet.autoFilter && sheet.headers.isNotEmpty() && sheet.rows.isNotEmpty()) {
            val lastCol = columnLetters(sheet.headers.size - 1)
            val lastRow = headerRow + sheet.rows.size
            sb.append("""<autoFilter ref="A$headerRow:$lastCol$lastRow"/>""")
        }
        sb.append("""<pageMargins left="0.4" right="0.4" top="0.6" bottom="0.6" header="0.3" footer="0.3"/>""")
        sb.append("""<pageSetup paperSize="9" orientation="landscape" fitToWidth="1" fitToHeight="0"/>""")
        // Schema order: <drawing> comes after <pageSetup> in CT_Worksheet.
        if (hasDrawing) {
            sb.append("""<drawing r:id="rId1"/>""")
        }
        sb.append("</worksheet>")
        return sb.toString()
    }

    private fun inlineStringCell(ref: String, value: String, style: Int): String =
        """<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">${escape(protectNumbers(value))}</t></is></c>"""

    /** U+200E LEFT-TO-RIGHT MARK — invisible, forces an LTR run. */
    private const val LRM: String = "‎"

    /** One numeric token: digits with internal grouping/decimal separators («19,422.40», «1.5», «250»). */
    private val NUMBER_TOKEN = Regex("""[0-9]+(?:[.,][0-9]+)*""")

    /**
     * Direction protection for numbers inside MIXED text (owner fix
     * round — the «تصميمياً فاشل بامتياز» defect). A digit token embedded
     * in Arabic text is only a WEAK run for the bidi algorithm, and weak
     * renderers (the phone viewers the owner opens exports in) lay it out
     * reversed: «عبوة 250 مل» printed as «عبوة 052 مل», «19,422.40» as
     * «04.422,19», product names like «…300 مل» as «…0 3». Wrapping every
     * token in LEFT-TO-RIGHT MARKs makes it a strong LTR segment whose
     * internal order no conformant renderer may flip, while the Arabic
     * around it stays RTL. Applied centrally here so EVERY text cell —
     * names, variant/return summaries, notes, headers — is protected,
     * present and future, with no call-site discipline to forget.
     *
     * A string that is ONE lone number token (a phone, a barcode) is
     * returned untouched: a lone EN run's internal order is never
     * reorderable under UAX #9, and keeping those byte-clean matters —
     * the import template's example barcode round-trips through the
     * importer, where two invisible marks would break scan matching.
     * Real quantities and money are never text anyway (they are
     * [XlsxCell.Num] cells, formatted by Excel itself).
     */
    private fun protectNumbers(text: String): String {
        if (text.none { it in '0'..'9' }) return text
        if (NUMBER_TOKEN.matches(text)) return text
        return NUMBER_TOKEN.replace(text) { match -> LRM + match.value + LRM }
    }

    private fun numberCell(ref: String, cell: XlsxCell.Num, striped: Boolean = false): String {
        val style = when (cell.format) {
            XlsxNumFormat.QTY -> if (striped) STYLE_QTY_STRIPE else STYLE_QTY
            // MONEY shows its cents (dev.7 audit): the old #,##0 hid them,
            // so a $5.34 conversion printed as 5.
            XlsxNumFormat.MONEY -> if (striped) STYLE_MONEY_STRIPE else STYLE_MONEY
            XlsxNumFormat.PLAIN -> if (striped) STYLE_NUMBER_STRIPE else STYLE_NUMBER
        }
        return """<c r="$ref" s="$style"><v>${formatNumber(cell.value)}</v></c>"""
    }

    /**
     * A real Excel date cell: the wall-clock value as an Excel serial
     * (days since 1899-12-30, which already absorbs Excel's 1900 leap
     * bug), rendered by the date number format. The device timezone
     * offset at that instant keeps the displayed date/time the same
     * one the owner saw in the app.
     */
    private fun dateCell(ref: String, cell: XlsxCell.Date, striped: Boolean = false): String {
        val zoneOffsetMs = java.util.TimeZone.getDefault().getOffset(cell.epochMs)
        var localMs = cell.epochMs + zoneOffsetMs
        if (!cell.withTime) {
            // Truncate to local midnight so a date-only cell never
            // carries a stray time-of-day into a sort or filter.
            localMs -= localMs % 86_400_000L
        }
        val serial = localMs / 86_400_000.0 + 25569.0
        val style = when {
            cell.withTime && striped -> STYLE_DATE_TIME_STRIPE
            cell.withTime -> STYLE_DATE_TIME
            striped -> STYLE_DATE_STRIPE
            else -> STYLE_DATE
        }
        return """<c r="$ref" s="$style"><v>${formatNumber(serial)}</v></c>"""
    }

    /** SpreadsheetML column letters for a 0-based column index. */
    private fun columnLetters(col: Int): String {
        var c = col
        val letters = StringBuilder()
        do {
            letters.append('A' + (c % 26))
            c = c / 26 - 1
        } while (c >= 0)
        return letters.reverse().toString()
    }

    /** SpreadsheetML cell reference: column letters + 1-based row (0-based col input). */
    private fun cellRef(col: Int, row: Int): String = columnLetters(col) + row

    /** Plain decimal notation, no scientific form, no trailing zeros. */
    private fun formatNumber(value: Double): String =
        BigDecimal(value.toString()).stripTrailingZeros().toPlainString()

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
