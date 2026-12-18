package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.camera.CoordinateMapper
import com.example.camera.HorizonTilt
import com.example.model.CameraUiState
import com.example.model.CompositionResult
import com.example.model.FocusTapIndicator
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.LevelEmerald
import com.example.ui.theme.MutedWhite
import com.example.ui.theme.SoftCyan
import com.example.ui.theme.TranslucentPill
import com.example.ui.theme.TranslucentPillBorder
import java.util.Locale
import kotlin.math.abs

@Composable
fun FramingOverlay(
    uiState: CameraUiState,
    showGrid: Boolean,
    horizonTilt: HorizonTilt,
    focusIndicator: FocusTapIndicator?,
    currentZoom: Float,
    onApplySuggestedZoom: (Float) -> Unit,
    onClearGuidance: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val guidedResult = (uiState as? CameraUiState.Guided)?.result
    val isScanning = uiState is CameraUiState.Scanning

    val infiniteTransition = rememberInfiniteTransition(label = "scanPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )

    val focusScale by animateFloatAsState(
        targetValue = if (focusIndicator != null) 1f else 1.45f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "focusRingScale",
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val viewWidthPx = with(density) { maxWidth.toPx() }
        val viewHeightPx = with(density) { maxHeight.toPx() }

        val targetRect = if (guidedResult != null) {
            CoordinateMapper.mapNormalizedRectToPreview(
                left = guidedResult.left,
                top = guidedResult.top,
                right = guidedResult.right,
                bottom = guidedResult.bottom,
                sourceWidth = guidedResult.sourceWidth,
                sourceHeight = guidedResult.sourceHeight,
                viewWidth = viewWidthPx,
                viewHeight = viewHeightPx,
            )
        } else {
            Rect(
                left = viewWidthPx * 0.14f,
                top = viewHeightPx * 0.2f,
                right = viewWidthPx * 0.86f,
                bottom = viewHeightPx * 0.74f,
            )
        }

        val animLeft by animateFloatAsState(
            targetValue = targetRect.left,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "boxLeft",
        )
        val animTop by animateFloatAsState(
            targetValue = targetRect.top,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "boxTop",
        )
        val animRight by animateFloatAsState(
            targetValue = targetRect.right,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "boxRight",
        )
        val animBottom by animateFloatAsState(
            targetValue = targetRect.bottom,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "boxBottom",
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            if (showGrid) {
                drawRuleOfThirdsGrid(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    color = Color.White.copy(alpha = 0.14f),
                    strokeWidth = 0.8.dp.toPx(),
                )
            }

            if (guidedResult != null) {
                val frameRect = Rect(animLeft, animTop, animRight, animBottom)
                drawDimmedOuterMask(frameRect)

                // Subtle rule-of-thirds lines inside suggested frame
                drawRuleOfThirdsGrid(
                    left = frameRect.left,
                    top = frameRect.top,
                    right = frameRect.right,
                    bottom = frameRect.bottom,
                    color = SoftCyan.copy(alpha = 0.22f),
                    strokeWidth = 0.8.dp.toPx(),
                )

                // Dashed hairline bounding edge
                drawRect(
                    color = SoftCyan.copy(alpha = 0.35f),
                    topLeft = Offset(frameRect.left, frameRect.top),
                    size = Size(frameRect.width, frameRect.height),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
                    ),
                )

                // Glow & crisp L-brackets at corners
                drawCornerBrackets(
                    rect = frameRect,
                    bracketLength = 26.dp.toPx(),
                    strokeWidth = 6.dp.toPx(),
                    color = CyanGlow,
                )
                drawCornerBrackets(
                    rect = frameRect,
                    bracketLength = 26.dp.toPx(),
                    strokeWidth = 2.8.dp.toPx(),
                    color = SoftCyan,
                )
            } else if (isScanning) {
                val scanRect = Rect(
                    left = size.width * 0.14f,
                    top = size.height * 0.2f,
                    right = size.width * 0.86f,
                    bottom = size.height * 0.74f,
                )
                drawCornerBrackets(
                    rect = scanRect,
                    bracketLength = 28.dp.toPx(),
                    strokeWidth = 2.5.dp.toPx(),
                    color = SoftCyan.copy(alpha = pulseAlpha),
                )
            }

            // Real-time horizon tilt level bar (lightweight SensorManager telemetry)
            if (!horizonTilt.isFlat) {
                drawHorizonLevel(
                    tilt = horizonTilt,
                    emphasize = guidedResult != null,
                )
            }

            // Tap-to-focus reticle
            if (focusIndicator != null) {
                val baseRadius = 22.dp.toPx() * focusScale
                drawCircle(
                    color = SoftCyan.copy(alpha = 0.9f),
                    radius = baseRadius,
                    center = Offset(focusIndicator.x, focusIndicator.y),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
                drawCircle(
                    color = CrispWhite.copy(alpha = 0.8f),
                    radius = 3.dp.toPx(),
                    center = Offset(focusIndicator.x, focusIndicator.y),
                )
            }
        }

        // Horizon tilt pill indicator when guided or tilted noticeably
        if (!horizonTilt.isFlat && (guidedResult != null || abs(horizonTilt.tiltDegrees) > 1.8f)) {
            HorizonAngleBadge(
                tilt = horizonTilt,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 16.dp),
            )
        }

        // AI Guidance coaching pill
        AnimatedVisibility(
            visible = guidedResult != null,
            enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it / 3 }),
            exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { it / 3 }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (guidedResult != null) {
                GuidancePill(
                    result = guidedResult,
                    currentZoom = currentZoom,
                    onApplySuggestedZoom = onApplySuggestedZoom,
                    onClearGuidance = onClearGuidance,
                )
            }
        }
    }
}

