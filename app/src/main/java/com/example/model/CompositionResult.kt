package com.example.model

import kotlin.math.max
import kotlin.math.min

data class CompositionResult(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val score: Int,
    val suggestedZoom: Float,
    val guidance: String,
    val reason: String,
    val sourceWidth: Int,
    val sourceHeight: Int,
) {
    companion object {
        private const val MIN_BOX_SPAN = 0.12f

        fun validated(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            score: Int,
            suggestedZoom: Float,
            guidance: String,
            reason: String,
            sourceWidth: Int,
            sourceHeight: Int,
        ): CompositionResult {
            val safeLeft = left.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.15f
            val safeTop = top.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.15f
            val safeRight = right.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.85f
            val safeBottom = bottom.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.85f

            var normLeft = min(safeLeft, safeRight)
            var normRight = max(safeLeft, safeRight)
            if (normRight - normLeft < MIN_BOX_SPAN) {
                val centerX = ((normLeft + normRight) / 2f).coerceIn(MIN_BOX_SPAN / 2f, 1f - MIN_BOX_SPAN / 2f)
                normLeft = (centerX - MIN_BOX_SPAN / 2f).coerceIn(0f, 1f - MIN_BOX_SPAN)
                normRight = (normLeft + MIN_BOX_SPAN).coerceIn(normLeft + MIN_BOX_SPAN, 1f)
            }

            var normTop = min(safeTop, safeBottom)
            var normBottom = max(safeTop, safeBottom)
            if (normBottom - normTop < MIN_BOX_SPAN) {
                val centerY = ((normTop + normBottom) / 2f).coerceIn(MIN_BOX_SPAN / 2f, 1f - MIN_BOX_SPAN / 2f)
                normTop = (centerY - MIN_BOX_SPAN / 2f).coerceIn(0f, 1f - MIN_BOX_SPAN)
                normBottom = (normTop + MIN_BOX_SPAN).coerceIn(normTop + MIN_BOX_SPAN, 1f)
            }

            val cleanZoom = suggestedZoom.takeIf { it.isFinite() }?.coerceIn(1.0f, 5.0f) ?: 1.0f
            val cleanScore = score.coerceIn(1, 10)
            val cleanGuidance = guidance.trim().ifBlank { "Center subject on rule-of-thirds" }
            val cleanReason = reason.trim().ifBlank { "Balanced subject placement and cleaner edge framing." }

            return CompositionResult(
                left = normLeft,
                top = normTop,
                right = normRight,
                bottom = normBottom,
                score = cleanScore,
                suggestedZoom = cleanZoom,
                guidance = cleanGuidance,
                reason = cleanReason,
                sourceWidth = max(1, sourceWidth),
                sourceHeight = max(1, sourceHeight),
            )
        }
    }
}
