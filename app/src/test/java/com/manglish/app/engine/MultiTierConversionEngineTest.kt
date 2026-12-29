package com.manglish.app.engine

import com.manglish.app.ai.provider.AiConversionProvider
import com.manglish.app.domain.engine.MultiTierConversionEngine
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MultiTierConversionEngineTest {

    private lateinit var localEngine: BidirectionalLocalEngine

    @Before
    fun setup() {
        localEngine = BidirectionalLocalEngine()
    }

    @Test
    fun `fallback to local engine when AI provider fails or throws`() = runBlocking {
        val failingAiProvider = object : AiConversionProvider {
            override val providerName: String = "FailingProvider"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Failure(
                    originalText = request.rawText,
                    errorMessage = "Simulated Network Timeout"
                )
            }
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = failingAiProvider,
            isNetworkOnlineProvider = { true },
            apiKeyProvider = { "fake_api_key" }
        )

        val request = ConversionRequest(rawText = "how are you")
        val result = engine.convert(request)

        assertTrue("Result should succeed via local fallback", result is ConversionResult.Success)
        val success = result as ConversionResult.Success
        assertEquals(EngineTier.LOCAL_DETERMINISTIC, success.tierUsed)
        assertEquals("sughamaano", success.outputText)
    }

    @Test
    fun `uses local engine directly when offline`() = runBlocking {
        var aiCalled = false
        val mockAiProvider = object : AiConversionProvider {
            override val providerName: String = "MockProvider"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                aiCalled = true
                return ConversionResult.Success("AI Result", EngineTier.AI_GEMINI, 100L)
            }
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = mockAiProvider,
            isNetworkOnlineProvider = { false }, // Offline!
            apiKeyProvider = { "fake_api_key" }
        )

        val result = engine.convert(ConversionRequest(rawText = "how are you"))
        assertTrue(result is ConversionResult.Success)
        assertEquals(false, aiCalled)
        assertEquals("sughamaano", (result as ConversionResult.Success).outputText)
    }

    @Test
    fun `convertBatch successfully translates multiple messages`() = runBlocking {
        val mockAiProvider = object : AiConversionProvider {
            override val providerName: String = "BatchMockProvider"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Success("T: ${request.rawText}", EngineTier.AI_GEMINI, 50L)
            }
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ): List<String> {
                return messages.map { "Translated: $it" }
            }
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = mockAiProvider,
            isNetworkOnlineProvider = { true },
            apiKeyProvider = { "key123" }
        )

        val messages = listOf("sughamaano", "evideya", "pwoli")
        val results = engine.convertBatch(messages)

        assertEquals(3, results.size)
        assertEquals("Translated: sughamaano", results[0])
        assertEquals("Translated: evideya", results[1])
        assertEquals("Translated: pwoli", results[2])
    }

    @Test
    fun `convertBatch falls back to local engine when offline`() = runBlocking {
        val mockAiProvider = object : AiConversionProvider {
            override val providerName: String = "FailingBatchProvider"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Failure(request.rawText, "error")
            }
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = mockAiProvider,
            isNetworkOnlineProvider = { false },
            apiKeyProvider = { "key123" }
        )

        val messages = listOf("how are you", "where are you")
        val results = engine.convertBatch(messages)

        assertEquals(2, results.size)
        assertEquals("sughamaano", results[0])
        assertEquals("evideya", results[1])
    }

    @Test
    fun `convertBatchWithStatus accurately distinguishes AI success vs local fallback`() = runBlocking {
        val emptyAiProvider = object : AiConversionProvider {
            override val providerName: String = "EmptyBatchProvider"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Failure(request.rawText, "timeout")
            }
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ): List<String> = emptyList()
        }

        val fallbackEngine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = emptyAiProvider,
            isNetworkOnlineProvider = { true },
            apiKeyProvider = { "key123" }
        )

        val fallbackOutcome = fallbackEngine.convertBatchWithStatus(listOf("how are you"))
        assertEquals(false, fallbackOutcome.usedAi)
        assertEquals(listOf("sughamaano"), fallbackOutcome.translations)

        val workingAiProvider = object : AiConversionProvider {
            override val providerName: String = "WorkingBatchProvider"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Success("ok", EngineTier.AI_GEMINI, 10L)
            }
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ): List<String> = messages.map { "MG:$it" }
        }

        val aiEngine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = workingAiProvider,
            isNetworkOnlineProvider = { true },
            apiKeyProvider = { "key123" }
        )

        val aiOutcome = aiEngine.convertBatchWithStatus(listOf("share the pitch deck"))
        assertEquals(true, aiOutcome.usedAi)
        assertEquals(listOf("MG:share the pitch deck"), aiOutcome.translations)
    }

    @Test
    fun `convertBatchWithStatus rejects verbatim echo batch as non-AI fallback`() = runBlocking {
        val echoingAiProvider = object : AiConversionProvider {
            override val providerName: String = "EchoBatchProvider"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Success(request.rawText, EngineTier.AI_GEMINI, 10L)
            }
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ): List<String> = messages // echoes inputs unchanged!
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = echoingAiProvider,
            isNetworkOnlineProvider = { true },
            apiKeyProvider = { "key123" }
        )

        val outcome = engine.convertBatchWithStatus(
            listOf("Ok", "share the final pitch deck with febin as well")
        )
        assertEquals(false, outcome.usedAi)
    }
}
