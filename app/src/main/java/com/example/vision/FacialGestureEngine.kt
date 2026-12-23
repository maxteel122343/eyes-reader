package com.example.vision

import kotlin.math.abs
import kotlin.math.max

/**
 * Configuration tuning for [FacialGestureEngine].
 * Includes rotary-dial chin/head yaw, hybrid blendshape + iris gaze tracking,
 * fast-response single-eye wink detection, and sensitivity presets.
 */
data class GestureEngineConfig(
    val emaAlpha: Float = 0.45f,
    val winkEmaAlpha: Float = 0.72f,
    val headYawEmaAlpha: Float = 0.50f,
    val calibrationTargetSamples: Int = 10,
    val cooldownMs: Long = 420L,
    val sustainFrames: Int = 2,
    val headYawTriggerThreshold: Float = 0.22f,
    val headYawReleaseThreshold: Float = 0.08f,
    val headYawGain: Float = 4.6f,
    val gazeTriggerThreshold: Float = 0.15f,
    val gazeReleaseThreshold: Float = 0.06f,
    val gazeAsymmetryMargin: Float = 0.07f,
    val irisGain: Float = 3.8f,
    val browRaiseTriggerThreshold: Float = 0.16f,
    val browRaiseReleaseThreshold: Float = 0.07f,
    val browRaiseAsymmetryMargin: Float = 0.09f,
    val browFurrowTriggerThreshold: Float = 0.15f,
    val browFurrowReleaseThreshold: Float = 0.06f,
    val browFurrowAsymmetryMargin: Float = 0.08f,
    val winkTriggerThreshold: Float = 0.22f,
    val winkReleaseThreshold: Float = 0.09f,
    val winkAsymmetryMargin: Float = 0.13f,
    val winkOppositeMax: Float = 0.50f,
    val winkFastTrackDiff: Float = 0.28f,
    val smileTriggerThreshold: Float = 0.17f,
    val smileReleaseThreshold: Float = 0.08f,
    val smileAsymmetryMargin: Float = 0.10f,
    val smileOppositeMax: Float = 0.38f,
    val cheekSquintTriggerThreshold: Float = 0.16f,
    val cheekSquintReleaseThreshold: Float = 0.07f,
    val cheekSquintAsymmetryMargin: Float = 0.09f,
) {
    companion object {
        fun forPreset(preset: SensitivityPreset): GestureEngineConfig = when (preset) {
            SensitivityPreset.HIGH -> GestureEngineConfig()
            SensitivityPreset.BALANCED -> GestureEngineConfig(
                headYawTriggerThreshold = 0.30f,
                headYawReleaseThreshold = 0.11f,
                gazeTriggerThreshold = 0.20f,
                gazeReleaseThreshold = 0.09f,
                gazeAsymmetryMargin = 0.10f,
                winkTriggerThreshold = 0.28f,
                winkReleaseThreshold = 0.12f,
                winkAsymmetryMargin = 0.16f,
                winkOppositeMax = 0.42f,
                winkFastTrackDiff = 0.36f,
                browRaiseTriggerThreshold = 0.20f,
                browFurrowTriggerThreshold = 0.18f,
                smileTriggerThreshold = 0.21f,
                cheekSquintTriggerThreshold = 0.20f,
                cooldownMs = 480L,
            )
            SensitivityPreset.STRICT -> GestureEngineConfig(
                headYawTriggerThreshold = 0.40f,
                headYawReleaseThreshold = 0.14f,
                gazeTriggerThreshold = 0.28f,
                gazeReleaseThreshold = 0.12f,
                gazeAsymmetryMargin = 0.14f,
                winkTriggerThreshold = 0.38f,
                winkReleaseThreshold = 0.15f,
                winkAsymmetryMargin = 0.22f,
                winkOppositeMax = 0.32f,
                winkFastTrackDiff = 0.50f,
                browRaiseTriggerThreshold = 0.26f,
                browFurrowTriggerThreshold = 0.24f,
                smileTriggerThreshold = 0.27f,
                cheekSquintTriggerThreshold = 0.26f,
                sustainFrames = 3,
                cooldownMs = 600L,
            )
        }
    }
}

