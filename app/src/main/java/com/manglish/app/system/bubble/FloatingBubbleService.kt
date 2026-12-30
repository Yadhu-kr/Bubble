package com.manglish.app.system.bubble

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.manglish.app.R
import com.manglish.app.ai.gemini.GeminiConversionProvider
import com.manglish.app.ai.groq.GroqConversionProvider
import com.manglish.app.ai.provider.AiConversionProvider
import com.manglish.app.data.preferences.BubbleDockEdge
import com.manglish.app.data.preferences.Provider
import com.manglish.app.data.preferences.TuiThemeMode
import com.manglish.app.data.preferences.UserPreferences
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.detector.BidirectionalLanguageDetector
import com.manglish.app.domain.detector.LanguageMode
import com.manglish.app.domain.engine.MultiTierConversionEngine
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.engine.mapper.BidirectionalDictionary
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.accessibility.ChatScreenClassifier
import com.manglish.app.system.accessibility.ChatScreenContext
import com.manglish.app.system.accessibility.ScreenChatMessage
import com.manglish.app.system.accessibility.SelectedChatMessage
import com.manglish.app.system.clipboard.ClipboardHelper
import com.manglish.app.system.network.NetworkMonitor
import com.manglish.app.system.qs.BubbleTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

class FloatingBubbleService : Service() {

    private data class OverlayPalette(
        val bg: Int,
        val sheetBg: Int,
        val handleBg: Int,
        val dot: Int,
        val surface: Int,
        val surfaceAlt: Int,
        val border: Int,
        val borderStrong: Int,
        val pill: Int,
        val ink: Int,
        val muted: Int,
        val accent: Int,
        val onAccent: Int,
        val amber: Int,
        val lens: Int,
        val ok: Int,
        val err: Int
    )

    companion object {
        const val ACTION_SHOW_PREVIEW = "com.manglish.app.ACTION_SHOW_PREVIEW"
        const val EXTRA_PREVIEW_DURATION_MS = "preview_duration_ms"
        private const val CHANNEL_ID = "manglish_bubble_channel"
        private const val NOTIF_ID = 101
        private const val LONG_PRESS_MS = 420L
        private const val MAX_CACHE_SIZE = 100
        private const val BATCH_AI_TIMEOUT_MS = 26000L

        private val EASE_OUT = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        private val EASE_OUT_EXPO = PathInterpolator(0.16f, 1f, 0.3f, 1f)
        private val EASE_IN_EXIT = PathInterpolator(0.4f, 0f, 1f, 1f)

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val ESPRESSO_MATRIX = OverlayPalette(
            bg = Color.parseColor("#140E0E"),
            sheetBg = Color.parseColor("#FA151010"),
            handleBg = Color.parseColor("#F5171111"),
            dot = Color.parseColor("#2A201F"),
            surface = Color.parseColor("#1E1717"),
            surfaceAlt = Color.parseColor("#2B2221"),
            border = Color.parseColor("#332827"),
            borderStrong = Color.parseColor("#544441"),
            pill = Color.parseColor("#574A47"),
            ink = Color.parseColor("#EFE7DC"),
            muted = Color.parseColor("#968880"),
            accent = Color.parseColor("#EFE7DC"),
            onAccent = Color.parseColor("#140E0E"),
            amber = Color.parseColor("#D9A760"),
            lens = Color.parseColor("#2B1E1A"),
            ok = Color.parseColor("#8AC492"),
            err = Color.parseColor("#D96B5E")
        )

        private val PARCHMENT_MATRIX = OverlayPalette(
            bg = Color.parseColor("#F2EDE6"),
            sheetBg = Color.parseColor("#FAF4EFE8"),
            handleBg = Color.parseColor("#F8F4EFE8"),
            dot = Color.parseColor("#DFD7CC"),
            surface = Color.parseColor("#EAE3D9"),
            surfaceAlt = Color.parseColor("#FDFBF7"),
            border = Color.parseColor("#D3C9BC"),
            borderStrong = Color.parseColor("#A09386"),
            pill = Color.parseColor("#BEB3A6"),
            ink = Color.parseColor("#1A1414"),
            muted = Color.parseColor("#71655E"),
            accent = Color.parseColor("#1A1414"),
            onAccent = Color.parseColor("#F4EFE8"),
            amber = Color.parseColor("#C7893B"),
            lens = Color.parseColor("#3B2D26"),
            ok = Color.parseColor("#2E7D44"),
            err = Color.parseColor("#B8392E")
        )

        private val WA_HEADER_REGEX = Regex(
            """^(\[\d{1,2}:\d{2}(?:\s*[apAP][mM])?,\s*\d{1,2}/\d{1,2}/\d{2,4}\]|\d{1,2}/\d{1,2}/\d{2,4},\s*\d{1,2}:\d{2}\s*-\s*)\s*[^:]+:\s*"""
        )
    }

    private lateinit var windowManager: WindowManager
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private val preferencesRepository by lazy { UserPreferencesRepository(applicationContext) }
    private val localEngine by lazy { BidirectionalLocalEngine() }
    private val geminiProvider by lazy { GeminiConversionProvider() }
    private val groqProvider by lazy { GroqConversionProvider() }

