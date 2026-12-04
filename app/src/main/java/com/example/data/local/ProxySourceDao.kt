package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProxySourceDao {
    @Query("SELECT * FROM proxy_sources ORDER BY isDefault DESC, timestamp DESC")
    fun getAllSources(): Flow<List<ProxySource>>

    @Query("SELECT COUNT(*) FROM proxy_sources")
    suspend fun count(): Int

    @Query("SELECT * FROM proxy_sources WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): ProxySource?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(source: ProxySource): Long

    @Query("DELETE FROM proxy_sources WHERE id = :id AND isDefault = 0")
    suspend fun deleteById(id: Int)
}
