package com.cw.stocklocator.importexport

import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.data.repo.ImportClearMode
import com.cw.stocklocator.util.StockParser
import com.cw.stocklocator.util.Locations

data class ImportSummary(
    val totalRows: Int = 0,
    val inserted: Int = 0,
    val upgraded: Int = 0,
    val skippedEmptyCode: Int = 0,
    val duplicatesInFile: Int = 0,
    val clearedMode: ImportClearMode = ImportClearMode.KEEP_SELF_BUILT,
    val elapsedMs: Long = 0L,
    val headerRow: Int = 0
)

data class ImportPlan(
    val toInsert: List<MaterialEntity>,
    val toUpgrade: List<MaterialEntity>,
    val summary: ImportSummary
)

/**
 * 导入规划（纯逻辑，可 JVM 单测）。
 *
 * 模式 A（保留自建）：Excel 里同编码的自建物料被升级为正式数据（source 0，去掉 [自建] 角标）。
 * 模式 B（全量清空）：原有数据全部清空后重灌。
 */
object ImportPlanner {

    fun plan(
        table: SheetTable,
        mapping: Map<ColumnField, Int>,
        existing: List<MaterialEntity>,
        clearMode: ImportClearMode
    ): ImportPlan {
        val headerRow = table.headerRowIndex().coerceAtLeast(0)
        val selfBuiltByCode: Map<String, MaterialEntity> = existing
            .filter { it.source == 1 }
            .associateBy { it.code }
        val existingCodes: Set<String> = existing.map { it.code }.toSet()

        val inserts = ArrayList<MaterialEntity>(table.rowCount)
        val upgrades = ArrayList<MaterialEntity>(16)
        val seen = HashSet<String>(table.rowCount)
        var skipped = 0
        var duplicates = 0

        for (r in (headerRow + 1) until table.rowCount) {
            val row = table.rows[r]
            if (row.all { it.isBlank() }) continue
            val code = cell(row, mapping, ColumnField.CODE)
            if (code.isEmpty()) {
                skipped++
                continue
            }
            if (!seen.add(code)) {
                duplicates++
                continue
            }
            val name = cell(row, mapping, ColumnField.NAME)
            val spec = cell(row, mapping, ColumnField.SPEC)
            val location = cleanLocation(cell(row, mapping, ColumnField.LOCATION))
            val stockRaw = cell(row, mapping, ColumnField.STOCK)
            val remark = cell(row, mapping, ColumnField.REMARK)
            val parsed = StockParser.parse(stockRaw)

            val selfBuilt = if (clearMode == ImportClearMode.KEEP_SELF_BUILT) selfBuiltByCode[code] else null
            if (selfBuilt != null) {
                upgrades.add(
                    MaterialEntity(
                        id = selfBuilt.id,
                        code = code,
                        name = name,
                        spec = spec,
                        location = location.ifEmpty { selfBuilt.location },
                        stock = stockRaw,
                        stockQty = parsed.qty,
                        unit = parsed.unit,
                        remark = remark,
                        source = 0,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            } else {
                inserts.add(
                    MaterialEntity(
                        code = code,
                        name = name,
                        spec = spec,
                        location = location,
                        stock = stockRaw,
                        stockQty = parsed.qty,
                        unit = parsed.unit,
                        remark = remark,
                        source = 0
                    )
                )
            }
        }

        // 同编码已存在于正式数据时，模式 A 下删除旧正式数据即可（applyImport 会先清 source=0）
        @Suppress("UNUSED_VARIABLE")
        val ignoredExisting = existingCodes

        return ImportPlan(
            toInsert = inserts,
            toUpgrade = upgrades,
            summary = ImportSummary(
                totalRows = (table.rowCount - headerRow - 1).coerceAtLeast(0),
                inserted = inserts.size,
                upgraded = upgrades.size,
                skippedEmptyCode = skipped,
                duplicatesInFile = duplicates,
                clearedMode = clearMode,
                headerRow = headerRow
            )
        )
    }


    private fun cell(row: List<String>, mapping: Map<ColumnField, Int>, field: ColumnField): String {
        val idx = mapping[field] ?: return ""
        return row.getOrNull(idx)?.trim().orEmpty()
    }

    /**
     * 储位清洗：一格可能填了多个储位（`A01L 2-1,B13 6-4`），先按 [Locations.split] 逐段清洗
     * 再归一为半角逗号分隔。真实表里「无储位」常被填成数字 0 / 0.0 或占位符，
     * 这些段落不能当成储位展示，逐段丢弃。
     */
    private fun cleanLocation(raw: String): String =
        Locations.split(raw).filter { it.lowercase() !in BLANK_LOCATIONS }.joinToString(",")

    private val BLANK_LOCATIONS =
        setOf("0", "0.0", "0.00", "0.000", "-", "--", "—", "/", "无", "空", "n/a", "na")
}
