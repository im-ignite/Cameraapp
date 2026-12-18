package com.example.camera

import androidx.compose.ui.geometry.Rect
import kotlin.math.max

object CoordinateMapper {

    /**
     * Maps normalized bounding box coordinates [0f..1f] from an upright source image
     * onto a PreviewView viewport configured with ScaleType.FILL_CENTER.
     */
    fun mapNormalizedRectToPreview(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        sourceWidth: Int,
        sourceHeight: Int,
        viewWidth: Float,
        viewHeight: Float,
    ): Rect {
        if (sourceWidth <= 0 || sourceHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) {
            return Rect.Zero
        }

        val srcW = sourceWidth.toFloat()
        val srcH = sourceHeight.toFloat()

        // FILL_CENTER scales uniformly to fill both dimensions and center-crops overflow.
        val scale = max(viewWidth / srcW, viewHeight / srcH)
        val scaledWidth = srcW * scale
        val scaledHeight = srcH * scale
        val offsetX = (viewWidth - scaledWidth) / 2f
        val offsetY = (viewHeight - scaledHeight) / 2f

        val mappedLeft = (offsetX + left.coerceIn(0f, 1f) * scaledWidth).coerceIn(0f, viewWidth)
        val mappedTop = (offsetY + top.coerceIn(0f, 1f) * scaledHeight).coerceIn(0f, viewHeight)
        val mappedRight = (offsetX + right.coerceIn(0f, 1f) * scaledWidth).coerceIn(0f, viewWidth)
        val mappedBottom = (offsetY + bottom.coerceIn(0f, 1f) * scaledHeight).coerceIn(0f, viewHeight)

        val finalLeft = minOf(mappedLeft, mappedRight)
        val finalRight = maxOf(mappedLeft, mappedRight).coerceAtLeast((finalLeft + 24f).coerceAtMost(viewWidth))
        val finalTop = minOf(mappedTop, mappedBottom)
        val finalBottom = maxOf(mappedTop, mappedBottom).coerceAtLeast((finalTop + 24f).coerceAtMost(viewHeight))

        return Rect(
            left = finalLeft,
            top = finalTop,
            right = finalRight,
            bottom = finalBottom,
        )
    }
}
