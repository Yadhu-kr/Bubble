package com.manglish.app.ui.screens

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.manglish.app.BuildConfig
import com.manglish.app.R
import com.manglish.app.ai.gemini.GeminiConversionProvider
import com.manglish.app.ai.groq.GroqConversionProvider
import com.manglish.app.data.cache.TranslationCacheStore
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.bubble.FloatingBubbleService
import com.manglish.app.system.qs.BubbleTileService
import com.manglish.app.ui.components.StatusDot
import com.manglish.app.ui.components.matrixGridBackground
import com.manglish.app.ui.theme.TuiTheme

private enum class RootTab(val label: String) {
    HOME("Home"),
    TRANSLATE("Translate"),
    APPS("Apps"),
    SETTINGS("Settings")
}

private enum class SubRoute {
    NONE,
    PHRASEBOOK,
    BUBBLE_LAYOUT,
    AI_ENGINE,
    VOICE_DICTATION,
    DIAGNOSTICS
}

private data class PermissionSnapshot(
    val hasOverlay: Boolean = false,
    val isA11yEnabled: Boolean = false,
    val isA11yLive: Boolean = false
)

private fun readPermissionSnapshot(context: Context): PermissionSnapshot {
    val overlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        Settings.canDrawOverlays(context)
    } else {
        true
    }
    val a11yEnabled = BubbleAccessibilityService.isAccessibilityPermissionGranted(context)
    val a11yLive = BubbleAccessibilityService.isRunning
    return PermissionSnapshot(
        hasOverlay = overlay,
        isA11yEnabled = a11yEnabled,
        isA11yLive = a11yLive
    )
}

