package com.manglish.app.ai.provider

import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.TranslationDirection

interface AiConversionProvider {
    val providerName: String
    val lastError: String?
        get() = null
    suspend fun convert(request: ConversionRequest, apiKey: String? = null): ConversionResult

    suspend fun convertBatch(
        messages: List<String>,
        direction: TranslationDirection = TranslationDirection.AUTO,
        apiKey: String? = null
    ): List<String> {
        return messages.map { msg ->
            val res = convert(ConversionRequest(rawText = msg, direction = direction), apiKey)
            if (res is ConversionResult.Success) res.outputText else msg
        }
    }
}
