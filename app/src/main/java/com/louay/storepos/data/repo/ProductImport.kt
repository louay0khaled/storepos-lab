package com.louay.storepos.data.repo

import com.louay.storepos.data.local.Units
import com.louay.storepos.util.Currency
import com.louay.storepos.util.DisplayUnit
import com.louay.storepos.util.XlsxReader
import java.math.BigDecimal

/**
 * Excel product import — the PURE half (v1.11): sheet interpretation,
 * liberal number parsing and create/update/skip planning. No Android or
 * Room types live here, so the standalone harness exercises exactly the
 * shipped logic; [ProductImporter] is the thin DB/file glue around it.
 *
 * FORMAT CONTRACT: the app's own products export (ورقة «المخزون») is the
 * import format — columns are matched BY HEADER NAME (the Arabic headers
 * the exporter writes, plus English aliases), in any order, with extra
 * columns tolerated. An optional «الباركود» column (present in the import
 * template, absent from the stock export) enables barcode matching. If NO
 * sheet carries a recognizable product header row, parsing aborts with an
 * honest error — never a positional guess.
 *
 * PRICE-UNIT RULE (v1.3, display currency): since the exporter suffixes
 * every SYP money header with the shop's display unit, header matching
 * tolerates a trailing «(ل.س جديدة)» / «(ل.س)» suffix on ANY column. When
 * a price header («سعر الشراء» / «سعر البيع») declares «ل.س جديدة», the
 * file's prices are NEW lira and are converted back to canonical OLD at
 * parse time via [Currency.fromDisplay] — parsed rows therefore ALWAYS
 * carry canonical OLD prices, exactly like legacy files whose headers
 * carry no unit at all. Quantities are unitless and never converted;
 * the USD peg columns are dollars and never converted.
 */

// Canonical import headers (the template writes exactly these; the stock
// export writes the same names for the columns it has).
object ImportHeaders {
    const val NAME = "المنتج"
    const val CATEGORY = "الفئة"
    const val UNIT = "الوحدة"
    const val QUANTITY = "الكمية"
    const val PURCHASE_PRICE = "سعر الشراء"
    const val SELL_PRICE = "سعر البيع"
    const val SELL_PRICE_USD = "سعر البيع بالدولار"
    const val PURCHASE_PRICE_USD = "سعر الشراء بالدولار"
    const val BARCODE = "الباركود"
    const val VARIANTS = "المتغيرات (الاسم: الكمية)"
    const val STOCK_VALUE = "قيمة المخزون (بسعر الشراء)"

    val TEMPLATE_HEADERS = listOf(NAME, CATEGORY, UNIT, QUANTITY, PURCHASE_PRICE, SELL_PRICE, BARCODE)
}

/** Field ids a header can map to; UNKNOWN columns are ignored on purpose. */
private enum class ImportField {
    NAME, CATEGORY, UNIT, QUANTITY, PURCHASE_PRICE, SELL_PRICE,
    SELL_PRICE_USD, PURCHASE_PRICE_USD, BARCODE, VARIANTS, IGNORED
}

private val HEADER_ALIASES: Map<ImportField, Set<String>> = mapOf(
    ImportField.NAME to setOf(
        "المنتج", "اسم المنتج", "product", "product name", "name", "item", "item name"
    ),
    ImportField.CATEGORY to setOf("الفئة", "category", "cat"),
    ImportField.UNIT to setOf("الوحدة", "unit"),
    ImportField.QUANTITY to setOf("الكمية", "quantity", "qty", "stock", "المخزون"),
    ImportField.PURCHASE_PRICE to setOf(
        "سعر الشراء", "purchase price", "buy price", "cost", "cost price"
    ),
    ImportField.SELL_PRICE to setOf(
        "سعر البيع", "sell price", "sale price", "selling price", "price"
    ),
    ImportField.SELL_PRICE_USD to setOf(
        "سعر البيع بالدولار", "sell price usd", "usd sell price", "sell usd", "sell price (usd)"
    ),
    ImportField.PURCHASE_PRICE_USD to setOf(
        "سعر الشراء بالدولار", "purchase price usd", "usd purchase price", "buy price usd",
        "buy usd", "purchase price (usd)"
    ),
    ImportField.BARCODE to setOf("الباركود", "باركود", "barcode", "ean", "upc"),
    ImportField.VARIANTS to setOf("المتغيرات (الاسم: الكمية)", "المتغيرات", "variants"),
    ImportField.IGNORED to setOf("قيمة المخزون (بسعر الشراء)", "قيمة المخزون")
)

