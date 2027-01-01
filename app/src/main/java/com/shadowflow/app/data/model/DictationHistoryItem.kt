package com.shadowflow.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "dictation_history")
data class DictationHistoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rawTranscript: String,
    val finalText: String,
    val mode: String,
    val hinglishScript: String,
    val detectedLanguage: String,
    val targetAppPackage: String,
    val targetAppLabel: String,
    val wordCount: Int,
    val durationMs: Long,
    val status: String,
    val audioFilePath: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
