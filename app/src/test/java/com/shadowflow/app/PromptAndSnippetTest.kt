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
        assertTrue(romanPrompt.contains("HINGLISH / HINDI SCRIPT = ROMAN"))
        assertTrue(romanPrompt.contains("Shadow Flow"))
        assertTrue(romanPrompt.contains("user@example.com"))
        assertTrue(romanPrompt.contains("NEVER invent, add, or assume"))

        val devPrompt = PromptBuilder.buildCleanupSystemPrompt(
            mode = DictationMode.FORMAL,
            hinglishScript = HinglishScript.DEVANAGARI,
            detectedLanguage = "hi",
            dictionary = emptyList(),
            snippets = emptyList()
        )
        assertTrue(devPrompt.contains("HINGLISH / HINDI SCRIPT = DEVANAGARI"))
        assertTrue(devPrompt.contains("MODE: FORMAL"))

        val translatePrompt = PromptBuilder.buildCleanupSystemPrompt(
            mode = DictationMode.TRANSLATE_TO_ENGLISH,
            hinglishScript = HinglishScript.ROMAN,
            detectedLanguage = "hi",
            dictionary = emptyList(),
            snippets = emptyList()
        )
        assertTrue(translatePrompt.contains("OUTPUT LANGUAGE: English only"))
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
}