private fun normalizeHeader(raw: String): String = raw
    .trim()
    .replace(Regex("\\s+"), " ")
    .lowercase()

private fun fieldOf(header: String): ImportField? {
    val normalized = normalizeHeader(header)
    if (normalized.isEmpty()) return null
    for ((field, aliases) in HEADER_ALIASES) {
        if (normalized in aliases) return field
    }
    return null
}

private const val UNIT_SUFFIX_NEW = "(ل.س جديدة)"
private const val UNIT_SUFFIX_OLD = "(ل.س)"

/**
 * Matches one header cell, tolerating the exporter's trailing display-unit
 * suffix (v1.3): returns the field plus whether the cell DECLARED new-lira
 * denomination («(ل.س جديدة)»). A «(ل.س)» suffix — or none — declares OLD.
 */
private fun fieldOfWithUnit(header: String): Pair<ImportField?, Boolean> {
    val normalized = normalizeHeader(header)
    var declaredNew = false
    val base = when {
        normalized.endsWith(UNIT_SUFFIX_NEW) -> {
            declaredNew = true
            normalized.removeSuffix(UNIT_SUFFIX_NEW).trim()
        }
        normalized.endsWith(UNIT_SUFFIX_OLD) ->
            normalized.removeSuffix(UNIT_SUFFIX_OLD).trim()
        else -> normalized
    }
    return fieldOf(base) to declaredNew
}

/**
 * One raw row of the products sheet after cell interpretation.
 * Null field = the column is absent or the cell is blank ("not provided").
 * [error] is a hard row problem (blank name, unparseable number) — the row
 * can never be applied, only skipped with this reason.
 */
data class ParsedProductRow(
    /** 1-based row number inside the sheet, for user-facing references. */
    val rowNumber: Int,
    val name: String?,
    val category: String?,
    val unit: String?,
    val quantity: Double?,
    val purchasePrice: Double?,
    val sellPrice: Double?,
    /**
     * USD peg columns (the stock export writes both since DB v8/v10).
     * Peg handling is PRESENCE-based: [hasUsdSellColumn] false means the
     * file predates peg export — pegs stay untouched. When the column IS
     * present, a non-blank cell sets the peg and a blank cell CLEARS it
     * ([usdSellPrice] null), on create and on update alike. Same for the
     * buy pair ([hasUsdBuyColumn] / [usdBuyPrice]).
     */
    val hasUsdSellColumn: Boolean = false,
    val usdSellPrice: Double? = null,
    val hasUsdBuyColumn: Boolean = false,
    val usdBuyPrice: Double? = null,
    val barcode: String?,
    /** The sheet claims this product has variants (summary text present). */
    val hasVariants: Boolean,
    val error: String?
)

data class ProductSheetParse(
    val sheetName: String,
    val rows: List<ParsedProductRow>
)

class ProductSheetNotFoundException(message: String) : Exception(message)

/** Outcome of parsing a whole workbook: the one products sheet inside it. */
fun parseProductSheet(sheets: List<XlsxReader.SheetData>): ProductSheetParse {
    for (sheet in sheets) {
        val parsed = parseSheetIfProducts(sheet)
        if (parsed != null) return parsed
    }
    throw ProductSheetNotFoundException(
        "لم يتم العثور على ورقة منتجات: لا توجد أعمدة معروفة (المنتج/سعر البيع/…) في أي ورقة"
    )
}

/**
 * Interprets [sheet] as a products sheet, or returns null when its first
 * rows hold no recognizable header row. The header row may sit below empty
 * rows (the logo band of our branded exports), so the first 10 rows are
 * scanned; data starts right below the header.
 */
