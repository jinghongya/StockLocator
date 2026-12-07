package com.cw.stocklocator.util

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 储位多值解析：逗号/分号/顿号/换行都可分段，**空格不拆**（储位本身含空格，如 `A01L 2-1`），
 * 归一化统一成半角逗号 + 去重 + 去空。
 */
class LocationsTest {

    @Test
    fun splitsOnHalfAndFullWidthComma() {
        assertEquals(listOf("A01L 2-1", "B13 6-4"), Locations.split("A01L 2-1,B13 6-4"))
        assertEquals(listOf("A01L 2-1", "B13 6-4"), Locations.split("A01L 2-1，B13 6-4"))
    }

    @Test
    fun keepsSpaceInsideOneLocation() {
        val one = Locations.split("A01L 2-1")
        assertEquals(1, one.size)
        assertEquals("A01L 2-1", one.first())
    }

    @Test
    fun splitsOnSemicolonSlashAndNewline() {
        assertEquals(listOf("A1", "B2", "C3", "D4"), Locations.split("A1;B2、C3\nD4"))
        assertEquals(listOf("A1", "B2"), Locations.split("A1；B2"))
    }

    @Test
    fun normalizeTrimsDedupesAndUsesHalfWidthComma() {
        assertEquals("B2,A1", Locations.normalize(" B2 ，A1 , B2 "))
        assertEquals("", Locations.normalize("   "))
        assertEquals("", Locations.normalize(",，;"))
    }

    @Test
    fun firstOfCountAppendRemove() {
        assertEquals("A1", Locations.firstOf("A1,B2"))
        assertEquals("", Locations.firstOf(""))
        assertEquals(2, Locations.count("A1,B2"))
        assertEquals("A1", Locations.append("", "A1"))
        assertEquals("A1,B2", Locations.append("A1", "B2"))
        assertEquals("A1,B2", Locations.append("A1,B2", "A1"))
        assertEquals("B2", Locations.remove("A1,B2", "A1"))
        assertEquals("A1", Locations.remove("A1", "B2"))
    }
}
