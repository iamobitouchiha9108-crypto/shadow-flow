package com.shadowflow.app.data.remote

import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.VoiceSnippet

object PromptBuilder {

    fun buildWhisperHint(
        dictionary: List<DictionaryEntry>,
        hinglishScript: HinglishScript? = null
    ): String? {
        val parts = mutableListOf<String>()
        when (hinglishScript) {
            HinglishScript.ROMAN -> parts.add("Haan bhai, aaj 5 baje milte hain. Please file bhej dena.")
            HinglishScript.DEVANAGARI -> parts.add("जो बोला जाए वही देवनागरी हिंदी में लिखें।")
            null -> {}
        }
        val terms = dictionary.map { it.term.trim() }.filter { it.isNotEmpty() }.distinct().take(25)
        if (terms.isNotEmpty()) {
            parts.add(terms.joinToString(", "))
        }
        if (parts.isEmpty()) return null
        return parts.joinToString(" ").take(350)
    }

    fun buildCleanupSystemPrompt(
        mode: DictationMode,
        hinglishScript: HinglishScript,
        detectedLanguage: String,
        dictionary: List<DictionaryEntry>,
        snippets: List<VoiceSnippet>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("Edit this voice transcript. Output ONLY the final text—no quotes or commentary. Never invent facts.")
        sb.appendLine("Remove um/uh fillers, apply self-corrections, fix punctuation.")

        when (mode) {
            DictationMode.RAW -> sb.appendLine("Mode: Exact words, fix dictionary spellings only.")
            DictationMode.CLEAN -> sb.appendLine("Mode: Keep exact meaning and spoken wording.")
            DictationMode.FORMAL -> sb.appendLine("Mode: Polish into crisp professional tone.")
            DictationMode.CASUAL -> sb.appendLine("Mode: Keep natural conversational chat tone.")
            DictationMode.TRANSLATE_TO_ENGLISH -> sb.appendLine("Mode: Translate accurately to English.")
        }

        if (mode != DictationMode.TRANSLATE_TO_ENGLISH) {
            when (hinglishScript) {
                HinglishScript.ROMAN ->
                    sb.appendLine("Script: Keep English in English; write Hindi/Hinglish in Roman script (e.g. 'Kal 5 baje milte hain').")
                HinglishScript.DEVANAGARI ->
                    sb.appendLine("Script: Write Hindi words in Devanagari; keep English terms in English.")
            }
        }

        if (dictionary.isNotEmpty()) {
            val dictList = dictionary.take(35).joinToString("; ") { entry ->
                val alias = entry.spokenAliases.trim()
                if (alias.isNotEmpty()) "${entry.term} (${alias})" else entry.term
            }
            sb.appendLine("Terms: $dictList")
        }

        if (snippets.isNotEmpty()) {
            val snipList = snippets.take(20).joinToString("; ") { "'${it.triggerPhrase}'->'${it.expansionText}'" }
            sb.appendLine("Snippets: $snipList")
        }

        return sb.toString().trim()
    }

    fun buildCleanupUserMessage(rawTranscript: String): String {
        return rawTranscript
    }
}
