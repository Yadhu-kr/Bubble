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
}
