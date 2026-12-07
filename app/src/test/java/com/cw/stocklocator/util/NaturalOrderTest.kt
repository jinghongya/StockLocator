package com.cw.stocklocator.util

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderTest {

    @Test
    fun zoneOfTakesAlphaPrefix() {
        assertEquals("A区", NaturalOrder.zoneOf("A03-02-B"))
        assertEquals("A区", NaturalOrder.zoneOf("A1"))
        assertEquals("SH区", NaturalOrder.zoneOf("SH-A-01"))
        assertEquals("", NaturalOrder.zoneOf("   "))
    }

    @Test
    fun sortKeyPadsNumericSegments() {
        assertEquals("a0003-0002-b", NaturalOrder.sortKeyOf("A03-02-B"))
        assertEquals("a0010", NaturalOrder.sortKeyOf("A10"))
    }

    @Test
    fun a2SortsBeforeA10() {
        val sorted = listOf("A10", "A2", "A1").sortedWith(NaturalOrder.locationComparator)
        assertEquals(listOf("A1", "A2", "A10"), sorted)
    }

    @Test
    fun fullLocationsSortNaturally() {
        val sorted = listOf("A03-10-A", "B01-01-C", "A03-02-B")
            .sortedWith(NaturalOrder.locationComparator)
        assertEquals(listOf("A03-02-B", "A03-10-A", "B01-01-C"), sorted)
    }
}
