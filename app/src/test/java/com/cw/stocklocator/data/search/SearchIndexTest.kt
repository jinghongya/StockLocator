package com.cw.stocklocator.data.search

import com.cw.stocklocator.data.db.MaterialEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.min

class SearchIndexTest {

    private fun item(
        code: String,
        name: String,
        spec: String = "",
        loc: String = "",
        remark: String = ""
    ) = MaterialEntity(code = code, name = name, spec = spec, location = loc, remark = remark)

    private val fixtures = listOf(
        item("P-2024-001", "内六角螺栓", "M8×40", "A03-02-B"),
        item("P-2024-010", "外六角螺栓", "M10×50", "A03-10-A"),
        item("B-1002", "深沟球轴承", "6204-2RS", "B01-01-C"),
        item("C-77", "聚氨酯密封圈", "φ40×5", "C02-05-A", "耐油"),
        item("D-9", "不锈钢波纹管", "DN25", "D01")
    )

    @Test
    fun singleTokenMatchesAcrossFields() {
        val index = SearchIndex(fixtures)
        assertEquals(1, index.search("B-1002").size)
        // 名称命中
        assertEquals(1, index.search("轴承").size)
        // 规格命中
        assertEquals(1, index.search("6204").size)
        // 储位命中
        assertEquals(1, index.search("C02-05").size)
        // 备注命中
        assertEquals(1, index.search("耐油").size)
    }

    @Test
    fun multiTokenIsAnd() {
        val index = SearchIndex(fixtures)
        assertEquals(2, index.search("螺栓").size)
        assertEquals(1, index.search("螺栓 M10").size)
        assertEquals(0, index.search("螺栓 轴承").size)
    }

    @Test
    fun caseInsensitive() {
        val index = SearchIndex(fixtures)
        assertEquals(1, index.search("p-2024-001").size)
        assertEquals(1, index.search("dn25").size)
    }

    @Test
    fun emptyQueryReturnsAll() {
        val index = SearchIndex(fixtures)
        assertEquals(fixtures.size, index.search("").size)
        assertEquals(fixtures.size, index.search("   ").size)
    }

    @Test
    fun exactCodeRanksFirst() {
        val index = SearchIndex(fixtures)
        val hits = index.search("P-2024-010")
        assertEquals("P-2024-010", hits.first().code)
    }

    @Test
    fun sortedByLocationNaturally() {
        val index = SearchIndex(fixtures)
        val codes = index.search("P-2024").map { it.code }
        // A03-02-B 应排在 A03-10-A 之前（自然序）
        assertEquals(listOf("P-2024-001", "P-2024-010"), codes)
    }

    private fun pct(sorted: LongArray, p: Double): Double {
        val idx = min(sorted.size - 1, (sorted.size * p).toInt())
        return sorted[idx] / 1_000_000.0
    }

    @Test
    fun perfOn10k() {
        val items = (0 until 10_000).map { i ->
            MaterialEntity(
                code = "P-" + (100000 + i),
                name = "物料" + (i % 500) + "组件",
                spec = "M" + (i % 40) + "×" + (i % 90),
                location = String.format(
                    Locale.CHINA,
                    "%c%02d-%02d-%c",
                    ('A' + (i % 5)),
                    i % 20,
                    i % 30,
                    ('A' + (i % 4))
                ),
                remark = if (i % 7 == 0) "耐高温" else "",
                stockQty = (i % 100).toDouble()
            )
        }
        val queries = listOf(
            "螺栓", "P-1000", "物料1", "M8", "耐高温", "A03", "P-109999",
            "物料12", "M12×", "组件", "A04-01", "P-105000", "物料88", "M30",
            "耐高温 A03", "物料 组件", "P-10", "M9×9", "A0", "物料4"
        )

        val index = SearchIndex(items)
        val runs = 200

        // 热路径：索引常驻内存，仅计时过滤 + 排序
        val warm = LongArray(runs * queries.size)
        var n = 0
        repeat(runs) {
            for (q in queries) {
                val t0 = System.nanoTime()
                index.search(q)
                warm[n++] = System.nanoTime() - t0
            }
        }
        warm.sort()

        // 冷路径：每次重建索引后再检索
        val cold = LongArray(runs)
        repeat(runs) {
            val t0 = System.nanoTime()
            SearchIndex(items).search(queries[it % queries.size])
            cold[it] = System.nanoTime() - t0
        }
        cold.sort()

        println(
            String.format(
                Locale.CHINA,
                "[PERF-10k] warm(%d runs): p50=%.2fms p95=%.2fms max=%.2fms | cold(%d runs, 含建索引): p50=%.2fms p95=%.2fms max=%.2fms",
                warm.size, pct(warm, 0.50), pct(warm, 0.95), pct(warm, 1.0),
                cold.size, pct(cold, 0.50), pct(cold, 0.95), pct(cold, 1.0)
            )
        )

        // 指标对照：PRD 要求单次检索 30ms 内
        assertTrue("warm p95 应 < 30ms，实际 " + pct(warm, 0.95), pct(warm, 0.95) < 30.0)
        assertTrue("cold p95 应 < 300ms，实际 " + pct(cold, 0.95), pct(cold, 0.95) < 300.0)
        assertEquals(10_000, index.all().size)
    }
}
