package com.manglish.app.system

import com.manglish.app.system.accessibility.ChatScreenClassifier
import com.manglish.app.system.accessibility.EditableNodeSignal
import com.manglish.app.system.accessibility.ScreenSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatScreenClassifierTest {

    @Test
    fun `whatsapp individual or group chat with entry id is detected as active chat`() {
        val signals = ScreenSignals(
            packageName = "com.whatsapp",
            editableNodes = listOf(
                EditableNodeSignal(
                    viewId = "com.whatsapp:id/entry",
                    className = "android.widget.EditText",
                    topFraction = 0.86f,
                    bottomFraction = 0.94f,
                    isEditable = true,
                    hintOrText = "Message"
                )
            ),
            hasWhatsAppHomeTabs = false
        )
        assertTrue(ChatScreenClassifier.isInActiveChat(signals))
    }

    @Test
    fun `whatsapp home screen with tabs or search bar is not active chat`() {
        val homeWithTabs = ScreenSignals(
            packageName = "com.whatsapp",
            editableNodes = emptyList(),
            hasWhatsAppHomeTabs = true
        )
        assertFalse(ChatScreenClassifier.isInActiveChat(homeWithTabs))

        val homeWithSearch = ScreenSignals(
            packageName = "com.whatsapp",
            editableNodes = listOf(
                EditableNodeSignal(
                    viewId = "com.whatsapp:id/search_src_text",
                    className = "android.widget.EditText",
                    topFraction = 0.08f,
                    bottomFraction = 0.14f,
                    isEditable = true,
                    hintOrText = "Ask Meta AI or Search"
                )
            ),
            hasWhatsAppHomeTabs = true
        )
        assertFalse(ChatScreenClassifier.isInActiveChat(homeWithSearch))
    }

    @Test
    fun `instagram direct message thread is detected as active chat`() {
        val signals = ScreenSignals(
            packageName = "com.instagram.android",
            editableNodes = listOf(
                EditableNodeSignal(
                    viewId = "com.instagram.android:id/row_thread_composer_edittext",
                    className = "android.widget.EditText",
                    topFraction = 0.88f,
                    bottomFraction = 0.95f,
                    isEditable = true,
                    hintOrText = "Message..."
                )
            ),
            hasInstagramReelsMarkers = false,
            hasInstagramTabBar = false
        )
        assertTrue(ChatScreenClassifier.isInActiveChat(signals))
    }

    @Test
    fun `instagram reels viewer is blocked even if comment edittext exists`() {
        val signals = ScreenSignals(
            packageName = "com.instagram.android",
            editableNodes = listOf(
                EditableNodeSignal(
                    viewId = "com.instagram.android:id/row_thread_composer_edittext",
                    className = "android.widget.EditText",
                    topFraction = 0.88f,
                    bottomFraction = 0.95f,
                    isEditable = true,
                    hintOrText = "Add a comment..."
                )
            ),
            hasInstagramReelsMarkers = true,
            hasInstagramTabBar = false
        )
        assertFalse(ChatScreenClassifier.isInActiveChat(signals))
    }

    @Test
    fun `instagram home feed with tab bar is blocked`() {
        val signals = ScreenSignals(
            packageName = "com.instagram.android",
            editableNodes = listOf(
                EditableNodeSignal(
                    viewId = "com.instagram.android:id/layout_comment_thread_edittext",
                    className = "android.widget.EditText",
                    topFraction = 0.85f,
                    bottomFraction = 0.92f,
                    isEditable = true,
                    hintOrText = "Message"
                )
            ),
            hasInstagramReelsMarkers = false,
            hasInstagramTabBar = true
        )
        assertFalse(ChatScreenClassifier.isInActiveChat(signals))
    }

    @Test
    fun `instagram comment thread box is rejected as composer`() {
        val commentNode = EditableNodeSignal(
            viewId = "com.instagram.android:id/layout_comment_thread_edittext",
            className = "android.widget.EditText",
            topFraction = 0.86f,
            bottomFraction = 0.93f,
            isEditable = true,
            hintOrText = "Add a comment..."
        )
        assertFalse(ChatScreenClassifier.isComposerNode("com.instagram.android", commentNode))
    }

    @Test
    fun `non-chat apps return false and null app key`() {
        assertNull(ChatScreenClassifier.appKeyForPackage("com.android.chrome"))
        assertEquals("whatsapp", ChatScreenClassifier.appKeyForPackage("com.whatsapp.w4b"))
        val chrome = ScreenSignals(
            packageName = "com.android.chrome",
            editableNodes = listOf(
                EditableNodeSignal(
                    viewId = "com.android.chrome:id/url_bar",
                    className = "android.widget.EditText",
                    topFraction = 0.85f,
                    bottomFraction = 0.92f,
                    isEditable = true,
                    hintOrText = "Message"
                )
            )
        )
        assertFalse(ChatScreenClassifier.isInActiveChat(chrome))
    }

    @Test
    fun `placeholder detection handles empty hints accurately`() {
        assertTrue(ChatScreenClassifier.isPlaceholderOrHint(""))
        assertTrue(ChatScreenClassifier.isPlaceholderOrHint("Message"))
        assertTrue(ChatScreenClassifier.isPlaceholderOrHint("Message..."))
        assertTrue(ChatScreenClassifier.isPlaceholderOrHint("Type a message"))
        assertTrue(ChatScreenClassifier.isPlaceholderOrHint("Reply..."))
        assertTrue(ChatScreenClassifier.isPlaceholderOrHint("Say something..."))
        assertTrue(ChatScreenClassifier.isPlaceholderOrHint("Ask Meta AI or Search"))
        assertFalse(ChatScreenClassifier.isPlaceholderOrHint("Do we need to mention individual prizes"))
        assertFalse(ChatScreenClassifier.isPlaceholderOrHint("1L aa prize pool enoke"))
    }

    @Test
    fun `isPureUrlOrLink detects urls and domains without matching normal sentences`() {
        assertTrue(ChatScreenClassifier.isPureUrlOrLink("https://genesis-3-0-rho.vercel.app/"))
        assertTrue(ChatScreenClassifier.isPureUrlOrLink("http://example.com/path?a=1"))
        assertTrue(ChatScreenClassifier.isPureUrlOrLink("www.instagram.com/reel/abc"))
        assertTrue(ChatScreenClassifier.isPureUrlOrLink("youtu.be/123"))
        assertTrue(ChatScreenClassifier.isPureUrlOrLink("bit.ly/foo"))
        assertFalse(ChatScreenClassifier.isPureUrlOrLink("also add.. genesis is happening"))
        assertFalse(ChatScreenClassifier.isPureUrlOrLink("More than 1 week und"))
        assertFalse(ChatScreenClassifier.isPureUrlOrLink("ok.."))
    }

    @Test
    fun `isIgnoredMessageText filters deleted notes, voice notes, transcripts, media, reels, and links`() {
        // Pure links
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("https://genesis-3-0-rho.vercel.app/"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("bit.ly/xyz"))
        // Deleted / unsent notices
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("This message was deleted"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("You deleted this message"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("🚫 This message was deleted"))
        // Voice notes and transcripts
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Voice message (0:24)"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("0:24"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Audio"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Transcribing..."))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Transcript unavailable"))
        // Images, Reels, media labels
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Photo"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Sticker"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Shared a reel"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Sent a reel"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Watch reel"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Original audio"))
        // Real Manglish & mixed chat messages must NOT be ignored
        assertFalse(ChatScreenClassifier.isIgnoredMessageText("More than 1 week und"))
        assertFalse(ChatScreenClassifier.isIgnoredMessageText("Athum todayy"))
        assertFalse(ChatScreenClassifier.isIgnoredMessageText("Early bird poster poyal registration started aanalo"))
        assertFalse(ChatScreenClassifier.isIgnoredMessageText("Appo website um venam"))
        assertFalse(ChatScreenClassifier.isIgnoredMessageText("also add.. genesis is happening"))
    }

    @Test
    fun `isExcludedNodeMeta flags voice, transcription, reels, media, pinned, and quoted nodes`() {
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("com.whatsapp:id/voice_note_view", ""))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("com.whatsapp:id/ptt_duration", ""))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("com.whatsapp:id/transcription_text", ""))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("com.instagram.android:id/clips_video_container", ""))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("com.whatsapp:id/image_container", ""))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("com.whatsapp:id/pinned_message_bar", ""))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("com.whatsapp:id/quoted_text", ""))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("", "Play voice message"))
        assertTrue(ChatScreenClassifier.isExcludedNodeMeta("", "Shared a reel"))
        assertFalse(ChatScreenClassifier.isExcludedNodeMeta("com.whatsapp:id/message_text", ""))
    }

    @Test
    fun `isTrivialUniversalToken distinguishes universal tokens from Manglish phrases`() {
        assertTrue(ChatScreenClassifier.isTrivialUniversalToken("ok"))
        assertTrue(ChatScreenClassifier.isTrivialUniversalToken("Okay!"))
        assertTrue(ChatScreenClassifier.isTrivialUniversalToken("123"))
        assertTrue(ChatScreenClassifier.isTrivialUniversalToken("👍"))
        assertFalse(ChatScreenClassifier.isTrivialUniversalToken("Athum todayy"))
        assertFalse(ChatScreenClassifier.isTrivialUniversalToken("Appo website um venam"))
    }

    @Test
    fun `isStrictTextAncestorExcluded allows reply wrappers, avatars, and reactions while blocking quotes and voice`() {
        assertFalse(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/main_layout", ""))
        assertFalse(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/contact_photo", ""))
        assertFalse(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/image_holder", ""))
        assertFalse(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/reactions_bubble_layout", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/quoted_message_holder", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/quoted_text", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/pinned_message_bar", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/link_preview_container", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/transcription_view", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("", "Play voice message"))
    }

    @Test
    fun `isVoiceOrReelSiblingMeta flags voice and reels without rejecting avatars or quoted thumbnails`() {
        assertTrue(ChatScreenClassifier.isVoiceOrReelSiblingMeta("com.whatsapp:id/ptt_waveform", ""))
        assertTrue(ChatScreenClassifier.isVoiceOrReelSiblingMeta("com.whatsapp:id/transcription_text", ""))
        assertTrue(ChatScreenClassifier.isVoiceOrReelSiblingMeta("com.instagram.android:id/clips_video_container", ""))
        assertTrue(ChatScreenClassifier.isVoiceOrReelSiblingMeta("", "Shared a reel"))
        assertFalse(ChatScreenClassifier.isVoiceOrReelSiblingMeta("com.whatsapp:id/contact_photo", ""))
        assertFalse(ChatScreenClassifier.isVoiceOrReelSiblingMeta("com.whatsapp:id/quoted_thumb", ""))
        assertFalse(ChatScreenClassifier.isVoiceOrReelSiblingMeta("com.whatsapp:id/image_view", ""))
    }

    @Test
    fun `header and toolbar helpers reject whatsapp and instagram group header metadata`() {
        val headerIds = listOf(
            "com.whatsapp:id/conversation_contact_status",
            "com.whatsapp:id/conversation_contact",
            "com.whatsapp:id/conversation_contact_name",
            "com.whatsapp:id/toolbar",
            "com.instagram.android:id/thread_subtitle"
        )
        for (id in headerIds) {
            assertTrue("Expected header rejected for $id", ChatScreenClassifier.isHeaderOrToolbarNodeMeta(id, ""))
            assertTrue("Expected excluded rejected for $id", ChatScreenClassifier.isExcludedNodeMeta(id, ""))
        }
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/conversation_contact_status", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/conversation_contact", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/conversation_contact_name", ""))
        assertTrue(ChatScreenClassifier.isStrictTextAncestorExcluded("com.whatsapp:id/toolbar", ""))
        assertTrue(ChatScreenClassifier.isHeaderOrToolbarNodeMeta("", "Tap here for group info"))
        assertFalse(ChatScreenClassifier.isHeaderOrToolbarNodeMeta("com.whatsapp:id/message_text", ""))
        assertFalse(ChatScreenClassifier.isHeaderOrToolbarNodeMeta("com.whatsapp:id/contact_photo", ""))
    }

    @Test
    fun `isSelectionActionModeMeta ignores static reaction pills and matches real action bars`() {
        assertFalse(ChatScreenClassifier.isSelectionActionModeMeta("", "Reactions: ❤️"))
        assertFalse(ChatScreenClassifier.isSelectionActionModeMeta("", "2 reactions"))
        assertFalse(ChatScreenClassifier.isSelectionActionModeMeta("", "1 reaction"))
        assertFalse(ChatScreenClassifier.isSelectionActionModeMeta("com.whatsapp:id/reactions_bubble_layout", "❤️"))
        assertTrue(ChatScreenClassifier.isSelectionActionModeMeta("com.whatsapp:id/action_mode_bar", ""))
        assertTrue(ChatScreenClassifier.isSelectionActionModeMeta("com.whatsapp:id/reactions_tray", ""))
        assertTrue(ChatScreenClassifier.isSelectionActionModeMeta("com.whatsapp:id/reaction_tray", ""))
        assertTrue(ChatScreenClassifier.isSelectionActionModeMeta("com.whatsapp:id/reactions_bar", ""))
        assertTrue(ChatScreenClassifier.isSelectionActionModeMeta("", "Reaction tray"))
    }

    @Test
    fun `isWithinChatMessageViewport blocks header and composer nodes while keeping chat messages`() {
        val headerBottom = 270
        val composerTop = 2100

        // Header / subtitle marquee node entirely above headerBottom
        assertFalse(
            ChatScreenClassifier.isWithinChatMessageViewport(
                top = 180,
                bottom = 240,
                headerBottom = headerBottom,
                composerTop = composerTop,
                isKnownMessageId = true
            )
        )
        assertFalse(
            ChatScreenClassifier.isWithinChatMessageViewport(
                top = 180,
                bottom = 240,
                headerBottom = headerBottom,
                composerTop = composerTop,
                isKnownMessageId = false
            )
        )

        // Composer node
        assertFalse(
            ChatScreenClassifier.isWithinChatMessageViewport(
                top = 2100,
                bottom = 2200,
                headerBottom = headerBottom,
                composerTop = composerTop,
                isKnownMessageId = true
            )
        )

        // Normal message inside viewport
        assertTrue(
            ChatScreenClassifier.isWithinChatMessageViewport(
                top = 500,
                bottom = 600,
                headerBottom = headerBottom,
                composerTop = composerTop,
                isKnownMessageId = false
            )
        )

        // Partially scrolled tall known message overlapping headerBottom
        assertTrue(
            ChatScreenClassifier.isWithinChatMessageViewport(
                top = 230,
                bottom = 420,
                headerBottom = headerBottom,
                composerTop = composerTop,
                isKnownMessageId = true
            )
        )
        assertFalse(
            ChatScreenClassifier.isWithinChatMessageViewport(
                top = 230,
                bottom = 420,
                headerBottom = headerBottom,
                composerTop = composerTop,
                isKnownMessageId = false
            )
        )
    }

    @Test
    fun `isIgnoredMessageText ignores group and contact header status strings`() {
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Tap here for group info"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Tap here for contact info"))
        assertTrue(ChatScreenClassifier.isIgnoredMessageText("Last seen today at 5:30 pm"))
    }

    @Test
    fun `muteKey formats app and chat title consistently and rejects blanks`() {
        assertEquals("whatsapp|CSE B 23-27", ChatScreenClassifier.muteKey("WhatsApp", " CSE B 23-27 "))
        assertEquals("", ChatScreenClassifier.muteKey("whatsapp", "   "))
        assertEquals("", ChatScreenClassifier.muteKey("", "Friends"))
    }
}
