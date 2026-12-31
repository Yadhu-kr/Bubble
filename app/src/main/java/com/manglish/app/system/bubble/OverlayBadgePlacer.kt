package com.manglish.app.system.bubble

data class BadgeInput(
    val sourceBoundsLeft: Int,
    val sourceBoundsTop: Int,
    val sourceBoundsRight: Int,
    val sourceBoundsBottom: Int,
    val isOutgoing: Boolean,
    val measuredWidth: Int,
    val measuredHeight: Int
)

data class PlacedBadge(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

object OverlayBadgePlacer {

    fun placeBadges(
        inputs: List<BadgeInput>,
        screenWidth: Int,
        minTop: Int,
        maxBottom: Int,
        horizontalMargin: Int,
        verticalGap: Int,
        minLeft: Int = 0,
        maxRight: Int = screenWidth
    ): List<PlacedBadge?> {
        if (inputs.isEmpty() || screenWidth <= 0 || maxBottom <= minTop || maxRight <= minLeft) {
            return List(inputs.size) { null }
        }

        val results = ArrayList<PlacedBadge?>(inputs.size)
        var lastPlacedBottom = minTop - verticalGap

        for (input in inputs) {
            val w = input.measuredWidth.coerceAtLeast(1)
            val h = input.measuredHeight.coerceAtLeast(1)
            val effectiveMinLeft = minLeft + horizontalMargin
            val maxLeft = (maxRight - w - horizontalMargin).coerceAtLeast(effectiveMinLeft)

            val left = if (input.isOutgoing) {
                (input.sourceBoundsRight - w).coerceIn(effectiveMinLeft, maxLeft)
            } else {
                input.sourceBoundsLeft.coerceIn(effectiveMinLeft, maxLeft)
            }

            val bubbleH = (input.sourceBoundsBottom - input.sourceBoundsTop).coerceAtLeast(0)
            val idealTop = if (h < bubbleH) {
                input.sourceBoundsTop + (bubbleH - h) / 2
            } else {
                input.sourceBoundsTop
            }

            val placedTop = idealTop
                .coerceAtLeast(minTop)
                .coerceAtLeast(lastPlacedBottom + verticalGap)

            if (placedTop + h > maxBottom) {
                results.add(null)
                continue
            }

            results.add(PlacedBadge(left = left, top = placedTop, width = w, height = h))
            lastPlacedBottom = placedTop + h
        }

        return results
    }
}
