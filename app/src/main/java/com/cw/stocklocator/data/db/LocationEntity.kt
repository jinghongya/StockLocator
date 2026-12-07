package com.cw.stocklocator.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 标准储位字典：由 Excel 导入数据自动提取，并与自建储位合并沉淀。
 *
 * - [zone] 区段（A区/B区…），用于下拉顶部胶囊筛选。
 * - [sortKey] 自然序键（段内数字补零），保证 A2 排在 A10 之前。
 * - [itemCount] 该储位下已有物料数。
 */
@Entity(
    tableName = "locations",
    indices = [Index(value = ["zone"]), Index(value = ["sortKey"])]
)
data class LocationEntity(
    @PrimaryKey val locationCode: String,
    val zone: String,
    val sortKey: String,
    val itemCount: Int = 0
)
