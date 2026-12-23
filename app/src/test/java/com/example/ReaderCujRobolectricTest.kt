package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.theme.VibeVizTheme
import com.example.vision.FaceFrame
import com.example.vision.FacialGestureEngine
import com.example.vision.GestureEngineConfig
import com.example.vision.MediaPipeVisionManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderCujRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `reader starts with facial toggle off and manual navigation works`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val visionManager = MediaPipeVisionManager(context)
        val viewModel = ReaderViewModel()

        composeTestRule.setContent {
            VibeVizTheme {
                ReaderScreen(viewModel = viewModel, visionManager = visionManager)
            }
        }
        composeTestRule.waitForIdle()

        assertFalse(viewModel.uiState.value.facialControlEnabled)
        composeTestRule.onNodeWithTag("reader_facial_control_toggle").assertIsOff()
        assertEquals(0, viewModel.uiState.value.currentWordIndex)

        composeTestRule.onNodeWithTag("reader_next_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, viewModel.uiState.value.currentWordIndex)

        composeTestRule.onNodeWithTag("reader_prev_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, viewModel.uiState.value.currentWordIndex)

        composeTestRule.onNodeWithTag("reader_next_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("reader_next_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, viewModel.uiState.value.currentWordIndex)

        composeTestRule.onNodeWithTag("reader_reset_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(0, viewModel.uiState.value.currentWordIndex)

        // Guide dialog discloses unsupported unilateral cheek puff
        composeTestRule.onNodeWithTag("reader_guide_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("UNSUPPORTED").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("calibration_close_button").performClick()
        composeTestRule.waitForIdle()

        visionManager.release()
    }

    @Test
    fun `reader view model handles calibration, single-word gesture step, permission denied, and exit cleanup`() {
        val engine = FacialGestureEngine(
            GestureEngineConfig(
                emaAlpha = 1.0f,
                winkEmaAlpha = 1.0f,
                calibrationTargetSamples = 3,
                sustainFrames = 2,
                cooldownMs = 500L,
            ),
        )
        val viewModel = ReaderViewModel(engine)

        // Permission denied keeps toggle OFF
        viewModel.onPermissionDenied()
        assertFalse(viewModel.uiState.value.facialControlEnabled)
        assertTrue(viewModel.uiState.value.permissionDenied)

        // Enable & calibrate
        viewModel.setFacialControlEnabled(true)
        assertFalse(viewModel.uiState.value.permissionDenied)
        viewModel.startCalibration()
        repeat(3) { i ->
            viewModel.processFaceFrame(FaceFrame(1000L + i * 33L, true, emptyMap()))
        }
        assertTrue(viewModel.isCalibrated())

        // Right wink advances exactly 1 word and does not repeat while held
        val rightWink = mapOf("eyeBlinkRight" to 0.8f, "eyeBlinkLeft" to 0.0f)
        viewModel.processFaceFrame(FaceFrame(2000L, true, rightWink))
        viewModel.processFaceFrame(FaceFrame(2033L, true, rightWink))
        assertEquals(1, viewModel.uiState.value.currentWordIndex)

        viewModel.processFaceFrame(FaceFrame(2100L, true, rightWink))
        viewModel.processFaceFrame(FaceFrame(2200L, true, rightWink))
        assertEquals(1, viewModel.uiState.value.currentWordIndex)

        // Return neutral, then left gaze steps back to 0
        viewModel.processFaceFrame(FaceFrame(2300L, true, emptyMap()))
        val gazeLeft = mapOf("eyeLookOutLeft" to 0.7f, "eyeLookInRight" to 0.7f)
        viewModel.processFaceFrame(FaceFrame(2600L, true, gazeLeft))
        viewModel.processFaceFrame(FaceFrame(2633L, true, gazeLeft))
        assertEquals(0, viewModel.uiState.value.currentWordIndex)

        // Exit reader disables facial control
        viewModel.onExitReader()
        assertFalse(viewModel.uiState.value.facialControlEnabled)
    }
}
