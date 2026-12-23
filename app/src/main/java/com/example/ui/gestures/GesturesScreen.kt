package com.example.ui.gestures

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.AiSummaryCard
import com.example.ui.components.CameraPreviewWithOverlay
import com.example.ui.components.ChartSeries
import com.example.ui.components.SmoothMultiLineChart
import com.example.ui.components.hasCameraPermission
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose400
import com.example.ui.theme.Slate400
import com.example.vision.MediaPipeVisionManager
import com.example.vision.VisionPipelineMode
import java.util.Locale

@Composable
fun GesturesScreen(
    viewModel: GesturesViewModel,
    visionManager: MediaPipeVisionManager,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cameraState by visionManager.cameraState.collectAsStateWithLifecycle()
    val latestFrame by visionManager.latestFrame.collectAsStateWithLifecycle()

    var hasPermission by remember { mutableStateOf(hasCameraPermission(context)) }
    var permissionDenied by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        permissionDenied = !granted
        if (granted) {
            viewModel.setCameraEnabled(true)
        } else {
            viewModel.setCameraEnabled(false)
        }
    }

    DisposableEffect(visionManager) {
        visionManager.setOnFrameListener { frame ->
            viewModel.onVisionFrame(frame)
        }
        onDispose {
            visionManager.setOnFrameListener(null)
            viewModel.setCameraEnabled(false)
        }
    }

    val chartSeries = remember(uiState.samples, uiState.enabledSeries) {
        listOf(
            ChartSeries("openness", "Openness", Indigo400, uiState.samples.map { it.handOpenness }, "openness" in uiState.enabledSeries),
            ChartSeries("pinch", "Pinch", Cyan400, uiState.samples.map { it.pinchProximity }, "pinch" in uiState.enabledSeries),
            ChartSeries("expressiveness", "Face", Emerald400, uiState.samples.map { it.faceExpressiveness }, "expressiveness" in uiState.enabledSeries),
            ChartSeries("velocity", "Velocity", Amber400, uiState.samples.map { it.gestureVelocity }, "velocity" in uiState.enabledSeries),
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWide = maxWidth >= 700.dp

        Column(
            modifier = Modifier
                .widthIn(max = 920.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text(
                    text = stringResource(R.string.gestures_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.gestures_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate400,
                )
            }

            // Session Recording Control Bar (Play / Pause / Stop numeric telemetry only)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), MaterialTheme.shapes.large)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (uiState.recordingStatus) {
                                            RecordingStatus.RECORDING -> Rose400
                                            RecordingStatus.PAUSED -> Amber400
                                            RecordingStatus.STOPPED -> Slate400
                                        },
                                    ),
                            )
                            Text(
                                text = when (uiState.recordingStatus) {
                                    RecordingStatus.RECORDING -> "Recording telemetry"
                                    RecordingStatus.PAUSED -> "Session paused"
                                    RecordingStatus.STOPPED -> "Telemetry session ready"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = formatDuration(uiState.sessionDurationMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = Cyan400,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (!uiState.cameraEnabled) {
                                    if (hasCameraPermission(context)) {
                                        hasPermission = true
                                        viewModel.setCameraEnabled(true)
                                    } else {
                                        permissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                }
                                viewModel.playOrResumeSession()
                            },
                            enabled = uiState.recordingStatus != RecordingStatus.RECORDING,
                            colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("session_play_button"),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Record session", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(if (uiState.recordingStatus == RecordingStatus.PAUSED) "Resume" else "Play")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.pauseSession() },
                            enabled = uiState.recordingStatus == RecordingStatus.RECORDING,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("session_pause_button"),
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause session", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Pause")
                        }
                        OutlinedButton(
                            onClick = { viewModel.stopSession() },
                            enabled = uiState.recordingStatus != RecordingStatus.STOPPED,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("session_stop_button"),
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop session", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Stop")
                        }
                    }

                    Text(
                        text = "Records numeric gesture metrics only — zero photos or video saved.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Slate400,
                    )
                }
            }

            val cameraSection: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CameraPreviewWithOverlay(
                        visionManager = visionManager,
                        cameraEnabled = uiState.cameraEnabled,
                        hasPermission = hasPermission,
                        pipelineMode = VisionPipelineMode.FACE_AND_HANDS,
                        cameraState = cameraState,
                        latestFrame = latestFrame,
                        modifier = Modifier.height(if (isWide) 280.dp else 230.dp),
                        placeholderText = "Start camera for combined Hand + Face tracking",
                    )

                    if (!uiState.cameraEnabled) {
                        Button(
                            onClick = {
                                if (hasCameraPermission(context)) {
                                    hasPermission = true
                                    permissionDenied = false
                                    viewModel.setCameraEnabled(true)
                                } else {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gestures_camera_toggle"),
                        ) {
                            Icon(Icons.Rounded.Videocam, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.camera_enable))
                        }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.setCameraEnabled(false) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gestures_camera_toggle"),
                        ) {
                            Icon(Icons.Rounded.VideocamOff, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(R.string.camera_disable))
                        }
                    }

                    if (permissionDenied) {
                        Text(
                            text = stringResource(R.string.camera_permission_denied),
                            style = MaterialTheme.typography.bodySmall,
                            color = Rose400,
                        )
                    }
                }
            }

            val chartSection: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusChip("Hands: ${uiState.handCount}", Indigo400)
                        StatusChip("Face: ${uiState.activeFaceCue}", Emerald400)
                        uiState.activeHandGestures.forEach { label ->
                            StatusChip(label, Cyan400)
                        }
                    }

                    SmoothMultiLineChart(
                        title = "Hand & Face Gesture Dynamics",
                        subtitle = "Live openness, pinch proximity, expressiveness & velocity",
                        series = chartSeries,
                        onToggleSeries = viewModel::toggleSeries,
                        emptyHint = "Enable the camera or press Play to capture gesture curves.",
                    )
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(modifier = Modifier.weight(1f)) { cameraSection() }
                    Box(modifier = Modifier.weight(1.25f)) { chartSection() }
                }
            } else {
                cameraSection()
                chartSection()
            }

            // Recent Gesture Event Log
            if (uiState.events.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), MaterialTheme.shapes.medium)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Session Gesture Events",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            uiState.events.forEach { evt ->
                                StatusChip(
                                    text = "${evt.source}: ${evt.label}",
                                    color = if (evt.source == "Hand") Cyan400 else Emerald400,
                                )
                            }
                        }
                    }
                }
            }

            AiSummaryCard(
                state = uiState.aiSummary,
                canGenerate = uiState.samples.size >= 3,
                buttonLabel = "Summarize Session",
                onGenerateClick = { viewModel.generateAiSummary() },
                testTag = "gestures_ai_summary_button",
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StatusChip(text: String, color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
