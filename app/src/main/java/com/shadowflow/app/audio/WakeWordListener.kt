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
        runOnMain {
            if (shouldRun) return@runOnMain
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                onAvailabilityError("Grant Microphone permission for Hey Shadow wake mode.")
                return@runOnMain
            }
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onAvailabilityError("Android Speech Services unavailable on this device. Use tap / Auto-Send Hands-Free.")
                return@runOnMain
            }
            shouldRun = true
            consecutiveErrors = 0
            startRecognitionCycle()
        }
    }

    fun pauseForWhisper() {
        runOnMain {
            shouldRun = false
            destroyRecognizer()
        }
    }

    fun stop() {
        runOnMain {
            shouldRun = false
            destroyRecognizer()
        }
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    private var consecutiveErrors = 0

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
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
            }
            isListeningActive = true
            sr.startListening(intent)
        } catch (_: Exception) {
            isListeningActive = false
            scheduleRestart(2000L)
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
                // Only act on complete utterances or explicit non-prefix commands once stabilized
                // so partial "Hey Shadow" never cuts off "WhatsApp par keyboard kholo".
                if (!isFinal && action is VoiceAction.StartDictation) {
                    return
                }
                if (isFinal) {
                    if (now - lastTriggerMs < 900L) return
                    lastTriggerMs = now
                    shouldRun = false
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
            consecutiveErrors++
            val delay = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    shouldRun = false
                    onAvailabilityError("Microphone permission denied.")
                    return
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 2200L
                SpeechRecognizer.ERROR_AUDIO,
                SpeechRecognizer.ERROR_CLIENT -> {
                    if (consecutiveErrors >= 5) {
                        shouldRun = false
                        onAvailabilityError("Speech recognition service paused due to mic error.")
                        return
                    }
                    2400L
                }
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> 3000L
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 950L
                else -> 1500L
            }
            scheduleRestart(delay)
        }

        override fun onResults(results: Bundle?) {
            isListeningActive = false
            consecutiveErrors = 0
            handleMatches(results, isFinal = true)
            if (shouldRun) {
                scheduleRestart(500L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            handleMatches(partialResults, isFinal = false)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
