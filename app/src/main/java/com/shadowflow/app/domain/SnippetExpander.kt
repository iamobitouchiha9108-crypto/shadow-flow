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

        // 2. Inline snippet replacement for multi-word triggers or symbol/Unicode triggers
        for (snippet in snippets.sortedByDescending { it.triggerPhrase.length }) {
            val trigger = snippet.triggerPhrase.trim()
            if (trigger.isEmpty()) continue
            val regex = Regex("(?i)(?<![\\p{L}\\p{M}\\p{N}_])${Regex.escape(trigger)}(?![\\p{L}\\p{M}\\p{N}_])")
            result = regex.replace(result, Regex.escapeReplacement(snippet.expansionText))
        }

        // 3. Dictionary spoken aliases & exact case normalization -> canonical term
        for (entry in dictionary) {
            val term = entry.term.trim()
            if (term.isEmpty()) continue
            val aliases = entry.spokenAliases
                .split(",", ";")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (alias in aliases) {
                val regex = Regex("(?i)(?<![\\p{L}\\p{M}\\p{N}_])${Regex.escape(alias)}(?![\\p{L}\\p{M}\\p{N}_])")
                result = regex.replace(result, Regex.escapeReplacement(term))
            }
            val exactRegex = Regex("(?i)(?<![\\p{L}\\p{M}\\p{N}_])${Regex.escape(term)}(?![\\p{L}\\p{M}\\p{N}_])")
            result = exactRegex.replace(result, Regex.escapeReplacement(term))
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
