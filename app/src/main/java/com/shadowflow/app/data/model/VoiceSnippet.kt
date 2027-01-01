package com.shadowflow.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "voice_snippets")
data class VoiceSnippet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val triggerPhrase: String,
    val expansionText: String,
    val createdAt: Long = System.currentTimeMillis()
)