private fun parseSheetIfProducts(sheet: XlsxReader.SheetData): ProductSheetParse? {
    val headerLimit = minOf(sheet.rows.size, 10)
    for (headerIndex in 0 until headerLimit) {
        val headerRow = sheet.rows[headerIndex]
        if (headerRow.all { it.isBlank() }) continue
        val columns = HashMap<ImportField, Int>()
        // v1.3: the file's price denomination, declared by a unit suffix
        // on either price header (the exporter writes both with the same
        // unit; a declaration on one is enough).
        var pricesDeclaredNew = false
        headerRow.forEachIndexed { index, cell ->
            val (field, declaredNew) = fieldOfWithUnit(cell)
            if (field != null && field !in columns) {
                columns[field] = index
                if (declaredNew &&
                    (field == ImportField.PURCHASE_PRICE || field == ImportField.SELL_PRICE)
                ) {
                    pricesDeclaredNew = true
                }
            }
        }
        val hasName = ImportField.NAME in columns
        val hasData = ImportField.SELL_PRICE in columns || ImportField.PURCHASE_PRICE in columns ||
            ImportField.QUANTITY in columns || ImportField.BARCODE in columns
        if (!hasName || !hasData) continue

        fun cellOf(row: List<String>, field: ImportField): String? {
            val index = columns[field] ?: return null
            return row.getOrNull(index)?.trim()?.takeIf { it.isNotEmpty() }
        }

        val rows = ArrayList<ParsedProductRow>()
        for (rowIndex in headerIndex + 1 until sheet.rows.size) {
            val row = sheet.rows[rowIndex]
            if (row.all { it.isBlank() }) continue // blank separator rows are not data
            val rowNumber = rowIndex + 1
            val problems = ArrayList<String>()

            val name = cellOf(row, ImportField.NAME)
            if (name == null) problems += "لا يوجد اسم منتج"

            fun numberOf(field: ImportField, label: String): Double? {
                val raw = cellOf(row, field) ?: return null
                val value = parseImportDecimal(raw)
                if (value == null) problems += "$label غير صالح: «$raw»"
                return value
            }

            val quantity = numberOf(ImportField.QUANTITY, "الكمية")
            // v1.3 unit rule: a file declaring «ل.س جديدة» prices converts
            // them back to canonical OLD here, at parse time — everything
            // downstream (planner, preview, apply) only ever sees OLD.
            val purchasePrice = numberOf(ImportField.PURCHASE_PRICE, "سعر الشراء")
                ?.let { if (pricesDeclaredNew) Currency.fromDisplay(it, DisplayUnit.NEW) else it }
            val sellPrice = numberOf(ImportField.SELL_PRICE, "سعر البيع")
                ?.let { if (pricesDeclaredNew) Currency.fromDisplay(it, DisplayUnit.NEW) else it }
            // USD pegs: parsed like any number (an unparseable non-blank
            // cell is a row problem); the COLUMN's presence is recorded
            // separately so the planner/apply can tell "no peg column in
            // this file" apart from "blank cell = clear the peg".
            val usdSellPrice = numberOf(ImportField.SELL_PRICE_USD, "سعر البيع بالدولار")
            val usdBuyPrice = numberOf(ImportField.PURCHASE_PRICE_USD, "سعر الشراء بالدولار")
            val barcode = cellOf(row, ImportField.BARCODE)?.let { normalizeImportBarcode(it) }
            val variantsCell = cellOf(row, ImportField.VARIANTS)

            rows += ParsedProductRow(
                rowNumber = rowNumber,
                name = name,
                category = cellOf(row, ImportField.CATEGORY)?.takeUnless { it == "—" || it == "-" },
                unit = cellOf(row, ImportField.UNIT),
                quantity = quantity,
                purchasePrice = purchasePrice,
                sellPrice = sellPrice,
                hasUsdSellColumn = ImportField.SELL_PRICE_USD in columns,
                usdSellPrice = usdSellPrice,
                hasUsdBuyColumn = ImportField.PURCHASE_PRICE_USD in columns,
                usdBuyPrice = usdBuyPrice,
                barcode = barcode,
                hasVariants = variantsCell != null && variantsCell != "—" && variantsCell != "-",
                error = problems.takeIf { it.isNotEmpty() }?.joinToString("؛ ")
            )
        }
        return ProductSheetParse(sheet.name, rows)
    }
    return null
}

// ----------------------------------------------------------------------
// Liberal number parsing — IMPORT ONLY. The UI stays English-numerals
// (Numbers.kt); a spreadsheet arriving from the wild may use Arabic-Indic
// digits, Arabic separators, grouping commas or a currency suffix, and
// every one of those must parse — while a truly unparseable value is a
// ROW ERROR, never a silent 0 (the v1.5.1 price-zeroing lesson).
// ----------------------------------------------------------------------

