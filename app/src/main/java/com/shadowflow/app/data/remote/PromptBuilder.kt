package com.shadowflow.app.data.remote

import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.SpeechLanguage
import com.shadowflow.app.data.model.VoiceSnippet

object PromptBuilder {

    fun buildWhisperHint(
        dictionary: List<DictionaryEntry>,
        hinglishScript: HinglishScript? = null,
        speechLanguage: SpeechLanguage = SpeechLanguage.HINGLISH
    ): String? {
        val parts = mutableListOf<String>()
        when {
            speechLanguage == SpeechLanguage.ENGLISH ->
                parts.add("Hello, please send the message on WhatsApp today.")
            speechLanguage == SpeechLanguage.HINDI || hinglishScript == HinglishScript.DEVANAGARI ->
                parts.add("नमस्ते, आज 5 बजे मीटिंग है। व्हाट्सएप पर मैसेज भेज देना।")
            hinglishScript == HinglishScript.ROMAN ->
                parts.add("Haan bhai, abhi bhi sahi se kaam nahi kar raha hai. Main Hinglish me bol raha hu, WhatsApp par message bhej do.")
            else -> {}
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
        sb.appendLine("Process this voice transcript. Output ONLY the final text—no quotes, explanations, or commentary. Never invent facts.")

        if (mode != DictationMode.TRANSLATE_TO_ENGLISH) {
            sb.appendLine("CRITICAL RULE: NEVER translate between languages. Keep the EXACT spoken language and wording (Hindi stays Hindi, English stays English, Hinglish stays Hinglish).")
        }

        when (mode) {
            DictationMode.RAW ->
                sb.appendLine("Mode: Verbatim word-for-word transcript. Keep EVERY spoken word intact; do NOT remove fillers, rephrase, or translate.")
            DictationMode.CLEAN ->
                sb.appendLine("Mode: Remove only hesitation fillers (um, uh) and fix punctuation/self-corrections, keeping the exact spoken words and language.")
            DictationMode.FORMAL ->
                sb.appendLine("Mode: Polish into crisp professional tone while staying strictly in the language the user spoke.")
            DictationMode.CASUAL ->
                sb.appendLine("Mode: Keep natural conversational chat tone while staying strictly in the language the user spoke.")
            DictationMode.TRANSLATE_TO_ENGLISH ->
                sb.appendLine("Mode: Translate accurately to English. Remove um/uh fillers and fix punctuation.")
        }

        if (mode != DictationMode.TRANSLATE_TO_ENGLISH) {
            when (hinglishScript) {
                HinglishScript.ROMAN -> {
                    sb.appendLine(
                        "Script: Write in Roman script (Hinglish). Transliterate every Devanagari Hindi word phonetically into everyday Roman Hindi—NEVER translate Hindi words into English meanings! Keep English loanwords (e.g. properly, work, message, keyboard, WhatsApp) in standard English spelling."
                    )
                    sb.appendLine(
                        "Example: 'मैं हिंग्लिश में बोल रहा हूँ तो वो इंग्लिश में कर रहा है' -> 'main Hinglish me bol raha hu to wo English me kar raha hai' (NEVER 'I am speaking in Hinglish so it is doing it in English')."
                    )
                }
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
