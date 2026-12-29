package com.manglish.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manglish.app.R
import com.manglish.app.ai.gemini.GeminiConversionProvider
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.detector.BidirectionalLanguageDetector
import com.manglish.app.domain.detector.LanguageMode
import com.manglish.app.domain.engine.MultiTierConversionEngine
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.domain.usecase.ConvertTextUseCase
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.bubble.FloatingBubbleService
import com.manglish.app.system.clipboard.ClipboardHelper
import com.manglish.app.system.network.NetworkMonitor
import com.manglish.app.ui.theme.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    preferencesRepository: UserPreferencesRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val localEngine = remember { BidirectionalLocalEngine() }
    val aiProvider = remember { GeminiConversionProvider() }

    var inputText by remember { mutableStateOf("How are you doing bro? Where are you going?") }
    var outputText by remember { mutableStateOf("") }
    var latencyMs by remember { mutableLongStateOf(0L) }
    var tierName by remember { mutableStateOf("LOCAL_DETERMINISTIC") }
    var selectedDirection by remember { mutableStateOf(TranslationDirection.AUTO) }

    var isAiEnabled by remember { mutableStateOf(true) }
    var preservePersonality by remember { mutableStateOf(true) }
    var customApiKey by remember { mutableStateOf("") }
    var isApiKeyVisible by remember { mutableStateOf(false) }
    var isBubbleRunning by remember { mutableStateOf(false) }
    var autoHideOnHomeScreen by remember { mutableStateOf(true) }
    var bubbleSizeDp by remember { mutableIntStateOf(40) }
    var bubbleOpacity by remember { mutableFloatStateOf(0.85f) }
    var apiKeyTestStatus by remember { mutableStateOf<String?>(null) }
    var isTestingApiKey by remember { mutableStateOf(false) }

    // Load initial preferences
    LaunchedEffect(Unit) {
        preferencesRepository.userPreferencesFlow.collect { prefs ->
            isAiEnabled = prefs.isAiFallbackEnabled
            preservePersonality = prefs.preserveChatPersonality
            customApiKey = prefs.customApiKey
            autoHideOnHomeScreen = prefs.autoHideOnHomeScreen
            bubbleSizeDp = prefs.bubbleSizeDp
            bubbleOpacity = prefs.bubbleOpacity
        }
    }

    fun hasOverlayPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    fun hasAccessibilityPermission(): Boolean {
        return BubbleAccessibilityService.isAccessibilityPermissionGranted(context)
    }

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(android.content.Context.APP_OPS_SERVICE) as? android.app.AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                context.packageName
            )
        }
        return mode == android.app.AppOpsManager.MODE_ALLOWED
    }

    fun startBubbleService() {
        if (hasOverlayPermission()) {
            val intent = Intent(context, FloatingBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            isBubbleRunning = true
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                context.startActivity(intent)
            }
        }
    }

    fun stopBubbleService() {
        val intent = Intent(context, FloatingBubbleService::class.java)
        context.stopService(intent)
        isBubbleRunning = false
    }

    fun runTranslation(text: String, direction: TranslationDirection) {
        coroutineScope.launch {
            val engine = MultiTierConversionEngine(
                localEngine = localEngine,
                aiProvider = aiProvider,
                isNetworkOnlineProvider = { NetworkMonitor.isOnline(context) },
                apiKeyProvider = { customApiKey }
            )
            val useCase = ConvertTextUseCase(conversionEngine = engine)

            val result = useCase(
                rawText = text,
                direction = direction,
                preserveChatStyle = preservePersonality,
                allowAiFallback = isAiEnabled
            )

            when (result) {
                is ConversionResult.Success -> {
                    outputText = result.outputText
                    latencyMs = result.executionTimeMs
                    tierName = result.tierUsed.name
                }
                is ConversionResult.Failure -> {
                    outputText = result.originalText
                    tierName = "FAILED: ${result.errorMessage}"
                }
            }
        }
    }

    // Debounced translation on typing
    LaunchedEffect(inputText, selectedDirection, isAiEnabled, preservePersonality, customApiKey) {
        kotlinx.coroutines.delay(400) // 400ms debounce
        runTranslation(inputText, selectedDirection)
    }

    Scaffold(
        containerColor = DarkCanvasBackground,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.manglish_logo),
                            contentDescription = "Bubble Logo",
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = "Bubble",
                            fontWeight = FontWeight.Bold,
                            color = TealPrimaryLight,
                            fontSize = 22.sp
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(DarkBorder)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "English ⟷ Manglish",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkCardSurface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Floating Bubble Control Card (Grammarly-Style)
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, TealAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "🟢 Floating Quick Bubble",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TealPrimaryLight
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Shows a floating smart bubble over WhatsApp/Instagram for 1-tap in-place translation and quick controls.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                lineHeight = 18.sp
                            )
                        }
                        Switch(
                            checked = isBubbleRunning,
                            onCheckedChange = { enable ->
                                if (enable) startBubbleService() else stopBubbleService()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = TealAccent
                            )
                        )
                    }

                    if (!hasOverlayPermission()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { startBubbleService() },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = DeepTeal)
                        ) {
                            Text("Grant 'Display over other apps' Permission", fontSize = 13.sp)
                        }
                    }

                    if (!hasAccessibilityPermission()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B)),
                            border = androidx.compose.foundation.BorderStroke(1.dp, TealAccent.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "⚡ Enable Smart Typing Helper (Accessibility)",
                                    color = TealPrimaryLight,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Text(
                            text = "Required to auto-detect text typed in WhatsApp/Instagram and show the 1-tap translation pill.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                        )
                    } else {
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF0F2922))
                                .border(1.dp, TealAccent.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "✨ Smart Chat Helper is ACTIVE:\n• 1-Tap Auto-Edit: Tap bubble while typing to convert text directly in chat\n• Screen Translate: Translate entire conversation screens with on-screen badges\n• Chat Reader: View & batch translate all visible messages\n• Copy Sniffer: Instant floating chip when copying WhatsApp messages",
                                fontSize = 12.sp,
                                color = TealAccent,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = DarkBorder, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(14.dp))

                    // Bubble Size Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bubble Size",
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "${bubbleSizeDp} dp",
                            fontWeight = FontWeight.Bold,
                            color = TealAccent,
                            fontSize = 13.sp
                        )
                    }
                    Slider(
                        value = bubbleSizeDp.toFloat(),
                        onValueChange = { newSize ->
                            bubbleSizeDp = newSize.toInt()
                            coroutineScope.launch { preferencesRepository.setBubbleSizeDp(newSize.toInt()) }
                        },
                        valueRange = 28f..72f,
                        steps = 10,
                        colors = SliderDefaults.colors(
                            thumbColor = TealAccent,
                            activeTrackColor = TealAccent,
                            inactiveTrackColor = DarkBorder
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Bubble Transparency / Opacity Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bubble Transparency",
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "${(bubbleOpacity * 100).toInt()}% Opacity",
                            fontWeight = FontWeight.Bold,
                            color = TealAccent,
                            fontSize = 13.sp
                        )
                    }
                    Slider(
                        value = bubbleOpacity,
                        onValueChange = { newOpacity ->
                            bubbleOpacity = newOpacity
                            coroutineScope.launch { preferencesRepository.setBubbleOpacity(newOpacity) }
                        },
                        valueRange = 0.20f..1.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = TealAccent,
                            activeTrackColor = TealAccent,
                            inactiveTrackColor = DarkBorder
                        )
                    )
                }
            }

            // Interactive Translation Sandbox Card
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, DarkBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Translation Sandbox & Direction Bar",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // 3-way Direction Toggle Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(DarkInputBackground)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DirectionOptionButton(
                            text = "Auto-Detect",
                            isSelected = selectedDirection == TranslationDirection.AUTO,
                            modifier = Modifier.weight(1f),
                            onClick = { selectedDirection = TranslationDirection.AUTO }
                        )
                        DirectionOptionButton(
                            text = "EN ➔ MG",
                            isSelected = selectedDirection == TranslationDirection.FORCE_ENGLISH_TO_MANGLISH,
                            modifier = Modifier.weight(1f),
                            onClick = { selectedDirection = TranslationDirection.FORCE_ENGLISH_TO_MANGLISH }
                        )
                        DirectionOptionButton(
                            text = "MG ➔ EN",
                            isSelected = selectedDirection == TranslationDirection.FORCE_MANGLISH_TO_ENGLISH,
                            modifier = Modifier.weight(1f),
                            onClick = { selectedDirection = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Input Field
                    Text(
                        text = "INPUT TEXT",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = DarkInputBackground,
                            unfocusedContainerColor = DarkInputBackground,
                            focusedBorderColor = TealAccent,
                            unfocusedBorderColor = DarkBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Output Field
                    Text(
                        text = "TRANSLATED OUTPUT",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DarkInputBackground)
                            .border(1.dp, DarkBorder, RoundedCornerShape(12.dp))
                            .padding(14.dp)
                    ) {
                        Text(
                            text = outputText.ifEmpty { "Translation will appear here..." },
                            style = MaterialTheme.typography.bodyLarge,
                            fontSize = 17.sp,
                            color = if (outputText.isEmpty()) TextMuted else TextPrimary,
                            lineHeight = 24.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Latency & Tier Stats Badges
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(GreenSuccessContainer)
                                .border(1.dp, GreenSuccess.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "⚡ Latency: ${latencyMs} ms",
                                style = MaterialTheme.typography.labelMedium,
                                color = GreenSuccess,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(DarkBorder)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Tier: $tierName",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Quick-Tap Suggestion Chips
                    Text(
                        text = "QUICK SAMPLES",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SuggestionChip(
                            onClick = { inputText = "How are you doing bro?" },
                            label = { Text("How are you?", fontSize = 12.sp, color = TextPrimary) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkBorder)
                        )
                        SuggestionChip(
                            onClick = { inputText = "Where are you going?" },
                            label = { Text("Where going?", fontSize = 12.sp, color = TextPrimary) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkBorder)
                        )
                        SuggestionChip(
                            onClick = { inputText = "Enthokkeyund vishesham machane? 🔥" },
                            label = { Text("Enthokkeyund?", fontSize = 12.sp, color = TextPrimary) },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = DarkBorder)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { ClipboardHelper.copyToClipboard(context, outputText) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = DeepTeal,
                                contentColor = TextPrimary
                            )
                        ) {
                            Text("Copy Output", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                inputText = ""
                                outputText = ""
                                latencyMs = 0L
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                            border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            // Preferences & AI Configuration Card
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, DarkBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Preferences & AI Configuration",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Preserve Chat Personality", fontWeight = FontWeight.Medium, color = TextPrimary)
                            Text("Keeps emojis, slang, and repetitions", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                        Switch(
                            checked = preservePersonality,
                            onCheckedChange = { checked ->
                                coroutineScope.launch { preferencesRepository.setPreserveChatPersonality(checked) }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = TealAccent
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Gemini AI Translation", fontWeight = FontWeight.Medium, color = TextPrimary)
                            Text("Translates nuanced/complex sentences", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                        Switch(
                            checked = isAiEnabled,
                            onCheckedChange = { checked ->
                                coroutineScope.launch { preferencesRepository.setAiFallbackEnabled(checked) }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = TealAccent
                            )
                        )
                    }

                    if (isAiEnabled) {
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedTextField(
                            value = customApiKey,
                            onValueChange = { key ->
                                customApiKey = key
                                apiKeyTestStatus = null
                                coroutineScope.launch { preferencesRepository.setCustomApiKey(key) }
                            },
                            label = { Text("Gemini API Key") },
                            placeholder = { Text("Paste your AIzaSy... key here") },
                            modifier = Modifier.fillMaxWidth(),
                            visualTransformation = if (isApiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { isApiKeyVisible = !isApiKeyVisible }) {
                                    Text(if (isApiKeyVisible) "Hide" else "Show", fontSize = 12.sp, color = TealAccent)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkInputBackground,
                                unfocusedContainerColor = DarkInputBackground,
                                focusedBorderColor = TealAccent,
                                unfocusedBorderColor = DarkBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            )
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = {
                                    if (customApiKey.isBlank()) {
                                        apiKeyTestStatus = "❌ Please enter an API key first"
                                        return@Button
                                    }
                                    isTestingApiKey = true
                                    apiKeyTestStatus = null
                                    coroutineScope.launch {
                                        preferencesRepository.setCustomApiKey(customApiKey)
                                        val testRes = aiProvider.testApiKey(customApiKey)
                                        isTestingApiKey = false
                                        apiKeyTestStatus = if (testRes.isSuccess) {
                                            "✅ Verified: ${testRes.getOrNull()}"
                                        } else {
                                            "❌ Error: ${testRes.exceptionOrNull()?.message}"
                                        }
                                    }
                                },
                                enabled = !isTestingApiKey,
                                colors = ButtonDefaults.buttonColors(containerColor = TealAccent),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                if (isTestingApiKey) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = TextPrimary,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Verifying...", fontSize = 12.sp)
                                } else {
                                    Text("Test & Save Key", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }

                            apiKeyTestStatus?.let { status ->
                                Text(
                                    text = status,
                                    fontSize = 12.sp,
                                    color = if (status.startsWith("✅")) TealAccent else Color(0xFFEF4444),
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }

                        Text(
                            text = "🔒 Your API key is stored securely in local DataStore only. Never shared.",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextMuted,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Auto-hide Bubble on Home Screen Setting
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Hide on Home Screen", fontWeight = FontWeight.Medium, color = TextPrimary)
                            Text(
                                "Shows bubble only inside messaging apps (WhatsApp, Instagram, etc.)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = autoHideOnHomeScreen,
                            onCheckedChange = { checked ->
                                autoHideOnHomeScreen = checked
                                coroutineScope.launch { preferencesRepository.setAutoHideOnHomeScreen(checked) }
                                if (checked && !hasUsageStatsPermission()) {
                                    val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    context.startActivity(intent)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = TealAccent
                            )
                        )
                    }

                    if (autoHideOnHomeScreen && !hasUsageStatsPermission()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "⚠️ Usage Access needed to detect active chat apps",
                                    fontSize = 12.sp,
                                    color = Color(0xFFFBBF24),
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                }) {
                                    Text("Grant", fontSize = 12.sp, color = TealAccent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DirectionOptionButton(
    text: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) DeepTeal else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) TextPrimary else TextSecondary
        )
    }
}
