package com.manglish.app.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manglish.app.ai.gemini.GeminiConversionProvider
import com.manglish.app.ai.groq.GroqConversionProvider
import com.manglish.app.data.cache.TranslationCacheStore
import com.manglish.app.data.preferences.BubbleDockEdge
import com.manglish.app.data.preferences.Provider
import com.manglish.app.data.preferences.TuiThemeMode
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.engine.ApiKeyPool
import com.manglish.app.system.clipboard.ClipboardHelper
import com.manglish.app.system.voice.TinyAsrModelManager
import com.manglish.app.ui.components.DottedLeaderRow
import com.manglish.app.ui.components.DottedLeaderToggleRow
import com.manglish.app.ui.components.MatrixActionButton
import com.manglish.app.ui.components.MatrixSectionLabel
import com.manglish.app.ui.components.MatrixSegmentedChoice
import com.manglish.app.ui.components.MatrixSubScreenHeader
import com.manglish.app.ui.components.SegmentedSliderControl
import com.manglish.app.ui.theme.TuiTheme
import kotlinx.coroutines.launch

private enum class EngineChoice {
    GEMINI,
    GROQ,
    OFFLINE
}

@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    hasOverlay: Boolean,
    isA11yEnabled: Boolean,
    isA11yLive: Boolean,
    diagLogCount: Int,
    cacheEntryCount: Int,
    appVersion: String,
    onClearCache: () -> Unit,
    onOpenBubbleLayout: () -> Unit,
    onOpenAiEngine: () -> Unit,
    onOpenVoiceDictation: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenA11ySettings: () -> Unit,
    onAddQuickSettingsTile: () -> Unit
) {
    val p = TuiTheme.palette
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val readyVoiceLangs = remember(prefs.voiceLanguage) { TinyAsrModelManager.readyLanguages(context) }
    val voiceSummary = when {
        readyVoiceLangs.size == 2 -> "READY · ML+EN"
        readyVoiceLangs.size == 1 -> "READY · ${readyVoiceLangs.first().code.uppercase()}"
        else -> "DOWNLOAD"
    }

    val engineSummary = when {
        !prefs.isAiFallbackEnabled -> "OFFLINE"
        prefs.selectedProvider == Provider.GROQ -> {
            val count = prefs.activeGroqKeys().size
            if (count > 1) "GROQ · $count KEYS" else "GROQ"
        }
        else -> {
            val count = prefs.activeGeminiKeys().size
            if (count > 1) "GEMINI · $count KEYS" else "GEMINI"
        }
    }
    val layoutSummary = "${prefs.bubbleDockEdge.name} ${(prefs.bubbleYPercent * 100).toInt()}%"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "sec_bubble") {
            Column {
                MatrixSectionLabel(text = "BUBBLE")
                DottedLeaderRow(
                    label = "LAYOUT & POSITION",
                    value = layoutSummary,
                    showChevron = true,
                    onClick = onOpenBubbleLayout
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderToggleRow(
                    label = "ONE-TAP AUTO-EDIT",
                    subtitle = "Tap bubble while typing to replace in chat",
                    checked = prefs.oneTapAutoEdit,
                    onCheckedChange = { scope.launch { preferencesRepository.setOneTapAutoEdit(it) } }
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderToggleRow(
                    label = "FLOATING MIC BUTTON",
                    subtitle = "Attach quick dictation button below the bubble",
                    checked = prefs.floatingMicButtonEnabled,
                    onCheckedChange = { scope.launch { preferencesRepository.setFloatingMicButtonEnabled(it) } }
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderToggleRow(
                    label = "TYPING PREVIEW",
                    subtitle = "Inline translation suggestion while typing",
                    checked = prefs.smartTypingPillEnabled,
                    onCheckedChange = { scope.launch { preferencesRepository.setSmartTypingPillEnabled(it) } }
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderToggleRow(
                    label = "CLIPBOARD DETECT",
                    subtitle = "Show quick translation when copying messages",
                    checked = prefs.clipboardSnifferEnabled,
                    onCheckedChange = { scope.launch { preferencesRepository.setClipboardSnifferEnabled(it) } }
                )
            }
        }

        item(key = "sec_translation") {
            Column {
                MatrixSectionLabel(text = "TRANSLATION")
                DottedLeaderRow(
                    label = "AI ENGINE",
                    value = engineSummary,
                    showChevron = true,
                    onClick = onOpenAiEngine
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderRow(
                    label = "VOICE DICTATION",
                    value = voiceSummary,
                    valueColor = if (readyVoiceLangs.isNotEmpty()) p.ok else p.inkMuted,
                    showChevron = true,
                    onClick = onOpenVoiceDictation
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderToggleRow(
                    label = "PRESERVE CHAT TONE",
                    subtitle = "Keep slang, emojis, and casual phrasing",
                    checked = prefs.preserveChatPersonality,
                    onCheckedChange = { scope.launch { preferencesRepository.setPreserveChatPersonality(it) } }
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderRow(
                    label = "TRANSLATION CACHE",
                    value = "$cacheEntryCount CACHED · CLEAR",
                    valueColor = if (cacheEntryCount > 0) p.ink else p.inkMuted,
                    onClick = if (cacheEntryCount > 0) onClearCache else null
                )
            }
        }

        item(key = "sec_appearance") {
            Column {
                MatrixSectionLabel(text = "APPEARANCE")
                val isDark = prefs.tuiTheme == TuiThemeMode.OBSIDIAN_AMBER
                DottedLeaderRow(
                    label = "THEME",
                    value = if (isDark) "DARK" else "PAPER",
                    onClick = {
                        val next = if (isDark) TuiThemeMode.PAPER_INK else TuiThemeMode.OBSIDIAN_AMBER
                        scope.launch { preferencesRepository.setTuiTheme(next) }
                    }
                )
            }
        }

        item(key = "sec_system") {
            Column {
                MatrixSectionLabel(text = "SYSTEM")
                DottedLeaderRow(
                    label = "OVERLAY PERMISSION",
                    value = if (hasOverlay) "GRANTED" else "ENABLE",
                    valueColor = if (hasOverlay) p.ok else p.err,
                    showChevron = !hasOverlay,
                    onClick = onOpenOverlaySettings
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderRow(
                    label = "ACCESSIBILITY",
                    value = when {
                        isA11yLive -> "LIVE"
                        isA11yEnabled -> "RE-ENABLE"
                        else -> "OPEN"
                    },
                    valueColor = when {
                        isA11yLive -> p.ok
                        isA11yEnabled -> p.warn
                        else -> p.err
                    },
                    showChevron = true,
                    onClick = onOpenA11ySettings
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderRow(
                    label = "DIAGNOSTICS",
                    value = "$diagLogCount EVENTS",
                    showChevron = true,
                    onClick = onOpenDiagnostics
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderRow(
                    label = "QUICK SETTINGS TILE",
                    value = "ADD TILE",
                    showChevron = true,
                    onClick = onAddQuickSettingsTile
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderToggleRow(
                    label = "START ON BOOT",
                    subtitle = "Restart Bubble after phone reboot if it was active",
                    checked = prefs.autoStartOnBoot,
                    onCheckedChange = { scope.launch { preferencesRepository.setAutoStartOnBoot(it) } }
                )
                HorizontalDivider(thickness = 1.dp, color = p.border)
                DottedLeaderRow(
                    label = "VERSION",
                    value = appVersion,
                    valueColor = p.inkMuted
                )
            }
        }
    }
}

@Composable
fun BubbleLayoutScreen(
    prefs: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    onPreviewBubble: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val p = TuiTheme.palette
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val readyVoiceLangs = remember(prefs.voiceLanguage) { TinyAsrModelManager.readyLanguages(context) }
    val voiceSummary = when {
        readyVoiceLangs.size == 2 -> "READY · ML+EN"
        readyVoiceLangs.size == 1 -> "READY · ${readyVoiceLangs.first().code.uppercase()}"
        else -> "DOWNLOAD"
    }

    var localEdge by remember(prefs.bubbleDockEdge) { mutableStateOf(prefs.bubbleDockEdge) }
    var localY by remember(prefs.bubbleYPercent) { mutableFloatStateOf(prefs.bubbleYPercent) }
    var localX by remember(prefs.bubbleXPercent) { mutableFloatStateOf(prefs.bubbleXPercent) }
    var localSize by remember(prefs.bubbleSizeDp) { mutableIntStateOf(prefs.bubbleSizeDp) }
    var localOpacity by remember(prefs.bubbleOpacity) { mutableFloatStateOf(prefs.bubbleOpacity) }

    Column(modifier = Modifier.fillMaxSize()) {
        MatrixSubScreenHeader(title = "BUBBLE LAYOUT", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "dock") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MatrixSectionLabel(text = "DOCK EDGE")
                    MatrixSegmentedChoice(
                        options = listOf(
                            BubbleDockEdge.LEFT to "LEFT",
                            BubbleDockEdge.RIGHT to "RIGHT",
                            BubbleDockEdge.FREE to "FREE"
                        ),
                        selected = localEdge,
                        onSelect = { edge ->
                            localEdge = edge
                            val x = when (edge) {
                                BubbleDockEdge.LEFT -> 0f
                                BubbleDockEdge.RIGHT -> 1f
                                BubbleDockEdge.FREE -> localX
                            }
                            localX = x
                            scope.launch { preferencesRepository.setBubblePosition(edge, localY, x) }
                        }
                    )
                }
            }

            item(key = "sliders") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MatrixSectionLabel(text = "POSITION & SIZE")
                    SegmentedSliderControl(
                        label = "VERTICAL POSITION",
                        value = localY,
                        valueRange = 0.10f..0.85f,
                        valueLabel = "${(localY * 100).toInt()}%",
                        onValueChange = { localY = it },
                        onValueChangeFinished = {
                            scope.launch { preferencesRepository.setBubblePosition(localEdge, localY, localX) }
                        }
                    )
                    if (localEdge == BubbleDockEdge.FREE) {
                        SegmentedSliderControl(
                            label = "HORIZONTAL POSITION",
                            value = localX,
                            valueRange = 0f..1f,
                            valueLabel = "${(localX * 100).toInt()}%",
                            onValueChange = { localX = it },
                            onValueChangeFinished = {
                                scope.launch { preferencesRepository.setBubblePosition(localEdge, localY, localX) }
                            }
                        )
                    }
                    SegmentedSliderControl(
                        label = "HANDLE SIZE",
                        value = localSize.toFloat(),
                        valueRange = 32f..64f,
                        valueLabel = "${localSize} DP",
                        onValueChange = { localSize = it.toInt() },
                        onValueChangeFinished = {
                            scope.launch { preferencesRepository.setBubbleSizeDp(localSize) }
                        }
                    )
                    SegmentedSliderControl(
                        label = "OPACITY",
                        value = localOpacity,
                        valueRange = 0.20f..1.0f,
                        valueLabel = "${(localOpacity * 100).toInt()}%",
                        onValueChange = { localOpacity = it },
                        onValueChangeFinished = {
                            scope.launch { preferencesRepository.setBubbleOpacity(localOpacity) }
                        }
                    )
                }
            }

            item(key = "snap") {
                Column {
                    DottedLeaderToggleRow(
                        label = "SNAP TO EDGE",
                        subtitle = "Align to nearest screen edge after dragging",
                        checked = prefs.snapToEdge,
                        onCheckedChange = { scope.launch { preferencesRepository.setSnapToEdge(it) } }
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MatrixActionButton(
                            label = "PREVIEW LIVE",
                            primary = true,
                            onClick = onPreviewBubble,
                            modifier = Modifier.weight(1.2f)
                        )
                        MatrixActionButton(
                            label = "RESET",
                            primary = false,
                            onClick = {
                                localEdge = BubbleDockEdge.RIGHT
                                localY = 0.45f
                                localX = 1f
                                localSize = 44
                                localOpacity = 0.90f
                                scope.launch {
                                    preferencesRepository.setBubblePosition(BubbleDockEdge.RIGHT, 0.45f, 1f)
                                    preferencesRepository.setBubbleSizeDp(44)
                                    preferencesRepository.setBubbleOpacity(0.90f)
                                }
                            },
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Drag the bubble inside any chat to move it.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = p.inkMuted
                    )
                }
            }
        }
    }
}

@Composable
fun AiEngineScreen(
    prefs: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    geminiProvider: GeminiConversionProvider,
    groqProvider: GroqConversionProvider,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val p = TuiTheme.palette
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val readyVoiceLangs = remember(prefs.voiceLanguage) { TinyAsrModelManager.readyLanguages(context) }
    val voiceSummary = when {
        readyVoiceLangs.size == 2 -> "READY · ML+EN"
        readyVoiceLangs.size == 1 -> "READY · ${readyVoiceLangs.first().code.uppercase()}"
        else -> "DOWNLOAD"
    }

    val selectedChoice = when {
        !prefs.isAiFallbackEnabled -> EngineChoice.OFFLINE
        prefs.selectedProvider == Provider.GROQ -> EngineChoice.GROQ
        else -> EngineChoice.GEMINI
    }

    var geminiDrafts by remember(prefs.geminiApiKeys, prefs.customApiKey) {
        val loaded = prefs.activeGeminiKeys()
        mutableStateOf(if (loaded.isEmpty()) listOf("") else loaded)
    }
    var groqDrafts by remember(prefs.groqApiKeys, prefs.groqApiKey) {
        val loaded = prefs.activeGroqKeys()
        mutableStateOf(if (loaded.isEmpty()) listOf("") else loaded)
    }
    var geminiKeyStatuses by remember { mutableStateOf<Map<Int, Boolean>>(emptyMap()) }
    var groqKeyStatuses by remember { mutableStateOf<Map<Int, Boolean>>(emptyMap()) }
    var showKey by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        MatrixSubScreenHeader(title = "AI ENGINE", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "provider_choice") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MatrixSectionLabel(text = "PROVIDER")
                    MatrixSegmentedChoice(
                        options = listOf(
                            EngineChoice.GEMINI to "GEMINI",
                            EngineChoice.GROQ to "GROQ",
                            EngineChoice.OFFLINE to "OFFLINE"
                        ),
                        selected = selectedChoice,
                        onSelect = { choice ->
                            testStatus = null
                            scope.launch {
                                when (choice) {
                                    EngineChoice.GEMINI -> {
                                        preferencesRepository.setSelectedProvider(Provider.GEMINI)
                                        preferencesRepository.setAiFallbackEnabled(true)
                                    }
                                    EngineChoice.GROQ -> {
                                        preferencesRepository.setSelectedProvider(Provider.GROQ)
                                        preferencesRepository.setAiFallbackEnabled(true)
                                    }
                                    EngineChoice.OFFLINE -> {
                                        preferencesRepository.setAiFallbackEnabled(false)
                                    }
                                }
                            }
                        }
                    )
                    if (selectedChoice != EngineChoice.OFFLINE) {
                        DottedLeaderToggleRow(
                            label = "AUTO PROVIDER FAILOVER",
                            subtitle = "Fall back between Gemini & Groq when keys fail",
                            checked = prefs.autoProviderFailover,
                            onCheckedChange = { scope.launch { preferencesRepository.setAutoProviderFailover(it) } }
                        )
                    }
                }
            }

            if (selectedChoice != EngineChoice.OFFLINE) {
                item(key = "api_key") {
                    val isGroq = selectedChoice == EngineChoice.GROQ
                    val activeDrafts = if (isGroq) groqDrafts else geminiDrafts
                    val activeStatuses = if (isGroq) groqKeyStatuses else geminiKeyStatuses
                    val savedCount = activeDrafts.count { it.isNotBlank() }

                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MatrixSectionLabel(
                                text = if (isGroq) "GROQ API KEYS ($savedCount)" else "GEMINI API KEYS ($savedCount)"
                            )
                            Text(
                                text = if (showKey) "HIDE ALL" else "SHOW ALL",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp,
                                color = p.inkMuted,
                                modifier = Modifier
                                    .clickable { showKey = !showKey }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }

                        activeDrafts.forEachIndexed { index, keyValue ->
                            val keyOk = activeStatuses[index]
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (index == 0) "KEY #1 · PRIMARY" else "KEY #${index + 1}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = p.inkMuted
                                        )
                                        if (keyOk != null) {
                                            Text(
                                                text = if (keyOk) "OK" else "ERR",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (keyOk) p.ok else p.err
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (activeDrafts.size > 1) "REMOVE" else "CLEAR",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activeDrafts.size > 1) p.err else p.inkMuted,
                                        modifier = Modifier
                                            .clickable(enabled = !isTesting) {
                                                testStatus = null
                                                val updated = activeDrafts.toMutableList().apply {
                                                    if (size > 1) removeAt(index) else this[0] = ""
                                                }
                                                if (isGroq) {
                                                    groqDrafts = updated
                                                    groqKeyStatuses = emptyMap()
                                                } else {
                                                    geminiDrafts = updated
                                                    geminiKeyStatuses = emptyMap()
                                                }
                                            }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 50.dp)
                                        .border(1.dp, p.borderStrong, RoundedCornerShape(2.dp))
                                        .background(p.surface, RoundedCornerShape(2.dp))
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (keyValue.isEmpty()) {
                                            Text(
                                                text = if (isGroq) "gsk_..." else "AIza...",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 13.sp,
                                                color = p.inkMuted
                                            )
                                        }
                                        BasicTextField(
                                            value = keyValue,
                                            onValueChange = { newVal ->
                                                testStatus = null
                                                val updated = activeDrafts.toMutableList().apply {
                                                    this[index] = newVal
                                                }
                                                if (isGroq) {
                                                    groqDrafts = updated
                                                    groqKeyStatuses = groqKeyStatuses - index
                                                } else {
                                                    geminiDrafts = updated
                                                    geminiKeyStatuses = geminiKeyStatuses - index
                                                }
                                            },
                                            singleLine = true,
                                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                            textStyle = TextStyle(
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 13.sp,
                                                color = p.ink
                                            ),
                                            cursorBrush = SolidColor(p.ink),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        MatrixActionButton(
                            label = "+ ADD ANOTHER API KEY",
                            primary = false,
                            enabled = !isTesting,
                            onClick = {
                                testStatus = null
                                if (isGroq) {
                                    groqDrafts = groqDrafts + ""
                                } else {
                                    geminiDrafts = geminiDrafts + ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MatrixActionButton(
                                label = if (isTesting) "TESTING..." else "TEST & SAVE",
                                primary = true,
                                enabled = !isTesting,
                                onClick = {
                                    val cleaned = activeDrafts.map { it.trim() }.filter { it.isNotBlank() }.distinct()
                                    scope.launch {
                                        if (isGroq) {
                                            preferencesRepository.setGroqApiKeys(cleaned)
                                            groqDrafts = if (cleaned.isEmpty()) listOf("") else cleaned
                                        } else {
                                            preferencesRepository.setGeminiApiKeys(cleaned)
                                            geminiDrafts = if (cleaned.isEmpty()) listOf("") else cleaned
                                        }

                                        if (cleaned.isEmpty()) {
                                            testOk = false
                                            testStatus = "Enter at least one API key first."
                                            return@launch
                                        }
                                        isTesting = true
                                        testStatus = null
                                        val statuses = mutableMapOf<Int, Boolean>()
                                        var okCount = 0
                                        var lastMsg: String? = null
                                        for (i in cleaned.indices) {
                                            val result = if (isGroq) {
                                                groqProvider.testApiKey(cleaned[i])
                                            } else {
                                                geminiProvider.testApiKey(cleaned[i])
                                            }
                                            if (result.isSuccess) {
                                                okCount++
                                                statuses[i] = true
                                                lastMsg = result.getOrNull()
                                            } else {
                                                statuses[i] = false
                                                if (lastMsg == null) {
                                                    lastMsg = result.exceptionOrNull()?.message ?: "connection failed"
                                                }
                                            }
                                        }
                                        if (isGroq) groqKeyStatuses = statuses else geminiKeyStatuses = statuses
                                        isTesting = false
                                        if (okCount == cleaned.size) {
                                            testOk = true
                                            testStatus = "$okCount/${cleaned.size} keys connected${if (!lastMsg.isNullOrBlank()) " ($lastMsg)" else ""}"
                                        } else if (okCount > 0) {
                                            testOk = true
                                            testStatus = "$okCount/${cleaned.size} keys connected · check ERR slots"
                                        } else {
                                            testOk = false
                                            testStatus = "Error: ${lastMsg ?: "connection failed"}"
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (isTesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = p.ink
                                )
                            }
                        }

                        testStatus?.let { status ->
                            Text(
                                text = status,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = if (testOk) p.ok else p.err
                            )
                        }

                        Text(
                            text = "Add multiple keys for automatic failover when a key hits its limit. If a request times out, Bubble retries another key at random. Keys stay strictly on this device.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = p.inkMuted
                        )
                    }
                }
            } else {
                item(key = "offline_note") {
                    Text(
                        text = "Offline mode uses only the built-in Manglish phrasebook. Fast and private, with no network calls.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = p.inkMuted
                    )
                }
            }
        }
    }
}

@Composable
fun DiagnosticsScreen(
    context: Context,
    prefs: UserPreferences,
    geminiProvider: GeminiConversionProvider,
    cacheStore: TranslationCacheStore,
    diagLogs: List<String>,
    onClearDiagnostics: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val p = TuiTheme.palette
    val activeKeys = prefs.activeKeysForSelectedProvider()
    val poolHealth = ApiKeyPool.shared.getHealthSummary(activeKeys)

    Column(modifier = Modifier.fillMaxSize()) {
        MatrixSubScreenHeader(
            title = "DIAGNOSTICS",
            trailing = "${diagLogs.size}",
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, p.border, RoundedCornerShape(2.dp))
                    .background(p.surface, RoundedCornerShape(2.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                DottedLeaderRow(label = "PROVIDER", value = prefs.selectedProvider.name)
                if (prefs.selectedProvider == Provider.GEMINI) {
                    DottedLeaderRow(label = "MODEL", value = geminiProvider.activeModelName())
                }
                DottedLeaderRow(
                    label = "KEY POOL",
                    value = "${poolHealth.healthy}/${poolHealth.total} OK" +
                        if (poolHealth.coolingDown > 0) " · ${poolHealth.coolingDown} WAIT" else ""
                )
                DottedLeaderRow(
                    label = "CACHE",
                    value = "${cacheStore.size()} · ${cacheStore.hitCount()} HITS"
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .border(1.dp, p.border, RoundedCornerShape(2.dp))
                    .background(p.surface, RoundedCornerShape(2.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (diagLogs.isEmpty()) {
                    item {
                        Text(
                            text = "No events recorded yet.\nEnable Accessibility and open WhatsApp or Instagram.",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = p.inkMuted
                        )
                    }
                } else {
                    items(diagLogs.size) { index ->
                        Text(
                            text = diagLogs[index],
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = p.ok
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MatrixActionButton(
                    label = "COPY LOG",
                    primary = true,
                    enabled = diagLogs.isNotEmpty(),
                    onClick = {
                        ClipboardHelper.copyToClipboard(context, diagLogs.joinToString("\n"), "Manglish")
                        Toast.makeText(context, "Copied log", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1.2f)
                )
                MatrixActionButton(
                    label = "CLEAR",
                    primary = false,
                    enabled = diagLogs.isNotEmpty(),
                    onClick = onClearDiagnostics,
                    modifier = Modifier.weight(0.8f)
                )
            }
        }
    }
}
