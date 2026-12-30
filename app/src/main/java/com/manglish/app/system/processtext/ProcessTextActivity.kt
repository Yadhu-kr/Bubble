package com.manglish.app.system.processtext

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.manglish.app.R
import com.manglish.app.ai.gemini.GeminiConversionProvider
import com.manglish.app.ai.groq.GroqConversionProvider
import com.manglish.app.data.preferences.Provider
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.engine.MultiTierConversionEngine
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.usecase.ConvertTextUseCase
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import com.manglish.app.system.clipboard.ClipboardHelper
import com.manglish.app.system.network.NetworkMonitor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ProcessTextActivity : ComponentActivity() {

    private val preferencesRepository by lazy { UserPreferencesRepository(applicationContext) }
    private val geminiProvider by lazy { GeminiConversionProvider() }
    private val groqProvider by lazy { GroqConversionProvider() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rawText = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        val isReadOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)

        if (rawText.isNullOrBlank()) {
            finish()
            return
        }

        lifecycleScope.launch {
            val userPrefs = preferencesRepository.userPreferencesFlow.first()
            val localEngine = BidirectionalLocalEngine(
                customPhrasesProvider = { userPrefs.customPhrases }
            )
            val primaryProvider = when (userPrefs.selectedProvider) {
                Provider.GROQ -> groqProvider
                Provider.GEMINI -> geminiProvider
            }
            val secondaryProvider = if (userPrefs.autoProviderFailover) {
                when (userPrefs.selectedProvider) {
                    Provider.GROQ -> geminiProvider
                    Provider.GEMINI -> groqProvider
                }
            } else {
                null
            }
            val multiTierEngine = MultiTierConversionEngine(
                localEngine = localEngine,
                aiProvider = primaryProvider,
                isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
                apiKeysProvider = { userPrefs.activeKeysForSelectedProvider() },
                fallbackAiProvider = secondaryProvider,
                fallbackApiKeysProvider = if (secondaryProvider != null) {
                    { userPrefs.activeKeysForSecondaryProvider() }
                } else {
                    null
                }
            )

            val useCase = ConvertTextUseCase(conversionEngine = multiTierEngine)

            val result = useCase(
                rawText = rawText,
                preserveChatStyle = userPrefs.preserveChatPersonality,
                allowAiFallback = userPrefs.isAiFallbackEnabled
            )

            val outputText = when (result) {
                is ConversionResult.Success -> {
                    if (result.outputText.trim() != rawText.trim()) {
                        preferencesRepository.addHistoryEntry(
                            source = rawText,
                            target = result.outputText,
                            tier = result.tierUsed.name
                        )
                    }
                    result.outputText
                }
                is ConversionResult.Failure -> result.originalText
            }

            if (isReadOnly) {
                ClipboardHelper.copyToClipboard(this@ProcessTextActivity, outputText)
                Toast.makeText(
                    this@ProcessTextActivity,
                    getString(R.string.copied_to_clipboard),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                val resultIntent = Intent().apply {
                    putExtra(Intent.EXTRA_PROCESS_TEXT, outputText)
                }
                setResult(Activity.RESULT_OK, resultIntent)
            }
            finish()
        }
    }
}
