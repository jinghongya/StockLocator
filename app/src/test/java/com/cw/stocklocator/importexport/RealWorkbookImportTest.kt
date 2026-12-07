package com.cw.stocklocator.importexport

import com.cw.stocklocator.data.repo.ImportClearMode
import com.cw.stocklocator.data.search.SearchIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

/**
 * 真实仓储位表回归（`REAL_XLSX` 环境变量指向 .xlsx，未设置时自动跳过）：
 * 储位只取「新储位」列、全量入库、检索命中与延迟。
 */
class RealWorkbookImportTest {

    private val blankish = setOf("", "0", "0.0", "0.00", "0.000")

    private fun realFile(): File {
        val p = System.getenv("REAL_XLSX")
        Assume.assumeTrue("未设置 REAL_XLSX，跳过真实表回归", !p.isNullOrBlank())
        val f = File(p!!)
        Assume.assumeTrue("真实表不存在: $p", f.isFile)
        return f
    }

    @Test
    fun mapsLocationToNewStorageColumnOnly() {
        val table = XlsxReader.read(realFile())
        val header = table.rows[table.headerRowIndex()]
        println("[REAL] header=$header")
        val m = HeaderMapper.detect(header)
        println("[REAL] mapping=" + HeaderMapper.describe(m, header))
        assertEquals("编码列", 1, m[ColumnField.CODE])
        assertEquals("名称列", 2, m[ColumnField.NAME])
        assertEquals("规格列", 3, m[ColumnField.SPEC])
        assertEquals("库存列", 5, m[ColumnField.STOCK])
        assertEquals("储位必须取「新储位」列", 7, m[ColumnField.LOCATION])
        assertEquals("第 8 列表头", "新储位", header[7].trim())
        assertNotEquals("第 9 列表头不能是储位来源", "新储位", header[8].trim())
        assertEquals("旧储位列不得被映射", false, m.values.contains(8))
        assertTrue("必填字段齐全", HeaderMapper.missingRequired(m).isEmpty())
    }

    @Test
    fun importsRealTableTakingOnlyNewStorageValues() {
        val table = XlsxReader.read(realFile())
        val header = table.rows[table.headerRowIndex()]
        val mapping = HeaderMapper.detect(header)
        val codeCol = mapping.getValue(ColumnField.CODE)
        val newCol = 7
        val oldCol = 8
        val plan = ImportPlanner.plan(table, mapping, emptyList(), ImportClearMode.CLEAR_ALL)
        val s = plan.summary
        println(
            "[REAL] rowCount=${table.rowCount} headerRow=${s.headerRow} totalRows=${s.totalRows} " +
                "inserted=${s.inserted} skipped=${s.skippedEmptyCode} dup=${s.duplicatesInFile}"
        )
        println(
            "[REAL] first3=" + plan.toInsert.take(3)
                .map { "${it.code}|${it.name}|${it.spec}|${it.location}|${it.stock}" }
        )
        assertEquals("真实表数据行数", 3901, s.totalRows)
        assertEquals("无空编码", 0, s.skippedEmptyCode)
        assertEquals("无文件内重复编码", 0, s.duplicatesInFile)
        assertEquals("全部行入库", 3901, s.inserted)
        assertEquals("行数守恒", s.totalRows, s.inserted + s.skippedEmptyCode + s.duplicatesInFile)

        val newByCode = HashMap<String, String>(4096)
        val oldByCode = HashMap<String, String>(4096)
        for (r in (s.headerRow + 1) until table.rowCount) {
            val row = table.rows[r]
            val code = row.getOrNull(codeCol)?.trim().orEmpty()
            if (code.isEmpty()) continue
            newByCode[code] = row.getOrNull(newCol)?.trim().orEmpty()
            oldByCode[code] = row.getOrNull(oldCol)?.trim().orEmpty()
        }

        var mismatch = 0
        var withLocation = 0
        var withoutLocation = 0
        var leakedOld = 0
        for (e in plan.toInsert) {
            val rawNew = newByCode[e.code] ?: ""
            val expected = if (blankish.contains(rawNew)) "" else rawNew
            if (e.location != expected) {
                mismatch++
                if (mismatch <= 5) println("[REAL] 储位不一致 code=${e.code} got='${e.location}' want='$expected'")
            }
            if (e.location.isEmpty()) {
                withoutLocation++
                val rawOld = oldByCode[e.code] ?: ""
                if (!blankish.contains(rawOld) && e.location == rawOld) leakedOld++
            } else {
                withLocation++
            }
        }
        println("[REAL] 有储位=$withLocation 无储位=$withoutLocation 不一致=$mismatch 旧值泄漏=$leakedOld")
        assertEquals("储位必须逐行等于「新储位」列", 0, mismatch)
        assertEquals("旧储位不得回填", 0, leakedOld)
        assertEquals("真实表有储位行数", 3571, withLocation)
        assertEquals("真实表无储位行数", 330, withoutLocation)
        assertTrue("编码只能是纯数字串，不能带小数点", plan.toInsert.none { it.code.contains(".") })
    }

    @Test
    fun searchFindsRealRecordsByCodeAndNewLocation() {
        val table = XlsxReader.read(realFile())
        val header = table.rows[table.headerRowIndex()]
        val mapping = HeaderMapper.detect(header)
        val plan = ImportPlanner.plan(table, mapping, emptyList(), ImportClearMode.CLEAR_ALL)
        val index = SearchIndex(plan.toInsert)
        val first = plan.toInsert.first { it.location.isNotEmpty() }
        val byCode = index.search(first.code)
        val byLoc = index.search(first.location)
        println("[REAL] 检索 code=${first.code} -> ${byCode.size} 条；储位=${first.location} -> ${byLoc.size} 条")
        assertTrue("编码必须能命中自己", byCode.any { it.code == first.code })
        assertTrue("新储位必须能命中", byLoc.any { it.code == first.code })

        val t0 = System.nanoTime()
        repeat(200) { index.search(first.location) }
        val ms = (System.nanoTime() - t0) / 1_000_000.0 / 200.0
        println("[REAL] 3901 条真实数据单次检索均值=" + String.format("%.3f", ms) + "ms")
        assertTrue("真实数据检索应远快于 30ms", ms < 30.0)
    }
}
