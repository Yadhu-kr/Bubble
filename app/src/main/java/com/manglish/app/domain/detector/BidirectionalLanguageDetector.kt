package com.manglish.app.domain.detector

enum class LanguageMode {
    ENGLISH,
    MANGLISH
}

object BidirectionalLanguageDetector {

    private val ENGLISH_KEYWORDS = setOf(
        "how", "what", "where", "when", "why", "who", "which",
        "are", "you", "doing", "is", "am", "was", "were", "be", "been",
        "the", "a", "an", "this", "that", "these", "those",
        "will", "shall", "would", "could", "should", "can", "may",
        "have", "has", "had", "do", "does", "did",
        "come", "go", "going", "see", "meet", "eat", "eating",
        "today", "tomorrow", "yesterday", "now", "later", "tonight",
        "good", "fine", "great", "awesome", "nice", "happy",
        "please", "thank", "thanks", "sorry", "welcome",
        "with", "from", "for", "about", "into", "after", "before",
        "let's", "lets", "dont", "don't", "cant", "can't", "wont", "won't"
    )

    private val MANGLISH_KEYWORDS = setOf(
        "njan", "njaan", "ente", "enikku", "enikk", "ennodu", "enne",
        "nee", "ninte", "ninakku", "ninakk", "ninne", "ninnodu",
        "nammal", "nammude", "namukku", "ningal", "ningalude",
        "avan", "avante", "avannu", "aval", "avalude", "avalkku",
        "ithu", "athu", "ethu", "ivide", "avide", "evide", "evideya",
        "entha", "enthu", "enth", "enthanu", "enthoke", "enthokke",
        "enthokkeyund", "sugham", "sukham", "sughamaano", "sughamano", "sughamalle",
        "vishesham", "visheshangal", "machane", "chunk", "chunkzz", "adipoli", "pwoli",
        "polichu", "polikku", "aanu", "anu", "aano", "ano", "aane", "alle", "alla",
        "undo", "undu", "und", "illa", "illallo", "illathe", "athe",
        "vannu", "varum", "varatte", "varunno", "poyi", "povam", "pokunno",
        "cheythu", "cheyyam", "cheyyunne", "kandu", "kaanam", "kando",
        "ariyo", "ariyam", "ariyilla", "kazhinju", "kazhicho",
        "innu", "naale", "innale", "ippol", "eppol", "appol",
        "athukondu", "athinu", "ithinu", "veettil", "sneham", "shari",
        // High-frequency Kerala chat shorthand & colloquial spellings
        "njn", "evde", "ivde", "avde", "appo", "ippo", "okke", "oke",
        "venda", "venam", "mathi", "madi", "kitti", "kittiyo",
        "poda", "podi", "mwone", "mwonu", "chechi", "chetta", "chettan",
        "kollam", "kalip", "enthaada", "enthaadi", "enthada", "enthadi",
        "athaan", "athaanu", "ithaan", "ithaanu", "aayirunnu", "aayirunne",
        "poyallo", "vanno", "urango", "urangu", "urangiyo",
        "para", "paranjille", "kettilla", "kandilla", "kanditt", "kandittu",
        "thanne", "pinne", "enna", "ennu", "nammak", "namak", "ningalk",
        "avaru", "ivaru", "kure", "kore", "valare", "kurach", "korach",
        "ellam", "onnum", "aaru", "aara", "eppo", "engane", "enthina",
        "kuzhappam", "kuzhappamilla", "sheri", "sari", "seri",
        "aliya", "aliyan", "aliyo", "machu", "macha", "eda", "edi",
        "mone", "mole", "kidu", "kidilan", "shokam", "thepp", "theppu",
        "thallu", "thallathe", "pattilla", "patto", "parayalle", "nokkatte",
        "nokkikko", "vilikku", "vilikkam", "vilicho", "sathyam", "ponno"
    )

    fun detect(text: String): LanguageMode {
        val words = text.lowercase()
            .replace("[^a-z'\\s]".toRegex(), " ")
            .split("\\s+".toRegex())
            .filter { it.isNotBlank() }

        if (words.isEmpty()) return LanguageMode.ENGLISH

        var englishScore = 0
        var manglishScore = 0

        for (word in words) {
            if (ENGLISH_KEYWORDS.contains(word)) {
                englishScore += 2
            }
            if (MANGLISH_KEYWORDS.contains(word)) {
                manglishScore += 2
            }
            // Heuristic suffixes for Manglish verbs/adverbs
            if (word.endsWith("unnu") || word.endsWith("unne") || word.endsWith("ittilla") ||
                word.endsWith("aano") || word.endsWith("alle") || word.endsWith("undo") ||
                word.endsWith("aanu") || word.endsWith("allo") || word.endsWith("illa") ||
                word.endsWith("aayi") || word.endsWith("oode") || word.endsWith("kkam")) {
                manglishScore += 3
            }
            // Heuristic English endings
            if (word.endsWith("ing") || word.endsWith("ed") || word.endsWith("tion") || word.endsWith("ly")) {
                englishScore += 1
            }
        }

        return if (manglishScore > englishScore) {
            LanguageMode.MANGLISH
        } else {
            LanguageMode.ENGLISH
        }
    }
}
