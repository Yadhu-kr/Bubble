package com.manglish.app.engine

import com.manglish.app.domain.detector.BidirectionalLanguageDetector
import com.manglish.app.domain.detector.LanguageMode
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

class BidirectionalConversionTest {

    private lateinit var engine: BidirectionalLocalEngine

    @Before
    fun setup() {
        engine = BidirectionalLocalEngine()
    }

    private fun containsMalayalamUnicode(text: String): Boolean {
        return text.any { it.code in 0x0D00..0x0D7F }
    }

    @Test
    fun testChatShortformsEnglishToManglish() = runBlocking {
        val testCases = mapOf(
            "hru" to "sughamaano",
            "wyd" to "entha cheyyunne",
            "brb" to "ippo varam",
            "gn" to "good night",
            "gm" to "good morning",
            "tc" to "nokkikko",
            "np" to "oru kuzhapavum illa",
            "idk" to "enikku ariyilla",
            "tbh" to "sathyam paranjal",
            "omg" to "ente ponno",
            "wbu" to "ninakkenthokkeya"
        )

        for ((input, expected) in testCases) {
            val req = ConversionRequest(rawText = input, direction = TranslationDirection.FORCE_ENGLISH_TO_MANGLISH)
            val result = engine.convert(req) as ConversionResult.Success
            assertEquals("Failed for input: $input", expected, result.outputText.lowercase())
            assertFalse("Malayalam unicode found in $input", containsMalayalamUnicode(result.outputText))
        }
    }

    @Test
    fun testKeralaSlangManglishToEnglish() = runBlocking {
        val testCases = mapOf(
            "scene polichu" to "It was amazing / awesome",
            "set aano" to "Is it all set / ready?",
            "scene illa" to "No problem at all",
            "kidu" to "Epic / Superb",
            "thallu" to "Showing off / Exaggerating",
            "kore aayi kanditt" to "Long time no see",
            "pinne samsarikkaam" to "Talk to you later"
        )

        for ((input, expected) in testCases) {
            val req = ConversionRequest(rawText = input, direction = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH)
            val result = engine.convert(req) as ConversionResult.Success
            assertEquals("Failed for input: $input", expected, result.outputText)
            assertFalse("Malayalam unicode found in $input", containsMalayalamUnicode(result.outputText))
        }
    }

    @Test
    fun testPureLatinAlphabetConstraint() = runBlocking {
        val phrases = listOf(
            "How are you doing bro? Where are you going?",
            "Njan naale ravile varam machane 🔥",
            "Enthokkeyund vishesham?",
            "Are you free today? Let's meet."
        )

        for (phrase in phrases) {
            val req = ConversionRequest(rawText = phrase, direction = TranslationDirection.AUTO)
            val result = engine.convert(req) as ConversionResult.Success
            assertFalse("Malayalam unicode script forbidden: ${result.outputText}", containsMalayalamUnicode(result.outputText))
        }
    }

    @Test
    fun testExpandedManglishDetectorAndCustomPhrasesAndTextCleaner() = runBlocking {
        assertEquals(LanguageMode.MANGLISH, BidirectionalLanguageDetector.detect("njn ippo evdeya"))
        assertEquals(LanguageMode.MANGLISH, BidirectionalLanguageDetector.detect("appo venda mathi"))
        assertEquals(LanguageMode.MANGLISH, BidirectionalLanguageDetector.detect("kittiyo mwone"))
        assertEquals(LanguageMode.ENGLISH, BidirectionalLanguageDetector.detect("I am reaching home now"))

        val customEngine = BidirectionalLocalEngine(
            customPhrasesProvider = { mapOf("mass vibe" to "legendary energy") }
        )
        val res = customEngine.convert(
            ConversionRequest("mass vibe", direction = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH)
        ) as ConversionResult.Success
        assertEquals("legendary energy", res.outputText)

        val cleaned = com.manglish.app.engine.normalizer.ChatTextCleaner.cleanWhatsAppCopiedText(
            "[12:04 pm, 30/12/2026] Esther: Congratulations Nadia!\n30/12/2026, 12:05 pm - Horgy: Congrats!"
        )
        assertEquals("Congratulations Nadia!\nCongrats!", cleaned)
    }
}
