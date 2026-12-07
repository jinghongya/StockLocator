package com.cw.stocklocator.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 物料主表。
 *
 * - [code] 强制唯一且非空（业务层校验 + 唯一索引兜底）。
 * - [source] 0 = Excel 正式数据，1 = 仓管自建。
 * - [stock] 保留原始展示串（如「450 个」）；[stockQty] / [unit] 为结构化解析结果，
 *   用于「库存 0 变红」判断与排序。
 */
@Entity(
    tableName = "materials",
    indices = [
        Index(value = ["code"], unique = true),
        Index(value = ["name"]),
        Index(value = ["location"]),
        Index(value = ["remark"]),
        Index(value = ["source"])
    ]
)
data class MaterialEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val code: String,
    val name: String,
    val spec: String = "",
    val location: String = "",
    val stock: String = "",
    val stockQty: Double? = null,
    val unit: String = "",
    val remark: String = "",
    /** 0 = Excel 导入，1 = 自建 */
    val source: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isSelfBuilt: Boolean get() = source == 1
}
