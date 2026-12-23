package com.example.vision

import kotlin.math.hypot

/**
 * Pure deterministic classifier converting MediaPipe's 21 normalized hand landmarks
 * into high-level hand gesture labels and continuous analytics metrics.
 */
object HandGestureClassifier {

    // MediaPipe hand skeleton edge connections (21 landmarks).
    val HAND_CONNECTIONS: List<Pair<Int, Int>> = listOf(
        0 to 1, 1 to 2, 2 to 3, 3 to 4,       // Thumb
        0 to 5, 5 to 6, 6 to 7, 7 to 8,       // Index
        0 to 9, 9 to 10, 10 to 11, 11 to 12,  // Middle
        0 to 13, 13 to 14, 14 to 15, 15 to 16,// Ring
        0 to 17, 17 to 18, 18 to 19, 19 to 20,// Pinky
        5 to 9, 9 to 13, 13 to 17,            // Palm knuckle bridge
    )

    fun classify(handedness: String, landmarks: List<NormalizedPoint>): HandData {
        if (landmarks.size < 21) {
            return HandData(
                handedness = handedness,
                landmarks = landmarks,
                gesture = HandGestureLabel.NONE,
                openness = 0f,
                pinchProximity = 0f,
            )
        }

        val wrist = landmarks[0]
        val middleMcp = landmarks[9]
        val palmScale = distance(wrist, middleMcp).coerceAtLeast(0.05f)

        val thumbExtended = distance(landmarks[4], landmarks[17]) > distance(landmarks[3], landmarks[17]) * 1.08f
        val indexExtended = isFingerExtended(wrist, landmarks[6], landmarks[8])
        val middleExtended = isFingerExtended(wrist, landmarks[10], landmarks[12])
        val ringExtended = isFingerExtended(wrist, landmarks[14], landmarks[16])
        val pinkyExtended = isFingerExtended(wrist, landmarks[18], landmarks[20])

        val pinchRatio = distance(landmarks[4], landmarks[8]) / palmScale
        val pinchProximity = (1f - (pinchRatio / 1.1f)).coerceIn(0f, 1f)

        val avgTipDistance = listOf(4, 8, 12, 16, 20)
            .map { distance(wrist, landmarks[it]) / palmScale }
            .average()
            .toFloat()
        val openness = ((avgTipDistance - 0.85f) / 1.05f).coerceIn(0f, 1f)

        val extendedCount = listOf(
            thumbExtended,
            indexExtended,
            middleExtended,
            ringExtended,
            pinkyExtended,
        ).count { it }

        val label = when {
            pinchRatio < 0.34f -> HandGestureLabel.PINCH
            indexExtended && !middleExtended && !ringExtended && !pinkyExtended -> HandGestureLabel.POINT
            indexExtended && middleExtended && !ringExtended && !pinkyExtended -> HandGestureLabel.VICTORY
            extendedCount >= 4 && openness > 0.55f -> HandGestureLabel.OPEN_PALM
            extendedCount <= 1 && openness < 0.38f -> HandGestureLabel.FIST
            else -> HandGestureLabel.NONE
        }

        return HandData(
            handedness = handedness,
            landmarks = landmarks,
            gesture = label,
            openness = openness,
            pinchProximity = pinchProximity,
        )
    }

    private fun isFingerExtended(
        wrist: NormalizedPoint,
        pip: NormalizedPoint,
        tip: NormalizedPoint,
    ): Boolean = distance(wrist, tip) > distance(wrist, pip) * 1.12f

    private fun distance(a: NormalizedPoint, b: NormalizedPoint): Float =
        hypot(a.x - b.x, a.y - b.y)
}
