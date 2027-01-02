package com.shadowflow.app.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.shadowflow.app.R
import com.shadowflow.app.ShadowFlowApp
import com.shadowflow.app.audio.WakeWordListener
import com.shadowflow.app.data.local.UserSettings
import com.shadowflow.app.data.model.BubbleVisibilityMode
import com.shadowflow.app.domain.LocalTranscriptCleaner
import com.shadowflow.app.domain.PipelineOutcome
import com.shadowflow.app.domain.SnippetExpander
import com.shadowflow.app.domain.VoiceAction
import com.shadowflow.app.domain.VoiceCommandRouter
import com.shadowflow.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.hypot

class OverlayBubbleService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var app: ShadowFlowApp
    private lateinit var windowManager: WindowManager
    private lateinit var overlayView: View
    private lateinit var layoutParams: WindowManager.LayoutParams
    private lateinit var wakeWordListener: WakeWordListener

    private lateinit var bubbleContainer: FrameLayout
    private lateinit var bubbleIcon: ImageView
    private lateinit var hudPill: LinearLayout
    private lateinit var waveformView: WaveformOverlayView
    private lateinit var hudStatusText: TextView
    private lateinit var modeChip: TextView
    private lateinit var btnUndo: ImageButton
    private lateinit var btnRetry: ImageButton
    private lateinit var btnCancel: ImageButton

    private var isAddedToWindow = false
    private var currentSettings = UserSettings()
    private var activeProcessJob: Job? = null
    private var autoDismissRunnable: Runnable? = null

    private var touchSlop = 16
    private var isHoldToTalk = false
    private var isDragging = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var startParamX = 0
    private var startParamY = 0
    private var longPressRunnable: Runnable? = null
    private var lastTapMs = 0L

    private var lastAnchorRightBubbleX: Int? = null

    override fun onCreate() {
        super.onCreate()
        app = application as ShadowFlowApp
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        wakeWordListener = WakeWordListener(
            context = this,
            onVoiceAction = { action, _ -> handleVoiceAction(action) },
            onAvailabilityError = { err ->
                serviceScope.launch {
                    app.preferencesRepository.setWakeWordEnabled(false)
                }
                Toast.makeText(this, err, Toast.LENGTH_LONG).show()
            }
        )

        DictationStateBus.registerWakePauseHandler { externalRecording ->
            mainHandler.post {
                if (externalRecording) {
                    wakeWordListener.pauseForWhisper()
                    promoteForeground(isRecording = false)
                } else {
                    syncWakeListenerState()
                }
            }
        }

        createNotificationChannel()
        promoteForeground(isRecording = false)
        if (DictationStateBus.pendingOverlayStop) {
            DictationStateBus.pendingOverlayStop = false
            stopSelf()
            return
        }
        initOverlayViews()
        observeState()
        DictationStateBus.setOverlayRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteForeground(isRecording = app.wavRecorder.isRecording.value)
        when (intent?.action) {
            ACTION_STOP -> {
                DictationStateBus.pendingOverlayStop = false
                wakeWordListener.stop()
                app.wavRecorder.cancelRecording()
                activeProcessJob?.cancel()
                CoroutineScope(Dispatchers.IO).launch {
                    app.preferencesRepository.setBubbleServiceEnabled(false)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UNDO -> {
                performUndo()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        DictationStateBus.registerWakePauseHandler(null)
        DictationStateBus.setOverlayRunning(false)
        wakeWordListener.stop()
        app.wavRecorder.cancelRecording()
        activeProcessJob?.cancel()
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        longPressRunnable?.let { mainHandler.removeCallbacks(it) }
        removeOverlayIfPresent()
        serviceScope.cancel()
        super.onDestroy()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun initOverlayViews() {
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_bubble, null)
        bubbleContainer = overlayView.findViewById(R.id.bubbleContainer)
        bubbleIcon = overlayView.findViewById(R.id.bubbleIcon)
        hudPill = overlayView.findViewById(R.id.hudPill)
        waveformView = overlayView.findViewById(R.id.waveformView)
        hudStatusText = overlayView.findViewById(R.id.hudStatusText)
        modeChip = overlayView.findViewById(R.id.modeChip)
        btnUndo = overlayView.findViewById(R.id.btnUndo)
        btnRetry = overlayView.findViewById(R.id.btnRetry)
        btnCancel = overlayView.findViewById(R.id.btnCancel)

        val windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = currentSettings.bubbleX
            y = currentSettings.bubbleY
        }

        bubbleContainer.setOnTouchListener { _, event ->
            handleBubbleTouch(event)
            true
        }

        modeChip.setOnClickListener {
            serviceScope.launch {
                val nextMode = currentSettings.dictationMode.nextNonTranslate()
                app.preferencesRepository.setDictationMode(nextMode)
                vibrateLight()
            }
        }

        modeChip.setOnLongClickListener {
            serviceScope.launch {
                val nextLang = currentSettings.speechLanguage.next()
                app.preferencesRepository.setSpeechLanguage(nextLang)
                vibrateLight()
                Toast.makeText(
                    this@OverlayBubbleService,
                    "Speech language: ${nextLang.displayName}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            true
        }

        btnUndo.setOnClickListener { performUndo() }

        btnRetry.setOnClickListener {
            val state = DictationStateBus.bubbleUiState.value
            if (state is BubbleUiState.Error && state.pendingHistoryId != null) {
                retryPending(state.pendingHistoryId)
            }
        }

        btnCancel.setOnClickListener {
            activeProcessJob?.cancel()
            activeProcessJob = null
            if (app.wavRecorder.isRecording.value) {
                app.wavRecorder.cancelRecording()
            }
            if (currentSettings.handsFreeContinuous) {
                serviceScope.launch { app.preferencesRepository.setHandsFreeContinuous(false) }
            }
            DictationStateBus.setBubbleUiState(BubbleUiState.Idle)
            syncWakeListenerState()
        }
    }

    private fun handleBubbleTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startParamX = layoutParams.x
                startParamY = layoutParams.y
                isDragging = false
                isHoldToTalk = false

                longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                val uiState = DictationStateBus.bubbleUiState.value
                if (uiState !is BubbleUiState.Recording && uiState !is BubbleUiState.Processing) {
                    longPressRunnable = Runnable {
                        if (!isDragging) {
                            isHoldToTalk = true
                            vibrateLight()
                            startVoiceCapture(isHold = true)
                        }
                    }.also {
                        mainHandler.postDelayed(it, HOLD_TO_TALK_THRESHOLD_MS)
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!isHoldToTalk && !isDragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                    isDragging = true
                    longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                }
                if (isDragging && isAddedToWindow) {
                    val metrics = resources.displayMetrics
                    val activeW = overlayView.width.coerceAtLeast(bubbleContainer.width)
                    val activeH = overlayView.height.coerceAtLeast(bubbleContainer.height)
                    val maxX = (metrics.widthPixels - activeW).coerceAtLeast(0)
                    val maxY = (metrics.heightPixels - activeH).coerceAtLeast(0)
                    layoutParams.x = (startParamX + dx.toInt()).coerceIn(0, maxX)
                    layoutParams.y = (startParamY + dy.toInt()).coerceIn(0, maxY)
                    lastAnchorRightBubbleX = null
                    runCatching { windowManager.updateViewLayout(overlayView, layoutParams) }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                longPressRunnable = null

                if (isDragging) {
                    isDragging = false
                    lastAnchorRightBubbleX = null
                    val savedX = layoutParams.x
                    val savedY = layoutParams.y
                    serviceScope.launch {
                        app.preferencesRepository.saveBubblePosition(savedX, savedY)
                    }
                    return
                }

                if (isHoldToTalk) {
                    isHoldToTalk = false
                    if (app.wavRecorder.isRecording.value) {
                        stopVoiceCaptureAndProcess()
                    }
                    return
                }

                onBubbleTapped()
            }
        }
    }

    private fun onBubbleTapped() {
        val now = System.currentTimeMillis()
        val isDoubleTap = now - lastTapMs <= DOUBLE_TAP_MS
        lastTapMs = now

        if (isDoubleTap) {
            serviceScope.launch {
                val nextContinuous = !currentSettings.handsFreeContinuous
                app.preferencesRepository.setHandsFreeContinuous(nextContinuous)
                vibrateLight()
                if (nextContinuous) {
                    Toast.makeText(this@OverlayBubbleService, "Hands-Free Loop ON", Toast.LENGTH_SHORT).show()
                    if (!app.wavRecorder.isRecording.value) {
                        startVoiceCapture(isHold = false)
                    }
                } else {
                    Toast.makeText(this@OverlayBubbleService, "Hands-Free Loop OFF", Toast.LENGTH_SHORT).show()
                    if (app.wavRecorder.isRecording.value) {
                        stopVoiceCaptureAndProcess()
                    }
                }
            }
            return
        }

        when (val state = DictationStateBus.bubbleUiState.value) {
            is BubbleUiState.Recording -> {
                stopVoiceCaptureAndProcess()
            }
            is BubbleUiState.Processing -> {
                // Already processing; ignore stray tap
            }
            is BubbleUiState.Error -> {
                if (state.canRetry && state.pendingHistoryId != null) {
                    retryPending(state.pendingHistoryId)
                } else {
                    startVoiceCapture(isHold = false)
                }
            }
            else -> {
                startVoiceCapture(isHold = false)
            }
        }
    }

    private fun startVoiceCapture(isHold: Boolean, retryCount: Int = 0) {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            DictationStateBus.setBubbleUiState(
                BubbleUiState.Error("Mic permission required — enable in Shadow Flow", canRetry = false)
            )
            Toast.makeText(this, "Grant Microphone permission in Shadow Flow first.", Toast.LENGTH_SHORT).show()
            return
        }

        if (DictationStateBus.isPasswordFocused.value) {
            DictationStateBus.setBubbleUiState(BubbleUiState.PasswordBlocked)
            scheduleAutoIdle(3200L)
            return
        }

        wakeWordListener.pauseForWhisper()
        promoteForeground(isRecording = true)

        val autoSilenceMs = if (!isHold && (currentSettings.handsFreeAutoSend || currentSettings.handsFreeContinuous)) {
            HANDS_FREE_SILENCE_STOP_MS
        } else {
            0L
        }

        val started = app.wavRecorder.startRecording(
            autoStopSilenceMs = autoSilenceMs,
            onSilencePause = {
                if (app.wavRecorder.isRecording.value) {
                    stopVoiceCaptureAndProcess()
                }
            }
        )

        if (!started) {
            if (retryCount == 0) {
                serviceScope.launch {
                    delay(180L)
                    if (!app.wavRecorder.isRecording.value) {
                        startVoiceCapture(isHold = isHold, retryCount = 1)
                    }
                }
                return
            }
            promoteForeground(isRecording = false)
            DictationStateBus.setBubbleUiState(
                BubbleUiState.Error("Microphone is busy or unavailable.", canRetry = false)
            )
            scheduleAutoIdle(3500L)
            syncWakeListenerState()
            return
        }
        vibrateLight()
        DictationStateBus.setBubbleUiState(BubbleUiState.Recording(isHoldToTalk = isHold))
    }

    private fun stopVoiceCaptureAndProcess() {
        activeProcessJob?.cancel()
        activeProcessJob = serviceScope.launch {
            DictationStateBus.setBubbleUiState(BubbleUiState.Processing("Stopping mic..."))
            val recorded = app.wavRecorder.stopRecording()
            promoteForeground(isRecording = false)

            if (recorded == null) {
                DictationStateBus.setBubbleUiState(
                    BubbleUiState.Error("No audio captured.", canRetry = false)
                )
                scheduleAutoIdle(3000L)
                syncWakeListenerState()
                return@launch
            }

            val targetPkg = DictationStateBus.activeTargetPackage.value
            val targetLabel = DictationStateBus.activeTargetLabel.value

            val outcome = app.dictationPipeline.processAudio(
                audioFile = recorded.file,
                durationMs = recorded.durationMs,
                peakLevel = recorded.peakLevel,
                targetAppPackage = targetPkg,
                targetAppLabel = targetLabel,
                onStatusUpdate = { status ->
                    DictationStateBus.setBubbleUiState(BubbleUiState.Processing(status))
                }
            )
            handlePipelineOutcome(outcome)
        }
    }

    private fun handleVoiceAction(action: VoiceAction) {
        serviceScope.launch {
            when (action) {
                is VoiceAction.None -> syncWakeListenerState()

                is VoiceAction.LockScreenBlocked -> {
                    val msg = "Android security blocks apps from unlocking screen PIN/password."
                    Toast.makeText(this@OverlayBubbleService, msg, Toast.LENGTH_LONG).show()
                    DictationStateBus.setBubbleUiState(BubbleUiState.Error(msg, canRetry = false))
                    scheduleAutoIdle(4500L)
                    syncWakeListenerState()
                }

                is VoiceAction.StopHandsFree -> {
                    if (app.wavRecorder.isRecording.value) {
                        app.wavRecorder.cancelRecording()
                    }
                    app.preferencesRepository.setHandsFreeContinuous(false)
                    DictationStateBus.setBubbleUiState(BubbleUiState.Idle)
                    Toast.makeText(this@OverlayBubbleService, "Hands-Free paused", Toast.LENGTH_SHORT).show()
                    syncWakeListenerState()
                }

                is VoiceAction.StartDictation -> {
                    vibrateLight()
                    startVoiceCapture(isHold = false)
                }

                is VoiceAction.OpenTarget -> {
                    vibrateLight()
                    var launchedLabel: String? = null
                    if (action.appQuery.isNotBlank()) {
                        launchedLabel = AppLauncherHelper.launchApp(this@OverlayBubbleService, action.appQuery)
                        if (launchedLabel == null) {
                            Toast.makeText(
                                this@OverlayBubbleService,
                                "App '${action.appQuery}' not found.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }

                    if (action.openKeyboard) {
                        var kbOpened = false
                        val attempts = if (launchedLabel != null) 3 else 1
                        for (i in 0 until attempts) {
                            delay(if (launchedLabel != null) 650L else 120L)
                            if (TextInsertionBridge.openKeyboardInActiveApp(this@OverlayBubbleService)) {
                                kbOpened = true
                                break
                            }
                        }
                        val info = when {
                            launchedLabel != null && kbOpened -> "$launchedLabel & keyboard ready"
                            launchedLabel != null && TextInsertionBridge.IS_DIRECT_IME_BUILD ->
                                "Opened $launchedLabel — tap chat box & 🌐 Shadow Flow"
                            launchedLabel != null -> "Opened $launchedLabel — tap field to type"
                            kbOpened -> "Keyboard focused"
                            else -> "Tap text field to open keyboard"
                        }
                        DictationStateBus.setBubbleUiState(BubbleUiState.Inserted(info, launchedLabel ?: "App", canUndo = false))
                        scheduleAutoIdle(3600L)
                    } else if (launchedLabel != null) {
                        DictationStateBus.setBubbleUiState(BubbleUiState.Inserted("Opened $launchedLabel", launchedLabel, canUndo = false))
                        scheduleAutoIdle(2800L)
                    }
                    syncWakeListenerState()
                }

                is VoiceAction.DictateText -> {
                    val outcome = app.dictationPipeline.processWakeCommandText(
                        rawText = action.text,
                        targetAppPackage = DictationStateBus.activeTargetPackage.value,
                        targetAppLabel = DictationStateBus.activeTargetLabel.value
                    )
                    when (outcome) {
                        is PipelineOutcome.ReadyToInsert -> {
                            if (outcome.finalText.isNotBlank()) {
                                insertTextDirectFromCommand(outcome.finalText, outcome.historyId)
                            }
                        }
                        is PipelineOutcome.FailedSavedAudio -> {
                            DictationStateBus.setBubbleUiState(
                                BubbleUiState.Error(outcome.error.userMessage, canRetry = false)
                            )
                            scheduleAutoIdle(4000L)
                        }
                    }
                    syncWakeListenerState()
                }
            }
        }
    }

    private suspend fun insertTextDirectFromCommand(text: String, historyId: Long? = null) {
        if (!TextInsertionBridge.isServiceConnected()) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Shadow Flow Dictation", text))
            if (historyId != null) app.dictationPipeline.markCopiedOnly(historyId)
            DictationStateBus.setBubbleUiState(
                BubbleUiState.CopiedToClipboard(text, TextInsertionBridge.FALLBACK_OFF_REASON)
            )
            scheduleAutoIdle(4500L)
            return
        }

        when (val res = TextInsertionBridge.insertText(text)) {
            is InsertionOutcome.Inserted -> {
                vibrateLight()
                DictationStateBus.setBubbleUiState(BubbleUiState.Inserted(text, res.appLabel, canUndo = true))
                scheduleAutoIdle(4000L)
            }
            is InsertionOutcome.PasswordFieldBlocked -> {
                DictationStateBus.setBubbleUiState(BubbleUiState.PasswordBlocked)
                scheduleAutoIdle(3500L)
            }
            else -> {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Shadow Flow Dictation", text))
                if (historyId != null) app.dictationPipeline.markCopiedOnly(historyId)
                DictationStateBus.setBubbleUiState(
                    BubbleUiState.CopiedToClipboard(text, "Copied to clipboard — tap field to paste")
                )
                scheduleAutoIdle(4500L)
            }
        }
    }

    private fun retryPending(historyId: Long) {
        activeProcessJob?.cancel()
        activeProcessJob = serviceScope.launch {
            val item = app.database.historyDao().getById(historyId)
            if (item == null) {
                DictationStateBus.setBubbleUiState(BubbleUiState.Idle)
                return@launch
            }
            DictationStateBus.setBubbleUiState(BubbleUiState.Processing("Retrying upload..."))
            val outcome = app.dictationPipeline.retryPendingItem(
                item = item,
                onStatusUpdate = { status ->
                    DictationStateBus.setBubbleUiState(BubbleUiState.Processing(status))
                }
            )
            handlePipelineOutcome(outcome)
        }
    }

    private suspend fun handlePipelineOutcome(outcome: PipelineOutcome) {
        when (outcome) {
            is PipelineOutcome.FailedSavedAudio -> {
                DictationStateBus.setBubbleUiState(
                    BubbleUiState.Error(
                        message = outcome.error.userMessage,
                        canRetry = outcome.audioFilePath != null,
                        pendingHistoryId = outcome.historyId
                    )
                )
                if (!outcome.error.retryable) {
                    scheduleAutoIdle(6000L)
                }
                syncWakeListenerState()
            }

            is PipelineOutcome.ReadyToInsert -> {
                // Check rawTranscript first so Translate/Formal modes cannot hide Hinglish voice commands,
                // while preserving cleaned/translated text for ordinary "Hey Shadow <sentence>" dictation.
                val rawCmd = VoiceCommandRouter.parse(outcome.rawTranscript, requireWakePrefix = true)
                val finalCmd = VoiceCommandRouter.parse(outcome.finalText, requireWakePrefix = true)
                val cmdAction = when {
                    rawCmd != VoiceAction.None && rawCmd !is VoiceAction.DictateText -> rawCmd
                    finalCmd != VoiceAction.None && finalCmd !is VoiceAction.DictateText -> finalCmd
                    finalCmd is VoiceAction.DictateText -> finalCmd
                    else -> rawCmd
                }
                if (cmdAction != VoiceAction.None && cmdAction !is VoiceAction.DictateText) {
                    handleVoiceAction(cmdAction)
                    return
                }

                val textToInsert = if (cmdAction is VoiceAction.DictateText) {
                    cmdAction.text
                } else {
                    outcome.finalText
                }

                if (!TextInsertionBridge.isServiceConnected()) {
                    copyToClipboardAndNotify(
                        historyId = outcome.historyId,
                        text = textToInsert,
                        reason = TextInsertionBridge.FALLBACK_OFF_REASON
                    )
                    syncWakeListenerState()
                    return
                }

                when (val insertResult = TextInsertionBridge.insertText(textToInsert)) {
                    is InsertionOutcome.Inserted -> {
                        vibrateLight()
                        DictationStateBus.setBubbleUiState(
                            BubbleUiState.Inserted(
                                preview = textToInsert,
                                appLabel = insertResult.appLabel,
                                canUndo = true
                            )
                        )
                        if (currentSettings.handsFreeContinuous) {
                            maybeContinueHandsFreeLoop()
                        } else {
                            scheduleAutoIdle(5500L)
                            syncWakeListenerState()
                        }
                    }
                    is InsertionOutcome.PasswordFieldBlocked -> {
                        DictationStateBus.setBubbleUiState(BubbleUiState.PasswordBlocked)
                        Toast.makeText(
                            this@OverlayBubbleService,
                            "Password field protected: Shadow Flow never inserts into passwords.",
                            Toast.LENGTH_LONG
                        ).show()
                        scheduleAutoIdle(4000L)
                        syncWakeListenerState()
                    }
                    is InsertionOutcome.Failed, null -> {
                        copyToClipboardAndNotify(
                            historyId = outcome.historyId,
                            text = textToInsert,
                            reason = "Copied to clipboard — tap field to paste"
                        )
                        syncWakeListenerState()
                    }
                }
            }
        }
    }

    private fun maybeContinueHandsFreeLoop() {
        if (!currentSettings.handsFreeContinuous ||
            !currentSettings.bubbleServiceEnabled ||
            DictationStateBus.isExternalRecording.value
        ) {
            syncWakeListenerState()
            return
        }
        serviceScope.launch {
            delay(500L)
            if (currentSettings.handsFreeContinuous &&
                !app.wavRecorder.isRecording.value &&
                !DictationStateBus.isExternalRecording.value
            ) {
                startVoiceCapture(isHold = false)
            }
        }
    }

    private suspend fun copyToClipboardAndNotify(historyId: Long, text: String, reason: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Shadow Flow Dictation", text))
        app.dictationPipeline.markCopiedOnly(historyId)
        DictationStateBus.setBubbleUiState(
            BubbleUiState.CopiedToClipboard(preview = text, reason = reason)
        )
        Toast.makeText(this, "Shadow Flow: $reason", Toast.LENGTH_LONG).show()
        scheduleAutoIdle(6500L)
    }

    private fun performUndo() {
        val record = DictationStateBus.lastUndoRecord.value ?: return
        val undone = TextInsertionBridge.undoLastInsert(record)
        if (undone) {
            vibrateLight()
            Toast.makeText(this, "Undid last dictation", Toast.LENGTH_SHORT).show()
            DictationStateBus.setBubbleUiState(BubbleUiState.Idle)
        } else {
            Toast.makeText(this, "Couldn't undo in this field", Toast.LENGTH_SHORT).show()
        }
    }

    private fun syncWakeListenerState() {
        val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (currentSettings.wakeWordEnabled &&
            currentSettings.bubbleServiceEnabled &&
            micGranted &&
            !app.wavRecorder.isRecording.value &&
            !currentSettings.handsFreeContinuous &&
            !DictationStateBus.isExternalRecording.value
        ) {
            if (isAddedToWindow) {
                promoteForeground(isRecording = true)
            }
            wakeWordListener.start()
        } else {
            wakeWordListener.stop()
            promoteForeground(isRecording = app.wavRecorder.isRecording.value)
        }
    }

    private fun observeState() {
        serviceScope.launch {
            app.preferencesRepository.settingsFlow.collect { settings ->
                val firstLoad = currentSettings.bubbleX != settings.bubbleX ||
                    currentSettings.bubbleY != settings.bubbleY
                val wakeChanged = currentSettings.wakeWordEnabled != settings.wakeWordEnabled
                currentSettings = settings
                if (!isDragging && firstLoad && !isAddedToWindow) {
                    layoutParams.x = settings.bubbleX
                    layoutParams.y = settings.bubbleY
                }
                modeChip.text = formatModeChipText(settings)
                if (wakeChanged) {
                    syncWakeListenerState()
                }
            }
        }

        serviceScope.launch {
            combine(
                app.preferencesRepository.settingsFlow,
                DictationStateBus.keyboardVisible,
                DictationStateBus.hasEditableFocus,
                DictationStateBus.bubbleUiState
            ) { settings, keyboardVisible, hasEditableFocus, uiState ->
                if (!settings.bubbleServiceEnabled || !Settings.canDrawOverlays(this@OverlayBubbleService)) {
                    return@combine false
                }
                val isBusyOrFeedback = uiState !is BubbleUiState.Idle
                when (settings.bubbleVisibilityMode) {
                    BubbleVisibilityMode.ALWAYS_ON -> true
                    BubbleVisibilityMode.WHEN_KEYBOARD_OPEN -> keyboardVisible || isBusyOrFeedback || settings.wakeWordEnabled || settings.handsFreeContinuous
                    BubbleVisibilityMode.WHEN_FIELD_FOCUSED -> hasEditableFocus || keyboardVisible || isBusyOrFeedback || settings.wakeWordEnabled || settings.handsFreeContinuous
                }
            }.collect { shouldShow ->
                if (shouldShow) addOverlayIfNeeded() else removeOverlayIfPresent()
            }
        }

        serviceScope.launch {
            DictationStateBus.bubbleUiState.collect { renderBubbleState(it) }
        }

        serviceScope.launch {
            app.wavRecorder.waveformBars.collect { bars ->
                if (DictationStateBus.bubbleUiState.value is BubbleUiState.Recording) {
                    waveformView.updateAmplitudes(bars)
                }
            }
        }

        serviceScope.launch {
            app.wavRecorder.elapsedMs.collect { elapsed ->
                val state = DictationStateBus.bubbleUiState.value
                if (state is BubbleUiState.Recording) {
                    val secs = elapsed / 1000
                    val mins = secs / 60
                    val rem = secs % 60
                    val prefix = when {
                        state.isHoldToTalk -> "Hold • "
                        currentSettings.handsFreeContinuous -> "Loop • "
                        currentSettings.handsFreeAutoSend -> "Auto • "
                        else -> ""
                    }
                    hudStatusText.text = String.format(java.util.Locale.US, "%s%d:%02d", prefix, mins, rem)
                }
            }
        }
    }

    private fun formatModeChipText(settings: UserSettings): String {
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

    private fun renderBubbleState(state: BubbleUiState) {
        modeChip.text = formatModeChipText(currentSettings)
        when (state) {
            is BubbleUiState.Idle -> {
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_idle)
                bubbleIcon.setImageResource(R.drawable.ic_mic_wave)
                hudPill.visibility = View.GONE
                waveformView.visibility = View.GONE
                btnUndo.visibility = View.GONE
                btnRetry.visibility = View.GONE
            }
            is BubbleUiState.Recording -> {
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_recording)
                bubbleIcon.setImageResource(R.drawable.ic_mic_wave)
                hudPill.visibility = View.VISIBLE
                waveformView.visibility = View.VISIBLE
                btnUndo.visibility = View.GONE
                btnRetry.visibility = View.GONE
                hudStatusText.text = when {
                    state.isHoldToTalk -> "Release to type"
                    currentSettings.handsFreeContinuous -> "Hands-Free Loop..."
                    currentSettings.handsFreeAutoSend -> "Speak — auto-types on pause"
                    else -> "Listening..."
                }
            }
            is BubbleUiState.Processing -> {
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_processing)
                bubbleIcon.setImageResource(R.drawable.ic_mic_wave)
                hudPill.visibility = View.VISIBLE
                waveformView.visibility = View.GONE
                btnUndo.visibility = View.GONE
                btnRetry.visibility = View.GONE
                hudStatusText.text = state.status
            }
            is BubbleUiState.Inserted -> {
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_idle)
                bubbleIcon.setImageResource(R.drawable.ic_mic_wave)
                hudPill.visibility = View.VISIBLE
                waveformView.visibility = View.GONE
                btnUndo.visibility = if (state.canUndo) View.VISIBLE else View.GONE
                btnRetry.visibility = View.GONE
                hudStatusText.text = "Inserted • ${state.preview.take(28)}"
            }
            is BubbleUiState.CopiedToClipboard -> {
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_idle)
                bubbleIcon.setImageResource(R.drawable.ic_mic_wave)
                hudPill.visibility = View.VISIBLE
                waveformView.visibility = View.GONE
                btnUndo.visibility = View.GONE
                btnRetry.visibility = View.GONE
                hudStatusText.text = state.reason
            }
            is BubbleUiState.PasswordBlocked -> {
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_locked)
                bubbleIcon.setImageResource(R.drawable.ic_lock)
                hudPill.visibility = View.VISIBLE
                waveformView.visibility = View.GONE
                btnUndo.visibility = View.GONE
                btnRetry.visibility = View.GONE
                hudStatusText.text = "Password field protected"
            }
            is BubbleUiState.Error -> {
                bubbleContainer.setBackgroundResource(R.drawable.bg_bubble_error)
                bubbleIcon.setImageResource(R.drawable.ic_mic_wave)
                hudPill.visibility = View.VISIBLE
                waveformView.visibility = View.GONE
                btnUndo.visibility = View.GONE
                btnRetry.visibility = if (state.canRetry) View.VISIBLE else View.GONE
                hudStatusText.text = state.message
            }
        }
        updateHudSide()
    }

    private fun updateHudSide() {
        val root = overlayView as? LinearLayout ?: return
        val screenWidth = resources.displayMetrics.widthPixels
        val anchorX = lastAnchorRightBubbleX ?: layoutParams.x
        val onRightHalf = anchorX > screenWidth / 2
        val pillLp = hudPill.layoutParams as? LinearLayout.LayoutParams ?: return
        val density = resources.displayMetrics.density
        val gapPx = (8 * density).toInt()
        val bubbleFallbackWidth = (64 * density).toInt()

        if (onRightHalf) {
            if (root.indexOfChild(hudPill) != 0) {
                root.removeView(hudPill)
                root.addView(hudPill, 0)
            }
            pillLp.marginStart = 0
            pillLp.marginEnd = gapPx
        } else {
            if (root.indexOfChild(hudPill) != 1) {
                root.removeView(hudPill)
                root.addView(hudPill, 1)
            }
            pillLp.marginStart = gapPx
            pillLp.marginEnd = 0
        }
        hudPill.layoutParams = pillLp

        if (hudPill.visibility == View.VISIBLE) {
            if (onRightHalf) {
                if (lastAnchorRightBubbleX == null) {
                    lastAnchorRightBubbleX = layoutParams.x
                }
                val bubbleW = bubbleContainer.width.takeIf { it > 0 } ?: bubbleFallbackWidth
                val targetRightEdge = anchorX + bubbleW
                val widthSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                overlayView.measure(widthSpec, heightSpec)
                val totalW = overlayView.measuredWidth.coerceAtLeast(bubbleW)
                val maxLeft = (screenWidth - totalW).coerceAtLeast(0)
                layoutParams.x = (targetRightEdge - totalW).coerceIn(0, maxLeft)
            }
        } else if (lastAnchorRightBubbleX != null) {
            val bubbleW = bubbleContainer.width.takeIf { it > 0 } ?: bubbleFallbackWidth
            val maxLeft = (screenWidth - bubbleW).coerceAtLeast(0)
            layoutParams.x = lastAnchorRightBubbleX!!.coerceIn(0, maxLeft)
            lastAnchorRightBubbleX = null
        }

        if (isAddedToWindow) {
            runCatching { windowManager.updateViewLayout(overlayView, layoutParams) }
        }
    }

    private fun addOverlayIfNeeded() {
        if (isAddedToWindow || !Settings.canDrawOverlays(this)) return
        try {
            windowManager.addView(overlayView, layoutParams)
            isAddedToWindow = true
            if (currentSettings.wakeWordEnabled) {
                syncWakeListenerState()
            }
        } catch (_: Exception) {
        }
    }

    private fun removeOverlayIfPresent() {
        if (!isAddedToWindow) return
        try {
            windowManager.removeView(overlayView)
        } catch (_: Exception) {
        } finally {
            isAddedToWindow = false
        }
    }

    private fun scheduleAutoIdle(delayMs: Long) {
        autoDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        autoDismissRunnable = Runnable {
            if (DictationStateBus.bubbleUiState.value !is BubbleUiState.Recording &&
                DictationStateBus.bubbleUiState.value !is BubbleUiState.Processing
            ) {
                DictationStateBus.setBubbleUiState(BubbleUiState.Idle)
            }
        }.also {
            mainHandler.postDelayed(it, delayMs)
        }
    }

    // AGP 8.5 Lint falsely flags merged flavor manifests; foregroundServiceType="microphone|specialUse" is declared in src/main/AndroidManifest.xml.
    @SuppressLint("ForegroundServiceType")
    private fun promoteForeground(isRecording: Boolean) {
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val useMicFgs = isRecording && hasMic
        val notification = buildNotification(useMicFgs)
        val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (useMicFgs) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (useMicFgs) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, notification, fgType)
        } catch (_: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching {
                    ServiceCompat.startForeground(
                        this,
                        NOTIF_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                }
            } else {
                runCatching { startForeground(NOTIF_ID, notification) }
            }
        }
    }

    private fun buildNotification(isRecording: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayBubbleService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = when {
            app.wavRecorder.isRecording.value -> "Shadow Flow • Recording voice"
            currentSettings.wakeWordEnabled -> "Shadow Flow • Listening for \"Hey Shadow\""
            currentSettings.handsFreeContinuous -> "Shadow Flow • Hands-Free Loop Active"
            else -> "Shadow Flow Ready"
        }
        val body = when {
            app.wavRecorder.isRecording.value -> "Speak naturally — stops automatically on pause."
            currentSettings.wakeWordEnabled -> "Say \"Hey Shadow WhatsApp kholo\" or tap bubble."
            else -> "Tap bubble to speak or double-tap for Hands-Free Loop."
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic_wave)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(0, "Turn Off", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun vibrateLight() {
        if (!currentSettings.hapticFeedback) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(22L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createOneShot(22L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val ACTION_STOP = "com.shadowflow.app.action.STOP_OVERLAY"
        const val ACTION_UNDO = "com.shadowflow.app.action.UNDO_LAST"
        private const val CHANNEL_ID = "shadow_flow_dictation"
        private const val NOTIF_ID = 1001
        private const val HOLD_TO_TALK_THRESHOLD_MS = 260L
        private const val DOUBLE_TAP_MS = 350L
        private const val HANDS_FREE_SILENCE_STOP_MS = 1350L

        fun start(context: Context, fromForegroundUi: Boolean = false) {
            if (!Settings.canDrawOverlays(context)) return
            DictationStateBus.pendingOverlayStop = false
            if (DictationStateBus.isOverlayRunning.value) return
            val intent = Intent(context, OverlayBubbleService::class.java)
            if (fromForegroundUi) {
                try {
                    context.startService(intent)
                    return
                } catch (_: Exception) {
                }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            if (DictationStateBus.isOverlayRunning.value) {
                context.stopService(Intent(context, OverlayBubbleService::class.java))
            } else {
                DictationStateBus.pendingOverlayStop = true
            }
        }
    }
}
