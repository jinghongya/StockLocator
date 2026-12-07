package com.cw.stocklocator.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cw.stocklocator.StockApp
import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.data.prefs.AppSettings
import com.cw.stocklocator.data.prefs.OcrMode
import com.cw.stocklocator.data.repo.ConflictMode
import com.cw.stocklocator.data.repo.ImportClearMode
import com.cw.stocklocator.data.repo.RepoState
import com.cw.stocklocator.data.repo.SaveResult
import com.cw.stocklocator.importexport.ColumnField
import com.cw.stocklocator.importexport.CsvReader
import com.cw.stocklocator.importexport.HeaderMapper
import com.cw.stocklocator.importexport.ImportPlanner
import com.cw.stocklocator.importexport.ImportSummary
import com.cw.stocklocator.importexport.SheetTable
import com.cw.stocklocator.importexport.XlsxReader
import com.cw.stocklocator.importexport.XlsxWriter
import com.cw.stocklocator.ocr.ImagePreprocessor
import com.cw.stocklocator.ocr.LabelResult
import com.cw.stocklocator.ocr.OcrCoordinator
import com.cw.stocklocator.util.StockParser
import com.cw.stocklocator.util.LocationOption
import com.cw.stocklocator.util.Locations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 编辑表单载体（新增 / 编辑共用）。 */
data class MaterialForm(
    val code: String = "",
    val name: String = "",
    val spec: String = "",
    val location: String = "",
    val stock: String = "",
    val remark: String = ""
) {
    fun toEntity(base: MaterialEntity?): MaterialEntity {
        val parsed = StockParser.parse(stock)
        return MaterialEntity(
            id = base?.id ?: 0L,
            code = code.trim(),
            name = name.trim(),
            spec = spec.trim(),
            location = Locations.normalize(location),
            stock = stock.trim(),
            stockQty = parsed.qty,
            unit = parsed.unit,
            remark = remark.trim(),
            source = base?.source ?: 1,
            updatedAt = System.currentTimeMillis()
        )
    }
}

enum class ImportStage { IDLE, READY, RUNNING, DONE }

