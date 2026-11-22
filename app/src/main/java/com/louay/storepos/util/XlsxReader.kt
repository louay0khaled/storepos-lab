package com.louay.storepos.util

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Minimal hand-rolled OOXML (.xlsx) READER — the mirror of [XlsxWriter]
 * (v1.11, product import). Pure Kotlin/JVM on purpose: java.util.zip for the
 * package and a tiny built-in XML event scanner for the parts, so the exact
 * same code that ships in the app also compiles and runs in the standalone
 * verification harness (no Android XmlPullParser, no Apache POI, no new
 * dependency at all).
 *
 * Supported cell forms: shared strings (incl. rich-text runs), inline
 * strings, cached formula strings (t="str"), booleans, errors (→ "") and
 * plain numbers — numbers are returned as their raw `<v>` text ("5000",
 * "2.5", "6.19604E+12"); interpreting them is the importer's job
 * (see ProductImport's liberal number parser). Dates surface as their raw
 * serial text; the product sheet has no date columns.
 *
 * Output rows are DENSE lists of cell texts: cell A1 is index 0, absent
 * cells are "". Fully empty rows inside the used range appear as empty
 * lists. Safety caps keep a hostile file from exhausting memory.
 */
object XlsxReader {

    data class SheetData(val name: String, val rows: List<List<String>>)

    class XlsxReadException(message: String) : Exception(message)

    private const val MAX_ROWS = 50_000
    private const val MAX_COLS = 256
    private const val MAX_ENTRY_BYTES = 64 * 1024 * 1024

    /** Reads every sheet of the workbook streamed from [input]. */
    fun read(input: InputStream): List<SheetData> {
        val entries = unzip(input)
        val workbookXml = entries["xl/workbook.xml"]?.toString(Charsets.UTF_8)
            ?: throw XlsxReadException("ملف إكسل غير صالح: لا توجد ورقة عمل")
        val relsXml = entries["xl/_rels/workbook.xml.rels"]?.toString(Charsets.UTF_8)
            ?: throw XlsxReadException("ملف إكسل غير صالح: علاقات مفقودة")
        val targets = parseRels(relsXml)
        val sharedStrings = entries["xl/sharedStrings.xml"]
            ?.let { parseSharedStrings(it.toString(Charsets.UTF_8)) }
            ?: emptyList()

        val sheets = ArrayList<SheetData>()
        for ((name, relId) in parseWorkbookSheets(workbookXml)) {
            val target = targets[relId] ?: continue
            val path = resolvePartPath("xl", target)
            val xml = entries[path]?.toString(Charsets.UTF_8) ?: continue
            sheets += SheetData(name, parseSheet(xml, sharedStrings))
        }
        if (sheets.isEmpty()) throw XlsxReadException("ملف إكسل غير صالح: لا توجد أوراق قابلة للقراءة")
        return sheets
    }

    /** Convenience for tests/harness: read from raw bytes. */
    fun read(bytes: ByteArray): List<SheetData> = read(ByteArrayInputStream(bytes))

    // ------------------------------------------------------------------
    // Package plumbing
    // ------------------------------------------------------------------

    private fun unzip(input: InputStream): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            var guard = 0
            while (entry != null && guard++ < 512) {
                if (!entry.isDirectory) {
                    val bytes = zip.readBytes()
                    if (bytes.size > MAX_ENTRY_BYTES) {
                        throw XlsxReadException("ملف إكسل كبير جدًا")
                    }
                    entries[entry.name] = bytes
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (entries.isEmpty()) throw XlsxReadException("الملف ليس ملف إكسل (xlsx) صالحًا")
        return entries
    }

    /** Resolves a relationship target against its source part's folder. */
    private fun resolvePartPath(baseFolder: String, target: String): String {
        if (target.startsWith("/")) return target.trimStart('/')
        val parts = (baseFolder.split("/") + target.split("/")).toMutableList()
        val out = ArrayList<String>()
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> if (out.isNotEmpty()) out.removeAt(out.lastIndex)
                else -> out += part
            }
        }
        return out.joinToString("/")
    }

    private fun parseRels(xml: String): Map<String, String> {
        val targets = HashMap<String, String>()
        val scanner = XmlScanner(xml)
        while (true) {
            val event = scanner.next() ?: break
            if (event is XmlEvent.Start && event.localName == "Relationship") {
                val id = event.attrs["Id"]
                val target = event.attrs["Target"]
                if (id != null && target != null) targets[id] = target
            }
        }
        return targets
    }

    /** (sheet name, relationship id) pairs in workbook order. */
    private fun parseWorkbookSheets(xml: String): List<Pair<String, String>> {
        val sheets = ArrayList<Pair<String, String>>()
        val scanner = XmlScanner(xml)
        while (true) {
            val event = scanner.next() ?: break
            if (event is XmlEvent.Start && event.localName == "sheet") {
                val name = event.attrs["name"] ?: ""
                val relId = event.attrs["r:id"] ?: event.attrs["id"] ?: continue
                sheets += name to relId
            }
        }
        return sheets
    }

    // ------------------------------------------------------------------
    // Shared strings: each <si> is the concatenation of its <t> runs,
    // skipping phonetic guides (<rPh>) which carry their own <t>.
    // ------------------------------------------------------------------

    private fun parseSharedStrings(xml: String): List<String> {
        val strings = ArrayList<String>()
        val scanner = XmlScanner(xml)
        var inSi = false
        var inPhonetic = false
        var inText = false
        val current = StringBuilder()
        while (true) {
            val event = scanner.next() ?: break
            when (event) {
                is XmlEvent.Start -> when (event.localName) {
                    "si" -> {
                        inSi = true
                        current.setLength(0)
                        if (event.selfClosing) {
                            strings += ""
                            inSi = false
                        }
                    }
                    "rPh" -> inPhonetic = true
                    "t" -> if (inSi && !inPhonetic) inText = true
                }
                is XmlEvent.End -> when (event.localName) {
                    "si" -> {
                        if (inSi) strings += current.toString()
                        inSi = false
                    }
                    "rPh" -> inPhonetic = false
                    "t" -> inText = false
                }
                is XmlEvent.Text -> if (inText) current.append(event.text)
            }
        }
        return strings
    }

    // ------------------------------------------------------------------
    // Worksheet: rows/cells with sparse-cell filling.
    // ------------------------------------------------------------------

    private fun parseSheet(xml: String, sharedStrings: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val scanner = XmlScanner(xml)
        var inCell = false
        var inValue = false
        var inInlineText = false
        var cellType: String? = null
        var cellColumn = -1
        var nextColumn = 0
        val valueText = StringBuilder()
        val inlineText = StringBuilder()
        var currentRow: ArrayList<String>? = null

        fun finishCell() {
            val row = currentRow ?: return
            val value = when (cellType) {
                "s" -> {
                    val index = valueText.toString().trim().toIntOrNull()
                    index?.let { sharedStrings.getOrNull(it) } ?: ""
                }
                "inlineStr" -> inlineText.toString()
                "b" -> if (valueText.toString().trim() == "1") "TRUE" else "FALSE"
                "e" -> ""
                else -> valueText.toString()
            }
            val column = if (cellColumn >= 0) cellColumn else nextColumn
            if (column < MAX_COLS) {
                while (row.size <= column) row.add("")
                row[column] = value
                nextColumn = column + 1
            }
        }

        while (true) {
            val event = scanner.next() ?: break
            when (event) {
                is XmlEvent.Start -> when (event.localName) {
                    "row" -> {
                        // Pad fully-missing rows so indices stay aligned.
                        val declared = event.attrs["r"]?.toIntOrNull()
                        if (declared != null) {
                            while (rows.size < declared - 1 && rows.size < MAX_ROWS) {
                                rows.add(emptyList())
                            }
                        }
                        currentRow = ArrayList()
                        nextColumn = 0
                        if (event.selfClosing) {
                            rows.add(currentRow)
                            currentRow = null
                        }
                    }
                    "c" -> {
                        inCell = true
                        cellType = event.attrs["t"]
                        cellColumn = event.attrs["r"]?.let { columnIndexOf(it) } ?: -1
                        valueText.setLength(0)
                        inlineText.setLength(0)
                        inValue = false
                        inInlineText = false
                        if (event.selfClosing) {
                            finishCell()
                            inCell = false
                        }
                    }
                    "v" -> if (inCell) inValue = true
                    "t" -> if (inCell) inInlineText = true
                    "f" -> if (inCell) inValue = false
                }
                is XmlEvent.End -> when (event.localName) {
                    "row" -> {
                        currentRow?.let { if (rows.size < MAX_ROWS) rows.add(it) }
                        currentRow = null
                    }
                    "c" -> {
                        if (inCell) finishCell()
                        inCell = false
                    }
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                }
                is XmlEvent.Text -> if (inCell) {
                    if (inValue) valueText.append(event.text)
                    if (inInlineText) inlineText.append(event.text)
                }
            }
        }
        return rows
    }

    /** "B12" → 1 (0-based column). Letters only; stops at the first digit. */
    private fun columnIndexOf(cellRef: String): Int {
        var column = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z' || ch in 'a'..'z') {
                column = column * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else break
        }
        return if (column == 0) -1 else column - 1
    }
}

