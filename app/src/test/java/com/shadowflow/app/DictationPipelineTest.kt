package com.shadowflow.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shadowflow.app.audio.AudioWaveformAnalyzer
import com.shadowflow.app.data.local.KeyVault
import com.shadowflow.app.data.local.PreferencesRepository
import com.shadowflow.app.data.local.ShadowFlowDatabase
import com.shadowflow.app.data.model.AiProvider
import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictationStatus
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.remote.ApiError
import com.shadowflow.app.data.remote.TextCleanupClient
import com.shadowflow.app.data.remote.WhisperClient
import com.shadowflow.app.domain.DictationPipeline
import com.shadowflow.app.domain.PipelineOutcome
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
class DictationPipelineTest {

    private lateinit var context: Context
    private lateinit var db: ShadowFlowDatabase
    private lateinit var prefs: PreferencesRepository
    private lateinit var server: MockWebServer
    private lateinit var pipeline: DictationPipeline
    private lateinit var fakeVault: InMemoryKeyVault

    private class InMemoryKeyVault : KeyVault {
        private val keys = mutableMapOf<AiProvider, String>()
        override fun saveApiKey(provider: AiProvider, rawKey: String) {
            keys[provider] = rawKey
        }
        override fun getApiKey(provider: AiProvider): String? = keys[provider]
        override fun clearApiKey(provider: AiProvider) {
            keys.remove(provider)
        }
    }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ShadowFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesRepository(context)
        server = MockWebServer()
        server.start()
        fakeVault = InMemoryKeyVault()

