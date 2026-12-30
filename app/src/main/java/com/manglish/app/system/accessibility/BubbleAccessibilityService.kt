package com.manglish.app.system.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.manglish.app.system.qs.BubbleTileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatScreenContext(
    val packageName: String = "",
    val appKey: String = "",
    val appName: String = "",
    val isInActiveChat: Boolean = false,
    val inputText: String = "",
    val activeChatTitle: String = "",
    val updatedAtMs: Long = 0L
)

data class ScreenChatMessage(
    val text: String,
    val bounds: Rect,
    val isOutgoing: Boolean,
    val sender: String? = null
)

data class SelectedChatMessage(
    val packageName: String,
    val text: String,
    val bounds: Rect,
    val isOutgoing: Boolean,
    val sender: String? = null,
    val selectedAtMs: Long = System.currentTimeMillis()
)

class BubbleAccessibilityService : AccessibilityService() {

    companion object {
        const val CLIPBOARD_LABEL_AUTO_EDIT = "BubbleAutoEdit"
        private const val CONTENT_CHANGE_THROTTLE_MS = 350L
        private const val WINDOW_STATE_DEBOUNCE_MS = 60L
        private const val MAX_DIAG_LOGS = 100

        @Volatile
        var instance: BubbleAccessibilityService? = null
            private set

        val isRunning: Boolean
            get() = instance != null

        private val _chatContextFlow = MutableStateFlow(ChatScreenContext())
        val chatContextFlow: StateFlow<ChatScreenContext> = _chatContextFlow.asStateFlow()

        private val _selectedMessageFlow = MutableStateFlow<SelectedChatMessage?>(null)
        val selectedMessageFlow: StateFlow<SelectedChatMessage?> = _selectedMessageFlow.asStateFlow()

        private val _diagnosticLogsFlow = MutableStateFlow<List<String>>(emptyList())
        val diagnosticLogsFlow: StateFlow<List<String>> = _diagnosticLogsFlow.asStateFlow()

        val SUPPORTED_CHAT_PACKAGES = setOf(
            "com.instagram.android",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.thunderdog.challegram",
            "org.telegram.plus",
            "com.facebook.orca",
            "com.facebook.mlite",
            "org.thoughtcrime.securesms",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging"
        )

        private val WHATSAPP_COMPOSER_IDS = listOf(
            "com.whatsapp:id/entry",
            "com.whatsapp.w4b:id/entry"
        )

        private val WHATSAPP_SENDER_NAME_IDS = listOf(
            "com.whatsapp:id/name_in_group_tv",
            "com.whatsapp.w4b:id/name_in_group_tv"
        )

        private val CHAT_TITLE_IDS = mapOf(
            "whatsapp" to listOf(
                "com.whatsapp:id/conversation_contact_name",
                "com.whatsapp.w4b:id/conversation_contact_name"
            ),
            "instagram" to listOf(
                "com.instagram.android:id/thread_title",
                "com.instagram.android:id/header_title"
            ),
            "telegram" to listOf(
                "org.telegram.messenger:id/chat_title",
                "org.thunderdog.challegram:id/chat_title"
            ),
            "signal" to listOf(
                "org.thoughtcrime.securesms:id/title",
                "org.thoughtcrime.securesms:id/conversation_title_view"
            ),
            "messages" to listOf(
                "com.google.android.apps.messaging:id/conversation_title",
                "com.samsung.android.messaging:id/conversation_title"
            )
        )

        private val CHAT_HEADER_IDS = mapOf(
            "com.whatsapp" to listOf(
                "com.whatsapp:id/toolbar",
                "com.whatsapp:id/conversation_contact",
                "com.whatsapp:id/conversation_contact_name",
                "com.whatsapp:id/conversation_contact_status",
                "com.whatsapp:id/action_bar",
                "com.whatsapp:id/header"
            ),
            "com.whatsapp.w4b" to listOf(
                "com.whatsapp.w4b:id/toolbar",
                "com.whatsapp.w4b:id/conversation_contact",
                "com.whatsapp.w4b:id/conversation_contact_name",
                "com.whatsapp.w4b:id/conversation_contact_status",
                "com.whatsapp.w4b:id/action_bar",
                "com.whatsapp.w4b:id/header"
            ),
            "com.instagram.android" to listOf(
                "com.instagram.android:id/header_container",
                "com.instagram.android:id/action_bar_container",
                "com.instagram.android:id/thread_title",
                "com.instagram.android:id/thread_subtitle"
            ),
            "org.telegram.messenger" to listOf(
                "org.telegram.messenger:id/action_bar",
                "org.telegram.messenger:id/toolbar"
            ),
            "org.thoughtcrime.securesms" to listOf(
                "org.thoughtcrime.securesms:id/toolbar",
                "org.thoughtcrime.securesms:id/conversation_title_view"
            ),
            "com.google.android.apps.messaging" to listOf(
                "com.google.android.apps.messaging:id/toolbar",
                "com.google.android.apps.messaging:id/top_app_bar"
            )
        )

        private val WHATSAPP_HOME_TAB_IDS = listOf(
            "com.whatsapp:id/tabs",
            "com.whatsapp.w4b:id/tabs",
            "com.whatsapp:id/tab",
            "com.whatsapp.w4b:id/tab"
        )

        private val INSTAGRAM_REELS_IDS = listOf(
            "com.instagram.android:id/clips_viewer_view_pager",
            "com.instagram.android:id/clips_video_container",
            "com.instagram.android:id/clips_media_component"
        )

        private val INSTAGRAM_TAB_BAR_IDS = listOf(
            "com.instagram.android:id/tab_bar"
        )

        private val INSTAGRAM_COMPOSER_IDS = listOf(
            "com.instagram.android:id/row_thread_composer_edittext",
            "com.instagram.android:id/message_composer_edittext"
        )

        private val OTHER_COMPOSER_IDS = listOf(
            "org.telegram.messenger:id/chat_activity_edit_text",
            "com.facebook.orca:id/composer_text_tab",
            "org.thoughtcrime.securesms:id/embedded_text_editor",
            "com.google.android.apps.messaging:id/compose_message_text",
            "com.samsung.android.messaging:id/message_edit_text"
        )

        private val KNOWN_MESSAGE_TEXT_IDS = mapOf(
            "com.whatsapp" to listOf(
                "com.whatsapp:id/message_text"
            ),
            "com.whatsapp.w4b" to listOf(
                "com.whatsapp.w4b:id/message_text"
            ),
            "com.instagram.android" to listOf(
                "com.instagram.android:id/direct_text_message_text_view",
                "com.instagram.android:id/message_text"
            ),
            "org.telegram.messenger" to listOf(
                "org.telegram.messenger:id/message_text"
            ),
            "org.thoughtcrime.securesms" to listOf(
                "org.thoughtcrime.securesms:id/conversation_item_body"
            ),
            "com.google.android.apps.messaging" to listOf(
                "com.google.android.apps.messaging:id/message_text"
            ),
            "com.samsung.android.messaging" to listOf(
                "com.samsung.android.messaging:id/message_text"
            ),
            "com.facebook.orca" to listOf(
                "com.facebook.orca:id/message_text"
            )
        )

        private val SELECTION_ACTION_MODE_IDS = listOf(
            "com.whatsapp:id/action_mode_bar",
            "com.whatsapp.w4b:id/action_mode_bar",
            "com.whatsapp:id/menuitem_delete",
            "com.whatsapp:id/menuitem_forward",
            "com.whatsapp:id/menuitem_star",
            "com.whatsapp:id/menuitem_reply",
            "com.whatsapp.w4b:id/menuitem_delete",
            "com.whatsapp.w4b:id/menuitem_forward",
            "com.whatsapp:id/reactions_tray",
            "com.whatsapp.w4b:id/reactions_tray"
        )

        private val logLock = Any()
        private val logBuffer = ArrayDeque<String>(MAX_DIAG_LOGS + 1)
        private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

        fun appendDiagnostic(line: String) {
            val stamp = synchronized(timeFormat) { timeFormat.format(Date()) }
            val entry = "$stamp $line"
            val snapshot = synchronized(logLock) {
                if (logBuffer.lastOrNull()?.substringAfter(" ") == line) {
                    return
                }
                if (logBuffer.size >= MAX_DIAG_LOGS) {
                    logBuffer.removeFirst()
                }
                logBuffer.addLast(entry)
                logBuffer.toList()
            }
            _diagnosticLogsFlow.value = snapshot
        }

        fun clearDiagnostics() {
            synchronized(logLock) {
                logBuffer.clear()
            }
            _diagnosticLogsFlow.value = emptyList()
        }

        fun isAccessibilityPermissionGranted(context: Context): Boolean {
            val expected = ComponentName(context, BubbleAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val entry = splitter.next()
                val parsed = ComponentName.unflattenFromString(entry)
                if (parsed == expected) {
                    return true
                }
                if (entry.equals(expected.flattenToString(), ignoreCase = true) ||
                    entry.equals(expected.flattenToShortString(), ignoreCase = true)
                ) {
                    return true
                }
            }
            return false
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastContentEvalMs = 0L
    private var pendingEvalRunnable: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        appendDiagnostic("[sys] a11y connected")
        BubbleTileService.requestListeningState(applicationContext)
        evaluateChatContext()
    }

    fun isChatPackage(pkg: String): Boolean {
        return ChatScreenClassifier.appKeyForPackage(pkg) != null
    }

    private fun isKeyboardPackage(pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.US)
        return lower.contains("inputmethod") ||
            lower.contains("gboard") ||
            lower.contains("honeyboard") ||
            lower.contains("swiftkey") ||
            lower.contains("latin") ||
            lower.contains("keyboard")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // Ignore our own overlays and SystemUI so opening our popup/shade never clears chat state
        if (pkg == packageName || pkg == "com.android.systemui") {
            return
        }

        val isChat = isChatPackage(pkg)
        val isIme = isKeyboardPackage(pkg)

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                if (!isChat) return
                _selectedMessageFlow.value = null
                val source = event.source ?: return
                if (source.isEditable) {
                    val text = extractSafeInputText(source)
                    val current = _chatContextFlow.value
                    val appKey = ChatScreenClassifier.appKeyForPackage(pkg) ?: ""
                    val appName = ChatScreenClassifier.appNameForPackage(pkg)
                    if (current.packageName == pkg && current.isInActiveChat) {
                        emitContext(
                            current.copy(
                                inputText = text,
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                    } else {
                        // Quick composer verification before emitting
                        val signal = buildEditableSignal(source)
                        if (ChatScreenClassifier.isComposerNode(pkg, signal)) {
                            emitContext(
                                ChatScreenContext(
                                    packageName = pkg,
                                    appKey = appKey,
                                    appName = appName,
                                    isInActiveChat = true,
                                    inputText = text,
                                    activeChatTitle = current.activeChatTitle.takeIf { current.packageName == pkg } ?: "",
                                    updatedAtMs = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                }
            }

            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                if (!isChat) return
                val cur = _chatContextFlow.value
                if (cur.isInActiveChat) {
                    val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
                    val chatRoot = findChatApplicationWindow()?.second
                    val headerBottom = if (chatRoot != null) {
                        computeChatHeaderBottom(pkg, chatRoot, screenHeight)
                    } else {
                        defaultHeaderBottomPx()
                    }
                    val composerTop = if (chatRoot != null) {
                        computeComposerTop(pkg, chatRoot, headerBottom, screenHeight)
                    } else {
                        screenHeight
                    }
                    val selected = event.source?.let {
                        extractMessageFromNode(
                            node = it,
                            pkg = pkg,
                            activeTitle = cur.activeChatTitle,
                            headerBottom = headerBottom,
                            composerTop = composerTop
                        )
                    }
                    if (selected != null) {
                        _selectedMessageFlow.value = selected
                        appendDiagnostic("[sel] long-click ${selected.text.length}ch")
                    }
                    scheduleContextEval(140L)
                }
            }

            AccessibilityEvent.TYPE_VIEW_SELECTED,
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if (!isChat) return
                scheduleContextEval(120L)
            }

            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                if (!isChat) return
                val source = event.source ?: return
                if (source.isEditable) {
                    scheduleContextEval(WINDOW_STATE_DEBOUNCE_MS)
                }
            }

            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (isIme) {
                    // Keyboard popped up — evaluate underlying chat window cleanly
                    scheduleContextEval(WINDOW_STATE_DEBOUNCE_MS)
                } else {
                    scheduleContextEval(WINDOW_STATE_DEBOUNCE_MS)
                }
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (!isChat && !isIme) return
                val now = SystemClock.uptimeMillis()
                if (now - lastContentEvalMs < CONTENT_CHANGE_THROTTLE_MS) {
                    return
                }
                lastContentEvalMs = now
                evaluateChatContext()
            }
        }
    }

