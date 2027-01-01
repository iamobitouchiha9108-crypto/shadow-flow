package com.shadowflow.app.audio

import kotlin.math.sqrt

object AudioWaveformAnalyzer {

    /**
     * Computes normalized RMS energy in [0.0f, 1.0f] from a PCM 16-bit mono frame.
     */
    fun computeNormalizedRms(samples: ShortArray, length: Int): Float {
        if (length <= 0) return 0f
        var sumSq = 0.0
        for (i in 0 until length) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / length)
        // Speech typically ranges from ~400 to ~12000 RMS on 16-bit PCM.
        val normalized = ((rms - 120.0) / 7500.0).toFloat()
        return normalized.coerceIn(0f, 1f)
    }

    /**
     * Builds a standard 44-byte little-endian WAV header for 16-bit mono PCM audio.
     */
    fun buildWavHeader(pcmByteCount: Int, sampleRate: Int = 16000, channels: Int = 1, bitsPerSample: Int = 16): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val chunkSize = 36 + pcmByteCount

        return ByteArray(44).apply {
            // RIFF chunk descriptor
            this[0] = 'R'.code.toByte()
            this[1] = 'I'.code.toByte()
            this[2] = 'F'.code.toByte()
            this[3] = 'F'.code.toByte()
            writeIntLE(this, 4, chunkSize)
            this[8] = 'W'.code.toByte()
            this[9] = 'A'.code.toByte()
            this[10] = 'V'.code.toByte()
            this[11] = 'E'.code.toByte()

            // fmt sub-chunk
            this[12] = 'f'.code.toByte()
            this[13] = 'm'.code.toByte()
            this[14] = 't'.code.toByte()
            this[15] = ' '.code.toByte()
            writeIntLE(this, 16, 16) // Subchunk1Size for PCM
            writeShortLE(this, 20, 1) // AudioFormat = 1 (PCM)
            writeShortLE(this, 22, channels)
            writeIntLE(this, 24, sampleRate)
            writeIntLE(this, 28, byteRate)
            writeShortLE(this, 32, blockAlign)
            writeShortLE(this, 34, bitsPerSample)

            // data sub-chunk
            this[36] = 'd'.code.toByte()
            this[37] = 'a'.code.toByte()
            this[38] = 't'.code.toByte()
            this[39] = 'a'.code.toByte()
            writeIntLE(this, 40, pcmByteCount)
        }
    }

    private fun writeIntLE(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xFF).toByte()
        buffer[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buffer[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buffer[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xFF).toByte()
        buffer[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }
}
