package com.manglish.app.engine.mapper

import com.manglish.app.domain.detector.BidirectionalLanguageDetector
import com.manglish.app.domain.detector.LanguageMode
import com.manglish.app.domain.engine.ConversionEngine
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.engine.normalizer.TextNormalizer
import com.manglish.app.engine.normalizer.TokenType

class BidirectionalLocalEngine(
    private val customPhrasesProvider: () -> Map<String, String> = { emptyMap() }
) : ConversionEngine {

    override val tier: EngineTier = EngineTier.LOCAL_DETERMINISTIC

    override suspend fun convert(request: ConversionRequest): ConversionResult {
        val startTime = System.currentTimeMillis()
        val raw = request.rawText.trim()

        val translated = if (MalayalamTransliterator.containsMalayalam(raw)) {
            val manglish = MalayalamTransliterator.transliterate(raw)
            if (request.direction == TranslationDirection.FORCE_MANGLISH_TO_ENGLISH) {
                translateManglishToEnglish(manglish)
            } else {
                manglish
            }
        } else {
            val detectedMode = when (request.direction) {
                TranslationDirection.FORCE_ENGLISH_TO_MANGLISH -> LanguageMode.ENGLISH
                TranslationDirection.FORCE_MANGLISH_TO_ENGLISH -> LanguageMode.MANGLISH
                TranslationDirection.AUTO -> BidirectionalLanguageDetector.detect(raw)
            }
            when (detectedMode) {
                LanguageMode.ENGLISH -> translateEnglishToManglish(raw)
                LanguageMode.MANGLISH -> translateManglishToEnglish(raw)
            }
        }

        val duration = System.currentTimeMillis() - startTime
        return ConversionResult.Success(
            outputText = translated,
            tierUsed = tier,
            executionTimeMs = duration
        )
    }

    private fun lookupNormalized(
        cleanKey: String,
        builtIn: Map<String, String>
    ): String? {
        val custom = customPhrasesProvider()
        for ((k, v) in custom) {
            if (k.trim().lowercase().replace("[^a-z\\s']".toRegex(), "").trim() == cleanKey && v.isNotBlank()) {
                return v.trim()
            }
        }
        return builtIn[cleanKey]
    }

    private fun lookupReverseNormalized(cleanKey: String): String? {
        val custom = customPhrasesProvider()
        for ((k, v) in custom) {
            if (v.trim().lowercase().replace("[^a-z\\s']".toRegex(), "").trim() == cleanKey && k.isNotBlank()) {
                return k.trim()
            }
        }
        return null
    }

    fun translateEnglishToManglish(input: String): String {
        val normalized = input.trim()
        val clean = normalized.lowercase().replace("[^a-z\\s']".toRegex(), "").trim()

        // 1. Custom phrase or direct dictionary lookup
        val phraseMatch = lookupNormalized(clean, BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES)
            ?: lookupReverseNormalized(clean)
        if (phraseMatch != null) {
            return preserveTrailingPunctuationAndEmojis(normalized, phraseMatch)
        }

        // 2. Token-by-token fallback
        val tokens = TextNormalizer.tokenize(input)
        val sb = StringBuilder()

        for (token in tokens) {
            when (token.type) {
                TokenType.WORD -> {
                    val wordLower = token.text.lowercase()
                    val mapped = lookupNormalized(wordLower, BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES)
                        ?: token.text
                    sb.append(mapped)
                }
                TokenType.EMOJI,
                TokenType.PUNCTUATION,
                TokenType.WHITESPACE,
                TokenType.LINE_BREAK -> {
                    sb.append(token.text)
                }
            }
        }
        return sb.toString()
    }

    fun translateManglishToEnglish(input: String): String {
        val normalized = input.trim()
        val clean = normalized.lowercase().replace("[^a-z\\s']".toRegex(), "").trim()

        // 1. Custom phrase or direct dictionary lookup
        val phraseMatch = lookupNormalized(clean, BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES)
            ?: lookupReverseNormalized(clean)
        if (phraseMatch != null) {
            return preserveTrailingPunctuationAndEmojis(normalized, phraseMatch)
        }

        // 2. Token-by-token fallback
        val tokens = TextNormalizer.tokenize(input)
        val sb = StringBuilder()

        for (token in tokens) {
            when (token.type) {
                TokenType.WORD -> {
                    val wordLower = token.text.lowercase()
                    val mapped = lookupNormalized(wordLower, BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES)
                        ?: token.text
                    sb.append(mapped)
                }
                TokenType.EMOJI,
                TokenType.PUNCTUATION,
                TokenType.WHITESPACE,
                TokenType.LINE_BREAK -> {
                    sb.append(token.text)
                }
            }
        }
        return sb.toString()
    }

    private fun preserveTrailingPunctuationAndEmojis(original: String, translated: String): String {
        val tokens = TextNormalizer.tokenize(original)
        val trailingSymbols = tokens.filter { it.type == TokenType.EMOJI || it.type == TokenType.PUNCTUATION }
        if (trailingSymbols.isEmpty()) return translated

        val sb = StringBuilder(translated)
        for (symbol in trailingSymbols) {
            if (!translated.contains(symbol.text)) {
                if (symbol.type == TokenType.EMOJI) sb.append(" ")
                sb.append(symbol.text)
            }
        }
        return sb.toString()
    }
}
