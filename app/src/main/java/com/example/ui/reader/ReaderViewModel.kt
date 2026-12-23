package com.example.ui.reader

import androidx.lifecycle.ViewModel
import com.example.vision.CalibrationPhase
import com.example.vision.CalibrationState
import com.example.vision.FaceFrame
import com.example.vision.FacialGestureEngine
import com.example.vision.GestureMeterReading
import com.example.vision.ReaderGestureType
import com.example.vision.SensitivityPreset
import com.example.vision.VisionFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ReaderUiState(
    val facialControlEnabled: Boolean = false,
    val permissionDenied: Boolean = false,
    val passageIndex: Int = 0,
    val currentWordIndex: Int = 0,
    val fontSizeSp: Float = 20f,
    val faceDetected: Boolean = false,
    val blendshapeCount: Int = 0,
    val invertSideMapping: Boolean = false,
    val sensitivityPreset: SensitivityPreset = SensitivityPreset.HIGH,
    val headYawNormalized: Float = 0f,
    val calibration: CalibrationState = CalibrationState(),
    val lastRecognizedGesture: ReaderGestureType = ReaderGestureType.NONE,
    val lastRecognizedDirection: Int = 0,
    val lastTriggerSeq: Long = 0L,
    val waitingForNeutral: Boolean = false,
    val symmetricSuppressed: Boolean = false,
    val meters: List<GestureMeterReading> = emptyList(),
    val showCalibrationSheet: Boolean = false,
) {
    val activePassage: ReaderPassage
        get() = ReaderPassages.all[passageIndex.coerceIn(0, ReaderPassages.all.lastIndex)]
}

/**
 * Isolated state holder for the facial gesture-controlled Reader mode.
 * Shares zero mutable state with Expressions or Gestures tabs.
 */
class ReaderViewModel(
    private val gestureEngine: FacialGestureEngine = FacialGestureEngine(),
) : ViewModel() {

    private var autoCalibrateOnNextFace = false

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    fun setFacialControlEnabled(enabled: Boolean) {
        if (!enabled) {
            autoCalibrateOnNextFace = false
            gestureEngine.resetAll()
            _uiState.update {
                it.copy(
                    facialControlEnabled = false,
                    faceDetected = false,
                    blendshapeCount = 0,
                    calibration = CalibrationState(),
                    waitingForNeutral = false,
                    symmetricSuppressed = false,
                    meters = emptyList(),
                )
            }
        } else {
            // Auto-arm calibration when the first valid face frame arrives so gestures work immediately.
            autoCalibrateOnNextFace = true
            _uiState.update {
                it.copy(
                    facialControlEnabled = true,
                    permissionDenied = false,
                    calibration = gestureEngine.currentCalibrationState(),
                )
            }
        }
    }

    fun toggleInvertSideMapping() {
        val next = !_uiState.value.invertSideMapping
        gestureEngine.invertSideMapping = next
        _uiState.update { it.copy(invertSideMapping = next) }
    }

    fun setSensitivityPreset(preset: SensitivityPreset) {
        gestureEngine.updateConfig(com.example.vision.GestureEngineConfig.forPreset(preset))
        _uiState.update { it.copy(sensitivityPreset = preset) }
    }

    fun onPermissionDenied() {
        autoCalibrateOnNextFace = false
        gestureEngine.resetAll()
        _uiState.update {
            it.copy(
                facialControlEnabled = false,
                permissionDenied = true,
                faceDetected = false,
                blendshapeCount = 0,
                calibration = CalibrationState(),
            )
        }
    }

    fun setShowCalibrationSheet(show: Boolean) {
        _uiState.update { it.copy(showCalibrationSheet = show) }
    }

    fun startCalibration() {
        autoCalibrateOnNextFace = false
        gestureEngine.startCalibration()
        _uiState.update {
            it.copy(
                calibration = gestureEngine.currentCalibrationState(),
                lastRecognizedGesture = ReaderGestureType.NONE,
                lastRecognizedDirection = 0,
                waitingForNeutral = false,
            )
        }
    }

    fun nextWord() {
        _uiState.update { state ->
            val lastIdx = (state.activePassage.words.size - 1).coerceAtLeast(0)
            state.copy(currentWordIndex = (state.currentWordIndex + 1).coerceAtMost(lastIdx))
        }
    }

    fun previousWord() {
        _uiState.update { state ->
            state.copy(currentWordIndex = (state.currentWordIndex - 1).coerceAtLeast(0))
        }
    }

    fun jumpToWord(index: Int) {
        _uiState.update { state ->
            val lastIdx = (state.activePassage.words.size - 1).coerceAtLeast(0)
            state.copy(currentWordIndex = index.coerceIn(0, lastIdx))
        }
    }

    fun resetReadingPosition() {
        _uiState.update {
            it.copy(
                currentWordIndex = 0,
                lastRecognizedGesture = ReaderGestureType.NONE,
                lastRecognizedDirection = 0,
            )
        }
    }

    fun selectPassage(index: Int) {
        _uiState.update {
            it.copy(
                passageIndex = index.coerceIn(0, ReaderPassages.all.lastIndex),
                currentWordIndex = 0,
                lastRecognizedGesture = ReaderGestureType.NONE,
                lastRecognizedDirection = 0,
            )
        }
    }

    fun adjustFontSize(deltaSp: Float) {
        _uiState.update { state ->
            state.copy(fontSizeSp = (state.fontSizeSp + deltaSp).coerceIn(15f, 30f))
        }
    }

    fun onVisionFrame(frame: VisionFrame) {
        if (!_uiState.value.facialControlEnabled) return
        processFaceFrame(frame.faceFrame)
    }

    fun processFaceFrame(faceFrame: FaceFrame) {
        if (!_uiState.value.facialControlEnabled) return

        // Automatically capture neutral baseline on the first detected face frame after toggle-on.
        if (autoCalibrateOnNextFace && faceFrame.faceDetected) {
            autoCalibrateOnNextFace = false
            gestureEngine.startCalibration()
        }

        val snapshot = gestureEngine.processFrame(faceFrame)
        val triggered = snapshot.triggeredGesture

        _uiState.update { state ->
            val nextWordIndex = if (triggered != ReaderGestureType.NONE && triggered.direction != 0) {
                val lastIdx = (state.activePassage.words.size - 1).coerceAtLeast(0)
                (state.currentWordIndex + triggered.direction).coerceIn(0, lastIdx)
            } else {
                state.currentWordIndex
            }

            state.copy(
                faceDetected = faceFrame.faceDetected,
                blendshapeCount = faceFrame.blendshapeCount,
                headYawNormalized = snapshot.headYawNormalized,
                currentWordIndex = nextWordIndex,
                calibration = snapshot.calibration,
                waitingForNeutral = snapshot.waitingForNeutral,
                symmetricSuppressed = snapshot.symmetricSuppressed,
                meters = snapshot.meters,
                lastRecognizedGesture = if (triggered != ReaderGestureType.NONE) {
                    triggered
                } else {
                    state.lastRecognizedGesture
                },
                lastRecognizedDirection = if (triggered != ReaderGestureType.NONE) {
                    triggered.direction
                } else {
                    state.lastRecognizedDirection
                },
                lastTriggerSeq = if (triggered != ReaderGestureType.NONE) {
                    state.lastTriggerSeq + 1L
                } else {
                    state.lastTriggerSeq
                },
            )
        }
    }

    fun onExitReader() {
        setFacialControlEnabled(false)
    }

    fun isCalibrated(): Boolean = _uiState.value.calibration.phase == CalibrationPhase.CALIBRATED
}
