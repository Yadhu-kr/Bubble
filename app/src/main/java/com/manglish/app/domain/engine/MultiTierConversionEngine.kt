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

    data class BatchConversionOutcome(
        val translations: List<String>,
        val usedAi: Boolean,
        val errorMessage: String? = null
    )

    suspend fun convertBatchWithStatus(
        messages: List<String>,
        direction: com.manglish.app.domain.model.TranslationDirection = com.manglish.app.domain.model.TranslationDirection.AUTO
    ): BatchConversionOutcome {
        if (messages.isEmpty()) return BatchConversionOutcome(emptyList(), usedAi = false)

        val apiKey = apiKeyProvider()
        val isNetworkOnline = isNetworkOnlineProvider()

        val shouldAttemptAi = aiProvider != null &&
                !apiKey.isNullOrBlank() &&
                isNetworkOnline

        var failureReason: String? = null
        if (shouldAttemptAi) {
            try {
                val batchResult = aiProvider.convertBatch(messages, direction, apiKey)
                if (batchResult.size == messages.size && batchResult.all { it.isNotBlank() }) {
                    val substantialIndices = messages.indices.filter { messages[it].trim().length > 3 }
                    val anySubstantialTranslated = substantialIndices.isEmpty() || substantialIndices.any { idx ->
                        !batchResult[idx].trim().equals(messages[idx].trim(), ignoreCase = true)
                    }
                    if (anySubstantialTranslated) {
                        return BatchConversionOutcome(batchResult, usedAi = true)
                    } else {
                        failureReason = "AI returned unchanged text"
                    }
                } else {
                    failureReason = aiProvider.lastError ?: "AI returned empty batch"
                }
            } catch (e: Exception) {
                failureReason = e.localizedMessage ?: e.javaClass.simpleName
            }
        }

        // Fallback: Local engine for each message
        val localList = messages.map { msg ->
            val local = localEngine.convert(ConversionRequest(rawText = msg, direction = direction))
            if (local is ConversionResult.Success) local.outputText else msg
        }
        return BatchConversionOutcome(localList, usedAi = false, errorMessage = failureReason)
    }

    suspend fun convertBatch(
        messages: List<String>,
        direction: com.manglish.app.domain.model.TranslationDirection = com.manglish.app.domain.model.TranslationDirection.AUTO
    ): List<String> {
        return convertBatchWithStatus(messages, direction).translations
    }
}
