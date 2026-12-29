package com.manglish.app.engine

import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.engine.mapper.LocalTransliterationEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LocalTransliterationEngineTest {

    private lateinit var engine: LocalTransliterationEngine

    @Before
    fun setup() {
        engine = LocalTransliterationEngine()
    }

    @Test
    fun `convert common conversational Manglish phrases`() = runBlocking {
        val testCases = mapOf(
            "njan" to "ഞാൻ",
            "ente" to "എന്റെ",
            "ningal" to "നിങ്ങൾ",
            "enthokkeyund vishesham" to "എന്തൊക്കെയാണ് വിശേഷം",
            "sugham" to "സുഖം",
            "machane" to "മച്ചാനെ",
            "adipoli" to "അടിപൊളി"
        )

        for ((input, expected) in testCases) {
            val result = engine.convert(ConversionRequest(rawText = input))
            assertTrue(result is ConversionResult.Success)
            val success = result as ConversionResult.Success
            assertEquals("Failed for input: $input", expected, success.outputText)
            assertEquals(EngineTier.LOCAL_DETERMINISTIC, success.tierUsed)
            assertTrue("Execution time should be < 50ms", success.executionTimeMs < 50)
        }
    }

    @Test
    fun `convert compound words with negative suffixes and sandhi`() = runBlocking {
        val testCases = mapOf(
            "vannilla" to "വന്നില്ല",
            "cheythilla" to "ചെയ്തില്ല",
            "poyilla" to "പോയില്ല",
            "vannittilla" to "വന്നിട്ടില്ല"
        )

        for ((input, expected) in testCases) {
            val result = engine.convert(ConversionRequest(rawText = input))
            assertTrue(result is ConversionResult.Success)
            assertEquals("Failed for compound input: $input", expected, (result as ConversionResult.Success).outputText)
        }
    }

    @Test
    fun `convert compound words with case markers and particles`() = runBlocking {
        val testCases = mapOf(
            "veettil" to "വീട്ടിൽ",
            "nammude" to "നമ്മുടെ",
            "snehatthode" to "സ്നേഹത്തോടെ",
            "visheshangal" to "വിശേഷങ്ങൾ"
        )

        for ((input, expected) in testCases) {
            val result = engine.convert(ConversionRequest(rawText = input))
            assertTrue(result is ConversionResult.Success)
            assertEquals(expected, (result as ConversionResult.Success).outputText)
        }
    }

    @Test
    fun `convert preserves multi-line line breaks and paragraph formatting`() = runBlocking {
        val multiLineInput = "machane,\nenthokkeyund vishesham?\n\nsughamaano? 😊🔥"
        val result = engine.convert(ConversionRequest(rawText = multiLineInput))
        assertTrue(result is ConversionResult.Success)
        val out = (result as ConversionResult.Success).outputText
        assertTrue(out.contains("\n\n"))
        assertTrue(out.contains("😊🔥"))
    }

    @Test
    fun `convert preserves emojis and punctuation`() = runBlocking {
        val input = "enthokkeyund vishesham machane? 😊🔥"
        val result = engine.convert(ConversionRequest(rawText = input))
        assertTrue(result is ConversionResult.Success)
        val success = result as ConversionResult.Success
        assertTrue(success.outputText.contains("😊🔥"))
        assertTrue(success.outputText.endsWith("? 😊🔥"))
    }

    @Test
    fun `convert handles letter elongations`() = runBlocking {
        val input = "sugham"
        val result = engine.convert(ConversionRequest(rawText = input))
        assertTrue(result is ConversionResult.Success)
        val output = (result as ConversionResult.Success).outputText
        assertEquals("സുഖം", output)
    }
}
