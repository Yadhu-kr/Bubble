package com.manglish.app.system.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DetectedTypingState(
    val packageName: String,
    val text: String,
    val hasFocus: Boolean
)

data class ScreenChatMessage(
    val text: String,
    val bounds: Rect,
    val isOutgoing: Boolean,
    val sender: String? = null
)

class BubbleAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: BubbleAccessibilityService? = null
            private set

        val isRunning: Boolean
            get() = instance != null

        private val _typingStateFlow = MutableStateFlow<DetectedTypingState?>(null)
        val typingStateFlow: StateFlow<DetectedTypingState?> = _typingStateFlow.asStateFlow()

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

        private val KNOWN_CHAT_INPUT_IDS = listOf(
            "com.whatsapp:id/entry",
            "com.whatsapp.w4b:id/entry",
            "org.telegram.messenger:id/chat_activity_edit_text",
            "com.instagram.android:id/row_thread_composer_edittext",
            "com.facebook.orca:id/composer_text_tab"
        )

        fun isAccessibilityPermissionGranted(context: Context): Boolean {
            val expectedServiceName = "${context.packageName}/${BubbleAccessibilityService::class.java.name}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val colonSplitter = TextUtils.SimpleStringSplitter(':')
            colonSplitter.setString(enabledServices)
            while (colonSplitter.hasNext()) {
                val componentName = colonSplitter.next()
                if (componentName.equals(expectedServiceName, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }
    }

    private var lastChatPackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    fun isChatPackage(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == packageName) return false // Never track our own app/overlays
        if (SUPPORTED_CHAT_PACKAGES.contains(pkg)) return true
        val lower = pkg.lowercase()
        return lower.contains("whatsapp") ||
                lower.contains("instagram") ||
                lower.contains("telegram") ||
                lower.contains("orca") ||
                lower.contains("messaging") ||
                lower.contains("securesms")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // If event is from a keyboard or third party app, still scan chat window if active
        val isChat = isChatPackage(pkg)
        val isKeyboard = pkg.contains("inputmethod") || pkg.contains("keyboard") || pkg.contains("honeyboard") || pkg.contains("swiftkey")

        if (!isChat && !isKeyboard) {
            return
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val source = event.source
                if (source != null && source.isEditable && isChat) {
                    trackEditableNode(source, pkg)
                } else {
                    findAndTrackFocusedInput()
                }
            }
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                val source = event.source
                if (source != null && source.isEditable && isChat) {
                    trackEditableNode(source, pkg)
                }
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                findAndTrackFocusedInput()
            }
        }
    }

    private fun trackEditableNode(node: AccessibilityNodeInfo, pkg: String) {
        if (!isChatPackage(pkg)) return
        lastChatPackage = pkg
        val text = node.text?.toString() ?: ""
        _typingStateFlow.value = DetectedTypingState(
            packageName = pkg,
            text = text,
            hasFocus = true
        )
    }

    private fun findAndTrackFocusedInput() {
        try {
            val node = findActiveChatInputNode()
            if (node != null) {
                val pkg = node.packageName?.toString() ?: lastChatPackage
                trackEditableNode(node, pkg)
            }
        } catch (_: Exception) {}
    }

    private fun findEditableNode(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        try {
            if (node.isEditable && (node.className?.contains("EditText") == true || node.isFocusable)) {
                return node
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = findEditableNode(child)
                if (found != null) return found
            }
        } catch (_: Exception) {}
        return null
    }

    fun findActiveChatInputNode(): AccessibilityNodeInfo? {
        // 1. Try known view IDs across all windows (e.g. WhatsApp entry box)
        try {
            for (window in windows) {
                val root = window.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (isChatPackage(pkg)) {
                    for (id in KNOWN_CHAT_INPUT_IDS) {
                        val nodes = root.findAccessibilityNodeInfosByViewId(id)
                        if (!nodes.isNullOrEmpty()) {
                            val candidate = nodes.firstOrNull { it.isEditable } ?: nodes.first()
                            lastChatPackage = pkg
                            return candidate
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. Scan active window root
        rootInActiveWindow?.let { root ->
            val pkg = root.packageName?.toString() ?: ""
            if (isChatPackage(pkg)) {
                val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                if (focused != null && focused.isEditable) {
                    lastChatPackage = pkg
                    return focused
                }
                val editable = findEditableNode(root)
                if (editable != null) {
                    lastChatPackage = pkg
                    return editable
                }
            }
        }

        // 3. Scan all interactive windows for focused/editable node in chat apps
        try {
            for (window in windows) {
                val root = window.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (isChatPackage(pkg)) {
                    val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                    if (focused != null && focused.isEditable) {
                        lastChatPackage = pkg
                        return focused
                    }
                    val editable = findEditableNode(root)
                    if (editable != null) {
                        lastChatPackage = pkg
                        return editable
                    }
                }
            }
        } catch (_: Exception) {}

        return null
    }

    /**
     * Reads whatever text is currently typed inside the host chat input field.
     */
    fun getCurrentChatInputText(): String {
        val node = findActiveChatInputNode() ?: return ""
        return try {
            node.text?.toString()?.trim() ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Replaces the text inside the chat app's input field in-place.
     */
    fun replaceTargetAppText(newText: String): Boolean {
        // Always place the text into clipboard as standard convenience/fallback
        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = ClipData.newPlainText("Translated Text", newText)
            clipboard?.setPrimaryClip(clip)
        } catch (_: Exception) {}

        val node = findActiveChatInputNode() ?: return false

        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

            // Method A: ACTION_SET_TEXT
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, newText)
            }
            var success = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (success) {
                return true
            }

            // Method B: ACTION_SET_SELECTION + ACTION_PASTE
            val textLength = node.text?.length ?: 0
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, textLength)
            }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            success = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            success
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Backwards-compatible alias for replaceTargetAppText
     */
    fun replaceFocusedText(newText: String): Boolean = replaceTargetAppText(newText)

    /**
     * Reads visible chat messages from the active screen with screen coordinates.
     */
    fun readScreenChatMessages(): List<ScreenChatMessage> {
        val messages = mutableListOf<ScreenChatMessage>()
        val rootsToScan = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { rootsToScan.add(it) }
        try {
            for (window in windows) {
                window.root?.let { r ->
                    if (!rootsToScan.contains(r)) {
                        rootsToScan.add(r)
                    }
                }
            }
        } catch (_: Exception) {}

        val screenWidth = resources.displayMetrics.widthPixels

        for (root in rootsToScan) {
            val pkg = root.packageName?.toString() ?: ""
            if (isChatPackage(pkg)) {
                scanForChatMessagesWithBounds(root, messages, screenWidth)
                if (messages.isNotEmpty()) break
            }
        }
        // Deduplicate messages with identical text and approximate Y position
        return messages.distinctBy { it.text to (it.bounds.top / 40) }
    }

    /**
     * Backwards-compatible method returning plain string messages.
     */
    fun readScreenMessages(): List<String> {
        return readScreenChatMessages().map { it.text }.distinct()
    }

    private fun scanForChatMessagesWithBounds(
        node: AccessibilityNodeInfo?,
        outList: MutableList<ScreenChatMessage>,
        screenWidth: Int
    ) {
        if (node == null) return
        try {
            if (node.isVisibleToUser) {
                val text = node.text?.toString()?.trim()
                val className = node.className?.toString() ?: ""
                val isEdit = node.isEditable || className.contains("EditText", ignoreCase = true)

                if (!text.isNullOrBlank() &&
                    !isEdit &&
                    text.length >= 2 &&
                    !isSystemOrStatusText(text)
                ) {
                    val bounds = Rect()
                    node.getBoundsInScreen(bounds)
                    // Ensure bounds are valid and on screen
                    if (bounds.width() > 30 && bounds.height() > 20 && bounds.top > 80 && bounds.bottom < resources.displayMetrics.heightPixels - 120) {
                        val isOutgoing = bounds.centerX() > (screenWidth / 2)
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
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                scanForChatMessagesWithBounds(child, outList, screenWidth)
            }
        } catch (_: Exception) {}
    }

    private fun isSystemOrStatusText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.matches(Regex("^\\d{1,2}:\\d{2}(\\s*[apAP][mM])?$"))) return true // "10:34 am"
        if (trimmed.matches(Regex("^\\d+(\\.\\d+)?\\s*(kB|MB|GB|B|pages)$", RegexOption.IGNORE_CASE))) return true // "436 kB", "21 pages"
        if (trimmed.matches(Regex("^\\d{1,2}\\s+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)(,\\s*\\d{4})?$", RegexOption.IGNORE_CASE))) return true
        if (trimmed.equals("online", ignoreCase = true) ||
            trimmed.equals("typing...", ignoreCase = true) ||
            trimmed.equals("Message yourself", ignoreCase = true) ||
            trimmed.equals("Message", ignoreCase = true) ||
            trimmed.equals("Type a message", ignoreCase = true) ||
            trimmed.equals("Photo", ignoreCase = true) ||
            trimmed.startsWith("Voice message", ignoreCase = true) ||
            trimmed.equals("Yesterday", ignoreCase = true) ||
            trimmed.equals("Today", ignoreCase = true) ||
            trimmed.matches(Regex("^(Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)$", RegexOption.IGNORE_CASE))) {
            return true
        }
        return false
    }

    override fun onInterrupt() {
        _typingStateFlow.value = null
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
        _typingStateFlow.value = null
    }
}
