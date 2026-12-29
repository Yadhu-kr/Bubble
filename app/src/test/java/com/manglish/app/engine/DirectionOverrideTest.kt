package com.manglish.app.engine

import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DirectionOverrideTest {

    private lateinit var engine: BidirectionalLocalEngine

    @Before
    fun setup() {
        engine = BidirectionalLocalEngine()
    }

    private fun containsMalayalamUnicode(text: String): Boolean {
        return text.any { it.code in 0x0D00..0x0D7F }
    }

    @Test
    fun testAutoDetectDirection() = runBlocking {
        // English -> Manglish
        val enReq = ConversionRequest("How are you?", direction = TranslationDirection.AUTO)
        val enRes = engine.convert(enReq) as ConversionResult.Success
        assertEquals("sughamaano?", enRes.outputText.lowercase())
        assertFalse(containsMalayalamUnicode(enRes.outputText))

        // Manglish -> English
        val mgReq = ConversionRequest("Sughamaano?", direction = TranslationDirection.AUTO)
        val mgRes = engine.convert(mgReq) as ConversionResult.Success
        assertEquals("How are you?", mgRes.outputText)
        assertFalse(containsMalayalamUnicode(mgRes.outputText))
    }

    @Test
    fun testForceEnglishToManglishOverride() = runBlocking {
        val req = ConversionRequest(
            rawText = "Good morning bro",
            direction = TranslationDirection.FORCE_ENGLISH_TO_MANGLISH
        )
        val res = engine.convert(req) as ConversionResult.Success
        assertTrue(res.outputText.contains("Suprabhatham", ignoreCase = true) || res.outputText.contains("morning", ignoreCase = true))
        assertFalse(containsMalayalamUnicode(res.outputText))
    }

    @Test
    fun testForceManglishToEnglishOverride() = runBlocking {
        val req = ConversionRequest(
            rawText = "Njan naale varam",
            direction = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
        )
        val res = engine.convert(req) as ConversionResult.Success
        assertEquals("I will come tomorrow", res.outputText)
        assertFalse(containsMalayalamUnicode(res.outputText))
    }
}
