package com.manglish.app.domain.engine

import com.manglish.app.ai.provider.AiConversionProvider
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.engine.mapper.BidirectionalLocalEngine

class MultiTierConversionEngine(
    private val localEngine: BidirectionalLocalEngine,
    private val aiProvider: AiConversionProvider?,
    private val isNetworkOnlineProvider: () -> Boolean = { true },
    private val apiKeyProvider: () -> String? = { null }
) : ConversionEngine {

    override val tier: EngineTier = EngineTier.LOCAL_CONTEXT_AWARE

    override suspend fun convert(request: ConversionRequest): ConversionResult {
        val apiKey = apiKeyProvider()
        val isNetworkOnline = isNetworkOnlineProvider()

        val shouldAttemptAi = request.allowAiFallback &&
                aiProvider != null &&
                !apiKey.isNullOrBlank() &&
                isNetworkOnline

        var aiFailureMessage: String? = null
        if (shouldAttemptAi) {
            val aiResult = try {
                aiProvider.convert(request, apiKey)
            } catch (e: Exception) {
                ConversionResult.Failure(
                    originalText = request.rawText,
                    errorMessage = "AI Provider exception: ${e.message}"
                )
            }

            if (aiResult is ConversionResult.Success && aiResult.outputText.isNotBlank()) {
                return aiResult
            } else if (aiResult is ConversionResult.Failure) {
                aiFailureMessage = aiResult.errorMessage
            }
        }

        // Tier 1: Local Bidirectional Engine
        val localResult = localEngine.convert(request)
        if (localResult is ConversionResult.Success && localResult.outputText.trim() != request.rawText.trim()) {
            return localResult
        }

        // If local engine didn't change the text and AI failed, report the AI failure
        if (aiFailureMessage != null) {
            return ConversionResult.Failure(
                originalText = request.rawText,
                errorMessage = aiFailureMessage
            )
        }

        return localResult
    }

    suspend fun convertBatch(
        messages: List<String>,
        direction: com.manglish.app.domain.model.TranslationDirection = com.manglish.app.domain.model.TranslationDirection.AUTO
    ): List<String> {
        if (messages.isEmpty()) return emptyList()

        val apiKey = apiKeyProvider()
        val isNetworkOnline = isNetworkOnlineProvider()

        val shouldAttemptAi = aiProvider != null &&
                !apiKey.isNullOrBlank() &&
                isNetworkOnline

        if (shouldAttemptAi) {
            try {
                val batchResult = aiProvider.convertBatch(messages, direction, apiKey)
                if (batchResult.isNotEmpty() && batchResult.size == messages.size) {
                    return batchResult
                }
            } catch (_: Exception) {}
        }

        // Fallback: Local engine for each message
        return messages.map { msg ->
            val local = localEngine.convert(ConversionRequest(rawText = msg, direction = direction))
            if (local is ConversionResult.Success) local.outputText else msg
        }
    }
}
