package com.shadowflow.app

import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.VoiceSnippet
import com.shadowflow.app.data.remote.PromptBuilder
import com.shadowflow.app.domain.SnippetExpander
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptAndSnippetTest {

    @Test
    fun `PromptBuilder respects Hinglish Roman vs Devanagari and Translate rules`() {
        val romanPrompt = PromptBuilder.buildCleanupSystemPrompt(
            mode = DictationMode.CLEAN,
            hinglishScript = HinglishScript.ROMAN,
            detectedLanguage = "hi",
            dictionary = listOf(DictionaryEntry(term = "Shadow Flow")),
            snippets = listOf(VoiceSnippet(triggerPhrase = "my email", expansionText = "user@example.com"))
        )
        assertTrue(romanPrompt.contains("Roman script"))
        assertTrue(romanPrompt.contains("Shadow Flow"))
        assertTrue(romanPrompt.contains("user@example.com"))
        assertTrue(romanPrompt.contains("Never invent facts"))

        val devPrompt = PromptBuilder.buildCleanupSystemPrompt(
            mode = DictationMode.FORMAL,
            hinglishScript = HinglishScript.DEVANAGARI,
            detectedLanguage = "hi",
            dictionary = emptyList(),
            snippets = emptyList()
        )
        assertTrue(devPrompt.contains("Devanagari"))
        assertTrue(devPrompt.contains("professional tone"))

        val translatePrompt = PromptBuilder.buildCleanupSystemPrompt(
            mode = DictationMode.TRANSLATE_TO_ENGLISH,
            hinglishScript = HinglishScript.ROMAN,
            detectedLanguage = "hi",
            dictionary = emptyList(),
            snippets = emptyList()
        )
        assertTrue(translatePrompt.contains("Translate accurately to English"))
    }

    @Test
    fun `SnippetExpander expands full snippets, inline snippets, and dictionary aliases`() {
        val snippets = listOf(
            VoiceSnippet(triggerPhrase = "my email", expansionText = "alex@shadowflow.dev"),
            VoiceSnippet(triggerPhrase = "zoom link", expansionText = "https://zoom.us/j/123456")
        )
        val dictionary = listOf(
            DictionaryEntry(term = "Shadow Flow", spokenAliases = "shado flow, shadowflow")
        )

        assertEquals(
            "alex@shadowflow.dev",
            SnippetExpander.applyDictionaryAndSnippets("My email.", dictionary, snippets)
        )
        assertEquals(
            "Join Shadow Flow on https://zoom.us/j/123456",
            SnippetExpander.applyDictionaryAndSnippets(
                "Join shadowflow on zoom link",
                dictionary,
                snippets
            )
        )
    }

    @Test
    fun `countWords handles English, Hinglish, and Devanagari`() {
        assertEquals(0, SnippetExpander.countWords("   "))
        assertEquals(5, SnippetExpander.countWords("Kal 5 baje milte hain"))
        assertEquals(4, SnippetExpander.countWords("आज शाम मिलते हैं"))
    }

    @Test
    fun `SnippetExpander handles symbol triggers and normalizes exact dictionary casing`() {
        val snippets = listOf(
            VoiceSnippet(triggerPhrase = "@email", expansionText = "contact@shadowflow.app")
        )
        val dictionary = listOf(
            DictionaryEntry(term = "Shadow Flow", spokenAliases = "")
        )

        val output = SnippetExpander.applyDictionaryAndSnippets(
            "open shadow flow or send to @email",
            dictionary,
            snippets
        )
        assertEquals("open Shadow Flow or send to contact@shadowflow.app", output)
    }

    @Test
    fun `PromptBuilder explicitly forbids translation in RAW and CLEAN modes and builds Hinglish hints`() {
        val rawPrompt = PromptBuilder.buildCleanupSystemPrompt(
            mode = DictationMode.RAW,
            hinglishScript = HinglishScript.ROMAN,
            detectedLanguage = "hi",
            dictionary = emptyList(),
            snippets = emptyList()
        )
        assertTrue(rawPrompt.contains("NEVER translate between languages"))
        assertTrue(rawPrompt.contains("main Hinglish me bol raha hu"))

        val hinglishHint = PromptBuilder.buildWhisperHint(
            dictionary = listOf(DictionaryEntry(term = "Shadow Flow")),
            hinglishScript = HinglishScript.ROMAN,
            speechLanguage = com.shadowflow.app.data.model.SpeechLanguage.HINGLISH
        )!!
        assertTrue(hinglishHint.contains("Hinglish me bol raha hu"))
        assertTrue(hinglishHint.contains("Shadow Flow"))

        val hindiHint = PromptBuilder.buildWhisperHint(
            dictionary = emptyList(),
            hinglishScript = HinglishScript.DEVANAGARI,
            speechLanguage = com.shadowflow.app.data.model.SpeechLanguage.HINDI
        )!!
        assertTrue(hindiHint.contains("नमस्ते"))
    }
}
