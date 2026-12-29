package com.manglish.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "manglish_preferences")

data class UserPreferences(
    val isAiFallbackEnabled: Boolean = true,
    val preserveChatPersonality: Boolean = true,
    val customApiKey: String = "",
    val groqApiKey: String = "",
    val selectedProvider: Provider = Provider.GEMINI,
    val autoHideOnHomeScreen: Boolean = true,
    val bubbleSizeDp: Int = 40,
    val bubbleOpacity: Float = 0.85f
)

enum class Provider {
    GEMINI,
    GROQ
}

class UserPreferencesRepository(private val context: Context) {

    companion object {
        private val KEY_AI_FALLBACK = booleanPreferencesKey("ai_fallback_enabled")
        private val KEY_PRESERVE_PERSONALITY = booleanPreferencesKey("preserve_chat_personality")
        private val KEY_CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        private val KEY_AUTO_HIDE_HOME = booleanPreferencesKey("auto_hide_home_screen")
        private val KEY_BUBBLE_SIZE = intPreferencesKey("bubble_size_dp")
        private val KEY_BUBBLE_OPACITY = floatPreferencesKey("bubble_opacity")
        private val KEY_GROQ_API_KEY = stringPreferencesKey("groq_api_key")
        private val KEY_SELECTED_PROVIDER = stringPreferencesKey("selected_provider")
    }

    val userPreferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { preferences ->
        UserPreferences(
            isAiFallbackEnabled = preferences[KEY_AI_FALLBACK] ?: true,
            preserveChatPersonality = preferences[KEY_PRESERVE_PERSONALITY] ?: true,
            customApiKey = preferences[KEY_CUSTOM_API_KEY] ?: "",
            groqApiKey = preferences[KEY_GROQ_API_KEY] ?: "",
            selectedProvider = preferences[KEY_SELECTED_PROVIDER]?.let { Provider.valueOf(it) } ?: Provider.GEMINI,
            autoHideOnHomeScreen = preferences[KEY_AUTO_HIDE_HOME] ?: true,
            bubbleSizeDp = preferences[KEY_BUBBLE_SIZE] ?: 40,
            bubbleOpacity = preferences[KEY_BUBBLE_OPACITY] ?: 0.85f
        )
    }

    suspend fun setAiFallbackEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AI_FALLBACK] = enabled
        }
    }

    suspend fun setPreserveChatPersonality(preserve: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_PRESERVE_PERSONALITY] = preserve
        }
    }

    suspend fun setCustomApiKey(apiKey: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CUSTOM_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setGroqApiKey(apiKey: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_GROQ_API_KEY] = apiKey.trim()
        }
    }

    suspend fun setSelectedProvider(provider: Provider) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SELECTED_PROVIDER] = provider.name
        }
    }

    suspend fun setAutoHideOnHomeScreen(autoHide: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AUTO_HIDE_HOME] = autoHide
        }
    }

    suspend fun setBubbleSizeDp(sizeDp: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BUBBLE_SIZE] = sizeDp.coerceIn(28, 72)
        }
    }

    suspend fun setBubbleOpacity(opacity: Float) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BUBBLE_OPACITY] = opacity.coerceIn(0.15f, 1.0f)
        }
    }
}
