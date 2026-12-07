package com.cw.stocklocator.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StockParserTest {

    @Test
    fun parsesQuantityAndUnit() {
        val p = StockParser.parse("450 个")
        assertEquals(450.0, p.qty!!, 1e-9)
        assertEquals("个", p.unit)
    }

    @Test
    fun parsesThousandsSeparator() {
        val p = StockParser.parse("1,200 pcs")
        assertEquals(1200.0, p.qty!!, 1e-9)
        assertEquals("pcs", p.unit)
    }

    @Test
    fun parsesCompactUnit() {
        val p = StockParser.parse("12盒")
        assertEquals(12.0, p.qty!!, 1e-9)
        assertEquals("盒", p.unit)
    }

    @Test
    fun parsesDecimal() {
        val p = StockParser.parse("3.5 米")
        assertEquals(3.5, p.qty!!, 1e-9)
        assertEquals("米", p.unit)
    }

    @Test
    fun emptyInputReturnsNullQuantity() {
        val p = StockParser.parse("   ")
        assertNull(p.qty)
        assertEquals("", p.unit)
    }

    @Test
    fun isZeroDetectsEmptyStock() {
        assertTrue(StockParser.isZero("0 包", 0.0))
        assertTrue(StockParser.isZero("0", null))
        assertFalse(StockParser.isZero("10 个", 10.0))
        assertFalse(StockParser.isZero("", null))
    }
}
