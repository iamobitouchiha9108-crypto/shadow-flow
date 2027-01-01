package com.shadowflow.app.data.model

enum class DictationMode(
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    RAW(
        displayName = "Raw",
        shortLabel = "Raw",
        description = "Direct Whisper transcript with personal snippets only."
    ),
    CLEAN(
        displayName = "Clean",
        shortLabel = "Clean",
        description = "Removes um/uh fillers, fixes punctuation & self-corrections while keeping your exact words."
    ),
    FORMAL(
        displayName = "Formal",
        shortLabel = "Formal",
        description = "Polished professional tone for emails and docs without adding unstated facts."
    ),
    CASUAL(
        displayName = "Casual",
        shortLabel = "Casual",
        description = "Relaxed, natural messaging flow for chats like WhatsApp."
    ),
    TRANSLATE_TO_ENGLISH(
        displayName = "Translate to English",
        shortLabel = "Translate",
        description = "Cleans and translates spoken Hindi, Hinglish, or any language into English."
    );

    fun next(): DictationMode {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

enum class HinglishScript(
    val displayName: String,
    val shortLabel: String,
    val example: String
) {
    ROMAN(
        displayName = "Roman (Hinglish)",
        shortLabel = "Roman",
        example = "Kal 5 baje milte hain"
    ),
    DEVANAGARI(
        displayName = "Devanagari (हिन्दी)",
        shortLabel = "देवनागरी",
        example = "कल 5 बजे मिलते हैं"
    );

    fun toggle(): HinglishScript = if (this == ROMAN) DEVANAGARI else ROMAN
}

enum class AiProvider(
    val displayName: String,
    val baseUrl: String,
    val defaultWhisperModel: String,
    val whisperModels: List<String>,
    val defaultCleanupModel: String,
    val cleanupModels: List<String>,
    val keyHint: String
) {
    GROQ(
        displayName = "Groq (Ultra Fast)",
        baseUrl = "https://api.groq.com/openai/v1",
        defaultWhisperModel = "whisper-large-v3-turbo",
        whisperModels = listOf("whisper-large-v3-turbo", "whisper-large-v3"),
        defaultCleanupModel = "llama-3.3-70b-versatile",
        cleanupModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
        keyHint = "gsk_..."
    ),
    OPENAI(
        displayName = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        defaultWhisperModel = "whisper-1",
        whisperModels = listOf("whisper-1", "gpt-4o-mini-transcribe"),
        defaultCleanupModel = "gpt-4o-mini",
        cleanupModels = listOf("gpt-4o-mini", "gpt-4o"),
        keyHint = "sk-..."
    )
}

enum class BubbleVisibilityMode(
    val displayName: String,
    val description: String
) {
    WHEN_KEYBOARD_OPEN(
        displayName = "When keyboard is open",
        description = "Recommended: appears automatically when an on-screen keyboard is active."
    ),
    WHEN_FIELD_FOCUSED(
        displayName = "When text field is focused",
        description = "Useful if you use a hardware keyboard or custom IME."
    ),
    ALWAYS_ON(
        displayName = "Always visible",
        description = "Keep the floating bubble accessible everywhere."
    )
}

enum class DictationStatus {
    COMPLETED,
    COPIED_ONLY,
    FAILED_PENDING
}