/**
 * Parses a spreadsheet number cell liberally: Western and Arabic-Indic
 * digits (٠-٩ and ۰-۹), Arabic decimal separator (٫), thousand separators
 * (`,` `٬` spaces incl. NBSP), a leading/trailing currency suffix
 * (ل.س / ليرة / SYP…), a leading minus or parentheses for negatives.
 * Returns null when the text is not a number at all.
 */
fun parseImportDecimal(raw: String): Double? {
    var text = raw.trim()
    if (text.isEmpty()) return null
    // Currency decorations, either side (plain token replaces — regex word
    // boundaries are unreliable around Arabic letters).
    text = text
        .replace("ليرة سورية", " ")
        .replace("ل.س", " ")
        .replace("ليرة", " ")
        .replace(Regex("(?i)SYP|USD"), " ")
        .replace("$", " ")
        .trim()
    // Eastern digits → Western.
    val digits = StringBuilder(text.length)
    for (ch in text) {
        digits.append(
            when (ch) {
                in '٠'..'٩' -> '0' + (ch - '٠')
                in '۰'..'۹' -> '0' + (ch - '۰')
                '٫' -> '.'
                else -> ch
            }
        )
    }
    var normalized = digits.toString()
        .replace("٬", "")
        .replace(",", "")
        .replace(" ", "")
        .replace(" ", "")
        .trim()
    // Parenthesized negatives, accounting style.
    if (normalized.startsWith("(") && normalized.endsWith(")")) {
        normalized = "-" + normalized.substring(1, normalized.lastIndex)
    }
    if (normalized.isEmpty()) return null
    return normalized.toDoubleOrNull()
        ?: // Scientific notation (Excel writes big barcodes/quantities so).
        runCatching { BigDecimal(normalized).toDouble() }.getOrNull()
}

/**
 * Normalizes a barcode cell: numeric spreadsheet cells arrive as
 * "6196039001234.0" or "6.196039E+12" — both become the plain digit string.
 * Text barcodes keep their characters, minus surrounding whitespace.
 */
fun normalizeImportBarcode(raw: String): String? {
    val text = raw.trim().replace(" ", "")
    if (text.isEmpty()) return null
    val numeric = runCatching { BigDecimal(text) }.getOrNull()
    if (numeric != null) {
        return numeric.stripTrailingZeros().toPlainString().ifEmpty { null }
    }
    return text
}

// ----------------------------------------------------------------------
// Planning: parsed rows × catalog snapshot → per-row verdicts.
// ----------------------------------------------------------------------

/** The catalog facts the planner needs — nothing more (keeps planning pure). */
data class CatalogProduct(
    val id: Long,
    val name: String,
    val barcode: String?,
    val hasVariants: Boolean
)

enum class ImportAction { CREATE, UPDATE, SKIP }

data class ImportPreviewRow(
    val parsed: ParsedProductRow,
    val action: ImportAction,
    /** Why a row is skipped, or an advisory note on a create/update. */
    val note: String,
    /** The catalog product an UPDATE applies to (null for CREATE/SKIP). */
    val matchedProductId: Long?
)

data class ImportPreview(val rows: List<ImportPreviewRow>) {
    val createCount: Int get() = rows.count { it.action == ImportAction.CREATE }
    val updateCount: Int get() = rows.count { it.action == ImportAction.UPDATE }
    val skipCount: Int get() = rows.count { it.action == ImportAction.SKIP }
    val applicableCount: Int get() = createCount + updateCount
}

object ProductImportPlanner {

