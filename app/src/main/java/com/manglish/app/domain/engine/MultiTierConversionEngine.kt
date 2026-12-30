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
    private val batchAttemptTimeoutMs: Long = 10000L,
    private val fallbackAiProvider: AiConversionProvider? = null,
    private val fallbackApiKeysProvider: (() -> List<String>)? = null
) : ConversionEngine {

    companion object {
        private val MALAYALAM_UNICODE_REGEX = Regex("""[\u0D00-\u0D7F]""")

        fun containsMalayalamScript(text: String): Boolean =
            MALAYALAM_UNICODE_REGEX.containsMatchIn(text)
    }

    override val tier: EngineTier = EngineTier.LOCAL_CONTEXT_AWARE

    private fun resolveApiKeys(
        explicitProvider: (() -> List<String>)?,
        singleProvider: (() -> String?)?
    ): List<String> {
        val raw = if (explicitProvider != null) {
            explicitProvider.invoke()
        } else {
            listOfNotNull(singleProvider?.invoke())
        }
        return raw.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    private suspend fun attemptProviderConvert(
        provider: AiConversionProvider,
        keys: List<String>,
        request: ConversionRequest
    ): Pair<ConversionResult.Success?, String?> {
        var aiFailureMessage: String? = null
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
                    provider.convert(attemptRequest, key)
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
                if (containsMalayalamScript(aiResult.outputText)) {
                    // Strict Latin-only guardrail: retry once explicitly asking for Latin letters only
                    val retryReq = attemptRequest.copy(
                        rawText = "Rewrite strictly in Latin/English letters ONLY (zero Malayalam Unicode characters): ${aiResult.outputText}"
                    )
                    val retryRes = try {
                        withTimeoutOrNull(perAttemptMs) { provider.convert(retryReq, key) }
                    } catch (_: Exception) {
                        null
                    }
                    if (retryRes is ConversionResult.Success &&
                        retryRes.outputText.isNotBlank() &&
                        !containsMalayalamScript(retryRes.outputText)
                    ) {
                        keyPool.markSuccess(key)
                        return retryRes to null
                    }
                    aiFailureMessage = "AI returned forbidden Malayalam script"
                    pickRandomNext = false
                    continue
                }
                keyPool.markSuccess(key)
                return aiResult to null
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
        return null to aiFailureMessage
    }

    override suspend fun convert(request: ConversionRequest): ConversionResult {
        val isNetworkOnline = isNetworkOnlineProvider()
        var lastAiFailure: String? = null

        if (request.allowAiFallback && isNetworkOnline) {
            val primaryKeys = resolveApiKeys(apiKeysProvider, apiKeyProvider)
            if (aiProvider != null && primaryKeys.isNotEmpty()) {
                val (hit, err) = attemptProviderConvert(aiProvider, primaryKeys, request)
                if (hit != null) return hit
                lastAiFailure = err
            }

            val secondaryKeys = resolveApiKeys(fallbackApiKeysProvider, null)
            if (fallbackAiProvider != null && secondaryKeys.isNotEmpty()) {
                val (hit, err) = attemptProviderConvert(fallbackAiProvider, secondaryKeys, request)
                if (hit != null) return hit
                if (lastAiFailure == null) lastAiFailure = err
            }
        }

        // Tier 1: Local Bidirectional Engine
        val localResult = localEngine.convert(request)
        if (localResult is ConversionResult.Success &&
            localResult.outputText.trim() != request.rawText.trim() &&
            !containsMalayalamScript(localResult.outputText)
        ) {
            return localResult
        }

        if (lastAiFailure != null) {
            return ConversionResult.Failure(
                originalText = request.rawText,
                errorMessage = lastAiFailure
            )
        }

        return localResult
    }

    data class BatchConversionOutcome(
        val translations: List<String>,
        val usedAi: Boolean,
        val errorMessage: String? = null
    )

    private suspend fun attemptProviderBatch(
        provider: AiConversionProvider,
        keys: List<String>,
        messages: List<String>,
        direction: TranslationDirection
    ): Pair<List<String>?, String?> {
        var failureReason: String? = null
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
                    provider.convertBatch(messages, direction, key)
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
                if (batchResult.any { containsMalayalamScript(it) }) {
                    failureReason = "AI returned forbidden Malayalam script"
                    pickRandomNext = false
                    continue
                }
                val substantialIndices = messages.indices.filter { messages[it].trim().length > 3 }
                val anySubstantialTranslated = substantialIndices.isEmpty() || substantialIndices.any { idx ->
                    !batchResult[idx].trim().equals(messages[idx].trim(), ignoreCase = true)
                }
                if (anySubstantialTranslated) {
                    keyPool.markSuccess(key)
                    return batchResult to null
                } else {
                    failureReason = "AI returned unchanged text"
                    keyPool.recordFailure(key, failureReason)
                    pickRandomNext = false
                }
            } else {
                failureReason = provider.lastError ?: "AI returned empty batch"
                keyPool.recordFailure(key, failureReason)
                pickRandomNext = keyPool.isTimeoutError(failureReason)
            }
        }
        return null to failureReason
    }

    suspend fun convertBatchWithStatus(
        messages: List<String>,
        direction: TranslationDirection = TranslationDirection.AUTO
    ): BatchConversionOutcome {
        if (messages.isEmpty()) return BatchConversionOutcome(emptyList(), usedAi = false)

        val isNetworkOnline = isNetworkOnlineProvider()
        var failureReason: String? = null

        if (isNetworkOnline) {
            val primaryKeys = resolveApiKeys(apiKeysProvider, apiKeyProvider)
            if (aiProvider != null && primaryKeys.isNotEmpty()) {
                val (hit, err) = attemptProviderBatch(aiProvider, primaryKeys, messages, direction)
                if (hit != null) return BatchConversionOutcome(hit, usedAi = true)
                failureReason = err
            }

            val secondaryKeys = resolveApiKeys(fallbackApiKeysProvider, null)
            if (fallbackAiProvider != null && secondaryKeys.isNotEmpty()) {
                val (hit, err) = attemptProviderBatch(fallbackAiProvider, secondaryKeys, messages, direction)
                if (hit != null) return BatchConversionOutcome(hit, usedAi = true)
                if (failureReason == null) failureReason = err
            }
        }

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
