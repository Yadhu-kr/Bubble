package com.manglish.app.engine.detector

import com.manglish.app.domain.detector.ScriptDetector
import com.manglish.app.domain.model.ScriptType

class DefaultScriptDetector : ScriptDetector {

    override fun detect(text: String): ScriptType {
        if (text.isBlank()) return ScriptType.MANGLISH

        var malayalamCount = 0
        var latinCount = 0
        var totalLetters = 0

        for (ch in text) {
            when {
                ch in '\u0D00'..'\u0D7F' -> {
                    malayalamCount++
                    totalLetters++
                }
                (ch in 'a'..'z') || (ch in 'A'..'Z') -> {
                    latinCount++
                    totalLetters++
                }
            }
        }

        if (totalLetters == 0) return ScriptType.MANGLISH

        val malayalamRatio = malayalamCount.toDouble() / totalLetters
        val latinRatio = latinCount.toDouble() / totalLetters

        return when {
            malayalamRatio > 0.8 -> ScriptType.MALAYALAM_NATIVE
            latinRatio > 0.95 -> ScriptType.MANGLISH
            malayalamCount > 0 && latinCount > 0 -> ScriptType.MIXED
            else -> ScriptType.MANGLISH
        }
    }
}
