package com.manglish.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.manglish.app.data.security.KeyCipher
import com.manglish.app.domain.model.TranslationDirection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "manglish_preferences")

enum class Provider {
    GEMINI,
    GROQ
}

enum class BubbleDockEdge {
    LEFT,
    RIGHT,
    FREE
}

enum class TuiThemeMode {
    OBSIDIAN_AMBER,
    PAPER_INK
}

data class TranslationHistoryEntry(
    val source: String,
    val target: String,
    val tier: String,
    val timestampMs: Long
)

val DEFAULT_ENABLED_CHAT_APPS: Set<String> = setOf(
    "whatsapp",
    "instagram",
    "telegram",
    "messenger",
    "signal",
    "messages"
)

data class UserPreferences(
    val isAiFallbackEnabled: Boolean = true,
    val preserveChatPersonality: Boolean = true,
    val customApiKey: String = "",
    val groqApiKey: String = "",
    val geminiApiKeys: List<String> = emptyList(),
    val groqApiKeys: List<String> = emptyList(),
    val selectedProvider: Provider = Provider.GEMINI,
    val autoProviderFailover: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val bubbleSizeDp: Int = 44,
    val bubbleOpacity: Float = 0.90f,
    val bubbleDockEdge: BubbleDockEdge = BubbleDockEdge.RIGHT,
    val bubbleYPercent: Float = 0.45f,
    val bubbleXPercent: Float = 1.0f,
    val snapToEdge: Boolean = true,
    val chatOnlyMode: Boolean = true,
    val oneTapAutoEdit: Boolean = true,
    val smartTypingPillEnabled: Boolean = true,
    val clipboardSnifferEnabled: Boolean = true,
    val enabledChatApps: Set<String> = DEFAULT_ENABLED_CHAT_APPS,
    val mutedChats: Set<String> = emptySet(),
    val customPhrases: Map<String, String> = emptyMap(),
    val tuiTheme: TuiThemeMode = TuiThemeMode.OBSIDIAN_AMBER,
    val recentHistory: List<TranslationHistoryEntry> = emptyList(),
    val voiceLanguage: String = "ml",
    val voiceOutputTarget: TranslationDirection = TranslationDirection.FORCE_ENGLISH_TO_MANGLISH,
    val floatingMicButtonEnabled: Boolean = true
) {
    fun activeGeminiKeys(): List<String> =
        (geminiApiKeys + listOf(customApiKey)).map { it.trim() }.filter { it.isNotBlank() }.distinct()

    fun activeGroqKeys(): List<String> =
        (groqApiKeys + listOf(groqApiKey)).map { it.trim() }.filter { it.isNotBlank() }.distinct()

    fun activeKeysForSelectedProvider(): List<String> = when (selectedProvider) {
        Provider.GROQ -> activeGroqKeys()
        Provider.GEMINI -> activeGeminiKeys()
    }

    fun secondaryProvider(): Provider = when (selectedProvider) {
        Provider.GEMINI -> Provider.GROQ
        Provider.GROQ -> Provider.GEMINI
    }

    fun activeKeysForSecondaryProvider(): List<String> = when (secondaryProvider()) {
        Provider.GROQ -> activeGroqKeys()
        Provider.GEMINI -> activeGeminiKeys()
    }
}

class UserPreferencesRepository(private val context: Context) {