/**
 * Pure, deterministic facial gesture & chin-dial state machine for the isolated Reader mode.
 *
 * - Rotary-dial chin/head yaw uses real MediaPipe 3D landmarks (nose tip 1, chin 152, cheeks 234 & 454),
 *   calibrated to the user's resting center: nudge right (+1) or left (-1), then return to center to re-arm.
 * - Eye gaze fuses MediaPipe ARKit blendshapes (`eyeLookOut`/`eyeLookIn`) with iris landmarks (468 & 473)
 *   so small, comfortable eye glances register without straining.
 * - Single-eye winks use a faster EMA filter and 1-frame fast-track on clear asymmetry while still
 *   strictly rejecting bilateral blinks.
 * - Unilateral cheek lift uses `cheekSquintLeft`/`Right`. Bilateral `browInnerUp` and `cheekPuff`
 *   are monitored live without triggering directional word steps.
 */
class FacialGestureEngine(
    initialConfig: GestureEngineConfig = GestureEngineConfig(),
) {
    private var config: GestureEngineConfig = initialConfig

    private val trackedKeys = listOf(
        "eyeLookOutRight",
        "eyeLookInLeft",
        "eyeLookOutLeft",
        "eyeLookInRight",
        "browOuterUpRight",
        "browOuterUpLeft",
        "browDownRight",
        "browDownLeft",
        "browInnerUp",
        "eyeBlinkRight",
        "eyeBlinkLeft",
        "mouthSmileRight",
        "mouthSmileLeft",
        "cheekSquintRight",
        "cheekSquintLeft",
        "cheekPuff",
    )

    private val smoothed = mutableMapOf<String, Float>()
    private var hasSmoothedValues = false

    // Geometry-derived signals (from 478 3D landmarks)
    private var smoothedHeadYaw = 0f // signed: + = right, - = left
    private var baselineHeadYaw = 0f
    private var headYawCalibrationSum = 0f
    private var smoothedIrisRatio = 0.5f
    private var baselineIrisRatio = 0.5f
    private var irisCalibrationSum = 0f
    private var irisCalibrationSamples = 0
    private var hasIrisBaseline = false
    private var hasGeomSmoothed = false

    private var calibrationPhase = CalibrationPhase.UNCALIBRATED
    private val calibrationSums = mutableMapOf<String, Float>()
    private var calibrationSamples = 0
    private val baseline = mutableMapOf<String, Float>()

    private var activeHeldGesture = ReaderGestureType.NONE
    private var waitingForNeutral = false
    private var lastTriggerTimeMs = Long.MIN_VALUE / 4
    private var candidateGesture = ReaderGestureType.NONE
    private var candidateFrames = 0
    var invertSideMapping: Boolean = false

    fun updateConfig(newConfig: GestureEngineConfig) {
        config = newConfig
    }

    fun startCalibration() {
        calibrationPhase = CalibrationPhase.CALIBRATING
        calibrationSums.clear()
        calibrationSamples = 0
        baseline.clear()
        headYawCalibrationSum = 0f
        baselineHeadYaw = 0f
        irisCalibrationSum = 0f
        irisCalibrationSamples = 0
        baselineIrisRatio = 0.5f
        hasIrisBaseline = false
        resetGestureLock()
    }

    fun resetAll() {
        smoothed.clear()
        hasSmoothedValues = false
        smoothedHeadYaw = 0f
        baselineHeadYaw = 0f
        headYawCalibrationSum = 0f
        smoothedIrisRatio = 0.5f
        baselineIrisRatio = 0.5f
        irisCalibrationSum = 0f
        irisCalibrationSamples = 0
        hasIrisBaseline = false
        hasGeomSmoothed = false
        calibrationPhase = CalibrationPhase.UNCALIBRATED
        calibrationSums.clear()
        calibrationSamples = 0
        baseline.clear()
        resetGestureLock()
        lastTriggerTimeMs = Long.MIN_VALUE / 4
    }

    private fun resetGestureLock() {
        activeHeldGesture = ReaderGestureType.NONE
        waitingForNeutral = false
        candidateGesture = ReaderGestureType.NONE
        candidateFrames = 0
    }

    fun currentCalibrationState(): CalibrationState = CalibrationState(
        phase = calibrationPhase,
        progress = (calibrationSamples.toFloat() / config.calibrationTargetSamples).coerceIn(0f, 1f),
        samplesCollected = calibrationSamples,
        targetSamples = config.calibrationTargetSamples,
        baseline = baseline.toMap(),
    )

    fun processFrame(frame: FaceFrame): GestureEngineSnapshot {
        if (!frame.faceDetected) {
            candidateGesture = ReaderGestureType.NONE
            candidateFrames = 0
            return GestureEngineSnapshot(
                triggeredGesture = ReaderGestureType.NONE,
                activeHeldGesture = activeHeldGesture,
                waitingForNeutral = waitingForNeutral,
                cooldownRemainingMs = computeCooldownRemaining(frame.timestampMs),
                headYawNormalized = 0f,
                calibration = currentCalibrationState(),
                meters = emptyMeters(),
            )
        }

        // 1. Extract real landmark geometry (head/chin yaw & iris gaze ratio).
        val rawHeadYaw = computeHeadYawRatio(frame.landmarks)
        val rawIrisRatio = computeAverageIrisRatio(frame.landmarks)

        // 2. Smooth blendshapes (faster alpha for brief single-eye winks).
        if (!hasSmoothedValues) {
            trackedKeys.forEach { key ->
                smoothed[key] = frame.blendshapes[key]?.coerceIn(0f, 1f) ?: 0f
            }
            hasSmoothedValues = true
        } else {
            trackedKeys.forEach { key ->
                val raw = frame.blendshapes[key]?.coerceIn(0f, 1f) ?: 0f
                val prev = smoothed[key] ?: 0f
                val alpha = if (key == "eyeBlinkLeft" || key == "eyeBlinkRight") {
                    config.winkEmaAlpha
                } else {
                    config.emaAlpha
                }
                smoothed[key] = prev + alpha * (raw - prev)
            }
        }

        if (!hasGeomSmoothed) {
            smoothedHeadYaw = rawHeadYaw ?: 0f
            smoothedIrisRatio = rawIrisRatio ?: 0.5f
            hasGeomSmoothed = true
        } else {
            if (rawHeadYaw != null) {
                smoothedHeadYaw += config.headYawEmaAlpha * (rawHeadYaw - smoothedHeadYaw)
            }
            if (rawIrisRatio != null) {
                smoothedIrisRatio += 0.55f * (rawIrisRatio - smoothedIrisRatio)
            }
        }

        // 3. Collect neutral calibration baseline (blendshapes + chin angle + iris center).
        if (calibrationPhase == CalibrationPhase.CALIBRATING) {
            trackedKeys.forEach { key ->
                val value = frame.blendshapes[key]?.coerceIn(0f, 1f) ?: 0f
                calibrationSums[key] = (calibrationSums[key] ?: 0f) + value
            }
            if (rawHeadYaw != null) {
                headYawCalibrationSum += rawHeadYaw
            }
            if (rawIrisRatio != null) {
                irisCalibrationSum += rawIrisRatio
                irisCalibrationSamples++
            }
            calibrationSamples++
            if (calibrationSamples >= config.calibrationTargetSamples) {
                trackedKeys.forEach { key ->
                    baseline[key] = (calibrationSums[key] ?: 0f) / calibrationSamples
                }
                baselineHeadYaw = if (rawHeadYaw != null) {
                    headYawCalibrationSum / calibrationSamples
                } else {
                    0f
                }
                if (irisCalibrationSamples > 0) {
                    baselineIrisRatio = irisCalibrationSum / irisCalibrationSamples
                    hasIrisBaseline = true
                }
                calibrationPhase = CalibrationPhase.CALIBRATED
                resetGestureLock()
            }
            return GestureEngineSnapshot(
                triggeredGesture = ReaderGestureType.NONE,
                headYawNormalized = 0f,
                calibration = currentCalibrationState(),
                meters = buildMeters(deltaSignals(frame.landmarks.size >= 478)),
            )
        }

        val hasIris = hasIrisBaseline && rawIrisRatio != null
        val deltas = deltaSignals(hasIris)
        val signedYaw = (deltas.headYawRight - deltas.headYawLeft).coerceIn(-1f, 1f)
        val meters = buildMeters(deltas)

        if (calibrationPhase != CalibrationPhase.CALIBRATED) {
            return GestureEngineSnapshot(
                triggeredGesture = ReaderGestureType.NONE,
                headYawNormalized = signedYaw,
                calibration = currentCalibrationState(),
                meters = meters,
            )
        }

        // 4. Evaluate all directional channels.
        val (detectedGesture, symmetricSuppressed, fastTrack) = evaluateSignals(deltas)
        val cooldownRemaining = computeCooldownRemaining(frame.timestampMs)

        // 5. Rotary-dial spring-return hysteresis: active family must return to center/neutral before re-arming.
        if (waitingForNeutral) {
            if (isActiveFamilyReleased(activeHeldGesture, deltas)) {
                waitingForNeutral = false
                activeHeldGesture = ReaderGestureType.NONE
                candidateGesture = ReaderGestureType.NONE
                candidateFrames = 0
            }
            return GestureEngineSnapshot(
                triggeredGesture = ReaderGestureType.NONE,
                activeHeldGesture = activeHeldGesture,
                waitingForNeutral = waitingForNeutral,
                cooldownRemainingMs = cooldownRemaining,
                symmetricSuppressed = symmetricSuppressed,
                headYawNormalized = signedYaw,
                calibration = currentCalibrationState(),
                meters = meters,
            )
        }

        // 6. Sustain check & single-shot onset trigger gated by cooldown.
        var triggered = ReaderGestureType.NONE
        if (detectedGesture != ReaderGestureType.NONE && cooldownRemaining == 0L) {
            val requiredFrames = if (fastTrack) 1 else config.sustainFrames
            if (detectedGesture == candidateGesture) {
                candidateFrames++
            } else {
                candidateGesture = detectedGesture
                candidateFrames = 1
            }

            if (candidateFrames >= requiredFrames) {
                triggered = detectedGesture
                activeHeldGesture = detectedGesture
                waitingForNeutral = true
                lastTriggerTimeMs = frame.timestampMs
                candidateGesture = ReaderGestureType.NONE
                candidateFrames = 0
            }
        } else {
            candidateGesture = ReaderGestureType.NONE
            candidateFrames = 0
        }

        return GestureEngineSnapshot(
            triggeredGesture = triggered,
            activeHeldGesture = activeHeldGesture,
            waitingForNeutral = waitingForNeutral,
            cooldownRemainingMs = computeCooldownRemaining(frame.timestampMs),
            symmetricSuppressed = symmetricSuppressed,
            headYawNormalized = signedYaw,
            calibration = currentCalibrationState(),
            meters = meters,
        )
    }

    private fun delta(key: String): Float {
        val value = smoothed[key] ?: 0f
        val offset = baseline[key] ?: 0f
        return (value - offset).coerceIn(0f, 1f)
    }

    /**
     * Computes signed horizontal chin/head yaw ratio from MediaPipe 3D landmarks:
     * - 1: nose tip
     * - 152: chin tip
     * - 234: subject's right cheek contour (smaller X in unmirrored camera frame)
     * - 454: subject's left cheek contour (larger X in unmirrored camera frame)
     *
     * Positive = nudging chin/head toward subject's RIGHT (X moves smaller).
     * Negative = nudging chin/head toward subject's LEFT (X moves larger).
     */
    private fun computeHeadYawRatio(landmarks: List<NormalizedPoint>): Float? {
        if (landmarks.size <= 454) return null
        val nose = landmarks[1]
        val chin = landmarks[152]
        val rightEdge = landmarks[234]
        val leftEdge = landmarks[454]
        val faceWidth = abs(leftEdge.x - rightEdge.x)
        if (faceWidth < 0.04f) return null
        val midX = (rightEdge.x + leftEdge.x) * 0.5f
        val weightedFrontX = nose.x * 0.45f + chin.x * 0.55f
        return (midX - weightedFrontX) / faceWidth
    }

    /**
     * Computes average horizontal iris position inside both eye sockets [0..1] from MediaPipe 478 landmarks:
     * - Right eye: outer 33, inner 133, iris center 468
     * - Left eye: inner 362, outer 263, iris center 473
     */
    private fun computeAverageIrisRatio(landmarks: List<NormalizedPoint>): Float? {
        if (landmarks.size < 478) return null
        val rMin = minOf(landmarks[33].x, landmarks[133].x)
        val rMax = maxOf(landmarks[33].x, landmarks[133].x)
        val rSpan = rMax - rMin
        val lMin = minOf(landmarks[362].x, landmarks[263].x)
        val lMax = maxOf(landmarks[362].x, landmarks[263].x)
        val lSpan = lMax - lMin
        if (rSpan < 0.01f || lSpan < 0.01f) return null
        val rightRatio = ((landmarks[468].x - rMin) / rSpan).coerceIn(0f, 1f)
        val leftRatio = ((landmarks[473].x - lMin) / lSpan).coerceIn(0f, 1f)
        return (rightRatio + leftRatio) * 0.5f
    }

    private data class DeltaSignals(
        val headYawRight: Float,
        val headYawLeft: Float,
        val gazeRight: Float,
        val gazeLeft: Float,
        val browRaiseRight: Float,
        val browRaiseLeft: Float,
        val browFurrowRight: Float,
        val browFurrowLeft: Float,
        val browInnerUpBilateral: Float,
        val winkRight: Float,
        val winkLeft: Float,
        val smileRight: Float,
        val smileLeft: Float,
        val cheekSquintRight: Float,
        val cheekSquintLeft: Float,
        val cheekPuffBilateral: Float,
    )

    private fun deltaSignals(useIrisFusion: Boolean): DeltaSignals {
        // Hybrid gaze combines peak & mean of eyeLookOut/In so gentle glances aren't cut in half.
        val outR = delta("eyeLookOutRight")
        val inL = delta("eyeLookInLeft")
        val outL = delta("eyeLookOutLeft")
        val inR = delta("eyeLookInRight")
        val bsGazeRight = max(outR, inL) * 0.65f + ((outR + inL) * 0.5f) * 0.35f
        val bsGazeLeft = max(outL, inR) * 0.65f + ((outL + inR) * 0.5f) * 0.35f

        val irisRight: Float
        val irisLeft: Float
        if (useIrisFusion) {
            // In unmirrored camera frame, looking subject's RIGHT decreases iris X ratio.
            val irisDelta = baselineIrisRatio - smoothedIrisRatio
            irisRight = (irisDelta * config.irisGain).coerceIn(0f, 1f)
            irisLeft = (-irisDelta * config.irisGain).coerceIn(0f, 1f)
        } else {
            irisRight = 0f
            irisLeft = 0f
        }

        val rawGazeRight = max(bsGazeRight, irisRight)
        val rawGazeLeft = max(bsGazeLeft, irisLeft)

        val yawDelta = smoothedHeadYaw - baselineHeadYaw
        val rawYawRight = (yawDelta * config.headYawGain).coerceIn(0f, 1f)
        val rawYawLeft = (-yawDelta * config.headYawGain).coerceIn(0f, 1f)

        val rawBrowRaiseRight = delta("browOuterUpRight")
        val rawBrowRaiseLeft = delta("browOuterUpLeft")
        val rawBrowFurrowRight = delta("browDownRight")
        val rawBrowFurrowLeft = delta("browDownLeft")
        val rawWinkRight = delta("eyeBlinkRight")
        val rawWinkLeft = delta("eyeBlinkLeft")
        val rawSmileRight = delta("mouthSmileRight")
        val rawSmileLeft = delta("mouthSmileLeft")
        val rawCheekSquintRight = delta("cheekSquintRight")
        val rawCheekSquintLeft = delta("cheekSquintLeft")

        return if (!invertSideMapping) {
            DeltaSignals(
                headYawRight = rawYawRight,
                headYawLeft = rawYawLeft,
                gazeRight = rawGazeRight,
                gazeLeft = rawGazeLeft,
                browRaiseRight = rawBrowRaiseRight,
                browRaiseLeft = rawBrowRaiseLeft,
                browFurrowRight = rawBrowFurrowRight,
                browFurrowLeft = rawBrowFurrowLeft,
                browInnerUpBilateral = delta("browInnerUp"),
                winkRight = rawWinkRight,
                winkLeft = rawWinkLeft,
                smileRight = rawSmileRight,
                smileLeft = rawSmileLeft,
                cheekSquintRight = rawCheekSquintRight,
                cheekSquintLeft = rawCheekSquintLeft,
                cheekPuffBilateral = delta("cheekPuff"),
            )
        } else {
            DeltaSignals(
                headYawRight = rawYawLeft,
                headYawLeft = rawYawRight,
                gazeRight = rawGazeLeft,
                gazeLeft = rawGazeRight,
                browRaiseRight = rawBrowRaiseLeft,
                browRaiseLeft = rawBrowRaiseRight,
                browFurrowRight = rawBrowFurrowLeft,
                browFurrowLeft = rawBrowFurrowRight,
                browInnerUpBilateral = delta("browInnerUp"),
                winkRight = rawWinkLeft,
                winkLeft = rawWinkRight,
                smileRight = rawSmileLeft,
                smileLeft = rawSmileRight,
                cheekSquintRight = rawCheekSquintLeft,
                cheekSquintLeft = rawCheekSquintRight,
                cheekPuffBilateral = delta("cheekPuff"),
            )
        }
    }

    private data class Candidate(
        val gesture: ReaderGestureType,
        val strength: Float,
        val fastTrack: Boolean = false,
    )

    private fun evaluateSignals(d: DeltaSignals): Triple<ReaderGestureType, Boolean, Boolean> {
        var symmetricDetected = false

        fun pickSide(
            leftVal: Float,
            rightVal: Float,
            trigger: Float,
            margin: Float,
            oppositeMax: Float = 1f,
            fastTrackDiff: Float = Float.MAX_VALUE,
            leftGesture: ReaderGestureType,
            rightGesture: ReaderGestureType,
        ): Candidate? {
            val peak = max(leftVal, rightVal)
            if (peak < trigger) return null
            val diff = rightVal - leftVal
            val absDiff = abs(diff)
            if (absDiff < margin) {
                symmetricDetected = true
                return null
            }
            return if (diff > 0f) {
                if (leftVal <= oppositeMax) Candidate(rightGesture, absDiff, absDiff >= fastTrackDiff) else {
                    symmetricDetected = true
                    null
                }
            } else {
                if (rightVal <= oppositeMax) Candidate(leftGesture, absDiff, absDiff >= fastTrackDiff) else {
                    symmetricDetected = true
                    null
                }
            }
        }

        val candidates = listOfNotNull(
            // Rotary-dial chin/head turn gets clean priority when user deliberately nudges past threshold.
            pickSide(
                leftVal = d.headYawLeft,
                rightVal = d.headYawRight,
                trigger = config.headYawTriggerThreshold,
                margin = config.headYawTriggerThreshold * 0.5f,
                leftGesture = ReaderGestureType.HEAD_TURN_LEFT,
                rightGesture = ReaderGestureType.HEAD_TURN_RIGHT,
            ),
            pickSide(
                leftVal = d.winkLeft,
                rightVal = d.winkRight,
                trigger = config.winkTriggerThreshold,
                margin = config.winkAsymmetryMargin,
                oppositeMax = config.winkOppositeMax,
                fastTrackDiff = config.winkFastTrackDiff,
                leftGesture = ReaderGestureType.WINK_LEFT,
                rightGesture = ReaderGestureType.WINK_RIGHT,
            ),
            pickSide(
                leftVal = d.gazeLeft,
                rightVal = d.gazeRight,
                trigger = config.gazeTriggerThreshold,
                margin = config.gazeAsymmetryMargin,
                leftGesture = ReaderGestureType.GAZE_LEFT,
                rightGesture = ReaderGestureType.GAZE_RIGHT,
            ),
            pickSide(
                leftVal = d.browRaiseLeft,
                rightVal = d.browRaiseRight,
                trigger = config.browRaiseTriggerThreshold,
                margin = config.browRaiseAsymmetryMargin,
                leftGesture = ReaderGestureType.BROW_RAISE_LEFT,
                rightGesture = ReaderGestureType.BROW_RAISE_RIGHT,
            ),
            pickSide(
                leftVal = d.browFurrowLeft,
                rightVal = d.browFurrowRight,
                trigger = config.browFurrowTriggerThreshold,
                margin = config.browFurrowAsymmetryMargin,
                leftGesture = ReaderGestureType.BROW_FURROW_LEFT,
                rightGesture = ReaderGestureType.BROW_FURROW_RIGHT,
            ),
            pickSide(
                leftVal = d.smileLeft,
                rightVal = d.smileRight,
                trigger = config.smileTriggerThreshold,
                margin = config.smileAsymmetryMargin,
                oppositeMax = config.smileOppositeMax,
                leftGesture = ReaderGestureType.SMILE_LEFT,
                rightGesture = ReaderGestureType.SMILE_RIGHT,
            ),
            pickSide(
                leftVal = d.cheekSquintLeft,
                rightVal = d.cheekSquintRight,
                trigger = config.cheekSquintTriggerThreshold,
                margin = config.cheekSquintAsymmetryMargin,
                leftGesture = ReaderGestureType.CHEEK_SQUINT_LEFT,
                rightGesture = ReaderGestureType.CHEEK_SQUINT_RIGHT,
            ),
        )

        val winner = candidates.maxByOrNull { it.strength }
        return if (winner != null) {
            Triple(winner.gesture, false, winner.fastTrack)
        } else {
            Triple(ReaderGestureType.NONE, symmetricDetected, false)
        }
    }

    private fun isActiveFamilyReleased(held: ReaderGestureType, d: DeltaSignals): Boolean = when (held) {
        ReaderGestureType.HEAD_TURN_LEFT, ReaderGestureType.HEAD_TURN_RIGHT ->
            d.headYawLeft <= config.headYawReleaseThreshold && d.headYawRight <= config.headYawReleaseThreshold
        ReaderGestureType.GAZE_LEFT, ReaderGestureType.GAZE_RIGHT ->
            d.gazeLeft <= config.gazeReleaseThreshold && d.gazeRight <= config.gazeReleaseThreshold
        ReaderGestureType.BROW_RAISE_LEFT, ReaderGestureType.BROW_RAISE_RIGHT ->
            d.browRaiseLeft <= config.browRaiseReleaseThreshold && d.browRaiseRight <= config.browRaiseReleaseThreshold
        ReaderGestureType.BROW_FURROW_LEFT, ReaderGestureType.BROW_FURROW_RIGHT ->
            d.browFurrowLeft <= config.browFurrowReleaseThreshold && d.browFurrowRight <= config.browFurrowReleaseThreshold
        ReaderGestureType.WINK_LEFT, ReaderGestureType.WINK_RIGHT ->
            d.winkLeft <= config.winkReleaseThreshold && d.winkRight <= config.winkReleaseThreshold
        ReaderGestureType.SMILE_LEFT, ReaderGestureType.SMILE_RIGHT ->
            d.smileLeft <= config.smileReleaseThreshold && d.smileRight <= config.smileReleaseThreshold
        ReaderGestureType.CHEEK_SQUINT_LEFT, ReaderGestureType.CHEEK_SQUINT_RIGHT ->
            d.cheekSquintLeft <= config.cheekSquintReleaseThreshold && d.cheekSquintRight <= config.cheekSquintReleaseThreshold
        else -> true
    }

    private fun computeCooldownRemaining(timestampMs: Long): Long {
        val elapsed = timestampMs - lastTriggerTimeMs
        if (elapsed >= config.cooldownMs || elapsed < 0L) return 0L
        return config.cooldownMs - elapsed
    }

    private fun buildMeters(d: DeltaSignals): List<GestureMeterReading> = listOf(
        GestureMeterReading(
            familyName = "Chin / Head Dial",
            blendshapeDetail = "3D landmarks 1, 152, 234, 454 (≥${(config.headYawTriggerThreshold * 100).toInt()}%)",
            leftValue = d.headYawLeft,
            rightValue = d.headYawRight,
            threshold = config.headYawTriggerThreshold,
        ),
        GestureMeterReading(
            familyName = "Eye Gaze",
            blendshapeDetail = "eyeLookOut/In + iris 468/473 (≥${(config.gazeTriggerThreshold * 100).toInt()}%)",
            leftValue = d.gazeLeft,
            rightValue = d.gazeRight,
            threshold = config.gazeTriggerThreshold,
        ),
        GestureMeterReading(
            familyName = "Single-Eye Wink",
            blendshapeDetail = "eyeBlinkLeft/Right fast-track (≥${(config.winkTriggerThreshold * 100).toInt()}%)",
            leftValue = d.winkLeft,
            rightValue = d.winkRight,
            threshold = config.winkTriggerThreshold,
        ),
        GestureMeterReading(
            familyName = "Brow Raise",
            blendshapeDetail = "browOuterUpLeft / Right (≥${(config.browRaiseTriggerThreshold * 100).toInt()}%)",
            leftValue = d.browRaiseLeft,
            rightValue = d.browRaiseRight,
            threshold = config.browRaiseTriggerThreshold,
        ),
        GestureMeterReading(
            familyName = "Brow Furrow",
            blendshapeDetail = "browDownLeft / Right (≥${(config.browFurrowTriggerThreshold * 100).toInt()}%)",
            leftValue = d.browFurrowLeft,
            rightValue = d.browFurrowRight,
            threshold = config.browFurrowTriggerThreshold,
        ),
        GestureMeterReading(
            familyName = "Corner Smile",
            blendshapeDetail = "mouthSmileLeft / Right (≥${(config.smileTriggerThreshold * 100).toInt()}%)",
            leftValue = d.smileLeft,
            rightValue = d.smileRight,
            threshold = config.smileTriggerThreshold,
        ),
        GestureMeterReading(
            familyName = "Cheek Lift",
            blendshapeDetail = "cheekSquintLeft / Right (≥${(config.cheekSquintTriggerThreshold * 100).toInt()}%)",
            leftValue = d.cheekSquintLeft,
            rightValue = d.cheekSquintRight,
            threshold = config.cheekSquintTriggerThreshold,
        ),
        GestureMeterReading(
            familyName = "Forehead Raise",
            blendshapeDetail = "browInnerUp (bilateral: ${(d.browInnerUpBilateral * 100).toInt()}%)",
            leftValue = d.browInnerUpBilateral,
            rightValue = d.browInnerUpBilateral,
            threshold = 1f,
            supported = true,
            bilateralOnly = true,
            limitationNote = "Bilateral-only signal: monitored live, never triggers directional word steps.",
        ),
        GestureMeterReading(
            familyName = "Cheek Puff",
            blendshapeDetail = "cheekPuff (bilateral only: ${(d.cheekPuffBilateral * 100).toInt()}%)",
            leftValue = d.cheekPuffBilateral,
            rightValue = d.cheekPuffBilateral,
            threshold = 1f,
            supported = false,
            bilateralOnly = true,
            limitationNote = "Not directional: MediaPipe outputs a single bilateral cheekPuff score, no left/right split.",
        ),
    )

    private fun emptyMeters(): List<GestureMeterReading> = buildMeters(
        DeltaSignals(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    )
}
