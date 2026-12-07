package com.cw.stocklocator.importexport

import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.data.repo.ImportClearMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** 导入规划：保留自建时升级既有行、清空模式全量插入、空单元格不覆盖旧储位、库存结构化、空编码跳过。 */
class ImportPlannerTest {

    private val table = SheetTable(
        listOf(
            listOf("编码", "名称", "规格", "储位", "库存", "备注"),
            listOf("P-001", "自建螺栓", "M8", "A01-01-A", "10 个", ""),
            listOf("P-002", "新螺栓", "M10", "A02-01-A", "5 个", ""),
            listOf("", "无编码行", "", "", "", ""),
            listOf("P-002", "重复编码行", "", "", "", "")
        ),
        "Sheet1"
    )

    private val mapping = mapOf(
        ColumnField.CODE to 0,
        ColumnField.NAME to 1,
        ColumnField.SPEC to 2,
        ColumnField.LOCATION to 3,
        ColumnField.STOCK to 4,
        ColumnField.REMARK to 5
    )

    private val existing = listOf(
        MaterialEntity(
            id = 7L,
            code = "P-001",
            name = "自建螺栓",
            location = "A01-01-A",
            source = 1,
            updatedAt = 0L
        )
    )

    @Test
    fun modeAUpgradesSelfBuiltAndDropsBadge() {
        val plan = ImportPlanner.plan(table, mapping, existing, ImportClearMode.KEEP_SELF_BUILT)
        assertEquals(1, plan.toUpgrade.size)
        val up = plan.toUpgrade.first()
        assertEquals(7L, up.id)
        assertEquals("P-001", up.code)
        assertEquals("自建螺栓", up.name)
        assertEquals(0, up.source)
        assertEquals(1, plan.toInsert.size)
        assertEquals("P-002", plan.toInsert.first().code)
        assertEquals(1, plan.summary.skippedEmptyCode)
        assertEquals(1, plan.summary.duplicatesInFile)
        assertEquals(4, plan.summary.totalRows)
        assertEquals(1, plan.summary.upgraded)
        assertEquals(0, plan.summary.headerRow)
        assertEquals(ImportClearMode.KEEP_SELF_BUILT, plan.summary.clearedMode)
    }

    @Test
    fun modeBTreatsEverythingAsInsert() {
        val plan = ImportPlanner.plan(table, mapping, existing, ImportClearMode.CLEAR_ALL)
        assertEquals(0, plan.toUpgrade.size)
        assertEquals(2, plan.toInsert.size)
        assertEquals(setOf("P-001", "P-002"), plan.toInsert.map { it.code }.toSet())
    }

    @Test
    fun upgradeKeepsOldLocationWhenExcelCellBlank() {
        val t = SheetTable(
            listOf(
                listOf("编码", "名称", "储位"),
                listOf("P-001", "正式名称", "")
            )
        )
        val m = mapOf(
            ColumnField.CODE to 0,
            ColumnField.NAME to 1,
            ColumnField.LOCATION to 2
        )
        val plan = ImportPlanner.plan(t, m, existing, ImportClearMode.KEEP_SELF_BUILT)
        val up = plan.toUpgrade.first()
        assertEquals("正式名称", up.name)
        assertEquals("A01-01-A", up.location)
    }

    @Test
    fun stockIsStructuredDuringImport() {
        val plan = ImportPlanner.plan(table, mapping, existing, ImportClearMode.KEEP_SELF_BUILT)
        val inserted = plan.toInsert.first()
        assertEquals(5.0, inserted.stockQty!!, 1e-9)
        assertEquals("个", inserted.unit)
        assertEquals("5 个", inserted.stock)
    }

    @Test
    fun emptyCodeOnlyFileInsertsNothing() {
        val t = SheetTable(
            listOf(
                listOf("编码", "名称"),
                listOf("", "只有名称"),
                listOf("   ", "仍是空编码")
            )
        )
        val m = mapOf(
            ColumnField.CODE to 0,
            ColumnField.NAME to 1
        )
        val plan = ImportPlanner.plan(t, m, emptyList(), ImportClearMode.KEEP_SELF_BUILT)
        assertEquals(0, plan.toInsert.size)
        assertEquals(2, plan.summary.skippedEmptyCode)
        assertEquals(0, plan.summary.duplicatesInFile)
    }

    @Test
    fun blankNameIsKeptBlankInsteadOfCopyingCode() {
        val t = SheetTable(
            listOf(
                listOf("编码", "名称", "储位"),
                listOf("P-100", "", "A01L 2-1"),
                listOf("P-101", "   ", "")
            )
        )
        val m = mapOf(
            ColumnField.CODE to 0,
            ColumnField.NAME to 1,
            ColumnField.LOCATION to 2
        )
        val plan = ImportPlanner.plan(t, m, emptyList(), ImportClearMode.KEEP_SELF_BUILT)
        assertEquals(2, plan.toInsert.size)
        // 名称缺失就保持空，不再回填成编码
        assertEquals("", plan.toInsert.first { it.code == "P-100" }.name)
        assertEquals("", plan.toInsert.first { it.code == "P-101" }.name)
        assertEquals("A01L 2-1", plan.toInsert.first { it.code == "P-100" }.location)
    }

    @Test
    fun multiLocationCellIsSplitAndPlaceholdersDroppedPerSegment() {
        val t = SheetTable(
            listOf(
                listOf("编码", "储位"),
                listOf("P-200", "A01L 2-1，B13 6-4"),
                listOf("P-201", "A02-1, 0"),
                listOf("P-202", "0")
            )
        )
        val m = mapOf(
            ColumnField.CODE to 0,
            ColumnField.LOCATION to 1
        )
        val plan = ImportPlanner.plan(t, m, emptyList(), ImportClearMode.KEEP_SELF_BUILT)
        val byCode = plan.toInsert.associateBy { it.code }
        // 全角逗号也拆，统一半角逗号
        assertEquals("A01L 2-1,B13 6-4", byCode.getValue("P-200").location)
        // 占位符 0 逐段丢弃，保留真实储位
        assertEquals("A02-1", byCode.getValue("P-201").location)
        assertEquals("", byCode.getValue("P-202").location)
    }
}
