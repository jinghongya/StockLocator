package com.cw.stocklocator.importexport

import com.cw.stocklocator.data.repo.ImportClearMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** 「新储位」列优先级：存在新储位时一律不用旧储位，0 / 0.0 / - 视为无储位。 */
class NewStorageColumnTest {

    @Test
    fun newStorageWinsOverOldStorage() {
        val headers = listOf(
            "序号", "存货编码", "存货名称", "规格型号", "主计量单位", "现存数量", "新储位", "旧储位"
        )
        val m = HeaderMapper.detect(headers)
        assertEquals(1, m[ColumnField.CODE])
        assertEquals(2, m[ColumnField.NAME])
        assertEquals(3, m[ColumnField.SPEC])
        assertEquals(5, m[ColumnField.STOCK])
        assertEquals(6, m[ColumnField.LOCATION])
    }

    @Test
    fun oldStorageFirstInSheetStillNotUsed() {
        val headers = listOf("编码", "名称", "旧储位", "新储位")
        val m = HeaderMapper.detect(headers)
        assertEquals("新储位优先级高于旧储位", 3, m[ColumnField.LOCATION])
    }

    @Test
    fun zeroStorageBecomesEmpty() {
        val rows = listOf(
            listOf("编码", "名称", "新储位"),
            listOf("A-1", "外壳", "0"),
            listOf("A-2", "泵座", "B11R 4-3"),
            listOf("A-3", "油箱", "0.0"),
            listOf("A-4", "阀体", "-")
        )
        val table = SheetTable(rows)
        val mapping = mapOf(
            ColumnField.CODE to 0,
            ColumnField.NAME to 1,
            ColumnField.LOCATION to 2
        )
        val plan = ImportPlanner.plan(table, mapping, emptyList(), ImportClearMode.CLEAR_ALL)
        assertEquals(4, plan.toInsert.size)
        assertEquals("", plan.toInsert[0].location)
        assertEquals("B11R 4-3", plan.toInsert[1].location)
        assertEquals("", plan.toInsert[2].location)
        assertEquals("", plan.toInsert[3].location)
    }
}
