package com.manglish.app.engine.normalizer

import java.util.regex.Pattern

data class NormalizedToken(
    val text: String,
    val type: TokenType,
    val repetitionSuffix: String = ""
)

enum class TokenType {
    WORD,
    EMOJI,
    PUNCTUATION,
    WHITESPACE,
    LINE_BREAK
}

object TextNormalizer {

    // Regex to match consecutive 3+ identical letters for elongation handling
    private val ELONGATION_PATTERN = Pattern.compile("([a-zA-Z])\\1{2,}")

    fun tokenize(input: String): List<NormalizedToken> {
        if (input.isEmpty()) return emptyList()

        val tokens = mutableListOf<NormalizedToken>()
        var i = 0
        val len = input.length

        while (i < len) {
            val codePoint = input.codePointAt(i)
            val charCount = Character.charCount(codePoint)
            val substr = input.substring(i, i + charCount)

            when {
                // Line breaks (preserve \r\n, \n, \r)
                substr == "\r" || substr == "\n" -> {
                    val sb = StringBuilder()
                    while (i < len && (input[i] == '\r' || input[i] == '\n')) {
                        sb.append(input[i])
                        i++
                    }
                    tokens.add(NormalizedToken(sb.toString(), TokenType.LINE_BREAK))
                }
                // Whitespace (spaces, tabs)
                Character.isWhitespace(codePoint) -> {
                    val sb = StringBuilder()
                    while (i < len && Character.isWhitespace(input.codePointAt(i)) && input[i] != '\r' && input[i] != '\n') {
                        val cp = input.codePointAt(i)
                        val cc = Character.charCount(cp)
                        sb.append(input.substring(i, i + cc))
                        i += cc
                    }
                    tokens.add(NormalizedToken(sb.toString(), TokenType.WHITESPACE))
                }
                isEmoji(codePoint) -> {
                    tokens.add(NormalizedToken(substr, TokenType.EMOJI))
                    i += charCount
                }
                isPunctuation(codePoint) -> {
                    val sb = StringBuilder()
                    while (i < len && isPunctuation(input.codePointAt(i)) && !isEmoji(input.codePointAt(i))) {
                        val cp = input.codePointAt(i)
                        val cc = Character.charCount(cp)
                        sb.append(input.substring(i, i + cc))
                        i += cc
                    }
                    tokens.add(NormalizedToken(sb.toString(), TokenType.PUNCTUATION))
                }
                else -> {
                    // Collect word characters (letters, digits, symbols)
                    val sb = StringBuilder()
                    while (i < len) {
                        val cp = input.codePointAt(i)
                        val cc = Character.charCount(cp)
                        if (Character.isWhitespace(cp) || isPunctuation(cp) || isEmoji(cp) || input[i] == '\r' || input[i] == '\n') {
                            break
                        }
                        sb.append(input.substring(i, i + cc))
                        i += cc
                    }
                    val word = sb.toString()
                    val normalized = normalizeElongation(word)
                    tokens.add(normalized)
                }
            }
        }
        return tokens
    }

    private fun normalizeElongation(word: String): NormalizedToken {
        val matcher = ELONGATION_PATTERN.matcher(word)
        if (matcher.find()) {
            val repeatedChar = matcher.group(1) ?: return NormalizedToken(word, TokenType.WORD)
            val fullMatch = matcher.group(0) ?: return NormalizedToken(word, TokenType.WORD)
            val excessCount = fullMatch.length - 2
            val collapsedWord = matcher.replaceFirst("$repeatedChar$repeatedChar")
            val suffix = repeatedChar.repeat(excessCount)
            return NormalizedToken(collapsedWord, TokenType.WORD, suffix)
        }
        return NormalizedToken(word, TokenType.WORD)
    }

    fun isEmoji(codePoint: Int): Boolean {
        val type = Character.getType(codePoint)
        return type == Character.SURROGATE.toInt() ||
                type == Character.OTHER_SYMBOL.toInt() ||
                (codePoint in 0x1F300..0x1FAFF) ||
                (codePoint in 0x2600..0x27BF) ||
                (codePoint in 0xFE00..0xFE0F)
    }

    fun isPunctuation(codePoint: Int): Boolean {
        val type = Character.getType(codePoint)
        return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
                type == Character.DASH_PUNCTUATION.toInt() ||
                type == Character.START_PUNCTUATION.toInt() ||
                type == Character.END_PUNCTUATION.toInt() ||
                type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
                type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
                type == Character.OTHER_PUNCTUATION.toInt() ||
                type == Character.MATH_SYMBOL.toInt() ||
                type == Character.CURRENCY_SYMBOL.toInt()
    }
}
