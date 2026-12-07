package com.cw.stocklocator.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelParserTest {

    @Test
    fun parsesLabelledBlock() {
        val r = LabelParser.parse(
            listOf(
                "料号：P-2024-001",
                "品名：内六角螺栓",
                "规格：M8×40",
                "储位：A03-02-B",
                "数量：450 个"
            )
        )
        assertEquals("P-2024-001", r.code)
        assertEquals("内六角螺栓", r.name)
        assertEquals("M8×40", r.spec)
        assertEquals("A03-02-B", r.location)
        assertTrue(r.unit.startsWith("450"))
        assertEquals(5, r.rawBlocks.size)
        assertFalse(r.isEmpty)
    }

    @Test
    fun parsesHalfWidthColonAndEnglishLabels() {
        val r = LabelParser.parse(
            listOf(
                "Code: PN-77712X",
                "Name: 深沟球轴承",
                "Spec: 6204-2RS",
                "Location: B01-01-C"
            )
        )
        assertEquals("PN-77712X", r.code)
        assertEquals("深沟球轴承", r.name)
        assertEquals("6204-2RS", r.spec)
        assertEquals("B01-01-C", r.location)
    }

    @Test
    fun firstHitWinsPerField() {
        val r = LabelParser.parse(listOf("编码：A-1", "编码：B-2"))
        assertEquals("A-1", r.code)
    }

    @Test
    fun unlabelledCodeLikeLineBecomesCode() {
        val r = LabelParser.parse(listOf("PN2024001X", "深沟球轴承"))
        assertEquals("PN2024001X", r.code)
        assertEquals("深沟球轴承", r.name)
    }

    @Test
    fun emptyInputIsEmpty() {
        val r = LabelParser.parse(emptyList())
        assertTrue(r.isEmpty)
        assertTrue(r.rawBlocks.isEmpty())
    }
}
