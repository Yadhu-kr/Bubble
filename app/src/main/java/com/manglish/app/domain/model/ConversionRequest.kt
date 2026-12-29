package com.manglish.app.domain.model

data class ConversionRequest(
    val rawText: String,
    val direction: TranslationDirection = TranslationDirection.AUTO,
    val preserveChatStyle: Boolean = true,
    val allowAiFallback: Boolean = true,
    val timeoutMs: Long = 1200L
)
