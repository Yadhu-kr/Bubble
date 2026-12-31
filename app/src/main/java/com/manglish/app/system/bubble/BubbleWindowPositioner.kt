package com.manglish.app.system.bubble

import com.manglish.app.data.preferences.BubbleDockEdge
import com.manglish.app.system.accessibility.ScreenBounds

data class BubblePlacement(
    val x: Int,
    val y: Int,
    val minX: Int,
    val maxX: Int,
    val minY: Int,
    val maxY: Int
)

data class BubbleSnapResult(
    val edge: BubbleDockEdge,
    val xPercent: Float,
    val yPercent: Float,
    val targetX: Int
)

data class SheetBounds(
    val widthPx: Int,
    val x: Int,
    val isFloatingAnchored: Boolean
)

object BubbleWindowPositioner {

    fun resolveAnchorBounds(
        displayBounds: ScreenBounds,
        chatWindowBounds: ScreenBounds,
        useChatWindow: Boolean,
        minWindowSizePx: Int = 120
    ): ScreenBounds {
        if (!useChatWindow || !chatWindowBounds.isValid || !displayBounds.isValid) {
            return displayBounds
        }
        val clamped = ScreenBounds(
            left = chatWindowBounds.left.coerceIn(displayBounds.left, displayBounds.right),
            top = chatWindowBounds.top.coerceIn(displayBounds.top, displayBounds.bottom),
            right = chatWindowBounds.right.coerceIn(displayBounds.left, displayBounds.right),
            bottom = chatWindowBounds.bottom.coerceIn(displayBounds.top, displayBounds.bottom)
        )
        return if (clamped.width < minWindowSizePx || clamped.height < minWindowSizePx) {
            displayBounds
        } else {
            clamped
        }
    }

    fun isFloatingOrMultiWindow(
        displayBounds: ScreenBounds,
        anchorBounds: ScreenBounds
    ): Boolean {
        if (!anchorBounds.isValid || !displayBounds.isValid) return false
        return anchorBounds.width < (displayBounds.width * 0.92f).toInt() ||
            anchorBounds.height < (displayBounds.height * 0.92f).toInt()
    }

    fun computePosition(
        edge: BubbleDockEdge,
        xPercent: Float,
        yPercent: Float,
        handleWidth: Int,
        effectiveWidth: Int,
        handleHeight: Int,
        displayBounds: ScreenBounds,
        anchorBounds: ScreenBounds,
        statusBarTop: Int,
        bottomInset: Int,
        safeLeftInset: Int = 0,
        safeRightInset: Int = 0,
        freeMarginPx: Int,
        floatingTopClearancePx: Int,
        bottomClearancePx: Int
    ): BubblePlacement {
        val isFloating = isFloatingOrMultiWindow(displayBounds, anchorBounds)

        val boundLeft = if (isFloating) {
            anchorBounds.left
        } else {
            maxOf(displayBounds.left + safeLeftInset, anchorBounds.left)
        }
        val boundRight = if (isFloating) {
            anchorBounds.right
        } else {
            minOf(displayBounds.right - safeRightInset, anchorBounds.right)
        }

        val minX = boundLeft.coerceIn(displayBounds.left, displayBounds.right)
        val displayMaxX = (displayBounds.right - effectiveWidth).coerceAtLeast(displayBounds.left)
        val maxX = (boundRight - effectiveWidth).coerceAtLeast(minX).coerceAtMost(displayMaxX)

        val x = when (edge) {
            BubbleDockEdge.LEFT -> minX
            BubbleDockEdge.RIGHT -> maxX
            BubbleDockEdge.FREE -> {
                val freeMinX = (boundLeft + freeMarginPx).coerceAtMost(maxX)
                val freeMaxX = (boundRight - handleWidth - freeMarginPx).coerceAtLeast(freeMinX)
                val usable = (freeMaxX - freeMinX).coerceAtLeast(0)
                (freeMinX + (usable * xPercent.coerceIn(0f, 1f)).toInt()).coerceIn(minX, maxX)
            }
        }

        val minY = if (isFloating) {
            maxOf(displayBounds.top, anchorBounds.top + floatingTopClearancePx)
        } else {
            maxOf(displayBounds.top + statusBarTop, anchorBounds.top)
        }
        val bottomPad = if (isFloating) bottomClearancePx else maxOf(bottomInset, bottomClearancePx)
        val maxY = (anchorBounds.bottom - handleHeight - bottomPad).coerceAtLeast(minY)
        val y = (anchorBounds.top + (anchorBounds.height * yPercent.coerceIn(0.10f, 0.85f)).toInt())
            .coerceIn(minY, maxY)

        return BubblePlacement(
            x = x,
            y = y,
            minX = minX,
            maxX = maxX,
            minY = minY,
            maxY = maxY
        )
    }

    fun computeSnapResult(
        currentX: Int,
        currentY: Int,
        containerWidth: Int,
        handleWidth: Int,
        pillVisible: Boolean,
        snapToEdge: Boolean,
        displayBounds: ScreenBounds,
        anchorBounds: ScreenBounds,
        safeLeftInset: Int = 0,
        safeRightInset: Int = 0
    ): BubbleSnapResult {
        val isFloating = isFloatingOrMultiWindow(displayBounds, anchorBounds)
        val boundLeft = if (isFloating) {
            anchorBounds.left
        } else {
            maxOf(displayBounds.left + safeLeftInset, anchorBounds.left)
        }
        val boundRight = if (isFloating) {
            anchorBounds.right
        } else {
            minOf(displayBounds.right - safeRightInset, anchorBounds.right)
        }

        val yPercent = ((currentY - anchorBounds.top).toFloat() / anchorBounds.height.coerceAtLeast(1))
            .coerceIn(0.10f, 0.85f)

        return if (snapToEdge) {
            val onRight = (currentX + containerWidth / 2) >= anchorBounds.centerX
            val edge = if (onRight) BubbleDockEdge.RIGHT else BubbleDockEdge.LEFT
            val xPercent = if (onRight) 1.0f else 0.0f
            val targetX = if (onRight) {
                val effectiveW = if (pillVisible) containerWidth else handleWidth
                (boundRight - effectiveW).coerceAtLeast(boundLeft)
            } else {
                boundLeft
            }
            BubbleSnapResult(
                edge = edge,
                xPercent = xPercent,
                yPercent = yPercent,
                targetX = targetX
            )
        } else {
            val usable = (boundRight - handleWidth - boundLeft).coerceAtLeast(1)
            val xPercent = ((currentX - boundLeft).toFloat() / usable).coerceIn(0f, 1f)
            BubbleSnapResult(
                edge = BubbleDockEdge.FREE,
                xPercent = xPercent,
                yPercent = yPercent,
                targetX = currentX
            )
        }
    }

    fun computeBottomSheetBounds(
        displayBounds: ScreenBounds,
        anchorBounds: ScreenBounds,
        minSheetWidthPx: Int
    ): SheetBounds {
        val isFloating = isFloatingOrMultiWindow(displayBounds, anchorBounds)
        if (isFloating && anchorBounds.width < (displayBounds.width * 0.85f).toInt()) {
            val w = anchorBounds.width.coerceAtLeast(minSheetWidthPx).coerceAtMost(displayBounds.width)
            val maxLeft = (displayBounds.right - w).coerceAtLeast(displayBounds.left)
            val x = anchorBounds.left.coerceIn(displayBounds.left, maxLeft)
            return SheetBounds(widthPx = w, x = x, isFloatingAnchored = true)
        }
        return SheetBounds(widthPx = displayBounds.width, x = 0, isFloatingAnchored = false)
    }
}
