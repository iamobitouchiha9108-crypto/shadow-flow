package com.shadowflow.app.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

data class RecordedAudio(
    val file: File,
    val durationMs: Long,
    val peakLevel: Float
)

/**
 * Records 16kHz mono 16-bit PCM WAV audio ONLY when explicitly started by user action.
 * Streams real-time normalized waveform amplitudes while recording.
 */
class WavRecorder(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _waveformBars = MutableStateFlow(List(BAR_COUNT) { 0f })
    val waveformBars: StateFlow<List<Float>> = _waveformBars.asStateFlow()

    private val _elapsedMs = MutableStateFlow(0L)
    val elapsedMs: StateFlow<Long> = _elapsedMs.asStateFlow()

    private var pcmStream: ByteArrayOutputStream? = null
    private var startTimeMs: Long = 0L
    private var peakEnergy: Float = 0f
    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    @SuppressLint("MissingPermission")
    fun startRecording(
        autoStopSilenceMs: Long = 0L,
        onSilencePause: (() -> Unit)? = null
    ): Boolean {
        if (_isRecording.value) return true

        val minBufSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE / 5 * 2)

        val record = createAudioRecord(minBufSize) ?: return false
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }

        audioRecord = record
        pcmStream = ByteArrayOutputStream(SAMPLE_RATE * 2 * 10)
        peakEnergy = 0f
        startTimeMs = System.currentTimeMillis()
        _elapsedMs.value = 0L
        _waveformBars.value = List(BAR_COUNT) { 0.08f }
        _isRecording.value = true

        try {
            record.startRecording()
        } catch (_: Exception) {
            cleanupRecorder()
            return false
        }

        recordJob = scope.launch {
            val shortBuf = ShortArray(FRAME_SAMPLES)
            val byteBuf = ByteArray(FRAME_SAMPLES * 2)
            val bars = ArrayDeque<Float>(BAR_COUNT).apply {
                repeat(BAR_COUNT) { addLast(0.08f) }
            }
            var speechMs = 0L
            var silenceStreakMs = 0L
            var silenceTriggered = false
            var ambientBaseline = 0.012f
            val frameMs = (FRAME_SAMPLES * 1000L) / SAMPLE_RATE

            while (isActive && _isRecording.value) {
                val read = try {
                    record.read(shortBuf, 0, shortBuf.size)
                } catch (_: Exception) {
                    -1
                }
                if (read < 0) {
                    break
                }
                if (read == 0) {
                    kotlinx.coroutines.delay(10L)
                    continue
                }

                var bIdx = 0
                for (i in 0 until read) {
                    val s = shortBuf[i].toInt()
                    byteBuf[bIdx++] = (s and 0xFF).toByte()
                    byteBuf[bIdx++] = ((s ushr 8) and 0xFF).toByte()
                }
                synchronized(this@WavRecorder) {
                    pcmStream?.write(byteBuf, 0, read * 2)
                }

                val level = AudioWaveformAnalyzer.computeNormalizedRms(shortBuf, read)
                if (level > peakEnergy) peakEnergy = level

                if (level < 0.055f) {
                    ambientBaseline = ambientBaseline * 0.88f + level * 0.12f
                }
                val speechThreshold = (ambientBaseline * 1.9f).coerceIn(0.018f, 0.085f)

                if (level >= speechThreshold) {
                    speechMs += frameMs
                    silenceStreakMs = 0L
                } else if (speechMs >= 250L) {
                    silenceStreakMs += frameMs
                }

                bars.removeFirst()
                bars.addLast(level.coerceAtLeast(0.06f))
                _waveformBars.value = bars.toList()
                val elapsedNow = System.currentTimeMillis() - startTimeMs
                _elapsedMs.value = elapsedNow

                if (elapsedNow >= MAX_RECORDING_MS) {
                    silenceTriggered = true
                    onSilencePause?.let { cb -> mainHandler.post(cb) }
                    break
                }

                if (autoStopSilenceMs > 0L &&
                    !silenceTriggered &&
                    speechMs >= 280L &&
                    silenceStreakMs >= autoStopSilenceMs
                ) {
                    silenceTriggered = true
                    onSilencePause?.let { cb -> mainHandler.post(cb) }
                    break
                }
            }
        }
        return true
    }

    suspend fun stopRecording(): RecordedAudio? {
        if (!_isRecording.value) return null
        _isRecording.value = false
        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
        } catch (_: Exception) {
        }
        recordJob?.join()
        recordJob = null

        val duration = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
        val pcmBytes: ByteArray = synchronized(this) {
            pcmStream?.toByteArray() ?: ByteArray(0)
        }
        cleanupRecorder()

        if (pcmBytes.isEmpty()) return null

        val dir = File(context.filesDir, "pending_audio").apply { mkdirs() }
        val outFile = File(dir, "dictation_${System.currentTimeMillis()}.wav")
        val header = AudioWaveformAnalyzer.buildWavHeader(pcmBytes.size, SAMPLE_RATE, 1, 16)
        FileOutputStream(outFile).use { fos ->
            fos.write(header)
            fos.write(pcmBytes)
        }
        return RecordedAudio(file = outFile, durationMs = duration, peakLevel = peakEnergy)
    }

    fun cancelRecording() {
        _isRecording.value = false
        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
        } catch (_: Exception) {
        }
        recordJob?.cancel()
        recordJob = null
        cleanupRecorder()
    }

    private fun cleanupRecorder() {
        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (_: Exception) {
        } finally {
            synchronized(this) {
                audioRecord = null
                pcmStream = null
            }
            _waveformBars.value = List(BAR_COUNT) { 0f }
            _elapsedMs.value = 0L
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferSize: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            try {
                val rec = AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    return rec
                }
                rec.release()
            } catch (_: Exception) {
            }
        }
        return null
    }

    companion object {
        const val SAMPLE_RATE = 16000
        private const val FRAME_SAMPLES = 512 // ~32ms frames at 16kHz
        const val BAR_COUNT = 24
        private const val MAX_RECORDING_MS = 180_000L
    }
}
