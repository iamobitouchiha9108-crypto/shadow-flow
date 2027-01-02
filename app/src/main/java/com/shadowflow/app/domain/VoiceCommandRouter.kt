package com.shadowflow.app.domain

sealed class VoiceAction {
    data object None : VoiceAction()
    data object StartDictation : VoiceAction()
    data object StopHandsFree : VoiceAction()
    data object LockScreenBlocked : VoiceAction()
    data class OpenTarget(val appQuery: String, val openKeyboard: Boolean) : VoiceAction()
    data class DictateText(val text: String) : VoiceAction()
}

/**
 * Local voice-command & wake-phrase parser ("Hey Shadow ...") — uses 0 API tokens.
 * Handles Hindi/Hinglish/English commands and phonetic variations of "Hey Shadow".
 */
object VoiceCommandRouter {

    private val WAKE_PREFIX_REGEX = Regex(
        "^(?:hey|he|hi|ok|okay|hello|o|हे|है|ए|ओके)?[,.;:!?\\s-]*(?:shadow|shado|sadow|sheldon|शैडो|शेडो|शडो|सेडो|सैडो)(?![\\p{L}\\p{M}\\p{N}_])[,.;:!?\\s-]*",
        RegexOption.IGNORE_CASE
    )

    private val DEVANAGARI_TERM_MAP = listOf(
        "व्हाट्सएप बिजनेस" to "whatsapp business",
        "व्हाट्सएप बिज़नेस" to "whatsapp business",
        "व्हाट्सएप" to "whatsapp",
        "व्हाट्सऐप" to "whatsapp",
        "वॉट्सऐप" to "whatsapp",
        "टेलीग्राम" to "telegram",
        "इंस्टाग्राम" to "instagram",
        "यूट्यूब" to "youtube",
        "जीमेल" to "gmail",
        "क्रोम" to "chrome",
        "मैसेज" to "messages",
        "सेटिंग्स" to "settings",
        "कीबोर्ड" to "keyboard",
        "कीवर्ड" to "keyboard",
        "पासवर्ड" to "password",
        "स्क्रीन" to "screen",
        "लॉक" to "lock",
        "खोल दो" to "khol do",
        "खोलो" to "kholo",
        "खोल" to "khol",
        "चलाओ" to "chalu karo",
        "चालू करो" to "chalu karo",
        "बंद करो" to "band karo",
        "बंद कर दो" to "band karo",
        "रुको" to "ruko",
        "मेरा" to "mera",
        "मारा" to "mara",
        "का" to "ka",
        "पर" to "par",
        "पे" to "pe",
        "में" to "me"
    ).map { (hi, latin) ->
        Regex("(?<![\\p{L}\\p{M}\\p{N}_])${Regex.escape(hi)}(?![\\p{L}\\p{M}\\p{N}_])") to latin
    }

    private val LOCK_SCREEN_PHRASES = listOf(
        "password khol", "screen ka password", "screen password", "lock khol",
        "screen unlock", "unlock screen", "unlock phone", "phone unlock", "phone lock",
        "screen lock", "mara password", "mera password", "pin khol", "pin daal",
        "open password", "open lock"
    )

    private val STOP_PHRASES = setOf(
        "stop", "stop listening", "band karo", "band kar", "ruko", "cancel",
        "stop hands free", "hands free stop", "handsfree band karo"
    )

    private val KEYBOARD_HINTS = listOf(
        "keyboard kholo", "keyboard khol", "keyboard open", "open keyboard",
        "keywords kholo", "keywords khol", "keyword kholo", "keyword open",
        "type box kholo", "typing kholo", "type karo"
    )

    private val OPEN_APP_REGEX = Regex(
        "(?:open|launch|start|kholo|khol\\s*do|khol|chalu\\s*karo)\\s+([a-z0-9\\s]+)|([a-z0-9\\s]+?)\\s+(?:kholo|khol\\s*do|khol|open\\s*karo|open|chalu\\s*karo)",
        RegexOption.IGNORE_CASE
    )

    /**
     * Parses speech received from the wake listener (or prefixed by "Hey Shadow").
     * When [requireWakePrefix] is true, ignores ordinary speech that doesn't start with "Hey Shadow".
     */
    fun parse(rawSpeech: String, requireWakePrefix: Boolean): VoiceAction {
        val trimmed = rawSpeech.trim()
        if (trimmed.isEmpty()) return VoiceAction.None

        val wakeMatch = WAKE_PREFIX_REGEX.find(trimmed)
        if (requireWakePrefix && wakeMatch == null) {
            return VoiceAction.None
        }

        val commandBody = if (wakeMatch != null) {
            trimmed.substring(wakeMatch.range.last + 1).trim()
        } else {
            trimmed
        }

        if (commandBody.isEmpty()) {
            return if (wakeMatch != null) VoiceAction.StartDictation else VoiceAction.None
        }

        var normalized = commandBody.lowercase()
            .replace("what's app", "whatsapp")
            .replace("whats app", "whatsapp")
            .replace("what app", "whatsapp")
            .replace(Regex("[.,!?।'\"]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        for ((hiRegex, latin) in DEVANAGARI_TERM_MAP) {
            normalized = hiRegex.replace(normalized, latin)
        }
        normalized = normalized.replace(Regex("\\s+"), " ").trim()

        // 1. Honest handling for lock-screen password requests (blocked by Android OS security)
        if (LOCK_SCREEN_PHRASES.any { normalized.contains(it) }) {
            return VoiceAction.LockScreenBlocked
        }

        // 2. Stop commands
        if (normalized in STOP_PHRASES) {
            return VoiceAction.StopHandsFree
        }

        // 3. Explicit app + keyboard commands (e.g. "whatsapp par keyboard kholo", "whatsapp kholo")
        val wantsKeyboard = KEYBOARD_HINTS.any { normalized.contains(it) } ||
            (normalized.contains("keyboard") && normalized.contains("khol")) ||
            (normalized.contains("keywords") && normalized.contains("khol"))

        val cleanedForApp = normalized
            .replace(Regex("\\b(?:par|per|pe|mein|me|on|in|and|aur)\\s+(?:keyboard|keywords?|type\\s*box)\\b"), "")
            .replace(Regex("\\b(?:keyboard|keywords?|type\\s*box)\\b"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        val appMatch = OPEN_APP_REGEX.find(cleanedForApp)
        if (appMatch != null) {
            val candidate = (appMatch.groupValues[1].ifBlank { appMatch.groupValues[2] })
                .replace(Regex("\\b(?:app|karo|please|mera|meri|bhai|ko)\\b"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (candidate.isNotEmpty() && candidate !in setOf("it", "this", "screen", "lock", "password")) {
                return VoiceAction.OpenTarget(appQuery = candidate, openKeyboard = wantsKeyboard)
            }
        }

        // Direct fallback when user says e.g. "whatsapp par keyboard kholo"
        if (wantsKeyboard) {
            val knownApp = extractKnownAppMention(normalized)
            return VoiceAction.OpenTarget(appQuery = knownApp, openKeyboard = true)
        }

        // 4. If wake word was used before ordinary dictation ("Hey Shadow aaj 5 baje milte hain")
        if (wakeMatch != null) {
            return VoiceAction.DictateText(commandBody)
        }

        return VoiceAction.None
    }

    private fun extractKnownAppMention(normalized: String): String {
        val known = listOf(
            "whatsapp business", "whatsapp", "whatapp", "wa",
            "chrome", "gmail", "youtube", "instagram", "telegram",
            "messages", "notes", "keep", "slack", "discord", "settings"
        )
        return known.firstOrNull { normalized.contains(it) } ?: ""
    }
}
