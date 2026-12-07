package com.cw.stocklocator.importexport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 自研 XlsxWriter 写出的文件必须能被自研 XlsxReader 无损读回（共享字符串 + XML 转义）。 */
class XlsxRoundTripTest {

    @Test
    fun writeThenReadPreservesRows() {
        val rows = listOf(
            listOf("编码", "名称", "规格", "储位", "库存", "备注"),
            listOf("P-2024-001", "内六角螺栓", "M8×40", "A03-02-B", "450 个", "耐油 & 防松 <重要> \"A\""),
            listOf("B-1002", "深沟球轴承", "6204-2RS", "B01-01-C", "0 包", "")
        )
        val f = File.createTempFile("sl_roundtrip", ".xlsx")
        try {
            XlsxWriter.write(f, "物料", rows)
            assertTrue("文件应写出内容", f.length() > 0)
            val table = XlsxReader.read(f)
            assertEquals(rows.size, table.rowCount)
            assertTrue(table.sheetName.isNotEmpty())
            for (r in rows.indices) {
                for (c in rows[r].indices) {
                    assertEquals("row=$r col=$c", rows[r][c], table.cell(r, c))
                }
            }
        } finally {
            f.delete()
        }
    }

    @Test
    fun writtenFileFeedsImportPipeline() {
        val rows = listOf(
            listOf("物料编码", "品名", "存放位置"),
            listOf("C-77", "聚氨酯密封圈", "C02-05-A")
        )
        val f = File.createTempFile("sl_pipeline", ".xlsx")
        try {
            XlsxWriter.write(f, "Sheet1", rows)
            val table = XlsxReader.read(f)
            val mapping = HeaderMapper.detect(table.rows[table.headerRowIndex()])
            assertEquals(0, mapping[ColumnField.CODE])
            assertEquals(1, mapping[ColumnField.NAME])
            assertEquals(2, mapping[ColumnField.LOCATION])
            assertTrue(HeaderMapper.missingRequired(mapping).isEmpty())
            assertEquals("C-77", table.cell(table.headerRowIndex() + 1, mapping[ColumnField.CODE]!!))
        } finally {
            f.delete()
        }
    }

    /**
     * 包结构必须是「完整标准」的 OOXML：缺 styles / sharedStrings / docProps 时 Excel、WPS、openpyxl
     * 都还能读，但微信内置表格阅读器会渲染成一张空白表（v1.0.32 真机现场）。
     */
    @Test
    fun producesFullStandardParts() {
        val rows = listOf(
            listOf("编码", "名称"),
            listOf("P-1", "螺栓")
        )
        val f = File.createTempFile("sl_parts", ".xlsx")
        try {
            XlsxWriter.write(f, "全部物料", rows, listOf(14.0, 30.0))
            val names = java.util.zip.ZipFile(f).use { zip ->
                zip.entries().asSequence().map { it.name }.toSet()
            }
            for (required in listOf(
                "[Content_Types].xml", "_rels/.rels",
                "docProps/core.xml", "docProps/app.xml",
                "xl/workbook.xml", "xl/_rels/workbook.xml.rels",
                "xl/styles.xml", "xl/sharedStrings.xml",
                "xl/worksheets/sheet1.xml"
            )) {
                assertTrue("缺少部件 $required，实际：$names", names.contains(required))
            }
            val sheetXml = java.util.zip.ZipFile(f).use { zip ->
                zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).readBytes().decodeToString()
            }
            assertTrue("单元格必须用共享字符串", sheetXml.contains("""t="s""""))
            assertTrue("不得再用内联字符串", !sheetXml.contains("inlineStr"))
            assertTrue("表头应加粗", sheetXml.contains("""s="1""""))
            assertTrue("必须有冻结窗格选择区", sheetXml.contains("""<selection pane="bottomLeft""""))
            val sst = java.util.zip.ZipFile(f).use { zip ->
                zip.getInputStream(zip.getEntry("xl/sharedStrings.xml")).readBytes().decodeToString()
            }
            assertTrue("共享字符串应含表头", sst.contains("编码"))
            assertTrue("共享字符串计数 4 个非空单元格", sst.contains("count=\"4\""))
        } finally {
            f.delete()
        }
    }
}
