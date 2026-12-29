package com.manglish.app.domain.model

sealed class ConversionResult {
    data class Success(
        val outputText: String,
        val tierUsed: EngineTier,
        val executionTimeMs: Long
    ) : ConversionResult()

    data class Failure(
        val originalText: String,
        val errorMessage: String,
        val fallbackResult: Success? = null
    ) : ConversionResult()
}
