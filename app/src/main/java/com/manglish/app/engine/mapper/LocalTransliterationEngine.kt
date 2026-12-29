package com.manglish.app.engine.mapper

import com.manglish.app.domain.engine.ConversionEngine
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.engine.normalizer.NormalizedToken
import com.manglish.app.engine.normalizer.TextNormalizer
import com.manglish.app.engine.normalizer.TokenType

class LocalTransliterationEngine : ConversionEngine {

    override val tier: EngineTier = EngineTier.LOCAL_DETERMINISTIC

    override suspend fun convert(request: ConversionRequest): ConversionResult {
        val startTime = System.currentTimeMillis()
        val tokens = TextNormalizer.tokenize(request.rawText)
        val sb = StringBuilder()

        for (token in tokens) {
            when (token.type) {
                TokenType.WORD -> {
                    val transliterated = transliterateWord(token)
                    sb.append(transliterated)
                }
                TokenType.EMOJI,
                TokenType.PUNCTUATION,
                TokenType.WHITESPACE,
                TokenType.LINE_BREAK -> {
                    sb.append(token.text)
                }
            }
        }

        val duration = System.currentTimeMillis() - startTime
        return ConversionResult.Success(
            outputText = sb.toString(),
            tierUsed = tier,
            executionTimeMs = duration
        )
    }

    fun transliterateWord(token: NormalizedToken): String {
        val word = token.text
        val lower = word.lowercase()

        // 1. Direct match in common chat dictionary
        val exactMatch = MalayalamUnicodeTables.COMMON_CHAT_WORDS[lower]
        if (exactMatch != null) {
            return applyElongation(exactMatch, token.repetitionSuffix)
        }

        // 2. Morphological Suffix & Sandhi resolution (e.g. vannilla, cheythittilla, veettil, nammude)
        val compoundMatch = SuffixSandhiResolver.resolveCompound(lower) { stem ->
            MalayalamUnicodeTables.COMMON_CHAT_WORDS[stem]
        }
        if (compoundMatch != null) {
            return applyElongation(compoundMatch, token.repetitionSuffix)
        }

        // 3. Transliterate syllabically using Unicode table
        val result = StringBuilder()
        var i = 0
        val len = word.length

        while (i < len) {
            // Check for anusvara at word ending ("am", "um", "m")
            if ((i == len - 2 && (lower.endsWith("am") || lower.endsWith("um"))) ||
                (i == len - 1 && lower[i] == 'm' && result.isNotEmpty())
            ) {
                if (lower.substring(i) == "am" || lower.substring(i) == "um") {
                    result.append(MalayalamUnicodeTables.ANUSVARA)
                    i += 2
                    continue
                } else if (lower[i] == 'm') {
                    result.append(MalayalamUnicodeTables.ANUSVARA)
                    i += 1
                    continue
                }
            }

            // Check for Consonants & Conjuncts
            var matchedConsonant: String? = null
            var matchedConsonantKey: String? = null

            for ((key, value) in MalayalamUnicodeTables.CONJUNCTS) {
                if (lower.startsWith(key, i)) {
                    matchedConsonant = value
                    matchedConsonantKey = key
                    break
                }
            }

            if (matchedConsonant != null && matchedConsonantKey != null) {
                i += matchedConsonantKey.length

                // Check for trailing vowel sign
                var matchedVowelSign: String? = null
                var matchedVowelKey: String? = null

                for ((vKey, vSign) in MalayalamUnicodeTables.VOWEL_SIGNS) {
                    if (lower.startsWith(vKey, i)) {
                        matchedVowelSign = vSign
                        matchedVowelKey = vKey
                        break
                    }
                }

                if (matchedVowelSign != null && matchedVowelKey != null) {
                    // Consonant + Vowel
                    result.append(matchedConsonant)
                    result.append(matchedVowelSign)
                    i += matchedVowelKey.length
                } else {
                    // Consonant with no following vowel
                    val isWordEnd = (i >= len)
                    val chillu = if (isWordEnd) MalayalamUnicodeTables.CHILLU_MAP[matchedConsonantKey] else null

                    if (chillu != null) {
                        result.append(chillu)
                    } else {
                        // Keep virama (halant)
                        result.append(matchedConsonant)
                        result.append(MalayalamUnicodeTables.VIRAMA)
                    }
                }
                continue
            }

            // Check for Independent Vowels (at start of syllable or word)
            var matchedIndVowel: String? = null
            var matchedIndVowelKey: String? = null

            for ((vKey, vVal) in MalayalamUnicodeTables.INDEPENDENT_VOWELS) {
                if (lower.startsWith(vKey, i)) {
                    matchedIndVowel = vVal
                    matchedIndVowelKey = vKey
                    break
                }
            }

            if (matchedIndVowel != null && matchedIndVowelKey != null) {
                result.append(matchedIndVowel)
                i += matchedIndVowelKey.length
                continue
            }

            // Fallback: append original char
            result.append(word[i])
            i++
        }

        val baseTransliterated = result.toString()
        return applyElongation(baseTransliterated, token.repetitionSuffix)
    }

    private fun applyElongation(base: String, suffix: String): String {
        if (suffix.isEmpty() || base.isEmpty()) return base
        val lastChar = base.last()
        return base + lastChar.toString().repeat(suffix.length)
    }
}
