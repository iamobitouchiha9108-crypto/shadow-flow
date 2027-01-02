package com.shadowflow.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.shadowflow.app.R
import com.shadowflow.app.ShadowFlowApp
import com.shadowflow.app.data.local.UserSettings
import com.shadowflow.app.data.model.UndoRecord
import com.shadowflow.app.domain.PipelineOutcome
import com.shadowflow.app.domain.TextInsertionLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Play-Protect-friendly voice dictation InputMethodService (keyboard).
 * Uses Android's official InputConnection API to insert Hindi, English, and Hinglish text
 * directly into WhatsApp, Gmail, Chrome, or any app without requiring BIND_ACCESSIBILITY_SERVICE.
 */
class ShadowFlowInputMethodService : InputMethodService() {

    private val imeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var app: ShadowFlowApp

    private var imeMicButton: FrameLayout? = null
    private var imeMicIcon: ImageView? = null
    private var imeWaveform: WaveformOverlayView? = null
    private var imeStatusText: TextView? = null
    private var imeSubText: TextView? = null
    private var imeModeChip: TextView? = null
    private var imeRetryBtn: ImageButton? = null
    private var imeUndoBtn: TextView? = null

    private var currentSettings = UserSettings()
    private var activeEditorPassword = false
    private var currentPackage = ""
    private var isHoldToTalk = false
    private var holdRunnable: Runnable? = null
    private var processJob: Job? = null
    private var loopJob: Job? = null
    private var lastPendingHistoryId: Long? = null
    private var lastTapMs = 0L
    private var isInputViewVisible = false

    override fun onCreate() {
        super.onCreate()
        app = application as ShadowFlowApp
        instance = this
        DictationStateBus.setAccessibilityConnected(true)

        imeScope.launch {
            app.preferencesRepository.settingsFlow.collect { s ->
                currentSettings = s
                imeModeChip?.text = formatModeBadge(s)
            }
        }
        imeScope.launch {
            app.wavRecorder.waveformBars.collect { bars ->
                if (app.wavRecorder.isRecording.value) {
                    imeWaveform?.updateAmplitudes(bars)
                }
            }
        }
        imeScope.launch {
            app.wavRecorder.elapsedMs.collect { ms ->
                if (app.wavRecorder.isRecording.value) {
                    val s = ms / 1000
                    val prefix = when {
                        isHoldToTalk -> "Release to send • "
                        currentSettings.handsFreeContinuous -> "Loop • "
                        else -> "Listening • "
                    }
                    imeStatusText?.text = String.format(java.util.Locale.US, "%s%d:%02d", prefix, s / 60, s % 60)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.ime_shadow_flow, null)
        imeMicButton = view.findViewById(R.id.imeMicButton)
        imeMicIcon = view.findViewById(R.id.imeMicIcon)
        imeWaveform = view.findViewById(R.id.imeWaveform)
        imeStatusText = view.findViewById(R.id.imeStatusText)
        imeSubText = view.findViewById(R.id.imeSubText)
        imeModeChip = view.findViewById(R.id.imeModeChip)
        imeRetryBtn = view.findViewById(R.id.imeRetryBtn)
        imeUndoBtn = view.findViewById(R.id.imeUndoBtn)

        imeModeChip?.text = formatModeBadge(currentSettings)

        imeModeChip?.setOnClickListener {
            imeScope.launch {
                app.preferencesRepository.setDictationMode(currentSettings.dictationMode.nextNonTranslate())
            }
        }
        imeModeChip?.setOnLongClickListener {
            imeScope.launch {
                val next = currentSettings.speechLanguage.next()
                app.preferencesRepository.setSpeechLanguage(next)
                Toast.makeText(this@ShadowFlowInputMethodService, "Speech: ${next.displayName}", Toast.LENGTH_SHORT).show()
            }
            true
        }

        imeMicButton?.setOnTouchListener { _, event ->
            handleMicTouch(event)
            true
        }

        imeRetryBtn?.setOnClickListener {
            lastPendingHistoryId?.let { retryPending(it) }
        }

        view.findViewById<TextView>(R.id.imeSwitchBtn)?.setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
        }

        imeUndoBtn?.setOnClickListener {
            val rec = DictationStateBus.lastUndoRecord.value
            if (rec != null && undoLastInsert(rec)) {
                imeStatusText?.text = "Undid last dictation"
            } else {
                imeStatusText?.text = "Nothing to undo"
            }
        }

        view.findViewById<TextView>(R.id.imeSpaceBtn)?.setOnClickListener {
            currentInputConnection?.commitText(" ", 1)
        }

        view.findViewById<TextView>(R.id.imeBackspaceBtn)?.setOnClickListener {
            val ic = currentInputConnection ?: return@setOnClickListener
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                ic.commitText("", 1)
            } else {
                ic.deleteSurroundingText(1, 0)
            }
        }

        view.findViewById<TextView>(R.id.imeEnterBtn)?.setOnClickListener {
            val info = currentInputEditorInfo
            val imeOptions = info?.imeOptions ?: 0
            val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
            val action = imeOptions and EditorInfo.IME_MASK_ACTION
            val ic = currentInputConnection ?: return@setOnClickListener
            if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic.performEditorAction(action)
            } else {
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
        }

        refreshIdleUi()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isInputViewVisible = true
        currentPackage = info?.packageName.orEmpty()
        activeEditorPassword = info != null && TextInsertionLogic.isPasswordInput(false, info.inputType)
        DictationStateBus.updateWindowFocusState(
            keyboardVisible = true,
            hasEditableFocus = true,
            isPasswordFocused = activeEditorPassword,
            targetPackage = currentPackage,
            targetLabel = resolveAppLabel(currentPackage)
        )
        refreshIdleUi()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        isInputViewVisible = false
        loopJob?.cancel()
        DictationStateBus.setExternalRecordingActive(false)
        DictationStateBus.updateWindowFocusState(
            keyboardVisible = false,
            hasEditableFocus = false,
            isPasswordFocused = false,
            targetPackage = currentPackage,
            targetLabel = resolveAppLabel(currentPackage)
        )
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        isInputViewVisible = false
        holdRunnable?.let { mainHandler.removeCallbacks(it) }
        loopJob?.cancel()
        processJob?.cancel()
        app.wavRecorder.cancelRecording()
        DictationStateBus.setExternalRecordingActive(false)
        DictationStateBus.setAccessibilityConnected(false)
        imeScope.cancel()
        super.onDestroy()
    }

