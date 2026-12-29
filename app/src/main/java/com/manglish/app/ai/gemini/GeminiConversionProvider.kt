package com.manglish.app.ai.gemini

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

class GeminiConversionProvider(
    private val defaultApiKey: String? = null
) : AiConversionProvider {

    override val providerName: String
        get() = "Google Gemini (${cachedModelName ?: "gemini-2.5-flash"})"

    companion object {
        @Volatile
        private var cachedModelName: String? = null

        val CANDIDATE_MODELS = listOf(
            "gemini-2.0-flash",
            "gemini-2.5-flash",
            "gemini-1.5-flash",
            "gemini-2.5-pro",
            "gemini-3.5-flash-lite",
            "gemini-3.5-flash"
        )

        const val SYSTEM_PROMPT =
            "You are an expert bidirectional translator between English and Manglish (Malayalam written phonetically using the English/Latin alphabet).\n\n" +
            "CRITICAL INSTRUCTION: NEVER OUTPUT MALAYALAM SCRIPT (മലയാളം). ALL OUTPUT MUST STRICTLY USE THE LATIN / ENGLISH ALPHABET ONLY.\n\n" +
            "Translation Rules:\n" +
            "1. If translating English to Manglish:\n" +
            "   - Translate into natural, modern, colloquial, fluent Manglish in Latin script (e.g., 'How are you?' -> 'Sughamaano?', 'Where are you going?' -> 'Evideya pokunne?', 'My head 😔' -> 'Ente thala vedanikkunnu 😔', 'Y bro, kinda ok to me' -> 'Athe bro, enikku kuzhappamilla / ok aanu', 'Did you eat?' -> 'Food kazhicho?').\n" +
            "2. If translating Manglish to English:\n" +
            "   - Translate into natural, conversational, fluent English (e.g., 'Enthokkeyund vishesham machane?' -> 'What\'s up bro?', 'Njan naale varam' -> 'I will come tomorrow').\n" +
            "3. Keep all emojis, punctuation, and essential formatting intact.\n" +
            "4. Return ONLY the final translated text without any explanation, quotes, markdown backticks, or greetings."
    }

    override suspend fun convert(request: ConversionRequest, apiKey: String?): ConversionResult {
        val key = apiKey?.trim() ?: defaultApiKey?.trim()
        if (key.isNullOrBlank()) {
            return ConversionResult.Failure(
                originalText = request.rawText,
                errorMessage = "No Gemini API Key configured."
            )
        }

        return withContext(Dispatchers.IO) {
            // Determine active model (from cache, dynamic discovery, or candidate list)
            val model = cachedModelName ?: discoverActiveModel(key) ?: CANDIDATE_MODELS.first()
            val result = executeGeminiCall(model, key, request)

            if (result is ConversionResult.Success) {
                cachedModelName = model
                return@withContext result
            }

            // If 404 or not found, try fallback candidates
            for (fallback in CANDIDATE_MODELS) {
                if (fallback == model) continue
                val fallbackRes = executeGeminiCall(fallback, key, request)
                if (fallbackRes is ConversionResult.Success) {
                    cachedModelName = fallback
                    return@withContext fallbackRes
                }
            }

            return@withContext result
        }
    }

    override suspend fun convertBatch(
        messages: List<String>,
        direction: TranslationDirection,
        apiKey: String?
    ): List<String> {
        val key = apiKey?.trim() ?: defaultApiKey?.trim()
        if (key.isNullOrBlank() || messages.isEmpty()) {
            return messages
        }

        return withContext(Dispatchers.IO) {
            val model = cachedModelName ?: discoverActiveModel(key) ?: CANDIDATE_MODELS.first()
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
            val res = executeGeminiCall(model, key, req)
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
                // Fallback: individual conversions
                messages.map { msg ->
                    val r = convert(ConversionRequest(rawText = msg, direction = direction), key)
                    if (r is ConversionResult.Success) r.outputText else msg
                }
            }
        }
    }

    private fun executeGeminiCall(model: String, key: String, request: ConversionRequest): ConversionResult {
        val startTime = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        try {
            val modelPath = if (model.startsWith("models/")) model else "models/$model"
            val urlString = "https://generativelanguage.googleapis.com/v1beta/$modelPath:generateContent?key=$key"
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = request.timeoutMs.toInt().coerceAtLeast(5000)
                readTimeout = request.timeoutMs.toInt().coerceAtLeast(5000)
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val formattedUserPrompt = buildPromptWithDirection(request.rawText, request.direction)
            val payload = buildRequestPayload(formattedUserPrompt)

            OutputStreamWriter(connection.outputStream, "UTF-8").use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val responseCode = connection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                val responseStr = BufferedReader(InputStreamReader(connection.inputStream, "UTF-8")).use {
                    it.readText()
                }
                val convertedText = parseGeminiResponse(responseStr)
                val duration = System.currentTimeMillis() - startTime

                if (convertedText.isNotBlank()) {
                    return ConversionResult.Success(
                        outputText = convertedText.trim(),
                        tierUsed = EngineTier.AI_GEMINI,
                        executionTimeMs = duration
                    )
                } else {
                    return ConversionResult.Failure(
                        originalText = request.rawText,
                        errorMessage = "Empty response received from Gemini."
                    )
                }
            } else {
                val errorStr = connection.errorStream?.let { stream ->
                    BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
                } ?: "HTTP $responseCode"
                return ConversionResult.Failure(
                    originalText = request.rawText,
                    errorMessage = "Gemini API Error ($responseCode): $errorStr"
                )
            }
        } catch (e: Exception) {
            return ConversionResult.Failure(
                originalText = request.rawText,
                errorMessage = "Gemini Request Failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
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

        // Try model discovery first
        val discoveredModel = discoverActiveModel(key)
        val modelsToTry = if (discoveredModel != null) {
            listOf(discoveredModel) + CANDIDATE_MODELS.filter { it != discoveredModel }
        } else {
            CANDIDATE_MODELS
        }

        var lastError = "Unknown error"

        for (model in modelsToTry) {
            var connection: HttpURLConnection? = null
            try {
                val modelPath = if (model.startsWith("models/")) model else "models/$model"
                val urlString = "https://generativelanguage.googleapis.com/v1beta/$modelPath:generateContent?key=$key"
                val url = URL(urlString)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }

                val payload = buildRequestPayload("Translate to Manglish: Hello friend")
                OutputStreamWriter(connection.outputStream, "UTF-8").use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val responseCode = connection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    cachedModelName = model
                    val cleanName = model.removePrefix("models/")
                    return@withContext Result.success("Connected ($cleanName)")
                } else {
                    val errorStr = connection.errorStream?.let { stream ->
                        BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
                    } ?: "HTTP $responseCode"
                    lastError = "HTTP $responseCode: $errorStr"
                }
            } catch (e: Exception) {
                lastError = e.localizedMessage ?: e.javaClass.simpleName
            } finally {
                connection?.disconnect()
            }
        }

        Result.failure(Exception(lastError))
    }

    private fun discoverActiveModel(key: String): String? {
        var connection: HttpURLConnection? = null
        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$key")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
            }

            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val json = BufferedReader(InputStreamReader(connection.inputStream, "UTF-8")).use { it.readText() }
                val root = JSONObject(json)
                val modelsArray = root.optJSONArray("models") ?: return null

                var bestFlash: String? = null
                var fallbackCandidate: String? = null

                for (i in 0 until modelsArray.length()) {
                    val item = modelsArray.getJSONObject(i)
                    val name = item.optString("name", "")
                    val methods = item.optJSONArray("supportedGenerationMethods")
                    val canGenerate = methods?.let { arr ->
                        (0 until arr.length()).any { arr.getString(it) == "generateContent" }
                    } ?: false

                    if (canGenerate) {
                        if (name.contains("2.5-flash", ignoreCase = true) ||
                            name.contains("flash", ignoreCase = true)) {
                            bestFlash = name
                            break
                        }
                        if (fallbackCandidate == null) {
                            fallbackCandidate = name
                        }
                    }
                }
                return bestFlash ?: fallbackCandidate
            }
        } catch (_: Exception) {
        } finally {
            connection?.disconnect()
        }
        return null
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

    fun buildRequestPayload(text: String): JSONObject {
        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().apply { put("text", SYSTEM_PROMPT) })
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", text) })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.2)
                put("maxOutputTokens", 1024)
                put("topP", 0.95)
            })
        }
    }

    fun parseGeminiResponse(responseJsonStr: String): String {
        val root = JSONObject(responseJsonStr)
        val candidates = root.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""

        val firstCandidate = candidates.getJSONObject(0)
        val content = firstCandidate.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        if (parts.length() == 0) return ""

        return parts.getJSONObject(0).optString("text", "")
    }
}
