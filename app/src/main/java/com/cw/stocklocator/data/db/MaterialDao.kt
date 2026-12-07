package com.cw.stocklocator.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface MaterialDao {

    @Query("SELECT * FROM materials")
    suspend fun getAll(): List<MaterialEntity>

    @Query("SELECT * FROM materials WHERE code = :code LIMIT 1")
    suspend fun findByCode(code: String): MaterialEntity?

    @Query("SELECT COUNT(*) FROM materials")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(material: MaterialEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(materials: List<MaterialEntity>)

    @Update
    suspend fun update(material: MaterialEntity)

    @Query("DELETE FROM materials WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM materials WHERE source = 0")
    suspend fun deleteImported()

    @Query("DELETE FROM materials")
    suspend fun deleteAllRows()
}