    fun insertDictatedText(text: String): InsertionOutcome {
        val clean = text.trim()
        if (clean.isEmpty()) return InsertionOutcome.Failed("Nothing to insert.")

        val info = currentInputEditorInfo
        if (info != null && TextInsertionLogic.isPasswordInput(false, info.inputType)) {
            return InsertionOutcome.PasswordFieldBlocked
        }
        val ic = currentInputConnection ?: return InsertionOutcome.Failed("Open a text field with Shadow Flow keyboard active.")

        val before = ic.getTextBeforeCursor(20, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(20, 0)?.toString().orEmpty()
        val needsLeadingSpace = before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            before.last() !in charArrayOf('(', '[', '"', '\'', '\n') &&
            clean.first() !in charArrayOf('.', ',', '!', '?', ':', ';', ')', ']', '"', '\'')
        val needsTrailingSpace = after.isNotEmpty() &&
            !after.first().isWhitespace() &&
            after.first() !in charArrayOf('.', ',', '!', '?', ':', ';', ')', ']', '\n')

        val slice = "${if (needsLeadingSpace) " " else ""}$clean${if (needsTrailingSpace) " " else ""}"
        val committed = ic.commitText(slice, 1)
        if (!committed) {
            return InsertionOutcome.Failed("Target field rejected input.")
        }

        val undo = UndoRecord(
            packageName = currentPackage,
            previousText = "",
            insertedText = slice,
            insertStart = 0,
            insertEnd = slice.length,
            usedClipboardPaste = true
        )
        DictationStateBus.setLastUndoRecord(undo)
        return InsertionOutcome.Inserted(undo, resolveAppLabel(currentPackage))
    }

    fun undoLastInsert(record: UndoRecord): Boolean {
        val ic = currentInputConnection ?: return false
        val info = currentInputEditorInfo
        if (info != null && TextInsertionLogic.isPasswordInput(false, info.inputType)) {
            return false
        }
        val len = record.insertedText.length
        if (len <= 0) return false
        val before = ic.getTextBeforeCursor(len + 8, 0)?.toString().orEmpty()
        return if (before.endsWith(record.insertedText)) {
            ic.deleteSurroundingText(len, 0)
            DictationStateBus.setLastUndoRecord(null)
            true
        } else if (before.trimEnd().endsWith(record.insertedText.trim())) {
            val trimmed = record.insertedText.trim()
            val trailingSpaces = before.length - before.trimEnd().length
            ic.deleteSurroundingText(trimmed.length + trailingSpaces, 0)
            DictationStateBus.setLastUndoRecord(null)
            true
        } else {
            false
        }
    }

    private fun handleMicTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isHoldToTalk = false
                holdRunnable?.let { mainHandler.removeCallbacks(it) }
                if (!app.wavRecorder.isRecording.value) {
                    holdRunnable = Runnable {
                        isHoldToTalk = true
                        startDictation()
                    }.also { mainHandler.postDelayed(it, 260L) }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                holdRunnable?.let { mainHandler.removeCallbacks(it) }
                holdRunnable = null
                if (isHoldToTalk) {
                    isHoldToTalk = false
                    if (app.wavRecorder.isRecording.value) {
                        stopAndProcess()
                    }
                    return
                }

                val now = System.currentTimeMillis()
                val isDoubleTap = now - lastTapMs <= 350L
                lastTapMs = now
                if (isDoubleTap) {
                    imeScope.launch {
                        val nextLoop = !currentSettings.handsFreeContinuous
                        app.preferencesRepository.setHandsFreeContinuous(nextLoop)
                        Toast.makeText(
                            this@ShadowFlowInputMethodService,
                            if (nextLoop) "Hands-Free Loop ON" else "Hands-Free Loop OFF",
                            Toast.LENGTH_SHORT
                        ).show()
                        if (nextLoop && !app.wavRecorder.isRecording.value) {
                            startDictation()
                        } else if (!nextLoop && app.wavRecorder.isRecording.value) {
                            stopAndProcess()
                        }
                    }
                    return
                }

                if (app.wavRecorder.isRecording.value) stopAndProcess() else startDictation()
            }
        }
    }

    private fun startDictation(retryCount: Int = 0) {
        loopJob?.cancel()
        if (activeEditorPassword) {
            imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_locked)
            imeMicIcon?.setImageResource(R.drawable.ic_lock)
            imeStatusText?.text = "Password field protected"
            imeSubText?.text = "Shadow Flow never dictates into passwords"
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            imeStatusText?.text = "Grant Mic permission in Shadow Flow"
            return
        }
        DictationStateBus.setExternalRecordingActive(true)
        val autoSilence = if (!isHoldToTalk && (currentSettings.handsFreeAutoSend || currentSettings.handsFreeContinuous)) {
            1350L
        } else {
            0L
        }
        val started = app.wavRecorder.startRecording(
            autoStopSilenceMs = autoSilence,
            onSilencePause = {
                if (app.wavRecorder.isRecording.value) {
                    stopAndProcess()
                }
            }
        )
        if (!started) {
            if (retryCount == 0) {
                imeScope.launch {
                    kotlinx.coroutines.delay(180L)
                    if (!app.wavRecorder.isRecording.value && isInputViewVisible) {
                        startDictation(retryCount = 1)
                    }
                }
                return
            }
            DictationStateBus.setExternalRecordingActive(false)
            imeStatusText?.text = "Microphone is busy"
            return
        }
        lastPendingHistoryId = null
        imeRetryBtn?.visibility = View.GONE
        imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_recording)
        imeMicIcon?.setImageResource(R.drawable.ic_stop)
        imeWaveform?.visibility = View.VISIBLE
        imeStatusText?.text = when {
            isHoldToTalk -> "Release to send..."
            currentSettings.handsFreeContinuous -> "Hands-Free Loop — speak now"
            currentSettings.handsFreeAutoSend -> "Speak — auto-types on pause"
            else -> "Listening..."
        }
        imeSubText?.text = "${currentSettings.dictationMode.displayName} • ${currentSettings.speechLanguage.shortLabel}"
    }

    private fun stopAndProcess() {
        processJob?.cancel()
        processJob = imeScope.launch {
            imeWaveform?.visibility = View.GONE
            imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_processing)
            imeMicIcon?.setImageResource(R.drawable.ic_mic_wave)
            imeStatusText?.text = "Transcribing..."
            val recorded = app.wavRecorder.stopRecording()
            DictationStateBus.setExternalRecordingActive(false)
            if (recorded == null) {
                refreshIdleUi("No audio captured")
                return@launch
            }
            val outcome = app.dictationPipeline.processAudio(
                audioFile = recorded.file,
                durationMs = recorded.durationMs,
                peakLevel = recorded.peakLevel,
                targetAppPackage = currentPackage,
                targetAppLabel = resolveAppLabel(currentPackage),
                onStatusUpdate = { status -> imeStatusText?.text = status }
            )
            handleOutcome(outcome)
        }
    }

    private fun retryPending(historyId: Long) {
        processJob?.cancel()
        processJob = imeScope.launch {
            val item = app.database.historyDao().getById(historyId)
            if (item == null) {
                refreshIdleUi("Saved recording unavailable")
                return@launch
            }
            imeRetryBtn?.visibility = View.GONE
            imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_processing)
            imeStatusText?.text = "Retrying upload..."
            val outcome = app.dictationPipeline.retryPendingItem(item) { status ->
                imeStatusText?.text = status
            }
            handleOutcome(outcome)
        }
    }

    private suspend fun handleOutcome(outcome: PipelineOutcome) {
        when (outcome) {
            is PipelineOutcome.FailedSavedAudio -> {
                lastPendingHistoryId = outcome.historyId
                imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_error)
                imeMicIcon?.setImageResource(R.drawable.ic_mic_wave)
                imeStatusText?.text = outcome.error.userMessage
                imeRetryBtn?.visibility = if (outcome.audioFilePath != null) View.VISIBLE else View.GONE
            }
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
                        refreshIdleUi("Android blocks screen PIN unlock")
                        imeSubText?.text = "Unlock once, then dictate in any app"
                        return
                    }
                    is com.shadowflow.app.domain.VoiceAction.StopHandsFree -> {
                        app.preferencesRepository.setHandsFreeContinuous(false)
                        refreshIdleUi("Hands-Free paused")
                        return
                    }
                    is com.shadowflow.app.domain.VoiceAction.StartDictation -> {
                        startDictation()
                        return
                    }
                    is com.shadowflow.app.domain.VoiceAction.OpenTarget -> {
                        val launched = if (cmd.appQuery.isNotBlank()) AppLauncherHelper.launchApp(this, cmd.appQuery) else null
                        refreshIdleUi(launched?.let { "Opened $it" } ?: "Tap a text field")
                        return
                    }
                    else -> {}
                }

                val textToInsert = if (cmd is com.shadowflow.app.domain.VoiceAction.DictateText) {
                    cmd.text
                } else {
                    outcome.finalText
                }

                when (val inserted = insertDictatedText(textToInsert)) {
                    is InsertionOutcome.Inserted -> {
                        refreshIdleUi("Inserted (${outcome.wordCount} words)")
                        imeSubText?.text = textToInsert.take(42)
                        if (currentSettings.handsFreeContinuous && isInputViewVisible) {
                            loopJob?.cancel()
                            loopJob = imeScope.launch {
                                kotlinx.coroutines.delay(450L)
                                if (currentSettings.handsFreeContinuous && isInputViewVisible && !app.wavRecorder.isRecording.value) {
                                    startDictation()
                                }
                            }
                        }
                    }
                    is InsertionOutcome.PasswordFieldBlocked -> {
                        imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_locked)
                        imeMicIcon?.setImageResource(R.drawable.ic_lock)
                        imeStatusText?.text = "Password field protected"
                    }
                    is InsertionOutcome.Failed -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Shadow Flow", textToInsert))
                        app.dictationPipeline.markCopiedOnly(outcome.historyId)
                        refreshIdleUi("Copied to clipboard")
                        Toast.makeText(this, "Shadow Flow: Copied to clipboard", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun refreshIdleUi(status: String? = null) {
        if (activeEditorPassword) {
            imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_locked)
            imeMicIcon?.setImageResource(R.drawable.ic_lock)
            imeWaveform?.visibility = View.GONE
            imeStatusText?.text = "Password field protected"
            imeSubText?.text = "Tap Keyboard to type your password"
            return
        }
        imeMicButton?.setBackgroundResource(R.drawable.bg_bubble_idle)
        imeMicIcon?.setImageResource(R.drawable.ic_mic_wave)
        imeWaveform?.visibility = View.GONE
        imeRetryBtn?.visibility = View.GONE
        imeStatusText?.text = status ?: "Tap or hold mic to dictate"
        imeSubText?.text = "Speech: ${currentSettings.speechLanguage.shortLabel} • Mode: ${currentSettings.dictationMode.shortLabel}"
    }

    private fun formatModeBadge(settings: UserSettings): String {
        return if (settings.dictationMode == com.shadowflow.app.data.model.DictationMode.TRANSLATE_TO_ENGLISH) {
            "Translating→EN"
        } else {
            val langBadge = when (settings.speechLanguage) {
                com.shadowflow.app.data.model.SpeechLanguage.AUTO -> settings.hinglishScript.shortLabel
                else -> settings.speechLanguage.shortLabel
            }
            "${settings.dictationMode.shortLabel} • $langBadge"
        }
    }

    private fun resolveAppLabel(pkg: String): String {
        return when (pkg) {
            "com.whatsapp" -> "WhatsApp"
            "com.whatsapp.w4b" -> "WhatsApp Business"
            "com.google.android.gm" -> "Gmail"
            "com.android.chrome" -> "Chrome"
            "org.telegram.messenger" -> "Telegram"
            "com.shadowflow.app" -> "Shadow Flow"
            "" -> "Current App"
            else -> pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    companion object {
        @Volatile
        var instance: ShadowFlowInputMethodService? = null
            private set
    }
}
