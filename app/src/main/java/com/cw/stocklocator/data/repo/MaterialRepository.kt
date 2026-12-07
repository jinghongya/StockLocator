package com.cw.stocklocator.data.repo

import android.content.Context
import com.cw.stocklocator.data.db.AppDatabase
import com.cw.stocklocator.data.db.LocationEntity
import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.data.search.SearchIndex
import com.cw.stocklocator.util.NaturalOrder
import com.cw.stocklocator.util.Locations
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RepoState(
    val materials: List<MaterialEntity> = emptyList(),
    val locations: List<LocationEntity> = emptyList(),
    val updatedAt: Long = 0L,
    val loaded: Boolean = false
)

/** 保存冲突处理策略 */
enum class ConflictMode { NEW_ONLY, OVERWRITE, MERGE }

data class SaveResult(val ok: Boolean, val message: String = "", val conflictCode: String? = null)

class MaterialRepository(context: Context) {

    private val db = AppDatabase.get(context)
    private val materialDao = db.materialDao()
    private val locationDao = db.locationDao()

    private val _state = MutableStateFlow(RepoState())
    val state: StateFlow<RepoState> = _state.asStateFlow()

    private var index = SearchIndex()
    private val mutex = Mutex()

    suspend fun loadAll() = mutex.withLock {
        val materials = materialDao.getAll()
        val locations = locationDao.getAll()
        index.update(materials)
        _state.value = RepoState(
            materials = materials,
            locations = locations,
            updatedAt = _state.value.updatedAt,
            loaded = true
        )
    }

    /** 数据更新时间（顶栏「11/30 14:20 更新」）。 */
    fun setUpdatedAt(ts: Long) {
        _state.value = _state.value.copy(updatedAt = ts)
    }

    fun search(query: String): List<MaterialEntity> = index.search(query)

    fun snapshot(): List<MaterialEntity> = index.all()

    suspend fun findByCode(code: String): MaterialEntity? = materialDao.findByCode(code.trim())

    /**
     * 新增/编辑保存。[ConflictMode.NEW_ONLY] 用于「新增」（冲突时返回 conflictCode 让 UI 弹选择框）。
     */
    suspend fun save(
        material: MaterialEntity,
        mode: ConflictMode = ConflictMode.NEW_ONLY,
        existingId: Long? = null
    ): SaveResult = mutex.withLock {
        val code = material.code.trim()
        if (code.isEmpty()) return@withLock SaveResult(false, "编码不能为空")

        val clash = materialDao.findByCode(code)
        val now = System.currentTimeMillis()

        val toWrite = when {
            // 编辑自身：同一条记录
            existingId != null && clash != null && clash.id == existingId ->
                material.copy(id = existingId, code = code, updatedAt = now)

            existingId != null ->
                material.copy(id = existingId, code = code, updatedAt = now)

            clash == null ->
                material.copy(id = 0, code = code, updatedAt = now)

            mode == ConflictMode.NEW_ONLY ->
                return@withLock SaveResult(false, "编码已存在", conflictCode = code)

            mode == ConflictMode.OVERWRITE ->
                material.copy(id = clash.id, code = code, updatedAt = now)

            else -> // MERGE：非空新值填充空字段；储位冲突以新储位为准
                clash.copy(
                    name = material.name.ifBlank { clash.name },
                    spec = material.spec.ifBlank { clash.spec },
                    location = material.location.ifBlank { clash.location },
                    stock = material.stock.ifBlank { clash.stock },
                    stockQty = material.stockQty ?: clash.stockQty,
                    unit = material.unit.ifBlank { clash.unit },
                    remark = material.remark.ifBlank { clash.remark },
                    updatedAt = now
                )
        }

        if (toWrite.id == 0L) materialDao.insert(toWrite) else materialDao.update(toWrite)
        refreshLocked()
        val mergedNote = if (mode == ConflictMode.MERGE && clash != null) "已合并同编码物料" else ""
        SaveResult(true, mergedNote)
    }

    suspend fun deleteById(id: Long) = mutex.withLock {
        materialDao.deleteById(id)
        refreshLocked()
    }

    /** 自建储位沉淀进字典（PRD：可手输新储位并自动沉淀）。一格可填多个储位，逐段沉淀。 */
    suspend fun depositLocation(code: String) = mutex.withLock {
        val parts = Locations.split(code)
        if (parts.isEmpty()) return@withLock
        val known = locationDao.getAll().map { it.locationCode }.toHashSet()
        // add 返回 false 表示字典里已有，跳过写入；同批重复的储位也只写一次
        parts.filter { known.add(it) }.forEach { c ->
            locationDao.upsert(
                LocationEntity(
                    locationCode = c,
                    zone = NaturalOrder.zoneOf(c),
                    sortKey = NaturalOrder.sortKeyOf(c),
                    itemCount = 0
                )
            )
        }
        refreshLocked()
    }

    suspend fun clearImported() = mutex.withLock {
        materialDao.deleteImported()
        refreshLocked()
    }

    suspend fun clearAll() = mutex.withLock {
        materialDao.deleteAllRows()
        refreshLocked()
    }

    suspend fun replaceAll(materials: List<MaterialEntity>) = mutex.withLock {
        materialDao.deleteAllRows()
        materialDao.insertAll(materials)
        refreshLocked()
    }

    suspend fun insertAll(materials: List<MaterialEntity>) = mutex.withLock {
        materialDao.insertAll(materials)
        refreshLocked()
    }

    /** 批量写入（导入用）：先写库，再统一刷新索引与储位字典。 */
    suspend fun applyImport(
        toInsert: List<MaterialEntity>,
        toUpgrade: List<MaterialEntity>,
        clearMode: ImportClearMode
    ) = mutex.withLock {
        when (clearMode) {
            ImportClearMode.KEEP_SELF_BUILT -> {
                materialDao.deleteImported()
                materialDao.insertAll(toInsert)
                materialDao.insertAll(toUpgrade)
            }
            ImportClearMode.CLEAR_ALL -> {
                materialDao.deleteAllRows()
                materialDao.insertAll(toInsert + toUpgrade)
            }
        }
        refreshLocked()
    }

    private suspend fun refreshLocked() {
        val materials = materialDao.getAll()
        index.update(materials)

        // 重建储位字典：现存物料储位 ∪ 已有自建储位
        // 一格可能填多个储位：按 Locations.split 逐段计数，多储位物料在每个储位各计一次
        val counts = materials.asSequence()
            .map { Locations.split(it.location) }
            .flatten()
            .groupingBy { it }
            .eachCount()
        val existingCodes = locationDao.getAll().map { it.locationCode }.toSet()
        val merged = (counts.keys + existingCodes).map { code ->
            LocationEntity(
                locationCode = code,
                zone = NaturalOrder.zoneOf(code),
                sortKey = NaturalOrder.sortKeyOf(code),
                itemCount = counts[code] ?: 0
            )
        }.sortedWith(compareBy({ it.zone }, { it.sortKey }))

        locationDao.clear()
        locationDao.upsertAll(merged)

        _state.value = _state.value.copy(
            materials = materials,
            locations = merged,
            loaded = true
        )
    }

    suspend fun refresh() = mutex.withLock { refreshLocked() }
}

enum class ImportClearMode { KEEP_SELF_BUILT, CLEAR_ALL }
