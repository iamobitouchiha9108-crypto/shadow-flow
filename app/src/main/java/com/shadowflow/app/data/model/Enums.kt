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
        defaultCleanupModel = "openai/gpt-oss-20b",
        cleanupModels = listOf("openai/gpt-oss-20b", "openai/gpt-oss-120b", "qwen/qwen3.8-27b"),
        keyHint = "gsk_..."
    ),
    OPENAI(
        displayName = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        defaultWhisperModel = "whisper-1",
        whisperModels = listOf("whisper-1", "gpt-transcribe", "gpt-4o-mini-transcribe"),
        defaultCleanupModel = "gpt-4o-mini",
        cleanupModels = listOf("gpt-4o-mini", "gpt-4o"),
        keyHint = "sk-..."
    );

    fun resolveWhisperModel(storedModel: String?): String {
        val candidate = storedModel?.trim().orEmpty()
        if (candidate.isEmpty()) return defaultWhisperModel

        if (this == GROQ && candidate == "distil-whisper-large-v3-en") {
            return "whisper-large-v3-turbo"
        }

        return if (candidate in whisperModels) candidate else defaultWhisperModel
    }

    fun resolveCleanupModel(storedModel: String?): String {
        val candidate = storedModel?.trim().orEmpty()
        if (candidate.isEmpty()) return defaultCleanupModel

        if (this == GROQ) {
            val migrated = RETIRED_GROQ_CLEANUP_MIGRATIONS[candidate]
            if (migrated != null) return migrated
        }

        return if (candidate in cleanupModels) candidate else defaultCleanupModel
    }

    companion object {
        private val RETIRED_GROQ_CLEANUP_MIGRATIONS = mapOf(
            "llama-3.3-70b-versatile" to "openai/gpt-oss-120b",
            "llama-3.1-8b-instant" to "openai/gpt-oss-20b",
            "llama3-70b-8192" to "openai/gpt-oss-120b",
            "llama3-8b-8192" to "openai/gpt-oss-20b",
            "qwen/qwen3-32b" to "openai/gpt-oss-120b",
            "qwen/qwen3.6-27b" to "qwen/qwen3.8-27b",
            "qwen-qwq-32b" to "openai/gpt-oss-120b",
            "meta-llama/llama-4-scout-17b-16e-instruct" to "openai/gpt-oss-120b",
            "meta-llama/llama-4-maverick-17b-128e-instruct" to "openai/gpt-oss-120b",
            "moonshotai/kimi-k2-instruct" to "openai/gpt-oss-120b",
            "moonshotai/kimi-k2-instruct-0905" to "openai/gpt-oss-120b",
            "deepseek-r1-distill-llama-70b" to "openai/gpt-oss-120b",
            "mistral-saba-24b" to "openai/gpt-oss-120b",
            "gemma2-9b-it" to "openai/gpt-oss-20b",
            "mixtral-8x7b-32768" to "openai/gpt-oss-120b",
            "groq/compound" to "openai/gpt-oss-120b",
            "groq/compound-mini" to "openai/gpt-oss-20b"
        )
    }
}

enum class BubbleVisibilityMode(
    val displayName: String,
    val description: String
) {
    WHEN_KEYBOARD_OPEN(
        displayName = "When keyboard is open",
        description = "Auto-shows with Accessibility or Shadow Flow Keyboard (use Always visible for Gboard in Direct edition)."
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
