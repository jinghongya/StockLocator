package com.cw.stocklocator.importexport

/**
 * 表头智能映射（PRD M4）：同义词命中 → 自动映射；不达标时由 UI 弹手动映射确认框。
 */
enum class ColumnField(val label: String, val aliases: List<String>) {
    CODE(
        "编码", listOf(
            "编码", "物料编码", "物料编号", "料号", "料件编码", "存货编码", "产品编码",
            "零件号", "图号", "code", "itemcode", "materialcode", "partno", "pn"
        )
    ),
    NAME(
        "名称", listOf(
            "名称", "品名", "物料名称", "物料", "产品名称", "名称描述", "desc", "name",
            "itemname", "materialname"
        )
    ),
    SPEC(
        "规格", listOf(
            "规格", "型号", "规格型号", "型号规格", "规格/型号", "描述", "spec", "model",
            "specification"
        )
    ),
    LOCATION(
        "储位", listOf(
            "新储位", "储位", "库位", "货位", "仓位", "存放位置", "存储位置", "储位号", "库位号",
            "location", "bin", "position", "slot"
        )
    ),
    STOCK(
        "库存", listOf(
            "库存", "数量", "库存数量", "结存", "现存量", "库存数", "可用库存", "qty",
            "quantity", "stock", "onhand"
        )
    ),
    REMARK(
        "备注", listOf(
            "备注", "说明", "备注说明", "注释", "remark", "remarks", "note", "memo", "comment"
        )
    );

    companion object {
        /** 仅「编码」是导入的硬性前提：名称允许为空，储位/规格等都可缺列。 */
        val required: List<ColumnField> = listOf(CODE)
    }
}

object HeaderMapper {

    /** 归一化：去空格、括号内容、冒号、星号，转小写。 */
    internal fun normalize(header: String): String = header
        .replace(Regex("[（(].*?[）)]"), "")
        .replace(Regex("[\\s:：*＊]"), "")
        .lowercase()

    fun detect(headers: List<String>): Map<ColumnField, Int> {
        val result = LinkedHashMap<ColumnField, Int>()
        val used = HashSet<Int>()

        // 一轮：精确命中。别名按列表顺序即优先级，靠前的别名先赢
        // （例如表里同时有「新储位」「旧储位」时，储位必须取「新储位」）。
        ColumnField.entries.forEach { field ->
            val idx = field.aliases.asSequence()
                .mapNotNull { alias ->
                    headers.indices.firstOrNull { i -> i !in used && normalize(headers[i]) == alias }
                }
                .firstOrNull()
            if (idx != null) {
                result[field] = idx
                used.add(idx)
            }
        }
        // 二轮：包含命中，同样按别名优先级（长别名在列表中靠前时先命中）
        ColumnField.entries.filter { it !in result }.forEach { field ->
            val idx = field.aliases.asSequence()
                .filter { it.length > 1 }
                .mapNotNull { alias ->
                    headers.indices.firstOrNull { i ->
                        i !in used && headers[i].isNotBlank() && normalize(headers[i]).contains(alias)
                    }
                }
                .firstOrNull()
            if (idx != null) {
                result[field] = idx
                used.add(idx)
            }
        }
        return result
    }

    fun missingRequired(mapping: Map<ColumnField, Int>): List<ColumnField> =
        ColumnField.required.filter { it !in mapping }

    fun describe(mapping: Map<ColumnField, Int>, headers: List<String>): String =
        ColumnField.entries.mapNotNull { field ->
            val idx = mapping[field] ?: return@mapNotNull null
            "${field.label} ← ${headers.getOrNull(idx).orEmpty()}"
        }.joinToString("、")
}
