package com.manglish.app.system

import com.manglish.app.data.preferences.BubbleDockEdge
import com.manglish.app.system.accessibility.ScreenBounds
import com.manglish.app.system.bubble.BubbleWindowPositioner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleWindowPositionerTest {

    private val landscapeDisplay = ScreenBounds(0, 0, 2400, 1080)
    private val floatingWhatsApp = ScreenBounds(120, 70, 760, 1010)
    private val portraitDisplay = ScreenBounds(0, 0, 1080, 2400)

    @Test
    fun `floating whatsapp in landscape anchors bubble to right edge of chat window`() {
        val anchor = BubbleWindowPositioner.resolveAnchorBounds(
            displayBounds = landscapeDisplay,
            chatWindowBounds = floatingWhatsApp,
            useChatWindow = true
        )
        assertEquals(floatingWhatsApp, anchor)
        assertTrue(BubbleWindowPositioner.isFloatingOrMultiWindow(landscapeDisplay, anchor))

        val placement = BubbleWindowPositioner.computePosition(
            edge = BubbleDockEdge.RIGHT,
            xPercent = 1.0f,
            yPercent = 0.45f,
            handleWidth = 96,
            effectiveWidth = 96,
            handleHeight = 128,
            displayBounds = landscapeDisplay,
            anchorBounds = anchor,
            statusBarTop = 80,
            bottomInset = 48,
            safeLeftInset = 90,
            safeRightInset = 0,
            freeMarginPx = 32,
            floatingTopClearancePx = 64,
            bottomClearancePx = 120
        )

        assertEquals(floatingWhatsApp.right - 96, placement.x)
        assertEquals(floatingWhatsApp.left, placement.minX)
        assertEquals(floatingWhatsApp.right - 96, placement.maxX)
        assertTrue(placement.y in placement.minY..placement.maxY)
    }

    @Test
    fun `floating whatsapp anchors left edge and bottom sheet to chat window`() {
        val anchor = BubbleWindowPositioner.resolveAnchorBounds(
            displayBounds = landscapeDisplay,
            chatWindowBounds = floatingWhatsApp,
            useChatWindow = true
        )
        val leftPlacement = BubbleWindowPositioner.computePosition(
            edge = BubbleDockEdge.LEFT,
            xPercent = 0.0f,
            yPercent = 0.50f,
            handleWidth = 96,
            effectiveWidth = 96,
            handleHeight = 128,
            displayBounds = landscapeDisplay,
            anchorBounds = anchor,
            statusBarTop = 80,
            bottomInset = 48,
            freeMarginPx = 32,
            floatingTopClearancePx = 64,
            bottomClearancePx = 120
        )
        assertEquals(floatingWhatsApp.left, leftPlacement.x)

        val sheet = BubbleWindowPositioner.computeBottomSheetBounds(
            displayBounds = landscapeDisplay,
            anchorBounds = anchor,
            minSheetWidthPx = 600
        )
        assertTrue(sheet.isFloatingAnchored)
        assertEquals(floatingWhatsApp.width, sheet.widthPx)
        assertEquals(floatingWhatsApp.left, sheet.x)
    }

    @Test
    fun `full screen landscape respects cutout safe insets`() {
        assertFalse(BubbleWindowPositioner.isFloatingOrMultiWindow(landscapeDisplay, landscapeDisplay))
        val placement = BubbleWindowPositioner.computePosition(
            edge = BubbleDockEdge.LEFT,
            xPercent = 0.0f,
            yPercent = 0.50f,
            handleWidth = 96,
            effectiveWidth = 96,
            handleHeight = 128,
            displayBounds = landscapeDisplay,
            anchorBounds = landscapeDisplay,
            statusBarTop = 72,
            bottomInset = 40,
            safeLeftInset = 110,
            safeRightInset = 40,
            freeMarginPx = 24,
            floatingTopClearancePx = 64,
            bottomClearancePx = 120
        )
        assertEquals(110, placement.x)

        val rightPlacement = BubbleWindowPositioner.computePosition(
            edge = BubbleDockEdge.RIGHT,
            xPercent = 1.0f,
            yPercent = 0.50f,
            handleWidth = 96,
            effectiveWidth = 96,
            handleHeight = 128,
            displayBounds = landscapeDisplay,
            anchorBounds = landscapeDisplay,
            statusBarTop = 72,
            bottomInset = 40,
            safeLeftInset = 110,
            safeRightInset = 40,
            freeMarginPx = 24,
            floatingTopClearancePx = 64,
            bottomClearancePx = 120
        )
        assertEquals(2400 - 40 - 96, rightPlacement.x)
    }

    @Test
    fun `snap result docks to floating window center instead of full display center`() {
        // Center of floatingWhatsApp (120..760) is 440.
        // Placing bubble at x=500 (center=548) is RIGHT half of floating window,
        // even though it is LEFT half of full 2400px display.
        val snap = BubbleWindowPositioner.computeSnapResult(
            currentX = 500,
            currentY = 420,
            containerWidth = 96,
            handleWidth = 96,
            pillVisible = false,
            snapToEdge = true,
            displayBounds = landscapeDisplay,
            anchorBounds = floatingWhatsApp
        )
        assertEquals(BubbleDockEdge.RIGHT, snap.edge)
        assertEquals(floatingWhatsApp.right - 96, snap.targetX)
        assertEquals(1.0f, snap.xPercent, 0.001f)
    }

    @Test
    fun `resolveAnchorBounds falls back to display bounds when invalid or disabled`() {
        assertEquals(
            portraitDisplay,
            BubbleWindowPositioner.resolveAnchorBounds(portraitDisplay, ScreenBounds.EMPTY, useChatWindow = true)
        )
        assertEquals(
            portraitDisplay,
            BubbleWindowPositioner.resolveAnchorBounds(
                portraitDisplay,
                ScreenBounds(100, 100, 150, 150),
                useChatWindow = true,
                minWindowSizePx = 120
            )
        )
        assertEquals(
            portraitDisplay,
            BubbleWindowPositioner.resolveAnchorBounds(portraitDisplay, floatingWhatsApp, useChatWindow = false)
        )
    }

    @Test
    fun `portrait full screen bottom sheet spans full width`() {
        val sheet = BubbleWindowPositioner.computeBottomSheetBounds(
            displayBounds = portraitDisplay,
            anchorBounds = portraitDisplay,
            minSheetWidthPx = 700
        )
        assertFalse(sheet.isFloatingAnchored)
        assertEquals(portraitDisplay.width, sheet.widthPx)
        assertEquals(0, sheet.x)
    }
}
