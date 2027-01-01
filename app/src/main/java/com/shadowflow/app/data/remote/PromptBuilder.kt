package com.shadowflow.app.data.remote

import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.VoiceSnippet

object PromptBuilder {

    fun buildWhisperHint(dictionary: List<DictionaryEntry>): String? {
        if (dictionary.isEmpty()) return null
        val terms = dictionary.map { it.term.trim() }.filter { it.isNotEmpty() }.distinct().take(35)
        if (terms.isEmpty()) return null
        return terms.joinToString(", ").take(400)
    }

    fun buildCleanupSystemPrompt(
        mode: DictationMode,
        hinglishScript: HinglishScript,
        detectedLanguage: String,
        dictionary: List<DictionaryEntry>,
        snippets: List<VoiceSnippet>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("You are Shadow Flow's precision dictation editor.")
        sb.appendLine("Your ONLY job is to clean up a raw speech-to-text transcript according to the rules below.")
        sb.appendLine()
        sb.appendLine("STRICT FAITHFULNESS RULES:")
        sb.appendLine("1. Output ONLY the final text ready to paste into the user's app. No explanations, no quotes, no markdown wrappers, no commentary.")
        sb.appendLine("2. NEVER invent, add, or assume words, facts, greetings, or sign-offs that the speaker did not say.")
        sb.appendLine("3. Remove hesitation fillers such as 'um', 'uh', 'er', 'ah', 'hmm', and meaningless filler 'like'/'you know'/'basically'/'matlab'/'toh'/'vo' ONLY when they are disfluencies, NOT when they carry real meaning.")
        sb.appendLine("4. Apply speaker self-corrections cleanly (for example: 'meet at 5, sorry 6' -> 'meet at 6'; 'kal nahi parso chalenge' -> 'parso chalenge'; 'send to John, I mean Riya' -> 'send to Riya').")
        sb.appendLine("5. Fix punctuation, capitalization, spacing, and clear sentence boundaries.")
        sb.appendLine()

        when (mode) {
            DictationMode.RAW -> {
                sb.appendLine("MODE: RAW — Minimal edits; only apply spelling fixes from dictionary.")
            }
            DictationMode.CLEAN -> {
                sb.appendLine("MODE: CLEAN — Remove fillers, apply self-corrections, add clean punctuation, and keep the speaker's exact wording and meaning.")
            }
            DictationMode.FORMAL -> {
                sb.appendLine("MODE: FORMAL — Remove fillers and self-corrections, and polish grammar into crisp, professional phrasing suitable for emails or work messages without adding any unstated facts.")
            }
            DictationMode.CASUAL -> {
                sb.appendLine("MODE: CASUAL — Remove fillers and self-corrections, and keep a natural, warm, conversational flow suitable for instant messaging without adding any unstated words.")
            }
            DictationMode.TRANSLATE_TO_ENGLISH -> {
                sb.appendLine("MODE: TRANSLATE TO ENGLISH — Remove fillers and self-corrections, and translate the spoken message accurately into natural English while preserving exact meaning and adding nothing new.")
            }
        }

        sb.appendLine()
        if (mode != DictationMode.TRANSLATE_TO_ENGLISH) {
            sb.appendLine("LANGUAGE & SCRIPT RULES:")
            sb.appendLine("- Detected audio language hint: ${detectedLanguage.ifBlank { "auto" }}.")
            sb.appendLine("- ALWAYS output in the SAME spoken language(s) as the speaker. If they spoke English, keep English. If they spoke Hindi, keep Hindi. If they spoke mixed Hindi + English (Hinglish) or another language, preserve that exact language mix.")
            when (hinglishScript) {
                HinglishScript.ROMAN -> {
                    sb.appendLine("- HINGLISH / HINDI SCRIPT = ROMAN: If the speaker spoke Hindi or Hinglish (including words Whisper transcribed in Devanagari script), render Hindi words cleanly in natural Roman/Latin Hinglish script (e.g. 'Kal 5 baje office mein milte hain') alongside English words. Keep pure English speech in English.")
                }
                HinglishScript.DEVANAGARI -> {
                    sb.appendLine("- HINGLISH / HINDI SCRIPT = DEVANAGARI: If the speaker spoke Hindi or Hinglish, render Hindi words in proper Devanagari script (e.g. 'कल 5 बजे office में मिलते हैं' or natural Devanagari), while keeping English technical words/names clean.")
                }
            }
        } else {
            sb.appendLine("OUTPUT LANGUAGE: English only.")
        }

        if (dictionary.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("PERSONAL DICTIONARY (prefer these exact spellings if matching words appear):")
            dictionary.take(60).forEach { entry ->
                val aliasPart = entry.spokenAliases.trim()
                if (aliasPart.isNotEmpty()) {
                    sb.appendLine("- '${entry.term}' (spoken/misheard forms: $aliasPart)")
                } else {
                    sb.appendLine("- '${entry.term}'")
                }
            }
        }

        if (snippets.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("VOICE SNIPPETS (if the speaker clearly said a trigger phrase as a shortcut, expand it to its exact value):")
            snippets.take(30).forEach { snippet ->
                sb.appendLine("- Trigger '${snippet.triggerPhrase}' -> '${snippet.expansionText}'")
            }
        }

        return sb.toString().trim()
    }

    fun buildCleanupUserMessage(rawTranscript: String): String {
        return "Transcript to clean (follow system rules strictly, return only the final text):\n<<<\n$rawTranscript\n>>>"
    }
}
