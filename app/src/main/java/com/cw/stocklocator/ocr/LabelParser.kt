package com.cw.stocklocator.ocr

/**
 * 识标结果：四字段 + 原始词块（供表单顶部点选纠错）。
 */
data class LabelResult(
    val code: String = "",
    val name: String = "",
    val spec: String = "",
    val location: String = "",
    val unit: String = "",
    val rawBlocks: List<String> = emptyList(),
    val source: Source = Source.MLKIT,
    val note: String = ""
) {
    enum class Source { MLKIT, GEMINI }

    val isEmpty: Boolean
        get() = code.isBlank() && name.isBlank() && spec.isBlank() && location.isBlank()
}

/**
 * 标签文字 → 结构化字段的前缀规则引擎（PRD M3：离线兜底的核心）。
 *
 * 规则：`料号/编码/Code/P/N :` → 编码，`品名/名称/Name` → 名称，
 * `规格/型号/Spec` → 规格，`储位/库位/货架` → 储位。无标签的孤立行按「像编码 / 像储位」的启发式兜底。
 */
object LabelParser {

    private val CODE_LABELS = listOf("料号", "物料编码", "物料编号", "编码", "料件号", "零件号", "code", "p/n", "pn", "item no", "itemno", "part no")
    private val NAME_LABELS = listOf("品名", "名称", "物料名称", "产品名称", "name", "description")
    private val SPEC_LABELS = listOf("规格", "型号", "规格型号", "spec", "model", "size")
    private val LOC_LABELS = listOf("储位", "库位", "货位", "仓位", "存放位置", "上架位", "location", "bin")

    private val SEPARATORS = charArrayOf(':', '：', '=', ' ', '\u3000', '-', '—')
    private val LOCATION_PATTERN = Regex("^[A-Za-z]{1,4}[-_]?\\d{1,4}([-_/]\\d{1,4}){0,2}$")
    private val UNIT_PATTERN = Regex("(\\d+(?:\\.\\d+)?)\\s*(个|只|件|包|盒|箱|卷|片|套|台|pcs|PCS)")

    fun parse(lines: List<String>): LabelResult {
        var code = ""
        var name = ""
        var spec = ""
        var location = ""
        var unit = ""
        val blocks = ArrayList<String>(lines.size)

        for (rawLine in lines) {
            val line = rawLine.trim().replace(Regex("\\s+"), " ")
            if (line.isEmpty()) continue
            blocks.add(line)

            UNIT_PATTERN.find(line)?.let { if (unit.isEmpty()) unit = it.value.trim() }

            val (label, value) = splitLabel(line)
            val valueClean = value.trim().trim(*SEPARATORS).trim()
            when {
                label == null -> {
                    // 无标签行：启发式归类
                    when {
                        location.isEmpty() && LOCATION_PATTERN.matches(line) -> location = line
                        code.isEmpty() && looksLikeCode(line) -> code = line
                        name.isEmpty() && line.length in 2..24 && line.any { it in '\u4e00'..'\u9fa5' } -> name = line
                        spec.isEmpty() && line.length > 1 -> spec = line
                    }
                }
                valueClean.isEmpty() -> Unit
                label in CODE_LABELS && code.isEmpty() -> code = valueClean
                label in NAME_LABELS && name.isEmpty() -> name = valueClean
                label in SPEC_LABELS && spec.isEmpty() -> spec = valueClean
                label in LOC_LABELS && location.isEmpty() -> location = valueClean
            }
        }
        return LabelResult(
            code = code,
            name = name,
            spec = spec,
            location = location,
            unit = unit,
            rawBlocks = blocks,
            source = LabelResult.Source.MLKIT
        )
    }

    /** 拆分「标签: 值」，标签与值之间允许空格或竖线。 */
    internal fun splitLabel(line: String): Pair<String?, String> {
        val idx = line.indexOfFirst { it in SEPARATORS }
        if (idx <= 0) return null to line
        val head = line.substring(0, idx).trim().lowercase().replace(" ", "")
        val tail = line.substring(idx + 1)
        val hit = (CODE_LABELS + NAME_LABELS + SPEC_LABELS + LOC_LABELS)
            .any { alias -> head == alias.replace(" ", "") || head.endsWith(alias.replace(" ", "")) }
        return if (hit) head to tail else null to line
    }

    private fun looksLikeCode(s: String): Boolean {
        if (s.length < 4 || s.length > 32) return false
        if (s.contains(' ')) return false
        val hasDigit = s.any { it.isDigit() }
        val hasUpper = s.any { it.isUpperCase() } || s.any { it in '\u4e00'..'\u9fa5' }
        return hasDigit && hasUpper
    }
}
