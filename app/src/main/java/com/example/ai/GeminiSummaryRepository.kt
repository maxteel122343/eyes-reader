package com.example.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiSummaryRepo"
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

sealed interface AiSummaryState {
    data object Idle : AiSummaryState
    data object Loading : AiSummaryState
    data class Streaming(val text: String) : AiSummaryState
    data class Success(val text: String) : AiSummaryState
    data class Error(val message: String) : AiSummaryState
}

class GeminiSummaryRepository {

    private val systemPrompt: Content by lazy {
        content {
            text(
                "You are an expression and gesture telemetry analyst for the VibeViz app. " +
                    "Analyze ONLY the aggregated numeric blendshape statistics and gesture event counts provided. " +
                    "Write a crisp, insightful 3-to-4 sentence summary with concrete percentages, peak trends, " +
                    "and one actionable observation. Do not invent data or mention sending photos or video.",
            )
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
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

    fun streamSummary(prompt: String): Flow<AiSummaryState> = flow {
        emit(AiSummaryState.Loading)
        try {
            val text = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    collectStream(primaryModel, prompt) { emit(it) }
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    collectStream(fallbackModel, prompt) { emit(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                Log.w(TAG, "Primary model hit transient error; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    collectStream(fallbackModel, prompt) { emit(it) }
                }
            }

            if (text.isNotBlank()) {
                emit(AiSummaryState.Success(text))
            } else {
                emit(AiSummaryState.Error("Model returned an empty summary."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Summary generation timed out after fallback attempt", e)
            emit(AiSummaryState.Error("Summary request timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Summary generation failed", e)
            emit(AiSummaryState.Error(e.localizedMessage ?: "Failed to generate AI summary."))
        }
    }

    private suspend fun collectStream(
        model: GenerativeModel,
        prompt: String,
        onState: suspend (AiSummaryState) -> Unit,
    ): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                onState(AiSummaryState.Streaming(buffer.toString()))
            }
        }
        return buffer.toString()
    }
}