@Composable
private fun HorizonAngleBadge(
    tilt: HorizonTilt,
    modifier: Modifier = Modifier,
) {
    val accent = if (tilt.isLevel) LevelEmerald else CrispWhite.copy(alpha = 0.88f)
    val label = if (tilt.isLevel) {
        stringResource(R.string.level_label)
    } else {
        String.format(Locale.US, "%+.1f°", tilt.tiltDegrees)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = TranslucentPill,
        border = BorderStroke(1.dp, if (tilt.isLevel) LevelEmerald.copy(alpha = 0.6f) else TranslucentPillBorder),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun GuidancePill(
    result: CompositionResult,
    currentZoom: Float,
    onApplySuggestedZoom: (Float) -> Unit,
    onClearGuidance: () -> Unit,
) {
    val showZoomChip = abs(result.suggestedZoom - currentZoom) > 0.15f && result.suggestedZoom >= 1.05f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .testTag("guidance_pill"),
        shape = RoundedCornerShape(22.dp),
        color = TranslucentPill,
        border = BorderStroke(1.dp, SoftCyan.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SoftCyan.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, SoftCyan.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SoftCyan,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(R.string.score_fmt, result.score),
                            style = MaterialTheme.typography.labelMedium,
                            color = SoftCyan,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = result.guidance,
                    style = MaterialTheme.typography.titleMedium,
                    color = CrispWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                if (showZoomChip) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SoftCyan,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onApplySuggestedZoom(result.suggestedZoom) }
                            .testTag("apply_zoom_chip"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = null,
                                tint = AmoledBlack,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = String.format(Locale.US, "%.1fx", result.suggestedZoom),
                                style = MaterialTheme.typography.labelMedium,
                                color = AmoledBlack,
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onClearGuidance,
                    modifier = Modifier.testTag("clear_guide_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.clear_guide_cd),
                        tint = MutedWhite,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Text(
                text = result.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MutedWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 10.dp),
            )
        }
    }
}

private fun DrawScope.drawRuleOfThirdsGrid(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    color: Color,
    strokeWidth: Float,
) {
    val width = right - left
    val height = bottom - top
    if (width <= 0f || height <= 0f) return

    val x1 = left + width / 3f
    val x2 = left + width * 2f / 3f
    val y1 = top + height / 3f
    val y2 = top + height * 2f / 3f

    drawLine(color = color, start = Offset(x1, top), end = Offset(x1, bottom), strokeWidth = strokeWidth)
    drawLine(color = color, start = Offset(x2, top), end = Offset(x2, bottom), strokeWidth = strokeWidth)
    drawLine(color = color, start = Offset(left, y1), end = Offset(right, y1), strokeWidth = strokeWidth)
    drawLine(color = color, start = Offset(left, y2), end = Offset(right, y2), strokeWidth = strokeWidth)
}

private fun DrawScope.drawDimmedOuterMask(inner: Rect) {
    val maskColor = Color.Black.copy(alpha = 0.28f)
    // Top
    if (inner.top > 0f) {
        drawRect(maskColor, topLeft = Offset.Zero, size = Size(size.width, inner.top))
    }
    // Bottom
    if (inner.bottom < size.height) {
        drawRect(maskColor, topLeft = Offset(0f, inner.bottom), size = Size(size.width, size.height - inner.bottom))
    }
    // Left
    if (inner.left > 0f) {
        drawRect(maskColor, topLeft = Offset(0f, inner.top), size = Size(inner.left, inner.height))
    }
    // Right
    if (inner.right < size.width) {
        drawRect(
            maskColor,
            topLeft = Offset(inner.right, inner.top),
            size = Size(size.width - inner.right, inner.height),
        )
    }
}

private fun DrawScope.drawCornerBrackets(
    rect: Rect,
    bracketLength: Float,
    strokeWidth: Float,
    color: Color,
) {
    val len = minOf(bracketLength, rect.width * 0.35f, rect.height * 0.35f)
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)

    val path = Path().apply {
        // Top-Left
        moveTo(rect.left, rect.top + len)
        lineTo(rect.left, rect.top)
        lineTo(rect.left + len, rect.top)

        // Top-Right
        moveTo(rect.right - len, rect.top)
        lineTo(rect.right, rect.top)
        lineTo(rect.right, rect.top + len)

        // Bottom-Right
        moveTo(rect.right, rect.bottom - len)
        lineTo(rect.right, rect.bottom)
        lineTo(rect.right - len, rect.bottom)

        // Bottom-Left
        moveTo(rect.left + len, rect.bottom)
        lineTo(rect.left, rect.bottom)
        lineTo(rect.left, rect.bottom - len)
    }

    drawPath(path = path, color = color, style = stroke)
}

