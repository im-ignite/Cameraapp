package com.example

import com.example.camera.CoordinateMapper
import com.example.model.CompositionResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `validated composition clamps out of range and degenerate coordinates`() {
        val result = CompositionResult.validated(
            left = 0.9f,
            top = -0.3f,
            right = 0.92f,
            bottom = 1.4f,
            score = 99,
            suggestedZoom = 12f,
            guidance = "  ",
            reason = "",
            sourceWidth = 768,
            sourceHeight = 1024,
        )

        assertTrue(result.left in 0f..1f)
        assertTrue(result.right in 0f..1f)
        assertTrue(result.top in 0f..1f)
        assertTrue(result.bottom in 0f..1f)
        assertTrue(result.right - result.left >= 0.119f)
        assertTrue(result.bottom - result.top >= 0.119f)
        assertEquals(10, result.score)
        assertEquals(5.0f, result.suggestedZoom, 0.001f)
        assertTrue(result.guidance.isNotBlank())
        assertTrue(result.reason.isNotBlank())
    }

    @Test
    fun `fill center coordinate mapper accounts for tall screen horizontal crop`() {
        // 3:4 portrait source (768x1024) inside 9:20 tall screen (1080x2400)
        // scale = max(1080/768 = 1.40625, 2400/1024 = 2.34375) = 2.34375
        // scaledWidth = 768 * 2.34375 = 1800, offsetX = (1080 - 1800) / 2 = -360
        val mapped = CoordinateMapper.mapNormalizedRectToPreview(
            left = 0.5f,
            top = 0.25f,
            right = 0.75f,
            bottom = 0.75f,
            sourceWidth = 768,
            sourceHeight = 1024,
            viewWidth = 1080f,
            viewHeight = 2400f,
        )

        // left = -360 + 0.5 * 1800 = 540
        // right = -360 + 0.75 * 1800 = 990
        assertEquals(540f, mapped.left, 0.5f)
        assertEquals(600f, mapped.top, 0.5f)
        assertEquals(990f, mapped.right, 0.5f)
        assertEquals(1800f, mapped.bottom, 0.5f)
    }
}
