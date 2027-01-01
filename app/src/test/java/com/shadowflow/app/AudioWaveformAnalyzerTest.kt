package com.shadowflow.app

import com.shadowflow.app.audio.AudioWaveformAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioWaveformAnalyzerTest {

    @Test
    fun `buildWavHeader writes valid 44-byte 16kHz mono PCM header`() {
        val pcmSize = 32000 // 1 second of 16kHz 16-bit mono
        val header = AudioWaveformAnalyzer.buildWavHeader(pcmSize)

        assertEquals(44, header.size)
        assertEquals("RIFF", String(header.copyOfRange(0, 4)))
        assertEquals("WAVE", String(header.copyOfRange(8, 12)))
        assertEquals("fmt ", String(header.copyOfRange(12, 16)))
        assertEquals("data", String(header.copyOfRange(36, 40)))

        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcmSize, bb.getInt(4))
        assertEquals(16, bb.getInt(16))
        assertEquals(1, bb.getShort(20).toInt()) // PCM
        assertEquals(1, bb.getShort(22).toInt()) // mono
        assertEquals(16000, bb.getInt(24)) // sample rate
        assertEquals(32000, bb.getInt(28)) // byte rate
        assertEquals(16, bb.getShort(34).toInt()) // bits per sample
        assertEquals(pcmSize, bb.getInt(40))
    }

    @Test
    fun `computeNormalizedRms returns 0 for silence and bounded positive for speech`() {
        val silence = ShortArray(512) { 0 }
        assertEquals(0f, AudioWaveformAnalyzer.computeNormalizedRms(silence, silence.size), 0.001f)

        val speech = ShortArray(512) { idx -> if (idx % 2 == 0) 4000 else -4000 }
        val level = AudioWaveformAnalyzer.computeNormalizedRms(speech, speech.size)
        assertTrue("Expected level in (0.3, 1.0], got $level", level in 0.3f..1.0f)
    }
}
