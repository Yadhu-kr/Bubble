package com.manglish.app.system.accessibility

data class EditableNodeSignal(
    val viewId: String,
    val className: String,
    val topFraction: Float,
    val bottomFraction: Float,
    val isEditable: Boolean,
    val hintOrText: String
)

data class ScreenSignals(
    val packageName: String,
    val editableNodes: List<EditableNodeSignal>,
    val hasInstagramReelsMarkers: Boolean = false,
    val hasInstagramTabBar: Boolean = false,
    val hasWhatsAppHomeTabs: Boolean = false
)

object ChatScreenClassifier {

    private val DISALLOWED_ID_TOKENS = listOf(
        "search",
        "comment",
        "caption",
        "filter",
        "note_input",
        "story_reply",
        "reel",
        "status",
        "rename",
        "bio",
        "subject"
    )

    private val INSTAGRAM_COMPOSER_TOKENS = listOf(
        "row_thread_composer_edittext",
        "message_composer",
        "direct_composer",
        "thread_composer"
    )

    private val OTHER_CHAT_COMPOSER_IDS = listOf(
        "chat_activity_edit_text",
        "composer_text_tab",
        "embedded_text_editor",
        "compose_message_text",
        "message_edit_text"
    )

    private val PLACEHOLDER_TEXTS = setOf(
        "message",
        "message...",
        "type a message",
        "text message",
        "chat message",
        "write a message",
        "send a message",
        "say something...",
        "reply...",
        "aa",
        "ask meta ai or search"
    )

    val APP_DISPLAY_NAMES: Map<String, String> = mapOf(
        "whatsapp" to "WhatsApp",
        "instagram" to "Instagram",
        "telegram" to "Telegram",
        "messenger" to "Messenger",
        "signal" to "Signal",
        "messages" to "Messages"
    )

    fun appKeyForPackage(pkg: String): String? = when (pkg) {
        "com.whatsapp", "com.whatsapp.w4b" -> "whatsapp"
        "com.instagram.android" -> "instagram"
        "org.telegram.messenger",
        "org.thunderdog.challegram",
        "org.telegram.plus" -> "telegram"
        "com.facebook.orca", "com.facebook.mlite" -> "messenger"
        "org.thoughtcrime.securesms" -> "signal"
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging" -> "messages"
        else -> null
    }

    fun appNameForPackage(pkg: String): String {
        val key = appKeyForPackage(pkg) ?: return "Chat"
        return APP_DISPLAY_NAMES[key] ?: "Chat"
    }

    fun muteKey(appKey: String, chatTitle: String): String {
        val cleanTitle = chatTitle.trim()
        val cleanApp = appKey.trim().lowercase()
        if (cleanApp.isEmpty() || cleanTitle.isEmpty()) return ""
        return "$cleanApp|$cleanTitle"
    }

    fun isComposerNode(pkg: String, node: EditableNodeSignal): Boolean {
        if (!node.isEditable) return false

        val idLower = node.viewId.lowercase()
        if (DISALLOWED_ID_TOKENS.any { idLower.contains(it) }) {
            return false
        }

        val hintLower = node.hintOrText.trim().lowercase()

        return when (pkg) {
            "com.whatsapp", "com.whatsapp.w4b" -> {
                idLower.endsWith(":id/entry") || node.topFraction > 0.35f
            }
            "com.instagram.android" -> {
                if (INSTAGRAM_COMPOSER_TOKENS.any { idLower.contains(it) }) {
                    true
                } else {
                    node.topFraction > 0.40f && hintLower.contains("message")
                }
            }
            else -> {
                if (appKeyForPackage(pkg) == null) {
                    false
                } else {
                    OTHER_CHAT_COMPOSER_IDS.any { idLower.contains(it) } || node.topFraction > 0.40f
                }
            }
        }
    }

    fun isInActiveChat(signals: ScreenSignals): Boolean {
        val pkg = signals.packageName
        if (appKeyForPackage(pkg) == null) return false

        if (pkg == "com.instagram.android") {
            if (signals.hasInstagramReelsMarkers || signals.hasInstagramTabBar) {
                return false
            }
        }

        if (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b") {
            val hasEntryId = signals.editableNodes.any {
                it.isEditable && it.viewId.lowercase().endsWith(":id/entry")
            }
            if (signals.hasWhatsAppHomeTabs && !hasEntryId) {
                return false
            }
        }

        return signals.editableNodes.any { isComposerNode(pkg, it) }
    }

