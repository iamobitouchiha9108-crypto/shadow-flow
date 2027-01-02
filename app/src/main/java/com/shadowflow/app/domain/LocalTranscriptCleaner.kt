package com.shadowflow.app.domain

/**
 * Deterministic, zero-token transcript cleaner running locally in <1ms.
 * Strips hesitation fillers (um, uh, aa, hmm) while protecting real Hinglish words ("aa raha"),
 * fixes spacing around punctuation, and applies natural sentence capitalization.
 */
object LocalTranscriptCleaner {

    private val FILLERS = listOf(
        "hmmm", "hmm", "ummm", "umm", "uhhh", "uhh", "aahh", "aah", "aaa", "erm", "uh", "um", "ah", "er", "aa"
    )

    private val HINGLISH_AA_PROTECTED_NEXT = setOf(
        "raha", "rahi", "rahe", "gaya", "gayi", "gaye", "ja", "jao", "jaye",
        "kar", "ke", "chuka", "chuki", "chuke", "sakta", "sakti", "sakte", "bhi", "to"
    )

    private val MULTI_SPACE_REGEX = Regex("[ \\t]{2,}")
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([,.;:!?।])")
    private val DUPLICATE_PUNCT_REGEX = Regex("([,;:])\\s*([,;:])+")
    private val NEXT_WORD_REGEX = Regex("^[\\p{L}]+")

    fun containsDevanagari(text: String): Boolean {
        return text.any { it in '\u0900'..'\u097F' }
    }

    fun cleanLocally(input: String): String {
        if (input.isBlank()) return ""

        val trimmedInput = input.trim()
        val hadLeadingUpper = trimmedInput.firstOrNull()?.isUpperCase() == true
        var current = trimmedInput

        for (filler in FILLERS) {
            val escaped = Regex.escape(filler)
            val pattern = Regex("(?<!\\p{L})$escaped(?!\\p{L})(\\s*,\\s*|\\s*\\.\\.\\.\\s*)?", RegexOption.IGNORE_CASE)
            current = pattern.replace(current) { match ->
                if (filler.equals("aa", ignoreCase = true) && match.groupValues[1].isEmpty()) {
                    val afterIdx = match.range.last + 1
                    if (afterIdx < current.length) {
                        val tail = current.substring(afterIdx).trimStart()
                        val nextWord = NEXT_WORD_REGEX.find(tail)?.value?.lowercase()
                        if (nextWord != null && nextWord in HINGLISH_AA_PROTECTED_NEXT) {
                            return@replace match.value
                        }
                    }
                }
                " "
            }
        }

        current = MULTI_SPACE_REGEX.replace(current, " ")
        current = SPACE_BEFORE_PUNCT_REGEX.replace(current, "$1")
        current = DUPLICATE_PUNCT_REGEX.replace(current, "$1")
        current = current.trim().trimStart(',', ';', ':').trim()

        if (hadLeadingUpper && current.isNotEmpty() && current[0].isLowerCase()) {
            current = current[0].uppercaseChar() + current.substring(1)
        }
        return current
    }
}
