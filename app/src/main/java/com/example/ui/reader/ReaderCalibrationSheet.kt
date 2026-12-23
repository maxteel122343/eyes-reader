package com.example.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.BidirectionalMeterRow
import com.example.ui.theme.Amber400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose400
import com.example.ui.theme.Slate400
import com.example.vision.CalibrationPhase
import com.example.vision.MediaPipeFaceCapabilities

@Composable
fun ReaderCalibrationDialog(
    uiState: ReaderUiState,
    onStartCalibration: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraLarge)
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Neutral Calibration & Guide",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Right side = +1 word · Left side = -1 word",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate400,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("calibration_close_button"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close guide", tint = Slate400)
                    }
                }

                // Step 1: Neutral calibration card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, Indigo400.copy(alpha = 0.4f), MaterialTheme.shapes.medium)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = when (uiState.calibration.phase) {
                                CalibrationPhase.CALIBRATED -> Icons.Rounded.CheckCircle
                                CalibrationPhase.CALIBRATING -> Icons.Rounded.MyLocation
                                CalibrationPhase.UNCALIBRATED -> Icons.Rounded.Info
                            },
                            contentDescription = "Calibration status",
                            tint = when (uiState.calibration.phase) {
                                CalibrationPhase.CALIBRATED -> Emerald400
                                CalibrationPhase.CALIBRATING -> Amber400
                                CalibrationPhase.UNCALIBRATED -> Indigo400
                            },
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = when (uiState.calibration.phase) {
                                CalibrationPhase.CALIBRATED -> "Neutral baseline calibrated"
                                CalibrationPhase.CALIBRATING -> "Hold neutral face… (${uiState.calibration.samplesCollected}/${uiState.calibration.targetSamples})"
                                CalibrationPhase.UNCALIBRATED -> "Relax your face and look at the screen"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    if (uiState.calibration.phase == CalibrationPhase.CALIBRATING) {
                        LinearProgressIndicator(
                            progress = { uiState.calibration.progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = Indigo400,
                        )
                    }

                    Button(
                        onClick = onStartCalibration,
                        enabled = uiState.facialControlEnabled,
                        colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reader_dialog_calibrate_button"),
                    ) {
                        Text(
                            if (uiState.calibration.phase == CalibrationPhase.CALIBRATED) {
                                "Recalibrate Neutral Face"
                            } else {
                                "Capture Neutral Baseline"
                            },
                        )
                    }
                    if (!uiState.facialControlEnabled) {
                        Text(
                            text = "Enable the facial control toggle on the Reader screen first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Amber400,
                        )
                    }
                }

                // Live Signal Meters (includes explicit unsupported Cheek Puff row)
                Text(
                    text = "Live Blendshape Signal Meters",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                val meters = if (uiState.meters.isNotEmpty()) {
                    uiState.meters
                } else {
                    emptyGuideMeters()
                }
                meters.forEach { meter ->
                    BidirectionalMeterRow(
                        label = meter.familyName,
                        detail = meter.blendshapeDetail,
                        leftValue = meter.leftValue,
                        rightValue = meter.rightValue,
                        threshold = meter.threshold,
                        supported = meter.supported,
                        bilateralOnly = meter.bilateralOnly,
                        limitationNote = meter.limitationNote,
                    )
                }

                // Explicit transparency block for MediaPipe limitations
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f))
                        .border(1.dp, Rose400.copy(alpha = 0.4f), MaterialTheme.shapes.small)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Detector Capability Notice",
                        style = MaterialTheme.typography.titleSmall,
                        color = Rose400,
                    )
                    MediaPipeFaceCapabilities.unsupportedSignals.forEach { note ->
                        Text(
                            text = "• $note",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = "• Gentle chin/head turn works as an explicit rotary-dial channel (nudge right/left, then return to center) alongside real gaze, wink, brow, smile, and cheek lift blendshapes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

private fun emptyGuideMeters() = listOf(
    com.example.vision.GestureMeterReading("Chin / Head Dial", "3D landmarks 1, 152, 234, 454 (≥22%)", 0f, 0f, 0.22f),
    com.example.vision.GestureMeterReading("Eye Gaze", "eyeLookOut/In + iris 468/473 (≥15%)", 0f, 0f, 0.15f),
    com.example.vision.GestureMeterReading("Single-Eye Wink", "eyeBlinkLeft/Right fast-track (≥22%)", 0f, 0f, 0.22f),
    com.example.vision.GestureMeterReading("Brow Raise", "browOuterUpLeft / Right (≥16%)", 0f, 0f, 0.16f),
    com.example.vision.GestureMeterReading("Brow Furrow", "browDownLeft / Right (≥15%)", 0f, 0f, 0.15f),
    com.example.vision.GestureMeterReading("Corner Smile", "mouthSmileLeft / Right (≥17%)", 0f, 0f, 0.17f),
    com.example.vision.GestureMeterReading("Cheek Lift", "cheekSquintLeft / Right (≥16%)", 0f, 0f, 0.16f),
    com.example.vision.GestureMeterReading(
        familyName = "Forehead Raise",
        blendshapeDetail = "browInnerUp (bilateral only)",
        leftValue = 0f,
        rightValue = 0f,
        threshold = 1f,
        supported = true,
        bilateralOnly = true,
        limitationNote = "Bilateral-only signal: monitored live, never triggers directional word steps.",
    ),
    com.example.vision.GestureMeterReading(
        familyName = "Cheek Puff",
        blendshapeDetail = "cheekPuff (bilateral only)",
        leftValue = 0f,
        rightValue = 0f,
        threshold = 1f,
        supported = false,
        bilateralOnly = true,
        limitationNote = "Not directional: MediaPipe outputs a single bilateral cheekPuff score, no left/right split.",
    ),
)
