package com.manglish.app.ui

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.manglish.app.data.preferences.TuiThemeMode
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.ui.screens.MainScreen
import com.manglish.app.ui.theme.ManglishTheme
import com.manglish.app.ui.theme.TuiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_VOICE_DICTATION = "com.manglish.app.EXTRA_OPEN_VOICE_DICTATION"
    }

    private var openVoiceSetupTrigger by mutableStateOf(0)

    private val preferencesRepository by lazy {
        UserPreferencesRepository(applicationContext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_VOICE_DICTATION, false)) {
            openVoiceSetupTrigger++
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_OPEN_VOICE_DICTATION, false) == true) {
            openVoiceSetupTrigger++
        }

        val cachedTheme = preferencesRepository.getCachedThemeSync()
        applyWindowChrome(cachedTheme)

        var initialLoadedPrefs by mutableStateOf<UserPreferences?>(null)
        var lastChromeTheme = cachedTheme
        var preDrawReleased = false

        val contentView = findViewById<View>(android.R.id.content)
        val startedAt = SystemClock.uptimeMillis()
        val maxHoldMs = 350L

        val preDrawListener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = initialLoadedPrefs != null || (SystemClock.uptimeMillis() - startedAt) >= maxHoldMs
                if (ready) {
                    preDrawReleased = true
                    if (contentView.viewTreeObserver.isAlive) {
                        contentView.viewTreeObserver.removeOnPreDrawListener(this)
                    }
                    return true
                }
                return false
            }
        }
        contentView.viewTreeObserver.addOnPreDrawListener(preDrawListener)

        // Safety fallback so pre-draw never stalls if DataStore is slow
        contentView.postDelayed({
            if (!preDrawReleased) {
                preDrawReleased = true
                if (contentView.viewTreeObserver.isAlive) {
                    contentView.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
                }
                contentView.invalidate()
            }
        }, maxHoldMs + 20L)

        lifecycleScope.launch {
            val loaded = try {
                preferencesRepository.userPreferencesFlow.first()
            } catch (e: Exception) {
                Log.w("MainActivity", "Preferences hydrate fallback: ${e.message}")
                UserPreferences(tuiTheme = cachedTheme)
            }
            if (loaded.tuiTheme != lastChromeTheme) {
                lastChromeTheme = loaded.tuiTheme
                applyWindowChrome(loaded.tuiTheme)
            }
            initialLoadedPrefs = loaded
        }

        try {
            setContent {
                val hydrated = initialLoadedPrefs
                val prefs by preferencesRepository.userPreferencesFlow.collectAsState(
                    initial = hydrated ?: UserPreferences(tuiTheme = cachedTheme)
                )
                val activeTheme = if (hydrated == null) cachedTheme else prefs.tuiTheme

                LaunchedEffect(activeTheme) {
                    if (activeTheme != lastChromeTheme) {
                        lastChromeTheme = activeTheme
                        applyWindowChrome(activeTheme)
                    }
                }

                var showLaunchReveal by remember { mutableStateOf(true) }

                ManglishTheme(themeMode = activeTheme) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        MainScreen(
                            preferencesRepository = preferencesRepository,
                            prefs = prefs,
                            openVoiceSetupTrigger = openVoiceSetupTrigger
                        )
                        if (showLaunchReveal) {
                            BubbleLaunchOverlay(
                                isDark = activeTheme != TuiThemeMode.PAPER_INK,
                                onFinished = { showLaunchReveal = false }
                            )
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e("MainActivity", "Fatal error initializing MainScreen: ${t.message}", t)
        }
    }

    private fun applyWindowChrome(theme: TuiThemeMode) {
        try {
            val isPaper = theme == TuiThemeMode.PAPER_INK
            val bgColor = android.graphics.Color.parseColor(if (isPaper) "#F2EDE6" else "#140E0E")
            window.setBackgroundDrawable(ColorDrawable(bgColor))
            val style = if (isPaper) {
                SystemBarStyle.light(bgColor, bgColor)
            } else {
                SystemBarStyle.dark(bgColor)
            }
            enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        } catch (e: Exception) {
            Log.w("MainActivity", "applyWindowChrome fallback: ${e.message}")
        }
    }
}

private val LaunchEaseOutExpo = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

@Composable
private fun BubbleLaunchOverlay(isDark: Boolean, onFinished: () -> Unit) {
    val p = TuiTheme.palette
    val lensColor = if (isDark) Color(0xFF2B1E1A) else Color(0xFF3B2D26)
    val amberColor = if (isDark) Color(0xFFD9A760) else Color(0xFFC7893B)

    val logoScale = remember { Animatable(0.68f) }
    val spreadProgress = remember { Animatable(1f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            logoScale.animateTo(
                targetValue = 1.04f,
                animationSpec = tween(durationMillis = 230, easing = LaunchEaseOutExpo)
            )
            logoScale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 90, easing = LaunchEaseOutExpo)
            )
        }
        launch {
            spreadProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 320, easing = LaunchEaseOutExpo)
            )
        }
        delay(390L)
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 190, easing = LaunchEaseOutExpo)
        )
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(p.bg),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(108.dp)
                .graphicsLayer {
                    scaleX = logoScale.value
                    scaleY = logoScale.value
                    compositingStrategy = CompositingStrategy.Offscreen
                }
        ) {
            val scale = size.minDimension / 108f
            val spreadPx = spreadProgress.value * 12.dp.toPx() * 0.55f

            val primaryPath = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = 26f * scale - spreadPx,
                        top = 31f * scale - spreadPx * 0.4f,
                        right = 62f * scale - spreadPx,
                        bottom = 67f * scale - spreadPx * 0.4f,
                        topLeftCornerRadius = CornerRadius(18f * scale),
                        topRightCornerRadius = CornerRadius(18f * scale),
                        bottomRightCornerRadius = CornerRadius(18f * scale),
                        bottomLeftCornerRadius = CornerRadius(5f * scale)
                    )
                )
            }
            val secondaryPath = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = 46f * scale + spreadPx,
                        top = 41f * scale + spreadPx * 0.4f,
                        right = 82f * scale + spreadPx,
                        bottom = 77f * scale + spreadPx * 0.4f,
                        topLeftCornerRadius = CornerRadius(18f * scale),
                        topRightCornerRadius = CornerRadius(18f * scale),
                        bottomRightCornerRadius = CornerRadius(5f * scale),
                        bottomLeftCornerRadius = CornerRadius(18f * scale)
                    )
                )
            }
            val lensPath = Path.combine(PathOperation.Intersect, primaryPath, secondaryPath)

            drawPath(path = secondaryPath, color = amberColor)
            drawPath(path = primaryPath, color = p.ink)
            clipPath(path = lensPath) {
                drawRect(
                    color = lensColor,
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height)
                )
            }
        }
    }
}
