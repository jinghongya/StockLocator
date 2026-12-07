package com.cw.stocklocator.importexport

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

/**
 * 极简流式 xlsx 读取器（决策 D1：替代 FastExcel/POI）。
 *
 * 只解析 `sharedStrings.xml` 与目标 sheet，用 SAX 逐标签推进，内存占用与行数线性无关；
 * 全部基于 `java.util.zip` + `javax.xml.parsers`（Android 与 JVM 均内置），可被 JVM 单测覆盖。
 */
object XlsxReader {

    fun read(file: File): SheetTable = ZipFile(file).use { zip -> readZip(zip) }

    fun read(input: InputStream): SheetTable {
        val tmp = File.createTempFile("xlsx_import", ".xlsx")
        try {
            tmp.outputStream().use { out -> input.copyTo(out) }
            return read(tmp)
        } finally {
            tmp.delete()
        }
    }

    private fun readZip(zip: ZipFile): SheetTable {
        val sharedStrings = readSharedStrings(zip)
        val sheetPath = resolveFirstSheet(zip)
        val entry = zip.getEntry(sheetPath) ?: return SheetTable.EMPTY
        val rows = parseSheet(zip.getInputStream(entry), sharedStrings)
        val name = sheetPath.substringAfterLast('/').substringBeforeLast('.')
        return SheetTable(rows, name)
    }

    // ---------------------------------------------------------------- 共享字符串

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val result = ArrayList<String>(512)
        val handler = object : DefaultHandler() {
            private val buffer = StringBuilder()
            private var inT = false
            private var inSi = false

            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                val name = tagName(localName, qName)
                when (name) {
                    "si" -> { inSi = true; buffer.setLength(0) }
                    "t" -> inT = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inT) buffer.appendRange(ch, start, start + length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (tagName(localName, qName)) {
                    "t" -> inT = false
                    "si" -> {
                        if (inSi) { result.add(buffer.toString()); inSi = false }
                    }
                }
            }
        }
        zip.getInputStream(entry).use { parse(it, handler) }
        return result
    }

    // ---------------------------------------------------------------- 工作表

    private fun resolveFirstSheet(zip: ZipFile): String {
        // 优先按 workbook.xml.rels 解析第一张表的真实路径
        try {
            val wb = zip.getEntry("xl/workbook.xml")
            val rels = zip.getEntry("xl/_rels/workbook.xml.rels")
            if (wb != null && rels != null) {
                var rid: String? = null
                var sheetName: String? = null
                zip.getInputStream(wb).use { input ->
                    parse(input, object : DefaultHandler() {
                        override fun startElement(
                            uri: String?, localName: String?, qName: String, attributes: Attributes?
                        ) {
                            val name = tagName(localName, qName)
                            if (name == "sheet" && rid == null && attributes != null) {
                                sheetName = attributes.getValue("name")
                                rid = attributes.getValue("r:id") ?: attributes.getValue("id")
                            }
                        }
                    })
                }
                val target = HashMap<String, String>()
                zip.getInputStream(rels).use { input ->
                    parse(input, object : DefaultHandler() {
                        var currentId: String? = null
                        override fun startElement(
                            uri: String?, localName: String?, qName: String, attributes: Attributes?
                        ) {
                            val name = tagName(localName, qName)
                            if (name == "Relationship" && attributes != null) {
                                val id = attributes.getValue("Id")
                                val t = attributes.getValue("Target")
                                if (id != null && t != null) target[id] = t
                            }
                        }
                    })
                }
                val id = rid
                if (id != null && target.containsKey(id)) {
                    val t = target.getValue(id)
                    val normalized = if (t.startsWith("/")) t.trimStart('/') else "xl/$t"
                    if (zip.getEntry(normalized) != null) return normalized
                }
            }
        } catch (_: Throwable) {
            // 退回按命名约定查找
        }
        return zip.entries().asSequence()
            .map { it.name }
            .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
            .sorted()
            .firstOrNull() ?: "xl/worksheets/sheet1.xml"
    }

    private fun parseSheet(input: InputStream, shared: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>(1024)
        val handler = object : DefaultHandler() {
            private var currentRow: MutableList<String>? = null
            private var currentRowIndex = -1
            private var cellCol = 0
            private var cellType: String? = null
            private val value = StringBuilder()
            private var inValue = false
            private var inInlineText = false
            private var inlineText = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                when (tagName(localName, qName)) {
                    "row" -> {
                        val r = attributes?.getValue("r")?.toIntOrNull()
                        currentRowIndex = (r ?: (currentRowIndex + 1)) - 1
                        while (rows.size < currentRowIndex) rows.add(emptyList())
                        currentRow = ArrayList(16)
                        cellCol = 0
                    }
                    "c" -> {
                        cellType = attributes?.getValue("t")
                        val ref = attributes?.getValue("r")
                        if (ref != null) cellCol = columnIndex(ref)
                        else cellCol += 1
                        value.setLength(0)
                        inlineText = StringBuilder()
                    }
                    "v" -> inValue = true
                    "t" -> inInlineText = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inValue) value.appendRange(ch, start, start + length)
                else if (inInlineText) inlineText.appendRange(ch, start, start + length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String) {
                when (tagName(localName, qName)) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> {
                        val row = currentRow ?: return
                        val text = when (cellType) {
                            "s" -> shared.getOrNull(value.toString().trim().toIntOrNull() ?: -1).orEmpty()
                            "inlineStr" -> inlineText.toString()
                            else -> value.toString()
                        }
                        while (row.size <= cellCol) row.add("")
                        row[cellCol] = text.trim()
                    }
                    "row" -> {
                        currentRow?.let {
                            rows.add(it.toList())
                            currentRowIndex = rows.size - 1
                        }
                        currentRow = null
                    }
                }
            }
        }
        parse(input, handler)
        // 去掉尾部全空行
        val cleaned = rows.dropLastWhile { row -> row.all { it.isBlank() } }
        return cleaned
    }

    /** 非命名空间模式下 localName 为空串（非 null），必须回退 qName。 */
    private fun tagName(localName: String?, qName: String): String =
        if (localName.isNullOrEmpty()) qName else localName

    private fun parse(input: InputStream, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        factory.isValidating = false
        val parser = factory.newSAXParser()
        input.use { parser.parse(it, handler) }
    }

    /** "B12" → 1（0 基列号） */
    internal fun columnIndex(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') col = col * 26 + (ch - 'A' + 1)
            else if (ch in 'a'..'z') col = col * 26 + (ch - 'a' + 1)
            else break
        }
        return (col - 1).coerceAtLeast(0)
    }
}
