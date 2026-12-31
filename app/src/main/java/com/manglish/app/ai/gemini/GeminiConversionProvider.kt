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

    fun activeModelName(): String = (cachedModelName ?: CANDIDATE_MODELS.first()).removePrefix("models/")

    override val providerName: String
        get() = "Google Gemini (${activeModelName()})"

    @Volatile
    override var lastError: String? = null
        private set

    companion object {
        @Volatile
        private var cachedModelName: String? = null

        @Volatile
        private var cachedDiscoveredKeyHash: Int = 0

        @Volatile
        private var cachedDiscoveredModels: List<String> = emptyList()

        val CANDIDATE_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.6-flash",
            "gemini-3.8-flash",
            "gemini-flash-latest",
            "gemini-3-flash-preview",
            "gemini-2.5-flash"
        )

        private val NUMBERED_LINE_REGEX = Regex("""^\s*(\d+)[.):-]\s*(.*)$""")
        private val DIRECTION_TAG_REGEX = Regex("""^\s*\[(?:EN|MG)\s*(?:->|→)\s*(?:MG|EN)]\s*""", RegexOption.IGNORE_CASE)
        private val MODEL_VERSION_REGEX = Regex("""^gemini-(\d+)(?:\.(\d+))?""")
        private val GEMINI_3_PLUS_REGEX = Regex("""^gemini-[3-9](?:\.|-|$|\b)|flash-latest""")
        private val EXCLUDED_MODEL_SUBSTRINGS = listOf(
            "gemini-1.0",
            "gemini-1.5",
            "gemini-2.0",
            "image",
            "tts",
            "audio",
            "live",
            "embedding",
            "aqa",
            "imagen",
            "veo",
            "robotics",
            "computer-use",
            "bisect",
            "vision",
            "tuning"
        )

        fun normalizeModelName(name: String): String = name.trim().removePrefix("models/")

        internal fun shouldMinimizeThinking(model: String): Boolean {
            val lower = normalizeModelName(model).lowercase()
            return lower.contains("2.5") || GEMINI_3_PLUS_REGEX.containsMatchIn(lower)
        }

        internal fun preferredThinkingLevel(model: String): String? {
            val lower = normalizeModelName(model).lowercase()
            if (!GEMINI_3_PLUS_REGEX.containsMatchIn(lower)) return null
            return if (lower.contains("3.8") || lower.contains("pro")) "LOW" else "MINIMAL"
        }

        private fun isAuthError(errorMessage: String): Boolean {
            return errorMessage.contains("(401)") ||
                errorMessage.contains("(403)") ||
                errorMessage.contains("API_KEY_INVALID", ignoreCase = true) ||
                errorMessage.contains("API key not valid", ignoreCase = true)
        }

        private data class RankedModel(
            val id: String,
            val tier: Int,
            val major: Int,
            val minor: Int,
            val stability: Int,
            val length: Int
        )

        fun rankDiscoveredModels(modelsJson: String): List<String> {
            val root = try {
                JSONObject(modelsJson)
            } catch (_: Exception) {
                return emptyList()
            }
            val modelsArray = root.optJSONArray("models") ?: return emptyList()
            val candidates = mutableListOf<RankedModel>()

            for (i in 0 until modelsArray.length()) {
                val item = modelsArray.optJSONObject(i) ?: continue
                val rawName = item.optString("name", "")
                if (rawName.isBlank()) continue
                val methods = item.optJSONArray("supportedGenerationMethods") ?: continue
                val canGenerate = (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                if (!canGenerate) continue

                val id = normalizeModelName(rawName)
                val lower = id.lowercase()
                if (!lower.startsWith("gemini-")) continue
                if (EXCLUDED_MODEL_SUBSTRINGS.any { lower.contains(it) }) continue

                val versionMatch = MODEL_VERSION_REGEX.find(lower)
                val major = versionMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val minor = versionMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                val isFlash = lower.contains("flash")
                val isLite = lower.contains("lite")
                val isLatestAlias = lower == "gemini-flash-latest" || lower.contains("flash-latest")

                val tier = when {
                    isFlash && major >= 3 && (isLite || lower.contains("3.6")) -> 5
                    isFlash && !isLatestAlias && major >= 3 -> 4
                    isLatestAlias -> 3
                    isFlash -> 2
                    else -> 0
                }
                val stability = when {
                    lower.contains("exp") -> 0
                    lower.contains("preview") -> 1
                    else -> 2
                }
                candidates.add(
                    RankedModel(
                        id = id,
                        tier = tier,
                        major = major,
                        minor = minor,
                        stability = stability,
                        length = id.length
                    )
                )
            }

            return candidates
                .sortedWith(
                    compareByDescending<RankedModel> { it.tier }
                        .thenByDescending { it.major }
                        .thenByDescending { it.minor }
                        .thenByDescending { it.stability }
                        .thenBy { it.length }
                )
                .map { it.id }
                .distinct()
                .take(6)
        }

        fun parseBatchResponse(responseText: String, expectedCount: Int): List<String> {
            val cleaned = responseText
                .replace(Regex("""```[a-zA-Z]*"""), "")
                .replace("```", "")
                .trim()
            if (cleaned.isEmpty() || expectedCount <= 0) return emptyList()

            val byIndex = mutableMapOf<Int, String>()
            val rawLines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
            var lastIdx: Int? = null
            for (line in rawLines) {
                val match = NUMBERED_LINE_REGEX.matchEntire(line)
                if (match != null) {
                    val idx = match.groupValues[1].toIntOrNull()?.minus(1) ?: continue
                    val value = match.groupValues[2]
                        .replace(DIRECTION_TAG_REGEX, "")
                        .trim()
                        .trim('"')
                    if (idx in 0 until expectedCount) {
                        lastIdx = idx
                        if (value.isNotEmpty()) {
                            byIndex[idx] = value
                        }
                    }
                } else if (lastIdx != null) {
                    // Append multi-line continuation belonging to the previous numbered message
                    val cont = line.replace(DIRECTION_TAG_REGEX, "").trim().trim('"')
                    if (cont.isNotEmpty()) {
                        val existing = byIndex[lastIdx]
                        byIndex[lastIdx] = if (existing.isNullOrEmpty()) cont else "$existing $cont"
                    }
                }
            }

            if (byIndex.isNotEmpty()) {
                val minRequired = if (expectedCount <= 2) expectedCount else ((expectedCount + 1) / 2)
                if (byIndex.size < minRequired) {
                    return emptyList()
                }
                return (0 until expectedCount).map { idx -> byIndex[idx] ?: "" }
            }

            return if (rawLines.size == expectedCount) {
                rawLines.map { it.replace(DIRECTION_TAG_REGEX, "").trim().trim('"') }
            } else {
                emptyList()
            }
        }

        internal fun hasMeaningfulTranslation(inputs: List<String>, outputs: List<String>): Boolean {
            if (inputs.size != outputs.size || inputs.isEmpty()) return false
            val substantialIndices = inputs.indices.filter { inputs[it].trim().length > 3 }
            if (substantialIndices.isEmpty()) return outputs.any { it.isNotBlank() }
            return substantialIndices.any { idx ->
                val out = outputs[idx].trim()
                out.isNotEmpty() && !out.equals(inputs[idx].trim(), ignoreCase = true)
            }
        }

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
        val key = apiKey?.trim() ?: defaultApiKey?.trim()
        if (key.isNullOrBlank()) {
            return ConversionResult.Failure(
                originalText = request.rawText,
                errorMessage = "No Gemini API Key configured."
            )
        }

        return withContext(Dispatchers.IO) {
            lastError = null
            val primary = cachedModelName?.let(::normalizeModelName) ?: CANDIDATE_MODELS.first()
            var firstFailure: ConversionResult.Failure? = null

            val primaryRes = executeGeminiCall(primary, key, request)
            if (primaryRes is ConversionResult.Success) {
                cachedModelName = primary
                return@withContext primaryRes
            }
            if (primaryRes is ConversionResult.Failure) {
                lastError = primaryRes.errorMessage
                if (isAuthError(primaryRes.errorMessage)) {
                    return@withContext primaryRes
                }
                firstFailure = primaryRes
                if (primaryRes.errorMessage.contains("(404)") && normalizeModelName(cachedModelName.orEmpty()) == primary) {
                    cachedModelName = null
                }
                val shouldRetry = primaryRes.errorMessage.contains("(404)") ||
                    primaryRes.errorMessage.contains("(429)") ||
                    primaryRes.errorMessage.contains("(503)") ||
                    primaryRes.errorMessage.contains("(400)")
                if (!shouldRetry) {
                    return@withContext primaryRes
                }
            }

            val queue = buildModelQueue(key, includeCached = false).filter { it != primary }.take(3)
            for (model in queue) {
                val result = executeGeminiCall(model, key, request)
                if (result is ConversionResult.Success) {
                    cachedModelName = model
                    lastError = null
                    return@withContext result
                }
                if (result is ConversionResult.Failure) {
                    lastError = result.errorMessage
                    if (isAuthError(result.errorMessage)) {
                        return@withContext result
                    }
                    if (firstFailure == null || (firstFailure.errorMessage.contains("(404)") && !result.errorMessage.contains("(404)"))) {
                        firstFailure = result
                    }
                }
            }

            return@withContext firstFailure ?: ConversionResult.Failure(
                originalText = request.rawText,
                errorMessage = "No compatible Gemini model responded."
            )
        }
    }

    override suspend fun convertBatch(
        messages: List<String>,
        direction: TranslationDirection,
        apiKey: String?
    ): List<String> {
        val key = apiKey?.trim() ?: defaultApiKey?.trim()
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

            val prompt = promptSb.toString()
            val primary = cachedModelName?.let(::normalizeModelName) ?: CANDIDATE_MODELS.first()
            var firstFailureMsg: String? = null

            fun tryModel(model: String): List<String>? {
                val res = executeRawGeminiCall(model, key, prompt, timeoutMs = 10000L, maxOutputTokens = 4096)
                if (res is ConversionResult.Success) {
                    val parsed = parseBatchResponse(res.outputText, messages.size)
                    if (parsed.size == messages.size) {
                        val merged = messages.indices.map { i -> parsed[i].ifBlank { messages[i] } }
                        if (hasMeaningfulTranslation(messages, merged)) {
                            cachedModelName = model
                            lastError = null
                            return merged
                        }
                        firstFailureMsg = firstFailureMsg ?: "Model echoed unchanged text"
                        safeLogWarn("Batch echoed unchanged text on $model")
                    } else {
                        firstFailureMsg = firstFailureMsg ?: "Unparseable batch response"
                        safeLogWarn("Batch parse failed on $model")
                    }
                } else if (res is ConversionResult.Failure) {
                    if (firstFailureMsg == null || (firstFailureMsg!!.contains("(404)") && !res.errorMessage.contains("(404)"))) {
                        firstFailureMsg = res.errorMessage
                    }
                    safeLogWarn("Batch failed on $model: ${res.errorMessage.take(160)}")
                    if (res.errorMessage.contains("(404)") && normalizeModelName(cachedModelName.orEmpty()) == model) {
                        cachedModelName = null
                    }
                }
                return null
            }

            tryModel(primary)?.let { return@withContext it }
            if (firstFailureMsg != null && isAuthError(firstFailureMsg!!)) {
                lastError = firstFailureMsg
                return@withContext emptyList()
            }

            val fallbacks = buildModelQueue(key, includeCached = false).filter { it != primary }.take(2)
            for (model in fallbacks) {
                tryModel(model)?.let { return@withContext it }
                if (firstFailureMsg != null && isAuthError(firstFailureMsg!!)) {
                    break
                }
            }
            lastError = firstFailureMsg ?: "No compatible Gemini model responded."
            emptyList()
        }
    }

    private fun executeGeminiCall(model: String, key: String, request: ConversionRequest): ConversionResult {
        val formattedUserPrompt = buildPromptWithDirection(request.rawText, request.direction)
        return executeRawGeminiCall(
            model = model,
            key = key,
            userPrompt = formattedUserPrompt,
            timeoutMs = request.timeoutMs,
            originalTextForError = request.rawText,
            maxOutputTokens = 1024,
            preserveChatStyle = request.preserveChatStyle
        )
    }

    private fun executeRawGeminiCall(
        model: String,
        key: String,
        userPrompt: String,
        timeoutMs: Long,
        originalTextForError: String = userPrompt,
        disableThinking: Boolean = shouldMinimizeThinking(model),
        thinkingLevelOverride: String? = null,
        maxOutputTokens: Int = 2048,
        preserveChatStyle: Boolean = true
    ): ConversionResult {
        val startTime = System.currentTimeMillis()
        var connection: HttpURLConnection? = null
        try {
            val cleanModel = normalizeModelName(model)
            val modelPath = "models/$cleanModel"
            val urlString = "https://generativelanguage.googleapis.com/v1beta/$modelPath:generateContent"
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs.toInt().coerceIn(3000, 12000)
                readTimeout = timeoutMs.toInt().coerceIn(3000, 12000)
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", key)
            }

            val payload = buildRequestPayload(
                text = userPrompt,
                disableThinking = disableThinking,
                model = cleanModel,
                thinkingLevelOverride = thinkingLevelOverride,
                maxOutputTokens = maxOutputTokens,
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
                        originalText = originalTextForError,
                        errorMessage = "Empty response received from Gemini."
                    )
                }
            } else {
                val errorStr = connection.errorStream?.let { stream ->
                    BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
                } ?: "HTTP $responseCode"
                // If thinkingConfig is rejected with HTTP 400, step MINIMAL -> LOW first before dropping it
                if (responseCode == HttpURLConnection.HTTP_BAD_REQUEST && disableThinking) {
                    connection.disconnect()
                    connection = null
                    val usedLevel = thinkingLevelOverride ?: preferredThinkingLevel(cleanModel)
                    return if (usedLevel == "MINIMAL") {
                        executeRawGeminiCall(
                            model = model,
                            key = key,
                            userPrompt = userPrompt,
                            timeoutMs = timeoutMs,
                            originalTextForError = originalTextForError,
                            disableThinking = true,
                            thinkingLevelOverride = "LOW",
                            maxOutputTokens = maxOutputTokens,
                            preserveChatStyle = preserveChatStyle
                        )
                    } else {
                        executeRawGeminiCall(
                            model = model,
                            key = key,
                            userPrompt = userPrompt,
                            timeoutMs = timeoutMs,
                            originalTextForError = originalTextForError,
                            disableThinking = false,
                            thinkingLevelOverride = null,
                            maxOutputTokens = maxOutputTokens,
                            preserveChatStyle = preserveChatStyle
                        )
                    }
                }
                return ConversionResult.Failure(
                    originalText = originalTextForError,
                    errorMessage = "Gemini API Error ($responseCode): $errorStr"
                )
            }
        } catch (e: Exception) {
            return ConversionResult.Failure(
                originalText = originalTextForError,
                errorMessage = "Gemini Request Failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun safeLogWarn(message: String) {
        try {
            android.util.Log.w("GeminiProvider", message)
        } catch (_: Throwable) {
            // Safe no-op in JVM unit tests
        }
    }

    suspend fun testApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("API Key cannot be blank"))
        }

        // Probe fresh when validating a newly entered key
        cachedModelName = null
        val modelsToTry = buildModelQueue(key, includeCached = false, forceRefreshDiscovery = true)
        var firstError: String? = null

        for (model in modelsToTry) {
            val res = executeRawGeminiCall(
                model = model,
                key = key,
                userPrompt = "Translate to Manglish: Hello friend",
                timeoutMs = 8000L,
                originalTextForError = "Hello friend"
            )
            if (res is ConversionResult.Success) {
                cachedModelName = model
                return@withContext Result.success("Connected ($model)")
            } else if (res is ConversionResult.Failure) {
                if (isAuthError(res.errorMessage)) {
                    return@withContext Result.failure(Exception(res.errorMessage))
                }
                if (firstError == null || (firstError.contains("(404)") && !res.errorMessage.contains("(404)"))) {
                    firstError = res.errorMessage
                }
            }
        }

        Result.failure(Exception(firstError ?: "No compatible Gemini model responded."))
    }

    private fun buildModelQueue(
        key: String,
        includeCached: Boolean,
        forceRefreshDiscovery: Boolean = false
    ): List<String> {
        val cached = if (includeCached) cachedModelName?.let(::normalizeModelName) else null
        val discovered = discoverActiveModels(key, forceRefresh = forceRefreshDiscovery)
        return buildList {
            if (!cached.isNullOrBlank()) add(cached)
            addAll(discovered)
            addAll(CANDIDATE_MODELS)
        }.map(::normalizeModelName).distinct()
    }

    private fun discoverActiveModels(key: String, forceRefresh: Boolean = false): List<String> {
        val keyHash = key.hashCode()
        if (!forceRefresh && cachedDiscoveredKeyHash == keyHash && cachedDiscoveredModels.isNotEmpty()) {
            return cachedDiscoveredModels
        }
        var connection: HttpURLConnection? = null
        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("x-goog-api-key", key)
            }

            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val json = BufferedReader(InputStreamReader(connection.inputStream, "UTF-8")).use { it.readText() }
                val ranked = rankDiscoveredModels(json)
                if (ranked.isNotEmpty()) {
                    cachedDiscoveredKeyHash = keyHash
                    cachedDiscoveredModels = ranked
                }
                return ranked
            }
        } catch (_: Exception) {
        } finally {
            connection?.disconnect()
        }
        return emptyList()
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

    fun buildRequestPayload(
        text: String,
        disableThinking: Boolean = false,
        model: String = "",
        thinkingLevelOverride: String? = null,
        maxOutputTokens: Int = 2048,
        preserveChatStyle: Boolean = true
    ): JSONObject {
        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().apply { put("text", systemPrompt(preserveChatStyle)) })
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
                put("maxOutputTokens", maxOutputTokens)
                put("topP", 0.95)
                if (disableThinking) {
                    val level = thinkingLevelOverride ?: preferredThinkingLevel(model)
                    if (level != null) {
                        put("thinkingConfig", JSONObject().apply {
                            put("thinkingLevel", level)
                        })
                    } else {
                        put("thinkingConfig", JSONObject().apply {
                            put("thinkingBudget", 0)
                        })
                    }
                }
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

        // Gemini 2.5 models may include internal {"thought": true, "text": "..."} parts before the final answer.
        val answerParts = mutableListOf<String>()
        var firstFallback = ""
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            val text = part.optString("text", "")
            if (text.isBlank()) continue
            if (firstFallback.isEmpty()) firstFallback = text
            if (!part.optBoolean("thought", false)) {
                answerParts.add(text)
            }
        }
        return if (answerParts.isNotEmpty()) answerParts.joinToString("") else firstFallback
    }
}
