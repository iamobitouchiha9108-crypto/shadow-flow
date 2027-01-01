package com.shadowflow.app.domain

import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.VoiceSnippet

object SnippetExpander {

    /**
     * Applies deterministic personal dictionary alias substitutions and voice snippet expansions.
     * Useful both in Raw mode (no LLM call) and as a reliable safeguard after AI cleanup.
     */
    fun applyDictionaryAndSnippets(
        input: String,
        dictionary: List<DictionaryEntry>,
        snippets: List<VoiceSnippet>
    ): String {
        var result = input.trim()
        if (result.isEmpty()) return result

        // 1. Exact full-utterance voice snippet match (case/punctuation-insensitive)
        val normalizedInput = normalizeForMatch(result)
        val fullSnippet = snippets.firstOrNull {
            normalizeForMatch(it.triggerPhrase) == normalizedInput && it.triggerPhrase.isNotBlank()
        }
        if (fullSnippet != null) {
            return fullSnippet.expansionText
        }

        // 2. Inline snippet replacement for multi-word triggers or explicit triggers
        for (snippet in snippets.sortedByDescending { it.triggerPhrase.length }) {
            val trigger = snippet.triggerPhrase.trim()
            if (trigger.isEmpty()) continue
            val regex = Regex("(?i)\\b${Regex.escape(trigger)}\\b")
            result = regex.replace(result, Regex.escapeReplacement(snippet.expansionText))
        }

        // 3. Dictionary spoken aliases -> canonical term
        for (entry in dictionary) {
            val term = entry.term.trim()
            if (term.isEmpty()) continue
            val aliases = entry.spokenAliases
                .split(",", ";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (alias in aliases) {
                val regex = Regex("(?i)\\b${Regex.escape(alias)}\\b")
                result = regex.replace(result, Regex.escapeReplacement(term))
            }
        }

        return result.trim()
    }

    fun countWords(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        return trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
    }

    private fun normalizeForMatch(text: String): String {
        return text
            .lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
