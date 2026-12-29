package com.manglish.app.engine

import com.manglish.app.domain.model.ScriptType
import com.manglish.app.engine.detector.DefaultScriptDetector
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class DefaultScriptDetectorTest {

    private lateinit var detector: DefaultScriptDetector

    @Before
    fun setup() {
        detector = DefaultScriptDetector()
    }

    @Test
    fun `detects pure Malayalam native script`() {
        val input = "എന്തൊക്കെയാണ് വിശേഷം?"
        assertEquals(ScriptType.MALAYALAM_NATIVE, detector.detect(input))
    }

    @Test
    fun `detects Manglish latin script`() {
        val input = "enthokkeyund vishesham machane?"
        assertEquals(ScriptType.MANGLISH, detector.detect(input))
    }

    @Test
    fun `detects mixed script`() {
        val input = "vishesham എന്താണ്?"
        assertEquals(ScriptType.MIXED, detector.detect(input))
    }
}
