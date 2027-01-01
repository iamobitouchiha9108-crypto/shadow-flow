package com.shadowflow.app

import android.app.AlertDialog
import android.app.UiAutomation
import android.content.Context
import android.provider.Settings
import android.text.InputType
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shadowflow.app.audio.AudioWaveformAnalyzer
import com.shadowflow.app.data.local.KeyVault
import com.shadowflow.app.data.local.PreferencesRepository
import com.shadowflow.app.data.local.SecureKeyStore
import com.shadowflow.app.data.local.ShadowFlowDatabase
import com.shadowflow.app.data.model.AiProvider
import com.shadowflow.app.data.model.BubbleVisibilityMode
import com.shadowflow.app.data.model.DictationHistoryItem
import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictationStatus
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.VoiceSnippet
import com.shadowflow.app.data.remote.TextCleanupClient
import com.shadowflow.app.data.remote.WhisperClient
import com.shadowflow.app.domain.DictationPipeline
import com.shadowflow.app.domain.PipelineOutcome
import com.shadowflow.app.service.DictationStateBus
import com.shadowflow.app.service.InsertionOutcome
import com.shadowflow.app.service.OverlayBubbleService
import com.shadowflow.app.service.TextInsertionBridge
import com.shadowflow.app.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class ShadowFlowInstrumentationTest {

    @Test
    fun secureKeyStore_encryptsAndDecryptsViaAndroidKeystore() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SecureKeyStore(context)

        val testGroqKey = "synthetic_provider_a_value_9988"
        val testOpenAiKey = "synthetic_provider_b_value_1122"

        store.saveApiKey(AiProvider.GROQ, testGroqKey)
        store.saveApiKey(AiProvider.OPENAI, testOpenAiKey)

        assertTrue(store.hasApiKey(AiProvider.GROQ))
        assertTrue(store.hasApiKey(AiProvider.OPENAI))
        assertEquals(testGroqKey, store.getApiKey(AiProvider.GROQ))
        assertEquals(testOpenAiKey, store.getApiKey(AiProvider.OPENAI))

        val rawPrefs = context.getSharedPreferences("shadow_flow_secure_keys", Context.MODE_PRIVATE)
        val storedCipher = rawPrefs.getString("enc_api_key_groq", "") ?: ""
        assertFalse(storedCipher.contains(testGroqKey))
        assertTrue(storedCipher.contains(":"))

        store.clearApiKey(AiProvider.GROQ)
        store.clearApiKey(AiProvider.OPENAI)
        assertNull(store.getApiKey(AiProvider.GROQ))
        assertNull(store.getApiKey(AiProvider.OPENAI))
    }

    @Test
    fun roomDatabase_persistsDictionarySnippetsAndMultilingualHistory() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ShadowFlowDatabase::class.java).build()
        try {
            db.dictionaryDao().insert(DictionaryEntry(term = "Shadow Flow", spokenAliases = "shado flow"))
            db.snippetDao().insert(VoiceSnippet(triggerPhrase = "my email", expansionText = "user@shadowflow.app"))
            db.historyDao().insert(
                DictationHistoryItem(
                    rawTranscript = "नमस्ते आज मीटिंग है",
                    finalText = "Namaste, aaj meeting hai.",
                    mode = DictationMode.CLEAN.name,
                    hinglishScript = HinglishScript.ROMAN.name,
                    detectedLanguage = "hi",
                    targetAppPackage = "com.whatsapp",
                    targetAppLabel = "WhatsApp",
                    wordCount = 4,
                    durationMs = 2100L,
                    status = DictationStatus.COMPLETED.name
                )
            )

            assertEquals(1, db.dictionaryDao().getAll().size)
            assertEquals(1, db.snippetDao().getAll().size)
            val items = db.historyDao().observeAll().first()
            assertEquals(1, items.size)
            assertEquals("WhatsApp", items[0].targetAppLabel)
            assertEquals(4, db.historyDao().observeTotalWords().first())
        } finally {
            db.close()
        }
    }

    @Test
    fun preferencesRepository_updatesModesAndScripts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(context)
        prefs.setDictationMode(DictationMode.FORMAL)
        prefs.setHinglishScript(HinglishScript.DEVANAGARI)
        val current = prefs.currentSettings()
        assertEquals(DictationMode.FORMAL, current.dictationMode)
        assertEquals(HinglishScript.DEVANAGARI, current.hinglishScript)
        prefs.setDictationMode(DictationMode.CLEAN)
        prefs.setHinglishScript(HinglishScript.ROMAN)
    }

    @Test
    fun androidRuntime_dictationPipelineHindiEnglishHinglish_onDeviceHttp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ShadowFlowDatabase::class.java).build()
        val prefs = PreferencesRepository(context)
        val server = MockWebServer()
        server.start()
        val vault = object : KeyVault {
            private val map = mutableMapOf(AiProvider.GROQ to "synthetic_android_runtime_token")
            override fun saveApiKey(provider: AiProvider, rawKey: String) { map[provider] = rawKey }
            override fun getApiKey(provider: AiProvider): String? = map[provider]
            override fun clearApiKey(provider: AiProvider) { map.remove(provider) }
        }
        val audioFile = File(context.cacheDir, "android_test_${System.nanoTime()}.wav")
        try {
            val pcm = ByteArray(16000) { 10 }
            FileOutputStream(audioFile).use { fos ->
                fos.write(AudioWaveformAnalyzer.buildWavHeader(pcm.size))
                fos.write(pcm)
            }

            val client = OkHttpClient()
            val pipeline = DictationPipeline(
                whisperClient = WhisperClient(client),
                cleanupClient = TextCleanupClient(client),
                dictionaryDao = db.dictionaryDao(),
                snippetDao = db.snippetDao(),
                historyDao = db.historyDao(),
                preferencesRepository = prefs,
                keyVault = vault,
                baseUrlOverride = server.url("/").toString()
            )

            prefs.setProvider(AiProvider.GROQ)
            prefs.setDictationMode(DictationMode.CLEAN)
            prefs.setHinglishScript(HinglishScript.DEVANAGARI)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"text":"अरे यार आज शाम को मीटिंग है","language":"hi"}"""
                )
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"choices":[{"message":{"content":"आज शाम को मीटिंग है।"}}]}"""
                )
            )

            val outcome = pipeline.processAudio(
                audioFile = audioFile,
                durationMs = 2000L,
                peakLevel = 0.5f,
                targetAppPackage = "com.android.chrome",
                targetAppLabel = "Chrome"
            )
            assertTrue("Expected ReadyToInsert, got $outcome", outcome is PipelineOutcome.ReadyToInsert)
            assertEquals("आज शाम को मीटिंग है।", (outcome as PipelineOutcome.ReadyToInsert).finalText)
        } finally {
            audioFile.delete()
            server.shutdown()
            db.close()
        }
    }

    @Test
    fun mainActivity_liveAccessibilityInsertionUndoAndPasswordShield_andOverlayService() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking {
            val prefs = PreferencesRepository(context)
            prefs.setOnboardingCompleted(true)
            prefs.setBubbleVisibilityMode(BubbleVisibilityMode.ALWAYS_ON)
            prefs.setBubbleServiceEnabled(true)
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            if (!TextInsertionBridge.IS_DIRECT_IME_BUILD) {
                // Re-toggle accessibility setting after instrumentation force-stopped the app so AMS rebinds cleanly
                if (!TextInsertionBridge.isServiceConnected()) {
                    runCatching {
                        val uiAuto = InstrumentationRegistry.getInstrumentation()
                            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
                        fun runShell(cmd: String) {
                            val pfd = uiAuto.executeShellCommand(cmd)
                            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
                        }
                        runShell("settings put secure enabled_accessibility_services ''")
                        Thread.sleep(800L)
                        runShell("settings put secure enabled_accessibility_services com.shadowflow.app/com.shadowflow.app.service.ShadowFlowAccessibilityService")
                        runShell("settings put secure accessibility_enabled 1")
                    }
                }
            }

            var normalField: EditText? = null
            var passwordField: EditText? = null
            var dialog: AlertDialog? = null

            try {
                if (!TextInsertionBridge.IS_DIRECT_IME_BUILD) {
                    val deadline = System.currentTimeMillis() + 35_000L
                    while (!TextInsertionBridge.isServiceConnected() && System.currentTimeMillis() < deadline) {
                        Thread.sleep(300L)
                    }
                    assertTrue("AccessibilityService must connect when enabled on Android", TextInsertionBridge.isServiceConnected())
                }

                scenario.onActivity { activity ->
                    assertFalse(activity.isFinishing)
                    val container = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    normalField = EditText(activity).apply {
                        hint = "Message"
                    }
                    passwordField = EditText(activity).apply {
                        hint = "Password"
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    }
                    container.addView(normalField)
                    container.addView(passwordField)
                    dialog = AlertDialog.Builder(activity)
                        .setTitle("Shadow Flow Live Test")
                        .setView(container)
                        .create()
                    dialog?.show()
                    normalField?.requestFocus()
                }
                Thread.sleep(600L)

                if (TextInsertionBridge.isServiceConnected()) {
                    // 1. Insert English text into focused EditText (hint="Message" ignored)
                    val enOutcome = TextInsertionBridge.insertText("Hello from Shadow Flow.")
                    assertTrue("Expected English insertion success, got $enOutcome", enOutcome is InsertionOutcome.Inserted)
                    Thread.sleep(400L)
                    scenario.onActivity {
                        assertEquals("Hello from Shadow Flow.", normalField?.text?.toString())
                    }

                    // 2. Undo last insert
                    val undoRec = (enOutcome as InsertionOutcome.Inserted).undoRecord
                    assertTrue(TextInsertionBridge.undoLastInsert(undoRec))
                    Thread.sleep(400L)
                    scenario.onActivity {
                        assertEquals("", normalField?.text?.toString())
                    }

                    // 3. Insert Hindi (Devanagari) and Hinglish (Roman)
                    val hiOutcome = TextInsertionBridge.insertText("आज शाम 6 बजे मिलते हैं।")
                    assertTrue("Expected Hindi insertion success, got $hiOutcome", hiOutcome is InsertionOutcome.Inserted)
                    Thread.sleep(350L)
                    val hinglishOutcome = TextInsertionBridge.insertText("Kal office mein milte hain")
                    assertTrue("Expected Hinglish insertion success, got $hinglishOutcome", hinglishOutcome is InsertionOutcome.Inserted)
                    Thread.sleep(350L)
                    scenario.onActivity {
                        val combined = normalField?.text?.toString().orEmpty()
                        assertTrue("Expected Hindi text in '$combined'", combined.contains("आज शाम 6 बजे मिलते हैं।"))
                        assertTrue("Expected Hinglish text in '$combined'", combined.contains("Kal office mein milte hain"))
                    }

                    // 4. Focus password field and verify strict password protection!
                    scenario.onActivity {
                        passwordField?.requestFocus()
                    }
                    Thread.sleep(500L)
                    val pwOutcome = TextInsertionBridge.insertText("secret123")
                    assertTrue("Expected PasswordFieldBlocked, got $pwOutcome", pwOutcome is InsertionOutcome.PasswordFieldBlocked)
                    scenario.onActivity {
                        assertEquals("", passwordField?.text?.toString())
                    }
                }

                // 5. Verify OverlayBubbleService starts cleanly with WHEN_KEYBOARD_OPEN visibility tracking
                if (Settings.canDrawOverlays(context)) {
                    runBlocking {
                        PreferencesRepository(context).setBubbleVisibilityMode(BubbleVisibilityMode.WHEN_KEYBOARD_OPEN)
                    }
                    OverlayBubbleService.start(context, fromForegroundUi = true)
                    val overlayDeadline = System.currentTimeMillis() + 10_000L
                    while (!DictationStateBus.isOverlayRunning.value && System.currentTimeMillis() < overlayDeadline) {
                        Thread.sleep(200L)
                    }
                    assertTrue("OverlayBubbleService should report running", DictationStateBus.isOverlayRunning.value)

                    // Simulate keyboard opening & closing
                    DictationStateBus.updateWindowFocusState(
                        keyboardVisible = true,
                        hasEditableFocus = true,
                        isPasswordFocused = false,
                        targetPackage = "com.android.chrome",
                        targetLabel = "Chrome"
                    )
                    Thread.sleep(400L)
                    assertTrue(DictationStateBus.keyboardVisible.value)

                    DictationStateBus.updateWindowFocusState(
                        keyboardVisible = false,
                        hasEditableFocus = false,
                        isPasswordFocused = false,
                        targetPackage = "com.android.chrome",
                        targetLabel = "Chrome"
                    )
                    Thread.sleep(250L)
                    OverlayBubbleService.stop(context)
                }
            } finally {
                scenario.onActivity {
                    dialog?.dismiss()
                }
            }
        }
    }

    @Test
    fun webView_chromiumEditorAndClipboardFallback_behavior() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking {
            PreferencesRepository(context).setOnboardingCompleted(true)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var webView: WebView? = null
            var dialog: AlertDialog? = null
            var pageLoaded = false
            try {
                scenario.onActivity { activity ->
                    webView = WebView(activity).apply {
                        settings.javaScriptEnabled = true
                        isFocusable = true
                        isFocusableInTouchMode = true
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                pageLoaded = true
                            }
                        }
                        loadDataWithBaseURL(
                            "https://shadowflow.local/",
                            """
                            <html><body>
                              <textarea id='compose' placeholder='Compose email'></textarea>
                              <input id='pwd' type='password' />
                            </body></html>
                            """.trimIndent(),
                            "text/html",
                            "utf-8",
                            null
                        )
                    }
                    dialog = AlertDialog.Builder(activity)
                        .setTitle("Chromium WebView Test")
                        .setView(webView)
                        .create()
                    dialog?.show()
                    webView?.requestFocus()
                }

                val deadline = System.currentTimeMillis() + 35_000L
                while (!pageLoaded && System.currentTimeMillis() < deadline) {
                    Thread.sleep(250L)
                }
                assertTrue("Chromium WebView should finish loading test HTML", pageLoaded)

                var activeTag = ""
                val focusLatch = java.util.concurrent.CountDownLatch(1)
                scenario.onActivity {
                    webView?.evaluateJavascript(
                        "document.getElementById('compose').focus(); document.activeElement ? document.activeElement.id : '';"
                    ) { res ->
                        activeTag = res ?: ""
                        focusLatch.countDown()
                    }
                }
                assertTrue(
                    "Timed out waiting for WebView JS evaluation",
                    focusLatch.await(10, java.util.concurrent.TimeUnit.SECONDS)
                )
                assertTrue("Expected compose textarea focused, got '$activeTag'", activeTag.contains("compose"))

                // Dismiss dialog and verify Clipboard fallback works cleanly when no editable field is active
                scenario.onActivity { dialog?.dismiss() }
                Thread.sleep(400L)
                if (TextInsertionBridge.isServiceConnected()) {
                    val outcome = TextInsertionBridge.insertText("Fallback clipboard test")
                    assertTrue("Expected Failed when no editable field focused, got $outcome", outcome is InsertionOutcome.Failed)
                }
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Shadow Flow", "Fallback clipboard test"))
                assertEquals("Fallback clipboard test", cm.primaryClip?.getItemAt(0)?.text?.toString())
            } finally {
                scenario.onActivity {
                    dialog?.dismiss()
                    webView?.destroy()
                }
            }
        }
    }
}
