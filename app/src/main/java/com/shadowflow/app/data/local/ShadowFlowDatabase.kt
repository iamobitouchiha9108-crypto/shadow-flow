package com.shadowflow.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.shadowflow.app.data.model.DictationHistoryItem
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.VoiceSnippet

@Database(
    entities = [
        DictionaryEntry::class,
        VoiceSnippet::class,
        DictationHistoryItem::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ShadowFlowDatabase : RoomDatabase() {
    abstract fun dictionaryDao(): DictionaryDao
    abstract fun snippetDao(): SnippetDao
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var INSTANCE: ShadowFlowDatabase? = null

        fun getInstance(context: Context): ShadowFlowDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ShadowFlowDatabase::class.java,
                    "shadow_flow.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
