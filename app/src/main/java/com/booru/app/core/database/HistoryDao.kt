package com.booru.app.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface HistoryDao {

    @Insert
    suspend fun insert(entry: HistoryEntity)

    @Query("SELECT * FROM history ORDER BY at DESC, id DESC")
    suspend fun recent(): List<HistoryEntity>

    @Query("SELECT mediaKey FROM history WHERE kind = :kind AND at >= :since AND mediaKey != '' GROUP BY mediaKey ORDER BY MAX(at) DESC, mediaKey LIMIT :limit")
    suspend fun recentKeys(kind: String, since: Long, limit: Int): List<String>

    @Query("SELECT COUNT(*) FROM history")
    suspend fun count(): Int

    @Query("DELETE FROM history WHERE at < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query("DELETE FROM history WHERE id IN (SELECT id FROM history ORDER BY at ASC LIMIT :count)")
    suspend fun deleteOldest(count: Int)

    @Query("DELETE FROM history")
    suspend fun clear()
}
