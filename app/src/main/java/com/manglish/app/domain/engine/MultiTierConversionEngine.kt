package com.manglish.app.domain.engine

import com.manglish.app.ai.provider.AiConversionProvider
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import kotlinx.coroutines.withTimeoutOrNull

class MultiTierConversionEngine(
    private val localEngine: BidirectionalLocalEngine,
    private val aiProvider: AiConversionProvider?,
    private val isNetworkOnlineProvider: () -> Boolean = { true },
    private val apiKeyProvider: () -> String? = { null },
    private val apiKeysProvider: (() -> List<String>)? = null,
    private val keyPool: ApiKeyPool = ApiKeyPool.shared,
    private val singleAttemptTimeoutMs: Long = 7000L,
    private val batchAttemptTimeoutMs: Long = 10000L
) : ConversionEngine {

    override val tier: EngineTier = EngineTier.LOCAL_CONTEXT_AWARE

    private fun resolveApiKeys(): List<String> {
        val fromPool = apiKeysProvider?.invoke()
        val raw = if (fromPool != null) {
            fromPool
        } else {
            listOfNotNull(apiKeyProvider())
        }
        return raw.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    override suspend fun convert(request: ConversionRequest): ConversionResult {
        val keys = resolveApiKeys()
        val isNetworkOnline = isNetworkOnlineProvider()

        val shouldAttemptAi = request.allowAiFallback &&
            aiProvider != null &&
            keys.isNotEmpty() &&
            isNetworkOnline

        var aiFailureMessage: String? = null
        if (shouldAttemptAi) {
            val maxAttempts = minOf(keys.size, 4)
            val tried = mutableSetOf<String>()
            var pickRandomNext = false
            val perAttemptMs = if (keys.size > 1) {
                minOf(request.timeoutMs, singleAttemptTimeoutMs).coerceAtLeast(2500L)
            } else {
                request.timeoutMs
            }

            for (attempt in 0 until maxAttempts) {
                val key = if (pickRandomNext) {
                    keyPool.pickRandomUntried(keys, tried)
                } else {
                    keyPool.pickNextKey(keys, tried)
                } ?: break
                tried.add(key)

                val attemptRequest = request.copy(timeoutMs = perAttemptMs)
                val aiResult = try {
                    withTimeoutOrNull(perAttemptMs) {
                        aiProvider.convert(attemptRequest, key)
                    }
                } catch (e: Exception) {
                    ConversionResult.Failure(
                        originalText = request.rawText,
                        errorMessage = "AI Provider exception: ${e.message}"
                    )
                }

                if (aiResult == null) {
                    keyPool.recordFailure(key, "timed out")
                    aiFailureMessage = "Translation timed out"
                    pickRandomNext = true
                    continue
                }

                if (aiResult is ConversionResult.Success && aiResult.outputText.isNotBlank()) {
                    keyPool.markSuccess(key)
                    return aiResult
                }

                if (aiResult is ConversionResult.Failure) {
                    aiFailureMessage = aiResult.errorMessage
                    keyPool.recordFailure(key, aiResult.errorMessage)
                    pickRandomNext = keyPool.isTimeoutError(aiResult.errorMessage)
                } else {
                    aiFailureMessage = "Empty response received from AI provider."
                    pickRandomNext = false
                }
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
        direction: TranslationDirection = TranslationDirection.AUTO
    ): BatchConversionOutcome {
        if (messages.isEmpty()) return BatchConversionOutcome(emptyList(), usedAi = false)

        val keys = resolveApiKeys()
        val isNetworkOnline = isNetworkOnlineProvider()

        val shouldAttemptAi = aiProvider != null &&
            keys.isNotEmpty() &&
            isNetworkOnline

        var failureReason: String? = null
        if (shouldAttemptAi) {
            val maxAttempts = minOf(keys.size, 4)
            val tried = mutableSetOf<String>()
            var pickRandomNext = false

            for (attempt in 0 until maxAttempts) {
                val key = if (pickRandomNext) {
                    keyPool.pickRandomUntried(keys, tried)
                } else {
                    keyPool.pickNextKey(keys, tried)
                } ?: break
                tried.add(key)

                val batchResult = try {
                    withTimeoutOrNull(batchAttemptTimeoutMs) {
                        aiProvider.convertBatch(messages, direction, key)
                    }
                } catch (e: Exception) {
                    failureReason = e.localizedMessage ?: e.javaClass.simpleName
                    keyPool.recordFailure(key, failureReason)
                    pickRandomNext = keyPool.isTimeoutError(failureReason)
                    continue
                }

                if (batchResult == null) {
                    failureReason = "timed out"
                    keyPool.recordFailure(key, failureReason)
                    pickRandomNext = true
                    continue
                }

                if (batchResult.size == messages.size && batchResult.all { it.isNotBlank() }) {
                    val substantialIndices = messages.indices.filter { messages[it].trim().length > 3 }
                    val anySubstantialTranslated = substantialIndices.isEmpty() || substantialIndices.any { idx ->
                        !batchResult[idx].trim().equals(messages[idx].trim(), ignoreCase = true)
                    }
                    if (anySubstantialTranslated) {
                        keyPool.markSuccess(key)
                        return BatchConversionOutcome(batchResult, usedAi = true)
                    } else {
                        failureReason = "AI returned unchanged text"
                        keyPool.recordFailure(key, failureReason)
                        pickRandomNext = false
                    }
                } else {
                    failureReason = aiProvider.lastError ?: "AI returned empty batch"
                    keyPool.recordFailure(key, failureReason)
                    pickRandomNext = keyPool.isTimeoutError(failureReason)
                }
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
        direction: TranslationDirection = TranslationDirection.AUTO
    ): List<String> {
        return convertBatchWithStatus(messages, direction).translations
    }
}
