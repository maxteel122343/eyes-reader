package com.example.ui.gestures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiSummaryState
import com.example.ai.GeminiSummaryRepository
import com.example.vision.GestureEventRecord
import com.example.vision.GestureSessionSample
import com.example.vision.HandGestureLabel
import com.example.vision.VisionFrame
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RecordingStatus {
    STOPPED,
    RECORDING,
    PAUSED,
}

data class GesturesUiState(
    val cameraEnabled: Boolean = false,
    val recordingStatus: RecordingStatus = RecordingStatus.STOPPED,
    val sessionDurationMs: Long = 0L,
    val handCount: Int = 0,
    val activeHandGestures: List<String> = emptyList(),
    val activeFaceCue: String = "Neutral",
    val samples: List<GestureSessionSample> = emptyList(),
    val enabledSeries: Set<String> = setOf("openness", "pinch", "expressiveness", "velocity"),
    val events: List<GestureEventRecord> = emptyList(),
    val aiSummary: AiSummaryState = AiSummaryState.Idle,
)

class GesturesViewModel(
    private val aiRepository: GeminiSummaryRepository = GeminiSummaryRepository(),
) : ViewModel() {

    private val maxHistory = 60
    private var lastSampledMs = 0L
    private var lastTickMs = 0L
    private var lastOpenness = 0f
    private var lastHandLabel = HandGestureLabel.NONE
    private var lastFaceCue = "Neutral"
    private val allSessionSamples = mutableListOf<GestureSessionSample>()

    private val _uiState = MutableStateFlow(GesturesUiState())
    val uiState: StateFlow<GesturesUiState> = _uiState.asStateFlow()

    fun setCameraEnabled(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                cameraEnabled = enabled,
                recordingStatus = if (!enabled && state.recordingStatus == RecordingStatus.RECORDING) {
                    RecordingStatus.PAUSED
                } else {
                    state.recordingStatus
                },
            )
        }
        lastTickMs = 0L
    }

    fun playOrResumeSession() {
        _uiState.update { state ->
            if (state.recordingStatus == RecordingStatus.STOPPED) {
                allSessionSamples.clear()
                lastSampledMs = 0L
                lastTickMs = 0L
                state.copy(
                    recordingStatus = RecordingStatus.RECORDING,
                    sessionDurationMs = 0L,
                    samples = emptyList(),
                    events = emptyList(),
                    aiSummary = AiSummaryState.Idle,
                )
            } else {
                lastTickMs = 0L
                state.copy(recordingStatus = RecordingStatus.RECORDING)
            }
        }
    }

    fun pauseSession() {
        lastTickMs = 0L
        _uiState.update { state ->
            if (state.recordingStatus == RecordingStatus.RECORDING) {
                state.copy(recordingStatus = RecordingStatus.PAUSED)
            } else {
                state
            }
        }
    }

    fun stopSession() {
        lastTickMs = 0L
        _uiState.update { it.copy(recordingStatus = RecordingStatus.STOPPED) }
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

    fun onVisionFrame(frame: VisionFrame) {
        if (!_uiState.value.cameraEnabled) return

        val hands = frame.hands
        val primaryHand = hands.firstOrNull()
        val openness = primaryHand?.openness ?: 0f
        val pinch = primaryHand?.pinchProximity ?: 0f
        val bs = frame.faceFrame.blendshapes
        val smile = ((bs["mouthSmileLeft"] ?: 0f) + (bs["mouthSmileRight"] ?: 0f)) * 0.5f
        val browUp = ((bs["browOuterUpLeft"] ?: 0f) + (bs["browOuterUpRight"] ?: 0f)) * 0.5f
        val blink = ((bs["eyeBlinkLeft"] ?: 0f) + (bs["eyeBlinkRight"] ?: 0f)) * 0.5f
        val expressiveness = (smile * 0.45f + browUp * 0.35f + blink * 0.2f).coerceIn(0f, 1f)
        val velocity = (abs(openness - lastOpenness) * 4f).coerceIn(0f, 1f)
        lastOpenness = openness

        val faceCue = when {
            smile >= 0.35f -> "Smiling"
            browUp >= 0.35f -> "Brow Raise"
            blink >= 0.55f -> "Blink"
            else -> "Neutral"
        }

        val currentHandGesture = primaryHand?.gesture ?: HandGestureLabel.NONE
        val handLabels = hands.map { "${it.handedness}: ${it.gesture.displayName}" }

        val isRecording = _uiState.value.recordingStatus == RecordingStatus.RECORDING
        val dt = if (isRecording && lastTickMs > 0L) (frame.timestampMs - lastTickMs).coerceIn(0L, 500L) else 0L
        if (isRecording) lastTickMs = frame.timestampMs

        val newEvents = mutableListOf<GestureEventRecord>()
        if (isRecording) {
            if (currentHandGesture != HandGestureLabel.NONE && currentHandGesture != lastHandLabel) {
                newEvents.add(GestureEventRecord(frame.timestampMs, "Hand", currentHandGesture.displayName))
            }
            if (faceCue != "Neutral" && faceCue != lastFaceCue) {
                newEvents.add(GestureEventRecord(frame.timestampMs, "Face", faceCue))
            }
        }
        lastHandLabel = currentHandGesture
        lastFaceCue = faceCue

        val shouldAppend = frame.timestampMs - lastSampledMs >= 130L
        if (shouldAppend) {
            lastSampledMs = frame.timestampMs
            val sample = GestureSessionSample(
                timestampMs = frame.timestampMs,
                handOpenness = openness,
                pinchProximity = pinch,
                faceExpressiveness = expressiveness,
                gestureVelocity = velocity,
            )
            if (isRecording) {
                allSessionSamples.add(sample)
            }
            _uiState.update { state ->
                val updatedSamples = if (state.recordingStatus == RecordingStatus.PAUSED) {
                    state.samples
                } else {
                    (state.samples + sample).takeLast(maxHistory)
                }
                state.copy(
                    sessionDurationMs = state.sessionDurationMs + dt,
                    handCount = hands.size,
                    activeHandGestures = handLabels,
                    activeFaceCue = faceCue,
                    samples = updatedSamples,
                    events = if (newEvents.isNotEmpty()) (newEvents + state.events).take(12) else state.events,
                )
            }
        } else {
            _uiState.update { state ->
                state.copy(
                    sessionDurationMs = state.sessionDurationMs + dt,
                    handCount = hands.size,
                    activeHandGestures = handLabels,
                    activeFaceCue = faceCue,
                    events = if (newEvents.isNotEmpty()) (newEvents + state.events).take(12) else state.events,
                )
            }
        }
    }

    fun generateAiSummary() {
        val data = if (allSessionSamples.size >= 3) allSessionSamples else _uiState.value.samples
        if (data.size < 3) return

        val avgOpen = data.map { it.handOpenness }.average() * 100
        val avgPinch = data.map { it.pinchProximity }.average() * 100
        val avgFace = data.map { it.faceExpressiveness }.average() * 100
        val peakVelocity = data.maxOf { it.gestureVelocity } * 100
        val eventCounts = _uiState.value.events.groupingBy { "${it.source}:${it.label}" }.eachCount()

        val prompt = buildString {
            appendLine("Summarize this combined MediaPipe Hand + Face Landmarker telemetry session:")
            appendLine("Session duration ms: ${_uiState.value.sessionDurationMs}")
            appendLine("Numeric samples: ${data.size}")
            appendLine("Avg Hand Openness=${"%.1f".format(avgOpen)}%, Avg Pinch Proximity=${"%.1f".format(avgPinch)}%, Avg Facial Expressiveness=${"%.1f".format(avgFace)}%, Peak Gesture Velocity=${"%.1f".format(peakVelocity)}%")
            appendLine("Detected gesture counts: ${if (eventCounts.isEmpty()) "None yet" else eventCounts.toString()}")
        }

        viewModelScope.launch {
            aiRepository.streamSummary(prompt).collect { result ->
                _uiState.update { it.copy(aiSummary = result) }
            }
        }
    }
}