private fun DrawScope.drawHorizonLevel(
    tilt: HorizonTilt,
    emphasize: Boolean,
) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val referenceHalf = 46.dp.toPx()
    val gapHalf = 14.dp.toPx()
    val baseAlpha = if (emphasize) 0.9f else 0.45f

    // Fixed reference ticks on left & right of center
    val refColor = Color.White.copy(alpha = baseAlpha * 0.55f)
    drawLine(
        color = refColor,
        start = Offset(center.x - referenceHalf, center.y),
        end = Offset(center.x - referenceHalf + 10.dp.toPx(), center.y),
        strokeWidth = 1.5.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawLine(
        color = refColor,
        start = Offset(center.x + referenceHalf - 10.dp.toPx(), center.y),
        end = Offset(center.x + referenceHalf, center.y),
        strokeWidth = 1.5.dp.toPx(),
        cap = StrokeCap.Round,
    )

    // Rotating horizon line
    val lineColor = if (tilt.isLevel) {
        LevelEmerald.copy(alpha = 0.95f)
    } else {
        CrispWhite.copy(alpha = baseAlpha)
    }
    val lineStroke = if (tilt.isLevel) 2.2.dp.toPx() else 1.6.dp.toPx()

    rotate(degrees = -tilt.tiltDegrees, pivot = center) {
        drawLine(
            color = lineColor,
            start = Offset(center.x - referenceHalf + 12.dp.toPx(), center.y),
            end = Offset(center.x - gapHalf, center.y),
            strokeWidth = lineStroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = lineColor,
            start = Offset(center.x + gapHalf, center.y),
            end = Offset(center.x + referenceHalf - 12.dp.toPx(), center.y),
            strokeWidth = lineStroke,
            cap = StrokeCap.Round,
        )
        if (tilt.isLevel) {
            drawCircle(
                color = LevelEmerald,
                radius = 2.5.dp.toPx(),
                center = center,
            )
        }
    }
}
