package com.manglish.app.domain.usecase

import com.manglish.app.domain.detector.ScriptDetector
import com.manglish.app.domain.model.ScriptType

class DetectScriptUseCase(
    private val scriptDetector: ScriptDetector
) {
    operator fun invoke(text: String): ScriptType {
        return scriptDetector.detect(text)
    }
}
