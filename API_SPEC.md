# API Specification — Manglish

## 1. Internal Engine Contracts

### 1.1 `ConversionEngine` Interface
```kotlin
package com.manglish.app.domain.engine

interface ConversionEngine {
    val tier: EngineTier
    suspend fun convert(request: ConversionRequest): ConversionResult
}

enum class EngineTier {
    LOCAL_DETERMINISTIC,
    LOCAL_CONTEXT_AWARE,
    AI_GEMINI
}

data class ConversionRequest(
    val rawText: String,
    val preserveChatStyle: Boolean = true,
    val allowAiFallback: Boolean = true,
    val timeoutMs: Long = 1200L
)

sealed class ConversionResult {
    data class Success(
        val outputText: String,
        val tierUsed: EngineTier,
        val executionTimeMs: Long
    ) : ConversionResult()

    data class Failure(
        val originalText: String,
        val error: ConversionError,
        val fallbackResult: Success? = null
    ) : ConversionResult()
}

sealed class ConversionError(val message: String) {
    object NetworkTimeout : ConversionError("Network timeout during AI conversion")
    object NetworkUnavailable : ConversionError("No active network connection")
    data class ProviderError(val code: Int, val details: String) : ConversionError("AI provider error: $code - $details")
    data class ParseError(val details: String) : ConversionError("Failed to parse response: $details")
}
```

---

## 2. External AI Provider Contract (Gemini Client / Secure Gateway)

### 2.1 Gemini API Request (Direct / Gateway Endpoint)
When invoking Gemini 1.5/2.0 Flash:
- **Endpoint:** `POST /v1beta/models/gemini-2.0-flash:generateContent?key={API_KEY}` (or via backend gateway `/api/v1/convert`)
- **Headers:**
  - `Content-Type: application/json`

#### Request Payload:
```json
{
  "systemInstruction": {
    "parts": [
      {
        "text": "You are a specialized Manglish-to-Malayalam conversion engine. Convert phonetic Manglish into natural conversational Malayalam script (മലയാളം). Preserve tone, emojis, slang, and repetitions. Output ONLY the converted text."
      }
    ]
  },
  "contents": [
    {
      "role": "user",
      "parts": [
        {
          "text": "enthokkeyund vishesham machane? polikkuvallooo 🔥"
        }
      ]
    }
  ],
  "generationConfig": {
    "temperature": 0.1,
    "maxOutputTokens": 256,
    "topP": 0.95
  }
}
```

#### Response Payload:
```json
{
  "candidates": [
    {
      "content": {
        "parts": [
          {
            "text": "എന്തൊക്കെയാണ് വിശേഷം മച്ചാനെ? പൊളിക്കുവാണല്ലോ 🔥"
          }
        ],
        "role": "model"
      },
      "finishReason": "STOP"
    }
  ]
}
```

---

## 3. Direction & Script Detection Contract
```kotlin
package com.manglish.app.domain.detector

enum class ScriptType {
    MANGLISH,          // Phonetic Latin script intended as Malayalam
    MALAYALAM_NATIVE,  // Already Malayalam script (\u0D00-\u0D7F)
    ENGLISH,           // Pure English sentence
    MIXED              // Interleaved Malayalam + English + Manglish
}

interface ScriptDetector {
    fun detect(text: String): ScriptType
}
```
