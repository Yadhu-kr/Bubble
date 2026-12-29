package com.manglish.app.domain.detector

import com.manglish.app.domain.model.ScriptType

interface ScriptDetector {
    fun detect(text: String): ScriptType
}
