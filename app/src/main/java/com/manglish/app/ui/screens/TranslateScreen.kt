package com.manglish.app.ui.screens

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manglish.app.data.preferences.Provider
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.engine.MultiTierConversionEngine
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.domain.usecase.ConvertTextUseCase
import com.manglish.app.engine.mapper.BidirectionalDictionary
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import com.manglish.app.ai.gemini.GeminiConversionProvider
import com.manglish.app.ai.groq.GroqConversionProvider
import com.manglish.app.engine.normalizer.ChatTextCleaner
import com.manglish.app.system.clipboard.ClipboardHelper
import com.manglish.app.system.network.NetworkMonitor
import com.manglish.app.system.voice.TinyAsrModelManager
import com.manglish.app.system.voice.TinyAsrVoiceEngine
import com.manglish.app.system.voice.VoiceDictationState
import com.manglish.app.system.voice.VoiceLanguage
import com.manglish.app.ui.components.DottedLeaderRow
import com.manglish.app.ui.components.MatrixActionButton
import com.manglish.app.ui.components.MatrixSectionLabel
import com.manglish.app.ui.components.MatrixSegmentedChoice
import com.manglish.app.ui.components.MatrixSubScreenHeader
import com.manglish.app.ui.components.ReticleViewport
import com.manglish.app.ui.theme.TuiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TranslateScreen(
    context: Context,
    prefs: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    localEngine: BidirectionalLocalEngine,
    geminiProvider: GeminiConversionProvider,
    groqProvider: GroqConversionProvider,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    onOpenPhrasebook: () -> Unit,
    onOpenVoiceDictation: () -> Unit
) {
    val p = TuiTheme.palette
    val scope = rememberCoroutineScope()
    val voiceEngine = remember(context) { TinyAsrVoiceEngine.shared(context) }
    val voiceState by voiceEngine.state.collectAsState()
    var speakLang by remember(prefs.voiceLanguage) {
        mutableStateOf(VoiceLanguage.fromCode(prefs.voiceLanguage))
    }

    var outputText by remember { mutableStateOf("") }
    var latencyMs by remember { mutableLongStateOf(0L) }
    var tierLabel by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    var isTranslating by remember { mutableStateOf(false) }
    var direction by remember { mutableStateOf(TranslationDirection.AUTO) }

    val startVoiceNow: () -> Unit = {
        if (!TinyAsrModelManager.isReady(context, speakLang)) {
            Toast.makeText(
                context,
                "Download the ${speakLang.label} TinyASR model in Settings → Voice Dictation.",
                Toast.LENGTH_SHORT
            ).show()
            onOpenVoiceDictation()
        } else {
            voiceEngine.startListening(
                language = speakLang,
                scope = scope,
                onLiveTranscript = { live -> onInputTextChange(live) },
                onFinalTranscript = { finalText ->
                    onInputTextChange(finalText)
                    if (direction == TranslationDirection.AUTO) {
                        direction = prefs.voiceOutputTarget
                    }
                }
            )
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceNow()
        } else {
            Toast.makeText(context, "Microphone permission denied.", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(voiceEngine) {
        onDispose {
            if (voiceEngine.isActive) {
                voiceEngine.cancelListening()
            }
        }
    }

    val phraseCount = remember(prefs.customPhrases) {
        BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES.size +
            BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES.size +
            prefs.customPhrases.size
    }

    LaunchedEffect(
        inputText,
        direction,
        prefs.isAiFallbackEnabled,
        prefs.preserveChatPersonality,
        prefs.selectedProvider,
        prefs.autoProviderFailover,
        prefs.customApiKey,
        prefs.groqApiKey,
        prefs.geminiApiKeys,
        prefs.groqApiKeys,
        prefs.customPhrases
    ) {
        val raw = inputText.trim()
        if (raw.isEmpty()) {
            outputText = ""
            latencyMs = 0L
            tierLabel = ""
            isError = false
            isTranslating = false
            return@LaunchedEffect
        }
        isTranslating = true
        delay(280)
        val activeProvider = if (!prefs.isAiFallbackEnabled) {
            null
        } else when (prefs.selectedProvider) {
            Provider.GROQ -> groqProvider
            Provider.GEMINI -> geminiProvider
        }
        val secondaryProvider = if (!prefs.isAiFallbackEnabled || !prefs.autoProviderFailover) {
            null
        } else when (prefs.secondaryProvider()) {
            Provider.GROQ -> groqProvider
            Provider.GEMINI -> geminiProvider
        }
        val engine = MultiTierConversionEngine(
            localEngine = localEngine,
            aiProvider = activeProvider,
            isNetworkOnlineProvider = { NetworkMonitor.isOnline(context) },
            apiKeysProvider = { prefs.activeKeysForSelectedProvider() },
            fallbackAiProvider = secondaryProvider,
            fallbackApiKeysProvider = if (secondaryProvider != null) {
                { prefs.activeKeysForSecondaryProvider() }
            } else {
                null
            }
        )
        val useCase = ConvertTextUseCase(conversionEngine = engine)
        val result = useCase(
            rawText = raw,
            direction = direction,
            preserveChatStyle = prefs.preserveChatPersonality,
            allowAiFallback = prefs.isAiFallbackEnabled
        )
        isTranslating = false
        when (result) {
            is ConversionResult.Success -> {
                outputText = result.outputText
                latencyMs = result.executionTimeMs
                tierLabel = when {
                    result.tierUsed.name.contains("GEMINI") -> "GEMINI"
                    result.tierUsed.name.contains("GROQ") -> "GROQ"
                    else -> "LOCAL"
                }
                isError = false
                if (result.outputText.trim() != raw) {
                    preferencesRepository.addHistoryEntry(raw, result.outputText, tierLabel)
                }
            }
            is ConversionResult.Failure -> {
                outputText = result.errorMessage.ifBlank { result.originalText }
                latencyMs = 0L
                tierLabel = "ERROR"
                isError = true
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "input_canvas") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MatrixSegmentedChoice(
                    options = listOf(
                        TranslationDirection.AUTO to "AUTO",
                        TranslationDirection.FORCE_ENGLISH_TO_MANGLISH to "EN → MG",
                        TranslationDirection.FORCE_MANGLISH_TO_ENGLISH to "MG → EN"
                    ),
                    selected = direction,
                    onSelect = { direction = it }
                )

                ReticleViewport(
                    modifier = Modifier.defaultMinSize(minHeight = 140.dp),
                    captionLines = listOf(
                        when (val vs = voiceState) {
                            is VoiceDictationState.Loading -> "LOADING ${vs.language.code.uppercase()} MODEL..."
                            is VoiceDictationState.Listening -> "LISTENING (${vs.language.code.uppercase()})..."
                            is VoiceDictationState.Finalizing -> "FINISHING DICTATION..."
                            is VoiceDictationState.Error -> "MIC ERR: ${vs.message.uppercase().take(26)}"
                            VoiceDictationState.Idle -> when {
                                isTranslating -> "TRANSLATING..."
                                tierLabel.isNotEmpty() -> "${latencyMs} MS · $tierLabel"
                                else -> "MANGLISH <> ENGLISH"
                            }
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)) {
                            if (inputText.isEmpty()) {
                                Text(
                                    text = "Type or paste English or Manglish...",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    color = p.inkMuted
                                )
                            }
                            BasicTextField(
                                value = inputText,
                                onValueChange = onInputTextChange,
                                textStyle = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                    color = p.ink
                                ),
                                cursorBrush = SolidColor(p.ink),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = p.border)

                        Text(
                            text = when {
                                isTranslating && outputText.isEmpty() -> "Translating..."
                                outputText.isEmpty() -> "Translation appears here automatically."
                                else -> outputText
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            fontWeight = if (outputText.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isError -> p.err
                                outputText.isEmpty() -> p.inkMuted
                                isTranslating -> p.inkMuted
                                else -> p.ink
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MatrixActionButton(
                        label = "COPY",
                        primary = true,
                        enabled = outputText.isNotBlank() && !isError,
                        onClick = {
                            ClipboardHelper.copyToClipboard(context, outputText, "Manglish")
                            scope.launch {
                                preferencesRepository.addHistoryEntry(inputText, outputText, tierLabel)
                            }
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    MatrixActionButton(
                        label = "PASTE",
                        primary = false,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            val cleaned = ChatTextCleaner.cleanWhatsAppCopiedText(clip)
                            if (cleaned.isNotBlank()) onInputTextChange(cleaned)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    MatrixActionButton(
                        label = "CLEAR",
                        primary = false,
                        enabled = inputText.isNotEmpty(),
                        onClick = { onInputTextChange("") },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isListening = voiceState is VoiceDictationState.Listening ||
                        voiceState is VoiceDictationState.Loading
                    MatrixActionButton(
                        label = if (isListening) "STOP ●" else "MIC (${speakLang.code.uppercase()})",
                        primary = isListening,
                        danger = isListening,
                        onClick = {
                            if (isListening) {
                                voiceEngine.stopListening()
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) startVoiceNow()
                                else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier.weight(1.1f)
                    )
                    MatrixActionButton(
                        label = if (speakLang == VoiceLanguage.MALAYALAM) "ML ⇄" else "EN ⇄",
                        primary = false,
                        enabled = !isListening,
                        onClick = {
                            speakLang = if (speakLang == VoiceLanguage.MALAYALAM) {
                                VoiceLanguage.ENGLISH
                            } else {
                                VoiceLanguage.MALAYALAM
                            }
                        },
                        modifier = Modifier.weight(0.65f)
                    )
                    MatrixActionButton(
                        label = "SWAP ⇅",
                        primary = false,
                        enabled = outputText.isNotBlank() && !isError && !isListening,
                        onClick = {
                            val nextInput = outputText
                            direction = when (direction) {
                                TranslationDirection.FORCE_ENGLISH_TO_MANGLISH -> TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
                                TranslationDirection.FORCE_MANGLISH_TO_ENGLISH -> TranslationDirection.FORCE_ENGLISH_TO_MANGLISH
                                TranslationDirection.AUTO -> TranslationDirection.AUTO
                            }
                            onInputTextChange(nextInput)
                        },
                        modifier = Modifier.weight(0.85f)
                    )
                    MatrixActionButton(
                        label = "SHARE",
                        primary = false,
                        enabled = outputText.isNotBlank() && !isError,
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, outputText)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share translation"))
                        },
                        modifier = Modifier.weight(0.8f)
                    )
                }
            }
        }

        item(key = "phrasebook_link") {
            Column {
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderRow(
                    label = "PHRASEBOOK",
                    value = "$phraseCount PHRASES",
                    showChevron = true,
                    subtitle = "Browse and search offline Manglish expressions",
                    onClick = onOpenPhrasebook
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
            }
        }

        item(key = "recent_label") {
            MatrixSectionLabel(
                text = "RECENT",
                trailing = if (prefs.recentHistory.isNotEmpty()) "CLEAR" else null,
                onTrailingClick = { scope.launch { preferencesRepository.clearHistory() } }
            )
        }

        if (prefs.recentHistory.isEmpty()) {
            item(key = "recent_empty") {
                Text(
                    text = "Translations you copy or replace in chat appear here.",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    color = p.inkMuted,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        } else {
            items(
                items = prefs.recentHistory,
                key = { "hist_${it.timestampMs}_${it.source.hashCode()}" }
            ) { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable {
                            ClipboardHelper.copyToClipboard(context, entry.target, "Manglish")
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        }
                        .padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = entry.source,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = p.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entry.target,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = p.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    HorizontalDivider(thickness = 1.dp, color = p.border)
                }
            }
        }
    }
}

@Composable
fun PhrasebookScreen(
    prefs: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    onBack: () -> Unit,
    onSelectPhrase: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val p = TuiTheme.palette
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(false) }
    var newSource by remember { mutableStateOf("") }
    var newTarget by remember { mutableStateOf("") }

    val customEntries = remember(prefs.customPhrases) {
        prefs.customPhrases.entries.map { it.key to it.value }
    }

    val allBuiltInPhrases = remember {
        val enToMg = BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES.entries
            .map { it.key to it.value }
        val mgToEn = BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES.entries
            .map { it.key to it.value }
        (enToMg + mgToEn).distinctBy { it.first.lowercase() }
    }

    val filteredCustom = remember(query, customEntries) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) customEntries
        else customEntries.filter {
            it.first.contains(q, ignoreCase = true) || it.second.contains(q, ignoreCase = true)
        }
    }

    val filteredBuiltIn = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) allBuiltInPhrases
        else allBuiltInPhrases.filter {
            it.first.contains(q, ignoreCase = true) || it.second.contains(q, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MatrixSubScreenHeader(
            title = "PHRASEBOOK",
            trailing = "${filteredCustom.size + filteredBuiltIn.size}",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, p.borderStrong, RoundedCornerShape(2.dp))
                    .background(p.surface, RoundedCornerShape(2.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search offline phrases...",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = p.inkMuted
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = p.ink
                    ),
                    cursorBrush = SolidColor(p.ink),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (showAddForm) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, p.borderStrong, RoundedCornerShape(2.dp))
                        .background(p.surface, RoundedCornerShape(2.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, p.border, RoundedCornerShape(2.dp))
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        if (newSource.isEmpty()) {
                            Text("Phrase / slang (e.g. pwoli saadhanam)", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = p.inkMuted)
                        }
                        BasicTextField(
                            value = newSource,
                            onValueChange = { newSource = it },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, color = p.ink),
                            cursorBrush = SolidColor(p.ink),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, p.border, RoundedCornerShape(2.dp))
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        if (newTarget.isEmpty()) {
                            Text("Meaning / translation (e.g. awesome stuff)", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = p.inkMuted)
                        }
                        BasicTextField(
                            value = newTarget,
                            onValueChange = { newTarget = it },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, color = p.ink),
                            cursorBrush = SolidColor(p.ink),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MatrixActionButton(
                            label = "SAVE PHRASE",
                            primary = true,
                            enabled = newSource.isNotBlank() && newTarget.isNotBlank(),
                            onClick = {
                                val s = newSource.trim()
                                val t = newTarget.trim()
                                scope.launch {
                                    preferencesRepository.addCustomPhrase(s, t)
                                }
                                newSource = ""
                                newTarget = ""
                                showAddForm = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        MatrixActionButton(
                            label = "CANCEL",
                            primary = false,
                            onClick = { showAddForm = false },
                            modifier = Modifier.weight(0.6f)
                        )
                    }
                }
            } else {
                MatrixActionButton(
                    label = "+ ADD CUSTOM PHRASE",
                    primary = false,
                    onClick = { showAddForm = true },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)
        ) {
            if (filteredCustom.isNotEmpty()) {
                item(key = "custom_header") {
                    MatrixSectionLabel(text = "CUSTOM PHRASES", trailing = "${filteredCustom.size}")
                }
                items(
                    items = filteredCustom,
                    key = { "custom_${it.first}" }
                ) { (source, target) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clickable { onSelectPhrase(source) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(source, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = p.inkMuted)
                            Text(target, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.ink)
                        }
                        Text(
                            text = "DELETE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.5.sp,
                            color = p.err,
                            modifier = Modifier
                                .clickable {
                                    scope.launch { preferencesRepository.removeCustomPhrase(source) }
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.border)
                }
                item(key = "builtin_header") {
                    Spacer(modifier = Modifier.height(12.dp))
                    MatrixSectionLabel(text = "BUILT-IN", trailing = "${filteredBuiltIn.size}")
                }
            }

            items(
                items = filteredBuiltIn,
                key = { "pb_${it.first}" }
            ) { (source, target) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clickable { onSelectPhrase(source) }
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = source,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = p.inkMuted
                    )
                    Text(
                        text = target,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = p.ink
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = p.border)
            }
        }
    }
}
