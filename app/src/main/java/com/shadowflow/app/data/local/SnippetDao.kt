package com.shadowflow.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shadowflow.app.data.model.VoiceSnippet
import kotlinx.coroutines.flow.Flow

@Dao
interface SnippetDao {
    @Query("SELECT * FROM voice_snippets ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<VoiceSnippet>>

    @Query("SELECT * FROM voice_snippets ORDER BY createdAt DESC")
    suspend fun getAll(): List<VoiceSnippet>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snippet: VoiceSnippet): Long

    @Delete
    suspend fun delete(snippet: VoiceSnippet)

    @Query("DELETE FROM voice_snippets WHERE id = :id")
    suspend fun deleteById(id: Long)
}
