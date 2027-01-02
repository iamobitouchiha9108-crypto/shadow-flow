package com.shadowflow.app.ui

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shadowflow.app.ShadowFlowApp
import com.shadowflow.app.data.local.UserSettings
import com.shadowflow.app.data.model.AiProvider
import com.shadowflow.app.data.model.BubbleVisibilityMode
import com.shadowflow.app.data.model.DictationHistoryItem
import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.SpeechLanguage
import com.shadowflow.app.data.model.UndoRecord
import com.shadowflow.app.data.model.VoiceSnippet
import com.shadowflow.app.data.remote.ApiResult
import com.shadowflow.app.domain.PipelineOutcome
import com.shadowflow.app.service.BubbleUiState
import com.shadowflow.app.service.DictationStateBus
import com.shadowflow.app.service.OverlayBubbleService
import com.shadowflow.app.service.TextInsertionBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar

data class PermissionSnapshot(
    val hasMicPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasAccessibilityPermission: Boolean = false,
    val isImeEnabledInSettings: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isBatteryUnrestricted: Boolean = true
) {
    val allCoreGranted: Boolean
        get() = hasMicPermission && hasOverlayPermission && hasAccessibilityPermission
}

data class DictationStats(
    val todayWords: Int = 0,
    val totalWords: Int = 0,
    val totalSessions: Int = 0,
    val averageWpm: Int = 0,
    val minutesSaved: Int = 0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ShadowFlowApp
    private val prefs = app.preferencesRepository
    private val keyStore = app.keyStore
    private val db = app.database

    val settings: StateFlow<UserSettings> = prefs.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserSettings()
    )

    val dictionaryEntries: StateFlow<List<DictionaryEntry>> = db.dictionaryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val snippets: StateFlow<List<VoiceSnippet>> = db.snippetDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<DictationHistoryItem>> = db.historyDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingRetries: StateFlow<List<DictationHistoryItem>> = db.historyDao().observePendingRetries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val stats: StateFlow<DictationStats> = combine(
        db.historyDao().observeWordsSince(startOfTodayMillis()),
        db.historyDao().observeTotalWords(),
        db.historyDao().observeCompletedCount(),
        db.historyDao().observeTotalDurationMs()
    ) { todayWords, totalWords, count, durationMs ->
        val durationMin = durationMs / 60000.0
        val avgWpm = if (durationMin > 0.05) (totalWords / durationMin).toInt() else 0
        // Assume average mobile typing speed ~38 WPM
        val typingMins = totalWords / 38.0
        val saved = (typingMins - durationMin).coerceAtLeast(0.0).toInt()
        DictationStats(
            todayWords = todayWords,
            totalWords = totalWords,
            totalSessions = count,
            averageWpm = avgWpm,
            minutesSaved = saved
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DictationStats())

    val isOverlayRunning: StateFlow<Boolean> = DictationStateBus.isOverlayRunning
    val isAccessibilityConnected: StateFlow<Boolean> = DictationStateBus.isAccessibilityConnected
    val keyboardVisible: StateFlow<Boolean> = DictationStateBus.keyboardVisible
    val activeTargetLabel: StateFlow<String> = DictationStateBus.activeTargetLabel
    val lastUndoRecord: StateFlow<UndoRecord?> = DictationStateBus.lastUndoRecord
    val bubbleUiState: StateFlow<BubbleUiState> = DictationStateBus.bubbleUiState

    val waveformBars: StateFlow<List<Float>> = app.wavRecorder.waveformBars
    val isRecordingInApp: StateFlow<Boolean> = app.wavRecorder.isRecording
    val recordingElapsedMs: StateFlow<Long> = app.wavRecorder.elapsedMs

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    val permissions: StateFlow<PermissionSnapshot> = _permissions.asStateFlow()

    private val _inAppStatus = MutableStateFlow<String?>(null)
    val inAppStatus: StateFlow<String?> = _inAppStatus.asStateFlow()

    private val _inAppPlaygroundText = MutableStateFlow("")
    val inAppPlaygroundText: StateFlow<String> = _inAppPlaygroundText.asStateFlow()

    private val _keyTestMessage = MutableStateFlow<Pair<Boolean, String>?>(null)
    val keyTestMessage: StateFlow<Pair<Boolean, String>?> = _keyTestMessage.asStateFlow()

    private val _isTestingKey = MutableStateFlow(false)
    val isTestingKey: StateFlow<Boolean> = _isTestingKey.asStateFlow()

    private val _hasSavedKeyMap = MutableStateFlow(refreshSavedKeyMap())
    val hasSavedKeyMap: StateFlow<Map<AiProvider, Boolean>> = _hasSavedKeyMap.asStateFlow()

    init {
        refreshPermissions()
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val mic = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val overlay = Settings.canDrawOverlays(ctx)
        val accessibility = isAccessibilityServiceEnabled(ctx)
        val imeInSettings = TextInsertionBridge.isImeEnabledInSettings(ctx)
        val notif = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true
        _permissions.value = PermissionSnapshot(
            hasMicPermission = mic,
            hasOverlayPermission = overlay,
            hasAccessibilityPermission = accessibility,
            isImeEnabledInSettings = imeInSettings,
            hasNotificationPermission = notif,
            isBatteryUnrestricted = batteryUnrestricted
        )
        _hasSavedKeyMap.value = refreshSavedKeyMap()
    }

    fun syncOverlayService(fromForegroundUi: Boolean = true) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val s = prefs.currentSettings()
            val hasOverlay = Settings.canDrawOverlays(ctx)
            if (s.onboardingCompleted && s.bubbleServiceEnabled && hasOverlay) {
                OverlayBubbleService.start(ctx, fromForegroundUi = fromForegroundUi)
            } else if (!s.bubbleServiceEnabled || !hasOverlay) {
                OverlayBubbleService.stop(ctx)
            }
        }
    }

    fun setBubbleServiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBubbleServiceEnabled(enabled)
            val ctx = getApplication<Application>()
            if (enabled && Settings.canDrawOverlays(ctx)) {
                OverlayBubbleService.start(ctx, fromForegroundUi = true)
            } else {
                OverlayBubbleService.stop(ctx)
            }
        }
    }

    fun setDictationMode(mode: DictationMode) {
        viewModelScope.launch { prefs.setDictationMode(mode) }
    }

    fun setSpeechLanguage(language: SpeechLanguage) {
        viewModelScope.launch { prefs.setSpeechLanguage(language) }
    }

    fun setHinglishScript(script: HinglishScript) {
        viewModelScope.launch { prefs.setHinglishScript(script) }
    }

    fun setProvider(provider: AiProvider) {
        viewModelScope.launch {
            prefs.setProvider(provider)
            _keyTestMessage.value = null
        }
    }

    fun setWhisperModel(model: String) {
        viewModelScope.launch { prefs.setWhisperModel(model) }
    }

    fun setCleanupModel(model: String) {
        viewModelScope.launch { prefs.setCleanupModel(model) }
    }

    fun setBubbleVisibilityMode(mode: BubbleVisibilityMode) {
        viewModelScope.launch { prefs.setBubbleVisibilityMode(mode) }
    }

    fun setHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { prefs.setHapticFeedback(enabled) }
    }

    fun setHandsFreeAutoSend(enabled: Boolean) {
        viewModelScope.launch { prefs.setHandsFreeAutoSend(enabled) }
    }

    fun setHandsFreeContinuous(enabled: Boolean) {
        viewModelScope.launch { prefs.setHandsFreeContinuous(enabled) }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setWakeWordEnabled(enabled) }
    }

    fun completeOnboarding(unsavedDraftKey: String = "") {
        viewModelScope.launch {
            val s = prefs.currentSettings()
            val trimmedDraft = unsavedDraftKey.trim()
            if (trimmedDraft.isNotEmpty() && !keyStore.hasApiKey(s.provider)) {
                keyStore.saveApiKey(s.provider, trimmedDraft)
                _hasSavedKeyMap.value = refreshSavedKeyMap()
            }
            prefs.setOnboardingCompleted(true)
            syncOverlayService()
        }
    }

    fun reopenOnboarding() {
        viewModelScope.launch { prefs.setOnboardingCompleted(false) }
    }

    fun getMaskedKeyHint(provider: AiProvider): String {
        val key = keyStore.getApiKey(provider) ?: return ""
        return if (key.length <= 8) "••••••••" else "${key.take(4)}••••••••${key.takeLast(4)}"
    }

    fun saveApiKey(provider: AiProvider, key: String) {
        keyStore.saveApiKey(provider, key)
        _hasSavedKeyMap.value = refreshSavedKeyMap()
        _keyTestMessage.value = if (key.isBlank()) {
            true to "API key cleared."
        } else {
            true to "API key encrypted with Android Keystore AES-256-GCM."
        }
    }

    fun testAndSaveApiKey(provider: AiProvider, enteredKey: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isTestingKey.value = true
            _keyTestMessage.value = null
            val keyToTest = enteredKey.trim().ifBlank { keyStore.getApiKey(provider).orEmpty() }
            if (keyToTest.isBlank()) {
                _isTestingKey.value = false
                _keyTestMessage.value = false to "Enter an API key first."
                return@launch
            }
            when (val res = app.whisperClient.validateApiKey(provider, keyToTest)) {
                is ApiResult.Success -> {
                    keyStore.saveApiKey(provider, keyToTest)
                    _hasSavedKeyMap.value = refreshSavedKeyMap()
                    _keyTestMessage.value = true to "${provider.displayName} key verified and encrypted!"
                    onSuccess()
                }
                is ApiResult.Failure -> {
                    _keyTestMessage.value = false to res.error.userMessage
                }
            }
            _isTestingKey.value = false
        }
    }

    fun clearApiKey(provider: AiProvider) {
        keyStore.clearApiKey(provider)
        _hasSavedKeyMap.value = refreshSavedKeyMap()
        _keyTestMessage.value = true to "${provider.displayName} key removed."
    }

    // In-app Playground dictation for direct testing
    fun updatePlaygroundText(text: String) {
        _inAppPlaygroundText.value = text
    }

    fun toggleInAppDictation() {
        if (app.wavRecorder.isRecording.value) {
            stopInAppDictation()
        } else {
            startInAppDictation()
        }
    }

    private fun startInAppDictation(retryCount: Int = 0) {
        val ctx = getApplication<Application>()
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            _inAppStatus.value = "Grant Microphone permission first."
            return
        }
        viewModelScope.launch {
            DictationStateBus.setExternalRecordingActive(true)
            val s = prefs.currentSettings()
            val autoSilenceMs = if (s.handsFreeAutoSend) 1350L else 0L
            val started = app.wavRecorder.startRecording(
                autoStopSilenceMs = autoSilenceMs,
                onSilencePause = {
                    if (app.wavRecorder.isRecording.value) {
                        stopInAppDictation()
                    }
                }
            )
            if (!started) {
                if (retryCount == 0) {
                    kotlinx.coroutines.delay(180L)
                    if (!app.wavRecorder.isRecording.value) {
                        startInAppDictation(retryCount = 1)
                    }
                } else {
                    DictationStateBus.setExternalRecordingActive(false)
                    _inAppStatus.value = "Could not open microphone."
                }
            } else {
                _inAppStatus.value = if (autoSilenceMs > 0L) {
                    "Listening — auto-stops on pause..."
                } else {
                    "Listening..."
                }
            }
        }
    }

    private fun stopInAppDictation() {
        viewModelScope.launch {
            _inAppStatus.value = "Stopping..."
            val recorded = app.wavRecorder.stopRecording()
            DictationStateBus.setExternalRecordingActive(false)
            if (recorded == null) {
                _inAppStatus.value = "No audio recorded."
                return@launch
            }
            val outcome = app.dictationPipeline.processAudio(
                audioFile = recorded.file,
                durationMs = recorded.durationMs,
                peakLevel = recorded.peakLevel,
                targetAppPackage = getApplication<Application>().packageName,
                targetAppLabel = "Shadow Flow Sandbox",
                onStatusUpdate = { _inAppStatus.value = it }
            )
            when (outcome) {
                is PipelineOutcome.ReadyToInsert -> {
                    val rawCmd = com.shadowflow.app.domain.VoiceCommandRouter.parse(outcome.rawTranscript, requireWakePrefix = true)
                    val finalCmd = com.shadowflow.app.domain.VoiceCommandRouter.parse(outcome.finalText, requireWakePrefix = true)
                    val cmd = when {
                        rawCmd != com.shadowflow.app.domain.VoiceAction.None &&
                            rawCmd !is com.shadowflow.app.domain.VoiceAction.DictateText -> rawCmd
                        finalCmd != com.shadowflow.app.domain.VoiceAction.None &&
                            finalCmd !is com.shadowflow.app.domain.VoiceAction.DictateText -> finalCmd
                        finalCmd is com.shadowflow.app.domain.VoiceAction.DictateText -> finalCmd
                        else -> rawCmd
                    }
                    when (cmd) {
                        is com.shadowflow.app.domain.VoiceAction.LockScreenBlocked -> {
                            _inAppStatus.value = "Android security blocks apps from unlocking screen PIN/password."
                            return@launch
                        }
                        is com.shadowflow.app.domain.VoiceAction.OpenTarget -> {
                            val ctx = getApplication<Application>()
                            val launched = if (cmd.appQuery.isNotBlank()) {
                                com.shadowflow.app.service.AppLauncherHelper.launchApp(ctx, cmd.appQuery)
                            } else {
                                null
                            }
                            _inAppStatus.value = if (launched != null) {
                                "Opened $launched"
                            } else {
                                "App '${cmd.appQuery}' not found on device."
                            }
                            return@launch
                        }
                        else -> {}
                    }
                    val textToAppend = if (cmd is com.shadowflow.app.domain.VoiceAction.DictateText) {
                        cmd.text
                    } else {
                        outcome.finalText
                    }
                    val prev = _inAppPlaygroundText.value
                    val sep = if (prev.isNotBlank() && !prev.endsWith(" ") && !prev.endsWith("\n")) " " else ""
                    _inAppPlaygroundText.value = prev + sep + textToAppend
                    _inAppStatus.value = "Transcribed (${outcome.detectedLanguage}, ${outcome.wordCount} words)"
                }
                is PipelineOutcome.FailedSavedAudio -> {
                    _inAppStatus.value = outcome.error.userMessage
                }
            }
        }
    }

    fun retryHistoryItem(item: DictationHistoryItem) {
        viewModelScope.launch {
            _inAppStatus.value = "Retrying saved audio..."
            val outcome = app.dictationPipeline.retryPendingItem(item) {
                _inAppStatus.value = it
            }
            _inAppStatus.value = when (outcome) {
                is PipelineOutcome.ReadyToInsert -> {
                    copyTextToClipboard(outcome.finalText)
                    "Retry succeeded! Copied to clipboard."
                }
                is PipelineOutcome.FailedSavedAudio -> outcome.error.userMessage
            }
        }
    }

    fun addDictionaryEntry(term: String, aliases: String) {
        val cleanTerm = term.trim()
        if (cleanTerm.isEmpty()) return
        viewModelScope.launch {
            val existing = db.dictionaryDao().getAll().firstOrNull {
                it.term.equals(cleanTerm, ignoreCase = true)
            }
            if (existing != null) {
                val mergedAliases = (existing.spokenAliases.split(",", ";") + aliases.split(",", ";"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy { it.lowercase() }
                    .joinToString(", ")
                db.dictionaryDao().insert(existing.copy(term = cleanTerm, spokenAliases = mergedAliases))
            } else {
                db.dictionaryDao().insert(
                    DictionaryEntry(term = cleanTerm, spokenAliases = aliases.trim())
                )
            }
        }
    }

    fun deleteDictionaryEntry(entry: DictionaryEntry) {
        viewModelScope.launch { db.dictionaryDao().delete(entry) }
    }

    fun addVoiceSnippet(trigger: String, expansion: String) {
        val t = trigger.trim()
        val e = expansion.trim()
        if (t.isEmpty() || e.isEmpty()) return
        viewModelScope.launch {
            val existing = db.snippetDao().getAll().firstOrNull {
                it.triggerPhrase.equals(t, ignoreCase = true)
            }
            if (existing != null) {
                db.snippetDao().insert(existing.copy(triggerPhrase = t, expansionText = e))
            } else {
                db.snippetDao().insert(VoiceSnippet(triggerPhrase = t, expansionText = e))
            }
        }
    }

    fun deleteVoiceSnippet(snippet: VoiceSnippet) {
        viewModelScope.launch { db.snippetDao().delete(snippet) }
    }

    fun deleteHistoryItem(item: DictationHistoryItem) {
        viewModelScope.launch {
            item.audioFilePath?.let { runCatching { File(it).delete() } }
            db.historyDao().deleteById(item.id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            history.value.forEach { item ->
                item.audioFilePath?.let { runCatching { File(it).delete() } }
            }
            db.historyDao().clearAll()
        }
    }

    fun copyTextToClipboard(text: String, showInAppFeedback: Boolean = false) {
        val ctx = getApplication<Application>()
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Shadow Flow", text))
        if (showInAppFeedback) {
            _inAppStatus.value = "Copied to clipboard!"
        }
    }

    fun undoLastInsert() {
        val rec = DictationStateBus.lastUndoRecord.value ?: return
        val ok = TextInsertionBridge.undoLastInsert(rec)
        _inAppStatus.value = if (ok) "Undid last insertion." else "Focus the target field first to undo."
    }

    private fun refreshSavedKeyMap(): Map<AiProvider, Boolean> {
        return AiProvider.entries.associateWith { keyStore.hasApiKey(it) }
    }

    private fun isAccessibilityServiceEnabled(context: Context): Boolean {
        return TextInsertionBridge.isServiceEnabled(context)
    }

    private fun startOfTodayMillis(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