// ----------------------------------------------------------------------
// Tiny XML event scanner — just enough of XML for OOXML parts:
// elements, attributes, text, comments, CDATA, processing instructions,
// entity + character-reference decoding. Tag local names strip any
// namespace prefix. Deliberately forgiving: unknown constructs are
// skipped rather than fatal (real-world exporters vary).
// ----------------------------------------------------------------------

internal sealed interface XmlEvent {
    data class Start(
        val localName: String,
        val attrs: Map<String, String>,
        val selfClosing: Boolean
    ) : XmlEvent

    data class End(val localName: String) : XmlEvent
    data class Text(val text: String) : XmlEvent
}

internal class XmlScanner(private val xml: String) {
    private var pos = 0

    /** Next event, or null at end of input. End events for self-closing tags are synthesized. */
    private val pending = ArrayDeque<XmlEvent>()

    fun next(): XmlEvent? {
        if (pending.isNotEmpty()) return pending.removeFirst()
        val length = xml.length
        while (pos < length) {
            val lt = xml.indexOf('<', pos)
            if (lt < 0) {
                val text = xml.substring(pos)
                pos = length
                if (text.isNotEmpty()) return XmlEvent.Text(decodeEntities(text))
                return null
            }
            if (lt > pos) {
                val text = xml.substring(pos, lt)
                pos = lt
                return XmlEvent.Text(decodeEntities(text))
            }
            // pos is at '<'
            when {
                xml.startsWith("<!--", pos) -> {
                    val end = xml.indexOf("-->", pos + 4)
                    pos = if (end < 0) length else end + 3
                }
                xml.startsWith("<![CDATA[", pos) -> {
                    val end = xml.indexOf("]]>", pos + 9)
                    val textEnd = if (end < 0) length else end
                    val text = xml.substring(pos + 9, textEnd)
                    pos = if (end < 0) length else end + 3
                    return XmlEvent.Text(text)
                }
                xml.startsWith("<?", pos) -> {
                    val end = xml.indexOf("?>", pos + 2)
                    pos = if (end < 0) length else end + 2
                }
                xml.startsWith("<!", pos) -> {
                    val end = xml.indexOf('>', pos + 2)
                    pos = if (end < 0) length else end + 1
                }
                xml.startsWith("</", pos) -> {
                    val end = xml.indexOf('>', pos + 2)
                    val nameEnd = if (end < 0) length else end
                    val rawName = xml.substring(pos + 2, nameEnd).trim()
                    pos = if (end < 0) length else end + 1
                    return XmlEvent.End(localName(rawName))
                }
                else -> {
                    val tag = parseStartTag() ?: return null
                    if (tag.selfClosing) {
                        pending.addLast(XmlEvent.End(tag.localName))
                    }
                    return tag
                }
            }
        }
        return null
    }

