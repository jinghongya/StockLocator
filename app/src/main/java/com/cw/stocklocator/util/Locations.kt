package com.cw.stocklocator.util

/**
 * 储位多值工具。
 *
 * 实际使用中货架会放不下，同一物料可能分散在多个库位（如 `A01L 2-1,B13 6-4`）。
 * 库里**不新增表、不改 schema**，储位仍存一个字符串，只是约定「半角逗号分隔的多值」，
 * 所有读写储位的地方都先经过这里，保证：
 *
 * - 输入（表单手输 / 下拉选择 / 识标回填 / 导入表格）→ [normalize] 统一半角逗号分隔、去重、去空；
 * - 统计与字典（储位计数、区段、自然序）→ [split] 逐段处理，不把整串当成一个储位；
 * - 检索仍按整串子串匹配，`B13 6-4` 可直接搜到。
 */
object Locations {

    /**
     * 分隔符：半角/全角逗号、半角/全角分号、顿号、换行。
     * 刻意**不把空格当分隔符**——储位本身含空格（`A01L 2-1`）。
     */
    private val SEPARATORS = Regex("[,，;；、\\n\\r]+")

    /** 拆成储位列表：逐段 trim、丢空段，保持原始顺序（不去重）。 */
    fun split(raw: String): List<String> =
        raw.split(SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }

    /** 归一化为 `A01L 2-1,B13 6-4`：半角逗号连接、去重、去空。 */
    fun normalize(raw: String): String = split(raw).distinct().joinToString(",")

    /** 首个储位（自然序排序、区段判定用）。 */
    fun firstOf(raw: String): String = split(raw).firstOrNull().orEmpty()

    fun count(raw: String): Int = split(raw).size

    /** 追加一个储位（已包含则不重复），供下拉选择连续选多个。 */
    fun append(current: String, added: String): String = normalize("$current,$added")

    /** 移除一个储位（下拉再次点击取消选中）。 */
    fun remove(current: String, target: String): String =
        split(current).filter { it != target.trim() }.joinToString(",")
}
