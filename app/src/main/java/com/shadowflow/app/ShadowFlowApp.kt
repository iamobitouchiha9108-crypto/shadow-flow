package com.shadowflow.app

import android.app.Application
import com.shadowflow.app.audio.WavRecorder
import com.shadowflow.app.data.local.PreferencesRepository
import com.shadowflow.app.data.local.SecureKeyStore
import com.shadowflow.app.data.local.ShadowFlowDatabase
import com.shadowflow.app.data.remote.TextCleanupClient
import com.shadowflow.app.data.remote.WhisperClient
import com.shadowflow.app.domain.DictationPipeline
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class ShadowFlowApp : Application() {

    val database: ShadowFlowDatabase by lazy {
        ShadowFlowDatabase.getInstance(this)
    }

    val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepository(this)
    }

    val keyStore: SecureKeyStore by lazy {
        SecureKeyStore(this)
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    val whisperClient: WhisperClient by lazy {
        WhisperClient(okHttpClient)
    }

    val textCleanupClient: TextCleanupClient by lazy {
        TextCleanupClient(okHttpClient)
    }

    val wavRecorder: WavRecorder by lazy {
        WavRecorder(this)
    }

    val dictationPipeline: DictationPipeline by lazy {
        DictationPipeline(
            whisperClient = whisperClient,
            cleanupClient = textCleanupClient,
            dictionaryDao = database.dictionaryDao(),
            snippetDao = database.snippetDao(),
            historyDao = database.historyDao(),
            preferencesRepository = preferencesRepository,
            keyVault = keyStore
        )
    }
}
