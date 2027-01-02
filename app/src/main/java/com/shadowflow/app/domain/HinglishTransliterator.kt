package com.shadowflow.app.domain

/**
 * Deterministic word-for-word Devanagari-to-Roman-Hinglish transliterator and
 * anti-translation safeguard. Ensures spoken Hindi/Hinglish never silently turns
 * into an English translation even in Raw mode or when an LLM disobeys instructions.
 */
object HinglishTransliterator {

    private val DEVANAGARI_WORD_REGEX = Regex("[\\u0900-\\u097F]+")
    private val LATIN_WORD_REGEX = Regex("[a-zA-Z]+")

    private val DEVANAGARI_DIGITS = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
    )

    private val COMMON_WORDS = mapOf(
        // Pronouns & Core Verbs / Particles
        "मैं" to "main",
        "मै" to "main",
        "मेरा" to "mera",
        "मेरी" to "meri",
        "मेरे" to "mere",
        "मुझे" to "mujhe",
        "मुझको" to "mujhko",
        "हम" to "hum",
        "हमारा" to "hamara",
        "हमारी" to "hamari",
        "हमारे" to "hamare",
        "हमें" to "hume",
        "तू" to "tu",
        "तुम" to "tum",
        "तुम्हें" to "tumhe",
        "तुम्हारा" to "tumhara",
        "तुम्हारी" to "tumhari",
        "तुम्हारे" to "tumhare",
        "आप" to "aap",
        "आपको" to "aapko",
        "आपका" to "aapka",
        "आपकी" to "aapki",
        "आपके" to "aapke",
        "वो" to "wo",
        "वह" to "wo",
        "ये" to "ye",
        "यह" to "ye",
        "इस" to "is",
        "उस" to "us",
        "इसे" to "ise",
        "उसे" to "use",
        "इसको" to "isko",
        "उसको" to "usko",
        "इनको" to "inko",
        "उनको" to "unko",
        "अपना" to "apna",
        "अपनी" to "apni",
        "अपने" to "apne",
        "हूँ" to "hu",
        "हूं" to "hu",
        "है" to "hai",
        "हैं" to "hain",
        "हो" to "ho",
        "था" to "tha",
        "थी" to "thi",
        "थे" to "the",
        "थीं" to "thi",
        "गा" to "ga",
        "गी" to "gi",
        "गे" to "ge",
        "हूँगा" to "hunga",
        "होगा" to "hoga",
        "होगी" to "hogi",
        "होंगे" to "honge",
        // Postpositions & Conjunctions
        "में" to "me",
        "मे" to "me",
        "पर" to "par",
        "पे" to "pe",
        "से" to "se",
        "को" to "ko",
        "का" to "ka",
        "की" to "ki",
        "के" to "ke",
        "ने" to "ne",
        "तो" to "to",
        "ही" to "hi",
        "भी" to "bhi",
        "और" to "aur",
        "या" to "ya",
        "कि" to "ki",
        "अगर" to "agar",
        "लेकिन" to "lekin",
        "मगर" to "magar",
        "क्योंकि" to "kyunki",
        "इसलिए" to "isliye",
        "तक" to "tak",
        "लिए" to "liye",
        "साथ" to "saath",
        "बिना" to "bina",
        "बाहर" to "bahar",
        "अंदर" to "andar",
        "ऊपर" to "upar",
        "नीचे" to "neeche",
        "आगे" to "aage",
        "पीछे" to "peeche",
        "पास" to "paas",
        "पहले" to "pehle",
        "बाद" to "baad",
        "बीच" to "beech",
        // Negation, Affirmation & Adverbs
        "नहीं" to "nahi",
        "नही" to "nahi",
        "ना" to "na",
        "मत" to "mat",
        "हाँ" to "haan",
        "हां" to "haan",
        "जी" to "ji",
        "अभी" to "abhi",
        "अब" to "ab",
        "फिर" to "phir",
        "आज" to "aaj",
        "कल" to "kal",
        "परसों" to "parson",
        "सुबह" to "subah",
        "शाम" to "shaam",
        "रात" to "raat",
        "दिन" to "din",
        "हमेशा" to "hamesha",
        "कभी" to "kabhi",
        "यहाँ" to "yahan",
        "वहाँ" to "wahan",
        "जहाँ" to "jahan",
        "कहाँ" to "kahan",
        "कैसे" to "kaise",
        "कैसा" to "kaisa",
        "कैसी" to "kaisi",
        "क्या" to "kya",
        "क्यों" to "kyu",
        "कब" to "kab",
        "कौन" to "kaun",
        "किसको" to "kisko",
        "कितना" to "kitna",
        "कितनी" to "kitni",
        "कितने" to "kitne",
        "सब" to "sab",
        "सभी" to "sabhi",
        "कुछ" to "kuch",
        "कोई" to "koi",
        "हर" to "har",
        "बहुत" to "bahut",
        "ज्यादा" to "zyada",
        "ज़्यादा" to "zyada",
        "कम" to "kam",
        "थोड़ा" to "thoda",
        "अच्छा" to "achha",
        "अच्छी" to "achhi",
        "अच्छे" to "achhe",
        "बुरा" to "bura",
        "सही" to "sahi",
        "गलत" to "galat",
        "ठीक" to "theek",
        "जल्दी" to "jaldi",
        "धीरे" to "dheere",
        "सिर्फ" to "sirf",
        "बस" to "bas",
        "शायद" to "shayad",
        "बिलकुल" to "bilkul",
        "बिल्कुल" to "bilkul",
        "ज़रूर" to "zaroor",
        "जरूर" to "zaroor",
        "एकदम" to "ekdam",
        // Common Verbs & Everyday Nouns
        "कर" to "kar",
        "करो" to "karo",
        "करना" to "karna",
        "करता" to "karta",
        "करती" to "karti",
        "करते" to "karte",
        "किया" to "kiya",
        "किये" to "kiye",
        "रहा" to "raha",
        "रही" to "rahi",
        "रहे" to "rahe",
        "गया" to "gaya",
        "गयी" to "gayi",
        "गई" to "gayi",
        "गये" to "gaye",
        "गए" to "gaye",
        "आ" to "aa",
        "आओ" to "aao",
        "आना" to "aana",
        "आया" to "aaya",
        "आयी" to "aayi",
        "आई" to "aayi",
        "आए" to "aaye",
        "जा" to "ja",
        "जाओ" to "jao",
        "जाना" to "jana",
        "जाता" to "jata",
        "जाती" to "jati",
        "जाते" to "jate",
        "बोल" to "bol",
        "बोलो" to "bolo",
        "बोलना" to "bolna",
        "बोला" to "bola",
        "बोली" to "boli",
        "बोले" to "bole",
        "कह" to "keh",
        "कहो" to "kaho",
        "कहना" to "kehna",
        "कहा" to "kaha",
        "लिख" to "likh",
        "लिखो" to "likho",
        "लिखना" to "likhna",
        "लिखा" to "likha",
        "लिखे" to "likhe",
        "पढ़" to "padh",
        "पढ़ो" to "padho",
        "देख" to "dekh",
        "देखो" to "dekho",
        "देखना" to "dekhna",
        "देखा" to "dekha",
        "सुन" to "sun",
        "सुनो" to "suno",
        "सुनना" to "sunna",
        "सुना" to "suna",
        "दो" to "do",
        "देना" to "dena",
        "दिया" to "diya",
        "दी" to "di",
        "दिए" to "diye",
        "लो" to "lo",
        "लेना" to "lena",
        "लिया" to "liya",
        "भेज" to "bhej",
        "भेजो" to "bhejo",
        "भेजना" to "bhejna",
        "भेजा" to "bheja",
        "खोल" to "khol",
        "खोलो" to "kholo",
        "खोलना" to "kholna",
        "बंद" to "band",
        "बनाओ" to "banao",
        "बनाना" to "banana",
        "बना" to "bana",
        "चलाओ" to "chalao",
        "चालू" to "chalu",
        "रुको" to "ruko",
        "रुकना" to "rukna",
        "समझा" to "samjha",
        "समझ" to "samajh",
        "समझो" to "samjho",
        "चाहिए" to "chahiye",
        "सकता" to "sakta",
        "सकती" to "sakti",
        "सकते" to "sakte",
        "मिल" to "mil",
        "मिलते" to "milte",
        "मिलना" to "milna",
        "मिला" to "mila",
        "मारा" to "mara",
        "लग" to "lag",
        "लगा" to "laga",
        "लगता" to "lagta",
        "होना" to "hona",
        "होता" to "hota",
        "होती" to "hoti",
        "होते" to "hote",
        "हुआ" to "hua",
        "हुई" to "hui",
        "हुए" to "hue",
        "पता" to "pata",
        "बात" to "baat",
        "काम" to "kaam",
        "नाम" to "naam",
        "जगह" to "jagah",
        "घर" to "ghar",
        "भाई" to "bhai",
        "यार" to "yaar",
        "दोस्त" to "dost",
        "बजे" to "baje",
        "बार" to "baar",
        "वक्त" to "waqt",
        "लोग" to "log",
        "चीज" to "cheez",
        "चीज़" to "cheez",
        "मतलब" to "matlab",
        "तभी" to "tabhi",
        "जब" to "jab",
        "तब" to "tab",
        "वही" to "wahi",
        "यही" to "yahi",
        "एक" to "ek",
        "तीन" to "teen",
        "चार" to "chaar",
        "पाँच" to "paanch",
        "पांच" to "paanch",
        "छह" to "chhe",
        "सात" to "saat",
        "आठ" to "aath",
        "नौ" to "nau",
        "दस" to "das",
        // Common English Loanwords Frequently Written in Devanagari by Whisper (language=hi)
        "प्रॉपर्ली" to "properly",
        "प्रॉपरली" to "properly",
        "प्रोपरली" to "properly",
        "प्रॉपर" to "proper",
        "वर्क" to "work",
        "हिंग्लिश" to "Hinglish",
        "इंग्लिश" to "English",
        "हिंदी" to "Hindi",
        "हिन्दी" to "Hindi",
        "व्हाट्सएप" to "WhatsApp",
        "व्हाट्सऐप" to "WhatsApp",
        "वॉट्सऐप" to "WhatsApp",
        "व्हाट्सअप" to "WhatsApp",
        "कीबोर्ड" to "keyboard",
        "कीवर्ड" to "keyword",
        "कीवर्ड्स" to "keywords",
        "मैसेज" to "message",
        "मेसेज" to "message",
        "फोन" to "phone",
        "फ़ोन" to "phone",
        "ऐप" to "app",
        "एप" to "app",
        "डिटो" to "ditto",
        "डेटो" to "ditto",
        "डिट्टो" to "ditto",
        "सेम" to "same",
        "टु" to "to",
        "टू" to "to",
        "टाइप" to "type",
        "टाइपिंग" to "typing",
        "मीटिंग" to "meeting",
        "ऑफिस" to "office",
        "फाइल" to "file",
        "फ़ाइल" to "file",
        "प्लीज़" to "please",
        "प्लीज" to "please",
        "सॉरी" to "sorry",
        "थैंक्स" to "thanks",
        "थैंक" to "thank",
        "यू" to "you",
        "ओके" to "okay",
        "अपडेट" to "update",
        "डाउनलोड" to "download",
        "लिंक" to "link",
        "बटन" to "button",
        "स्क्रीन" to "screen",
        "लॉक" to "lock",
        "पासवर्ड" to "password",
        "ओपन" to "open",
        "क्लोज़" to "close",
        "क्लोज" to "close",
        "सेंड" to "send",
        "स्टॉप" to "stop",
        "स्टार्ट" to "start",
        "चेक" to "check",
        "फिक्स" to "fix",
        "प्रॉब्लम" to "problem",
        "सिस्टम" to "system",
        "डायरेक्ट" to "direct",
        "वॉइस" to "voice",
        "टेस्ट" to "test",
        "कॉल" to "call",
        "ऑनलाइन" to "online",
        "वीडियो" to "video",
        "नंबर" to "number",
        "टाइम" to "time",
        "मिनट" to "minute",
        "ऑफ" to "off",
        "ऑन" to "on",
        "बाय" to "bye",
        "हे" to "hey",
        "शैडो" to "Shadow",
        "शेडो" to "Shadow",
        "फ्लो" to "Flow",
        "क्रोम" to "Chrome",
        "जीमेल" to "Gmail",
        "टेलीग्राम" to "Telegram",
        "इंस्टाग्राम" to "Instagram",
        "यूट्यूब" to "YouTube"
    )

    private val CORE_DEVANAGARI_HINDI = setOf(
        "मैं", "हम", "तुम", "आप", "वो", "वह", "ये", "यह",
        "हूँ", "हूं", "है", "हैं", "हो", "था", "थी", "थे",
        "नहीं", "नही", "अभी", "भी", "तो", "और", "लेकिन", "अगर",
        "मेरा", "मेरी", "मेरे", "मुझे", "हमारा", "तुम्हारा", "आपका",
        "कर", "करो", "करना", "करता", "रहा", "रही", "रहे", "गया", "गई", "गए",
        "बोल", "बोला", "लिख", "लिखो", "भेज", "भेजो", "खोल", "खोलो", "बंद",
        "सही", "काम", "कैसे", "क्या", "क्यों", "कब", "कहाँ", "भाई", "यार",
        "में", "मे", "पर", "पे", "से", "को", "का", "की", "के", "ने"
    )

    private val CORE_ROMAN_HINDI = setOf(
        "main", "mai", "hum", "tum", "aap", "wo", "woh", "ye", "yeh",
        "hu", "hun", "hoon", "hai", "hain", "ho", "tha", "thi", "the",
        "nahi", "nhi", "abhi", "bhi", "to", "toh", "aur", "lekin", "agar",
        "mera", "meri", "mere", "mujhe", "hamara", "tumhara", "aapka",
        "kar", "karo", "karna", "karta", "karti", "karte", "kiya",
        "raha", "rahi", "rahe", "gaya", "gayi", "gaye",
        "bol", "bolo", "bola", "likh", "likho", "likhe", "bhej", "bhejo",
        "khol", "kholo", "band", "sahi", "kaam", "kaise", "kya", "kyu",
        "kyun", "kyon", "kab", "kahan", "bhai", "yaar", "samjha", "ditto",
        "me", "mein", "par", "pe", "se", "ko", "ka", "ki", "ke", "ne"
    )

    private val INDEPENDENT_VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
        'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ऑ' to "o", 'ऍ' to "ae"
    )

    private val MATRAS = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "oo",
        'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ॉ' to "o", 'ॅ' to "ae"
    )

    private val CONSONANTS = mapOf<Char, String>(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "w",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        // Precomposed Unicode nukta consonants (decomposed base + \u093C is handled via NUKTA_BASE_MAP)
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
        '\u095C' to "d", '\u095D' to "dh", '\u095E' to "f", '\u095F' to "y"
    )

    private val NUKTA_BASE_MAP = mapOf(
        'क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z",
        'ड' to "d", 'ढ' to "dh", 'फ' to "f", 'य' to "y"
    )

    private val LABIAL_CONSONANTS = setOf('प', 'फ', 'ब', 'भ', 'म')

    fun toRomanHinglish(input: String): String {
        if (input.isBlank()) return input.trim()

        val sb = StringBuilder(input.length)
        for (ch in input) {
            val digit = DEVANAGARI_DIGITS[ch]
            when {
                digit != null -> sb.append(digit)
                ch == '।' || ch == '॥' -> sb.append('.')
                else -> sb.append(ch)
            }
        }
        val normalizedPunct = sb.toString()

        val converted = DEVANAGARI_WORD_REGEX.replace(normalizedPunct) { match ->
            val word = match.value
            if (word.all { it in DEVANAGARI_DIGITS || it == '।' || it == '॥' }) {
                word
            } else {
                COMMON_WORDS[word] ?: transliterateUnknownWord(word)
            }
        }

        return converted
            .replace(Regex("\\s+([.,!?])"), "$1")
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()
    }

    /**
     * Returns true if the user spoke Hindi/Hinglish (either Devanagari or Roman Hinglish)
     * in a non-translate mode, but the LLM disobeyed and returned an English translation.
     */
    fun looksLikeUnauthorizedEnglishTranslation(rawTranscript: String, llmOutput: String): Boolean {
        val devTokens = DEVANAGARI_WORD_REGEX.findAll(rawTranscript).map { it.value }.toList()
        val rawRomanTokens = LATIN_WORD_REGEX.findAll(rawTranscript).map { it.value.lowercase() }.toList()

        val spokenDevanagariMarkers = devTokens.count { it in CORE_DEVANAGARI_HINDI }
        val spokenRomanMarkers = rawRomanTokens.count { it in CORE_ROMAN_HINDI }
        val totalSpokenHindiMarkers = spokenDevanagariMarkers + spokenRomanMarkers
        if (totalSpokenHindiMarkers < 2) return false

        val outputTokens = LATIN_WORD_REGEX.findAll(llmOutput).map { it.value.lowercase() }.toList()
        if (outputTokens.isEmpty()) return false

        val outputHindiMarkers = outputTokens.count { it in CORE_ROMAN_HINDI }
        if (outputHindiMarkers == 0) {
            return true
        }
        return totalSpokenHindiMarkers >= 4 && outputHindiMarkers * 3 < totalSpokenHindiMarkers
    }

    private fun transliterateUnknownWord(word: String): String {
        val out = StringBuilder(word.length * 2)
        var i = 0
        val n = word.length

        while (i < n) {
            val ch = word[i]

            if (ch in INDEPENDENT_VOWELS) {
                out.append(INDEPENDENT_VOWELS[ch])
                i++
                continue
            }

            if (ch in CONSONANTS) {
                var baseSound = CONSONANTS[ch]!!
                var nextIdx = i + 1

                // Combining nukta
                if (nextIdx < n && word[nextIdx] == '़') {
                    baseSound = NUKTA_BASE_MAP[ch] ?: baseSound
                    nextIdx++
                }

                // Special conjuncts: क्ष, त्र, ज्ञ, श्र
                if (nextIdx + 1 < n && word[nextIdx] == '्') {
                    val second = word[nextIdx + 1]
                    val conjunct = when {
                        ch == 'क' && second == 'ष' -> "ksh"
                        ch == 'त' && second == 'र' -> "tr"
                        ch == 'ज' && second == 'ञ' -> "gy"
                        ch == 'श' && second == 'र' -> "shr"
                        else -> null
                    }
                    if (conjunct != null) {
                        out.append(conjunct)
                        i = nextIdx + 2
                        // Check vowel/halant after conjunct
                        if (i < n) {
                            val after = word[i]
                            if (after == '्') {
                                i++
                            } else if (after in MATRAS) {
                                out.append(resolveMatra(after, isWordEnd = (i == n - 1)))
                                i++
                            } else {
                                out.append('a')
                            }
                        } else if (conjunct == "tr" || conjunct == "gy") {
                            out.append('a')
                        }
                        continue
                    }
                }

                out.append(baseSound)

                if (nextIdx < n) {
                    val mod = word[nextIdx]
                    when {
                        mod == '्' -> {
                            nextIdx++
                        }
                        mod in MATRAS -> {
                            val isEnd = nextIdx == n - 1 ||
                                (nextIdx + 1 == n - 1 && (word[nextIdx + 1] == 'ं' || word[nextIdx + 1] == 'ँ'))
                            out.append(resolveMatra(mod, isWordEnd = isEnd))
                            nextIdx++
                        }
                        mod == 'ं' || mod == 'ँ' || mod == 'ः' -> {
                            out.append('a')
                        }
                        else -> {
                            // Inherent schwa 'a' for medial consonants
                            out.append('a')
                        }
                    }
                } else {
                    // Drop word-final inherent schwa (standard Hindi pronunciation),
                    // except single-character syllables like 'न' -> 'na'.
                    if (out.length == baseSound.length && n == 1) {
                        out.append('a')
                    }
                }

                i = nextIdx
                continue
            }

            when (ch) {
                'ं', 'ँ' -> {
                    val nextConsonant = if (i + 1 < n) word[i + 1] else ' '
                    val nasal = if (nextConsonant in LABIAL_CONSONANTS) "m" else "n"
                    out.append(nasal)
                }
                'ः' -> out.append('h')
                '्' -> { /* handled after consonant */ }
                in MATRAS -> out.append(resolveMatra(ch, isWordEnd = i == n - 1))
                else -> out.append(ch)
            }
            i++
        }

        return out.toString().replace("chchh", "chh")
    }

    private fun resolveMatra(matra: Char, isWordEnd: Boolean): String {
        return when (matra) {
            'ा' -> if (isWordEnd) "a" else "aa"
            'ी' -> "i"
            'ू' -> "oo"
            else -> MATRAS[matra] ?: ""
        }
    }
}