    private fun parseStartTag(): XmlEvent.Start? {
        val length = xml.length
        var i = pos + 1
        val nameStart = i
        while (i < length && !xml[i].isWhitespace() && xml[i] != '>' && xml[i] != '/') i++
        if (i == nameStart) {
            pos = length
            return null
        }
        val rawName = xml.substring(nameStart, i)
        val attrs = LinkedHashMap<String, String>()
        var selfClosing = false
        var done = false
        while (i < length && !done) {
            while (i < length && xml[i].isWhitespace()) i++
            if (i >= length) break
            when (xml[i]) {
                '>' -> {
                    i++
                    done = true
                }
                '/' -> {
                    if (i + 1 < length && xml[i + 1] == '>') {
                        selfClosing = true
                        i += 2
                        done = true
                    } else i++
                }
                else -> {
                    val attrStart = i
                    while (i < length && xml[i] != '=' && !xml[i].isWhitespace() &&
                        xml[i] != '>' && xml[i] != '/'
                    ) i++
                    val attrName = xml.substring(attrStart, i)
                    while (i < length && xml[i].isWhitespace()) i++
                    var attrValue = ""
                    if (i < length && xml[i] == '=') {
                        i++
                        while (i < length && xml[i].isWhitespace()) i++
                        if (i < length && (xml[i] == '"' || xml[i] == '\'')) {
                            val quote = xml[i]
                            val valueStart = ++i
                            val valueEnd = xml.indexOf(quote, i)
                            if (valueEnd < 0) {
                                attrValue = xml.substring(valueStart)
                                i = length
                            } else {
                                attrValue = xml.substring(valueStart, valueEnd)
                                i = valueEnd + 1
                            }
                        }
                    }
                    if (attrName.isNotEmpty()) attrs[attrName] = decodeEntities(attrValue)
                }
            }
        }
        pos = i
        return XmlEvent.Start(localName(rawName), attrs, selfClosing)
    }

    private fun localName(raw: String): String = raw.substringAfter(':')

    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '&') {
                val semi = text.indexOf(';', i + 1)
                if (semi > i + 1 && semi - i <= 10) {
                    val entity = text.substring(i + 1, semi)
                    val decoded: String? = when (entity) {
                        "amp" -> "&"
                        "lt" -> "<"
                        "gt" -> ">"
                        "quot" -> "\""
                        "apos" -> "'"
                        else -> {
                            val code = when {
                                entity.startsWith("#x") || entity.startsWith("#X") ->
                                    entity.substring(2).toIntOrNull(16)
                                entity.startsWith("#") -> entity.substring(1).toIntOrNull()
                                else -> null
                            }
                            code?.let { runCatching { String(Character.toChars(it)) }.getOrNull() }
                        }
                    }
                    if (decoded != null) {
                        out.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
                out.append(ch)
                i++
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }
}