@Composable
fun MainScreen(
    preferencesRepository: UserPreferencesRepository,
    prefs: UserPreferences = UserPreferences(),
    openVoiceSetupTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val p = TuiTheme.palette

    var currentTab by remember { mutableStateOf(RootTab.HOME) }
    var subRoute by remember { mutableStateOf(SubRoute.NONE) }
    var workbenchInput by remember { mutableStateOf("") }
    var perms by remember { mutableStateOf(readPermissionSnapshot(context)) }

    LaunchedEffect(openVoiceSetupTrigger) {
        if (openVoiceSetupTrigger > 0) {
            currentTab = RootTab.SETTINGS
            subRoute = SubRoute.VOICE_DICTATION
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = readPermissionSnapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isServiceRunning by FloatingBubbleService.isRunning.collectAsState()
    val chatCtx by BubbleAccessibilityService.chatContextFlow.collectAsState()
    val diagLogs by BubbleAccessibilityService.diagnosticLogsFlow.collectAsState()

    val localEngine = remember(prefs.customPhrases) {
        BidirectionalLocalEngine(customPhrasesProvider = { prefs.customPhrases })
    }
    val geminiProvider = remember { GeminiConversionProvider() }
    val groqProvider = remember { GroqConversionProvider() }
    val cacheStore = remember(context) { TranslationCacheStore.shared(context) }
    var cacheEntryCount by remember { mutableStateOf(cacheStore.size()) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = readPermissionSnapshot(context)
                cacheEntryCount = cacheStore.size()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val a11yLiveNow = perms.isA11yLive || BubbleAccessibilityService.isRunning

    fun openOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
            )
        }
    }

    fun openA11ySettings() {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun requestAddQuickSettingsTile() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val statusBarManager = context.getSystemService(StatusBarManager::class.java)
            if (statusBarManager == null) {
                Toast.makeText(
                    context,
                    "Pull down Quick Settings, tap Edit, and add Bubble.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            try {
                statusBarManager.requestAddTileService(
                    ComponentName(context, BubbleTileService::class.java),
                    context.getString(R.string.qs_tile_label),
                    Icon.createWithResource(context, R.drawable.ic_notification),
                    context.mainExecutor
                ) { result ->
                    when (result) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            Toast.makeText(context, "Bubble tile added to Quick Settings", Toast.LENGTH_SHORT).show()
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            Toast.makeText(context, "Bubble tile is already in Quick Settings", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    "Pull down Quick Settings, tap Edit, and add Bubble.",
                    Toast.LENGTH_LONG
                ).show()
            }
        } else {
            Toast.makeText(
                context,
                "Pull down Quick Settings, tap Edit, and drag Bubble in.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun toggleBubbleService() {
        if (isServiceRunning) {
            FloatingBubbleService.stopUserRequested(context)
        } else {
            if (!perms.hasOverlay) {
                openOverlayPermission()
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val intent = Intent(context, FloatingBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    fun previewBubbleNow() {
        if (!perms.hasOverlay) {
            openOverlayPermission()
            return
        }
        val intent = Intent(context, FloatingBubbleService::class.java).apply {
            action = FloatingBubbleService.ACTION_SHOW_PREVIEW
            putExtra(FloatingBubbleService.EXTRA_PREVIEW_DURATION_MS, 6000L)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
        Toast.makeText(context, "Showing bubble for 6 seconds", Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(p.bg)
            .matrixGridBackground(p.gridLine, cellDp = 24.dp)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        if (subRoute == SubRoute.NONE) {
            // Clean minimal top header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (currentTab == RootTab.HOME) "BUBBLE" else currentTab.label.uppercase(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    letterSpacing = 1.6.sp,
                    color = p.ink
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusDot(
                        color = when {
                            isServiceRunning && a11yLiveNow -> p.ok
                            isServiceRunning || a11yLiveNow -> p.warn
                            else -> p.inkSubtle
                        }
                    )
                    Text(
                        text = when {
                            isServiceRunning && a11yLiveNow -> "ACTIVE"
                            isServiceRunning -> "SETUP"
                            else -> "STANDBY"
                        },
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        letterSpacing = 1.0.sp,
                        color = p.inkMuted
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = p.border)
        }

        // Page Content with silky directional transition (zero visual layout change)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = subRoute to currentTab,
                transitionSpec = {
                    val (fromSub, fromTab) = initialState
                    val (toSub, toTab) = targetState
                    val forward = when {
                        fromSub == SubRoute.NONE && toSub != SubRoute.NONE -> true
                        fromSub != SubRoute.NONE && toSub == SubRoute.NONE -> false
                        else -> toTab.ordinal >= fromTab.ordinal
                    }
                    val slidePx: (Int) -> Int = { full ->
                        val dist = (full * 0.08f).toInt().coerceAtLeast(18)
                        if (forward) dist else -dist
                    }
                    (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(190, easing = FastOutSlowInEasing), slidePx))
                        .togetherWith(
                            fadeOut(tween(130, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(140, easing = FastOutSlowInEasing)) { -slidePx(it) / 2 }
                        )
                },
                label = "main_nav_transition"
            ) { (activeSub, activeTab) ->
                when (activeSub) {
                    SubRoute.PHRASEBOOK -> PhrasebookScreen(
                        prefs = prefs,
                        preferencesRepository = preferencesRepository,
                        onBack = { subRoute = SubRoute.NONE },
                        onSelectPhrase = { phrase ->
                            workbenchInput = phrase
                            subRoute = SubRoute.NONE
                            currentTab = RootTab.TRANSLATE
                        }
                    )
                    SubRoute.BUBBLE_LAYOUT -> BubbleLayoutScreen(
                        prefs = prefs,
                        preferencesRepository = preferencesRepository,
                        onPreviewBubble = ::previewBubbleNow,
                        onBack = { subRoute = SubRoute.NONE }
                    )
                    SubRoute.AI_ENGINE -> AiEngineScreen(
                        prefs = prefs,
                        preferencesRepository = preferencesRepository,
                        geminiProvider = geminiProvider,
                        groqProvider = groqProvider,
                        onBack = { subRoute = SubRoute.NONE }
                    )
                    SubRoute.VOICE_DICTATION -> VoiceDictationScreen(
                        context = context,
                        prefs = prefs,
                        preferencesRepository = preferencesRepository,
                        onBack = { subRoute = SubRoute.NONE }
                    )
                    SubRoute.DIAGNOSTICS -> DiagnosticsScreen(
                        context = context,
                        prefs = prefs,
                        geminiProvider = geminiProvider,
                        cacheStore = cacheStore,
                        diagLogs = diagLogs,
                        onClearDiagnostics = { BubbleAccessibilityService.clearDiagnostics() },
                        onBack = { subRoute = SubRoute.NONE }
                    )
                    SubRoute.NONE -> when (activeTab) {
                        RootTab.HOME -> HomeScreen(
                            prefs = prefs,
                            hasOverlay = perms.hasOverlay,
                            isA11yEnabled = perms.isA11yEnabled,
                            isA11yLive = a11yLiveNow,
                            isServiceRunning = isServiceRunning,
                            chatCtx = chatCtx,
                            onToggleService = ::toggleBubbleService,
                            onOpenOverlaySettings = ::openOverlayPermission,
                            onOpenA11ySettings = ::openA11ySettings,
                            onOpenAiEngine = {
                                currentTab = RootTab.SETTINGS
                                subRoute = SubRoute.AI_ENGINE
                            },
                            onOpenApps = { currentTab = RootTab.APPS }
                        )
                        RootTab.TRANSLATE -> TranslateScreen(
                            context = context,
                            prefs = prefs,
                            preferencesRepository = preferencesRepository,
                            localEngine = localEngine,
                            geminiProvider = geminiProvider,
                            groqProvider = groqProvider,
                            inputText = workbenchInput,
                            onInputTextChange = { workbenchInput = it },
                            onOpenPhrasebook = { subRoute = SubRoute.PHRASEBOOK },
                            onOpenVoiceDictation = {
                                currentTab = RootTab.SETTINGS
                                subRoute = SubRoute.VOICE_DICTATION
                            }
                        )
                        RootTab.APPS -> AppsScreen(
                            prefs = prefs,
                            preferencesRepository = preferencesRepository
                        )
                        RootTab.SETTINGS -> SettingsScreen(
                            prefs = prefs,
                            preferencesRepository = preferencesRepository,
                            hasOverlay = perms.hasOverlay,
                            isA11yEnabled = perms.isA11yEnabled,
                            isA11yLive = a11yLiveNow,
                            diagLogCount = diagLogs.size,
                            cacheEntryCount = cacheEntryCount,
                            appVersion = BuildConfig.VERSION_NAME,
                            onClearCache = {
                                cacheStore.clear()
                                cacheEntryCount = 0
                                Toast.makeText(context, "Translation cache cleared", Toast.LENGTH_SHORT).show()
                            },
                            onOpenBubbleLayout = { subRoute = SubRoute.BUBBLE_LAYOUT },
                            onOpenAiEngine = { subRoute = SubRoute.AI_ENGINE },
                            onOpenVoiceDictation = { subRoute = SubRoute.VOICE_DICTATION },
                            onOpenDiagnostics = { subRoute = SubRoute.DIAGNOSTICS },
                            onOpenOverlaySettings = ::openOverlayPermission,
                            onOpenA11ySettings = ::openA11ySettings,
                            onAddQuickSettingsTile = ::requestAddQuickSettingsTile
                        )
                    }
                }
            }
        }

        // Clean 4-item bottom navigation bar (hidden on pushed sub-screens)
        if (subRoute == SubRoute.NONE) {
            HorizontalDivider(thickness = 1.dp, color = p.border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.surface)
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RootTab.entries.forEach { tab ->
                    val selected = currentTab == tab
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { currentTab = tab },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(2.dp)
                                .fillMaxWidth(0.45f)
                                .background(if (selected) p.ink else p.surface)
                        )
                        Box(modifier = Modifier.height(6.dp))
                        Text(
                            text = tab.label,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 11.5.sp,
                            color = if (selected) p.ink else p.inkMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
