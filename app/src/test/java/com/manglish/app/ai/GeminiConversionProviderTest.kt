package com.manglish.app.ai

import com.manglish.app.ai.gemini.GeminiConversionProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GeminiConversionProviderTest {

    private lateinit var provider: GeminiConversionProvider

    @Before
    fun setup() {
        provider = GeminiConversionProvider(defaultApiKey = "test_key")
    }

    @Test
    fun `buildRequestPayload contains proper systemInstruction and contents`() {
        val payload = provider.buildRequestPayload("enthokkeyund bro? 😊")

        assertTrue(payload.has("systemInstruction"))
        assertTrue(payload.has("contents"))
        assertTrue(payload.has("generationConfig"))

        val contents = payload.getJSONArray("contents")
        val firstPart = contents.getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertEquals("enthokkeyund bro? 😊", firstPart)
    }

    @Test
    fun `parseGeminiResponse extracts converted text correctly`() {
        val mockApiResponse = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "text": "എന്തൊക്കെയാണ് bro? 😊"
                      }
                    ],
                    "role": "model"
                  },
                  "finishReason": "STOP"
                }
              ]
            }
        """.trimIndent()

        val parsed = provider.parseGeminiResponse(mockApiResponse)
        assertEquals("എന്തൊക്കെയാണ് bro? 😊", parsed)
    }

    @Test
    fun `parseGeminiResponse handles empty candidate safely`() {
        val mockEmptyResponse = """{ "candidates": [] }"""
        val parsed = provider.parseGeminiResponse(mockEmptyResponse)
        assertEquals("", parsed)
    }

    @Test
    fun `parseBatchResponse parses numbered lines and strips fences`() {
        val raw = """
            ```text
            1. Okay
            2) 1L prize pool etc.
            3. "Nope"
            ```
        """.trimIndent()
        val parsed = GeminiConversionProvider.parseBatchResponse(raw, 3)
        assertEquals(listOf("Okay", "1L prize pool etc.", "Nope"), parsed)
    }

    @Test
    fun `parseBatchResponse returns empty list when unnumbered count mismatches`() {
        val raw = "Some random single line response"
        val parsed = GeminiConversionProvider.parseBatchResponse(raw, 4)
        assertEquals(emptyList<String>(), parsed)
    }

    @Test
    fun `parseBatchResponse strips echoed direction tags`() {
        val raw = """
            1. [EN->MG] Genesis technical festinte bhagamayi nadakkunnu
            2. [MG->EN] Share the final pitch deck with Febin as well
            3. [EN→MG] Ok
        """.trimIndent()
        val parsed = GeminiConversionProvider.parseBatchResponse(raw, 3)
        assertEquals(
            listOf(
                "Genesis technical festinte bhagamayi nadakkunnu",
                "Share the final pitch deck with Febin as well",
                "Ok"
            ),
            parsed
        )
    }

    @Test
    fun `buildRequestPayload sets thinkingBudget 0 when disableThinking is true`() {
        val payload = provider.buildRequestPayload("Hello", disableThinking = true)
        val genConfig = payload.getJSONObject("generationConfig")
        assertTrue(genConfig.has("thinkingConfig"))
        assertEquals(0, genConfig.getJSONObject("thinkingConfig").getInt("thinkingBudget"))
    }

    @Test
    fun `parseGeminiResponse skips thought parts and joins answer parts`() {
        val mockThinkingResponse = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "thought": true,
                        "text": "Let me translate this English sentence into colloquial Manglish..."
                      },
                      {
                        "text": "Sughamaano "
                      },
                      {
                        "text": "machane?"
                      }
                    ],
                    "role": "model"
                  },
                  "finishReason": "STOP"
                }
              ]
            }
        """.trimIndent()

        val parsed = provider.parseGeminiResponse(mockThinkingResponse)
        assertEquals("Sughamaano machane?", parsed)
    }

    @Test
    fun `parseBatchResponse preserves multiline continuations for numbered entries`() {
        val raw = """
            1. Genesis technical festinte bhagamayi
            nadakkunnu
            2. Febinumayi final pitch deck share cheyyu
        """.trimIndent()

        val parsed = GeminiConversionProvider.parseBatchResponse(raw, 2)
        assertEquals(
            listOf(
                "Genesis technical festinte bhagamayi nadakkunnu",
                "Febinumayi final pitch deck share cheyyu"
            ),
            parsed
        )
    }

    @Test
    fun `parseBatchResponse rejects sparse partial parses`() {
        val raw = "1. Only one line returned"
        val parsed = GeminiConversionProvider.parseBatchResponse(raw, 6)
        assertEquals(emptyList<String>(), parsed)
    }

    @Test
    fun `candidate models prioritize fast gemini-3_5-flash-lite and 3_6-flash and omit retired gemini-2_0-flash`() {
        assertEquals("gemini-3.5-flash-lite", GeminiConversionProvider.CANDIDATE_MODELS.first())
        assertTrue(GeminiConversionProvider.CANDIDATE_MODELS.contains("gemini-3.6-flash"))
        assertTrue(GeminiConversionProvider.CANDIDATE_MODELS.contains("gemini-3.8-flash"))
        assertTrue(!GeminiConversionProvider.CANDIDATE_MODELS.contains("gemini-2.0-flash"))
    }

    @Test
    fun `rankDiscoveredModels filters retired or non-text models and prioritizes fast MINIMAL 3_x flash`() {
        val json = """
            {
              "models": [
                {"name": "models/gemini-2.0-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-1.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash-image", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-2.5-flash-tts", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-3.8-pro", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-flash-latest", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.6-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash-preview", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()

        val ranked = GeminiConversionProvider.rankDiscoveredModels(json)
        assertEquals(
            listOf(
                "gemini-3.6-flash",
                "gemini-3.5-flash-lite",
                "gemini-3.8-flash",
                "gemini-3.8-flash-preview",
                "gemini-flash-latest",
                "gemini-2.5-flash"
            ),
            ranked
        )
    }

    @Test
    fun `buildRequestPayload sets LOW for gemini-3_8-flash, MINIMAL for 3_6 and 3_5-lite, and budget 0 for 2_5`() {
        val payload38 = provider.buildRequestPayload(
            text = "Hello",
            disableThinking = true,
            model = "gemini-3.8-flash",
            maxOutputTokens = 4096
        )
        val gen38 = payload38.getJSONObject("generationConfig")
        assertEquals(4096, gen38.getInt("maxOutputTokens"))
        val tc38 = gen38.getJSONObject("thinkingConfig")
        assertEquals("LOW", tc38.getString("thinkingLevel"))
        assertTrue(!tc38.has("thinkingBudget"))

        val payload36 = provider.buildRequestPayload("Hello", disableThinking = true, model = "gemini-3.6-flash")
        val gen36 = payload36.getJSONObject("generationConfig")
        assertEquals(2048, gen36.getInt("maxOutputTokens"))
        val tc36 = gen36.getJSONObject("thinkingConfig")
        assertEquals("MINIMAL", tc36.getString("thinkingLevel"))
        assertTrue(!tc36.has("thinkingBudget"))

        val payload35Lite = provider.buildRequestPayload(
            text = "Hello",
            disableThinking = true,
            model = "gemini-3.5-flash-lite",
            maxOutputTokens = 1024
        )
        val gen35Lite = payload35Lite.getJSONObject("generationConfig")
        assertEquals(1024, gen35Lite.getInt("maxOutputTokens"))
        val tc35Lite = gen35Lite.getJSONObject("thinkingConfig")
        assertEquals("MINIMAL", tc35Lite.getString("thinkingLevel"))
        assertTrue(!tc35Lite.has("thinkingBudget"))

        val payload25 = provider.buildRequestPayload("Hello", disableThinking = true, model = "gemini-2.5-flash")
        val tc25 = payload25.getJSONObject("generationConfig").getJSONObject("thinkingConfig")
        assertEquals(0, tc25.getInt("thinkingBudget"))
        assertTrue(!tc25.has("thinkingLevel"))
    }

    @Test
    fun `buildRequestPayload switches system prompt tone based on preserveChatStyle`() {
        val casual = provider.buildRequestPayload("Hello", preserveChatStyle = true)
            .getJSONObject("systemInstruction")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        val polite = provider.buildRequestPayload("Hello", preserveChatStyle = false)
            .getJSONObject("systemInstruction")
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        assertTrue(casual.contains("casual", ignoreCase = true))
        assertTrue(polite.contains("polite", ignoreCase = true))
        assertTrue(provider.activeModelName().isNotBlank())
    }
}
