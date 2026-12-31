package com.manglish.app.engine.mapper

/**
 * Deterministic offline Malayalam Unicode (\u0D00-\u0D7F) to Latin Manglish transliterator.
 * Always produces strict Latin/ASCII text with zero Malayalam Unicode characters remaining.
 */
object MalayalamTransliterator {

    private val MALAYALAM_REGEX = Regex("""[\u0D00-\u0D7F]""")

    private const val VIRAMA = '\u0D4D'
    private const val ANUSVARA = '\u0D02'
    private const val VISARGA = '\u0D03'
    private const val ZWNJ = '\u200C'
    private const val ZWJ = '\u200D'

    private val INDEPENDENT_VOWELS = mapOf(
        '\u0D05' to "a",  // അ
        '\u0D06' to "aa", // ആ
        '\u0D07' to "i",  // ഇ
        '\u0D08' to "ee", // ഈ
        '\u0D09' to "u",  // ഉ
        '\u0D0A' to "oo", // ഊ
        '\u0D0B' to "ru", // ഋ
        '\u0D0C' to "lu", // ഌ
        '\u0D0E' to "e",  // എ
        '\u0D0F' to "e",  // ഏ
        '\u0D10' to "ai", // ഐ
        '\u0D12' to "o",  // ഒ
        '\u0D13' to "o",  // ഓ
        '\u0D14' to "au", // ഔ
        '\u0D60' to "ru", // ൠ
        '\u0D61' to "lu"  // ൡ
    )

    private val CONSONANTS = mapOf(
        '\u0D15' to "k",   // ക
        '\u0D16' to "kh",  // ഖ
        '\u0D17' to "g",   // ഗ
        '\u0D18' to "gh",  // ഘ
        '\u0D19' to "ng",  // ങ
        '\u0D1A' to "ch",  // ച
        '\u0D1B' to "chh", // ഛ
        '\u0D1C' to "j",   // ജ
        '\u0D1D' to "jh",  // ഝ
        '\u0D1E' to "nj",  // ഞ
        '\u0D1F' to "t",   // ട
        '\u0D20' to "th",  // ഠ
        '\u0D21' to "d",   // ഡ
        '\u0D22' to "dh",  // ഢ
        '\u0D23' to "n",   // ണ
        '\u0D24' to "th",  // ത
        '\u0D25' to "th",  // ഥ
        '\u0D26' to "d",   // ദ
        '\u0D27' to "dh",  // ധ
        '\u0D28' to "n",   // ന
        '\u0D29' to "n",   // ഩ
        '\u0D2A' to "p",   // പ
        '\u0D2B' to "f",   // ഫ
        '\u0D2C' to "b",   // ബ
        '\u0D2D' to "bh",  // ഭ
        '\u0D2E' to "m",   // മ
        '\u0D2F' to "y",   // യ
        '\u0D30' to "r",   // ര
        '\u0D31' to "r",   // റ
        '\u0D32' to "l",   // ല
        '\u0D33' to "l",   // ള
        '\u0D34' to "zh",  // ഴ
        '\u0D35' to "v",   // വ
        '\u0D36' to "sh",  // ശ
        '\u0D37' to "sh",  // ഷ
        '\u0D38' to "s",   // സ
        '\u0D39' to "h",   // ഹ
        '\u0D3A' to "t"    // ഺ
    )

    // Multi-codepoint conjuncts matched before single consonants (longest first)
    private val CONJUNCTS = listOf(
        "ൻ്റ" to "nt",
        "ന്റ" to "nt",
        "റ്റ" to "tt",
        "ങ്ക" to "nk",
        "ങ്ങ" to "ng",
        "ഞ്ച" to "nj",
        "ഞ്ഞ" to "nj",
        "ണ്ട" to "nd",
        "ന്ത" to "nth",
        "മ്പ" to "mb",
        "ക്ഷ" to "ksh",
        "ത്ത" to "th",
        "ച്ച" to "ch"
    )

