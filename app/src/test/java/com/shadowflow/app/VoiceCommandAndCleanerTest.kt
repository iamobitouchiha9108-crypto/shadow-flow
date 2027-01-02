package com.shadowflow.app

import com.shadowflow.app.domain.LocalTranscriptCleaner
import com.shadowflow.app.domain.VoiceAction
import com.shadowflow.app.domain.VoiceCommandRouter
import org.junit.Assert.assertEquals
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
}