    companion object {
        private const val MAX_HISTORY_ENTRIES = 25
        private const val SYNC_PREFS_NAME = "bubble_sync_prefs"
        private const val SYNC_KEY_THEME = "tui_theme_mode"
        private const val SYNC_KEY_AUTO_START_BOOT = "auto_start_on_boot"
        private const val SYNC_KEY_WAS_RUNNING = "was_service_running"

        private val KEY_AI_FALLBACK = booleanPreferencesKey("ai_fallback_enabled")
        private val KEY_PRESERVE_PERSONALITY = booleanPreferencesKey("preserve_chat_personality")
        private val KEY_CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        private val KEY_BUBBLE_SIZE = intPreferencesKey("bubble_size_dp")
        private val KEY_BUBBLE_OPACITY = floatPreferencesKey("bubble_opacity")
        private val KEY_GROQ_API_KEY = stringPreferencesKey("groq_api_key")
        private val KEY_GEMINI_API_KEYS = stringPreferencesKey("gemini_api_keys_json")
        private val KEY_GROQ_API_KEYS = stringPreferencesKey("groq_api_keys_json")
        private val KEY_SELECTED_PROVIDER = stringPreferencesKey("selected_provider")
        private val KEY_AUTO_PROVIDER_FAILOVER = booleanPreferencesKey("auto_provider_failover")
        private val KEY_AUTO_START_ON_BOOT = booleanPreferencesKey("auto_start_on_boot")

        private val KEY_BUBBLE_DOCK_EDGE = stringPreferencesKey("bubble_dock_edge")
        private val KEY_BUBBLE_Y_PERCENT = floatPreferencesKey("bubble_y_percent")
        private val KEY_BUBBLE_X_PERCENT = floatPreferencesKey("bubble_x_percent")
        private val KEY_SNAP_TO_EDGE = booleanPreferencesKey("snap_to_edge")
        private val KEY_CHAT_ONLY_MODE = booleanPreferencesKey("chat_only_mode")
        private val KEY_ONE_TAP_AUTO_EDIT = booleanPreferencesKey("one_tap_auto_edit")
        private val KEY_SMART_TYPING_PILL = booleanPreferencesKey("smart_typing_pill_enabled")
        private val KEY_CLIPBOARD_SNIFFER = booleanPreferencesKey("clipboard_sniffer_enabled")
        private val KEY_ENABLED_CHAT_APPS = stringSetPreferencesKey("enabled_chat_apps")
        private val KEY_MUTED_CHATS = stringSetPreferencesKey("muted_chats")
        private val KEY_CUSTOM_PHRASES = stringPreferencesKey("custom_phrases_json")
        private val KEY_TUI_THEME = stringPreferencesKey("tui_theme_mode")
        private val KEY_RECENT_HISTORY = stringPreferencesKey("recent_history_json")
        private val KEY_VOICE_LANGUAGE = stringPreferencesKey("voice_language")
        private val KEY_VOICE_OUTPUT_TARGET = stringPreferencesKey("voice_output_target")
        private val KEY_FLOATING_MIC_BUTTON = booleanPreferencesKey("floating_mic_button_enabled")

        fun parseKeyList(json: String?): List<String> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val key = KeyCipher.shared.decrypt(arr.optString(i, "")).trim()
                        if (key.isNotBlank()) add(key)
                    }
                }.distinct()
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun serializeKeyList(keys: List<String>): String {
            val arr = JSONArray()
            keys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
                .forEach { arr.put(KeyCipher.shared.encrypt(it)) }
            return arr.toString()
        }

        fun parseCustomPhrases(json: String?): Map<String, String> {
            if (json.isNullOrBlank()) return emptyMap()
            return try {
                val obj = JSONObject(json)
                val out = linkedMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    val v = obj.optString(k, "").trim()
                    if (k.isNotBlank() && v.isNotBlank()) {
                        out[k] = v
                    }
                }
                out
            } catch (_: Exception) {
                emptyMap()
            }
        }

        fun serializeCustomPhrases(phrases: Map<String, String>): String {
            val obj = JSONObject()
            phrases.entries.forEach { (k, v) ->
                val ck = k.trim()
                val cv = v.trim()
                if (ck.isNotBlank() && cv.isNotBlank()) {
                    obj.put(ck, cv)
                }
            }
            return obj.toString()
        }

        fun parseHistory(json: String?): List<TranslationHistoryEntry> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(json)
                val out = ArrayList<TranslationHistoryEntry>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val source = obj.optString("s", "")
                    val target = obj.optString("t", "")
                    if (source.isNotBlank() && target.isNotBlank()) {
                        out.add(
                            TranslationHistoryEntry(
                                source = source,
                                target = target,
                                tier = obj.optString("r", "LOCAL"),
                                timestampMs = obj.optLong("ts", 0L)
                            )
                        )
                    }
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun serializeHistory(entries: List<TranslationHistoryEntry>): String {
            val arr = JSONArray()
            entries.take(MAX_HISTORY_ENTRIES).forEach { entry ->
                arr.put(
                    JSONObject().apply {
                        put("s", entry.source)
                        put("t", entry.target)
                        put("r", entry.tier)
                        put("ts", entry.timestampMs)
                    }
                )
            }
            return arr.toString()
        }
    }

    private val syncPrefs by lazy {
        context.applicationContext.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getCachedThemeSync(): TuiThemeMode {
        val raw = syncPrefs.getString(SYNC_KEY_THEME, null) ?: return TuiThemeMode.OBSIDIAN_AMBER
        return runCatching { TuiThemeMode.valueOf(raw) }.getOrDefault(TuiThemeMode.OBSIDIAN_AMBER)
    }

    private fun cacheThemeSync(mode: TuiThemeMode) {
        if (syncPrefs.getString(SYNC_KEY_THEME, null) != mode.name) {
            syncPrefs.edit().putString(SYNC_KEY_THEME, mode.name).apply()
        }
    }

    fun isAutoStartOnBootSync(): Boolean = syncPrefs.getBoolean(SYNC_KEY_AUTO_START_BOOT, false)

    fun setAutoStartOnBootSync(enabled: Boolean) {
        syncPrefs.edit().putBoolean(SYNC_KEY_AUTO_START_BOOT, enabled).apply()
    }

    fun wasServiceRunningSync(): Boolean = syncPrefs.getBoolean(SYNC_KEY_WAS_RUNNING, false)

    fun setWasServiceRunningSync(running: Boolean) {
        syncPrefs.edit().putBoolean(SYNC_KEY_WAS_RUNNING, running).apply()
    }

    val userPreferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { preferences ->
        val provider = preferences[KEY_SELECTED_PROVIDER]?.let { raw ->
            runCatching { Provider.valueOf(raw) }.getOrDefault(Provider.GEMINI)
        } ?: Provider.GEMINI

        val dockEdge = preferences[KEY_BUBBLE_DOCK_EDGE]?.let { raw ->
            runCatching { BubbleDockEdge.valueOf(raw) }.getOrDefault(BubbleDockEdge.RIGHT)
        } ?: BubbleDockEdge.RIGHT

        val themeMode = preferences[KEY_TUI_THEME]?.let { raw ->
            runCatching { TuiThemeMode.valueOf(raw) }.getOrDefault(TuiThemeMode.OBSIDIAN_AMBER)
        } ?: TuiThemeMode.OBSIDIAN_AMBER
        cacheThemeSync(themeMode)

        val autoStartOnBoot = preferences[KEY_AUTO_START_ON_BOOT] ?: false
        if (syncPrefs.getBoolean(SYNC_KEY_AUTO_START_BOOT, false) != autoStartOnBoot) {
            setAutoStartOnBootSync(autoStartOnBoot)
        }

        val legacyGeminiKey = KeyCipher.shared.decrypt(preferences[KEY_CUSTOM_API_KEY].orEmpty()).trim()
        val legacyGroqKey = KeyCipher.shared.decrypt(preferences[KEY_GROQ_API_KEY].orEmpty()).trim()
        val parsedGeminiKeys = parseKeyList(preferences[KEY_GEMINI_API_KEYS]).ifEmpty {
            if (legacyGeminiKey.isNotBlank()) listOf(legacyGeminiKey) else emptyList()
        }
        val parsedGroqKeys = parseKeyList(preferences[KEY_GROQ_API_KEYS]).ifEmpty {
            if (legacyGroqKey.isNotBlank()) listOf(legacyGroqKey) else emptyList()
        }

        val voiceLanguage = preferences[KEY_VOICE_LANGUAGE]?.takeIf { it == "ml" || it == "en" } ?: "ml"
        val voiceOutputTarget = preferences[KEY_VOICE_OUTPUT_TARGET]?.let { raw ->
            runCatching { TranslationDirection.valueOf(raw) }.getOrNull()
        }?.takeIf {
            it == TranslationDirection.FORCE_ENGLISH_TO_MANGLISH ||
                it == TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
        } ?: TranslationDirection.FORCE_ENGLISH_TO_MANGLISH

        UserPreferences(
            isAiFallbackEnabled = preferences[KEY_AI_FALLBACK] ?: true,
            preserveChatPersonality = preferences[KEY_PRESERVE_PERSONALITY] ?: true,
            customApiKey = parsedGeminiKeys.firstOrNull() ?: legacyGeminiKey,
            groqApiKey = parsedGroqKeys.firstOrNull() ?: legacyGroqKey,
            geminiApiKeys = parsedGeminiKeys,
            groqApiKeys = parsedGroqKeys,
            selectedProvider = provider,
            autoProviderFailover = preferences[KEY_AUTO_PROVIDER_FAILOVER] ?: true,
            autoStartOnBoot = autoStartOnBoot,
            bubbleSizeDp = (preferences[KEY_BUBBLE_SIZE] ?: 44).coerceIn(32, 64),
            bubbleOpacity = (preferences[KEY_BUBBLE_OPACITY] ?: 0.90f).coerceIn(0.20f, 1.0f),
            bubbleDockEdge = dockEdge,
            bubbleYPercent = (preferences[KEY_BUBBLE_Y_PERCENT] ?: 0.45f).coerceIn(0.10f, 0.85f),
            bubbleXPercent = (preferences[KEY_BUBBLE_X_PERCENT] ?: 1.0f).coerceIn(0.0f, 1.0f),
            snapToEdge = preferences[KEY_SNAP_TO_EDGE] ?: true,
            chatOnlyMode = preferences[KEY_CHAT_ONLY_MODE] ?: true,
            oneTapAutoEdit = preferences[KEY_ONE_TAP_AUTO_EDIT] ?: true,
            smartTypingPillEnabled = preferences[KEY_SMART_TYPING_PILL] ?: true,
            clipboardSnifferEnabled = preferences[KEY_CLIPBOARD_SNIFFER] ?: true,
            enabledChatApps = preferences[KEY_ENABLED_CHAT_APPS] ?: DEFAULT_ENABLED_CHAT_APPS,
            mutedChats = preferences[KEY_MUTED_CHATS] ?: emptySet(),
            customPhrases = parseCustomPhrases(preferences[KEY_CUSTOM_PHRASES]),
            tuiTheme = themeMode,
            recentHistory = parseHistory(preferences[KEY_RECENT_HISTORY]),
            voiceLanguage = voiceLanguage,
            voiceOutputTarget = voiceOutputTarget,
            floatingMicButtonEnabled = preferences[KEY_FLOATING_MIC_BUTTON] ?: true
        )
    }

    suspend fun setAiFallbackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AI_FALLBACK] = enabled }
    }

    suspend fun setPreserveChatPersonality(preserve: Boolean) {
        context.dataStore.edit { it[KEY_PRESERVE_PERSONALITY] = preserve }
    }

    suspend fun setCustomApiKey(apiKey: String) {
        val clean = apiKey.trim()
        context.dataStore.edit { prefs ->
            prefs[KEY_CUSTOM_API_KEY] = KeyCipher.shared.encrypt(clean)
            val existing = parseKeyList(prefs[KEY_GEMINI_API_KEYS]).toMutableList()
            if (clean.isBlank()) {
                if (existing.isNotEmpty()) existing.removeAt(0)
            } else if (existing.isEmpty()) {
                existing.add(clean)
            } else {
                existing[0] = clean
            }
            prefs[KEY_GEMINI_API_KEYS] = serializeKeyList(existing)
        }
    }

    suspend fun setGroqApiKey(apiKey: String) {
        val clean = apiKey.trim()
        context.dataStore.edit { prefs ->
            prefs[KEY_GROQ_API_KEY] = KeyCipher.shared.encrypt(clean)
            val existing = parseKeyList(prefs[KEY_GROQ_API_KEYS]).toMutableList()
            if (clean.isBlank()) {
                if (existing.isNotEmpty()) existing.removeAt(0)
            } else if (existing.isEmpty()) {
                existing.add(clean)
            } else {
                existing[0] = clean
            }
            prefs[KEY_GROQ_API_KEYS] = serializeKeyList(existing)
        }
    }

    suspend fun setGeminiApiKeys(keys: List<String>) {
        val clean = keys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        context.dataStore.edit { prefs ->
            prefs[KEY_GEMINI_API_KEYS] = serializeKeyList(clean)
            prefs[KEY_CUSTOM_API_KEY] = KeyCipher.shared.encrypt(clean.firstOrNull().orEmpty())
        }
    }

    suspend fun setGroqApiKeys(keys: List<String>) {
        val clean = keys.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        context.dataStore.edit { prefs ->
            prefs[KEY_GROQ_API_KEYS] = serializeKeyList(clean)
            prefs[KEY_GROQ_API_KEY] = KeyCipher.shared.encrypt(clean.firstOrNull().orEmpty())
        }
    }

    suspend fun setSelectedProvider(provider: Provider) {
        context.dataStore.edit { it[KEY_SELECTED_PROVIDER] = provider.name }
    }

    suspend fun setAutoProviderFailover(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_PROVIDER_FAILOVER] = enabled }
    }

    suspend fun setAutoStartOnBoot(enabled: Boolean) {
        setAutoStartOnBootSync(enabled)
        context.dataStore.edit { it[KEY_AUTO_START_ON_BOOT] = enabled }
    }

    suspend fun setBubbleSizeDp(sizeDp: Int) {
        context.dataStore.edit { it[KEY_BUBBLE_SIZE] = sizeDp.coerceIn(32, 64) }
    }

    suspend fun setBubbleOpacity(opacity: Float) {
        context.dataStore.edit { it[KEY_BUBBLE_OPACITY] = opacity.coerceIn(0.20f, 1.0f) }
    }

    suspend fun setBubblePosition(
        edge: BubbleDockEdge,
        yPercent: Float,
        xPercent: Float = if (edge == BubbleDockEdge.LEFT) 0f else 1f
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_BUBBLE_DOCK_EDGE] = edge.name
            prefs[KEY_BUBBLE_Y_PERCENT] = yPercent.coerceIn(0.10f, 0.85f)
            prefs[KEY_BUBBLE_X_PERCENT] = xPercent.coerceIn(0.0f, 1.0f)
        }
    }

    suspend fun setSnapToEdge(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SNAP_TO_EDGE] = enabled }
    }

    suspend fun setChatOnlyMode(enabled: Boolean) {
        context.dataStore.edit { it[KEY_CHAT_ONLY_MODE] = enabled }
    }

    suspend fun setOneTapAutoEdit(enabled: Boolean) {
        context.dataStore.edit { it[KEY_ONE_TAP_AUTO_EDIT] = enabled }
    }

    suspend fun setSmartTypingPillEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SMART_TYPING_PILL] = enabled }
    }

    suspend fun setClipboardSnifferEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_CLIPBOARD_SNIFFER] = enabled }
    }

    suspend fun setEnabledChatApps(apps: Set<String>) {
        context.dataStore.edit { it[KEY_ENABLED_CHAT_APPS] = apps }
    }

    suspend fun muteChat(muteKey: String) {
        val clean = muteKey.trim()
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            val next = (prefs[KEY_MUTED_CHATS] ?: emptySet()).toMutableSet()
            next.add(clean)
            prefs[KEY_MUTED_CHATS] = next
        }
    }

    suspend fun unmuteChat(muteKey: String) {
        context.dataStore.edit { prefs ->
            val next = (prefs[KEY_MUTED_CHATS] ?: emptySet()).toMutableSet()
            next.remove(muteKey)
            prefs[KEY_MUTED_CHATS] = next
        }
    }

    suspend fun clearMutedChats() {
        context.dataStore.edit { it.remove(KEY_MUTED_CHATS) }
    }

    suspend fun addCustomPhrase(source: String, target: String) {
        val cs = source.trim()
        val ct = target.trim()
        if (cs.isEmpty() || ct.isEmpty()) return
        context.dataStore.edit { prefs ->
            val map = parseCustomPhrases(prefs[KEY_CUSTOM_PHRASES]).toMutableMap()
            map[cs] = ct
            prefs[KEY_CUSTOM_PHRASES] = serializeCustomPhrases(map)
        }
    }

    suspend fun removeCustomPhrase(source: String) {
        context.dataStore.edit { prefs ->
            val map = parseCustomPhrases(prefs[KEY_CUSTOM_PHRASES]).toMutableMap()
            map.remove(source)
            prefs[KEY_CUSTOM_PHRASES] = serializeCustomPhrases(map)
        }
    }

    suspend fun setTuiTheme(mode: TuiThemeMode) {
        cacheThemeSync(mode)
        context.dataStore.edit { it[KEY_TUI_THEME] = mode.name }
    }

    suspend fun addHistoryEntry(source: String, target: String, tier: String) {
        val cleanSource = source.trim()
        val cleanTarget = target.trim()
        if (cleanSource.isBlank() || cleanTarget.isBlank() || cleanSource == cleanTarget) return

        context.dataStore.edit { prefs ->
            val current = parseHistory(prefs[KEY_RECENT_HISTORY]).toMutableList()
            current.removeAll { it.source == cleanSource && it.target == cleanTarget }
            current.add(
                0,
                TranslationHistoryEntry(
                    source = cleanSource.take(240),
                    target = cleanTarget.take(240),
                    tier = tier,
                    timestampMs = System.currentTimeMillis()
                )
            )
            prefs[KEY_RECENT_HISTORY] = serializeHistory(current.take(MAX_HISTORY_ENTRIES))
        }
    }

    suspend fun clearHistory() {
        context.dataStore.edit { it.remove(KEY_RECENT_HISTORY) }
    }

    suspend fun setVoiceLanguage(code: String) {
        val normalized = if (code.equals("en", ignoreCase = true)) "en" else "ml"
        context.dataStore.edit { it[KEY_VOICE_LANGUAGE] = normalized }
    }

    suspend fun setVoiceOutputTarget(direction: TranslationDirection) {
        val safe = if (direction == TranslationDirection.FORCE_MANGLISH_TO_ENGLISH) {
            TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
        } else {
            TranslationDirection.FORCE_ENGLISH_TO_MANGLISH
        }
        context.dataStore.edit { it[KEY_VOICE_OUTPUT_TARGET] = safe.name }
    }

    suspend fun setFloatingMicButtonEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_FLOATING_MIC_BUTTON] = enabled }
    }
}