    private val VOWEL_SIGNS = mapOf(
        '\u0D3E' to "aa", // ാ
        '\u0D3F' to "i",  // ി
        '\u0D40' to "ee", // ീ
        '\u0D41' to "u",  // ു
        '\u0D42' to "oo", // ൂ
        '\u0D43' to "ru", // ൃ
        '\u0D44' to "ru", // ൄ
        '\u0D46' to "e",  // െ
        '\u0D47' to "e",  // േ
        '\u0D48' to "ai", // ൈ
        '\u0D4A' to "o",  // ൊ
        '\u0D4B' to "o",  // ോ
        '\u0D4C' to "au", // ൌ
        '\u0D57' to "au", // ൗ
        '\u0D62' to "lu", // ൢ
        '\u0D63' to "lu"  // ൣ
    )

    private val CHILLU = mapOf(
        '\u0D7A' to "n", // ൺ
        '\u0D7B' to "n", // ൻ
        '\u0D7C' to "r", // ർ
        '\u0D7D' to "l", // ൽ
        '\u0D7E' to "l", // ൾ
        '\u0D7F' to "k"  // ൿ
    )

    fun containsMalayalam(text: String): Boolean = MALAYALAM_REGEX.containsMatchIn(text)

    fun transliterate(input: String): String {
        if (input.isEmpty() || !containsMalayalam(input)) return input

        // Strip ZWNJ/ZWJ so conjunct & word-final virama checks behave predictably
        val clean = input.filter { it != ZWNJ && it != ZWJ }
        val len = clean.length
        val sb = StringBuilder(len * 2)
        var i = 0

        while (i < len) {
            // 1. Check multi-codepoint conjuncts first
            var matchedConjunct = false
            for ((seq, rom) in CONJUNCTS) {
                if (clean.startsWith(seq, i)) {
                    sb.append(rom)
                    i += seq.length
                    i = appendFollowingVowelOrInherent(clean, i, sb)
                    matchedConjunct = true
                    break
                }
            }
            if (matchedConjunct) continue

            val ch = clean[i]
            when {
                CONSONANTS.containsKey(ch) -> {
                    sb.append(CONSONANTS[ch])
                    i++
                    i = appendFollowingVowelOrInherent(clean, i, sb)
                }
                INDEPENDENT_VOWELS.containsKey(ch) -> {
                    sb.append(INDEPENDENT_VOWELS[ch])
                    i++
                }
                VOWEL_SIGNS.containsKey(ch) -> {
                    sb.append(VOWEL_SIGNS[ch])
                    i++
                }
                CHILLU.containsKey(ch) -> {
                    sb.append(CHILLU[ch])
                    i++
                }
                ch == VIRAMA -> {
                    if (isWordBoundaryNext(clean, i + 1)) {
                        sb.append('u')
                    }
                    i++
                }
                ch == ANUSVARA -> {
                    sb.append('m')
                    i++
                }
                ch == VISARGA -> {
                    sb.append('h')
                    i++
                }
                ch in '\u0D66'..'\u0D6F' -> {
                    sb.append(('0'.code + (ch.code - 0x0D66)).toChar())
                    i++
                }
                ch in '\u0D00'..'\u0D7F' -> {
                    // Drop any remaining uncommon Malayalam marks to enforce strict Latin output
                    i++
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }

        return sb.toString()
            .replace(Regex("""[ \t]{2,}"""), " ")
            .trim()
    }

    private fun appendFollowingVowelOrInherent(text: String, index: Int, sb: StringBuilder): Int {
        if (index >= text.length) {
            sb.append('a')
            return index
        }
        val next = text[index]
        return when {
            next == VIRAMA -> {
                if (isWordBoundaryNext(text, index + 1)) {
                    sb.append('u') // Samvruthokaram (e.g., ആണ് -> aanu, ഇത് -> ithu)
                }
                index + 1
            }
            VOWEL_SIGNS.containsKey(next) -> {
                sb.append(VOWEL_SIGNS[next])
                index + 1
            }
            else -> {
                sb.append('a')
                index
            }
        }
    }

    private fun isWordBoundaryNext(text: String, nextIndex: Int): Boolean {
        if (nextIndex >= text.length) return true
        val c = text[nextIndex]
        return c.isWhitespace() || c in ".,!?;:\"'()[]{}…/\\|-"
    }
}
