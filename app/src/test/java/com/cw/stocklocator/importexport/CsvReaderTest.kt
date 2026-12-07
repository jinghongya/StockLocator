package com.cw.stocklocator.importexport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/** CSV 读取：UTF-8 BOM、GB18030 回退、引号包裹与分号分隔、尾部空行裁剪、表头行定位。 */
class CsvReaderTest {

    @Test
    fun readsUtf8WithBom() {
        val bom = byteArrayOf(-17, -69, -65)
        val body = "编码,名称,储位\r\nP-1,六角螺栓,A03-02-B\r\n".toByteArray(Charsets.UTF_8)
        val table = CsvReader.read(bom + body)
        assertEquals(2, table.rowCount)
        assertEquals("编码", table.cell(0, 0))
        assertEquals("P-1", table.cell(1, 0))
        assertEquals("A03-02-B", table.cell(1, 2))
        assertEquals(0, table.headerRowIndex())
    }

    @Test
    fun readsGb18030WhenNotValidUtf8() {
        val text = "编码,名称,储位\r\nP-9,聚氨酯密封圈,C02-05-A\r\n"
        val bytes = text.toByteArray(Charset.forName("GB18030"))
        val table = CsvReader.read(bytes)
        assertEquals("编码", table.cell(0, 0))
        assertEquals("聚氨酯密封圈", table.cell(1, 1))
        assertEquals("C02-05-A", table.cell(1, 2))
    }

    @Test
    fun handlesQuotedFieldsAndSemicolonDelimiter() {
        val text = "code;name;remark\nP-2;\"a,b\";\"say \"\"hi\"\"\"\n"
        val table = CsvReader.read(text.toByteArray(Charsets.UTF_8))
        assertEquals(2, table.rowCount)
        assertEquals("a,b", table.cell(1, 1))
        assertEquals("say \"hi\"", table.cell(1, 2))
    }

    @Test
    fun skipsTrailingBlankRows() {
        val text = "编码,名称\nP-3,螺母\n\n\n"
        val table = CsvReader.read(text.toByteArray(Charsets.UTF_8))
        assertEquals(2, table.rowCount)
    }

    @Test
    fun headerRowIsFirstRowWithTwoNonBlankCells() {
        val text = "仓位速查导出\n编码,名称,储位\nP-4,垫片,A01\r\n"
        val table = CsvReader.read(text.toByteArray(Charsets.UTF_8))
        assertEquals(1, table.headerRowIndex())
        assertTrue(table.rowCount >= 3)
    }
}