    private fun scheduleContextEval(delayMs: Long) {
        pendingEvalRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            pendingEvalRunnable = null
            evaluateChatContext()
        }
        pendingEvalRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun findTopApplicationWindow(): Pair<String, AccessibilityNodeInfo>? {
        try {
            val allWindows = windows
            // Prefer the highest-layer non-self TYPE_APPLICATION window
            val sorted = allWindows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }

            for (window in sorted) {
                val root = window.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (pkg == packageName || pkg == "com.android.systemui" || isKeyboardPackage(pkg)) {
                    continue
                }
                return pkg to root
            }
        } catch (_: Exception) {}

        val activeRoot = rootInActiveWindow ?: return null
        val pkg = activeRoot.packageName?.toString() ?: return null
        if (pkg == packageName || pkg == "com.android.systemui" || isKeyboardPackage(pkg)) {
            return null
        }
        return pkg to activeRoot
    }

    private fun findChatApplicationWindow(): Pair<String, AccessibilityNodeInfo>? {
        try {
            val sorted = windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }

            for (window in sorted) {
                val root = window.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (isChatPackage(pkg)) {
                    return pkg to root
                }
            }
        } catch (_: Exception) {}

        val activeRoot = rootInActiveWindow ?: return null
        val pkg = activeRoot.packageName?.toString() ?: return null
        return if (isChatPackage(pkg)) pkg to activeRoot else null
    }

    private fun evaluateChatContext() {
        try {
            val top = findTopApplicationWindow()
            if (top == null) {
                return
            }
            val (pkg, root) = top
            val appKey = ChatScreenClassifier.appKeyForPackage(pkg)
            if (appKey == null) {
                _selectedMessageFlow.value = null
                val cur = _chatContextFlow.value
                if (cur.packageName != pkg || cur.isInActiveChat) {
                    emitContext(
                        ChatScreenContext(
                            packageName = pkg,
                            appKey = "",
                            appName = "",
                            isInActiveChat = false,
                            inputText = "",
                            activeChatTitle = "",
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    appendDiagnostic("[nav] non-chat $pkg")
                }
                return
            }

            val appName = ChatScreenClassifier.appNameForPackage(pkg)
            val editableNodes = mutableListOf<AccessibilityNodeInfo>()
            var hasInstagramReels = false
            var hasInstagramTabBar = false
            var hasWhatsAppHomeTabs = false
            var chatTitle = ""

            when (appKey) {
                "whatsapp" -> {
                    for (id in WHATSAPP_COMPOSER_IDS) {
                        val found = root.findAccessibilityNodeInfosByViewId(id)
                        if (!found.isNullOrEmpty()) {
                            editableNodes.addAll(found.filter { it.isEditable })
                        }
                    }
                    if (editableNodes.isEmpty()) {
                        hasWhatsAppHomeTabs = WHATSAPP_HOME_TAB_IDS.any { id ->
                            !root.findAccessibilityNodeInfosByViewId(id).isNullOrEmpty()
                        }
                    }
                }

                "instagram" -> {
                    hasInstagramReels = INSTAGRAM_REELS_IDS.any { id ->
                        !root.findAccessibilityNodeInfosByViewId(id).isNullOrEmpty()
                    }
                    hasInstagramTabBar = INSTAGRAM_TAB_BAR_IDS.any { id ->
                        !root.findAccessibilityNodeInfosByViewId(id).isNullOrEmpty()
                    }
                    if (!hasInstagramReels && !hasInstagramTabBar) {
                        for (id in INSTAGRAM_COMPOSER_IDS) {
                            val found = root.findAccessibilityNodeInfosByViewId(id)
                            if (!found.isNullOrEmpty()) {
                                editableNodes.addAll(found.filter { it.isEditable })
                            }
                        }
                        if (editableNodes.isEmpty()) {
                            collectEditableNodesBounded(root, editableNodes, maxDepth = 12, maxNodes = 180)
                        }
                    }
                }

                else -> {
                    for (id in OTHER_COMPOSER_IDS) {
                        val found = root.findAccessibilityNodeInfosByViewId(id)
                        if (!found.isNullOrEmpty()) {
                            editableNodes.addAll(found.filter { it.isEditable })
                        }
                    }
                    if (editableNodes.isEmpty()) {
                        collectEditableNodesBounded(root, editableNodes, maxDepth = 12, maxNodes = 180)
                    }
                }
            }

            for (titleId in CHAT_TITLE_IDS[appKey].orEmpty()) {
                val titleNodes = root.findAccessibilityNodeInfosByViewId(titleId)
                val title = titleNodes?.firstOrNull()?.text?.toString()?.trim()
                if (!title.isNullOrBlank()) {
                    chatTitle = title
                    break
                }
            }

            val signals = ScreenSignals(
                packageName = pkg,
                editableNodes = editableNodes.map { buildEditableSignal(it) },
                hasInstagramReelsMarkers = hasInstagramReels,
                hasInstagramTabBar = hasInstagramTabBar,
                hasWhatsAppHomeTabs = hasWhatsAppHomeTabs
            )

            val inChat = ChatScreenClassifier.isInActiveChat(signals)
            val composerNode = if (inChat) {
                editableNodes.firstOrNull { ChatScreenClassifier.isComposerNode(pkg, buildEditableSignal(it)) }
            } else {
                null
            }
            val safeText = composerNode?.let { extractSafeInputText(it) } ?: ""

            val prev = _chatContextFlow.value
            val changed = prev.packageName != pkg ||
                prev.isInActiveChat != inChat ||
                prev.inputText != safeText ||
                prev.activeChatTitle != chatTitle

            if (changed) {
                emitContext(
                    ChatScreenContext(
                        packageName = pkg,
                        appKey = appKey,
                        appName = appName,
                        isInActiveChat = inChat,
                        inputText = safeText,
                        activeChatTitle = chatTitle,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                val titlePart = if (chatTitle.isNotBlank()) " '$chatTitle'" else ""
                val extra = when {
                    hasInstagramReels -> " reels=true"
                    hasInstagramTabBar -> " tabbar=true"
                    hasWhatsAppHomeTabs && !inChat -> " home=true"
                    else -> ""
                }
                appendDiagnostic("[$appKey] chat=$inChat$titlePart in=${safeText.length}ch$extra")
            }

            // Track held / selected message state while inside an active chat
            if (!inChat) {
                _selectedMessageFlow.value = null
            } else {
                val nowMs = System.currentTimeMillis()
                val actionModeActive = isSelectionActionModeActive(pkg, root)
                if (actionModeActive) {
                    val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
                    val headerBottom = computeChatHeaderBottom(pkg, root, screenHeight)
                    val composerTop = computeComposerTop(pkg, root, headerBottom, screenHeight)
                    val foundSel = findSelectedMessageInWindow(
                        pkg = pkg,
                        root = root,
                        activeTitle = chatTitle,
                        headerBottom = headerBottom,
                        composerTop = composerTop
                    )
                    if (foundSel != null) {
                        _selectedMessageFlow.value = foundSel
                    } else {
                        val existing = _selectedMessageFlow.value
                        if (existing == null || existing.packageName != pkg || (nowMs - existing.selectedAtMs) > 15_000L) {
                            _selectedMessageFlow.value = null
                        }
                    }
                } else {
                    val existing = _selectedMessageFlow.value
                    // Allow a brief window while WhatsApp's action bar animates in after a long-click
                    if (existing != null && (existing.packageName != pkg || (nowMs - existing.selectedAtMs) > 450L)) {
                        _selectedMessageFlow.value = null
                    }
                }
            }
        } catch (e: Exception) {
            appendDiagnostic("[err] eval: ${e.javaClass.simpleName}")
        }
    }

    private fun emitContext(ctx: ChatScreenContext) {
        _chatContextFlow.value = ctx
    }

    private fun buildEditableSignal(node: AccessibilityNodeInfo): EditableNodeSignal {
        val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1).toFloat()
        val rect = Rect()
        try {
            node.getBoundsInScreen(rect)
        } catch (_: Exception) {}
        val hintOrText = try {
            val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                node.hintText?.toString()
            } else {
                null
            }
            hint ?: node.text?.toString() ?: ""
        } catch (_: Exception) {
            ""
        }
        return EditableNodeSignal(
            viewId = try { node.viewIdResourceName ?: "" } catch (_: Exception) { "" },
            className = try { node.className?.toString() ?: "" } catch (_: Exception) { "" },
            topFraction = (rect.top / screenHeight).coerceIn(0f, 1f),
            bottomFraction = (rect.bottom / screenHeight).coerceIn(0f, 1f),
            isEditable = try { node.isEditable } catch (_: Exception) { false },
            hintOrText = hintOrText
        )
    }

    private fun extractSafeInputText(node: AccessibilityNodeInfo): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText) {
                return ""
            }
            val raw = node.text?.toString()?.trim() ?: ""
            if (raw.isEmpty()) return ""

            if (ChatScreenClassifier.isPlaceholderOrHint(raw)) {
                return ""
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val hint = node.hintText?.toString()?.trim()
                if (!hint.isNullOrEmpty() && raw.equals(hint, ignoreCase = true)) {
                    return ""
                }
            }
            raw
        } catch (_: Exception) {
            ""
        }
    }

    private fun collectEditableNodesBounded(
        node: AccessibilityNodeInfo?,
        out: MutableList<AccessibilityNodeInfo>,
        maxDepth: Int,
        maxNodes: Int
    ) {
        if (node == null) return
        val visited = intArrayOf(0)
        fun walk(curr: AccessibilityNodeInfo, depth: Int) {
            if (depth > maxDepth || visited[0] >= maxNodes) return
            visited[0]++
            try {
                if (curr.isEditable) {
                    out.add(curr)
                    if (out.size >= 6) return
                }
                val count = curr.childCount
                for (i in 0 until count) {
                    val child = curr.getChild(i) ?: continue
                    walk(child, depth + 1)
                    if (visited[0] >= maxNodes || out.size >= 6) return
                }
            } catch (_: Exception) {}
        }
        walk(node, 0)
    }

    fun findActiveChatInputNode(): AccessibilityNodeInfo? {
        val chatWindow = findChatApplicationWindow() ?: return null
        val (pkg, root) = chatWindow
        val candidates = mutableListOf<AccessibilityNodeInfo>()

        val ids = when (pkg) {
            "com.whatsapp", "com.whatsapp.w4b" -> WHATSAPP_COMPOSER_IDS
            "com.instagram.android" -> INSTAGRAM_COMPOSER_IDS
            else -> OTHER_COMPOSER_IDS
        }

        try {
            for (id in ids) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                if (!nodes.isNullOrEmpty()) {
                    candidates.addAll(nodes.filter { it.isEditable })
                }
            }
        } catch (_: Exception) {}

        candidates.firstOrNull { ChatScreenClassifier.isComposerNode(pkg, buildEditableSignal(it)) }?.let {
            return it
        }

        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable &&
                ChatScreenClassifier.isComposerNode(pkg, buildEditableSignal(focused))
            ) {
                return focused
            }
        } catch (_: Exception) {}

        val fallback = mutableListOf<AccessibilityNodeInfo>()
        collectEditableNodesBounded(root, fallback, maxDepth = 14, maxNodes = 220)
        return fallback.firstOrNull { ChatScreenClassifier.isComposerNode(pkg, buildEditableSignal(it)) }
    }

    /**
     * Reads whatever real (non-hint) text is currently typed inside the host chat input field.
     */
    fun getCurrentChatInputText(): String {
        val node = findActiveChatInputNode() ?: return ""
        return extractSafeInputText(node)
    }

    /**
     * Replaces the text inside the chat app's input field in-place.
     * Only touches the clipboard when falling back to ACTION_PASTE, using CLIPBOARD_LABEL_AUTO_EDIT
     * so our clipboard sniffer ignores it.
     */
    fun replaceTargetAppText(newText: String): Boolean {
        val node = findActiveChatInputNode()
        if (node == null) {
            appendDiagnostic("[err] replace: no composer node")
            return false
        }

        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

            // Method A: Direct ACTION_SET_TEXT (no clipboard clobber!)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            val setOk = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (setOk) {
                try { node.refresh() } catch (_: Exception) {}
                val after = try { node.text?.toString()?.trim() } catch (_: Exception) { null }
                if (after == null || after == newText.trim() || after.isNotEmpty()) {
                    appendDiagnostic("[edit] ACTION_SET_TEXT ok (${newText.length}ch)")
                    return true
                }
            }

            // Method B: Select all + ACTION_PASTE via tagged clipboard entry
            try {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = ClipData.newPlainText(CLIPBOARD_LABEL_AUTO_EDIT, newText)
                clipboard?.setPrimaryClip(clip)
            } catch (_: Exception) {}

            val currentLen = try { node.text?.length ?: 0 } catch (_: Exception) { 0 }
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, currentLen)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            val pasteOk = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            appendDiagnostic("[edit] ACTION_PASTE ok=$pasteOk (${newText.length}ch)")
            pasteOk
        } catch (e: Exception) {
            appendDiagnostic("[err] replace: ${e.javaClass.simpleName}")
            false
        }
    }

    private fun extractSenderForMessageNode(
        node: AccessibilityNodeInfo,
        pkg: String
    ): String? {
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return null
        return try {
            var parent: AccessibilityNodeInfo? = node.parent
            var levels = 0
            while (parent != null && levels < 3) {
                val cls = parent.className?.toString().orEmpty()
                if (cls.contains("RecyclerView", ignoreCase = true) ||
                    cls.contains("ListView", ignoreCase = true)
                ) {
                    break
                }
                for (senderId in WHATSAPP_SENDER_NAME_IDS) {
                    val found = parent.findAccessibilityNodeInfosByViewId(senderId) ?: continue
                    for (candidate in found) {
                        val viewId = candidate.viewIdResourceName.orEmpty()
                        if (viewId.contains("quoted", ignoreCase = true)) continue
                        val parentId = candidate.parent?.viewIdResourceName.orEmpty()
                        if (parentId.contains("quoted", ignoreCase = true)) continue
                        val text = candidate.text?.toString()?.trim()
                        if (!text.isNullOrBlank() && text.length in 1..40) {
                            return text
                        }
                    }
                }
                parent = parent.parent
                levels++
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun statusBarHeightPx(): Int {
        val density = resources.displayMetrics.density
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else (36 * density).toInt()
    }

    private fun defaultHeaderBottomPx(): Int {
        val density = resources.displayMetrics.density
        return statusBarHeightPx() + (64 * density).toInt()
    }

    private fun computeChatHeaderBottom(
        pkg: String,
        root: AccessibilityNodeInfo,
        screenHeight: Int
    ): Int {
        val density = resources.displayMetrics.density
        val statusBarPx = statusBarHeightPx()
        var headerBottom = defaultHeaderBottomPx()
        val maxHeaderBottom = (screenHeight * 0.24f).toInt().coerceAtLeast(headerBottom)
        val headerIds = CHAT_HEADER_IDS[pkg] ?: return headerBottom
        val bounds = Rect()
        try {
            for (id in headerIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(id) ?: continue
                for (node in nodes) {
                    node.getBoundsInScreen(bounds)
                    if (bounds.bottom in statusBarPx..maxHeaderBottom) {
                        headerBottom = maxOf(headerBottom, bounds.bottom + (4 * density).toInt())
                    }
                }
            }
        } catch (_: Exception) {}
        return headerBottom.coerceAtMost(maxHeaderBottom)
    }

    private fun computeComposerTop(
        pkg: String,
        root: AccessibilityNodeInfo,
        headerBottom: Int,
        screenHeight: Int
    ): Int {
        val composerBounds = Rect()
        var composerTop = screenHeight
        try {
            val composerIds = when (pkg) {
                "com.whatsapp", "com.whatsapp.w4b" -> WHATSAPP_COMPOSER_IDS
                "com.instagram.android" -> INSTAGRAM_COMPOSER_IDS
                else -> OTHER_COMPOSER_IDS
            }
            for (id in composerIds) {
                val found = root.findAccessibilityNodeInfosByViewId(id)
                val first = found?.firstOrNull()
                if (first != null) {
                    first.getBoundsInScreen(composerBounds)
                    if (composerBounds.top in headerBottom until screenHeight) {
                        composerTop = composerBounds.top
                        break
                    }
                }
            }
        } catch (_: Exception) {}
        return composerTop
    }

    /**
     * Reads visible chat messages from the underlying chat window even when an overlay covers it.
     */
    fun readScreenChatMessages(): List<ScreenChatMessage> {
        val chatWindow = findChatApplicationWindow()
        if (chatWindow == null) {
            appendDiagnostic("[scan] no chat window")
            return emptyList()
        }

        val (pkg, root) = chatWindow
        val screenWidth = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val screenHeight = resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val headerBottom = computeChatHeaderBottom(pkg, root, screenHeight)
        val activeTitle = _chatContextFlow.value.activeChatTitle.trim()

        // Find composer top bound so we never pick up draft input or bottom toolbar labels
        val composerTop = computeComposerTop(pkg, root, headerBottom, screenHeight)

        val extracted = mutableListOf<ScreenChatMessage>()

        // Strategy 1: Direct view-ID lookup (works reliably even behind our overlay!)
        val knownIds = KNOWN_MESSAGE_TEXT_IDS[pkg]
        if (!knownIds.isNullOrEmpty()) {
            try {
                for (id in knownIds) {
                    val nodes = root.findAccessibilityNodeInfosByViewId(id) ?: continue
                    for (node in nodes) {
                        val text = node.text?.toString()?.trim() ?: continue
                        if (text.length < 2 || ChatScreenClassifier.isIgnoredMessageText(text)) continue
                        if (activeTitle.isNotEmpty() && text.equals(activeTitle, ignoreCase = true)) continue
                        if (isInsideExcludedContainer(node, isKnownMessageTextId = true)) continue
                        val bounds = Rect()
                        node.getBoundsInScreen(bounds)
                        if (!bounds.isEmpty &&
                            bounds.width() > 20 &&
                            bounds.height() > 14 &&
                            bounds.top < screenHeight &&
                            ChatScreenClassifier.isWithinChatMessageViewport(
                                top = bounds.top,
                                bottom = bounds.bottom,
                                headerBottom = headerBottom,
                                composerTop = composerTop,
                                isKnownMessageId = true
                            )
                        ) {
                            val isOutgoing = bounds.centerX() > (screenWidth * 0.52f)
                            val sender = if (!isOutgoing) extractSenderForMessageNode(node, pkg) else null
                            extracted.add(
                                ScreenChatMessage(
                                    text = text,
                                    bounds = bounds,
                                    isOutgoing = isOutgoing,
                                    sender = sender
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        // Strategy 2: Bounded smart fallback if Strategy 1 found nothing
        if (extracted.isEmpty()) {
            scanMessagesBoundedFallback(
                root = root,
                outList = extracted,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                headerBottom = headerBottom,
                composerTop = composerTop,
                activeTitle = activeTitle
            )
        }

        val cleaned = extracted
            .sortedBy { it.bounds.top }
            .distinctBy { it.text to (it.bounds.top / 16) }

        val strategy = if (extracted.isNotEmpty() && !knownIds.isNullOrEmpty()) "id/fb" else "empty"
        appendDiagnostic("[scan] ${ChatScreenClassifier.appKeyForPackage(pkg) ?: pkg} found=${cleaned.size} ($strategy)")
        return cleaned
    }

    private fun scanMessagesBoundedFallback(
        root: AccessibilityNodeInfo,
        outList: MutableList<ScreenChatMessage>,
        screenWidth: Int,
        screenHeight: Int,
        headerBottom: Int,
        composerTop: Int,
        activeTitle: String
    ) {
        val visited = intArrayOf(0)
        val maxDepth = 18
        val maxNodes = 350

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > maxDepth || visited[0] >= maxNodes) return
            visited[0]++
            try {
                val viewId = node.viewIdResourceName ?: ""
                val desc = node.contentDescription?.toString() ?: ""
                if (ChatScreenClassifier.isHeaderOrToolbarNodeMeta(viewId, desc)) {
                    return
                }
                val className = node.className?.toString() ?: ""
                val isExcludedWidget = node.isEditable ||
                    className.contains("EditText", ignoreCase = true) ||
                    className.contains("Button", ignoreCase = true)

                if (!isExcludedWidget) {
                    val text = node.text?.toString()?.trim()
                    if (!text.isNullOrBlank() &&
                        text.length >= 2 &&
                        !ChatScreenClassifier.isIgnoredMessageText(text) &&
                        !(activeTitle.isNotEmpty() && text.equals(activeTitle, ignoreCase = true)) &&
                        !isInsideExcludedContainer(node, isKnownMessageTextId = false)
                    ) {
                        val bounds = Rect()
                        node.getBoundsInScreen(bounds)
                        val validBounds = !bounds.isEmpty &&
                            bounds.width() > 20 &&
                            bounds.height() > 14 &&
                            bounds.left >= 0 &&
                            bounds.right <= screenWidth &&
                            bounds.bottom <= screenHeight &&
                            ChatScreenClassifier.isWithinChatMessageViewport(
                                top = bounds.top,
                                bottom = bounds.bottom,
                                headerBottom = headerBottom,
                                composerTop = composerTop,
                                isKnownMessageId = false
                            )

                        if (validBounds) {
                            val isOutgoing = bounds.centerX() > (screenWidth * 0.52f)
                            outList.add(
                                ScreenChatMessage(
                                    text = text,
                                    bounds = bounds,
                                    isOutgoing = isOutgoing
                                )
                            )
                        }
                    }
                }

                val count = node.childCount
                for (i in 0 until count) {
                    val child = node.getChild(i) ?: continue
                    walk(child, depth + 1)
                    if (visited[0] >= maxNodes) return
                }
            } catch (_: Exception) {}
        }
        walk(root, 0)
    }

    private fun isInsideExcludedContainer(
        node: AccessibilityNodeInfo,
        isKnownMessageTextId: Boolean = false
    ): Boolean {
        return try {
            var current: AccessibilityNodeInfo? = node
            var ancestorLevel = 0
            while (current != null && ancestorLevel <= 8) {
                val viewId = current.viewIdResourceName ?: ""
                val desc = current.contentDescription?.toString() ?: ""
                if (ChatScreenClassifier.isHeaderOrToolbarNodeMeta(viewId, desc)) {
                    return true
                }
                if (isKnownMessageTextId) {
                    if (ChatScreenClassifier.isStrictTextAncestorExcluded(viewId, desc)) {
                        return true
                    }
                } else {
                    if (ChatScreenClassifier.isExcludedNodeMeta(viewId, desc)) {
                        return true
                    }
                    if (ancestorLevel == 1 || ancestorLevel == 2) {
                        if (hasExcludedVoiceOrReelSibling(current)) {
                            return true
                        }
                    }
                }
                current = current.parent
                ancestorLevel++
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun hasExcludedVoiceOrReelSibling(rowNode: AccessibilityNodeInfo): Boolean {
        var checked = 0
        val maxCheck = 12
        fun scan(n: AccessibilityNodeInfo, depth: Int): Boolean {
            if (depth > 2 || checked >= maxCheck) return false
            val count = n.childCount
            for (i in 0 until count) {
                if (checked >= maxCheck) return false
                val child = n.getChild(i) ?: continue
                checked++
                val viewId = child.viewIdResourceName ?: ""
                // Skip quoted reply holders so replying to a voice note doesn't reject the text reply
                if (viewId.contains("quoted", ignoreCase = true)) continue
                val desc = child.contentDescription?.toString() ?: ""
                if (ChatScreenClassifier.isVoiceOrReelSiblingMeta(viewId, desc)) {
                    return true
                }
                if (depth < 2 && scan(child, depth + 1)) {
                    return true
                }
            }
            return false
        }
        return try {
            scan(rowNode, 0)
        } catch (_: Exception) {
            false
        }
    }

    private fun isSelectionActionModeActive(pkg: String, root: AccessibilityNodeInfo): Boolean {
        try {
            if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
                for (id in SELECTION_ACTION_MODE_IDS) {
                    val found = root.findAccessibilityNodeInfosByViewId(id)
                    if (!found.isNullOrEmpty()) return true
                }
            }
            var visited = 0
            fun walk(n: AccessibilityNodeInfo, depth: Int): Boolean {
                if (depth > 6 || visited >= 90) return false
                visited++
                val id = n.viewIdResourceName ?: ""
                val desc = n.contentDescription?.toString() ?: ""
                if (ChatScreenClassifier.isSelectionActionModeMeta(id, desc)) {
                    return true
                }
                val count = n.childCount
                for (i in 0 until count) {
                    val child = n.getChild(i) ?: continue
                    if (walk(child, depth + 1)) return true
                    if (visited >= 90) return false
                }
                return false
            }
            return walk(root, 0)
        } catch (_: Exception) {
            return false
        }
    }

    private fun extractMessageFromNode(
        node: AccessibilityNodeInfo,
        pkg: String,
        activeTitle: String,
        headerBottom: Int,
        composerTop: Int
    ): SelectedChatMessage? {
        val screenWidth = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val knownIds = KNOWN_MESSAGE_TEXT_IDS[pkg].orEmpty()

        fun toSelected(
            target: AccessibilityNodeInfo,
            rawText: String,
            isKnownId: Boolean
        ): SelectedChatMessage? {
            val clean = rawText.trim()
            if (clean.length < 2 || ChatScreenClassifier.isIgnoredMessageText(clean)) return null
            if (activeTitle.isNotEmpty() && clean.equals(activeTitle, ignoreCase = true)) return null
            if (isInsideExcludedContainer(target, isKnownMessageTextId = isKnownId)) return null
            val bounds = Rect()
            try { target.getBoundsInScreen(bounds) } catch (_: Exception) {}
            if (bounds.isEmpty ||
                !ChatScreenClassifier.isWithinChatMessageViewport(
                    top = bounds.top,
                    bottom = bounds.bottom,
                    headerBottom = headerBottom,
                    composerTop = composerTop,
                    isKnownMessageId = isKnownId
                )
            ) {
                return null
            }
            val isOutgoing = bounds.centerX() > (screenWidth * 0.52f)
            val sender = if (!isOutgoing) extractSenderForMessageNode(target, pkg) else null
            return SelectedChatMessage(
                packageName = pkg,
                text = clean,
                bounds = bounds,
                isOutgoing = isOutgoing,
                sender = sender
            )
        }

        try {
            // Pass 1: Prefer explicit primary message text IDs (skips quoted box-inside-a-box snippets!)
            for (id in knownIds) {
                val found = node.findAccessibilityNodeInfosByViewId(id) ?: continue
                for (candidateNode in found) {
                    val text = candidateNode.text?.toString()?.trim() ?: continue
                    toSelected(candidateNode, text, isKnownId = true)?.let { return it }
                }
            }

            // Pass 2: Check the clicked node itself if it directly holds text
            val selfId = node.viewIdResourceName ?: ""
            val selfText = node.text?.toString()?.trim()
            if (!selfText.isNullOrBlank()) {
                toSelected(node, selfText, isKnownId = knownIds.contains(selfId))?.let { return it }
            }

            // Pass 3: Bounded TextView fallback skipping quoted holders and header/toolbar subtrees
            var visited = 0
            val maxNodes = 40
            var fallback: SelectedChatMessage? = null
            fun walk(curr: AccessibilityNodeInfo, depth: Int): SelectedChatMessage? {
                if (depth > 5 || visited >= maxNodes) return null
                visited++
                val viewId = curr.viewIdResourceName ?: ""
                val desc = curr.contentDescription?.toString() ?: ""
                if (ChatScreenClassifier.isHeaderOrToolbarNodeMeta(viewId, desc)) return null
                if (viewId.contains("quoted", ignoreCase = true)) return null
                val className = curr.className?.toString() ?: ""
                val text = curr.text?.toString()?.trim()
                if (!text.isNullOrBlank() &&
                    !curr.isEditable &&
                    className.contains("TextView", ignoreCase = true)
                ) {
                    val isKnown = knownIds.contains(viewId)
                    val candidate = toSelected(curr, text, isKnownId = isKnown)
                    if (candidate != null) {
                        if (isKnown) return candidate
                        if (fallback == null) fallback = candidate
                    }
                }
                val count = curr.childCount
                for (i in 0 until count) {
                    val child = curr.getChild(i) ?: continue
                    walk(child, depth + 1)?.let { return it }
                    if (visited >= maxNodes) return null
                }
                return null
            }
            return walk(node, 0) ?: fallback
        } catch (_: Exception) {
            return null
        }
    }

    private fun findSelectedMessageInWindow(
        pkg: String,
        root: AccessibilityNodeInfo,
        activeTitle: String,
        headerBottom: Int,
        composerTop: Int
    ): SelectedChatMessage? {
        val knownIds = KNOWN_MESSAGE_TEXT_IDS[pkg].orEmpty()
        try {
            var visited = 0
            val maxNodes = 260
            val bounds = Rect()
            fun walk(node: AccessibilityNodeInfo, depth: Int): SelectedChatMessage? {
                if (depth > 14 || visited >= maxNodes) return null
                visited++
                val viewId = node.viewIdResourceName ?: ""
                val desc = node.contentDescription?.toString() ?: ""
                if (ChatScreenClassifier.isHeaderOrToolbarNodeMeta(viewId, desc)) {
                    return null
                }
                bounds.setEmpty()
                try { node.getBoundsInScreen(bounds) } catch (_: Exception) {}
                if (!bounds.isEmpty && (bounds.bottom <= headerBottom || bounds.top >= composerTop)) {
                    return null
                }
                if (node.isSelected || node.isChecked) {
                    val className = node.className?.toString() ?: ""
                    val isStandaloneUnknownTextView = knownIds.isNotEmpty() &&
                        className.contains("TextView", ignoreCase = true) &&
                        !knownIds.contains(viewId)
                    if (!isStandaloneUnknownTextView) {
                        extractMessageFromNode(
                            node = node,
                            pkg = pkg,
                            activeTitle = activeTitle,
                            headerBottom = headerBottom,
                            composerTop = composerTop
                        )?.let { return it }
                    }
                }
                val count = node.childCount
                for (i in 0 until count) {
                    val child = node.getChild(i) ?: continue
                    walk(child, depth + 1)?.let { return it }
                    if (visited >= maxNodes) return null
                }
                return null
            }
            return walk(root, 0)
        } catch (_: Exception) {
            return null
        }
    }

    override fun onInterrupt() {
        appendDiagnostic("[sys] a11y interrupted")
        _selectedMessageFlow.value = null
    }

    override fun onDestroy() {
        super.onDestroy()
        pendingEvalRunnable?.let { mainHandler.removeCallbacks(it) }
        if (instance == this) {
            instance = null
        }
        appendDiagnostic("[sys] a11y disconnected")
        BubbleTileService.requestListeningState(applicationContext)
        _selectedMessageFlow.value = null
        _chatContextFlow.value = ChatScreenContext()
    }
}
