package com.example

import com.example.vision.CalibrationPhase
import com.example.vision.FaceFrame
import com.example.vision.FacialGestureEngine
import com.example.vision.GestureEngineConfig
import com.example.vision.ReaderGestureType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FacialGestureEngineTest {

    private fun newCalibratedEngine(
        neutral: Map<String, Float> = emptyMap(),
        config: GestureEngineConfig = GestureEngineConfig(
            emaAlpha = 1.0f, // exact signal response for deterministic unit testing
            calibrationTargetSamples = 5,
            sustainFrames = 2,
            cooldownMs = 500L,
        ),
    ): FacialGestureEngine {
        val engine = FacialGestureEngine(config)
        engine.startCalibration()
        var ts = 1000L
        repeat(5) {
            engine.processFrame(FaceFrame(ts, faceDetected = true, blendshapes = neutral))
            ts += 33L
        }
        assertEquals(CalibrationPhase.CALIBRATED, engine.currentCalibrationState().phase)
        return engine
    }

    @Test
    fun `uncalibrated engine never triggers gestures`() {
        val engine = FacialGestureEngine(GestureEngineConfig(emaAlpha = 1.0f, sustainFrames = 1))
        val res = engine.processFrame(
            FaceFrame(1000L, true, mapOf("eyeLookOutRight" to 0.9f, "eyeLookInLeft" to 0.9f)),
        )
        assertEquals(ReaderGestureType.NONE, res.triggeredGesture)
    }

    @Test
    fun `gaze right advances and gaze left rewinds exactly once until neutral`() {
        val engine = newCalibratedEngine()
        val gazeRight = mapOf("eyeLookOutRight" to 0.7f, "eyeLookInLeft" to 0.7f)
        val neutral = emptyMap<String, Float>()

        // Frame 1: sustain not reached yet
        assertEquals(ReaderGestureType.NONE, engine.processFrame(FaceFrame(2000L, true, gazeRight)).triggeredGesture)
        // Frame 2: triggers GAZE_RIGHT (+1)
        val triggered = engine.processFrame(FaceFrame(2033L, true, gazeRight))
        assertEquals(ReaderGestureType.GAZE_RIGHT, triggered.triggeredGesture)
        assertEquals(1, triggered.triggeredGesture.direction)
        assertTrue(triggered.waitingForNeutral)

        // Held frames do NOT repeat
        repeat(6) { i ->
            val held = engine.processFrame(FaceFrame(2100L + i * 100L, true, gazeRight))
            assertEquals(ReaderGestureType.NONE, held.triggeredGesture)
            assertTrue(held.waitingForNeutral)
        }

        // Return to neutral clears lock
        val released = engine.processFrame(FaceFrame(3000L, true, neutral))
        assertFalse(released.waitingForNeutral)

        // Now GAZE_LEFT triggers (-1)
        val gazeLeft = mapOf("eyeLookOutLeft" to 0.7f, "eyeLookInRight" to 0.7f)
        assertEquals(ReaderGestureType.NONE, engine.processFrame(FaceFrame(3050L, true, gazeLeft)).triggeredGesture)
        val leftTrigger = engine.processFrame(FaceFrame(3083L, true, gazeLeft))
        assertEquals(ReaderGestureType.GAZE_LEFT, leftTrigger.triggeredGesture)
        assertEquals(-1, leftTrigger.triggeredGesture.direction)
    }

    @Test
    fun `unilateral brow raise and furrow map right to forward and left to back`() {
        val engine = newCalibratedEngine()

        engine.processFrame(FaceFrame(2000L, true, mapOf("browOuterUpRight" to 0.65f)))
        assertEquals(
            ReaderGestureType.BROW_RAISE_RIGHT,
            engine.processFrame(FaceFrame(2033L, true, mapOf("browOuterUpRight" to 0.65f))).triggeredGesture,
        )

        engine.processFrame(FaceFrame(2600L, true, emptyMap()))
        engine.processFrame(FaceFrame(2650L, true, mapOf("browOuterUpLeft" to 0.65f)))
        assertEquals(
            ReaderGestureType.BROW_RAISE_LEFT,
            engine.processFrame(FaceFrame(2683L, true, mapOf("browOuterUpLeft" to 0.65f))).triggeredGesture,
        )

        engine.processFrame(FaceFrame(3300L, true, emptyMap()))
        engine.processFrame(FaceFrame(3350L, true, mapOf("browDownRight" to 0.65f)))
        assertEquals(
            ReaderGestureType.BROW_FURROW_RIGHT,
            engine.processFrame(FaceFrame(3383L, true, mapOf("browDownRight" to 0.65f))).triggeredGesture,
        )

        engine.processFrame(FaceFrame(4000L, true, emptyMap()))
        engine.processFrame(FaceFrame(4050L, true, mapOf("browDownLeft" to 0.65f)))
        assertEquals(
            ReaderGestureType.BROW_FURROW_LEFT,
            engine.processFrame(FaceFrame(4083L, true, mapOf("browDownLeft" to 0.65f))).triggeredGesture,
        )
    }

    @Test
    fun `single eye wink triggers while bilateral blink is rejected`() {
        val engine = newCalibratedEngine()
        val bothBlink = mapOf("eyeBlinkLeft" to 0.85f, "eyeBlinkRight" to 0.85f)

        engine.processFrame(FaceFrame(2000L, true, bothBlink))
        val sym = engine.processFrame(FaceFrame(2033L, true, bothBlink))
        assertEquals(ReaderGestureType.NONE, sym.triggeredGesture)
        assertTrue(sym.symmetricSuppressed)

        // Crisp single right wink fires immediately (fast-track) and locks on held frame
        val rightWink = mapOf("eyeBlinkRight" to 0.80f, "eyeBlinkLeft" to 0.05f)
        val trigger = engine.processFrame(FaceFrame(2100L, true, rightWink))
        assertEquals(ReaderGestureType.WINK_RIGHT, trigger.triggeredGesture)
        assertEquals(1, trigger.triggeredGesture.direction)
        val held = engine.processFrame(FaceFrame(2133L, true, rightWink))
        assertEquals(ReaderGestureType.NONE, held.triggeredGesture)
        assertTrue(held.waitingForNeutral)
    }

    @Test
    fun `unilateral corner smile triggers while symmetric smile is rejected`() {
        val engine = newCalibratedEngine()
        val symmetricSmile = mapOf("mouthSmileLeft" to 0.7f, "mouthSmileRight" to 0.68f)

        engine.processFrame(FaceFrame(2000L, true, symmetricSmile))
        val sym = engine.processFrame(FaceFrame(2033L, true, symmetricSmile))
        assertEquals(ReaderGestureType.NONE, sym.triggeredGesture)
        assertTrue(sym.symmetricSuppressed)

        // Single left corner smile fires -1
        val leftSmile = mapOf("mouthSmileLeft" to 0.62f, "mouthSmileRight" to 0.05f)
        engine.processFrame(FaceFrame(2100L, true, leftSmile))
        val trigger = engine.processFrame(FaceFrame(2133L, true, leftSmile))
        assertEquals(ReaderGestureType.SMILE_LEFT, trigger.triggeredGesture)
        assertEquals(-1, trigger.triggeredGesture.direction)
    }

    @Test
    fun `bilateral cheek puff never triggers directional gesture and is marked unsupported`() {
        val engine = newCalibratedEngine()
        val cheekPuff = mapOf("cheekPuff" to 0.95f)
        engine.processFrame(FaceFrame(2000L, true, cheekPuff))
        val snapshot = engine.processFrame(FaceFrame(2033L, true, cheekPuff))
        assertEquals(ReaderGestureType.NONE, snapshot.triggeredGesture)
        val cheekMeter = snapshot.meters.first { it.familyName == "Cheek Puff" }
        assertFalse(cheekMeter.supported)
    }

    @Test
    fun `cooldown prevents rapid re-trigger even after returning to neutral`() {
        val engine = newCalibratedEngine()
        val rightBrow = mapOf("browOuterUpRight" to 0.7f)

        engine.processFrame(FaceFrame(2000L, true, rightBrow))
        assertEquals(ReaderGestureType.BROW_RAISE_RIGHT, engine.processFrame(FaceFrame(2033L, true, rightBrow)).triggeredGesture)

        // Neutral immediately at 2080ms
        engine.processFrame(FaceFrame(2080L, true, emptyMap()))

        // Try again inside 500ms cooldown window (2200ms - 2033ms = 167ms)
        engine.processFrame(FaceFrame(2200L, true, rightBrow))
        val blocked = engine.processFrame(FaceFrame(2233L, true, rightBrow))
        assertEquals(ReaderGestureType.NONE, blocked.triggeredGesture)
        assertTrue(blocked.cooldownRemainingMs > 0L)

        // After cooldown expires (2600ms), fires cleanly
        engine.processFrame(FaceFrame(2600L, true, rightBrow))
        assertEquals(ReaderGestureType.BROW_RAISE_RIGHT, engine.processFrame(FaceFrame(2633L, true, rightBrow)).triggeredGesture)
    }

    @Test
    fun `calibration baseline subtracts resting asymmetry`() {
        // User naturally rests with right brow raised at 0.25
        val engine = newCalibratedEngine(neutral = mapOf("browOuterUpRight" to 0.25f))
        engine.processFrame(FaceFrame(2000L, true, mapOf("browOuterUpRight" to 0.30f)))
        // Delta is only 0.05 -> must NOT trigger
        val noTrigger = engine.processFrame(FaceFrame(2033L, true, mapOf("browOuterUpRight" to 0.30f)))
        assertEquals(ReaderGestureType.NONE, noTrigger.triggeredGesture)
    }

    @Test
    fun `subtle real-world wink with sympathetic opposite eye closure still triggers`() {
        val engine = newCalibratedEngine()
        val naturalWink = mapOf("eyeBlinkRight" to 0.48f, "eyeBlinkLeft" to 0.22f)
        engine.processFrame(FaceFrame(2000L, true, naturalWink))
        val triggered = engine.processFrame(FaceFrame(2033L, true, naturalWink))
        assertEquals(ReaderGestureType.WINK_RIGHT, triggered.triggeredGesture)
    }

    @Test
    fun `subtle unilateral brow furrow and cheek lift trigger accurately`() {
        val engine = newCalibratedEngine()
        val subtleFurrowLeft = mapOf("browDownLeft" to 0.24f, "browDownRight" to 0.06f)
        engine.processFrame(FaceFrame(2000L, true, subtleFurrowLeft))
        assertEquals(
            ReaderGestureType.BROW_FURROW_LEFT,
            engine.processFrame(FaceFrame(2033L, true, subtleFurrowLeft)).triggeredGesture,
        )

        // Release furrow (even with slight unrelated gaze drift) -> unlocks per-family!
        engine.processFrame(FaceFrame(2600L, true, mapOf("eyeLookOutRight" to 0.14f, "eyeLookInLeft" to 0.14f)))

        val cheekLiftRight = mapOf("cheekSquintRight" to 0.28f, "cheekSquintLeft" to 0.05f)
        engine.processFrame(FaceFrame(2650L, true, cheekLiftRight))
        assertEquals(
            ReaderGestureType.CHEEK_SQUINT_RIGHT,
            engine.processFrame(FaceFrame(2683L, true, cheekLiftRight)).triggeredGesture,
        )
    }

    @Test
    fun `bilateral forehead raise browInnerUp shows live without triggering word step`() {
        val engine = newCalibratedEngine()
        val forehead = mapOf("browInnerUp" to 0.85f)
        engine.processFrame(FaceFrame(2000L, true, forehead))
        val res = engine.processFrame(FaceFrame(2033L, true, forehead))
        assertEquals(ReaderGestureType.NONE, res.triggeredGesture)
        val meter = res.meters.first { it.familyName == "Forehead Raise" }
        assertTrue(meter.bilateralOnly)
        assertTrue(meter.leftValue > 0.8f)
    }

    @Test
    fun `invert side mapping swaps right and left directions`() {
        val engine = newCalibratedEngine()
        engine.invertSideMapping = true
        val gazeRight = mapOf("eyeLookOutRight" to 0.6f, "eyeLookInLeft" to 0.6f)
        engine.processFrame(FaceFrame(2000L, true, gazeRight))
        val res = engine.processFrame(FaceFrame(2033L, true, gazeRight))
        assertEquals(ReaderGestureType.GAZE_LEFT, res.triggeredGesture)
        assertEquals(-1, res.triggeredGesture.direction)
    }

    @Test
    fun `rotary chin head dial triggers once and locks until returning to center`() {
        fun faceWithYawShift(shiftX: Float): List<com.example.vision.NormalizedPoint> {
            val pts = MutableList(478) { com.example.vision.NormalizedPoint(0.5f, 0.5f) }
            pts[234] = com.example.vision.NormalizedPoint(0.3f, 0.5f) // right cheek edge
            pts[454] = com.example.vision.NormalizedPoint(0.7f, 0.5f) // left cheek edge
            pts[1] = com.example.vision.NormalizedPoint(0.5f - shiftX, 0.5f) // nose tip
            pts[152] = com.example.vision.NormalizedPoint(0.5f - shiftX, 0.7f) // chin tip
            // Neutral eyes
            pts[33] = com.example.vision.NormalizedPoint(0.4f, 0.45f)
            pts[133] = com.example.vision.NormalizedPoint(0.46f, 0.45f)
            pts[468] = com.example.vision.NormalizedPoint(0.43f, 0.45f)
            pts[362] = com.example.vision.NormalizedPoint(0.54f, 0.45f)
            pts[263] = com.example.vision.NormalizedPoint(0.60f, 0.45f)
            pts[473] = com.example.vision.NormalizedPoint(0.57f, 0.45f)
            return pts
        }

        val engine = FacialGestureEngine(
            GestureEngineConfig(emaAlpha = 1f, headYawEmaAlpha = 1f, calibrationTargetSamples = 3, sustainFrames = 2, cooldownMs = 300L),
        )
        engine.startCalibration()
        repeat(3) { i ->
            engine.processFrame(FaceFrame(1000L + i * 33L, true, emptyMap(), faceWithYawShift(0f)))
        }

        // Gentle chin nudge right (shiftX = +0.03 -> 0.03/0.40 = 0.075 -> scaled 0.345 >= 0.22)
        engine.processFrame(FaceFrame(2000L, true, emptyMap(), faceWithYawShift(0.03f)))
        val trig = engine.processFrame(FaceFrame(2033L, true, emptyMap(), faceWithYawShift(0.03f)))
        assertEquals(ReaderGestureType.HEAD_TURN_RIGHT, trig.triggeredGesture)
        assertEquals(1, trig.triggeredGesture.direction)
        assertTrue(trig.waitingForNeutral)
        assertTrue(trig.headYawNormalized > 0.2f)

        // Held at right does NOT repeat
        assertEquals(
            ReaderGestureType.NONE,
            engine.processFrame(FaceFrame(2200L, true, emptyMap(), faceWithYawShift(0.03f))).triggeredGesture,
        )

        // Return to neutral center unlocks dial
        val backCenter = engine.processFrame(FaceFrame(2400L, true, emptyMap(), faceWithYawShift(0f)))
        assertFalse(backCenter.waitingForNeutral)

        // Gentle chin nudge left fires -1
        engine.processFrame(FaceFrame(2500L, true, emptyMap(), faceWithYawShift(-0.03f)))
        val leftTrig = engine.processFrame(FaceFrame(2533L, true, emptyMap(), faceWithYawShift(-0.03f)))
        assertEquals(ReaderGestureType.HEAD_TURN_LEFT, leftTrig.triggeredGesture)
        assertEquals(-1, leftTrig.triggeredGesture.direction)
    }

    @Test
    fun `fast track crisp single eye wink fires in one frame`() {
        val engine = newCalibratedEngine(
            config = GestureEngineConfig(
                emaAlpha = 1.0f,
                winkEmaAlpha = 1.0f,
                calibrationTargetSamples = 5,
                sustainFrames = 2,
                cooldownMs = 400L,
            ),
        )
        val crispWink = mapOf("eyeBlinkRight" to 0.55f, "eyeBlinkLeft" to 0.12f)
        val triggered = engine.processFrame(FaceFrame(2000L, true, crispWink))
        assertEquals(ReaderGestureType.WINK_RIGHT, triggered.triggeredGesture)
    }

    @Test
    fun `gentle one-eye dominant gaze triggers without straining`() {
        val engine = newCalibratedEngine()
        // Only right eye outward hits 0.24 while left inward hits 0.08 -> weighted hybrid >= 0.15
        val gentleGaze = mapOf("eyeLookOutRight" to 0.24f, "eyeLookInLeft" to 0.08f)
        engine.processFrame(FaceFrame(2000L, true, gentleGaze))
        val triggered = engine.processFrame(FaceFrame(2033L, true, gentleGaze))
        assertEquals(ReaderGestureType.GAZE_RIGHT, triggered.triggeredGesture)
    }
}
