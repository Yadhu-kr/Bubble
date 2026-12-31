package com.manglish.app.system

import com.manglish.app.system.bubble.BadgeInput
import com.manglish.app.system.bubble.OverlayBadgePlacer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayBadgePlacerTest {

    @Test
    fun `incoming aligns left and outgoing right-aligns to source bubble bounds`() {
        val inputs = listOf(
            BadgeInput(
                sourceBoundsLeft = 40,
                sourceBoundsTop = 300,
                sourceBoundsRight = 500,
                sourceBoundsBottom = 380,
                isOutgoing = false,
                measuredWidth = 320,
                measuredHeight = 60
            ),
            BadgeInput(
                sourceBoundsLeft = 520,
                sourceBoundsTop = 500,
                sourceBoundsRight = 1040,
                sourceBoundsBottom = 580,
                isOutgoing = true,
                measuredWidth = 300,
                measuredHeight = 60
            )
        )

        val placed = OverlayBadgePlacer.placeBadges(
            inputs = inputs,
            screenWidth = 1080,
            minTop = 200,
            maxBottom = 2100,
            horizontalMargin = 24,
            verticalGap = 8
        )

        val incoming = placed[0]
        val outgoing = placed[1]
        assertNotNull(incoming)
        assertNotNull(outgoing)
        assertEquals(40, incoming!!.left)
        assertEquals(1040 - 300, outgoing!!.left)
    }

    @Test
    fun `tightly stacked multiline badges resolve collisions with zero overlap and stay in bounds`() {
        val inputs = listOf(
            BadgeInput(40, 220, 600, 270, false, 480, 140),
            BadgeInput(40, 280, 600, 330, false, 460, 120),
            BadgeInput(40, 340, 600, 390, false, 460, 120),
            BadgeInput(40, 1980, 600, 2040, false, 460, 150) // clips past maxBottom
        )

        val placed = OverlayBadgePlacer.placeBadges(
            inputs = inputs,
            screenWidth = 1080,
            minTop = 200,
            maxBottom = 2050,
            horizontalMargin = 24,
            verticalGap = 10
        )

        val p0 = placed[0]!!
        val p1 = placed[1]!!
        val p2 = placed[2]!!
        assertTrue(p1.top >= p0.top + p0.height + 10)
        assertTrue(p2.top >= p1.top + p1.height + 10)
        assertTrue(p0.top >= 200)
        assertNull(placed[3])
    }

    @Test
    fun `shorter badge centers vertically over its own tall source bubble`() {
        val inputs = listOf(
            BadgeInput(
                sourceBoundsLeft = 48,
                sourceBoundsTop = 400,
                sourceBoundsRight = 600,
                sourceBoundsBottom = 600, // 200px tall bubble
                isOutgoing = false,
                measuredWidth = 300,
                measuredHeight = 80 // 80px tall badge -> centers at 400 + (200 - 80)/2 = 460
            )
        )

        val placed = OverlayBadgePlacer.placeBadges(
            inputs = inputs,
            screenWidth = 1080,
            minTop = 200,
            maxBottom = 2000,
            horizontalMargin = 24,
            verticalGap = 8
        )

        assertEquals(460, placed[0]!!.top)
    }

    @Test
    fun `badges clamp horizontally inside floating window bounds`() {
        val inputs = listOf(
            BadgeInput(
                sourceBoundsLeft = 100, // left of floating window
                sourceBoundsTop = 300,
                sourceBoundsRight = 400,
                sourceBoundsBottom = 380,
                isOutgoing = false,
                measuredWidth = 300,
                measuredHeight = 60
            ),
            BadgeInput(
                sourceBoundsLeft = 500,
                sourceBoundsTop = 500,
                sourceBoundsRight = 900, // right of floating window
                sourceBoundsBottom = 580,
                isOutgoing = true,
                measuredWidth = 300,
                measuredHeight = 60
            )
        )

        val placed = OverlayBadgePlacer.placeBadges(
            inputs = inputs,
            screenWidth = 2400,
            minTop = 200,
            maxBottom = 1000,
            horizontalMargin = 20,
            verticalGap = 8,
            minLeft = 120,
            maxRight = 760
        )

        assertEquals(140, placed[0]!!.left)
        assertEquals(760 - 300 - 20, placed[1]!!.left)
    }
}
