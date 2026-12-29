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

class BidirectionalLocalEngine : ConversionEngine {

    override val tier: EngineTier = EngineTier.LOCAL_DETERMINISTIC

    override suspend fun convert(request: ConversionRequest): ConversionResult {
        val startTime = System.currentTimeMillis()
        val raw = request.rawText.trim()

        val detectedMode = when (request.direction) {
            TranslationDirection.FORCE_ENGLISH_TO_MANGLISH -> LanguageMode.ENGLISH
            TranslationDirection.FORCE_MANGLISH_TO_ENGLISH -> LanguageMode.MANGLISH
            TranslationDirection.AUTO -> BidirectionalLanguageDetector.detect(raw)
        }

        val translated = when (detectedMode) {
            LanguageMode.ENGLISH -> translateEnglishToManglish(raw)
            LanguageMode.MANGLISH -> translateManglishToEnglish(raw)
        }

        val duration = System.currentTimeMillis() - startTime
        return ConversionResult.Success(
            outputText = translated,
            tierUsed = tier,
            executionTimeMs = duration
        )
    }

    fun translateEnglishToManglish(input: String): String {
        val normalized = input.trim()
        val clean = normalized.lowercase().replace("[^a-z\\s']".toRegex(), "").trim()

        // 1. Direct phrase lookup
        val phraseMatch = BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES[clean]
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
                    val mapped = BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES[wordLower] ?: token.text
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

        // 1. Direct phrase lookup
        val phraseMatch = BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES[clean]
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
                    val mapped = BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES[wordLower] ?: token.text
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
