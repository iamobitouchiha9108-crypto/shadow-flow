package com.shadowflow.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.shadowflow.app.data.model.DictationHistoryItem
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM dictation_history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DictationHistoryItem>>

    @Query("SELECT * FROM dictation_history WHERE status = 'FAILED_PENDING' ORDER BY createdAt DESC")
    fun observePendingRetries(): Flow<List<DictationHistoryItem>>

    @Query("SELECT * FROM dictation_history WHERE id = :id")
    suspend fun getById(id: Long): DictationHistoryItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: DictationHistoryItem): Long

    @Update
    suspend fun update(item: DictationHistoryItem)

    @Query("DELETE FROM dictation_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM dictation_history")
    suspend fun clearAll()

    @Query("SELECT COALESCE(SUM(wordCount), 0) FROM dictation_history WHERE status != 'FAILED_PENDING'")
    fun observeTotalWords(): Flow<Int>

    @Query("SELECT COALESCE(SUM(wordCount), 0) FROM dictation_history WHERE status != 'FAILED_PENDING' AND createdAt >= :sinceMillis")
    fun observeWordsSince(sinceMillis: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM dictation_history WHERE status != 'FAILED_PENDING'")
    fun observeCompletedCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(durationMs), 0) FROM dictation_history WHERE status != 'FAILED_PENDING'")
    fun observeTotalDurationMs(): Flow<Long>
}
