package com.manglish.app.engine

import com.manglish.app.engine.normalizer.TextNormalizer
import com.manglish.app.engine.normalizer.TokenType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun `tokenize extracts emojis and maintains order`() {
        val input = "entha vishesham? 😊🔥"
        val tokens = TextNormalizer.tokenize(input)

        val emojis = tokens.filter { it.type == TokenType.EMOJI }
        assertEquals(2, emojis.size)
        assertEquals("😊", emojis[0].text)
        assertEquals("🔥", emojis[1].text)
    }

    @Test
    fun `tokenize normalizes letter elongations`() {
        val input = "sughammm"
        val tokens = TextNormalizer.tokenize(input)

        val wordToken = tokens.first { it.type == TokenType.WORD }
        assertEquals("sughamm", wordToken.text)
        assertEquals("m", wordToken.repetitionSuffix)
    }

    @Test
    fun `tokenize handles whitespace and punctuation`() {
        val input = "Hello,   world!"
        val tokens = TextNormalizer.tokenize(input)

        assertEquals(5, tokens.size)
        assertEquals("Hello", tokens[0].text)
        assertEquals(",", tokens[1].text)
        assertEquals("   ", tokens[2].text)
        assertEquals("world", tokens[3].text)
        assertEquals("!", tokens[4].text)
    }
}
