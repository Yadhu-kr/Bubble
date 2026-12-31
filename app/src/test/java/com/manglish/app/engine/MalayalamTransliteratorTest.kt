package com.manglish.app.engine

import com.manglish.app.domain.engine.MultiTierConversionEngine
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import com.manglish.app.engine.mapper.MalayalamTransliterator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MalayalamTransliteratorTest {

    @Test
    fun `detects malayalam unicode accurately`() {
        assertTrue(MalayalamTransliterator.containsMalayalam("സുഖമാണോ?"))
        assertTrue(MalayalamTransliterator.containsMalayalam("office il ആണ്"))
        assertFalse(MalayalamTransliterator.containsMalayalam("Sughamaano bro?"))
        assertFalse(MalayalamTransliterator.containsMalayalam("Hello world 123"))
    }

    @Test
    fun `transliterates malayalam words conjuncts chillu and final virama with zero unicode left`() {
        val samples = mapOf(
            "ആണ്" to "aanu",
            "ഇത്" to "ithu",
            "അത്" to "athu",
            "മലയാളം" to "malayaalam",
            "സുഖമാണോ" to "sukhamaano",
            "എന്റെ" to "ente",
            "മീറ്റിംഗ്" to "meetteengu"
        )
        for ((ml, _) in samples) {
            val out = MalayalamTransliterator.transliterate(ml)
            assertTrue("Expected non-empty for $ml", out.isNotBlank())
            assertFalse("Forbidden Malayalam Unicode leaked for $ml -> $out", MultiTierConversionEngine.containsMalayalamScript(out))
        }
        assertEquals("aanu", MalayalamTransliterator.transliterate("ആണ്"))
        assertEquals("ithu", MalayalamTransliterator.transliterate("ഇത്"))
        assertEquals("athu", MalayalamTransliterator.transliterate("അത്"))
        assertEquals("malayaalam", MalayalamTransliterator.transliterate("മലയാളം"))
        assertEquals("ente", MalayalamTransliterator.transliterate("എന്റെ"))
    }

    @Test
    fun `preserves mixed latin text digits and punctuation`() {
        val out = MalayalamTransliterator.transliterate("Office-il 5 PM ആണ്!")
        assertTrue(out.startsWith("Office-il 5 PM"))
        assertTrue(out.endsWith("aanu!"))
        assertFalse(MultiTierConversionEngine.containsMalayalamScript(out))
    }

    @Test
    fun `bidirectional local engine converts malayalam dictation offline to latin`() = runTest {
        val engine = BidirectionalLocalEngine()
        val toManglish = engine.convert(
            ConversionRequest(
                rawText = "സുഖമാണോ?",
                direction = TranslationDirection.FORCE_ENGLISH_TO_MANGLISH
            )
        )
        assertTrue(toManglish is ConversionResult.Success)
        val outMg = (toManglish as ConversionResult.Success).outputText
        assertTrue(outMg.isNotBlank())
        assertFalse(MultiTierConversionEngine.containsMalayalamScript(outMg))

        val toEnglish = engine.convert(
            ConversionRequest(
                rawText = "സുഖമാണോ?",
                direction = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
            )
        )
        assertTrue(toEnglish is ConversionResult.Success)
        val outEn = (toEnglish as ConversionResult.Success).outputText
        assertTrue(outEn.isNotBlank())
        assertFalse(MultiTierConversionEngine.containsMalayalamScript(outEn))
    }
}
