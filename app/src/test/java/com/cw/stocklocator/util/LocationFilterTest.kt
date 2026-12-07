package com.cw.stocklocator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 储位子弹窗漏列回归测试。
 *
 * 真实库：储位去重 1409 个，其中 A 开头 784 个。旧实现 `filtered.take(40)` 只渲染前 40 条、
 * `zones.take(6)` 只给前 5 个区段，导致「选 A 区看不到目标储位、怎么滑都找不到」。
 */
class LocationFilterTest {

    private fun aZoneOptions(n: Int): List<LocationOption> =
        (1..n).map { i -> LocationOption("A%02dL %d-%d".format(i, i % 5 + 1, i % 4 + 1), "A区", i) }

    private fun bZoneOptions(n: Int): List<LocationOption> =
        (1..n).map { i -> LocationOption("B%02dL 1-1".format(i), "B区", i) }

    @Test
    fun aZoneReturnsEveryLocationEvenFarBeyondForty() {
        val options = aZoneOptions(784) + bZoneOptions(1) +
            LocationOption("九楼 A04L 2-4", "其他区", 1)
        val got = LocationFilter.filter(options, "A区")
        assertEquals("A 区必须一条不漏（旧实现被 take(40) 截断）", 784, got.size)
        assertTrue(got.all { it.code.startsWith("A") })
        assertEquals("最后一条也要在", "A784L 5-1", got.last().code)
    }

    @Test
    fun zonesAreNotTruncatedToFive() {
        val options = ('A'..'J').map { LocationOption("${it}01L 1-1", "${it}区", 1) } +
            LocationOption("九楼 B03R 1-4", "其他区", 1)
        val zones = LocationFilter.zones(options)
        assertEquals("全部 + 10 个字母区 + 其他区", 12, zones.size)
        assertEquals(LocationFilter.ALL, zones.first())
        assertTrue("J 区不能被 take(6) 丢掉", zones.contains("J区"))
        assertEquals("其他区殿后", LocationFilter.OTHER_ZONE, zones.last())
    }

    @Test
    fun allZoneReturnsEverything() {
        val options = aZoneOptions(60) + bZoneOptions(60)
        assertEquals(120, LocationFilter.filter(options, LocationFilter.ALL).size)
        assertEquals(listOf(LocationFilter.ALL, "A区", "B区"), LocationFilter.zones(options))
    }

    @Test
    fun blankPersistedZoneFallsBackToDerivedZone() {
        val option = LocationOption("A04L 2-4", "", 3)
        assertEquals("A区", LocationFilter.zoneOf(option))
        assertEquals(1, LocationFilter.filter(listOf(option), "A区").size)
    }

    @Test
    fun chinesePrefixedLocationGroupsIntoOtherZone() {
        assertEquals(
            LocationFilter.OTHER_ZONE,
            LocationFilter.zoneOf(LocationOption("九楼 B03R 1-4", "", 2))
        )
        assertEquals(
            LocationFilter.OTHER_ZONE,
            LocationFilter.zoneOf(LocationOption("7547", "", 2))
        )
    }

    @Test
    fun emptyInputStillOffersAllChip() {
        assertEquals(listOf(LocationFilter.ALL), LocationFilter.zones(emptyList()))
        assertTrue(LocationFilter.filter(emptyList(), "A区").isEmpty())
    }
}