    fun isPlaceholderOrHint(text: String): Boolean {
        val clean = text.trim().lowercase()
        return clean.isEmpty() || PLACEHOLDER_TEXTS.contains(clean)
    }

    private val KNOWN_WEB_TLDS = setOf(
        "com", "in", "org", "net", "io", "app", "co", "me", "ly", "be", "gl",
        "gle", "gg", "tv", "ai", "dev", "xyz", "info", "edu", "gov", "uk",
        "us", "ca", "de", "fr", "to", "link", "page", "site", "online", "shop",
        "store", "live", "news", "tech", "vercel", "club", "cc", "sh", "so"
    )

    private val BARE_DOMAIN_REGEX = Regex(
        """^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+(?:/\S*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val TIMESTAMP_REGEX = Regex("""^\d{1,2}:\d{2}(\s*[ap]m)?$""", RegexOption.IGNORE_CASE)
    private val DURATION_PAIR_REGEX = Regex("""^\d{1,2}:\d{2}\s*/\s*\d{1,2}:\d{2}$""")
    private val FILE_SIZE_REGEX = Regex("""^\d+(\.\d+)?\s*(kb|mb|gb|b|pages)$""", RegexOption.IGNORE_CASE)
    private val DATE_LABEL_REGEX = Regex(
        """^\d{1,2}\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)(,\s*\d{4})?$""",
        RegexOption.IGNORE_CASE
    )
    private val WEEKDAY_REGEX = Regex(
        """^(monday|tuesday|wednesday|thursday|friday|saturday|sunday)$""",
        RegexOption.IGNORE_CASE
    )
    private val LEADING_SYMBOL_REGEX = Regex("""^[^\p{L}\p{N}]+""")
    private val HAS_ASCII_LETTER_REGEX = Regex("""[a-zA-Z]""")

    private val DELETED_EXACT = setOf(
        "this message was deleted",
        "you deleted this message",
        "message deleted",
        "deleted message",
        "unsent a message",
        "you unsent a message",
        "this message was unsent"
    )

    private val IGNORED_EXACT = setOf(
        "audio",
        "voice note",
        "voice",
        "transcript unavailable",
        "transcribed",
        "transcribing...",
        "transcribing",
        "0:00",
        "1x",
        "1.5x",
        "2x",
        "photo",
        "image",
        "video",
        "gif",
        "sticker",
        "document",
        "contact card",
        "location",
        "live location",
        "poll",
        "view once",
        "reel",
        "reels",
        "shared a reel",
        "sent a reel",
        "sent a post",
        "sent a photo",
        "sent a video",
        "sent an attachment",
        "watch reel",
        "original audio",
        "missed voice call",
        "missed video call",
        "voice call",
        "video call",
        "forwarded",
        "forwarded many times",
        "edited",
        "pinned a message",
        "online",
        "typing...",
        "recording audio...",
        "message yourself",
        "message",
        "type a message",
        "yesterday",
        "today",
        "unread messages",
        "end-to-end encrypted",
        "seen",
        "delivered",
        "sent",
        "you reacted",
        "reacted",
        "tap here for group info",
        "tap here for contact info",
        "click here for group info",
        "click here for contact info",
        "active now"
    )

    private val IGNORED_PREFIXES = listOf(
        "voice message",
        "audio message",
        "audio (",
        "ptt",
        "transcrib",
        "transcript",
        "download transcript",
        "turn on transcript",
        "sent a reel",
        "shared a reel",
        "sent a post",
        "sent an attachment",
        "missed voice call",
        "missed video call",
        "file:",
        "pdf",
        "last seen ",
        "tap here for ",
        "click here for "
    )

    private val HEADER_OR_TOOLBAR_ID_SUBSTRINGS = listOf(
        "conversation_contact",
        "contact_status",
        "contact_name",
        "conversation_title",
        "chat_title",
        "chat_subtitle",
        "thread_title",
        "thread_subtitle",
        "header_title",
        "header_subtitle",
        "header_container",
        "thread_header",
        "chat_header",
        "title_container",
        "group_participants",
        "participants",
        "action_bar",
        "appbar",
        "collapsing_toolbar",
        "top_bar",
        "toolbar"
    )

    private val HEADER_OR_TOOLBAR_DESC_SUBSTRINGS = listOf(
        "navigate up",
        "tap here for group info",
        "tap here for contact info",
        "group info",
        "contact info"
    )

    private val EXCLUDED_VIEW_ID_SUBSTRINGS = listOf(
        "audio", "ptt", "voice", "transcript", "transcription", "waveform",
        "visualizer", "seekbar", "image", "photo", "media_container", "sticker",
        "gif", "video", "document", "thumb", "link_preview", "web_page_preview",
        "pinned_message", "quoted_message", "quoted_text", "clips", "reel",
        "media_share", "xma", "direct_media", "reshare", "story_share",
        "felix", "igtv", "attachment", "reaction", "action_mode", "toolbar",
        "header", "date_wrapper", "subtitle",
        "conversation_contact", "contact_status", "contact_name",
        "conversation_title", "chat_title", "chat_subtitle",
        "thread_title", "thread_subtitle", "header_title", "header_subtitle",
        "header_container", "thread_header", "chat_header", "title_container",
        "group_participants", "participants", "action_bar", "appbar",
        "collapsing_toolbar", "top_bar"
    )

    private val EXCLUDED_DESC_SUBSTRINGS = listOf(
        "play voice message", "pause voice message", "voice message",
        "play audio", "audio message", "transcript", "reel", "shared a reel",
        "photo", "image", "sticker", "video", "gif", "document",
        "pinned message", "link preview"
    )

    private val TRIVIAL_UNIVERSAL_TOKENS = setOf(
        "ok", "okay", "okk", "k", "kk", "yes", "no", "yup", "yep", "nope",
        "hm", "hmm", "hmmm", "lol", "lmao", "haha", "hahaha", "hehe",
        "bro", "hi", "hey", "hello", "bye", "good", "nice", "cool",
        "thanks", "thank you", "thx", "ty", "np", "welcome", "sorry",
        "done", "sure", "true", "false", "fine", "same"
    )

    fun isPureUrlOrLink(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val tokens = trimmed.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false

        return tokens.all { rawToken ->
            val token = rawToken.trim('(', ')', '[', ']', '<', '>', '"', '\'', ',', ';')
            val lower = token.lowercase()
            when {
                token.isEmpty() -> false
                lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("www.") -> true
                BARE_DOMAIN_REGEX.matches(lower) -> {
                    val host = lower.substringBefore('/').substringBefore('?').substringBefore('#')
                    val tld = host.substringAfterLast('.')
                    KNOWN_WEB_TLDS.contains(tld)
                }
                else -> false
            }
        }
    }

    fun isIgnoredMessageText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 2) return true
        if (isPureUrlOrLink(trimmed)) return true

        if (TIMESTAMP_REGEX.matches(trimmed)) return true
        if (DURATION_PAIR_REGEX.matches(trimmed)) return true
        if (FILE_SIZE_REGEX.matches(trimmed)) return true
        if (DATE_LABEL_REGEX.matches(trimmed)) return true
        if (WEEKDAY_REGEX.matches(trimmed)) return true

        val stripped = trimmed.replace(LEADING_SYMBOL_REGEX, "").trim()
        val lower = stripped.lowercase()
        if (lower.isEmpty()) return true

        if (DELETED_EXACT.contains(lower) ||
            lower.contains("message was deleted") ||
            lower.contains("deleted this message")
        ) {
            return true
        }
        if (IGNORED_EXACT.contains(lower)) return true
        if (IGNORED_PREFIXES.any { lower.startsWith(it) }) return true

        return false
    }

    private val STRICT_TEXT_ANCESTOR_EXCLUDED_IDS = listOf(
        "quoted_message", "quoted_text", "quoted_title", "pinned_message",
        "link_preview", "web_page_preview", "transcript", "transcription",
        "ptt", "audio_player", "voice_note", "clips", "reel",
        "media_share", "xma", "story_share", "action_mode", "toolbar", "date_wrapper",
        "conversation_contact", "contact_status", "contact_name",
        "header_container", "thread_header", "chat_header", "title_container",
        "action_bar", "appbar", "collapsing_toolbar", "top_bar", "group_participants"
    )

    private val STRICT_TEXT_ANCESTOR_EXCLUDED_DESCS = listOf(
        "play voice message", "voice message", "transcript", "pinned message", "link preview"
    )

    private val VOICE_OR_REEL_SIBLING_IDS = listOf(
        "ptt", "audio_player", "voice_note", "waveform", "transcription",
        "transcript", "clips_video", "clips_media", "reel_"
    )

    private val VOICE_OR_REEL_SIBLING_DESCS = listOf(
        "play voice message", "pause voice message", "voice message",
        "shared a reel", "sent a reel"
    )

    fun isHeaderOrToolbarNodeMeta(viewId: String, contentDesc: String): Boolean {
        val idLower = viewId.lowercase()
        if (idLower.isNotEmpty() && HEADER_OR_TOOLBAR_ID_SUBSTRINGS.any { idLower.contains(it) }) {
            return true
        }
        val descLower = contentDesc.trim().lowercase()
        if (descLower.isNotEmpty() && HEADER_OR_TOOLBAR_DESC_SUBSTRINGS.any { descLower.contains(it) }) {
            return true
        }
        return false
    }

    fun isSelectionActionModeMeta(viewId: String, contentDesc: String): Boolean {
        val idLower = viewId.lowercase()
        if (idLower.isNotEmpty() && (
                idLower.contains("reaction_tray") ||
                    idLower.contains("reactions_bar") ||
                    idLower.contains("reactions_tray") ||
                    idLower.contains("action_mode")
                )
        ) {
            return true
        }
        val descLower = contentDesc.trim().lowercase()
        if (descLower.contains("reaction tray")) {
            return true
        }
        return false
    }

    fun isWithinChatMessageViewport(
        top: Int,
        bottom: Int,
        headerBottom: Int,
        composerTop: Int,
        isKnownMessageId: Boolean
    ): Boolean {
        if (bottom <= top || bottom <= headerBottom || top >= composerTop) {
            return false
        }
        return if (!isKnownMessageId) {
            top >= headerBottom && top < composerTop - 8
        } else {
            true
        }
    }

    fun isExcludedNodeMeta(viewId: String, contentDesc: String): Boolean {
        val idLower = viewId.lowercase()
        if (idLower.isNotEmpty() && EXCLUDED_VIEW_ID_SUBSTRINGS.any { idLower.contains(it) }) {
            return true
        }
        val descLower = contentDesc.trim().lowercase()
        if (descLower.isNotEmpty() && EXCLUDED_DESC_SUBSTRINGS.any { descLower.contains(it) }) {
            return true
        }
        return false
    }

    /**
     * Precise ancestor check for known primary message text nodes (e.g. `com.whatsapp:id/message_text`).
     * Allows WhatsApp reply-box wrappers, group contact avatars (`photo`), quoted thumbnails (`image`/`thumb`),
     * and reaction pills while still blocking quoted snippets, transcripts, voice notes, reels, and link previews.
     */
    fun isStrictTextAncestorExcluded(viewId: String, contentDesc: String): Boolean {
        val idLower = viewId.lowercase()
        if (idLower.isNotEmpty() && STRICT_TEXT_ANCESTOR_EXCLUDED_IDS.any { idLower.contains(it) }) {
            return true
        }
        val descLower = contentDesc.trim().lowercase()
        if (descLower.isNotEmpty() && STRICT_TEXT_ANCESTOR_EXCLUDED_DESCS.any { descLower.contains(it) }) {
            return true
        }
        return false
    }

    /**
     * Precise sibling check used only on unknown-ID fallback text nodes.
     * Flags voice-note/transcript/reel siblings without rejecting group avatars or reply-to-image thumbnails.
     */
    fun isVoiceOrReelSiblingMeta(viewId: String, contentDesc: String): Boolean {
        val idLower = viewId.lowercase()
        if (idLower.isNotEmpty() && VOICE_OR_REEL_SIBLING_IDS.any { idLower.contains(it) }) {
            return true
        }
        val descLower = contentDesc.trim().lowercase()
        if (descLower.isNotEmpty() && VOICE_OR_REEL_SIBLING_DESCS.any { descLower.contains(it) }) {
            return true
        }
        return false
    }

    fun isTrivialUniversalToken(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (!HAS_ASCII_LETTER_REGEX.containsMatchIn(trimmed)) return true
        val cleaned = trimmed.lowercase().replace(Regex("""[^a-z\s]"""), "").replace(Regex("""\s+"""), " ").trim()
        if (cleaned.isEmpty()) return true
        return TRIVIAL_UNIVERSAL_TOKENS.contains(cleaned)
    }
}
