package com.shadowflow.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "dictionary_entries")
data class DictionaryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val term: String,
    val spokenAliases: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
