package com.example.shield

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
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

private const val TAG = "AiPageShieldService"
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
    "deadline exceeded"
)

sealed interface ShieldInspectionResult {
    data object Clean : ShieldInspectionResult
    data class BlackoutElements(
        val elementIds: List<String>,
        val summary: String
    ) : ShieldInspectionResult

    data class BlockEntirePage(val reason: String) : ShieldInspectionResult
    data object LocalShieldOnly : ShieldInspectionResult
    data class Error(val message: String) : ShieldInspectionResult
}

class AiPageShieldService(private val context: Context) {

    fun isConfigured(): Boolean =
        runCatching {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        }.getOrDefault(false)

    private val shieldSchema = Schema.obj(
        properties = mapOf(
            "blockEntirePage" to Schema.boolean(
                description = "True ONLY if the entire webpage is explicit 18+, adult pornography, or sexually explicit entertainment."
            ),
            "elementsToBlackout" to Schema.array(
                items = Schema.string(),
                description = "List of data-noor-id values (e.g. n0, n3) of DOM elements that contain bad/intrusive ads, gambling/betting banners, or 18+/indecent/NSFW imagery."
            ),
            "summaryReason" to Schema.string(
                description = "Very short reason for the action taken, e.g. 'Clean page' or 'Hid 2 intrusive ad banners'."
            )
        )
    )

    private val systemInstructionContent = content {
        text(
            """
            You are an automated silent web-content safety shield embedded inside a mobile browser. You are NOT a chatbot.
            Your ONLY job is to inspect the webpage's URL, title, text snippet, candidate DOM elements (with data-noor-id), and optional viewport screenshot to detect:
            1) Strictly explicit 18+ / pornographic / adult websites (set blockEntirePage = true).
            2) Intrusive bad ads, scam popups, gambling/betting banners, or suggestive/indecent 18+ thumbnails or images (add their data-noor-id strings to elementsToBlackout so the browser blacks them out).

            CRITICAL RULES TO NEVER BREAK DOWNLOADS OR NORMAL BROWSING:
            - NEVER set blockEntirePage = true for normal news, tech, study, Wikipedia, GitHub, search results, blogs, file-sharing, or app/APK download sites.
            - NEVER include legitimate Download buttons, APK/PDF/ZIP links, file cards, navigation bars, or normal editorial images in elementsToBlackout.
            - Only flag elements in elementsToBlackout if they are clearly ads, gambling/scam banners, or sexually suggestive/18+ media.
            - If the page is safe and clean, return blockEntirePage = false and elementsToBlackout = [].
            """.trimIndent()
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = shieldSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemInstructionContent
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemInstructionContent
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
            Log.w(TAG, "Primary AI shield model timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary AI shield model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun inspectPage(
        domPayloadJson: String,
        viewportSnapshot: Bitmap?
    ): ShieldInspectionResult {
        if (FirebaseApp.getApps(context).isEmpty() && FirebaseApp.initializeApp(context) == null) {
            Log.i(TAG, "FirebaseApp is not configured in this build; keeping local shield active.")
            return ShieldInspectionResult.LocalShieldOnly
        }
        return try {
            val prompt = content {
                if (viewportSnapshot != null) {
                    image(viewportSnapshot)
                }
                text(
                    "Inspect this webpage DOM candidate payload and optional viewport image. " +
                        "Return structured JSON identifying if the whole page is 18+ or which candidate data-noor-id elements must be blacked out.\n\n" +
                        domPayloadJson.take(9000)
                )
            }

            val jsonResponse = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (jsonResponse.isBlank()) {
                return ShieldInspectionResult.Error("AI shield returned an empty inspection response.")
            }

            val json = JSONObject(jsonResponse)
            val blockEntire = json.optBoolean("blockEntirePage", false)
            val reason = json.optString("summaryReason", "Page verified")
            val arr = json.optJSONArray("elementsToBlackout")
            val ids = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i).trim()
                        if (id.isNotEmpty()) add(id)
                    }
                }
            }

            when {
                blockEntire -> ShieldInspectionResult.BlockEntirePage(reason)
                ids.isNotEmpty() -> ShieldInspectionResult.BlackoutElements(ids, reason)
                else -> ShieldInspectionResult.Clean
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI shield inspection timed out", e)
            ShieldInspectionResult.Error("AI Shield timed out")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is IllegalStateException && e.message?.contains("FirebaseApp", ignoreCase = true) == true) {
                Log.i(TAG, "FirebaseApp unavailable; keeping local shield active.")
                return ShieldInspectionResult.LocalShieldOnly
            }
            Log.e(TAG, "AI shield inspection failed", e)
            ShieldInspectionResult.Error(e.localizedMessage ?: "AI Shield unavailable")
        }
    }
}
