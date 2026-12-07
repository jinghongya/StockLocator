package com.cw.stocklocator.util

/**
 * 库存字段解析：把「450 个」「0 包」「12盒」「1,200 pcs」拆成数量 + 单位。
 * 解析失败时数量为 null，UI 退回仅展示原始字符串。
 */
object StockParser {

    data class Parsed(val qty: Double?, val unit: String)

    private val NUMBER = Regex("([-+]?\\d+(?:[.,]\\d+)?)")
    private val UNIT = Regex("[\\u4e00-\\u9fa5A-Za-z]+")

    fun parse(raw: String): Parsed {
        val s = raw.trim()
        if (s.isEmpty()) return Parsed(null, "")
        val numMatch = NUMBER.find(s)
        val qty = numMatch?.groupValues?.get(1)
            ?.replace(",", "")
            ?.toDoubleOrNull()
        val unit = UNIT.find(s)?.value ?: ""
        return Parsed(qty, unit)
    }

    /** 库存为 0（含 0.0）时返回 true；无法解析视为非 0。 */
    fun isZero(raw: String, qty: Double?): Boolean {
        if (qty != null) return qty == 0.0
        val s = raw.trim()
        if (s.isEmpty()) return false
        return parse(s).qty == 0.0
    }
}
