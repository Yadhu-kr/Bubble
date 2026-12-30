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

    @Test
    fun `convert switches automatically to next api key on 429 rate limit`() = runBlocking {
        val usedKeys = mutableListOf<String?>()
        val rateLimitedProvider = object : AiConversionProvider {
            override val providerName: String = "MultiKeyMock"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                usedKeys.add(apiKey)
                return if (apiKey == "key-1") {
                    ConversionResult.Failure(request.rawText, "Gemini API Error (429): quota exceeded")
                } else {
                    ConversionResult.Success("Evideya pokunne?", EngineTier.AI_GEMINI, 40L)
                }
            }
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = rateLimitedProvider,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("key-1", "key-2") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool()
        )

        val res = engine.convert(ConversionRequest(rawText = "where are you going"))
        assertTrue(res is ConversionResult.Success)
        assertEquals("Evideya pokunne?", (res as ConversionResult.Success).outputText)
        assertEquals(listOf("key-1", "key-2"), usedKeys)
    }

    @Test
    fun `convert picks another api key at random when first key times out`() = runBlocking {
        val usedKeys = mutableListOf<String?>()
        val timeoutProvider = object : AiConversionProvider {
            override val providerName: String = "TimeoutMock"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                usedKeys.add(apiKey)
                return if (apiKey == "key-1") {
                    ConversionResult.Failure(request.rawText, "Gemini Request Failed: SocketTimeoutException")
                } else {
                    ConversionResult.Success("Njan ippol varam", EngineTier.AI_GEMINI, 35L)
                }
            }
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = timeoutProvider,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("key-1", "key-2", "key-3") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool(random = kotlin.random.Random(1))
        )

        val res = engine.convert(ConversionRequest(rawText = "I am coming right now"))
        assertTrue(res is ConversionResult.Success)
        assertEquals("Njan ippol varam", (res as ConversionResult.Success).outputText)
        assertEquals(2, usedKeys.size)
        assertEquals("key-1", usedKeys[0])
        assertTrue(usedKeys[1] == "key-2" || usedKeys[1] == "key-3")
    }

    @Test
    fun `convertBatchWithStatus rotates on 429 and retries random backup key on timeout`() = runBlocking {
        val seenKeys429 = mutableListOf<String?>()
        val batch429Provider = object : AiConversionProvider {
            override val providerName: String = "Batch429Mock"
            override var lastError: String? = null
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Failure(request.rawText, "unused")
            }
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ): List<String> {
                seenKeys429.add(apiKey)
                return if (apiKey == "k1") {
                    lastError = "Groq API Error (429): rate limit"
                    emptyList()
                } else {
                    messages.map { "EN:$it" }
                }
            }
        }

        val engine429 = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = batch429Provider,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("k1", "k2") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool()
        )
        val out429 = engine429.convertBatchWithStatus(listOf("athum todayy"))
        assertTrue(out429.usedAi)
        assertEquals(listOf("EN:athum todayy"), out429.translations)
        assertEquals(listOf("k1", "k2"), seenKeys429)

        val seenKeysTimeout = mutableListOf<String?>()
        val batchTimeoutProvider = object : AiConversionProvider {
            override val providerName: String = "BatchTimeoutMock"
            override var lastError: String? = null
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                return ConversionResult.Failure(request.rawText, "unused")
            }
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ): List<String> {
                seenKeysTimeout.add(apiKey)
                return if (apiKey == "t1") {
                    lastError = "timed out"
                    emptyList()
                } else {
                    messages.map { "EN:$it" }
                }
            }
        }

        val engineTimeout = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = batchTimeoutProvider,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("t1", "t2", "t3") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool(random = kotlin.random.Random(3))
        )
        val outTimeout = engineTimeout.convertBatchWithStatus(listOf("athum todayy"))
        assertTrue(outTimeout.usedAi)
        assertEquals(2, seenKeysTimeout.size)
        assertEquals("t1", seenKeysTimeout[0])
        assertTrue(seenKeysTimeout[1] == "t2" || seenKeysTimeout[1] == "t3")
    }

    @Test
    fun `convert fails over from primary provider to secondary fallback provider`() = runBlocking {
        val primary = object : AiConversionProvider {
            override val providerName = "GeminiFail"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult =
                ConversionResult.Failure(request.rawText, "Gemini API Error (429): quota exceeded")
        }
        val secondary = object : AiConversionProvider {
            override val providerName = "GroqBackup"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult =
                ConversionResult.Success("Njan ippol varam", EngineTier.AI_GROQ, 42L)
        }

        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = primary,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("gem-1") },
            fallbackAiProvider = secondary,
            fallbackApiKeysProvider = { listOf("groq-1") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool()
        )

        val res = engine.convert(ConversionRequest(rawText = "i am heading out right now"))
        assertTrue(res is ConversionResult.Success)
        val ok = res as ConversionResult.Success
        assertEquals(EngineTier.AI_GROQ, ok.tierUsed)
        assertEquals("Njan ippol varam", ok.outputText)
    }

    @Test
    fun `convert retries once when AI leaks Malayalam Unicode and rejects if still Malayalam`() = runBlocking {
        var calls = 0
        val leakyThenClean = object : AiConversionProvider {
            override val providerName = "LeakyThenClean"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
                calls++
                return if (calls == 1) {
                    ConversionResult.Success("സുഖമാണോ?", EngineTier.AI_GEMINI, 10L)
                } else {
                    ConversionResult.Success("Sughamaano?", EngineTier.AI_GEMINI, 10L)
                }
            }
        }
        val engine1 = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = leakyThenClean,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("k1") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool()
        )
        val res1 = engine1.convert(ConversionRequest(rawText = "how is everything going today"))
        assertTrue(res1 is ConversionResult.Success)
        assertEquals("Sughamaano?", (res1 as ConversionResult.Success).outputText)
        assertEquals(2, calls)

        val alwaysMalayalam = object : AiConversionProvider {
            override val providerName = "AlwaysMl"
            override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult =
                ConversionResult.Success("സുഖമാണോ?", EngineTier.AI_GEMINI, 10L)
        }
        val engine2 = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = alwaysMalayalam,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("k1") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool()
        )
        val res2 = engine2.convert(ConversionRequest(rawText = "quantum mechanics lecture rescheduled"))
        assertTrue(res2 is ConversionResult.Failure)
        assertTrue((res2 as ConversionResult.Failure).errorMessage.contains("Malayalam"))
    }

    @Test
    fun `convertBatchWithStatus rejects batch containing Malayalam script and fails over to secondary`() = runBlocking {
        val mlBatch = object : AiConversionProvider {
            override val providerName = "MlBatch"
            override suspend fun convert(request: ConversionRequest, apiKey: String?) =
                ConversionResult.Failure(request.rawText, "unused")
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ) = listOf("സുഖമാണോ")
        }
        val cleanBackup = object : AiConversionProvider {
            override val providerName = "CleanBackup"
            override suspend fun convert(request: ConversionRequest, apiKey: String?) =
                ConversionResult.Failure(request.rawText, "unused")
            override suspend fun convertBatch(
                messages: List<String>,
                direction: com.manglish.app.domain.model.TranslationDirection,
                apiKey: String?
            ) = listOf("Are you doing well?")
        }
        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = mlBatch,
            isNetworkOnlineProvider = { true },
            apiKeysProvider = { listOf("k1") },
            fallbackAiProvider = cleanBackup,
            fallbackApiKeysProvider = { listOf("k2") },
            keyPool = com.manglish.app.domain.engine.ApiKeyPool()
        )
        val out = engine.convertBatchWithStatus(listOf("sughamaano bro"))
        assertTrue(out.usedAi)
        assertEquals(listOf("Are you doing well?"), out.translations)
    }
}
