package com.manglish.app.domain.usecase

import com.manglish.app.domain.engine.ConversionEngine
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.domain.model.TranslationDirection

class ConvertTextUseCase(
    private val conversionEngine: ConversionEngine
) {
    suspend operator fun invoke(
        rawText: String,
        direction: TranslationDirection = TranslationDirection.AUTO,
        preserveChatStyle: Boolean = true,
        allowAiFallback: Boolean = true,
        timeoutMs: Long = 15000L
    ): ConversionResult {
        if (rawText.isBlank()) {
            return ConversionResult.Success(
                outputText = rawText,
                tierUsed = EngineTier.LOCAL_DETERMINISTIC,
                executionTimeMs = 0L
            )
        }

        val request = ConversionRequest(
            rawText = rawText,
            direction = direction,
            preserveChatStyle = preserveChatStyle,
            allowAiFallback = allowAiFallback,
            timeoutMs = timeoutMs
        )

        return conversionEngine.convert(request)
    }
}
