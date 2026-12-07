package com.cw.stocklocator.data.search

import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.util.NaturalOrder
import com.cw.stocklocator.util.Locations

/**
 * 纯内存检索引擎（PRD M1：不用 SQL LIKE）。
 *
 * 数据在导入/新增后一次性装载，字段预先小写化缓存；
 * 每次查询只做「空格分词 + 5 字段（编码/名称/规格/储位/备注）子串匹配 + 多关键词 AND」，再按相关度排序。
 */
class SearchIndex(items: List<MaterialEntity> = emptyList()) {

    private class Row(
        val m: MaterialEntity,
        val code: String,
        val name: String,
        val spec: String,
        val remark: String,
        val location: String,
        val sortKey: String
    )

    private var rows: List<Row> = build(items)

    @Volatile
    var size: Int = items.size
        private set

    private fun build(items: List<MaterialEntity>): List<Row> = items.map { m ->
        Row(
            m = m,
            code = m.code.lowercase(),
            name = m.name.lowercase(),
            spec = m.spec.lowercase(),
            remark = m.remark.lowercase(),
            location = m.location.lowercase(),
            sortKey = NaturalOrder.sortKeyOf(Locations.firstOf(m.location)),
        )
    }

    fun update(items: List<MaterialEntity>) {
        rows = build(items)
        size = items.size
    }

    fun all(): List<MaterialEntity> = rows.map { it.m }

    /** 空查询返回自然序全量；否则返回相关度排序后的命中集合。 */
    fun search(query: String): List<MaterialEntity> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) {
            return rows.sortedWith(
                compareBy({ it.sortKey }, { it.code })
            ).map { it.m }
        }
        val trimmed = query.trim().lowercase()
        val hits = ArrayList<Pair<Row, Int>>(64)
        for (row in rows) {
            var rank = 0
            var ok = true
            for (token in tokens) {
                val inCode = row.code.contains(token)
                val inName = row.name.contains(token)
                val inSpec = row.spec.contains(token)
                val inRemark = row.remark.contains(token)
                val inLoc = row.location.contains(token)
                if (!(inCode || inName || inSpec || inRemark || inLoc)) {
                    ok = false
                    break
                }
            }
            if (!ok) continue
            // 相关度：编码全等 > 编码前缀 > 名称前缀 > 其他
            rank = when {
                row.code == trimmed -> 0
                row.code.startsWith(trimmed) -> 1
                row.name.startsWith(trimmed) -> 2
                else -> 3
            }
            hits.add(row to rank)
        }
        hits.sortWith(
            compareBy<Pair<Row, Int>> { it.second }
                .thenBy { it.first.sortKey }
                .thenBy { it.first.code }
        )
        return hits.map { it.first.m }
    }

    companion object {
        fun tokenize(query: String): List<String> =
            query.trim()
                .split(' ', '\u3000', '\t', '\n')
                .filter { it.isNotEmpty() }
                .map { it.lowercase() }
    }
}
