package com.example.vision

data class NormalizedPoint(val x: Float, val y: Float)

data class FaceFrame(
    val timestampMs: Long,
    val faceDetected: Boolean,
    val blendshapes: Map<String, Float> = emptyMap(),
    val landmarks: List<NormalizedPoint> = emptyList(),
    val blendshapeCount: Int = blendshapes.size,
)

enum class HandGestureLabel(val displayName: String) {
    NONE("No hand gesture"),
    OPEN_PALM("Open Palm"),
    FIST("Closed Fist"),
    PINCH("Pinch"),
    POINT("Pointing"),
    VICTORY("Victory"),
}

data class HandData(
    val handedness: String,
    val landmarks: List<NormalizedPoint>,
    val gesture: HandGestureLabel,
    val openness: Float,
    val pinchProximity: Float,
)

data class VisionFrame(
    val timestampMs: Long,
    val fps: Float,
    val faceFrame: FaceFrame,
    val hands: List<HandData> = emptyList(),
    val frameWidth: Int = 1,
    val frameHeight: Int = 1,
)

enum class VisionPipelineMode {
    FACE_ONLY,
    FACE_AND_HANDS,
}

sealed interface VisionCameraState {
    data object Idle : VisionCameraState
    data object Starting : VisionCameraState
    data object Active : VisionCameraState
    data class Error(val message: String) : VisionCameraState
}

enum class ReaderGestureType(
    val label: String,
    val direction: Int, // +1 advance 1 word, -1 back 1 word, 0 none
    val sideLabel: String,
    val supported: Boolean = true,
) {
    NONE("Neutral", 0, "Center"),
    GAZE_RIGHT("Gaze Right", +1, "Right"),
    GAZE_LEFT("Gaze Left", -1, "Left"),
    BROW_RAISE_RIGHT("Right Brow Raise", +1, "Right"),
    BROW_RAISE_LEFT("Left Brow Raise", -1, "Left"),
    BROW_FURROW_RIGHT("Right Brow Furrow", +1, "Right"),
    BROW_FURROW_LEFT("Left Brow Furrow", -1, "Left"),
    WINK_RIGHT("Right Wink", +1, "Right"),
    WINK_LEFT("Left Wink", -1, "Left"),
    SMILE_RIGHT("Right Corner Smile", +1, "Right"),
    SMILE_LEFT("Left Corner Smile", -1, "Left"),
    CHEEK_SQUINT_RIGHT("Right Cheek Lift", +1, "Right"),
    CHEEK_SQUINT_LEFT("Left Cheek Lift", -1, "Left"),
    HEAD_TURN_RIGHT("Chin / Head Right", +1, "Right"),
    HEAD_TURN_LEFT("Chin / Head Left", -1, "Left"),
    CHEEK_PUFF_UNSUPPORTED(
        "Single-Side Cheek Puff",
        0,
        "Unsupported",
        supported = false,
    ),
}

enum class SensitivityPreset(val label: String) {
    HIGH("High"),
    BALANCED("Balanced"),
    STRICT("Strict"),
}

enum class CalibrationPhase {
    UNCALIBRATED,
    CALIBRATING,
    CALIBRATED,
}

data class CalibrationState(
    val phase: CalibrationPhase = CalibrationPhase.UNCALIBRATED,
    val progress: Float = 0f,
    val samplesCollected: Int = 0,
    val targetSamples: Int = 10,
    val baseline: Map<String, Float> = emptyMap(),
)

data class GestureMeterReading(
    val familyName: String,
    val blendshapeDetail: String,
    val leftValue: Float,
    val rightValue: Float,
    val threshold: Float,
    val supported: Boolean = true,
    val bilateralOnly: Boolean = false,
    val limitationNote: String? = null,
)

data class GestureEngineSnapshot(
    val triggeredGesture: ReaderGestureType = ReaderGestureType.NONE,
    val activeHeldGesture: ReaderGestureType = ReaderGestureType.NONE,
    val waitingForNeutral: Boolean = false,
    val cooldownRemainingMs: Long = 0L,
    val symmetricSuppressed: Boolean = false,
    val headYawNormalized: Float = 0f, // -1 (left) .. 0 (center) .. +1 (right)
    val calibration: CalibrationState = CalibrationState(),
    val meters: List<GestureMeterReading> = emptyList(),
)

data class ExpressionSample(
    val timestampMs: Long,
    val joy: Float,
    val surprise: Float,
    val focus: Float,
    val tension: Float,
    val blink: Float,
    val gazeOffset: Float, // -1 (left) to +1 (right)
)

data class GestureSessionSample(
    val timestampMs: Long,
    val handOpenness: Float,
    val pinchProximity: Float,
    val faceExpressiveness: Float,
    val gestureVelocity: Float,
)

data class GestureEventRecord(
    val timestampMs: Long,
    val source: String,
    val label: String,
)

/**
 * Capability matrix documenting exactly what MediaPipe FaceLandmarker (`face_landmarker.task`)
 * genuinely exposes via its 52 ARKit-compatible blendshapes and 478 3D landmarks.
 */
object MediaPipeFaceCapabilities {
    val supportedDirectionalSignals = listOf(
        "Chin / Head Turn Right / Left (3D landmarks 1, 152, 234, 454 — rotary-dial return-to-center)",
        "Eye Gaze Right / Left (eyeLookOut/In blendshapes + iris landmarks 468 & 473)",
        "Single-Eye Wink (eyeBlinkRight, eyeBlinkLeft — fast response, bilateral blinks rejected)",
        "Unilateral Brow Raise (browOuterUpRight, browOuterUpLeft)",
        "Unilateral Brow Furrow (browDownRight, browDownLeft)",
        "Unilateral Smile / Corner Lift (mouthSmileRight, mouthSmileLeft — symmetric smiles rejected)",
        "Unilateral Cheek Lift / Squint (cheekSquintRight, cheekSquintLeft)",
    )

    val unsupportedSignals = listOf(
        "Single-side Cheek Puff: face_landmarker.task outputs only a single bilateral 'cheekPuff' blendshape (no cheekPuffLeft / cheekPuffRight), so directional left/right cheek puff cannot be detected.",
        "Center forehead raise ('browInnerUp') is bilateral-only and is shown live without triggering left/right word steps.",
    )
}
