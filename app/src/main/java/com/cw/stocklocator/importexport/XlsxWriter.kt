package com.cw.stocklocator.importexport

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 极简 xlsx 写出器（决策 D1：不引入 POI）。
 *
 * 生成**完整标准**的 OOXML 包：`[Content_Types].xml`、根 `_rels`、`docProps/{core,app}.xml`、
 * `xl/workbook.xml` + 其 rels、`xl/styles.xml`、`xl/sharedStrings.xml`、`xl/worksheets/sheet1.xml`。
 *
 * 为什么必须这么全（v1.0.33 的教训）：早期版本只写 5 个部件、单元格用 `t="inlineStr"`，
 * Excel / WPS / openpyxl 都能读，但**微信内置表格阅读器（TBS/MiniQBReader）会渲染成一张空白表**
 * （只显示 A 列、无任何内容）——它要求共享字符串表与样式部件存在。故改为共享字符串 + 样式部件。
 */
object XlsxWriter {

    /** 表头样式在 `cellXfs` 中的下标（加粗）。 */
    private const val XF_BOLD = 1

    fun write(
        file: File,
        sheetName: String,
        rows: List<List<String>>,
        widths: List<Double> = emptyList()
    ) {
        val shared = SharedStrings()
        // 先收集共享字符串（保持首次出现顺序），再生成 sheet / sharedStrings
        val refs = Array(rows.size) { r ->
            val row = rows[r]
            Array(row.size) { c -> if (row[c].isEmpty()) -1 else shared.indexOf(row[c]) }
        }
        val totalRefs = refs.sumOf { row -> row.count { it >= 0 } }

        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            put(zip, "[Content_Types].xml", contentTypes())
            put(zip, "_rels/.rels", rootRels())
            put(zip, "docProps/core.xml", coreProps(sheetName))
            put(zip, "docProps/app.xml", appProps())
            put(zip, "xl/workbook.xml", workbook(sheetName))
            put(zip, "xl/_rels/workbook.xml.rels", workbookRels())
            put(zip, "xl/styles.xml", styles())
            put(zip, "xl/sharedStrings.xml", shared.toXml(totalRefs))
            put(zip, "xl/worksheets/sheet1.xml", sheet(rows, refs, widths))
        }
    }

    private fun put(zip: ZipOutputStream, name: String, body: String) {
        zip.putNextEntry(ZipEntry(name))
        // 首行必须是 XML 声明，去掉 trimIndent 留下的前导空行，否则 SAX/Excel 均判非法
        zip.write(body.trim().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    /** 共享字符串表：`<si><t>` 去重池。 */
    private class SharedStrings {
        private val list = ArrayList<String>()
        private val index = HashMap<String, Int>()

        fun indexOf(value: String): Int = index.getOrPut(value) {
            list.add(value)
            list.size - 1
        }

        fun toXml(totalRefs: Int): String {
            val sb = StringBuilder(1024 + list.sumOf { it.length + 24 })
            sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            sb.append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"""")
            sb.append(""" count="$totalRefs" uniqueCount="${list.size}">""")
            list.forEach { sb.append("""<si><t xml:space="preserve">""").append(escape(it)).append("</t></si>") }
            sb.append("</sst>")
            return sb.toString()
        }
    }

    private fun contentTypes() = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
          <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
          <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
          <Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>
        </Types>
    """.trimIndent()

    private fun rootRels() = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
          <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
        </Relationships>
    """.trimIndent()

    private fun coreProps(sheetName: String): String {
        val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())
        val title = escape(sheetName.ifBlank { "Sheet1" })
        return """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:dcmitype="http://purl.org/dc/dcmitype/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <dc:title>$title</dc:title>
              <dc:creator>仓位速查</dc:creator>
              <cp:lastModifiedBy>仓位速查</cp:lastModifiedBy>
              <dcterms:created xsi:type="dcterms:W3CDTF">$stamp</dcterms:created>
              <dcterms:modified xsi:type="dcterms:W3CDTF">$stamp</dcterms:modified>
            </cp:coreProperties>
        """.trimIndent()
    }

    private fun appProps() = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">
          <Application>仓位速查</Application>
          <DocSecurity>0</DocSecurity>
          <ScaleCrop>false</ScaleCrop>
          <LinksUpToDate>false</LinksUpToDate>
          <SharedDoc>false</SharedDoc>
          <HyperlinksChanged>false</HyperlinksChanged>
          <AppVersion>1.0</AppVersion>
        </Properties>
    """.trimIndent()

    private fun workbook(sheetName: String) = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <fileVersion appName="xl" lastEdited="4" lowestEdited="4" rupBuild="4505"/>
          <workbookPr/>
          <bookViews><workbookView xWindow="0" yWindow="0" windowWidth="19200" windowHeight="11640"/></bookViews>
          <sheets><sheet name="${escape(sheetName.ifBlank { "Sheet1" })}" sheetId="1" r:id="rId1"/></sheets>
          <calcPr calcId="124519"/>
        </workbook>
    """.trimIndent()

    private fun workbookRels() = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
          <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
        </Relationships>
    """.trimIndent()

    /**
     * 最小但完整的样式表：2 个字体（常规 / 加粗）、2 个填充、1 个边框、2 个 cellXfs。
     * 刻意不使用 `theme` 配色（如 `<color theme="1"/>`），避免再拖一个 theme1.xml，
     * 部分阅读器解析不到 theme 时会直接放弃渲染。
     */
    private fun styles() = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="2">
            <font><sz val="11"/><color rgb="FF000000"/><name val="Calibri"/><family val="2"/></font>
            <font><b/><sz val="11"/><color rgb="FF000000"/><name val="Calibri"/><family val="2"/></font>
          </fonts>
          <fills count="2">
            <fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
          </fills>
          <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
          <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
          <cellXfs count="2">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
            <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
          </cellXfs>
          <cellStyles count="1"><cellStyle name="常规" xfId="0" builtinId="0"/></cellStyles>
        </styleSheet>
    """.trimIndent()

    private fun sheet(rows: List<List<String>>, refs: Array<Array<Int>>, widths: List<Double>): String {
        val sb = StringBuilder(4096)
        val lastRow = rows.size.coerceAtLeast(1)
        val lastCol = (rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        // dimension 缺失时部分 Excel / WPS 版本会按空表渲染，必须显式写真实区域
        sb.append("""<dimension ref="A1:${columnName(lastCol - 1)}$lastRow"/>""")
        // 冻结首行，滚动时表头常驻；selection 与 pane 成对出现才是合法冻结窗格
        sb.append("""<sheetViews><sheetView workbookViewId="0">""")
        sb.append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""")
        sb.append("""<selection pane="bottomLeft" activeCell="A2" sqref="A2"/>""")
        sb.append("""</sheetView></sheetViews>""")
        sb.append("""<sheetFormatPr defaultRowHeight="15"/>""")
        if (widths.isNotEmpty()) {
            sb.append("<cols>")
            widths.forEachIndexed { i, w ->
                sb.append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""")
            }
            sb.append("</cols>")
        }
        sb.append("<sheetData>")
        rows.forEachIndexed { r, row ->
            sb.append("""<row r="${r + 1}">""")
            val styleAttr = if (r == 0) """ s="$XF_BOLD"""" else ""
            row.forEachIndexed { c, value ->
                val idx = refs[r][c]
                if (idx >= 0) {
                    val ref = columnName(c) + (r + 1)
                    sb.append("""<c r="$ref"$styleAttr t="s"><v>$idx</v></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    internal fun columnName(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (true) {
            sb.insert(0, ('A' + i % 26))
            i = i / 26 - 1
            if (i < 0) break
        }
        return sb.toString()
    }

    private fun escape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
