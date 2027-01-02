package com.shadowflow.app.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.shadowflow.app.domain.VoiceAction
import com.shadowflow.app.domain.VoiceCommandRouter

/**
 * Zero-API-token hands-free wake word listener using Android's system SpeechRecognizer.
 * Listens passively for "Hey Shadow ..." and invokes [onVoiceAction] without burning Groq/OpenAI tokens.
 */
class WakeWordListener(
    private val context: Context,
    private val onVoiceAction: (VoiceAction, String) -> Unit,
    private val onAvailabilityError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var shouldRun = false
    private var isListeningActive = false
    private var lastTriggerMs = 0L

    fun isSupported(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    fun start() {
        mainHandler.post {
            if (shouldRun) return@post
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                onAvailabilityError("Grant Microphone permission for Hey Shadow wake mode.")
                return@post
            }
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onAvailabilityError("Android Speech Services unavailable on this device. Use tap / Auto-Send Hands-Free.")
                return@post
            }
            shouldRun = true
            startRecognitionCycle()
        }
    }

    fun pauseForWhisper() {
        mainHandler.post {
            shouldRun = false
            destroyRecognizer()
        }
    }

    fun stop() {
        mainHandler.post {
            shouldRun = false
            destroyRecognizer()
        }
    }

    private fun startRecognitionCycle() {
        if (!shouldRun || isListeningActive) return

        destroyRecognizer()
        try {
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            sr.setRecognitionListener(listener)
            recognizer = sr

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            isListeningActive = true
            sr.startListening(intent)
        } catch (_: Exception) {
            isListeningActive = false
            scheduleRestart(1600L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (shouldRun) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private val restartRunnable = Runnable {
        startRecognitionCycle()
    }

    private fun destroyRecognizer() {
        mainHandler.removeCallbacks(restartRunnable)
        isListeningActive = false
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            recognizer = null
        }
    }

    private fun handleMatches(bundle: Bundle?, isFinal: Boolean) {
        val matches = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
        for (text in matches) {
            val action = VoiceCommandRouter.parse(text, requireWakePrefix = true)
            if (action != VoiceAction.None) {
                val now = System.currentTimeMillis()
                // Debounce duplicate partial+final fires within 1.5s
                if (!isFinal && action is VoiceAction.StartDictation && now - lastTriggerMs < 1500L) {
                    return
                }
                if (isFinal || action is VoiceAction.StartDictation || action is VoiceAction.OpenTarget || action is VoiceAction.LockScreenBlocked || action is VoiceAction.StopHandsFree) {
                    lastTriggerMs = now
                    destroyRecognizer()
                    onVoiceAction(action, text)
                    return
                }
            }
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            isListeningActive = false
        }

        override fun onError(error: Int) {
            isListeningActive = false
            val delay = when (error) {
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1600L
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    shouldRun = false
                    onAvailabilityError("Microphone permission denied.")
                    return
                }
                else -> 450L
            }
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            isListeningActive = false
            handleMatches(results, isFinal = true)
            if (shouldRun) {
                scheduleRestart(350L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            handleMatches(partialResults, isFinal = false)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