        val client = OkHttpClient()
        pipeline = DictationPipeline(
            whisperClient = WhisperClient(client),
            cleanupClient = TextCleanupClient(client),
            dictionaryDao = db.dictionaryDao(),
            snippetDao = db.snippetDao(),
            historyDao = db.historyDao(),
            preferencesRepository = prefs,
            keyVault = fakeVault,
            baseUrlOverride = server.url("/").toString()
        )
    }

    @After
    fun teardown() {
        server.shutdown()
        db.close()
    }

    private fun createTempWavFile(): File {
        val file = File(context.cacheDir, "test_${System.nanoTime()}.wav")
        val pcm = ByteArray(16000) { 12 }
        FileOutputStream(file).use { fos ->
            fos.write(AudioWaveformAnalyzer.buildWavHeader(pcm.size))
            fos.write(pcm)
        }
        return file
    }

    @Test
    fun `missing API key saves audio safely without losing recording`() = runTest {
        val audio = createTempWavFile()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1500L,
            peakLevel = 0.5f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        )

        assertTrue(outcome is PipelineOutcome.FailedSavedAudio)
        val failed = outcome as PipelineOutcome.FailedSavedAudio
        assertEquals(ApiError.MissingApiKey, failed.error)
        assertTrue("Audio file must be preserved for retry", audio.exists())
        audio.delete()
    }

    @Test
    fun `transient 500 error retries automatically and succeeds`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_token_retry_123")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setDictationMode(DictationMode.CLEAN)
        prefs.setHinglishScript(HinglishScript.ROMAN)

        // First whisper request fails 503, second succeeds, third is cleanup
        prefs.setDictationMode(DictationMode.FORMAL)
        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"message":"Busy"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"Um kal 5 baje sorry 6 baje WhatsApp pe message bhej dena","language":"hi"}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":"Kal 6 baje WhatsApp pe message bhej dena."}}]}"""
            )
        )

        val audio = createTempWavFile()
        val statuses = mutableListOf<String>()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 2400L,
            peakLevel = 0.45f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp",
            onStatusUpdate = { statuses.add(it) }
        )

        assertTrue(outcome is PipelineOutcome.ReadyToInsert)
        val success = outcome as PipelineOutcome.ReadyToInsert
        assertEquals("Kal 6 baje WhatsApp pe message bhej dena.", success.finalText)
        assertEquals("hi", success.detectedLanguage)
        assertFalse("Temp audio should be deleted only after success", audio.exists())
        assertTrue(statuses.any { it.contains("retry", ignoreCase = true) })
    }

    @Test
    fun `persistent failure keeps audio and succeeds on manual retryPendingItem`() = runTest {
        fakeVault.saveApiKey(AiProvider.OPENAI, "dummy_token_openai_abc")
        prefs.setProvider(AiProvider.OPENAI)
        prefs.setDictationMode(DictationMode.CLEAN)
        prefs.setHinglishScript(HinglishScript.ROMAN)

        // Exhaust all 3 retry attempts
        repeat(3) {
            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":{"message":"Down"}}"""))
        }

        val audio = createTempWavFile()
        val failedOutcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1800L,
            peakLevel = 0.6f,
            targetAppPackage = "com.google.android.gm",
            targetAppLabel = "Gmail"
        ) as PipelineOutcome.FailedSavedAudio

        assertTrue(audio.exists())
        val savedItem = db.historyDao().getById(failedOutcome.historyId!!)!!
        assertEquals(DictationStatus.FAILED_PENDING.name, savedItem.status)

        // Now server recovers (CLEAN mode uses 0 LLM tokens for English!)
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"Please send the invoice by Friday.","language":"en"}"""
            )
        )

        val retryOutcome = pipeline.retryPendingItem(savedItem)
        assertTrue(retryOutcome is PipelineOutcome.ReadyToInsert)
        val recovered = retryOutcome as PipelineOutcome.ReadyToInsert
        assertEquals("Please send the invoice by Friday.", recovered.finalText)
        assertFalse(audio.exists())
    }

    @Test
    fun `401 unauthorized surfaces InvalidApiKey error`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_bad_token")
        prefs.setProvider(AiProvider.GROQ)

        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Invalid API Key"}}"""))

        val audio = createTempWavFile()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1200L,
            peakLevel = 0.4f,
            targetAppPackage = "com.android.chrome",
            targetAppLabel = "Chrome"
        ) as PipelineOutcome.FailedSavedAudio

        assertTrue(outcome.error is ApiError.InvalidApiKey)
        assertTrue(outcome.error.userMessage.contains("rejected the API key"))
        assertTrue(outcome.error.userMessage.contains("401"))
        audio.delete()
    }

    @Test
    fun `raw mode skips LLM cleanup and applies snippets cleanly`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_raw_token")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setDictationMode(DictationMode.RAW)
        db.snippetDao().insert(
            com.shadowflow.app.data.model.VoiceSnippet(
                triggerPhrase = "my email",
                expansionText = "team@shadowflow.app"
            )
        )

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"My email","language":"en"}"""
            )
        )

        val audio = createTempWavFile()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1000L,
            peakLevel = 0.5f,
            targetAppPackage = "com.android.chrome",
            targetAppLabel = "Chrome"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("team@shadowflow.app", outcome.finalText)
        assertEquals(1, server.requestCount) // No chat/completions call made in RAW mode
    }

    @Test
    fun `clean mode uses zero LLM tokens for Roman Hinglish and strips fillers locally`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_clean_token")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setDictationMode(DictationMode.CLEAN)
        prefs.setHinglishScript(HinglishScript.ROMAN)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"Um main aa raha hoon, uh wait.","language":"hi"}"""
            )
        )

        val audio = createTempWavFile()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1400L,
            peakLevel = 0.5f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("Main aa raha hoon, wait.", outcome.finalText)
        assertEquals(1, server.requestCount) // 0 LLM tokens burned!
    }

    @Test
    fun `short or silent audio is rejected immediately without calling API`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_short_token")
        val audio = createTempWavFile()

        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 180L,
            peakLevel = 0.001f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.FailedSavedAudio

        assertEquals(ApiError.AudioTooShortOrSilent, outcome.error)
        assertEquals(0, server.requestCount)
        assertFalse(audio.exists())
    }

    @Test
    fun `retired groq cleanup model migrates automatically to gpt-oss-120b`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_migrate_token")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setCleanupModel("llama-3.3-70b-versatile")
        prefs.setDictationMode(DictationMode.TRANSLATE_TO_ENGLISH)

        assertEquals("openai/gpt-oss-120b", prefs.currentSettings().cleanupModel)
        assertEquals("openai/gpt-oss-20b", AiProvider.GROQ.resolveCleanupModel("llama-3.1-8b-instant"))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"Kal 5 baje milte hain","language":"hi"}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":"Let's meet tomorrow at 5."}}]}"""
            )
        )

        val audio = createTempWavFile()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1500L,
            peakLevel = 0.5f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("Let's meet tomorrow at 5.", outcome.finalText)
        server.takeRequest() // whisper request
        val cleanupReq = server.takeRequest()
        val body = cleanupReq.body.readUtf8()
        val json = org.json.JSONObject(body)
        assertEquals("openai/gpt-oss-120b", json.getString("model"))
        assertEquals("low", json.getString("reasoning_effort"))
        assertFalse(json.getBoolean("include_reasoning"))
        assertEquals(1024, json.getInt("max_completion_tokens"))
    }

    @Test
    fun `cleanup falls back to default model on 404 and strips think tags`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_fallback_token")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setCleanupModel("qwen/qwen3.8-27b")
        prefs.setDictationMode(DictationMode.FORMAL)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"Kal 5 baje milte hain","language":"hi"}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(404).setBody(
                """{"error":{"message":"The model `qwen/qwen3.8-27b` does not exist"}}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":"<think>reasoning</think>Kal 5 baje milte hain."}}]}"""
            )
        )

        val audio = createTempWavFile()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1500L,
            peakLevel = 0.5f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("Kal 5 baje milte hain.", outcome.finalText)
    }

    @Test
    fun `JSON null content from reasoning model never outputs literal null string`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_null_guard_token")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setCleanupModel("openai/gpt-oss-20b")
        prefs.setDictationMode(DictationMode.TRANSLATE_TO_ENGLISH)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"Kal subah milte hain","language":"hi"}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":null}}]}"""
            )
        )

        val audio = createTempWavFile()
        val outcome = pipeline.processAudio(
            audioFile = audio,
            durationMs = 1200L,
            peakLevel = 0.5f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("Kal subah milte hain", outcome.finalText)
        assertFalse(outcome.finalText.equals("null", ignoreCase = true))
    }

    @Test
    fun `processWakeCommandText cleans fillers, applies snippets, and records history`() = runTest {
        prefs.setProvider(AiProvider.GROQ)
        prefs.setDictationMode(DictationMode.CLEAN)
        prefs.setHinglishScript(HinglishScript.ROMAN)
        db.snippetDao().insert(
            com.shadowflow.app.data.model.VoiceSnippet(
                triggerPhrase = "my mail",
                expansionText = "hello@shadowflow.app"
            )
        )

        val outcome = pipeline.processWakeCommandText(
            rawText = "Um send to my mail hmm",
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("Send to hello@shadowflow.app", outcome.finalText)
        val saved = db.historyDao().getById(outcome.historyId)
        assertEquals("WhatsApp", saved?.targetAppLabel)
        assertEquals("Send to hello@shadowflow.app", saved?.finalText)
    }

    @Test
    fun `validateApiKey catches Groq vs OpenAI key mismatch cleanly`() = runTest {
        val client = WhisperClient(OkHttpClient())
        val mismatchOpenAi = client.validateApiKey(
            AiProvider.OPENAI,
            "gsk_fake_groq_key_123456",
            baseUrlOverride = server.url("/").toString()
        )
        assertTrue(mismatchOpenAi is com.shadowflow.app.data.remote.ApiResult.Failure)
        assertTrue(
            (mismatchOpenAi as com.shadowflow.app.data.remote.ApiResult.Failure)
                .error.userMessage.contains("Groq", ignoreCase = true)
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `default bubble visibility matches build flavor`() = runTest {
        val expected = if (com.shadowflow.app.service.TextInsertionBridge.IS_DIRECT_IME_BUILD) {
            com.shadowflow.app.data.model.BubbleVisibilityMode.ALWAYS_ON
        } else {
            com.shadowflow.app.data.model.BubbleVisibilityMode.WHEN_KEYBOARD_OPEN
        }
        assertEquals(expected, prefs.currentSettings().bubbleVisibilityMode)
    }

    @Test
    fun `fresh defaults select RAW mode and Hinglish speech language with safe cycling`() = runTest {
        prefs.resetAll()
        val defaults = prefs.currentSettings()
        assertEquals(DictationMode.RAW, defaults.dictationMode)
        assertEquals(com.shadowflow.app.data.model.SpeechLanguage.HINGLISH, defaults.speechLanguage)
        assertEquals("hi", defaults.speechLanguage.whisperCode)
        assertEquals(DictationMode.RAW, DictationMode.TRANSLATE_TO_ENGLISH.nextNonTranslate())
        assertEquals(DictationMode.RAW, DictationMode.CASUAL.nextNonTranslate())

        prefs.setSpeechLanguage(com.shadowflow.app.data.model.SpeechLanguage.HINDI)
        assertEquals(HinglishScript.DEVANAGARI, prefs.currentSettings().hinglishScript)
        prefs.setSpeechLanguage(com.shadowflow.app.data.model.SpeechLanguage.HINGLISH)
        assertEquals(HinglishScript.ROMAN, prefs.currentSettings().hinglishScript)
    }

    @Test
    fun `whisper request sends language hi for Hinglish, en for English, and omits for Auto`() = runTest {
        prefs.resetAll()
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_lang_token")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setDictationMode(DictationMode.RAW)

        // 1. HINGLISH -> language=hi
        prefs.setSpeechLanguage(com.shadowflow.app.data.model.SpeechLanguage.HINGLISH)
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"Kal milte hain","language":"hi"}"""))
        pipeline.processAudio(createTempWavFile(), 1000L, 0.4f, "com.whatsapp", "WhatsApp")
        val hiReqBody = server.takeRequest().body.readUtf8()
        assertTrue(Regex("name=\"language\"\\r\\n(?:[^\\r\\n]+\\r\\n)*\\r\\nhi\\r\\n").containsMatchIn(hiReqBody))

        // 2. ENGLISH -> language=en
        prefs.setSpeechLanguage(com.shadowflow.app.data.model.SpeechLanguage.ENGLISH)
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"Meet tomorrow","language":"en"}"""))
        pipeline.processAudio(createTempWavFile(), 1000L, 0.4f, "com.whatsapp", "WhatsApp")
        val enReqBody = server.takeRequest().body.readUtf8()
        assertTrue(Regex("name=\"language\"\\r\\n(?:[^\\r\\n]+\\r\\n)*\\r\\nen\\r\\n").containsMatchIn(enReqBody))

        // 3. AUTO -> no language field forced
        prefs.setSpeechLanguage(com.shadowflow.app.data.model.SpeechLanguage.AUTO)
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"Bonjour","language":"fr"}"""))
        pipeline.processAudio(createTempWavFile(), 1000L, 0.4f, "com.whatsapp", "WhatsApp")
        val autoReqBody = server.takeRequest().body.readUtf8()
        assertFalse(autoReqBody.contains("name=\"language\""))
        prefs.resetAll()
    }

    @Test
    fun `raw mode blocks unauthorized English translation and converts Devanagari to Roman Hinglish`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_antitranslate_raw")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setDictationMode(DictationMode.RAW)
        prefs.setSpeechLanguage(com.shadowflow.app.data.model.SpeechLanguage.HINGLISH)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"मैं हिंग्लिश में बोल रहा हूँ तो वो इंग्लिश में कर रहा है।","language":"hi"}"""
            )
        )
        // Simulate LLM disobeying and returning an English translation instead of Roman Hinglish
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":"I am speaking in Hinglish so it is doing it in English."}}]}"""
            )
        )

        val outcome = pipeline.processAudio(
            audioFile = createTempWavFile(),
            durationMs = 1500L,
            peakLevel = 0.5f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("main Hinglish me bol raha hu to wo English me kar raha hai.", outcome.finalText)
    }

    @Test
    fun `casual mode blocks unauthorized English translation of Roman Hinglish`() = runTest {
        fakeVault.saveApiKey(AiProvider.GROQ, "dummy_antitranslate_casual")
        prefs.setProvider(AiProvider.GROQ)
        prefs.setDictationMode(DictationMode.CASUAL)
        prefs.setSpeechLanguage(com.shadowflow.app.data.model.SpeechLanguage.HINGLISH)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"text":"Abhi bhi sahi se kaam nahi kar raha hai","language":"hi"}"""
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"choices":[{"message":{"content":"Still it is not working properly"}}]}"""
            )
        )

        val outcome = pipeline.processAudio(
            audioFile = createTempWavFile(),
            durationMs = 1500L,
            peakLevel = 0.5f,
            targetAppPackage = "com.whatsapp",
            targetAppLabel = "WhatsApp"
        ) as PipelineOutcome.ReadyToInsert

        assertEquals("Abhi bhi sahi se kaam nahi kar raha hai", outcome.finalText)
    }
}