    private val cacheLock = Any()
    private val translationCache = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_CACHE_SIZE
        }
    }

    @Volatile
    private var cachedPrefs: UserPreferences = UserPreferences()
    private var lastAppliedTheme: TuiThemeMode? = null
    private var lastAppliedSizeDp: Int = -1
    private var lastAppliedOpacity: Float = -1f
    private var lastAppliedEdge: BubbleDockEdge? = null
    private var lastAppliedYPercent: Float = -1f
    private var lastAppliedXPercent: Float = -1f

    private var bubbleView: LinearLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var handleView: DotMatrixHandleView? = null
    private var pillView: LinearLayout? = null
    private var pillTextTv: TextView? = null
    private var pillSetTv: TextView? = null
    private var pillOnLeft: Boolean = true

    private var overlayHostView: FrameLayout? = null
    private var collapsingHostView: FrameLayout? = null
    private var overlaySheetView: MatrixSheetContainer? = null
    private var overlayLogoView: BubbleLogoMarkView? = null
    private var overlayPopupParams: WindowManager.LayoutParams? = null
    private var popupOpenedFromRight: Boolean = true
    private var popupHostPackage: String = ""
    private var screenOverlayView: View? = null
    private var clipboardPillView: View? = null
    private var selectedOverlayView: View? = null
    private var selectedOverlayOrigTv: TextView? = null
    private var selectedOverlayTransTv: TextView? = null
    private var selectedOverlayMetaTv: TextView? = null
    private var selectedOverlayKey: String = ""
    private var selectedOverlayIsBottom: Boolean = true
    private var selectedOverlayCopyText: String = ""

    private var currentSmartTranslatedText: String = ""
    private var isDragging = false
    private var isCollapsingPopup = false
    private var previewUntilMs: Long = 0L
    private var previewHideJob: Job? = null
    private var batchTranslationJob: Job? = null
    private var snapshotLoadJob: Job? = null
    private var selectedTranslationJob: Job? = null
    private var clipboardDismissJob: Job? = null
    private var snapAnimator: ValueAnimator? = null

    private var clipboardListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var lastHandledClipboardText: String = ""
    private var lastSelfCopiedText: String = ""

    private fun palette(): OverlayPalette = when (cachedPrefs.tuiTheme) {
        TuiThemeMode.PAPER_INK -> PARCHMENT_MATRIX
        TuiThemeMode.OBSIDIAN_AMBER -> ESPRESSO_MATRIX
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dpF(value: Float): Float = value * resources.displayMetrics.density

    private fun handleWidthPx(sizeDp: Int): Int = dp((sizeDp * 0.78f).roundToInt().coerceIn(32, 48))
    private fun handleHeightPx(sizeDp: Int): Int = dp((sizeDp * 1.04f).roundToInt().coerceIn(42, 68))

    private fun statusBarTopPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) + dp(8) else dp(32)
    }

    private fun navBarBottomPx(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val bottom = windowManager.currentWindowMetrics.windowInsets
                    .getInsets(WindowInsets.Type.navigationBars()).bottom
                if (bottom >= 0) {
                    return bottom.coerceIn(dp(4), dp(48))
                }
            } catch (_: Exception) {}
        }
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val raw = if (id > 0) resources.getDimensionPixelSize(id) else dp(16)
        return raw.coerceIn(dp(8), dp(48))
    }

    private fun overlayWindowType(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    private fun getActiveAiProvider(): AiConversionProvider? {
        if (!cachedPrefs.isAiFallbackEnabled) return null
        return when (cachedPrefs.selectedProvider) {
            Provider.GROQ -> groqProvider
            Provider.GEMINI -> geminiProvider
        }
    }

    private fun getActiveApiKeys(): List<String> {
        if (!cachedPrefs.isAiFallbackEnabled) return emptyList()
        return cachedPrefs.activeKeysForSelectedProvider()
    }

    private fun buildEngine(): MultiTierConversionEngine = MultiTierConversionEngine(
        localEngine = localEngine,
        aiProvider = getActiveAiProvider(),
        isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
        apiKeysProvider = { getActiveApiKeys() }
    )

    private fun summarizeAiError(raw: String?): String {
        val msg = raw.orEmpty()
        return when {
            msg.contains("(401)") || msg.contains("(403)") ||
                msg.contains("API_KEY_INVALID", ignoreCase = true) ||
                msg.contains("API key not valid", ignoreCase = true) -> "invalid API key"
            msg.contains("(429)") || msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                msg.contains("quota", ignoreCase = true) -> "rate limit (429)"
            msg.contains("(404)") -> "model unavailable (404)"
            msg.contains("(400)") -> "request rejected (400)"
            msg.contains("timeout", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) -> "timed out"
            else -> "AI error (tap Refresh)"
        }
    }

    private fun cacheKey(
        text: String,
        direction: TranslationDirection = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
    ): String {
        return "${cachedPrefs.selectedProvider.name}|${direction.name}|${text.trim()}"
    }

    private fun getCachedTranslation(
        text: String,
        direction: TranslationDirection = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
    ): String? {
        return synchronized(cacheLock) { translationCache[cacheKey(text, direction)] }
    }

    private fun putCachedTranslation(
        text: String,
        output: String,
        direction: TranslationDirection = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
    ) {
        val trimmedIn = text.trim()
        val trimmedOut = output.trim()
        if (trimmedOut.isBlank()) return
        // Allow caching unchanged text for MG->EN so pure-English messages aren't re-sent to AI
        if (direction != TranslationDirection.FORCE_MANGLISH_TO_ENGLISH &&
            trimmedOut.equals(trimmedIn, ignoreCase = true)
        ) return
        synchronized(cacheLock) {
            translationCache[cacheKey(trimmedIn, direction)] = trimmedOut
        }
    }

    private fun copySafely(text: String, label: String = "Manglish") {
        lastSelfCopiedText = text.trim()
        ClipboardHelper.copyToClipboard(this, text, label)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        BubbleTileService.requestListeningState(applicationContext)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundNotification()
        createBubbleView()
        observePreferences()
        observeChatContext()
        observeSmartPill()
        observeSelectedMessage()
        startClipboardObserver()
        BubbleAccessibilityService.appendDiagnostic("[svc] bubble daemon started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SHOW_PREVIEW) {
            val durationMs = intent.getLongExtra(EXTRA_PREVIEW_DURATION_MS, 5000L).coerceIn(1500L, 15000L)
            triggerPreview(durationMs)
        }
        return START_STICKY
    }

    private fun triggerPreview(durationMs: Long) {
        previewUntilMs = System.currentTimeMillis() + durationMs
        bubbleView?.let {
            it.visibility = View.VISIBLE
            handleView?.translationX = 0f
            handleView?.alpha = 1f
        }
        previewHideJob?.cancel()
        previewHideJob = serviceScope.launch {
            delay(durationMs)
            previewUntilMs = 0L
            applyBubbleVisibility(BubbleAccessibilityService.chatContextFlow.value)
        }
    }

    private fun startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Bubble Floating Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Bubble active")
            .setContentText("Ready inside supported chats")
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .build()

        startForeground(NOTIF_ID, notification)
    }

    private fun observePreferences() {
        serviceScope.launch {
            preferencesRepository.userPreferencesFlow.collect { prefs ->
                cachedPrefs = prefs
                val themeChanged = lastAppliedTheme != prefs.tuiTheme
                val sizeChanged = lastAppliedSizeDp != prefs.bubbleSizeDp
                val opacityChanged = lastAppliedOpacity != prefs.bubbleOpacity
                val posChanged = lastAppliedEdge != prefs.bubbleDockEdge ||
                    abs(lastAppliedYPercent - prefs.bubbleYPercent) > 0.002f ||
                    abs(lastAppliedXPercent - prefs.bubbleXPercent) > 0.002f

                if (themeChanged) {
                    lastAppliedTheme = prefs.tuiTheme
                    applyBubbleTheme()
                }
                if (sizeChanged || opacityChanged) {
                    lastAppliedSizeDp = prefs.bubbleSizeDp
                    lastAppliedOpacity = prefs.bubbleOpacity
                    applyBubbleSizeAndOpacity(prefs.bubbleSizeDp, prefs.bubbleOpacity)
                }
                if (posChanged && !isDragging) {
                    lastAppliedEdge = prefs.bubbleDockEdge
                    lastAppliedYPercent = prefs.bubbleYPercent
                    lastAppliedXPercent = prefs.bubbleXPercent
                    applyBubblePosition(prefs.bubbleDockEdge, prefs.bubbleYPercent, prefs.bubbleXPercent)
                }
                applyBubbleVisibility(BubbleAccessibilityService.chatContextFlow.value)
            }
        }
    }

    private fun observeChatContext() {
        serviceScope.launch {
            BubbleAccessibilityService.chatContextFlow.collect { ctx ->
                val leftHostApp = popupHostPackage.isNotBlank() &&
                    ctx.packageName.isNotBlank() &&
                    ctx.packageName != popupHostPackage
                val leftActiveChat = cachedPrefs.chatOnlyMode &&
                    ctx.packageName.isNotBlank() &&
                    !ctx.isInActiveChat

                if (leftHostApp || leftActiveChat) {
                    if (overlayHostView != null) {
                        collapsePopup(immediate = true)
                    }
                    if (screenOverlayView != null) {
                        dismissScreenTranslationOverlay()
                    }
                    dismissSelectedMessageOverlay(immediate = true)
                    dismissClipboardPreviewPill()
                }
                applyBubbleVisibility(ctx)
            }
        }
    }

    private fun applyBubbleVisibility(ctx: ChatScreenContext, animateEntrance: Boolean = false) {
        val bubble = bubbleView ?: return
        if (overlayHostView != null || collapsingHostView != null || screenOverlayView != null) {
            return
        }
        val inPreview = System.currentTimeMillis() < previewUntilMs
        val shouldShow = when {
            inPreview -> true
            !cachedPrefs.chatOnlyMode -> true
            !BubbleAccessibilityService.isRunning -> false
            ctx.isInActiveChat && cachedPrefs.enabledChatApps.contains(ctx.appKey) -> true
            else -> false
        }

        val targetVis = if (shouldShow) View.VISIBLE else View.GONE
        if (bubble.visibility != targetVis) {
            bubble.visibility = targetVis
            if (shouldShow && animateEntrance) {
                animateHandleSlideIn()
            } else if (shouldShow) {
                handleView?.animate()?.cancel()
                handleView?.translationX = 0f
                handleView?.alpha = 1f
            } else {
                hidePill()
            }
        } else if (shouldShow) {
            // Cancel any stale slide-out animation if popup collapsed before slide-out ended
            handleView?.animate()?.cancel()
            if (animateEntrance) {
                animateHandleSlideIn()
            } else {
                handleView?.translationX = 0f
                handleView?.alpha = 1f
            }
        }
    }

    private fun animateHandleSlideOut() {
        val handle = handleView ?: return
        val bubble = bubbleView ?: return
        val fromRight = cachedPrefs.bubbleDockEdge != BubbleDockEdge.LEFT
        val shift = if (fromRight) handle.width.coerceAtLeast(dp(36)).toFloat() else -handle.width.coerceAtLeast(dp(36)).toFloat()
        handle.animate().cancel()
        handle.animate()
            .translationX(shift)
            .alpha(0f)
            .setDuration(140L)
            .setInterpolator(EASE_IN_EXIT)
            .withEndAction {
                if (overlayHostView != null || collapsingHostView != null) {
                    bubble.visibility = View.GONE
                }
                handle.translationX = 0f
                handle.alpha = 1f
            }
            .start()
    }

    private fun animateHandleSlideIn() {
        val handle = handleView ?: return
        val fromRight = cachedPrefs.bubbleDockEdge != BubbleDockEdge.LEFT
        val shift = if (fromRight) handle.width.coerceAtLeast(dp(36)).toFloat() else -handle.width.coerceAtLeast(dp(36)).toFloat()
        handle.animate().cancel()
        handle.translationX = shift
        handle.alpha = 0f
        handle.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(240L)
            .setInterpolator(EASE_OUT_EXPO)
            .start()
    }

    private fun createBubbleView() {
        val p = palette()
        val wPx = handleWidthPx(cachedPrefs.bubbleSizeDp)
        val hPx = handleHeightPx(cachedPrefs.bubbleSizeDp)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = computeTargetX(cachedPrefs.bubbleDockEdge, cachedPrefs.bubbleXPercent, wPx)
            y = computeTargetY(cachedPrefs.bubbleYPercent, hPx)
        }
        bubbleParams = params

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            alpha = cachedPrefs.bubbleOpacity
            visibility = if (cachedPrefs.chatOnlyMode) View.GONE else View.VISIBLE
        }

        val handle = DotMatrixHandleView(this).apply {
            layoutParams = LinearLayout.LayoutParams(wPx, hPx)
            applyPalette(p.handleBg, p.borderStrong, p.ink, p.amber, p.lens, p.ok, p.err)
            setDockEdge(cachedPrefs.bubbleDockEdge, isDetached = false)
            isClickable = true
            isFocusable = false
        }

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rectDrawable(p.handleBg, p.borderStrong, 1f, 12f)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dp(6)
                rightMargin = dp(6)
            }
        }

        val previewTv = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(p.ink)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(185)
        }

        val setBadge = TextView(this).apply {
            text = "  SET"
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(p.amber)
        }

        pill.addView(previewTv)
        pill.addView(setBadge)

        pill.setOnClickListener {
            if (!isDragging && currentSmartTranslatedText.isNotBlank()) {
                applySmartPillText()
            }
        }

        handleView = handle
        pillView = pill
        pillTextTv = previewTv
        pillSetTv = setBadge
        bubbleView = container

        arrangePillSide(container, handle, pill, cachedPrefs.bubbleDockEdge != BubbleDockEdge.LEFT)
        attachUnifiedHandleTouch(handle)

        windowManager.addView(container, params)
    }

    private fun arrangePillSide(container: LinearLayout, handle: View, pill: View, onLeft: Boolean) {
        if (container.childCount == 2 && pillOnLeft == onLeft) return
        pillOnLeft = onLeft
        container.removeAllViews()
        if (onLeft) {
            container.addView(pill)
            container.addView(handle)
        } else {
            container.addView(handle)
            container.addView(pill)
        }
    }

    private fun attachUnifiedHandleTouch(handle: DotMatrixHandleView) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startParamX = 0
        var startParamY = 0
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            if (!isDragging) {
                longPressTriggered = true
                vibrateMs(22)
                handle.animate().scaleX(1.0f).scaleY(1.0f).setDuration(90).setInterpolator(EASE_OUT).start()
                dismissSelectedMessageOverlay(immediate = true)
                showScreenTranslationOverlay()
            }
        }

        handle.setOnTouchListener { _, event ->
            val container = bubbleView ?: return@setOnTouchListener false
            val params = bubbleParams ?: return@setOnTouchListener false

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startParamX = params.x
                    startParamY = params.y
                    isDragging = false
                    longPressTriggered = false
                    handle.animate().scaleX(0.92f).scaleY(0.92f).setDuration(85).setInterpolator(EASE_OUT).start()
                    mainHandler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        isDragging = true
                        mainHandler.removeCallbacks(longPressRunnable)
                        handle.setDetached(true)
                        handle.animate().scaleX(1.04f).scaleY(1.04f).setDuration(100).setInterpolator(EASE_OUT).start()
                    }
                    if (isDragging) {
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        val minY = statusBarTopPx()
                        val maxY = (screenH - container.height.coerceAtLeast(dp(44)) - dp(56)).coerceAtLeast(minY)
                        val maxX = (screenW - container.width.coerceAtLeast(dp(32))).coerceAtLeast(0)
                        params.x = (startParamX + dx.toInt()).coerceIn(0, maxX)
                        params.y = (startParamY + dy.toInt()).coerceIn(minY, maxY)
                        safeUpdateLayout(container, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    handle.animate().scaleX(1.0f).scaleY(1.0f).setDuration(140)
                        .setInterpolator(EASE_OUT).start()

                    if (isDragging) {
                        isDragging = false
                        val screenW = resources.displayMetrics.widthPixels.coerceAtLeast(1)
                        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)
                        val yPercent = (params.y.toFloat() / screenH).coerceIn(0.10f, 0.85f)
                        val handleW = handle.width.coerceAtLeast(handleWidthPx(cachedPrefs.bubbleSizeDp))

                        val newEdge: BubbleDockEdge
                        val xPercent: Float
                        if (cachedPrefs.snapToEdge) {
                            val onRight = (params.x + container.width / 2) >= (screenW / 2)
                            newEdge = if (onRight) BubbleDockEdge.RIGHT else BubbleDockEdge.LEFT
                            xPercent = if (onRight) 1.0f else 0.0f
                            val pill = pillView
                            if (pill != null) {
                                arrangePillSide(container, handle, pill, onLeft = onRight)
                            }
                            val targetX = if (onRight) {
                                (screenW - (if (pillView?.visibility == View.VISIBLE) container.width else handleW)).coerceAtLeast(0)
                            } else {
                                0
                            }
                            animateBubbleX(container, params, targetX) {
                                handle.setDockEdge(newEdge, isDetached = false)
                            }
                        } else {
                            newEdge = BubbleDockEdge.FREE
                            xPercent = (params.x.toFloat() / (screenW - handleW).coerceAtLeast(1)).coerceIn(0f, 1f)
                            handle.setDockEdge(BubbleDockEdge.FREE, isDetached = true)
                        }

                        lastAppliedEdge = newEdge
                        lastAppliedYPercent = yPercent
                        lastAppliedXPercent = xPercent
                        serviceScope.launch {
                            preferencesRepository.setBubblePosition(newEdge, yPercent, xPercent)
                        }
                    } else if (!longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        onShortTapBubble()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun animateBubbleX(
        container: View,
        params: WindowManager.LayoutParams,
        targetX: Int,
        onComplete: (() -> Unit)? = null
    ) {
        snapAnimator?.cancel()
        val startX = params.x
        if (startX == targetX) {
            onComplete?.invoke()
            return
        }
        snapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = 200L
            interpolator = EASE_OUT_EXPO
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                safeUpdateLayout(container, params)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onComplete?.invoke()
                }
            })
            start()
        }
    }

    private fun onShortTapBubble() {
        dismissSelectedMessageOverlay(immediate = true)
        expandMessagesPopup()
    }

    private fun applyBubbleTheme() {
        val p = palette()
        handleView?.applyPalette(p.handleBg, p.borderStrong, p.ink, p.amber, p.lens, p.ok, p.err)
        pillView?.background = rectDrawable(p.handleBg, p.borderStrong, 1f, 12f)
        pillTextTv?.setTextColor(p.ink)
        pillSetTv?.setTextColor(p.amber)
    }

    private fun applyBubbleSizeAndOpacity(sizeDp: Int, opacity: Float) {
        val container = bubbleView ?: return
        val handle = handleView ?: return
        val wPx = handleWidthPx(sizeDp.coerceIn(32, 64))
        val hPx = handleHeightPx(sizeDp.coerceIn(32, 64))
        val lp = handle.layoutParams
        if (lp.width != wPx || lp.height != hPx) {
            lp.width = wPx
            lp.height = hPx
            handle.layoutParams = lp
        }
        container.alpha = opacity.coerceIn(0.20f, 1.0f)
        bubbleParams?.let { safeUpdateLayout(container, it) }
    }

    private fun applyBubblePosition(edge: BubbleDockEdge, yPercent: Float, xPercent: Float) {
        val container = bubbleView ?: return
        val handle = handleView ?: return
        val pill = pillView ?: return
        val params = bubbleParams ?: return
        val wPx = handleWidthPx(cachedPrefs.bubbleSizeDp)
        val hPx = handleHeightPx(cachedPrefs.bubbleSizeDp)

        handle.setDockEdge(edge, isDetached = edge == BubbleDockEdge.FREE)
        arrangePillSide(container, handle, pill, onLeft = edge != BubbleDockEdge.LEFT)
        params.x = computeTargetX(edge, xPercent, wPx)
        params.y = computeTargetY(yPercent, hPx)
        safeUpdateLayout(container, params)
    }

    private fun computeTargetX(edge: BubbleDockEdge, xPercent: Float, handleWPx: Int): Int {
        val screenW = resources.displayMetrics.widthPixels
        val effectiveW = if (pillView?.visibility == View.VISIBLE) {
            bubbleView?.width?.takeIf { it > 0 } ?: handleWPx
        } else {
            handleWPx
        }
        return when (edge) {
            BubbleDockEdge.LEFT -> 0
            BubbleDockEdge.RIGHT -> (screenW - effectiveW).coerceAtLeast(0)
            BubbleDockEdge.FREE -> {
                val margin = dp(12)
                val usable = (screenW - handleWPx - margin * 2).coerceAtLeast(0)
                margin + (usable * xPercent.coerceIn(0f, 1f)).toInt()
            }
        }
    }

    private fun computeTargetY(yPercent: Float, handleHPx: Int): Int {
        val screenH = resources.displayMetrics.heightPixels
        val minY = statusBarTopPx()
        val maxY = (screenH - handleHPx - dp(56)).coerceAtLeast(minY)
        return (screenH * yPercent.coerceIn(0.10f, 0.85f)).toInt().coerceIn(minY, maxY)
    }

    private fun safeUpdateLayout(view: View, params: WindowManager.LayoutParams) {
        try {
            if (view.windowToken != null) {
                windowManager.updateViewLayout(view, params)
            }
        } catch (_: Exception) {}
    }

    private fun applySmartPillText() {
        val text = currentSmartTranslatedText
        if (text.isBlank() || ChatScreenClassifier.isPlaceholderOrHint(text)) return
        vibrateMs(20)
        val ok = BubbleAccessibilityService.instance?.replaceTargetAppText(text) ?: false
        if (ok) {
            val raw = BubbleAccessibilityService.chatContextFlow.value.inputText
            serviceScope.launch { preferencesRepository.addHistoryEntry(raw, text, "PILL") }
            hidePill()
            Toast.makeText(this, "Replaced in-place", Toast.LENGTH_SHORT).show()
        } else {
            copySafely(text, BubbleAccessibilityService.CLIPBOARD_LABEL_AUTO_EDIT)
            Toast.makeText(this, "Copied. Tap input to paste.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun observeSmartPill() {
        serviceScope.launch {
            BubbleAccessibilityService.chatContextFlow
                .map { if (it.isInActiveChat) it.inputText.trim() else "" }
                .distinctUntilChanged()
                .collectLatest { raw ->
                    if (!cachedPrefs.smartTypingPillEnabled ||
                        raw.length < 2 ||
                        ChatScreenClassifier.isPlaceholderOrHint(raw) ||
                        ChatScreenClassifier.isIgnoredMessageText(raw) ||
                        overlayHostView != null ||
                        screenOverlayView != null
                    ) {
                        hidePill()
                        return@collectLatest
                    }

                    val enToMg = TranslationDirection.FORCE_ENGLISH_TO_MANGLISH
                    getCachedTranslation(raw, enToMg)?.let { hit ->
                        if (!hit.equals(raw, ignoreCase = true)) {
                            currentSmartTranslatedText = hit
                            showPill(hit)
                        } else {
                            hidePill()
                        }
                        return@collectLatest
                    }

                    val localRes = localEngine.convert(
                        ConversionRequest(
                            rawText = raw,
                            direction = enToMg,
                            allowAiFallback = false
                        )
                    )
                    if (localRes is ConversionResult.Success &&
                        localRes.outputText.isNotBlank() &&
                        !localRes.outputText.equals(raw, ignoreCase = true)
                    ) {
                        currentSmartTranslatedText = localRes.outputText
                        showPill(localRes.outputText)
                    }

                    val activeKeys = getActiveApiKeys()
                    if (cachedPrefs.isAiFallbackEnabled && activeKeys.isNotEmpty()) {
                        delay(260)
                        val outerTimeout = if (activeKeys.size > 1) 14000L else 6000L
                        val aiRes = withTimeoutOrNull(outerTimeout) {
                            buildEngine().convert(
                                ConversionRequest(
                                    rawText = raw,
                                    direction = enToMg,
                                    preserveChatStyle = cachedPrefs.preserveChatPersonality,
                                    allowAiFallback = true,
                                    timeoutMs = 5500L
                                )
                            )
                        }
                        if (aiRes is ConversionResult.Success &&
                            aiRes.outputText.isNotBlank() &&
                            !aiRes.outputText.equals(raw, ignoreCase = true)
                        ) {
                            putCachedTranslation(raw, aiRes.outputText, enToMg)
                            currentSmartTranslatedText = aiRes.outputText
                            showPill(aiRes.outputText)
                        }
                    }
                }
        }
    }

    private fun showPill(text: String) {
        val pill = pillView ?: return
        val bubble = bubbleView ?: return
        val params = bubbleParams ?: return
        val handle = handleView ?: return
        if (bubble.visibility != View.VISIBLE) return

        pillTextTv?.text = "MG · $text"
        val onRightEdge = cachedPrefs.bubbleDockEdge != BubbleDockEdge.LEFT
        arrangePillSide(bubble, handle, pill, onLeft = onRightEdge)

        val wasHidden = pill.visibility != View.VISIBLE
        pill.animate().cancel()
        pill.visibility = View.VISIBLE

        if (wasHidden) {
            val shift = if (onRightEdge) dpF(16f) else -dpF(16f)
            pill.pivotX = if (onRightEdge) pill.width.toFloat().coerceAtLeast(dpF(60f)) else 0f
            pill.alpha = 0f
            pill.translationX = shift
            pill.scaleX = 0.90f
            pill.animate()
                .alpha(1f)
                .translationX(0f)
                .scaleX(1f)
                .setDuration(190L)
                .setInterpolator(EASE_OUT_EXPO)
                .start()
        } else {
            pill.alpha = 1f
            pill.translationX = 0f
            pill.scaleX = 1f
        }

        if (onRightEdge) {
            bubble.post {
                val screenW = resources.displayMetrics.widthPixels
                params.x = (screenW - bubble.width).coerceAtLeast(0)
                safeUpdateLayout(bubble, params)
            }
        }
        safeUpdateLayout(bubble, params)
    }

    private fun hidePill() {
        val pill = pillView ?: return
        val bubble = bubbleView ?: return
        val params = bubbleParams ?: return
        if (pill.visibility == View.GONE) return

        currentSmartTranslatedText = ""
        val onRightEdge = cachedPrefs.bubbleDockEdge != BubbleDockEdge.LEFT
        val shift = if (onRightEdge) dpF(12f) else -dpF(12f)
        pill.animate().cancel()
        pill.animate()
            .alpha(0f)
            .translationX(shift)
            .scaleX(0.92f)
            .setDuration(130L)
            .setInterpolator(EASE_IN_EXIT)
            .withEndAction {
                pill.visibility = View.GONE
                pill.alpha = 1f
                pill.translationX = 0f
                pill.scaleX = 1f
                if (cachedPrefs.bubbleDockEdge == BubbleDockEdge.RIGHT) {
                    val screenW = resources.displayMetrics.widthPixels
                    params.x = (screenW - handleWidthPx(cachedPrefs.bubbleSizeDp)).coerceAtLeast(0)
                }
                safeUpdateLayout(bubble, params)
            }
            .start()
    }

    private fun observeSelectedMessage() {
        serviceScope.launch {
            BubbleAccessibilityService.selectedMessageFlow.collect { sel ->
                if (sel == null) {
                    dismissSelectedMessageOverlay(immediate = false)
                    return@collect
                }
                val ctx = BubbleAccessibilityService.chatContextFlow.value
                if (overlayHostView != null ||
                    screenOverlayView != null ||
                    !ctx.isInActiveChat ||
                    !cachedPrefs.enabledChatApps.contains(ctx.appKey) ||
                    ChatScreenClassifier.isIgnoredMessageText(sel.text) ||
                    ChatScreenClassifier.isTrivialUniversalToken(sel.text)
                ) {
                    dismissSelectedMessageOverlay(immediate = true)
                    return@collect
                }
                showSelectedMessageOverlay(sel)
            }
        }
    }

    private fun showSelectedMessageOverlay(sel: SelectedChatMessage) {
        val screenH = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val placeAtBottom = sel.bounds.centerY() < (screenH * 0.62f)
        val dir = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH

        // Reuse view if already showing on the same edge
        if (selectedOverlayView == null || selectedOverlayIsBottom != placeAtBottom) {
            dismissSelectedMessageOverlay(immediate = true)
            selectedOverlayIsBottom = placeAtBottom
            val p = palette()

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = (if (placeAtBottom) Gravity.BOTTOM else Gravity.TOP) or Gravity.FILL_HORIZONTAL
                y = if (placeAtBottom) dp(76) else statusBarTopPx() + dp(58)
            }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rectDrawable(p.sheetBg, p.borderStrong, 1f, 16f)
                setPadding(dp(14), dp(11), dp(10), dp(11))
                elevation = dpF(12f)
                setOnClickListener {
                    val toCopy = selectedOverlayCopyText
                    if (toCopy.isNotBlank()) {
                        copySafely(toCopy, "English")
                        Toast.makeText(this@FloatingBubbleService, "Copied", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            val wrapper = FrameLayout(this).apply {
                setPadding(dp(14), 0, dp(14), 0)
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = dp(8)
                }
            }

            val origTv = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setTextColor(p.muted)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val transTv = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setLineSpacing(dpF(1.5f), 1f)
                setTextColor(p.ink)
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(3), 0, 0)
            }

            val metaTv = TextView(this).apply {
                typeface = Typeface.MONOSPACE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setTextColor(p.muted)
                setPadding(0, dp(2), 0, 0)
            }

            textCol.addView(origTv)
            textCol.addView(transTv)
            textCol.addView(metaTv)

            val closeBtn = makeQuietCloseButton(p) {
                dismissSelectedMessageOverlay(immediate = false)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
            }

            card.addView(textCol)
            card.addView(closeBtn)
            wrapper.addView(
                card,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )

            wrapper.alpha = 0f
            wrapper.translationY = if (placeAtBottom) dpF(12f) else -dpF(12f)

            selectedOverlayView = wrapper
            selectedOverlayOrigTv = origTv
            selectedOverlayTransTv = transTv
            selectedOverlayMetaTv = metaTv

            try {
                windowManager.addView(wrapper, params)
                wrapper.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .setInterpolator(EASE_OUT_EXPO)
                    .start()
            } catch (_: Exception) {
                selectedOverlayView = null
                selectedOverlayOrigTv = null
                selectedOverlayTransTv = null
                selectedOverlayMetaTv = null
                return
            }
        }

        val key = "${sel.packageName}|${sel.text}"
        if (selectedOverlayKey == key) return
        selectedOverlayKey = key

        val p = palette()
        val tag = if (sel.isOutgoing) "You" else "Them"
        selectedOverlayOrigTv?.text = "$tag · ${sel.text}"
        selectedOverlayCopyText = ""

        val cached = getCachedTranslation(sel.text, dir)
        if (cached != null) {
            selectedTranslationJob?.cancel()
            val same = cached.equals(sel.text.trim(), ignoreCase = true)
            selectedOverlayTransTv?.text = cached
            selectedOverlayTransTv?.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            selectedOverlayTransTv?.setTextColor(p.ink)
            selectedOverlayMetaTv?.text = if (same) "Already in English" else "Tap to copy"
            selectedOverlayCopyText = cached
            return
        }

        val activeKeys = getActiveApiKeys()
        if (!cachedPrefs.isAiFallbackEnabled || activeKeys.isEmpty() || !NetworkMonitor.isOnline(applicationContext)) {
            val local = translateLocallyInstant(sel.text, dir)
            selectedOverlayTransTv?.text = local
            selectedOverlayTransTv?.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            selectedOverlayTransTv?.setTextColor(p.ink)
            selectedOverlayMetaTv?.text = when {
                !cachedPrefs.isAiFallbackEnabled -> "AI disabled · offline"
                activeKeys.isEmpty() -> "Add AI key in Settings"
                else -> "Offline"
            }
            selectedOverlayCopyText = local
            return
        }

        selectedOverlayTransTv?.text = "Translating..."
        selectedOverlayTransTv?.setTypeface(Typeface.MONOSPACE, Typeface.ITALIC)
        selectedOverlayTransTv?.setTextColor(p.muted)
        selectedOverlayMetaTv?.text = ""

        selectedTranslationJob?.cancel()
        selectedTranslationJob = serviceScope.launch {
            val outerTimeout = if (activeKeys.size > 1) 14500L else 7500L
            val res = withTimeoutOrNull(outerTimeout) {
                buildEngine().convert(
                    ConversionRequest(
                        rawText = sel.text,
                        direction = dir,
                        preserveChatStyle = cachedPrefs.preserveChatPersonality,
                        allowAiFallback = true,
                        timeoutMs = 7000L
                    )
                )
            }
            if (selectedOverlayView == null || selectedOverlayKey != key) return@launch
            when (res) {
                is ConversionResult.Success -> {
                    val out = res.outputText.trim()
                    putCachedTranslation(sel.text, out, dir)
                    val same = out.equals(sel.text.trim(), ignoreCase = true)
                    selectedOverlayTransTv?.text = out
                    selectedOverlayTransTv?.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                    selectedOverlayTransTv?.setTextColor(p.ink)
                    selectedOverlayMetaTv?.text = if (same) "Already in English" else "${res.executionTimeMs} ms · tap to copy"
                    selectedOverlayCopyText = out
                }
                is ConversionResult.Failure -> {
                    val shortErr = summarizeAiError(res.errorMessage)
                    selectedOverlayTransTv?.text = "AI failed ($shortErr)"
                    selectedOverlayTransTv?.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
                    selectedOverlayTransTv?.setTextColor(p.err)
                    selectedOverlayMetaTv?.text = ""
                }
                null -> {
                    selectedOverlayTransTv?.text = "Translation timed out"
                    selectedOverlayTransTv?.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
                    selectedOverlayTransTv?.setTextColor(p.err)
                    selectedOverlayMetaTv?.text = ""
                }
            }
        }
    }

    private fun dismissSelectedMessageOverlay(immediate: Boolean = false) {
        selectedTranslationJob?.cancel()
        selectedTranslationJob = null
        selectedOverlayKey = ""
        selectedOverlayCopyText = ""
        val view = selectedOverlayView ?: return
        selectedOverlayView = null
        selectedOverlayOrigTv = null
        selectedOverlayTransTv = null
        selectedOverlayMetaTv = null

        if (immediate) {
            view.animate().cancel()
            try { windowManager.removeView(view) } catch (_: Exception) {}
        } else {
            val shift = if (selectedOverlayIsBottom) dpF(10f) else -dpF(10f)
            view.animate().cancel()
            view.animate()
                .alpha(0f)
                .translationY(shift)
                .setDuration(140L)
                .setInterpolator(EASE_IN_EXIT)
                .withEndAction {
                    try { windowManager.removeView(view) } catch (_: Exception) {}
                }
                .start()
        }
    }

    private fun startClipboardObserver() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
            try {
                if (!cachedPrefs.clipboardSnifferEnabled) return@OnPrimaryClipChangedListener
                val ctx = BubbleAccessibilityService.chatContextFlow.value
                if (cachedPrefs.chatOnlyMode && !ctx.isInActiveChat) return@OnPrimaryClipChangedListener

                val clip = clipboard.primaryClip ?: return@OnPrimaryClipChangedListener
                if (clip.itemCount == 0) return@OnPrimaryClipChangedListener

                val label = clip.description?.label?.toString() ?: ""
                if (label == BubbleAccessibilityService.CLIPBOARD_LABEL_AUTO_EDIT || label == "Manglish") {
                    return@OnPrimaryClipChangedListener
                }

                val rawClip = clip.getItemAt(0)?.text?.toString()?.trim().orEmpty()
                if (rawClip.length < 2 || rawClip == lastHandledClipboardText || rawClip == lastSelfCopiedText) {
                    return@OnPrimaryClipChangedListener
                }

                val cleaned = cleanWhatsAppCopiedText(rawClip)
                if (cleaned.isBlank() ||
                    ChatScreenClassifier.isPlaceholderOrHint(cleaned) ||
                    ChatScreenClassifier.isIgnoredMessageText(cleaned)
                ) {
                    return@OnPrimaryClipChangedListener
                }
                lastHandledClipboardText = rawClip

                val clipDir = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
                val outerTimeout = if (getActiveApiKeys().size > 1) 13000L else 6000L
                serviceScope.launch {
                    val result = withTimeoutOrNull(outerTimeout) {
                        buildEngine().convert(
                            ConversionRequest(
                                rawText = cleaned,
                                direction = clipDir,
                                preserveChatStyle = cachedPrefs.preserveChatPersonality,
                                allowAiFallback = cachedPrefs.isAiFallbackEnabled,
                                timeoutMs = 5500L
                            )
                        )
                    }
                    if (result is ConversionResult.Success &&
                        result.outputText.isNotBlank() &&
                        !result.outputText.equals(cleaned, ignoreCase = true)
                    ) {
                        putCachedTranslation(cleaned, result.outputText, clipDir)
                        showClipboardPreviewPill(result.outputText)
                    }
                }
            } catch (_: Exception) {}
        }
        clipboard.addPrimaryClipChangedListener(clipboardListener)
    }

    private fun cleanWhatsAppCopiedText(input: String): String {
        return input.lines()
            .map { it.replace(WA_HEADER_REGEX, "").trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }

    private fun showClipboardPreviewPill(translatedText: String) {
        dismissClipboardPreviewPill()
        val p = palette()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBarTopPx() + dp(12)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rectDrawable(p.bg, p.borderStrong, 1f, 14f)
            setPadding(dp(14), dp(9), dp(10), dp(9))
            alpha = 0f
            translationY = -dpF(12f)
        }

        val msgTv = TextView(this).apply {
            text = translatedText
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(p.ink)
            maxLines = 2
            maxWidth = dp(220)
            ellipsize = TextUtils.TruncateAt.END
        }

        val copyBtn = makeSheetButton("Copy", p, primary = true) {
            copySafely(translatedText, "Manglish")
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            dismissClipboardPreviewPill()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) }
        }

        val closeBtn = makeQuietCloseButton(p) {
            dismissClipboardPreviewPill()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { leftMargin = dp(6) }
        }

        row.addView(msgTv)
        row.addView(copyBtn)
        row.addView(closeBtn)

        clipboardPillView = row
        try {
            windowManager.addView(row, params)
            row.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .setInterpolator(EASE_OUT_EXPO)
                .start()
        } catch (_: Exception) {
            clipboardPillView = null
            return
        }

        clipboardDismissJob = serviceScope.launch {
            delay(6000)
            dismissClipboardPreviewPill()
        }
    }

    private fun dismissClipboardPreviewPill() {
        clipboardDismissJob?.cancel()
        clipboardPillView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            clipboardPillView = null
        }
    }

    private fun showScreenTranslationOverlay() {
        dismissScreenTranslationOverlay()

        serviceScope.launch {
            delay(60)
            val rawMessages = withContext(Dispatchers.Default) {
                BubbleAccessibilityService.instance?.readScreenChatMessages().orEmpty()
            }
            val messages = rawMessages.filterNot { ChatScreenClassifier.isIgnoredMessageText(it.text) }
            if (messages.isEmpty()) {
                val reason = if (!BubbleAccessibilityService.isRunning) {
                    "Accessibility is off. Open Bubble to enable it."
                } else {
                    "No translatable messages found. Open a chat thread first."
                }
                Toast.makeText(this@FloatingBubbleService, reason, Toast.LENGTH_SHORT).show()
                return@launch
            }

            val p = palette()
            val screenParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )

            val rootOverlay = FrameLayout(this@FloatingBubbleService).apply {
                setBackgroundColor(Color.parseColor("#66000000"))
                setOnClickListener { dismissScreenTranslationOverlay() }
            }

            val topBar = LinearLayout(this@FloatingBubbleService).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rectDrawable(p.bg, p.borderStrong, 1f, 14f)
                setPadding(dp(14), dp(8), dp(8), dp(8))
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = statusBarTopPx()
                    leftMargin = dp(12)
                    rightMargin = dp(12)
                }
            }

            val statusTv = TextView(this@FloatingBubbleService).apply {
                text = "Translating ${messages.size} messages..."
                typeface = Typeface.MONOSPACE
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(p.ink)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val copyAllBtn = makeSheetButton("Copy all", p, primary = true) {}.apply {
                visibility = View.GONE
            }

            val badgesLayer = FrameLayout(this@FloatingBubbleService).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }

            var showingTranslated = true
            val toggleBtn = makeSheetButton("Original", p, primary = false) {}.apply {
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(6) }
                setOnClickListener {
                    showingTranslated = !showingTranslated
                    text = if (showingTranslated) "Original" else "Translated"
                    badgesLayer.animate().cancel()
                    if (showingTranslated) {
                        badgesLayer.visibility = View.VISIBLE
                        badgesLayer.animate()
                            .alpha(1f)
                            .setDuration(140L)
                            .setInterpolator(EASE_OUT_EXPO)
                            .start()
                    } else {
                        badgesLayer.animate()
                            .alpha(0f)
                            .setDuration(140L)
                            .setInterpolator(EASE_IN_EXIT)
                            .withEndAction {
                                if (!showingTranslated) {
                                    badgesLayer.visibility = View.INVISIBLE
                                }
                            }
                            .start()
                    }
                }
            }

            val closeBtn = makeQuietCloseButton(p) {
                dismissScreenTranslationOverlay()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(6) }
            }

            topBar.addView(statusTv)
            topBar.addView(toggleBtn)
            topBar.addView(copyAllBtn)
            topBar.addView(closeBtn)

            rootOverlay.addView(badgesLayer)
            rootOverlay.addView(topBar)

            screenOverlayView = rootOverlay
            try {
                windowManager.addView(rootOverlay, screenParams)
            } catch (_: Exception) {
                screenOverlayView = null
                return@launch
            }

            val dir = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
            val resolved = MutableList(messages.size) { idx ->
                val raw = messages[idx].text
                getCachedTranslation(raw, dir) ?: if (ChatScreenClassifier.isTrivialUniversalToken(raw)) raw else null
            }
            val uncachedIndices = messages.indices.filter { resolved[it] == null }

            val initialDisplay = messages.indices.map { idx ->
                resolved[idx] ?: translateLocallyInstant(messages[idx].text, dir)
            }
            renderScreenBadges(badgesLayer, messages, initialDisplay, p)

            val finalTranslations: List<String>
            if (uncachedIndices.isEmpty()) {
                statusTv.text = "${messages.size} messages · ready"
                finalTranslations = initialDisplay
            } else {
                val aiEnabled = cachedPrefs.isAiFallbackEnabled
                val hasKey = getActiveApiKeys().isNotEmpty()
                val isOnline = NetworkMonitor.isOnline(applicationContext)
                if (!aiEnabled || !hasKey || !isOnline) {
                    statusTv.text = when {
                        !aiEnabled -> "${messages.size} messages · AI disabled"
                        !hasKey -> "${messages.size} messages · no API key"
                        else -> "${messages.size} messages · offline"
                    }
                    finalTranslations = initialDisplay
                } else {
                    val toTranslate = uncachedIndices.map { messages[it].text }
                    val aiOutcome = withTimeoutOrNull(BATCH_AI_TIMEOUT_MS) {
                        buildEngine().convertBatchWithStatus(toTranslate, dir)
                    }
                    if (screenOverlayView == null) return@launch
                    if (aiOutcome != null && aiOutcome.usedAi && aiOutcome.translations.size == toTranslate.size) {
                        for (j in uncachedIndices.indices) {
                            val origIdx = uncachedIndices[j]
                            val out = aiOutcome.translations[j].trim().ifBlank { messages[origIdx].text }
                            resolved[origIdx] = out
                            putCachedTranslation(messages[origIdx].text, out, dir)
                        }
                        statusTv.text = "${messages.size} messages translated"
                        finalTranslations = messages.indices.map { idx -> resolved[idx] ?: messages[idx].text }
                    } else if (aiOutcome == null) {
                        statusTv.text = "${messages.size} messages · timed out"
                        finalTranslations = initialDisplay
                    } else {
                        statusTv.text = "${messages.size} messages · ${summarizeAiError(aiOutcome.errorMessage)}"
                        finalTranslations = initialDisplay
                    }
                }
            }

            renderScreenBadges(badgesLayer, messages, finalTranslations, p)
            toggleBtn.visibility = View.VISIBLE
            copyAllBtn.visibility = View.VISIBLE
            copyAllBtn.setOnClickListener {
                val transcript = messages.indices.joinToString("\n") { idx ->
                    val prefix = if (messages[idx].isOutgoing) "You:" else "Them:"
                    "$prefix ${finalTranslations.getOrElse(idx) { messages[idx].text }}"
                }
                copySafely(transcript, "English")
                Toast.makeText(this@FloatingBubbleService, "Copied transcript", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderScreenBadges(
        badgesLayer: FrameLayout,
        messages: List<ScreenChatMessage>,
        translations: List<String>,
        p: OverlayPalette
    ) {
        badgesLayer.removeAllViews()
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val maxBadgeW = (screenW - dp(32)).coerceAtMost(dp(280))
        val minTop = statusBarTopPx() + dp(58)
        val maxBottom = screenH - navBarBottomPx() - dp(76)
        val hMargin = dp(12)
        val vGap = dp(4)

        val candidates = mutableListOf<Pair<String, TextView>>()
        val inputs = mutableListOf<BadgeInput>()

        for (i in messages.indices) {
            val msg = messages[i]
            val trans = translations.getOrElse(i) { msg.text }.trim()
            if (trans.isBlank() || trans.equals(msg.text.trim(), ignoreCase = true)) continue

            val badgeTv = TextView(this@FloatingBubbleService).apply {
                text = trans
                typeface = Typeface.MONOSPACE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(p.ink)
                background = rectDrawable(p.sheetBg, if (msg.isOutgoing) p.amber else p.borderStrong, 1.2f, 12f)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                maxWidth = maxBadgeW
                minWidth = msg.bounds.width().coerceAtMost(maxBadgeW)
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                elevation = dpF(6f)
                setOnClickListener {
                    copySafely(trans, "English")
                    Toast.makeText(this@FloatingBubbleService, "Copied line", Toast.LENGTH_SHORT).show()
                }
            }

            badgeTv.measure(
                View.MeasureSpec.makeMeasureSpec(maxBadgeW, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            candidates.add(trans to badgeTv)
            inputs.add(
                BadgeInput(
                    sourceBoundsLeft = msg.bounds.left,
                    sourceBoundsTop = msg.bounds.top,
                    sourceBoundsRight = msg.bounds.right,
                    sourceBoundsBottom = msg.bounds.bottom,
                    isOutgoing = msg.isOutgoing,
                    measuredWidth = badgeTv.measuredWidth,
                    measuredHeight = badgeTv.measuredHeight
                )
            )
        }

        val placements = OverlayBadgePlacer.placeBadges(
            inputs = inputs,
            screenWidth = screenW,
            minTop = minTop,
            maxBottom = maxBottom,
            horizontalMargin = hMargin,
            verticalGap = vGap
        )

        for (idx in candidates.indices) {
            val placed = placements[idx] ?: continue
            val badgeTv = candidates[idx].second
            badgeTv.layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = placed.left
                topMargin = placed.top
            }
            badgeTv.alpha = 0f
            badgeTv.scaleX = 0.96f
            badgeTv.scaleY = 0.96f
            badgesLayer.addView(badgeTv)
            badgeTv.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150L)
                .setInterpolator(EASE_OUT_EXPO)
                .start()
        }
    }

    private fun dismissScreenTranslationOverlay() {
        screenOverlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            screenOverlayView = null
        }
    }

    private fun finishCollapsingHostImmediate() {
        val oldHost = collapsingHostView ?: return
        collapsingHostView = null
        isCollapsingPopup = false
        for (i in 0 until oldHost.childCount) {
            oldHost.getChildAt(i)?.animate()?.cancel()
        }
        try { windowManager.removeView(oldHost) } catch (_: Exception) {}
    }

    private fun expandMessagesPopup() {
        if (overlayHostView != null) return
        finishCollapsingHostImmediate()
        hidePill()
        dismissSelectedMessageOverlay(immediate = true)

        popupOpenedFromRight = cachedPrefs.bubbleDockEdge != BubbleDockEdge.LEFT
        animateHandleSlideOut()

        val p = palette()
        // Dock cleanly at the bottom keyboard zone (full width, leaves chat visible above!)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.FILL_HORIZONTAL
            y = 0
        }

        val ctx = BubbleAccessibilityService.chatContextFlow.value
        popupHostPackage = ctx.packageName
        val targetAppName = if (ctx.appName.isNotBlank()) ctx.appName else "Chat"

        // Transparent wrapper lets us run buttery RenderNode translationX/Y/scale animations on the inner sheet
        val host = object : FrameLayout(this) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                    collapsePopup()
                    return true
                }
                return super.onTouchEvent(event)
            }

            override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP) {
                    collapsePopup()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            clipChildren = false
            clipToPadding = false
        }

        val sheetBundle = createMessagesSheet(
            p = p,
            targetAppName = targetAppName,
            activeChatTitle = ctx.activeChatTitle
        )

        val sheet = sheetBundle.sheet
        host.addView(
            sheet,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        overlayPopupParams = params
        overlayHostView = host
        overlaySheetView = sheet
        overlayLogoView = sheetBundle.logoView

        // Start off-screen cleanly before first draw so it never flashes like a brick
        sheet.alpha = 0f
        sheetBundle.contentBody.alpha = 0f
        sheetBundle.contentBody.translationY = dpF(12f)

        try {
            windowManager.addView(host, params)
        } catch (_: Exception) {
            overlayHostView = null
            overlaySheetView = null
            overlayLogoView = null
            overlayPopupParams = null
            popupHostPackage = ""
            applyBubbleVisibility(BubbleAccessibilityService.chatContextFlow.value)
            return
        }

        // Choreographed Grammarly-like side-arc sweep + logo bloom on first layout frame
        sheet.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                sheet.viewTreeObserver.removeOnPreDrawListener(this)
                val sheetW = sheet.width.coerceAtLeast(dp(320)).toFloat()
                val sheetH = sheet.height.coerceAtLeast(dp(300)).toFloat()
                val slideY = sheetH * 0.54f
                val slideX = if (popupOpenedFromRight) dpF(84f) else -dpF(84f)

                sheet.pivotX = if (popupOpenedFromRight) sheetW else 0f
                sheet.pivotY = sheetH
                sheet.translationY = slideY
                sheet.translationX = slideX
                sheet.scaleX = 0.94f
                sheet.scaleY = 0.94f
                sheet.alpha = 0f

                sheet.animate()
                    .translationY(0f)
                    .translationX(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(300L)
                    .setInterpolator(EASE_OUT_EXPO)
                    .start()

                sheetBundle.logoView.playOpenAnimation()

                sheetBundle.contentBody.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(50L)
                    .setDuration(200L)
                    .setInterpolator(EASE_OUT)
                    .start()
                return true
            }
        })
    }

    private fun isVerifiedLocalPhrase(
        text: String,
        direction: TranslationDirection = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
    ): Boolean {
        val clean = text.trim().lowercase().replace(Regex("[^a-z\\s']"), "").trim()
        if (clean.isEmpty()) return false
        return when (direction) {
            TranslationDirection.FORCE_ENGLISH_TO_MANGLISH ->
                BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES.containsKey(clean)
            TranslationDirection.FORCE_MANGLISH_TO_ENGLISH ->
                BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES.containsKey(clean)
            TranslationDirection.AUTO ->
                BidirectionalDictionary.ENGLISH_TO_MANGLISH_PHRASES.containsKey(clean) ||
                    BidirectionalDictionary.MANGLISH_TO_ENGLISH_PHRASES.containsKey(clean)
        }
    }

    private fun translateLocallyInstant(
        text: String,
        direction: TranslationDirection = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH
    ): String {
        getCachedTranslation(text, direction)?.let { return it }
        return try {
            val mode = when (direction) {
                TranslationDirection.FORCE_ENGLISH_TO_MANGLISH -> LanguageMode.ENGLISH
                TranslationDirection.FORCE_MANGLISH_TO_ENGLISH -> LanguageMode.MANGLISH
                TranslationDirection.AUTO -> BidirectionalLanguageDetector.detect(text)
            }
            val res = when (mode) {
                LanguageMode.ENGLISH -> localEngine.translateEnglishToManglish(text)
                LanguageMode.MANGLISH -> localEngine.translateManglishToEnglish(text)
            }
            res.ifBlank { text }
        } catch (_: Exception) {
            text
        }
    }

    private data class HubSheetBundle(
        val sheet: MatrixSheetContainer,
        val logoView: BubbleLogoMarkView,
        val contentBody: LinearLayout
    )

    private fun createMessagesSheet(
        p: OverlayPalette,
        targetAppName: String,
        activeChatTitle: String
    ): HubSheetBundle {
        val bottomPad = navBarBottomPx() + dp(10)
        val sheet = MatrixSheetContainer(this).apply {
            applyPalette(p.sheetBg, p.dot, p.borderStrong, p.pill)
            setPadding(dp(18), 0, dp(18), bottomPad)
            elevation = dpF(16f)
            onDismissRequested = { collapsePopup() }
        }

        // --- HEADER BAR (swipe-down grab pill + title + close) ---
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(22), 0, dp(12))
        }

        val logoView = BubbleLogoMarkView(this).apply {
            applyPalette(p.ink, p.amber, p.lens)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                rightMargin = dp(10)
            }
        }

        val statusLabel = when {
            !BubbleAccessibilityService.isRunning -> "Accessibility off"
            activeChatTitle.isNotBlank() -> activeChatTitle.take(22)
            else -> targetAppName
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val brandTv = TextView(this).apply {
            text = "BUBBLE"
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            letterSpacing = 0.1f
            setTextColor(p.ink)
        }
        val ctxTv = TextView(this).apply {
            text = "  ·  $statusLabel"
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(if (BubbleAccessibilityService.isRunning) p.muted else p.err)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleCol.addView(brandTv)
        titleCol.addView(ctxTv)

        val closeBtn = makeQuietCloseButton(p) { collapsePopup() }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        }

        header.addView(logoView)
        header.addView(titleCol)
        header.addView(closeBtn)
        attachSwipeDownDismiss(header, sheet)
        sheet.addView(header)

        val contentBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        sheet.addView(contentBody)

        // Taller keyboard-deck height now that the Translate tab bar is removed
        val screenH = resources.displayMetrics.heightPixels
        val deckContentH = (screenH * 0.34f).toInt().coerceIn(dp(250), dp(340))

        val readerContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                deckContentH
            )
        }
        contentBody.addView(readerContainer)

        val readerTopRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        val btnOverlay = makeSheetButton("Overlay on screen", p, primary = true) {
            collapsePopup(immediate = true)
            showScreenTranslationOverlay()
        }
        val btnRefresh = makeSheetButton("Refresh", p, primary = false) {}

        readerTopRow.addView(btnOverlay, LinearLayout.LayoutParams(0, dp(38), 1.35f).apply { rightMargin = dp(8) })
        readerTopRow.addView(btnRefresh, LinearLayout.LayoutParams(0, dp(38), 0.65f))
        readerContainer.addView(readerTopRow)

        val readerStatusTv = TextView(this).apply {
            text = "Reading messages..."
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTextColor(p.muted)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        readerContainer.addView(readerStatusTv)

        val readerScroll = ScrollView(this).apply {
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val readerList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        readerScroll.addView(readerList)
        readerContainer.addView(readerScroll)

        val dir = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH

        fun populateMessageRows(
            messages: List<ScreenChatMessage>,
            translations: List<String>,
            verifiedFlags: List<Boolean>,
            isAiRefining: Boolean,
            fallbackHint: String? = null
        ) {
            readerList.removeAllViews()
            for (idx in messages.indices) {
                val item = messages[idx]
                val rawTrans = translations.getOrElse(idx) { item.text }.trim()
                val sameAsOriginal = rawTrans.equals(item.text.trim(), ignoreCase = true)
                val isTrivial = ChatScreenClassifier.isTrivialUniversalToken(item.text)
                val isVerified = verifiedFlags.getOrElse(idx) { false } || isTrivial

                val row = LinearLayout(this@FloatingBubbleService).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(4), dp(9), dp(4), dp(10))
                    isClickable = true
                    setOnClickListener {
                        val copyText = if (rawTrans.isNotBlank() && !isAiRefining) rawTrans else item.text
                        copySafely(copyText, "English")
                        Toast.makeText(this@FloatingBubbleService, "Copied", Toast.LENGTH_SHORT).show()
                    }
                }

                val tag = if (item.isOutgoing) "You" else "Them"
                val origTv = TextView(this@FloatingBubbleService).apply {
                    text = "$tag · ${item.text}"
                    typeface = Typeface.MONOSPACE
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setTextColor(p.muted)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                }

                val showPending = isAiRefining && !isVerified
                val showFallbackError = !isAiRefining && !isVerified && sameAsOriginal && !isTrivial && fallbackHint != null
                val showAlreadyEnglish = !isAiRefining && isVerified && sameAsOriginal && !isTrivial

                val transTv = TextView(this@FloatingBubbleService).apply {
                    text = when {
                        showPending -> "Translating..."
                        showFallbackError -> fallbackHint
                        else -> rawTrans
                    }
                    typeface = Typeface.MONOSPACE
                    setTypeface(
                        Typeface.MONOSPACE,
                        if (showPending || showFallbackError) Typeface.ITALIC else Typeface.BOLD
                    )
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (showFallbackError) 11.5f else 13.5f)
                    setLineSpacing(dpF(1.5f), 1f)
                    setTextColor(if (showPending || showFallbackError) p.muted else p.ink)
                    setPadding(0, dp(3), 0, 0)
                }

                row.addView(origTv)
                row.addView(transTv)

                if (showAlreadyEnglish) {
                    val enTagTv = TextView(this@FloatingBubbleService).apply {
                        text = "Already in English"
                        typeface = Typeface.MONOSPACE
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                        setTextColor(p.muted)
                        setPadding(0, dp(2), 0, 0)
                    }
                    row.addView(enTagTv)
                }

                readerList.addView(row)
                if (idx < messages.lastIndex) {
                    readerList.addView(makeDivider(p, topMarginDp = 0, bottomMarginDp = 0))
                }
            }
        }

        fun renderReaderMessages(rawMessages: List<ScreenChatMessage>) {
            batchTranslationJob?.cancel()
            val messages = rawMessages.filterNot { ChatScreenClassifier.isIgnoredMessageText(it.text) }
            readerList.removeAllViews()

            if (messages.isEmpty()) {
                logoView.setLoading(false)
                readerStatusTv.text = ""
                val emptyText = if (!BubbleAccessibilityService.isRunning) {
                    "Accessibility is off.\nOpen Bubble → Settings → Accessibility to enable it."
                } else {
                    "No translatable messages found.\nOpen a chat and tap Refresh."
                }
                val emptyTv = TextView(this).apply {
                    text = emptyText
                    typeface = Typeface.MONOSPACE
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(if (!BubbleAccessibilityService.isRunning) p.err else p.muted)
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(36), dp(12), dp(36))
                }
                readerList.addView(emptyTv)
                return
            }

            // Resolve cached, exact local phrases, and trivial universal tokens at 0ms
            val resolved = MutableList<String?>(messages.size) { null }
            val verifiedFlags = MutableList(messages.size) { false }
            val uncachedIndices = mutableListOf<Int>()

            for (i in messages.indices) {
                val raw = messages[i].text
                val cacheHit = getCachedTranslation(raw, dir)
                when {
                    cacheHit != null -> {
                        resolved[i] = cacheHit
                        verifiedFlags[i] = true
                    }
                    ChatScreenClassifier.isTrivialUniversalToken(raw) -> {
                        resolved[i] = raw
                        verifiedFlags[i] = true
                    }
                    isVerifiedLocalPhrase(raw, dir) -> {
                        val localHit = translateLocallyInstant(raw, dir)
                        resolved[i] = localHit
                        verifiedFlags[i] = true
                        putCachedTranslation(raw, localHit, dir)
                    }
                    else -> {
                        uncachedIndices.add(i)
                    }
                }
            }

            val instantDisplay = messages.indices.map { i ->
                resolved[i] ?: translateLocallyInstant(messages[i].text, dir)
            }

            if (uncachedIndices.isEmpty()) {
                logoView.setLoading(false)
                populateMessageRows(messages, instantDisplay, verifiedFlags, isAiRefining = false)
                readerStatusTv.text = "${messages.size} messages · translated (tap to copy)"
                return
            }

            val aiEnabled = cachedPrefs.isAiFallbackEnabled
            val hasKey = getActiveApiKeys().isNotEmpty()
            val isOnline = NetworkMonitor.isOnline(applicationContext)
            if (!aiEnabled || !hasKey || !isOnline) {
                logoView.setLoading(false)
                val (statusSuffix, rowHint) = when {
                    !aiEnabled -> "AI disabled in Settings" to "AI off · enable in Settings"
                    !hasKey -> "no API key" to "Add AI key in Settings to translate"
                    else -> "offline" to "Offline · connect to internet"
                }
                populateMessageRows(
                    messages = messages,
                    translations = instantDisplay,
                    verifiedFlags = verifiedFlags,
                    isAiRefining = false,
                    fallbackHint = rowHint
                )
                readerStatusTv.text = "${messages.size} messages · $statusSuffix"
                return
            }

            // Render cached/trivial rows right away and send ONLY uncached lines to AI
            populateMessageRows(messages, instantDisplay, verifiedFlags, isAiRefining = true)
            readerStatusTv.text = "Translating ${uncachedIndices.size} new message${if (uncachedIndices.size == 1) "" else "s"}..."
            logoView.setLoading(true)

            val toTranslate = uncachedIndices.map { messages[it].text }
            batchTranslationJob = serviceScope.launch {
                val outcome = withTimeoutOrNull(BATCH_AI_TIMEOUT_MS) {
                    buildEngine().convertBatchWithStatus(toTranslate, dir)
                }
                logoView.setLoading(false)
                if (overlayHostView == null) return@launch

                if (outcome != null && outcome.usedAi && outcome.translations.size == toTranslate.size) {
                    for (j in uncachedIndices.indices) {
                        val origIdx = uncachedIndices[j]
                        val out = outcome.translations[j].trim().ifBlank { messages[origIdx].text }
                        resolved[origIdx] = out
                        verifiedFlags[origIdx] = true
                        putCachedTranslation(messages[origIdx].text, out, dir)
                    }
                    val finalList = messages.indices.map { i -> resolved[i] ?: messages[i].text }
                    populateMessageRows(messages, finalList, verifiedFlags, isAiRefining = false)
                    readerStatusTv.text = "${messages.size} messages · translated (tap to copy)"
                } else if (outcome == null) {
                    BubbleAccessibilityService.appendDiagnostic("[ai] batch timed out after ${BATCH_AI_TIMEOUT_MS}ms")
                    populateMessageRows(
                        messages = messages,
                        translations = instantDisplay,
                        verifiedFlags = verifiedFlags,
                        isAiRefining = false,
                        fallbackHint = "AI timed out · tap Refresh"
                    )
                    readerStatusTv.text = "${messages.size} messages · AI timed out"
                } else {
                    val shortErr = summarizeAiError(outcome.errorMessage)
                    BubbleAccessibilityService.appendDiagnostic("[ai] batch fallback: $shortErr")
                    populateMessageRows(
                        messages = messages,
                        translations = instantDisplay,
                        verifiedFlags = verifiedFlags,
                        isAiRefining = false,
                        fallbackHint = "AI failed ($shortErr) · tap Refresh"
                    )
                    readerStatusTv.text = "${messages.size} messages · $shortErr"
                }
            }
        }

        fun loadMessagesAsync() {
            snapshotLoadJob?.cancel()
            readerStatusTv.text = "Reading messages..."
            snapshotLoadJob = serviceScope.launch {
                val fresh = withContext(Dispatchers.Default) {
                    BubbleAccessibilityService.instance?.readScreenChatMessages().orEmpty()
                }
                if (overlayHostView == null) return@launch
                renderReaderMessages(fresh)
            }
        }

        btnRefresh.setOnClickListener { loadMessagesAsync() }

        // Load messages immediately when the sheet opens (zero artificial delay)
        loadMessagesAsync()

        return HubSheetBundle(sheet = sheet, logoView = logoView, contentBody = contentBody)
    }

    private fun attachSwipeDownDismiss(dragHandle: View, sheet: MatrixSheetContainer) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val flingVelocityThreshold = dpF(450f)
        var startRawY = 0f
        var draggingDown = false
        var velocityTracker: VelocityTracker? = null

        dragHandle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawY = event.rawY
                    draggingDown = false
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    val dy = event.rawY - startRawY
                    if (!draggingDown && dy > touchSlop) {
                        draggingDown = true
                    }
                    if (draggingDown) {
                        val clamped = dy.coerceAtLeast(0f)
                        sheet.translationY = clamped
                        val h = sheet.height.coerceAtLeast(dp(260)).toFloat()
                        sheet.alpha = (1f - (clamped / h) * 0.45f).coerceIn(0.4f, 1f)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vy = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null

                    if (draggingDown) {
                        val dy = (event.rawY - startRawY).coerceAtLeast(0f)
                        if (dy > dp(64) || vy > flingVelocityThreshold) {
                            collapsePopup()
                        } else {
                            sheet.animate()
                                .translationY(0f)
                                .alpha(1f)
                                .setDuration(180L)
                                .setInterpolator(EASE_OUT_EXPO)
                                .start()
                        }
                        draggingDown = false
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    }

    private fun makeSheetButton(
        label: String,
        p: OverlayPalette,
        primary: Boolean,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isClickable = true
            isFocusable = false
            if (primary) {
                setTextColor(p.onAccent)
                background = rectDrawable(p.accent, p.accent, 1f, 11f)
            } else {
                setTextColor(p.ink)
                background = rectDrawable(p.surface, p.borderStrong, 1f, 11f)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeQuietCloseButton(
        p: OverlayPalette,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = "×"
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(p.muted)
            gravity = Gravity.CENTER
            background = rectDrawable(p.surface, p.border, 1f, 10f)
            isClickable = true
            isFocusable = false
            setOnClickListener { onClick() }
        }
    }

    private fun makeDivider(p: OverlayPalette, topMarginDp: Int, bottomMarginDp: Int): View {
        return View(this).apply {
            setBackgroundColor(p.border)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1).coerceAtLeast(1)
            ).apply {
                topMargin = dp(topMarginDp)
                bottomMargin = dp(bottomMarginDp)
            }
        }
    }

    private fun rectDrawable(fill: Int, stroke: Int, strokeDp: Float, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpF(radiusDp)
            setColor(fill)
            setStroke(dpF(strokeDp).toInt().coerceAtLeast(1), stroke)
        }
    }

    private fun collapsePopup(immediate: Boolean = false) {
        batchTranslationJob?.cancel()
        snapshotLoadJob?.cancel()
        if (immediate) {
            finishCollapsingHostImmediate()
        }
        val host = overlayHostView ?: return
        val sheet = overlaySheetView
        val logo = overlayLogoView
        if (isCollapsingPopup && !immediate) return

        overlayHostView = null
        overlaySheetView = null
        overlayLogoView = null
        overlayPopupParams = null
        popupHostPackage = ""

        if (immediate || sheet == null) {
            sheet?.animate()?.cancel()
            try { windowManager.removeView(host) } catch (_: Exception) {}
            applyBubbleVisibility(BubbleAccessibilityService.chatContextFlow.value, animateEntrance = false)
        } else {
            isCollapsingPopup = true
            collapsingHostView = host
            logo?.playCloseAnimation()
            sheet.animate().cancel()

            val sheetW = sheet.width.coerceAtLeast(dp(320)).toFloat()
            val sheetH = sheet.height.coerceAtLeast(dp(280)).toFloat()
            val slideY = sheetH * 0.65f
            val slideX = if (popupOpenedFromRight) dpF(72f) else -dpF(72f)
            val remainingRatio = ((slideY - sheet.translationY) / slideY).coerceIn(0.35f, 1f)
            val durationMs = (210L * remainingRatio).toLong().coerceIn(110L, 210L)

            sheet.pivotX = if (popupOpenedFromRight) sheetW else 0f
            sheet.pivotY = sheetH
            sheet.animate()
                .translationY(slideY)
                .translationX(slideX)
                .scaleX(0.95f)
                .scaleY(0.95f)
                .alpha(0f)
                .setDuration(durationMs)
                .setInterpolator(EASE_IN_EXIT)
                .withEndAction {
                    if (collapsingHostView === host) {
                        collapsingHostView = null
                        isCollapsingPopup = false
                        try { windowManager.removeView(host) } catch (_: Exception) {}
                        applyBubbleVisibility(BubbleAccessibilityService.chatContextFlow.value, animateEntrance = true)
                    }
                }
                .start()
        }
    }

    private fun vibrateMs(ms: Long) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        _isRunning.value = false
        BubbleTileService.requestListeningState(applicationContext)
        super.onDestroy()
        snapAnimator?.cancel()
        previewHideJob?.cancel()
        batchTranslationJob?.cancel()
        snapshotLoadJob?.cancel()
        selectedTranslationJob?.cancel()
        clipboardDismissJob?.cancel()
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()

        clipboardListener?.let {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.removePrimaryClipChangedListener(it)
        }

        finishCollapsingHostImmediate()
        dismissSelectedMessageOverlay(immediate = true)
        bubbleView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        overlayHostView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        screenOverlayView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        clipboardPillView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        BubbleAccessibilityService.appendDiagnostic("[svc] bubble daemon stopped")
    }
}
