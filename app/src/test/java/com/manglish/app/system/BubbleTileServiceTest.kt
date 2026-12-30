package com.manglish.app.system

import android.service.quicksettings.Tile
import com.manglish.app.system.qs.BubbleTileService
import org.junit.Assert.assertEquals
import org.junit.Test

class BubbleTileServiceTest {

    @Test
    fun `running with accessibility live resolves to active On state`() {
        val ui = BubbleTileService.resolveTileState(
            isServiceRunning = true,
            hasOverlayPermission = true,
            isAccessibilityLive = true
        )
        assertEquals(Tile.STATE_ACTIVE, ui.state)
        assertEquals("On", ui.subtitle)
        assertEquals("Bubble is on", ui.contentDescription)
    }

    @Test
    fun `running without accessibility live resolves to active Needs accessibility state`() {
        val ui = BubbleTileService.resolveTileState(
            isServiceRunning = true,
            hasOverlayPermission = true,
            isAccessibilityLive = false
        )
        assertEquals(Tile.STATE_ACTIVE, ui.state)
        assertEquals("Needs accessibility", ui.subtitle)
        assertEquals("Bubble is on, accessibility permission needed", ui.contentDescription)
    }

    @Test
    fun `stopped with overlay permission resolves to inactive Off state`() {
        val ui = BubbleTileService.resolveTileState(
            isServiceRunning = false,
            hasOverlayPermission = true,
            isAccessibilityLive = true
        )
        assertEquals(Tile.STATE_INACTIVE, ui.state)
        assertEquals("Off", ui.subtitle)
        assertEquals("Bubble is off", ui.contentDescription)
    }

    @Test
    fun `stopped without overlay permission resolves to clickable inactive Setup needed state`() {
        val ui = BubbleTileService.resolveTileState(
            isServiceRunning = false,
            hasOverlayPermission = false,
            isAccessibilityLive = false
        )
        assertEquals(Tile.STATE_INACTIVE, ui.state)
        assertEquals("Setup needed", ui.subtitle)
        assertEquals("Bubble needs overlay permission", ui.contentDescription)
    }
}
