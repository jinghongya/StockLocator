package com.cw.stocklocator.util

/** 搜索命中区间计算：把关键词在文本中的出现位置合并成不重叠区间，供荧光黄高亮使用。 */
object Highlight {

    fun ranges(text: String, tokens: List<String>): List<IntRange> {
        if (text.isEmpty() || tokens.isEmpty()) return emptyList()
        val lower = text.lowercase()
        val found = ArrayList<IntRange>(4)
        for (raw in tokens) {
            val token = raw.lowercase()
            if (token.isEmpty()) continue
            var idx = lower.indexOf(token)
            while (idx >= 0) {
                found.add(idx until idx + token.length)
                idx = lower.indexOf(token, idx + token.length)
            }
        }
        if (found.isEmpty()) return emptyList()
        found.sortBy { it.first }
        val merged = ArrayList<IntRange>(found.size)
        var cur = found[0]
        for (i in 1 until found.size) {
            val r = found[i]
            cur = if (r.first <= cur.last + 1) {
                cur.first..maxOf(cur.last, r.last)
            } else {
                merged.add(cur)
                r
            }
        }
        merged.add(cur)
        return merged
    }
}
