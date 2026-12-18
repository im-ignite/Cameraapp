package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.model.CompositionResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException

// Swap model IDs here if needed.
const val PRIMARY_COMPOSITION_MODEL = "gemini-4-hydrogen"
const val FALLBACK_COMPOSITION_MODEL = "gemini-3.5-flash-lite"

private const val TAG = "CompositionAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

interface CompositionAnalyzer {
    suspend fun analyzeFrame(frame: PreparedFrame): CompositionResult
}

class OfflineException(message: String) : IOException(message)

class FirebaseCompositionAnalyzer(
    private val context: Context,
) : CompositionAnalyzer {

    private val compositionSchema = Schema.obj(
        properties = mapOf(
            "left" to Schema.double(
                description = "Normalized left coordinate (0.0 to 1.0) of the recommended framing box on the upright image."
            ),
            "top" to Schema.double(
                description = "Normalized top coordinate (0.0 to 1.0) of the recommended framing box on the upright image."
            ),
            "right" to Schema.double(
                description = "Normalized right coordinate (0.0 to 1.0) of the recommended framing box on the upright image."
            ),
            "bottom" to Schema.double(
                description = "Normalized bottom coordinate (0.0 to 1.0) of the recommended framing box on the upright image."
            ),
            "score" to Schema.integer(
                description = "Current shot composition score from 1 (poor) to 10 (excellent)."
            ),
            "suggestedZoom" to Schema.double(
                description = "Recommended optical/digital zoom factor such as 1.0, 1.5, or 2.0."
            ),
            "guidance" to Schema.string(
                description = "Short actionable camera coaching cue under 8 words, e.g. Move slightly left and tilt down."
            ),
            "reason" to Schema.string(
                description = "One short sentence explaining why this framing works for light, subject, and lines."
            ),
        ),
    )

    private val systemPrompt = content {
        text(
            "You are an expert editorial and street photographer guiding a mobile camera user. " +
                "Analyze the upright viewfinder frame for light direction, main subject placement, " +
                "leading lines, negative space, and rule-of-thirds balance. " +
                "Return the optimal framing rectangle in normalized [0.0..1.0] coordinates, " +
                "a 1-10 composition score for the current frame, a practical zoom factor (1.0 to 4.0), " +
                "a concise movement cue under 8 words, and one short reason sentence."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = compositionSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH thinking and rejects MINIMAL; LOW minimizes latency safely.
        Firebase.ai.generativeModel(
            modelName = PRIMARY_COMPOSITION_MODEL,
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt,
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_COMPOSITION_MODEL,
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt,
        )
    }

    override suspend fun analyzeFrame(frame: PreparedFrame): CompositionResult {
        if (!isOnline()) {
            throw OfflineException("You appear offline. Connect to analyze framing.")
        }

        val prompt = content {
            image(frame.uprightBitmap)
            text(
                "Analyze light, subject placement, leading lines, and edge clutter in this " +
                    "${frame.width}x${frame.height} upright frame. Output the structured JSON framing result."
            )
        }

        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Vision model returned an empty response.")
        }

        return parseCompositionJson(
            jsonString = rawJson,
            sourceWidth = frame.width,
            sourceHeight = frame.height,
        )
    }

    private fun parseCompositionJson(
        jsonString: String,
        sourceWidth: Int,
        sourceHeight: Int,
    ): CompositionResult {
        val json = JSONObject(jsonString)
        val left = json.optDouble("left", 0.15).toFloat()
        val top = json.optDouble("top", 0.15).toFloat()
        val right = json.optDouble("right", 0.85).toFloat()
        val bottom = json.optDouble("bottom", 0.85).toFloat()
        val score = json.optInt("score", 7)
        val suggestedZoom = json.optDouble("suggestedZoom", 1.0).toFloat()
        val guidance = json.optString("guidance", "Center subject on rule-of-thirds")
        val reason = json.optString("reason", "Cleaner framing balances light and subject weight.")

        return CompositionResult.validated(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            score = score,
            suggestedZoom = suggestedZoom,
            guidance = guidance,
            reason = reason,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary vision model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary vision model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
