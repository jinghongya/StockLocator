package com.cw.stocklocator.util

/**
 * 储位子弹窗的候选模型。
 *
 * [zone] 直接取库里持久化的 `LocationEntity.zone`（与识标页同一口径），
 * 不再由 UI 现场从字符串前缀猜区段，避免两处口径不一致导致候选漏出区段胶囊。
 */
data class LocationOption(
    val code: String,
    val zone: String,
    val itemCount: Int = 0
)

/**
 * 储位子弹窗的区段派生与过滤。
 *
 * 刻意抽成纯函数：此前区段胶囊与候选列表写在 Composable 里，`zones.take(6)`、
 * `filtered.take(40)` 这类条数硬上限把真实数据截掉了（真机库 A 开头储位 784 个，
 * 只显示前 40 个且滚不到后面的），且 Compose 里无法用 JVM 单测钉住。
 * 这里的契约是：**不设任何条数上限**，过滤结果必须完整。
 */
object LocationFilter {

    /** 不做区段筛选时的胶囊文案。 */
    const val ALL = "全部"

    /** 中文开头/纯数字等无法归入字母区段的储位统一归到这里。 */
    const val OTHER_ZONE = "其他区"

    /**
     * 候所属区段。优先用持久化 zone；历史数据 zone 为空时回退 [NaturalOrder.zoneOf] 现算，
     * 避免整条记录从所有区段胶囊里消失。
     */
    fun zoneOf(option: LocationOption): String =
        option.zone.ifBlank { NaturalOrder.zoneOf(option.code) }.ifBlank { OTHER_ZONE }

    /**
     * 区段胶囊：`全部` + 全部区段，**不截断**。
     * 字母区段按字典序在前，`其他区` 因码位靠后自然排在末尾。
     */
    fun zones(options: List<LocationOption>): List<String> =
        listOf(ALL) + options.map { zoneOf(it) }.distinct().sorted()

    /** 按区段过滤；[ALL] 返回全量。**不截断条数**。 */
    fun filter(options: List<LocationOption>, zone: String): List<LocationOption> =
        if (zone == ALL) options else options.filter { zoneOf(it) == zone }
}