    /**
     * Decides every row's fate BEFORE anything is written:
     * - rows with a parse error, a negative quantity/price or an unknown
     *   unit, variant summaries, variant-owned barcodes, duplicate
     *   names/barcodes (in the catalog or inside the file) are
     *   SKIPPED with the reason — never silently dropped, never guessed;
     * - matching is by barcode first (exact), then by exact name ONLY when
     *   that name is unique in the catalog;
     * - everything else is a CREATE.
     * Stock handling is NOT decided here — it is the confirm-time toggle,
     * applied in [ProductImporter].
     */
    fun plan(
        rows: List<ParsedProductRow>,
        catalog: List<CatalogProduct>,
        variantBarcodes: Set<String>
    ): ImportPreview {
        val byBarcode = HashMap<String, CatalogProduct>()
        val byName = HashMap<String, MutableList<CatalogProduct>>()
        for (product in catalog) {
            product.barcode?.takeIf { it.isNotBlank() }?.let { byBarcode[it] = product }
            byName.getOrPut(product.name) { ArrayList() } += product
        }
        // Rows claimed earlier in THIS file: a second row for the same
        // product (by barcode or by name) is a duplicate, not a double-apply.
        val claimedProductIds = HashSet<Long>()
        val claimedNewNames = HashSet<String>()
        val claimedNewBarcodes = HashSet<String>()

        // USD peg advisory for applicable rows: the preview surfaces that
        // a row sets (or clears) a peg before anything is applied.
        fun pegNote(row: ParsedProductRow): String {
            val parts = ArrayList<String>()
            if (row.hasUsdSellColumn) {
                parts += if (row.usdSellPrice != null) {
                    "يُعيَّن ربط البيع بالدولار"
                } else {
                    "يُلغى ربط البيع بالدولار"
                }
            }
            if (row.hasUsdBuyColumn) {
                parts += if (row.usdBuyPrice != null) {
                    "يُعيَّن ربط الشراء بالدولار"
                } else {
                    "يُلغى ربط الشراء بالدولار"
                }
            }
            return parts.joinToString("؛ ")
        }

        fun withPegNote(base: String, row: ParsedProductRow): String =
            listOf(base, pegNote(row)).filter { it.isNotEmpty() }.joinToString("؛ ")

        val planned = rows.map { row ->
            fun skip(reason: String) = ImportPreviewRow(row, ImportAction.SKIP, reason, null)
            when {
                row.error != null -> skip(row.error)
                // Range/shape parity with the rest of the app (the parser
                // stays liberal about FORMAT — parentheses, Arabic digits —
                // but a negative amount or a unit outside Units.ALL can
                // never be applied).
                row.quantity != null && row.quantity < 0.0 -> skip("كمية سالبة غير صالحة")
                row.purchasePrice != null && row.purchasePrice < 0.0 ->
                    skip("سعر شراء سالب غير صالح")
                row.sellPrice != null && row.sellPrice < 0.0 -> skip("سعر بيع سالب غير صالح")
                row.unit != null && row.unit !in Units.ALL -> skip(
                    "وحدة غير معروفة: «${row.unit}» — الوحدات المتاحة: " +
                        Units.ALL.joinToString("، ")
                )
                row.hasVariants -> skip(
                    "يحتوي على متغيرات لا يمكن استيرادها تلقائيًا — أضف المنتج ومتغيراته يدويًا"
                )
                row.barcode != null && row.barcode in variantBarcodes -> skip(
                    "هذا الباركود مسجّل لمتغيّر منتج — لا يُستورد كمنتج مستقل"
                )
                else -> {
                    val barcodeMatch = row.barcode?.let { byBarcode[it] }
                    val nameMatches = row.name?.let { byName[it] }.orEmpty()
                    val match = barcodeMatch ?: nameMatches.singleOrNull()
                    when {
                        barcodeMatch == null && nameMatches.size > 1 ->
                            skip("اسم مكرر: يوجد أكثر من منتج بهذا الاسم")
                        match != null && match.id in claimedProductIds ->
                            skip("مكرر داخل الملف: صف آخر يحدّث المنتج نفسه")
                        match != null -> {
                            claimedProductIds += match.id
                            ImportPreviewRow(
                                parsed = row,
                                action = ImportAction.UPDATE,
                                note = withPegNote(
                                    if (match.hasVariants) {
                                        "منتج له متغيرات: تُحدَّث بياناته وأسعاره فقط — كميات المتغيرات لا تُمسّ"
                                    } else "",
                                    row
                                ),
                                matchedProductId = match.id
                            )
                        }
                        row.name != null && row.name in claimedNewNames ->
                            skip("اسم مكرر داخل الملف")
                        row.barcode != null && row.barcode in claimedNewBarcodes ->
                            skip("باركود مكرر داخل الملف")
                        else -> {
                            if (row.name != null) claimedNewNames += row.name
                            if (row.barcode != null) claimedNewBarcodes += row.barcode
                            ImportPreviewRow(row, ImportAction.CREATE, pegNote(row), null)
                        }
                    }
                }
            }
        }
        return ImportPreview(planned)
    }
}
