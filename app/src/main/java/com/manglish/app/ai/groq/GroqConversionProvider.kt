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

    companion object {
        private const val GROQ_API_URL = "https://api.groq.com/openai/v1/chat/completions"
        private const val MODEL = "llama-3.3-70b-versatile"
        private const val FALLBACK_MODEL = "llama-3.1-8b-instant"

        const val SYSTEM_PROMPT =
            "You are an expert bidirectional translator between English and Manglish (Malayalam written phonetically using the English/Latin alphabet).\n\n" +
            "CRITICAL INSTRUCTION: NEVER OUTPUT MALAYALAM SCRIPT (മലയാളം). ALL OUTPUT MUST STRICTLY USE THE LATIN / ENGLISH ALPHABET ONLY.\n\n" +
            "Translation Rules:\n" +
            "1. If translating English to Manglish:\n" +
            "   - Translate into natural, modern, colloquial, fluent Manglish in Latin script (e.g., 'How are you?' -> 'Sughamaano?', 'Where are you going?' -> 'Evideya pokunne?', 'My head 😔' -> 'Ente thala vedanikkunnu 😔', 'Y bro, kinda ok to me' -> 'Athe bro, enikku kuzhappamilla / ok aanu', 'Did you eat?' -> 'Food kazhicho?').\n" +
            "2. If translating Manglish to English:\n" +
            "   - Translate into natural, conversational, fluent English (e.g., 'Enthokkeyund vishesham machane?' -> 'What\\'s up bro?', 'Njan naale varam' -> 'I will come tomorrow').\n" +
            "3. Keep all emojis, punctuation, and essential formatting intact.\n" +
            "4. Return ONLY the final translated text without any explanation, quotes, markdown backticks, or greetings."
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
            return messages
        }

        return withContext(Dispatchers.IO) {
            val promptSb = StringBuilder("Translate the following numbered messages ")
            when (direction) {
                TranslationDirection.FORCE_ENGLISH_TO_MANGLISH -> promptSb.append("from English to colloquial Manglish (Latin alphabet only):\n")
                TranslationDirection.FORCE_MANGLISH_TO_ENGLISH -> promptSb.append("from Manglish to fluent natural English:\n")
                TranslationDirection.AUTO -> promptSb.append("bidirectionally (English -> Manglish in Latin script, or Manglish -> English):\n")
            }
            messages.forEachIndexed { idx, msg ->
                promptSb.append("${idx + 1}. $msg\n")
            }
            promptSb.append("\nCRITICAL INSTRUCTION: Return ONLY the numbered translations in exact order formatted as:\n1. <translated text>\n2. <translated text>\nNever output Malayalam Unicode script.")

            val req = ConversionRequest(rawText = promptSb.toString(), direction = direction, timeoutMs = 8000L)
            val res = executeGroqCall(key, req)
            if (res is ConversionResult.Success) {
                val lines = res.outputText.lines()
                val resultList = mutableListOf<String>()
                for (i in messages.indices) {
                    val prefix = "${i + 1}."
                    val foundLine = lines.firstOrNull { it.trim().startsWith(prefix) }
                    if (foundLine != null) {
                        resultList.add(foundLine.trim().removePrefix(prefix).trim().trim('"'))
                    } else if (i < lines.size && lines[i].isNotBlank()) {
                        resultList.add(lines[i].replace(Regex("^\\d+\\.\\s*"), "").trim().trim('"'))
                    } else {
                        resultList.add(messages[i])
                    }
                }
                resultList
            } else {
                messages.map { msg ->
                    val r = convert(ConversionRequest(rawText = msg, direction = direction), key)
                    if (r is ConversionResult.Success) r.outputText else msg
                }
            }
        }
    }

    private fun executeGroqCall(apiKey: String, request: ConversionRequest): ConversionResult {
        val startTime = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        try {
            val url = URL(GROQ_API_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = request.timeoutMs.toInt().coerceAtLeast(5000)
                readTimeout = request.timeoutMs.toInt().coerceAtLeast(5000)
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }

            val userPrompt = buildPromptWithDirection(request.rawText, request.direction)
            val payload = buildRequestPayload(userPrompt)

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
                        originalText = request.rawText,
                        errorMessage = "Empty response received from Groq."
                    )
                }
            } else {
                val errorStr = connection.errorStream?.let { stream ->
                    BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
                } ?: "HTTP $responseCode"
                return ConversionResult.Failure(
                    originalText = request.rawText,
                    errorMessage = "Groq API Error ($responseCode): $errorStr"
                )
            }
        } catch (e: Exception) {
            return ConversionResult.Failure(
                originalText = request.rawText,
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

    private fun buildRequestPayload(userMessage: String): JSONObject {
        return JSONObject().apply {
            put("model", MODEL)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", SYSTEM_PROMPT)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userMessage)
                })
            })
            put("temperature", 0.2)
            put("max_tokens", 1024)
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
