package com.cw.stocklocator.util

/**
 * 储位自然序工具。
 *
 * 支持 `A03-02-B`、`A1`、`B12`、`SH-A-01` 等常见写法：
 * - 区段 = 首段中的字母前缀（`A03-02-B` → `A区`，`SH-A-01` → `SH区`）。
 * - 排序键 = 各段按「数字补零到 4 位、非数字原样小写」拼接，保证 A2 < A10。
 */
object NaturalOrder {

    private val SEGMENT_SPLIT = Regex("[-_/\\s]+")
    private val ALPHA_PREFIX = Regex("^([A-Za-z]+)")

    /** 区段名，用于下拉顶部胶囊筛选。空储位返回空串。 */
    fun zoneOf(location: String): String {
        val s = location.trim()
        if (s.isEmpty()) return ""
        val first = SEGMENT_SPLIT.split(s).firstOrNull().orEmpty()
        val m = ALPHA_PREFIX.find(first)
        return if (m != null) m.groupValues[1].uppercase() + "区" else "其他区"
    }

    /** 自然序键；空储位排最后。 */
    fun sortKeyOf(location: String): String {
        val s = location.trim()
        if (s.isEmpty()) return "\uFFFF"
        return SEGMENT_SPLIT.split(s)
            .filter { it.isNotEmpty() }
            .joinToString("-") { segment ->
                val digits = segment.filter { it.isDigit() }
                val letters = segment.filter { it.isLetter() }.lowercase()
                if (digits.isNotEmpty()) {
                    letters + digits.padStart(4, '0') + segment.filter { !it.isLetterOrDigit() }
                } else {
                    letters
                }
            }
    }

    /** 储位比较器：先按区段，再按自然序键。 */
    val locationComparator: Comparator<String> = Comparator { a, b ->
        val za = zoneOf(a)
        val zb = zoneOf(b)
        if (za != zb) za.compareTo(zb) else sortKeyOf(a).compareTo(sortKeyOf(b))
    }
}
