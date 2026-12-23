package com.example.ui.expressions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiSummaryState
import com.example.ai.GeminiSummaryRepository
import com.example.vision.ExpressionSample
import com.example.vision.VisionFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExpressionsUiState(
    val cameraEnabled: Boolean = false,
    val faceDetected: Boolean = false,
    val fps: Float = 0f,
    val samples: List<ExpressionSample> = emptyList(),
    val enabledSeries: Set<String> = setOf("joy", "surprise", "focus", "tension", "blink"),
    val dominantExpression: String = "Neutral",
    val latestBlendshapes: Map<String, Float> = emptyMap(),
    val aiSummary: AiSummaryState = AiSummaryState.Idle,
)

class ExpressionsViewModel(
    private val aiRepository: GeminiSummaryRepository = GeminiSummaryRepository(),
) : ViewModel() {

    private val maxHistory = 60
    private val emaAlpha = 0.28f
    private var prevSample: ExpressionSample? = null
    private var lastSampledMs = 0L

    private val _uiState = MutableStateFlow(ExpressionsUiState())
    val uiState: StateFlow<ExpressionsUiState> = _uiState.asStateFlow()

    fun setCameraEnabled(enabled: Boolean) {
        _uiState.update { it.copy(cameraEnabled = enabled) }
    }

    fun toggleSeries(id: String) {
        _uiState.update { state ->
            val next = if (id in state.enabledSeries && state.enabledSeries.size > 1) {
                state.enabledSeries - id
            } else {
                state.enabledSeries + id
            }
            state.copy(enabledSeries = next)
        }
    }

    fun clearHistory() {
        prevSample = null
        lastSampledMs = 0L
        _uiState.update {
            it.copy(
                samples = emptyList(),
                dominantExpression = "Neutral",
                aiSummary = AiSummaryState.Idle,
            )
        }
    }

    fun onVisionFrame(frame: VisionFrame) {
        if (!_uiState.value.cameraEnabled) return
        val bs = frame.faceFrame.blendshapes
        if (!frame.faceFrame.faceDetected || bs.isEmpty()) {
            _uiState.update { it.copy(faceDetected = false, fps = frame.fps) }
            return
        }

        // Throttle chart sampling to ~8 Hz for readable curves and smooth recomposition.
        val shouldAppend = frame.timestampMs - lastSampledMs >= 120L

        val rawJoy = ((bs["mouthSmileLeft"] ?: 0f) + (bs["mouthSmileRight"] ?: 0f)) * 0.5f
        val rawSurprise = (
            (bs["browInnerUp"] ?: 0f) +
                (bs["browOuterUpLeft"] ?: 0f) +
                (bs["browOuterUpRight"] ?: 0f) +
                (bs["jawOpen"] ?: 0f)
            ) * 0.25f
        val rawFocus = ((bs["eyeSquintLeft"] ?: 0f) + (bs["eyeSquintRight"] ?: 0f)) * 0.5f
        val rawTension = (
            (bs["browDownLeft"] ?: 0f) +
                (bs["browDownRight"] ?: 0f) +
                (bs["mouthFrownLeft"] ?: 0f) +
                (bs["mouthFrownRight"] ?: 0f)
            ) * 0.25f
        val rawBlink = ((bs["eyeBlinkLeft"] ?: 0f) + (bs["eyeBlinkRight"] ?: 0f)) * 0.5f
        val gazeRight = ((bs["eyeLookOutRight"] ?: 0f) + (bs["eyeLookInLeft"] ?: 0f)) * 0.5f
        val gazeLeft = ((bs["eyeLookOutLeft"] ?: 0f) + (bs["eyeLookInRight"] ?: 0f)) * 0.5f
        val rawGaze = (gazeRight - gazeLeft).coerceIn(-1f, 1f)

        val prev = prevSample
        val smoothed = if (prev == null) {
            ExpressionSample(frame.timestampMs, rawJoy, rawSurprise, rawFocus, rawTension, rawBlink, rawGaze)
        } else {
            ExpressionSample(
                timestampMs = frame.timestampMs,
                joy = prev.joy + emaAlpha * (rawJoy - prev.joy),
                surprise = prev.surprise + emaAlpha * (rawSurprise - prev.surprise),
                focus = prev.focus + emaAlpha * (rawFocus - prev.focus),
                tension = prev.tension + emaAlpha * (rawTension - prev.tension),
                blink = prev.blink + emaAlpha * (rawBlink - prev.blink),
                gazeOffset = prev.gazeOffset + emaAlpha * (rawGaze - prev.gazeOffset),
            )
        }
        prevSample = smoothed

        val dominant = listOf(
            "Joy / Smile" to smoothed.joy,
            "Surprise / Brow" to smoothed.surprise,
            "Focused Squint" to smoothed.focus,
            "Tension / Furrow" to smoothed.tension,
        ).maxByOrNull { it.second }?.let { (label, score) ->
            if (score >= 0.16f) label else "Neutral"
        } ?: "Neutral"

        if (shouldAppend) {
            lastSampledMs = frame.timestampMs
            _uiState.update { state ->
                val updated = (state.samples + smoothed).takeLast(maxHistory)
                state.copy(
                    faceDetected = true,
                    fps = frame.fps,
                    samples = updated,
                    dominantExpression = dominant,
                    latestBlendshapes = bs,
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    faceDetected = true,
                    fps = frame.fps,
                    dominantExpression = dominant,
                )
            }
        }
    }

    fun generateAiSummary() {
        val samples = _uiState.value.samples
        if (samples.size < 3) return

        val avgJoy = samples.map { it.joy }.average() * 100
        val avgSurprise = samples.map { it.surprise }.average() * 100
        val avgFocus = samples.map { it.focus }.average() * 100
        val avgTension = samples.map { it.tension }.average() * 100
        val avgBlink = samples.map { it.blink }.average() * 100
        val peakJoy = samples.maxOf { it.joy } * 100
        val peakSurprise = samples.maxOf { it.surprise } * 100
        val peakTension = samples.maxOf { it.tension } * 100

        val prompt = buildString {
            appendLine("Summarize these smoothed MediaPipe Face Landmarker blendshape statistics:")
            appendLine("Samples collected: ${samples.size} (approx ${(samples.size * 0.12f).toInt()}s window)")
            appendLine("Dominant state right now: ${_uiState.value.dominantExpression}")
            appendLine("Average scores: Joy=${"%.1f".format(avgJoy)}%, Surprise=${"%.1f".format(avgSurprise)}%, Focus=${"%.1f".format(avgFocus)}%, Tension=${"%.1f".format(avgTension)}%, Blink=${"%.1f".format(avgBlink)}%")
            appendLine("Peak scores: Joy=${"%.1f".format(peakJoy)}%, Surprise=${"%.1f".format(peakSurprise)}%, Tension=${"%.1f".format(peakTension)}%")
        }

        viewModelScope.launch {
            aiRepository.streamSummary(prompt).collect { result ->
                _uiState.update { it.copy(aiSummary = result) }
            }
        }
    }
}
