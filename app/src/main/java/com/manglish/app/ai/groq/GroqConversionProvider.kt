package com.manglish.app.ai.groq

import com.manglish.app.ai.provider.AiConversionProvider
import com.manglish.app.domain.detector.BidirectionalLanguageDetector
import com.manglish.app.domain.detector.LanguageMode
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.EngineTier
import com.manglish.app.domain.model.TranslationDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GroqConversionProvider : AiConversionProvider {

    override val providerName: String = "Groq (llama-3.3-70b-versatile)"

    @Volatile
    override var lastError: String? = null
        private set

    companion object {
        private const val GROQ_API_URL = "https://api.groq.com/openai/v1/chat/completions"
        private const val MODEL = "llama-3.3-70b-versatile"
        private const val FALLBACK_MODEL = "llama-3.1-8b-instant"

        fun systemPrompt(preserveChatStyle: Boolean): String {
            val toneRule = if (preserveChatStyle) {
                "- Tone: keep casual Kerala chat personality, natural slang, abbreviations, and emojis."
            } else {
                "- Tone: use clean, polite, neutral phrasing; avoid heavy slang and informal abbreviations."
            }
            return "You translate between English and Manglish (Malayalam written strictly in Latin/English letters; NEVER output Malayalam Unicode script).\n" +
                "Rules:\n" +
                toneRule + "\n" +
                "- Preserve URLs, links, @mentions, emojis, numbers, and punctuation verbatim; never translate links.\n" +
                "- EN->MG: natural Manglish (e.g., 'How are you?' -> 'Sughamaano?', 'Did you eat?' -> 'Food kazhicho?').\n" +
                "- MG->EN: translate Kerala Manglish and mixed Manglish-English into clear, natural English (e.g., 'More than 1 week und' -> 'More than 1 week left', 'Appo website um venam' -> 'Then we need the website too'). If already pure standard English, return it unchanged.\n" +
                "- Return ONLY the translated text without quotes, notes, or markdown."
        }

        val SYSTEM_PROMPT = systemPrompt(preserveChatStyle = true)
    }

    override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
        val key = apiKey?.trim()
        if (key.isNullOrBlank()) {
            return ConversionResult.Failure(
                originalText = request.rawText,
                errorMessage = "No Groq API Key configured."
            )
        }

        return withContext(Dispatchers.IO) {
            executeGroqCall(key, request)
        }
    }

    override suspend fun convertBatch(
        messages: List<String>,
        direction: TranslationDirection,
        apiKey: String?
    ): List<String> {
        val key = apiKey?.trim()
        if (key.isNullOrBlank() || messages.isEmpty()) {
            return emptyList()
        }

        return withContext(Dispatchers.IO) {
            lastError = null
            val header = when (direction) {
                TranslationDirection.FORCE_MANGLISH_TO_ENGLISH ->
                    "Translate EVERY numbered message below into clear, natural English. Messages may be Manglish or mixed Manglish-English. If a message is already pure standard English, return it unchanged. Never translate URLs/links. Output ONLY numbered lines ('1. ...', '2. ...') without tags:\n\n"
                TranslationDirection.FORCE_ENGLISH_TO_MANGLISH ->
                    "Translate EVERY numbered message below into natural, colloquial Manglish (Latin alphabet only, NEVER Malayalam script). Never translate URLs/links. Output ONLY numbered lines ('1. ...', '2. ...') without tags:\n\n"
                TranslationDirection.AUTO ->
                    "Translate EVERY numbered chat message below to the target language indicated:\n" +
                        "- [EN->MG]: natural colloquial Manglish (Latin letters only, never Malayalam script).\n" +
                        "- [MG->EN]: natural English (keep pure English unchanged).\n" +
                        "Never translate URLs/links. Output ONLY numbered lines without repeating tags:\n\n"
            }
            val promptSb = StringBuilder(header)
            messages.forEachIndexed { idx, msg ->
                val singleLine = msg.replace(Regex("""\s*\R+\s*"""), " ").trim()
                val tag = when (direction) {
                    TranslationDirection.FORCE_ENGLISH_TO_MANGLISH -> "[EN->MG]"
                    TranslationDirection.FORCE_MANGLISH_TO_ENGLISH -> "[MG->EN]"
                    TranslationDirection.AUTO -> if (BidirectionalLanguageDetector.detect(singleLine) == LanguageMode.ENGLISH) "[EN->MG]" else "[MG->EN]"
                }
                promptSb.append("${idx + 1}. $tag $singleLine\n")
            }

            val modelsToTry = listOf(MODEL, FALLBACK_MODEL)
            for (model in modelsToTry) {
                val res = executeRawGroqCall(key, promptSb.toString(), timeoutMs = 10000L, model = model)
                if (res is ConversionResult.Success) {
                    val parsed = com.manglish.app.ai.gemini.GeminiConversionProvider.parseBatchResponse(
                        res.outputText,
                        messages.size
                    )
                    if (parsed.size == messages.size) {
                        val merged = messages.indices.map { i -> parsed[i].ifBlank { messages[i] } }
                        if (com.manglish.app.ai.gemini.GeminiConversionProvider.hasMeaningfulTranslation(messages, merged)) {
                            lastError = null
                            return@withContext merged
                        } else {
                            lastError = "Model echoed unchanged text"
                        }
                    } else {
                        lastError = "Unparseable batch response"
                    }
                } else if (res is ConversionResult.Failure) {
                    lastError = res.errorMessage
                }
            }
            emptyList()
        }
    }

    private fun executeGroqCall(apiKey: String, request: ConversionRequest): ConversionResult {
        val userPrompt = buildPromptWithDirection(request.rawText, request.direction)
        return executeRawGroqCall(
            apiKey = apiKey,
            userPrompt = userPrompt,
            timeoutMs = request.timeoutMs,
            originalTextForError = request.rawText,
            preserveChatStyle = request.preserveChatStyle
        )
    }

    private fun executeRawGroqCall(
        apiKey: String,
        userPrompt: String,
        timeoutMs: Long,
        originalTextForError: String = userPrompt,
        model: String = MODEL,
        preserveChatStyle: Boolean = true
    ): ConversionResult {
        val startTime = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        try {
            val url = URL(GROQ_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs.toInt().coerceIn(3000, 12000)
                readTimeout = timeoutMs.toInt().coerceIn(3000, 12000)
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }

            val payload = buildRequestPayload(
                userMessage = userPrompt,
                model = model,
                preserveChatStyle = preserveChatStyle
            )

            OutputStreamWriter(connection.outputStream, "UTF-8").use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                val responseStr = BufferedReader(InputStreamReader(connection.inputStream, "UTF-8")).use {
                    it.readText()
                }
                val convertedText = parseGroqResponse(responseStr)
                val duration = System.currentTimeMillis() - startTime

                if (convertedText.isNotBlank()) {
                    return ConversionResult.Success(
                        outputText = convertedText.trim(),
                        tierUsed = EngineTier.AI_GROQ,
                        executionTimeMs = duration
                    )
                } else {
                    return ConversionResult.Failure(
                        originalText = originalTextForError,
                        errorMessage = "Empty response received from Groq."
                    )
                }
            } else {
                val errorStr = connection.errorStream?.let { stream ->
                    BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
                } ?: "HTTP $responseCode"
                return ConversionResult.Failure(
                    originalText = originalTextForError,
                    errorMessage = "Groq API Error ($responseCode): $errorStr"
                )
            }
        } catch (e: Exception) {
            return ConversionResult.Failure(
                originalText = originalTextForError,
                errorMessage = "Groq Request Failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun testApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("API Key cannot be blank"))
        }

        var connection: HttpURLConnection? = null
        try {
            val url = URL(GROQ_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 8000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $key")
            }

            val payload = buildRequestPayload("Translate to Manglish: Hello friend")
            OutputStreamWriter(connection.outputStream, "UTF-8").use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                return@withContext Result.success("Connected (Groq $MODEL)")
            } else {
                val errorStr = connection.errorStream?.let { stream ->
                    BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
                } ?: "HTTP $responseCode"
                return@withContext Result.failure(Exception("HTTP $responseCode: $errorStr"))
            }
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildPromptWithDirection(text: String, direction: TranslationDirection): String {
        if (com.manglish.app.domain.engine.MultiTierConversionEngine.containsMalayalamScript(text)) {
            return when (direction) {
                TranslationDirection.FORCE_MANGLISH_TO_ENGLISH ->
                    "Translate the following spoken Malayalam (or mixed Malayalam-English) dictation into clear, natural English. Restore any phonetically transcribed English words to standard English spelling:\n$text"
                TranslationDirection.AUTO,
                TranslationDirection.FORCE_ENGLISH_TO_MANGLISH ->
                    "Convert the following spoken Malayalam (or mixed Malayalam-English) dictation into natural colloquial Manglish written STRICTLY in Latin/English letters ONLY (zero Malayalam Unicode characters). Restore any phonetically transcribed English loanwords (e.g., 'മീറ്റിംഗ്' -> 'meeting', 'ഓഫീസ്' -> 'office', 'സെറ്റ്' -> 'set') to normal English spelling:\n$text"
            }
        }
        return when (direction) {
            TranslationDirection.FORCE_ENGLISH_TO_MANGLISH ->
                "Translate the following English text to natural colloquial Manglish (Latin alphabet only):\n$text"
            TranslationDirection.FORCE_MANGLISH_TO_ENGLISH ->
                "Translate the following Manglish text to natural fluent English:\n$text"
            TranslationDirection.AUTO -> {
                val detected = BidirectionalLanguageDetector.detect(text)
                if (detected == LanguageMode.ENGLISH) {
                    "Translate the following English text to natural colloquial Manglish (Latin alphabet only):\n$text"
                } else {
                    "Translate the following Manglish text to natural fluent English:\n$text"
                }
            }
        }
    }

    private fun buildRequestPayload(
        userMessage: String,
        model: String = MODEL,
        preserveChatStyle: Boolean = true
    ): JSONObject {
        return JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt(preserveChatStyle))
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userMessage)
                })
            })
            put("temperature", 0.2)
            put("max_tokens", 2048)
            put("top_p", 0.95)
        }
    }

    private fun parseGroqResponse(responseJsonStr: String): String {
        val root = JSONObject(responseJsonStr)
        val choices = root.optJSONArray("choices") ?: return ""
        if (choices.length() == 0) return ""

        val firstChoice = choices.getJSONObject(0)
        val message = firstChoice.optJSONObject("message") ?: return ""
        return message.optString("content", "")
    }
}
