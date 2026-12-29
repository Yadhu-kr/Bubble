package com.manglish.app.system.bubble

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import com.manglish.app.R
import com.manglish.app.ai.gemini.GeminiConversionProvider
import com.manglish.app.ai.groq.GroqConversionProvider
import com.manglish.app.ai.provider.AiConversionProvider
import com.manglish.app.data.preferences.Provider
import com.manglish.app.data.preferences.UserPreferencesRepository
import com.manglish.app.domain.engine.MultiTierConversionEngine
import com.manglish.app.domain.model.ConversionRequest
import com.manglish.app.domain.model.ConversionResult
import com.manglish.app.domain.model.TranslationDirection
import com.manglish.app.domain.usecase.ConvertTextUseCase
import com.manglish.app.engine.mapper.BidirectionalLocalEngine
import com.manglish.app.system.accessibility.BubbleAccessibilityService
import com.manglish.app.system.accessibility.ScreenChatMessage
import com.manglish.app.system.clipboard.ClipboardHelper
import com.manglish.app.system.network.NetworkMonitor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var overlayPopupView: View? = null
    private var screenOverlayView: View? = null
    private var clipboardPillView: View? = null

    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private val preferencesRepository by lazy { UserPreferencesRepository(applicationContext) }
    private val localEngine by lazy { BidirectionalLocalEngine() }

    private fun getAiProvider(provider: Provider): AiConversionProvider = when (provider) {
        Provider.GROQ -> GroqConversionProvider()
        else -> GeminiConversionProvider()
    }

    private var currentDirection = TranslationDirection.AUTO
    private var currentForegroundPackage: String = ""
    private var currentForegroundAppName: String = "Chat"

    private var translationJob: Job? = null
    private var foregroundWatcherJob: Job? = null

    companion object {
        val CHAT_APP_PACKAGES = mapOf(
            "com.instagram.android" to "Instagram",
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "org.telegram.messenger" to "Telegram",
            "org.thunderdog.challegram" to "Telegram",
            "org.telegram.plus" to "Telegram",
            "com.facebook.orca" to "Messenger",
            "com.facebook.mlite" to "Messenger",
            "org.thoughtcrime.securesms" to "Signal",
            "com.google.android.apps.messaging" to "Messages",
            "com.samsung.android.messaging" to "Messages"
        )
    }

    private var pillView: LinearLayout? = null
    private var previewTv: TextView? = null
    private var currentSmartTranslatedText: String = ""
    private var smartPillJob: Job? = null

    private var clipboardListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var lastHandledClipboardText: String = ""
    private var isAutoEditing = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundNotification()
        showFloatingBubble()
        startForegroundAppWatcher()
        startSmartPillObserver()
        startClipboardObserver()
    }

    private fun startForegroundNotification() {
        val channelId = "manglish_bubble_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Bubble Floating Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Bubble Active")
            .setContentText("Tap floating bubble in WhatsApp/Instagram to auto-edit or translate screen")
            .setSmallIcon(R.drawable.ic_notification)
            .build()

        startForeground(101, notification)
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun getLauncherPackage(): String? {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolveInfo = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolveInfo?.activityInfo?.packageName
    }

    private fun detectForegroundPackage(): String {
        if (!hasUsageStatsPermission()) return ""

        val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return ""
        val time = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(time - 5000, time)
        var lastPackage = ""
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                lastPackage = event.packageName
            }
        }
        return lastPackage
    }

    private fun startForegroundAppWatcher() {
        foregroundWatcherJob?.cancel()
        foregroundWatcherJob = serviceScope.launch {
            val launcherPkg = getLauncherPackage()
            while (isActive) {
                try {
                    val prefs = preferencesRepository.userPreferencesFlow.first()
                    val fgPackage = detectForegroundPackage()

                    // Live-update bubble size and opacity from preferences
                    bubbleView?.let { bubble ->
                        val newSize = (prefs.bubbleSizeDp.coerceIn(28, 72) * resources.displayMetrics.density).toInt()
                        val lp = bubble.layoutParams
                        if (lp.width != newSize || lp.height != newSize) {
                            lp.width = newSize
                            lp.height = newSize
                            try { windowManager.updateViewLayout(bubble, bubble.layoutParams) } catch (_: Exception) {}
                        }
                        bubble.alpha = prefs.bubbleOpacity.coerceIn(0.15f, 1.0f)
                    }

                    if (fgPackage.isNotBlank()) {
                        currentForegroundPackage = fgPackage
                        val chatAppName = CHAT_APP_PACKAGES[fgPackage]
                        if (chatAppName != null) {
                            currentForegroundAppName = chatAppName
                        }

                        // Auto-hide bubble on Home screen / non-chat apps if enabled
                        if (prefs.autoHideOnHomeScreen) {
                            val isHome = fgPackage == launcherPkg ||
                                    fgPackage.contains("launcher", ignoreCase = true) ||
                                    fgPackage.contains("home", ignoreCase = true) ||
                                    fgPackage.contains("nexuslauncher", ignoreCase = true)

                            val isChatApp = chatAppName != null || fgPackage == packageName

                            if (overlayPopupView == null && screenOverlayView == null) {
                                if (isHome || (!isChatApp && fgPackage.isNotBlank())) {
                                    bubbleView?.visibility = View.GONE
                                } else {
                                    bubbleView?.visibility = View.VISIBLE
                                }
                            }
                        } else {
                            bubbleView?.visibility = View.VISIBLE
                        }
                    }
                } catch (_: Exception) {}
                delay(1000)
            }
        }
    }

    private fun showFloatingBubble() {
        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val prefs = runBlocking { preferencesRepository.userPreferencesFlow.first() }
        val bubbleSizeDp = prefs.bubbleSizeDp.coerceIn(28, 72)
        val bubbleOpacity = prefs.bubbleOpacity.coerceIn(0.15f, 1.0f)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 20
            y = 350
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            alpha = bubbleOpacity
        }

        // Left Circular Logo Bubble
        val logoFrame = FrameLayout(this).apply {
            val size = (bubbleSizeDp * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = createBubbleBackground()
            elevation = 12f
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }

            val iv = ImageView(context).apply {
                setImageResource(R.drawable.manglish_logo)
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
            }
            addView(iv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

        // Right Smart Pill (Suggestion Chip)
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = createPillBackground()
            val padH = (12 * resources.displayMetrics.density).toInt()
            val padV = (6 * resources.displayMetrics.density).toInt()
            val marginStart = (6 * resources.displayMetrics.density).toInt()
            setPadding(padH, padV, padH, padV)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = marginStart
            }
            visibility = View.GONE
            elevation = 14f
        }

        val tv = TextView(this).apply {
            text = ""
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = (200 * resources.displayMetrics.density).toInt()
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        val replaceBadge = TextView(this).apply {
            text = " ➔ ✍️"
            textSize = 12f
            setTextColor(android.graphics.Color.parseColor("#14B8A6"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        pill.addView(tv)
        pill.addView(replaceBadge)

        container.addView(logoFrame)
        container.addView(pill)

        previewTv = tv
        pillView = pill

        // --- ONE-TAP AUTO-EDIT & TAP INTERACTIONS ---
        logoFrame.setOnClickListener {
            if (!isDragging) {
                val typed = BubbleAccessibilityService.instance?.getCurrentChatInputText() ?: ""
                if (typed.isNotBlank()) {
                    // Chat input contains text -> ONE-TAP INSTANT AUTO-EDIT!
                    performOneTapAutoEdit(typed)
                } else {
                    // Chat input empty -> Open Quick Actions Hub / Conversation Reader!
                    expandTranslationPopup(params.x, params.y)
                }
            }
        }

        logoFrame.setOnLongClickListener {
            if (!isDragging) {
                expandTranslationPopup(params.x, params.y)
                true
            } else {
                false
            }
        }

        pill.setOnClickListener {
            if (!isDragging && currentSmartTranslatedText.isNotBlank()) {
                vibrateBriefly()
                val success = BubbleAccessibilityService.instance?.replaceTargetAppText(currentSmartTranslatedText) ?: false
                if (success) {
                    Toast.makeText(this@FloatingBubbleService, "Translated in-place! ⚡", Toast.LENGTH_SHORT).show()
                    hidePill()
                } else {
                    ClipboardHelper.copyToClipboard(this@FloatingBubbleService, currentSmartTranslatedText)
                    Toast.makeText(this@FloatingBubbleService, "Copied to clipboard! Tap chat box to paste.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        container.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                        isDragging = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        windowManager.updateViewLayout(v, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (isDragging) {
                        val screenWidth = resources.displayMetrics.widthPixels
                        params.x = if (params.x < screenWidth / 2) 20 else screenWidth - v.width - 20
                        windowManager.updateViewLayout(v, params)
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        bubbleView = container
        windowManager.addView(container, params)
    }

    private fun vibrateBriefly() {
        try {
            val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(40)
            }
        } catch (_: Exception) {}
    }

    /**
     * Executes immediate in-place conversion directly into WhatsApp's input field without opening a popup.
     */
    private fun performOneTapAutoEdit(rawText: String) {
        if (isAutoEditing) return
        isAutoEditing = true
        vibrateBriefly()

        // Visual feedback on bubble
        bubbleView?.animate()?.scaleX(0.85f)?.scaleY(0.85f)?.setDuration(120)?.withEndAction {
            bubbleView?.animate()?.scaleX(1.0f)?.scaleY(1.0f)?.setDuration(120)?.start()
        }?.start()

        Toast.makeText(this, "Translating text in chat... ⚡", Toast.LENGTH_SHORT).show()

        serviceScope.launch {
            try {
                val prefs = preferencesRepository.userPreferencesFlow.first()
                val activeAiProvider = getAiProvider(prefs.selectedProvider)
                val activeApiKey = when (prefs.selectedProvider) {
                    Provider.GROQ -> prefs.groqApiKey
                    else -> prefs.customApiKey
                }

                val engine = MultiTierConversionEngine(
                    localEngine = localEngine,
                    aiProvider = activeAiProvider,
                    isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
                    apiKeyProvider = { activeApiKey }
                )

                val result = engine.convert(
                    ConversionRequest(
                        rawText = rawText.trim(),
                        direction = currentDirection,
                        timeoutMs = 4000L
                    )
                )

                if (result is ConversionResult.Success && result.outputText.isNotBlank()) {
                    val targetAppName = CHAT_APP_PACKAGES[currentForegroundPackage] ?: currentForegroundAppName
                    val replaced = BubbleAccessibilityService.instance?.replaceTargetAppText(result.outputText) ?: false
                    if (replaced) {
                        vibrateBriefly()
                        Toast.makeText(this@FloatingBubbleService, "Auto-edited in $targetAppName! ⚡", Toast.LENGTH_SHORT).show()
                        hidePill()
                    } else {
                        ClipboardHelper.copyToClipboard(this@FloatingBubbleService, result.outputText)
                        Toast.makeText(this@FloatingBubbleService, "Copied translation! Tap chat box to paste.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(this@FloatingBubbleService, "Could not translate text.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this@FloatingBubbleService, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                isAutoEditing = false
            }
        }
    }

    private fun startSmartPillObserver() {
        smartPillJob?.cancel()
        smartPillJob = serviceScope.launch {
            BubbleAccessibilityService.typingStateFlow.collect { state ->
                if (state != null && state.text.isNotBlank() && state.text.length >= 2) {
                    delay(250) // Debounce typing
                    val raw = state.text.trim()
                    val prefs = preferencesRepository.userPreferencesFlow.first()
                    val activeAiProvider = getAiProvider(prefs.selectedProvider)
                    val activeApiKey = when (prefs.selectedProvider) {
                        Provider.GROQ -> prefs.groqApiKey
                        else -> prefs.customApiKey
                    }

                    val engine = MultiTierConversionEngine(
                        localEngine = localEngine,
                        aiProvider = activeAiProvider,
                        isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
                        apiKeyProvider = { activeApiKey }
                    )
                    val result = engine.convert(
                        ConversionRequest(
                            rawText = raw,
                            direction = currentDirection,
                            timeoutMs = 3000L
                        )
                    )
                    if (result is ConversionResult.Success && result.outputText.isNotBlank() && result.outputText != raw) {
                        currentSmartTranslatedText = result.outputText
                        showPill(result.outputText)
                    } else {
                        hidePill()
                    }
                } else {
                    hidePill()
                }
            }
        }
    }

    private fun showPill(text: String) {
        serviceScope.launch(Dispatchers.Main) {
            previewTv?.text = text
            if (pillView?.visibility != View.VISIBLE) {
                pillView?.visibility = View.VISIBLE
            }
            bubbleView?.let { v ->
                try {
                    windowManager.updateViewLayout(v, v.layoutParams)
                } catch (_: Exception) {}
            }
        }
    }

    private fun hidePill() {
        serviceScope.launch(Dispatchers.Main) {
            if (pillView?.visibility != View.GONE) {
                pillView?.visibility = View.GONE
                currentSmartTranslatedText = ""
                bubbleView?.let { v ->
                    try {
                        windowManager.updateViewLayout(v, v.layoutParams)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    // --- SMART WHATSAPP CLIPBOARD SNIFFER ---
    private fun startClipboardObserver() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
            try {
                val clip = clipboard.primaryClip ?: return@OnPrimaryClipChangedListener
                if (clip.itemCount == 0) return@OnPrimaryClipChangedListener
                val rawClipText = clip.getItemAt(0)?.text?.toString()?.trim() ?: ""

                if (rawClipText.isBlank() || rawClipText == lastHandledClipboardText || rawClipText.length < 2) {
                    return@OnPrimaryClipChangedListener
                }

                // Clean WhatsApp message headers like: [10:24 am, 10/11/2026] Name: Text
                val cleanText = cleanWhatsAppCopiedText(rawClipText)
                if (cleanText.isBlank()) return@OnPrimaryClipChangedListener

                lastHandledClipboardText = rawClipText

                // Check if current app is a chat app
                if (currentForegroundPackage.isNotBlank() && CHAT_APP_PACKAGES.containsKey(currentForegroundPackage)) {
                    serviceScope.launch {
                        val prefs = preferencesRepository.userPreferencesFlow.first()
                        val activeAiProvider = getAiProvider(prefs.selectedProvider)
                        val activeApiKey = when (prefs.selectedProvider) {
                            Provider.GROQ -> prefs.groqApiKey
                            else -> prefs.customApiKey
                        }

                        val engine = MultiTierConversionEngine(
                            localEngine = localEngine,
                            aiProvider = activeAiProvider,
                            isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
                            apiKeyProvider = { activeApiKey }
                        )

                        val result = engine.convert(
                            ConversionRequest(
                                rawText = cleanText,
                                direction = currentDirection,
                                timeoutMs = 3500L
                            )
                        )

                        if (result is ConversionResult.Success && result.outputText.isNotBlank() && result.outputText != cleanText) {
                            showClipboardPreviewPill(result.outputText)
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        clipboard.addPrimaryClipChangedListener(clipboardListener)
    }

    private fun cleanWhatsAppCopiedText(input: String): String {
        val lines = input.lines()
        val cleanedLines = mutableListOf<String>()
        val waHeaderRegex = Regex("""^(\[\d{1,2}:\d{2}(?:\s*[apAP][mM])?,\s*\d{1,2}/\d{1,2}/\d{2,4}\]|\d{1,2}/\d{1,2}/\d{2,4},\s*\d{1,2}:\d{2}\s*-\s*)\s*[^:]+:\s*""")
        for (line in lines) {
            val stripped = line.replace(waHeaderRegex, "").trim()
            if (stripped.isNotBlank()) {
                cleanedLines.add(stripped)
            }
        }
        return cleanedLines.joinToString("\n")
    }

    private fun showClipboardPreviewPill(translatedText: String) {
        dismissClipboardPreviewPill()

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 120
        }

        val pillLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = createPillBackground()
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, (8 * resources.displayMetrics.density).toInt(), pad, (8 * resources.displayMetrics.density).toInt())
            elevation = 20f
        }

        val iconTv = TextView(this).apply {
            text = "⚡ "
            textSize = 14f
        }
        val textTv = TextView(this).apply {
            text = translatedText
            setTextColor(android.graphics.Color.WHITE)
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            maxWidth = (240 * resources.displayMetrics.density).toInt()
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        val copyActionBtn = TextView(this).apply {
            text = "  [Copy] "
            setTextColor(android.graphics.Color.parseColor("#14B8A6"))
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setOnClickListener {
                ClipboardHelper.copyToClipboard(this@FloatingBubbleService, translatedText)
                Toast.makeText(this@FloatingBubbleService, "Copied translation! ⚡", Toast.LENGTH_SHORT).show()
                dismissClipboardPreviewPill()
            }
        }

        val closeBtn = TextView(this).apply {
            text = " ✕"
            setTextColor(android.graphics.Color.parseColor("#94A3B8"))
            textSize = 14f
            setOnClickListener { dismissClipboardPreviewPill() }
        }

        pillLayout.addView(iconTv)
        pillLayout.addView(textTv)
        pillLayout.addView(copyActionBtn)
        pillLayout.addView(closeBtn)

        clipboardPillView = pillLayout
        windowManager.addView(pillLayout, params)

        // Auto-dismiss after 6 seconds
        serviceScope.launch {
            delay(6000)
            dismissClipboardPreviewPill()
        }
    }

    private fun dismissClipboardPreviewPill() {
        clipboardPillView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            clipboardPillView = null
        }
    }

    // --- ON-SCREEN TRANSLATION OVERLAY (FULL SCREEN TRANSLATE) ---
    private fun showScreenTranslationOverlay() {
        dismissScreenTranslationOverlay()

        val messages = BubbleAccessibilityService.instance?.readScreenChatMessages() ?: emptyList()
        if (messages.isEmpty()) {
            Toast.makeText(this, "No chat messages detected on screen. Tap inside chat!", Toast.LENGTH_SHORT).show()
            return
        }

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val screenParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        val rootOverlay = FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.parseColor("#44000000")) // Semi-transparent backdrop
            setOnClickListener {
                dismissScreenTranslationOverlay()
            }
        }

        // Top Control Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = createPopupBackground()
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, (8 * resources.displayMetrics.density).toInt(), pad, (8 * resources.displayMetrics.density).toInt())
            val lp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (50 * resources.displayMetrics.density).toInt()
                leftMargin = (16 * resources.displayMetrics.density).toInt()
                rightMargin = (16 * resources.displayMetrics.density).toInt()
            }
            layoutParams = lp
            elevation = 25f
        }

        val statusTv = TextView(this).apply {
            text = "⚡ Translating ${messages.size} chat messages..."
            setTextColor(android.graphics.Color.parseColor("#14B8A6"))
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val copyAllBtn = Button(this).apply {
            text = "📋 Copy All"
            textSize = 11f
            setBackgroundColor(android.graphics.Color.parseColor("#0F766E"))
            setTextColor(android.graphics.Color.WHITE)
            visibility = View.GONE
        }

        val closeBtn = TextView(this).apply {
            text = " ✕ "
            textSize = 18f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(16, 0, 8, 0)
            setOnClickListener { dismissScreenTranslationOverlay() }
        }

        topBar.addView(statusTv)
        topBar.addView(copyAllBtn)
        topBar.addView(closeBtn)
        rootOverlay.addView(topBar)

        val badgesContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        rootOverlay.addView(badgesContainer)

        screenOverlayView = rootOverlay
        windowManager.addView(rootOverlay, screenParams)

        // Batch translate all messages in one pass
        serviceScope.launch {
            val prefs = preferencesRepository.userPreferencesFlow.first()
            val activeAiProvider = getAiProvider(prefs.selectedProvider)
            val activeApiKey = when (prefs.selectedProvider) {
                Provider.GROQ -> prefs.groqApiKey
                else -> prefs.customApiKey
            }

            val engine = MultiTierConversionEngine(
                localEngine = localEngine,
                aiProvider = activeAiProvider,
                isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
                apiKeyProvider = { activeApiKey }
            )

            val rawTexts = messages.map { it.text }
            val translatedTexts = engine.convertBatch(rawTexts, currentDirection)

            statusTv.text = "⚡ Screen Translated (${messages.size} messages)"
            copyAllBtn.visibility = View.VISIBLE
            copyAllBtn.setOnClickListener {
                val fullConversation = translatedTexts.joinToString("\n\n")
                ClipboardHelper.copyToClipboard(this@FloatingBubbleService, fullConversation)
                Toast.makeText(this@FloatingBubbleService, "Copied entire translated chat! 📋", Toast.LENGTH_SHORT).show()
            }

            badgesContainer.removeAllViews()

            val screenWidth = resources.displayMetrics.widthPixels
            val screenHeight = resources.displayMetrics.heightPixels

            for (i in messages.indices) {
                val msg = messages[i]
                val translated = if (i < translatedTexts.size) translatedTexts[i] else msg.text
                if (translated.isBlank() || translated == msg.text) continue

                val badge = LinearLayout(this@FloatingBubbleService).apply {
                    orientation = LinearLayout.VERTICAL
                    background = createBadgeBackground()
                    val p = (8 * resources.displayMetrics.density).toInt()
                    setPadding(p, (4 * resources.displayMetrics.density).toInt(), p, (4 * resources.displayMetrics.density).toInt())
                    elevation = 20f

                    val bLp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                        // Position badge directly adjacent to message bubble
                        val targetX = if (msg.isOutgoing) {
                            (msg.bounds.right - (220 * resources.displayMetrics.density).toInt()).coerceAtLeast(20)
                        } else {
                            msg.bounds.left.coerceAtLeast(20)
                        }
                        val targetY = (msg.bounds.bottom + 4).coerceAtMost(screenHeight - 120)

                        leftMargin = targetX
                        topMargin = targetY
                    }
                    layoutParams = bLp

                    val transTv = TextView(this@FloatingBubbleService).apply {
                        text = "➔ $translated"
                        setTextColor(android.graphics.Color.WHITE)
                        textSize = 12f
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        maxWidth = (240 * resources.displayMetrics.density).toInt()
                    }
                    addView(transTv)

                    setOnClickListener {
                        ClipboardHelper.copyToClipboard(this@FloatingBubbleService, translated)
                        Toast.makeText(this@FloatingBubbleService, "Copied: $translated", Toast.LENGTH_SHORT).show()
                    }
                }
                badgesContainer.addView(badge)
            }
        }
    }

    private fun dismissScreenTranslationOverlay() {
        screenOverlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            screenOverlayView = null
        }
    }

    // --- POPUP MENU & CONVERSATION THREAD READER ---
    private fun expandTranslationPopup(bubbleX: Int, bubbleY: Int) {
        if (overlayPopupView != null) return

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val popupWidth = (340 * resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(
            popupWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (bubbleY - 100).coerceAtLeast(100)
        }

        val currentTypedText = BubbleAccessibilityService.instance?.getCurrentChatInputText() ?: ""
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = clipboard?.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
        val initialText = if (currentTypedText.isNotBlank()) currentTypedText else clipText
        val targetAppName = CHAT_APP_PACKAGES[currentForegroundPackage] ?: currentForegroundAppName

        val popupCard = createPopupView(initialText) { textToReplace ->
            // CRITICAL FIX: Dismiss popup first to restore window focus to WhatsApp!
            collapsePopup()
            serviceScope.launch {
                delay(80) // 80ms window focus restoration
                val replaced = BubbleAccessibilityService.instance?.replaceTargetAppText(textToReplace) ?: false
                if (replaced) {
                    vibrateBriefly()
                    Toast.makeText(this@FloatingBubbleService, "Replaced in $targetAppName! ⚡", Toast.LENGTH_SHORT).show()
                } else {
                    ClipboardHelper.copyToClipboard(this@FloatingBubbleService, textToReplace)
                    Toast.makeText(this@FloatingBubbleService, "Copied to clipboard! Ready to paste.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        overlayPopupView = popupCard
        windowManager.addView(popupCard, params)
    }

    private fun createPopupView(
        initialText: String,
        onReplaceAction: (String) -> Unit
    ): View {
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = createPopupBackground()
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            elevation = 20f
        }

        // Header Row
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            weightSum = 1f
        }
        val logoIv = ImageView(this).apply {
            setImageResource(R.drawable.manglish_logo)
            val logoSize = (26 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(logoSize, logoSize).apply {
                marginEnd = (8 * resources.displayMetrics.density).toInt()
            }
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        val titleTv = TextView(this).apply {
            text = "⚡ Bubble Hub"
            textSize = 15f
            setTextColor(android.graphics.Color.parseColor("#14B8A6"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 18f
            setTextColor(android.graphics.Color.parseColor("#94A3B8"))
            setPadding(16, 0, 0, 0)
            setOnClickListener { collapsePopup() }
        }
        headerRow.addView(logoIv)
        headerRow.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(closeBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        rootLayout.addView(headerRow)

        // Tab Selector Row: "✍️ Quick Translate" vs "💬 Conversation Reader"
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val m = (8 * resources.displayMetrics.density).toInt()
            setPadding(0, m, 0, m)
        }
        val tabInputBtn = Button(this).apply { text = "✍️ Quick Translate"; textSize = 11f }
        val tabReaderBtn = Button(this).apply { text = "💬 Chat Reader"; textSize = 11f }
        tabRow.addView(tabInputBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tabRow.addView(tabReaderBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        rootLayout.addView(tabRow)

        // Direction Toggle Bar
        val toggleBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val margin = (4 * resources.displayMetrics.density).toInt()
            setPadding(0, 0, 0, margin)
        }
        val btnAuto = Button(this).apply { text = "Auto"; textSize = 10f }
        val btnEnToMg = Button(this).apply { text = "EN ➔ MG"; textSize = 10f }
        val btnMgToEn = Button(this).apply { text = "MG ➔ EN"; textSize = 10f }

        fun updateToggleStyles() {
            val activeColor = android.graphics.Color.parseColor("#0F766E")
            val inactiveColor = android.graphics.Color.parseColor("#1E293B")
            btnAuto.setBackgroundColor(if (currentDirection == TranslationDirection.AUTO) activeColor else inactiveColor)
            btnEnToMg.setBackgroundColor(if (currentDirection == TranslationDirection.FORCE_ENGLISH_TO_MANGLISH) activeColor else inactiveColor)
            btnMgToEn.setBackgroundColor(if (currentDirection == TranslationDirection.FORCE_MANGLISH_TO_ENGLISH) activeColor else inactiveColor)
        }
        updateToggleStyles()

        toggleBar.addView(btnAuto, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        toggleBar.addView(btnEnToMg, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        toggleBar.addView(btnMgToEn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        rootLayout.addView(toggleBar)

        // CONTAINER 1: Quick Input Mode
        val quickInputContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val inputEt = EditText(this).apply {
            hint = "Type, paste, or tap bubble to auto-edit..."
            setHintTextColor(android.graphics.Color.parseColor("#64748B"))
            setTextColor(android.graphics.Color.WHITE)
            setText(initialText)
            textSize = 14f
            minLines = 2
            background = createInputBackground()
            val p = (8 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }

        val outputTv = TextView(this).apply {
            text = "Translation will appear here..."
            setTextColor(android.graphics.Color.parseColor("#F8FAFC"))
            textSize = 14f
            minLines = 2
            background = createOutputBackground()
            val p = (10 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }

        fun executeTranslation() {
            val text = inputEt.text.toString()
            if (text.isBlank()) {
                outputTv.text = ""
                return
            }

            outputTv.text = "Translating..."
            translationJob?.cancel()
            translationJob = serviceScope.launch {
                delay(250)
                val userPrefs = preferencesRepository.userPreferencesFlow.first()
                val activeAiProvider = getAiProvider(userPrefs.selectedProvider)
                val activeApiKey = when (userPrefs.selectedProvider) {
                    Provider.GROQ -> userPrefs.groqApiKey
                    else -> userPrefs.customApiKey
                }

                val engine = MultiTierConversionEngine(
                    localEngine = localEngine,
                    aiProvider = activeAiProvider,
                    isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
                    apiKeyProvider = { activeApiKey }
                )
                val useCase = ConvertTextUseCase(conversionEngine = engine)
                val result = useCase(
                    rawText = text,
                    direction = currentDirection,
                    preserveChatStyle = userPrefs.preserveChatPersonality,
                    allowAiFallback = userPrefs.isAiFallbackEnabled
                )
                outputTv.text = when (result) {
                    is ConversionResult.Success -> result.outputText
                    is ConversionResult.Failure -> {
                        if (result.errorMessage.isNotBlank()) "⚠️ ${result.errorMessage}"
                        else result.originalText
                    }
                }
            }
        }

        btnAuto.setOnClickListener { currentDirection = TranslationDirection.AUTO; updateToggleStyles(); executeTranslation() }
        btnEnToMg.setOnClickListener { currentDirection = TranslationDirection.FORCE_ENGLISH_TO_MANGLISH; updateToggleStyles(); executeTranslation() }
        btnMgToEn.setOnClickListener { currentDirection = TranslationDirection.FORCE_MANGLISH_TO_ENGLISH; updateToggleStyles(); executeTranslation() }

        quickInputContainer.addView(inputEt)
        val spacer = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, (8 * resources.displayMetrics.density).toInt()) }
        quickInputContainer.addView(spacer)
        quickInputContainer.addView(outputTv)

        val targetAppName = CHAT_APP_PACKAGES[currentForegroundPackage] ?: currentForegroundAppName
        val actionBtn = Button(this).apply {
            text = "⚡ Replace in $targetAppName"
            setBackgroundColor(android.graphics.Color.parseColor("#0F766E"))
            setTextColor(android.graphics.Color.WHITE)
            val m = (10 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = m
            }
            setOnClickListener {
                val output = outputTv.text.toString().removePrefix("⚠️ ")
                val textToApply = if (output.isNotBlank() && output != "Translating...") output else inputEt.text.toString()
                onReplaceAction(textToApply)
            }
        }
        quickInputContainer.addView(actionBtn)

        inputEt.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                executeTranslation()
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        // CONTAINER 2: Conversation Thread Reader Mode
        val conversationReaderContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }

        val readerActionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val pad = (4 * resources.displayMetrics.density).toInt()
            setPadding(0, pad, 0, pad)
        }

        val btnTranslateWholeScreen = Button(this).apply {
            text = "👁️ Overlay On Screen"
            textSize = 10f
            setBackgroundColor(android.graphics.Color.parseColor("#0F766E"))
            setTextColor(android.graphics.Color.WHITE)
            setOnClickListener {
                collapsePopup()
                showScreenTranslationOverlay()
            }
        }

        val btnRefreshReader = Button(this).apply {
            text = "🔄 Refresh"
            textSize = 10f
            setBackgroundColor(android.graphics.Color.parseColor("#1E293B"))
            setTextColor(android.graphics.Color.WHITE)
        }

        readerActionBar.addView(btnTranslateWholeScreen, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f))
        readerActionBar.addView(btnRefreshReader, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f))
        conversationReaderContainer.addView(readerActionBar)

        val readerScrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (240 * resources.displayMetrics.density).toInt())
        }
        val readerListLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        readerScrollView.addView(readerListLayout)
        conversationReaderContainer.addView(readerScrollView)

        fun loadConversationIntoReader() {
            readerListLayout.removeAllViews()
            val screenMessages = BubbleAccessibilityService.instance?.readScreenChatMessages() ?: emptyList()
            if (screenMessages.isEmpty()) {
                val emptyTv = TextView(this).apply {
                    text = "No chat messages detected on screen.\nMake sure WhatsApp or your chat app is open!"
                    setTextColor(android.graphics.Color.parseColor("#94A3B8"))
                    textSize = 12f
                    gravity = Gravity.CENTER
                    val p = (16 * resources.displayMetrics.density).toInt()
                    setPadding(p, p, p, p)
                }
                readerListLayout.addView(emptyTv)
                return
            }

            val loadingTv = TextView(this).apply {
                text = "⚡ Translating ${screenMessages.size} messages with fast batch AI..."
                setTextColor(android.graphics.Color.parseColor("#14B8A6"))
                textSize = 12f
                val p = (8 * resources.displayMetrics.density).toInt()
                setPadding(p, p, p, p)
            }
            readerListLayout.addView(loadingTv)

            serviceScope.launch {
                val prefs = preferencesRepository.userPreferencesFlow.first()
                val activeAiProvider = getAiProvider(prefs.selectedProvider)
                val activeApiKey = when (prefs.selectedProvider) {
                    Provider.GROQ -> prefs.groqApiKey
                    else -> prefs.customApiKey
                }

                val engine = MultiTierConversionEngine(
                    localEngine = localEngine,
                    aiProvider = activeAiProvider,
                    isNetworkOnlineProvider = { NetworkMonitor.isOnline(applicationContext) },
                    apiKeyProvider = { activeApiKey }
                )

                val rawTexts = screenMessages.map { it.text }
                val translatedTexts = engine.convertBatch(rawTexts, currentDirection)

                readerListLayout.removeAllViews()

                // Header with "Copy Entire Chat"
                val batchSummaryRow = LinearLayout(this@FloatingBubbleService).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val p = (4 * resources.displayMetrics.density).toInt()
                    setPadding(0, 0, 0, p)
                }
                val countTv = TextView(this@FloatingBubbleService).apply {
                    text = "${screenMessages.size} messages translated"
                    setTextColor(android.graphics.Color.parseColor("#14B8A6"))
                    textSize = 12f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val copyAllChatBtn = Button(this@FloatingBubbleService).apply {
                    text = "📋 Copy All"
                    textSize = 10f
                    setBackgroundColor(android.graphics.Color.parseColor("#0F766E"))
                    setTextColor(android.graphics.Color.WHITE)
                    setOnClickListener {
                        val formatted = translatedTexts.joinToString("\n\n")
                        ClipboardHelper.copyToClipboard(this@FloatingBubbleService, formatted)
                        Toast.makeText(this@FloatingBubbleService, "Copied entire translated chat! 📋", Toast.LENGTH_SHORT).show()
                    }
                }
                batchSummaryRow.addView(countTv)
                batchSummaryRow.addView(copyAllChatBtn)
                readerListLayout.addView(batchSummaryRow)

                for (idx in screenMessages.indices) {
                    val item = screenMessages[idx]
                    val trans = if (idx < translatedTexts.size) translatedTexts[idx] else item.text

                    val itemCard = LinearLayout(this@FloatingBubbleService).apply {
                        orientation = LinearLayout.VERTICAL
                        val p = (8 * resources.displayMetrics.density).toInt()
                        setPadding(p, p, p, p)
                        val m = (4 * resources.displayMetrics.density).toInt()
                        val clp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = m
                        }
                        layoutParams = clp
                        background = if (item.isOutgoing) createOutputBackground() else createInputBackground()
                    }

                    val prefix = if (item.isOutgoing) "📤 You:" else "📥 Them:"
                    val origTv = TextView(this@FloatingBubbleService).apply {
                        text = "$prefix ${item.text}"
                        textSize = 12f
                        setTextColor(android.graphics.Color.parseColor("#94A3B8"))
                    }
                    val transTv = TextView(this@FloatingBubbleService).apply {
                        text = "➔ $trans"
                        textSize = 13f
                        setTextColor(android.graphics.Color.WHITE)
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                    }

                    val cardBtnRow = LinearLayout(this@FloatingBubbleService).apply {
                        orientation = LinearLayout.HORIZONTAL
                        val cp = Button(this@FloatingBubbleService).apply {
                            text = "Copy"
                            textSize = 9f
                            setBackgroundColor(android.graphics.Color.parseColor("#0F766E"))
                            setTextColor(android.graphics.Color.WHITE)
                            setOnClickListener {
                                ClipboardHelper.copyToClipboard(this@FloatingBubbleService, trans)
                                Toast.makeText(this@FloatingBubbleService, "Copied!", Toast.LENGTH_SHORT).show()
                            }
                        }
                        val use = Button(this@FloatingBubbleService).apply {
                            text = "Use in Input"
                            textSize = 9f
                            setBackgroundColor(android.graphics.Color.parseColor("#334155"))
                            setTextColor(android.graphics.Color.WHITE)
                            setOnClickListener {
                                tabInputBtn.performClick()
                                inputEt.setText(trans)
                            }
                        }
                        addView(cp)
                        addView(use)
                    }

                    itemCard.addView(origTv)
                    itemCard.addView(transTv)
                    itemCard.addView(cardBtnRow)
                    readerListLayout.addView(itemCard)
                }
            }
        }

        btnRefreshReader.setOnClickListener {
            loadConversationIntoReader()
        }

        fun switchTabs(isInputTab: Boolean) {
            val activeColor = android.graphics.Color.parseColor("#0F766E")
            val inactiveColor = android.graphics.Color.parseColor("#1E293B")
            if (isInputTab) {
                tabInputBtn.setBackgroundColor(activeColor)
                tabReaderBtn.setBackgroundColor(inactiveColor)
                quickInputContainer.visibility = View.VISIBLE
                conversationReaderContainer.visibility = View.GONE
            } else {
                tabInputBtn.setBackgroundColor(inactiveColor)
                tabReaderBtn.setBackgroundColor(activeColor)
                quickInputContainer.visibility = View.GONE
                conversationReaderContainer.visibility = View.VISIBLE
                loadConversationIntoReader()
            }
        }

        tabInputBtn.setOnClickListener { switchTabs(true) }
        tabReaderBtn.setOnClickListener { switchTabs(false) }
        switchTabs(true)

        rootLayout.addView(quickInputContainer)
        rootLayout.addView(conversationReaderContainer)

        executeTranslation()
        return rootLayout
    }

    private fun collapsePopup() {
        overlayPopupView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            overlayPopupView = null
        }
    }

    private fun createBubbleBackground(): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(android.graphics.Color.parseColor("#0F766E"))
            setStroke((2 * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#14B8A6"))
        }
    }

    private fun createPopupBackground(): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 20 * resources.displayMetrics.density
            setColor(android.graphics.Color.parseColor("#111827"))
            setStroke((1 * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#1E293B"))
        }
    }

    private fun createInputBackground(): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 10 * resources.displayMetrics.density
            setColor(android.graphics.Color.parseColor("#0A0E17"))
            setStroke((1 * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#334155"))
        }
    }

    private fun createOutputBackground(): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 10 * resources.displayMetrics.density
            setColor(android.graphics.Color.parseColor("#0A0E17"))
            setStroke((1 * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#14B8A6"))
        }
    }

    private fun createPillBackground(): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 24 * resources.displayMetrics.density
            setColor(android.graphics.Color.parseColor("#0F172A"))
            setStroke((1.5f * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#14B8A6"))
        }
    }

    private fun createBadgeBackground(): android.graphics.drawable.GradientDrawable {
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 12 * resources.displayMetrics.density
            setColor(android.graphics.Color.parseColor("#E60F172A"))
            setStroke((1.2f * resources.displayMetrics.density).toInt(), android.graphics.Color.parseColor("#14B8A6"))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        smartPillJob?.cancel()
        foregroundWatcherJob?.cancel()
        translationJob?.cancel()

        clipboardListener?.let {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.removePrimaryClipChangedListener(it)
        }

        bubbleView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        overlayPopupView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        screenOverlayView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        clipboardPillView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
    }
}