data class ImportUiState(
    val stage: ImportStage = ImportStage.IDLE,
    val fileName: String = "",
    val table: SheetTable? = null,
    val headers: List<String> = emptyList(),
    val mapping: Map<ColumnField, Int> = emptyMap(),
    val manualMapping: Boolean = false,
    val clearMode: ImportClearMode = ImportClearMode.KEEP_SELF_BUILT,
    val summary: ImportSummary? = null,
    val error: String? = null
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val container = app as StockApp
    private val repo = container.repository
    private val settingsStore = container.settings
    private val ocr = OcrCoordinator()

    val repoState: StateFlow<RepoState> = repo.state

    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    // ---------------------------------------------------------------- 检索状态

    var query by mutableStateOf("")
        private set

    var results by mutableStateOf<List<MaterialEntity>>(emptyList())
        private set

    var searching by mutableStateOf(false)
        private set

    private var searchJob: Job? = null

    fun onQueryChange(q: String) {
        query = q
        searching = true
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(150) // 防抖 150ms
            val hits = withContext(Dispatchers.Default) { repo.search(q) }
            results = hits
            searching = false
        }
    }

    fun refreshResults() {
        viewModelScope.launch {
            val hits = withContext(Dispatchers.Default) { repo.search(query) }
            results = hits
            searching = false
        }
    }

    // ---------------------------------------------------------------- 初始化

    var ready by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            val stored = settingsStore.dataUpdatedAt
            repo.loadAll()
            repo.setUpdatedAt(0L)
            ready = true
            results = withContext(Dispatchers.Default) { repo.search("") }
            stored.collect { ts -> if (ts > 0) repo.setUpdatedAt(ts) }
        }
    }

    // ---------------------------------------------------------------- 新增 / 编辑

    var editOpen by mutableStateOf(false)
        private set
    var editBase by mutableStateOf<MaterialEntity?>(null)
        private set
    var editForm by mutableStateOf(MaterialForm())
        private set
    var editPrefill by mutableStateOf<LabelResult?>(null)
        private set

    fun openNew(prefillQuery: String = "") {
        editBase = null
        editForm = MaterialForm(code = prefillQuery)
        editPrefill = null
        editOpen = true
    }

    fun openEdit(material: MaterialEntity) {
        editBase = material
        editForm = MaterialForm(
            code = material.code,
            name = material.name,
            spec = material.spec,
            location = material.location,
            stock = material.stock,
            remark = material.remark
        )
        editPrefill = null
        editOpen = true
    }

    fun updateForm(form: MaterialForm) {
        editForm = form
    }

    fun closeEdit() {
        editOpen = false
        editBase = null
        editPrefill = null
    }

    // 同编码冲突弹窗
    var conflictCode by mutableStateOf<String?>(null)
        private set
    var conflictMessage by mutableStateOf("")
        private set

    var toast by mutableStateOf<String?>(null)
        private set

    fun showToast(msg: String) {
        toast = msg
    }

    fun clearToast() {
        toast = null
    }

    fun submitForm(mode: ConflictMode = ConflictMode.NEW_ONLY) {
        val base = editBase
        val form = editForm
        if (form.code.isBlank()) {
            toast = "编码不能为空"
            return
        }
        viewModelScope.launch {
            val result: SaveResult = repo.save(form.toEntity(base), mode, base?.id)
            when {
                result.ok -> {
                    form.location.takeIf { it.isNotBlank() }?.let { repo.depositLocation(it) }
                    conflictCode = null
                    closeEdit()
                    refreshResults()
                    // 与长按复制的「已复制编码 X」保持同一句式：动作 + 对象 + 值
                    toast = if (base == null) "已新增编码 ${form.code}" else "已保存编码 ${form.code}"
                }
                result.conflictCode != null -> {
                    conflictCode = result.conflictCode
                    conflictMessage = "编码 ${result.conflictCode} 已存在，请选择处理方式"
                }
                else -> toast = result.message
            }
        }
    }

    fun dismissConflict() {
        conflictCode = null
    }

    fun delete(material: MaterialEntity) {
        viewModelScope.launch {
            repo.deleteById(material.id)
            refreshResults()
            toast = "已删除：${material.code}"
        }
    }

    // ---------------------------------------------------------------- 储位字典

    fun locationSuggestions(): List<LocationOption> =
        repoState.value.locations.map { LocationOption(it.locationCode, it.zone, it.itemCount) }

    // ---------------------------------------------------------------- 识标

    var cameraOpen by mutableStateOf(false)
        private set
    var recognizing by mutableStateOf(false)
        private set
    /** 识标结果预览：先在本页核对，点「确认回填」才进表单。 */
    var ocrPreview by mutableStateOf<MaterialForm?>(null)
        private set
    var ocrFilledFields by mutableStateOf(0)
        private set

    fun confirmOcrPreview() {
        if (ocrPreview == null) return
        ocrPreview = null
        cameraOpen = false
        editOpen = true
    }

    fun discardOcrPreview() {
        ocrPreview = null
        ocrFilledFields = 0
    }

    /**
     * 识标预览里选储位（子弹窗选中 / 手动输入）。
     *
     * [persist] 为 true 时把手写储位沉淀进储位字典，下次筛选即可见到。
     */
    fun pickOcrLocation(location: String, persist: Boolean = false) {
        val cur = ocrPreview ?: return
        val trimmed = Locations.normalize(location)
        ocrPreview = cur.copy(location = trimmed)
        if (persist && trimmed.isNotEmpty()) {
            viewModelScope.launch { repo.depositLocation(trimmed) }
        }
    }

    fun openCamera() {
        cameraOpen = true
    }

    fun closeCamera() {
        cameraOpen = false
        ocrPreview = null
        ocrFilledFields = 0
    }

    /** CameraX 拍完 → 压缩 → 识别 → 预填表单。 */
    fun recognizeCapture(bytes: ByteArray, rotationDegrees: Int) {
        viewModelScope.launch {
            recognizing = true
            val bitmap: Bitmap? = withContext(Dispatchers.Default) {
                ImagePreprocessor.decodeAndOrient(bytes, rotationDegrees)
                    ?.let { ImagePreprocessor.scaleToMaxSide(it) }
            }
            if (bitmap == null) {
                recognizing = false
                toast = "图片解析失败，请重拍"
                return@launch
            }
            val outcome = runCatching { ocr.recognize(bitmap, settings.value) }
            recognizing = false
            val result = outcome.getOrNull()
            if (result == null) {
                toast = "识别失败，请手工填写"
                cameraOpen = false
                openNew()
                return@launch
            }
            val label = result.result
            editBase = null
            editPrefill = label
            val form = MaterialForm(
                code = label.code,
                name = label.name,
                spec = label.spec,
                location = label.location,
                stock = label.unit
            )
            editForm = form
            // 留在识标页预览，用户点「确认回填」再进表单
            ocrPreview = form
            ocrFilledFields = listOf(label.code, label.name, label.spec, label.location, label.unit)
                .count { it.isNotBlank() }
            if (result.degraded) {
                toast = "网络不佳，已自动切换本地识别"
            } else if (label.isEmpty) {
                toast = "未识别到有效字段，请手工补充"
            }
        }
    }

    fun testGemini(key: String, baseUrl: String) {
        viewModelScope.launch {
            val r = ocr.testGemini(key, baseUrl)
            toast = r.getOrElse { "连接失败：${it.message}" }
        }
    }

    // ---------------------------------------------------------------- 设置

    fun setOcrMode(mode: OcrMode) = viewModelScope.launch { settingsStore.setOcrMode(mode) }
    fun setGeminiKey(key: String) = viewModelScope.launch { settingsStore.setGeminiKey(key) }
    fun setGeminiBaseUrl(url: String) = viewModelScope.launch { settingsStore.setGeminiBaseUrl(url) }
    fun setAutoFocusKeyboard(enabled: Boolean) =
        viewModelScope.launch { settingsStore.setAutoFocusKeyboard(enabled) }

    fun setHaptics(enabled: Boolean) = viewModelScope.launch { settingsStore.setHaptics(enabled) }

    // ---------------------------------------------------------------- 导入

    var importState by mutableStateOf(ImportUiState())
        private set

    /** SAF / 微信「用其他应用打开」统一入口：把 Uri 落到缓存再解析。 */
    fun openImportUri(uri: Uri) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { copyUriToCache(getApplication(), uri) }
            if (file == null) {
                importState = ImportUiState(error = "无法读取该文件")
                return@launch
            }
            openImportFile(file)
        }
    }

    fun openImportFile(file: File) {
        viewModelScope.launch {
            importState = ImportUiState(stage = ImportStage.READY, fileName = file.name)
            val table = withContext(Dispatchers.IO) { runCatching { readTable(file) }.getOrNull() }
            if (table == null || table.rowCount == 0) {
                importState = ImportUiState(error = "文件为空或格式不受支持（仅支持 .xlsx / .csv）")
                return@launch
            }
            val headerIdx = table.headerRowIndex()
            if (headerIdx < 0) {
                importState = importState.copy(error = "未找到表头行")
                return@launch
            }
            val headers = table.rows[headerIdx]
            val mapping = HeaderMapper.detect(headers)
            importState = importState.copy(
                table = table,
                headers = headers,
                mapping = mapping,
                manualMapping = HeaderMapper.missingRequired(mapping).isNotEmpty()
            )
        }
    }

    fun setMapping(field: ColumnField, columnIndex: Int) {
        val m = importState.mapping.toMutableMap()
        if (columnIndex < 0) m.remove(field) else {
            m.entries.removeAll { it.value == columnIndex }
            m[field] = columnIndex
        }
        importState = importState.copy(
            mapping = m,
            manualMapping = HeaderMapper.missingRequired(m).isNotEmpty()
        )
    }

    fun setClearMode(mode: ImportClearMode) {
        importState = importState.copy(clearMode = mode)
    }

    fun runImport() {
        val state = importState
        val table = state.table ?: return
        if (HeaderMapper.missingRequired(state.mapping).isNotEmpty()) {
            importState = state.copy(error = "请先完成列映射（仅「编码」为必填）")
            return
        }
        viewModelScope.launch {
            importState = state.copy(stage = ImportStage.RUNNING, error = null)
            val started = System.currentTimeMillis()
            val existing = repo.snapshot()
            val plan = withContext(Dispatchers.Default) {
                ImportPlanner.plan(table, state.mapping, existing, state.clearMode)
            }
            repo.applyImport(plan.toInsert, plan.toUpgrade, state.clearMode)
                    val now = System.currentTimeMillis()
            settingsStore.setDataUpdatedAt(now)
            repo.setUpdatedAt(now)
            refreshResults()
            importState = importState.copy(
                stage = ImportStage.DONE,
                summary = plan.summary.copy(elapsedMs = System.currentTimeMillis() - started)
            )
        }
    }

    fun closeImport() {
        importState = ImportUiState()
    }

    // ---------------------------------------------------------------- 导出

    fun exportSelfBuilt(onReady: (File) -> Unit) {
        viewModelScope.launch {
            val rows = withContext(Dispatchers.Default) { buildExportRows(repo.snapshot()) }
            val dir = File(getApplication<Application>().cacheDir, "export").apply { mkdirs() }
            val file = File(dir, "仓位速查_自建物料_${System.currentTimeMillis()}.xlsx")
            withContext(Dispatchers.IO) {
                XlsxWriter.write(file, "自建物料", rows, listOf(14.0, 30.0, 20.0, 14.0, 10.0, 26.0, 18.0))
            }
            onReady(file)
        }
    }

    /** 导出全部物料（导入 + 自建）：设置页「导出全部物料」，行序与首页列表一致。 */
    fun exportAll(onReady: (File) -> Unit) {
        viewModelScope.launch {
            val rows = withContext(Dispatchers.Default) { buildAllExportRows(repo.snapshot()) }
            val dir = File(getApplication<Application>().cacheDir, "export").apply { mkdirs() }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.CHINA)
                .format(java.util.Date())
            val file = File(dir, "仓位速查_全部物料_${stamp}_${(rows.size - 1)}条.xlsx")
            withContext(Dispatchers.IO) {
                XlsxWriter.write(file, "全部物料", rows, listOf(14.0, 30.0, 20.0, 14.0, 10.0, 26.0, 8.0, 18.0))
            }
            onReady(file)
        }
    }

    // ---------------------------------------------------------------- 内部工具

    private fun readTable(file: File): SheetTable {
        val name = file.name.lowercase()
        return when {
            name.endsWith(".csv") || name.endsWith(".txt") -> CsvReader.read(file)
            name.endsWith(".xlsx") || name.endsWith(".xlsm") -> XlsxReader.read(file)
            name.endsWith(".xls") -> error("暂不支持 .xls，请另存为 .xlsx")
            else -> {
                // 未知扩展名：先按 zip 魔数判断，再退回 CSV
                val head = file.inputStream().use { it.readNBytes(2) }
                if (head.size == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
                    XlsxReader.read(file)
                } else {
                    CsvReader.read(file)
                }
            }
        }
    }

    private fun buildExportRows(materials: List<MaterialEntity>): List<List<String>> {
        val header = listOf("编码", "名称", "规格", "储位", "库存", "备注", "更新时间")
        val body = materials.filter { it.source == 1 }.map { m ->
            listOf(
                m.code,
                m.name,
                m.spec,
                m.location,
                m.stock,
                m.remark,
                formatDateTime(m.updatedAt)
            )
        }
        return listOf(header) + body
    }

    /** 全量导出：导入 + 自建都在内，多一列「来源」区分；列宽与表头冻结由 XlsxWriter 负责。 */
    private fun buildAllExportRows(materials: List<MaterialEntity>): List<List<String>> {
        val header = listOf("编码", "名称", "规格", "储位", "库存", "备注", "来源", "更新时间")
        val body = materials.map { m ->
            listOf(
                m.code,
                m.name,
                m.spec,
                m.location,
                m.stock,
                m.remark,
                if (m.isSelfBuilt) "自建" else "导入",
                formatDateTime(m.updatedAt)
            )
        }
        return listOf(header) + body
    }

    private fun formatDateTime(ts: Long): String = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
        .format(java.util.Date(ts))

    private fun copyUriToCache(context: Context, uri: Uri): File? = try {
        run {
        val resolver = context.contentResolver
        val displayName = resolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        } ?: "import_${System.currentTimeMillis()}.xlsx"

        val dir = File(context.cacheDir, "import").apply { mkdirs() }
        val target = File(dir, displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
            resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            } ?: return@run null
            target
        }
    } catch (t: Throwable) {
        null
    }

    override fun onCleared() {
        super.onCleared()
        ocr.close()
    }
}
