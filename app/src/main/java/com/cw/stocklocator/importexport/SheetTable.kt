package com.cw.stocklocator.importexport

/** 表格数据的内存表示（xlsx / csv 共用）。 */
data class SheetTable(
    val rows: List<List<String>>,
    val sheetName: String = ""
) {
    val rowCount: Int get() = rows.size

    /** 首个「非空格子 ≥ 2」的行视为表头行。 */
    fun headerRowIndex(): Int = rows.indexOfFirst { row -> row.count { it.isNotBlank() } >= 2 }

    fun columnCount(): Int = rows.maxOfOrNull { it.size } ?: 0

    fun cell(row: Int, col: Int): String =
        rows.getOrNull(row)?.getOrNull(col)?.trim().orEmpty()

    companion object {
        val EMPTY = SheetTable(emptyList())
    }
}
