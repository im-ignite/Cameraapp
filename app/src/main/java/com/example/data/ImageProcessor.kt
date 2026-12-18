package com.example.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.util.Base64
import androidx.camera.core.ImageProxy
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class PreparedFrame(
    val uprightBitmap: Bitmap,
    val jpegBytes: ByteArray,
    val base64Jpeg: String,
    val width: Int,
    val height: Int,
)

object ImageProcessor {

    private const val MAX_ANALYSIS_EDGE_PX = 1024
    private const val ANALYSIS_JPEG_QUALITY = 75

    fun imageProxyToUprightBitmap(imageProxy: ImageProxy): Bitmap {
        val rawBitmap = if (imageProxy.format == ImageFormat.JPEG && imageProxy.planes.isNotEmpty()) {
            val buffer = imageProxy.planes[0].buffer
            val bytes = ByteArray(buffer.remaining())
            buffer.get(bytes)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Unable to decode captured JPEG image.")
        } else {
            imageProxy.toBitmap()
        }
        return rotateBitmap(rawBitmap, imageProxy.imageInfo.rotationDegrees)
    }

    fun prepareFrameForAnalysis(imageProxy: ImageProxy): PreparedFrame {
        val upright = imageProxyToUprightBitmap(imageProxy)
        return prepareBitmapForAnalysis(upright)
    }

    fun prepareBitmapForAnalysis(uprightBitmap: Bitmap): PreparedFrame {
        val downscaled = downscaleLongestEdge(uprightBitmap, MAX_ANALYSIS_EDGE_PX)
        val out = ByteArrayOutputStream()
        downscaled.compress(Bitmap.CompressFormat.JPEG, ANALYSIS_JPEG_QUALITY, out)
        val jpegBytes = out.toByteArray()
        val reEncodedBitmap = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: downscaled
        val base64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        if (downscaled !== uprightBitmap && downscaled !== reEncodedBitmap) {
            downscaled.recycle()
        }
        return PreparedFrame(
            uprightBitmap = reEncodedBitmap,
            jpegBytes = jpegBytes,
            base64Jpeg = base64,
            width = reEncodedBitmap.width,
            height = reEncodedBitmap.height,
        )
    }

    fun rotateBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        val normalized = ((rotationDegrees % 360) + 360) % 360
        if (normalized == 0) return source
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated !== source) {
            source.recycle()
        }
        return rotated
    }

    fun downscaleLongestEdge(source: Bitmap, maxEdgePx: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxEdgePx) return source
        val scale = maxEdgePx.toFloat() / longest.toFloat()
        val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    fun cropNormalized(
        source: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 1 || h <= 1) return source

        val safeLeft = left.coerceIn(0f, 1f)
        val safeTop = top.coerceIn(0f, 1f)
        val safeRight = right.coerceIn(0f, 1f)
        val safeBottom = bottom.coerceIn(0f, 1f)

        val x1 = (minOf(safeLeft, safeRight) * w).roundToInt().coerceIn(0, w - 1)
        val y1 = (minOf(safeTop, safeBottom) * h).roundToInt().coerceIn(0, h - 1)
        val x2 = (maxOf(safeLeft, safeRight) * w).roundToInt().coerceIn(x1 + 1, w)
        val y2 = (maxOf(safeTop, safeBottom) * h).roundToInt().coerceIn(y1 + 1, h)

        return Bitmap.createBitmap(source, x1, y1, x2 - x1, y2 - y1)
    }
}
