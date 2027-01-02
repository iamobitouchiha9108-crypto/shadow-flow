package com.shadowflow.app

import com.shadowflow.app.domain.LocalTranscriptCleaner
import com.shadowflow.app.domain.VoiceAction
import com.shadowflow.app.domain.VoiceCommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandAndCleanerTest {

    @Test
    fun `hey shadow screen lock password request returns LockScreenBlocked`() {
        val action = VoiceCommandRouter.parse("hey shadow mara password khol do screen ka", requireWakePrefix = true)
        assertEquals(VoiceAction.LockScreenBlocked, action)
    }

    @Test
    fun `hey shadow whatsapp keyboard command resolves OpenTarget with openKeyboard true`() {
        val action1 = VoiceCommandRouter.parse("hey shadow whatapp per keywords kholo", requireWakePrefix = true)
        assertTrue(action1 is VoiceAction.OpenTarget)
        val open1 = action1 as VoiceAction.OpenTarget
        assertEquals("whatapp", open1.appQuery)
        assertTrue(open1.openKeyboard)

        val action2 = VoiceCommandRouter.parse("Hey Shadow, WhatsApp par keyboard kholo", requireWakePrefix = true)
        assertTrue(action2 is VoiceAction.OpenTarget)
        val open2 = action2 as VoiceAction.OpenTarget
        assertEquals("whatsapp", open2.appQuery)
        assertTrue(open2.openKeyboard)
    }

    @Test
    fun `hey shadow open app without keyboard resolves OpenTarget with openKeyboard false`() {
        val action = VoiceCommandRouter.parse("hey shadow chrome kholo", requireWakePrefix = true)
        assertTrue(action is VoiceAction.OpenTarget)
        val open = action as VoiceAction.OpenTarget
        assertEquals("chrome", open.appQuery)
        assertEquals(false, open.openKeyboard)
    }

    @Test
    fun `hey shadow dictation strips wake prefix cleanly`() {
        val action = VoiceCommandRouter.parse("Hey Shadow aaj 5 baje office me milte hain", requireWakePrefix = true)
        assertEquals(VoiceAction.DictateText("aaj 5 baje office me milte hain"), action)

        val wakeOnly = VoiceCommandRouter.parse("Hey Shadow", requireWakePrefix = true)
        assertEquals(VoiceAction.StartDictation, wakeOnly)

        val stop = VoiceCommandRouter.parse("Hey Shadow band karo", requireWakePrefix = true)
        assertEquals(VoiceAction.StopHandsFree, stop)
    }

    @Test
    fun `local cleaner strips fillers while protecting Hinglish aa raha`() {
        val cleaned = LocalTranscriptCleaner.cleanLocally("Um, main aa raha hoon, uh aa please wait hmm.")
        assertEquals("Main aa raha hoon, please wait.", cleaned)
    }

    @Test
    fun `whisper punctuation and Devanagari Hey Shadow commands parse cleanly`() {
        val punctuated = VoiceCommandRouter.parse("Hey, Shadow. WhatsApp kholo.", requireWakePrefix = true)
        assertTrue(punctuated is VoiceAction.OpenTarget)
        assertEquals("whatsapp", (punctuated as VoiceAction.OpenTarget).appQuery)

        val devanagariKb = VoiceCommandRouter.parse("हे शैडो व्हाट्सएप पर कीबोर्ड खोलो", requireWakePrefix = true)
        assertTrue(devanagariKb is VoiceAction.OpenTarget)
        assertEquals("whatsapp", (devanagariKb as VoiceAction.OpenTarget).appQuery)
        assertTrue(devanagariKb.openKeyboard)

        val devanagariLock = VoiceCommandRouter.parse("शैडो स्क्रीन का पासवर्ड खोल दो", requireWakePrefix = true)
        assertEquals(VoiceAction.LockScreenBlocked, devanagariLock)

        val devanagariStop = VoiceCommandRouter.parse("हे शैडो बंद करो", requireWakePrefix = true)
        assertEquals(VoiceAction.StopHandsFree, devanagariStop)
    }

    @Test
    fun `ErrorMapper handles JSON null error message without returning literal null`() {
        val err = com.shadowflow.app.data.remote.ErrorMapper.fromHttpStatus(
            "Groq",
            400,
            """{"error":{"message":null}}"""
        )
        assertFalse(err.userMessage.contains(": null"))
    }

    @Test
    fun `HinglishTransliterator converts Devanagari Hinglish verbatim and detects English translation`() {
        val converted = com.shadowflow.app.domain.HinglishTransliterator.toRomanHinglish(
            "अभी भी प्रॉपर्ली वर्क नहीं कर रहा है, मैं हिंग्लिश में बोल रहा हूँ तो वो इंग्लिश में कर रहा है।"
        )
        assertEquals(
            "abhi bhi properly work nahi kar raha hai, main Hinglish me bol raha hu to wo English me kar raha hai.",
            converted
        )

        val ditto = com.shadowflow.app.domain.HinglishTransliterator.toRomanHinglish(
            "डिटो सेम टू सेम व्हाट्सएप पर कीबोर्ड खोलो"
        )
        assertEquals("ditto same to same WhatsApp par keyboard kholo", ditto)

        assertTrue(
            com.shadowflow.app.domain.HinglishTransliterator.looksLikeUnauthorizedEnglishTranslation(
                "मैं हिंग्लिश में बोल रहा हूँ तो वो इंग्लिश में कर रहा है",
                "I am speaking in Hinglish so it is doing it in English"
            )
        )
        assertFalse(
            com.shadowflow.app.domain.HinglishTransliterator.looksLikeUnauthorizedEnglishTranslation(
                "मैं हिंग्लिश में बोल रहा हूँ तो वो इंग्लिश में कर रहा है",
                "main Hinglish me bol raha hu to wo English me kar raha hai"
            )
        )
    }
}
