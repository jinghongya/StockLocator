package com.cw.stocklocator.importexport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 表头映射：精确别名、噪声归一化、包含匹配回退、列不重复、必填缺失提示、描述文本。 */
class HeaderMapperTest {

    @Test
    fun mapsExactAliases() {
        val headers = listOf("物料编号", "品名", "型号规格", "库位", "数量", "说明")
        val m = HeaderMapper.detect(headers)
        assertEquals(0, m[ColumnField.CODE])
        assertEquals(1, m[ColumnField.NAME])
        assertEquals(2, m[ColumnField.SPEC])
        assertEquals(3, m[ColumnField.LOCATION])
        assertEquals(4, m[ColumnField.STOCK])
        assertEquals(5, m[ColumnField.REMARK])
        assertTrue(HeaderMapper.missingRequired(m).isEmpty())
    }

    @Test
    fun normalizesNoiseInHeaders() {
        val headers = listOf("物料编码*", "名称（必填）", "库存数量(个)")
        val m = HeaderMapper.detect(headers)
        assertEquals(0, m[ColumnField.CODE])
        assertEquals(1, m[ColumnField.NAME])
        assertEquals(2, m[ColumnField.STOCK])
    }

    @Test
    fun fallsBackToContainmentOnSecondRound() {
        val headers = listOf("物料编码(主键)", "材料名称", "存放位置", "结存", "备注信息")
        val m = HeaderMapper.detect(headers)
        assertEquals(0, m[ColumnField.CODE])
        assertEquals(1, m[ColumnField.NAME])
        assertEquals(2, m[ColumnField.LOCATION])
        assertEquals(3, m[ColumnField.STOCK])
        assertEquals(4, m[ColumnField.REMARK])
    }

    @Test
    fun neverReusesSameColumnTwice() {
        val headers = listOf("编码", "名称", "名称")
        val m = HeaderMapper.detect(headers)
        assertEquals(0, m[ColumnField.CODE])
        assertEquals(1, m[ColumnField.NAME])
        assertEquals("映射列必须互不重复", m.size, m.values.toSet().size)
    }

    @Test
    fun reportsMissingRequiredFields() {
        // 名称允许为空：名称/储位都在时不该报缺列
        assertTrue(HeaderMapper.missingRequired(HeaderMapper.detect(listOf("编码", "储位"))).isEmpty())

        // 唯一必填项是「编码」
        val noCode = HeaderMapper.detect(listOf("名称", "储位"))
        assertEquals(listOf(ColumnField.CODE), HeaderMapper.missingRequired(noCode))
    }

    @Test
    fun describeListsMappedHeaders() {
        val headers = listOf("编码", "名称")
        val text = HeaderMapper.describe(HeaderMapper.detect(headers), headers)
        assertTrue(text.contains("编码 ← 编码"))
        assertTrue(text.contains("名称 ← 名称"))
    }
}
