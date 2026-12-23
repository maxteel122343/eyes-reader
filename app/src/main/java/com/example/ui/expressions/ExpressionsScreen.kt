package com.example.ui.expressions

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.ui.theme.Violet400
import com.example.vision.MediaPipeVisionManager
import com.example.vision.VisionPipelineMode

@Composable
fun ExpressionsScreen(
    viewModel: ExpressionsViewModel,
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
            ChartSeries("joy", "Joy", Emerald400, uiState.samples.map { it.joy }, "joy" in uiState.enabledSeries),
            ChartSeries("surprise", "Surprise", Indigo400, uiState.samples.map { it.surprise }, "surprise" in uiState.enabledSeries),
            ChartSeries("focus", "Focus", Cyan400, uiState.samples.map { it.focus }, "focus" in uiState.enabledSeries),
            ChartSeries("tension", "Tension", Amber400, uiState.samples.map { it.tension }, "tension" in uiState.enabledSeries),
            ChartSeries("blink", "Blink", Rose400, uiState.samples.map { it.blink }, "blink" in uiState.enabledSeries),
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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.expressions_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.expressions_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400,
                    )
                }
                IconButton(
                    onClick = { viewModel.clearHistory() },
                    modifier = Modifier.testTag("expressions_clear_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Clear chart history",
                        tint = Slate400,
                    )
                }
            }

            val cameraToggleBlock: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CameraPreviewWithOverlay(
                        visionManager = visionManager,
                        cameraEnabled = uiState.cameraEnabled,
                        hasPermission = hasPermission,
                        pipelineMode = VisionPipelineMode.FACE_ONLY,
                        cameraState = cameraState,
                        latestFrame = latestFrame,
                        modifier = Modifier.height(if (isWide) 280.dp else 230.dp),
                        placeholderText = "Start camera for real-time blendshape tracking",
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                    .weight(1f)
                                    .testTag("expressions_camera_toggle"),
                            ) {
                                Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.camera_enable))
                            }
                        } else {
                            OutlinedButton(
                                onClick = { viewModel.setCameraEnabled(false) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("expressions_camera_toggle"),
                            ) {
                                Icon(Icons.Rounded.VideocamOff, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.camera_disable))
                            }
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

            val statsRow: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricPillCard(
                        label = "DOMINANT",
                        value = uiState.dominantExpression,
                        accent = Indigo400,
                        icon = { Icon(Icons.Rounded.Face, null, tint = Indigo400, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.weight(1.4f),
                    )
                    MetricPillCard(
                        label = "ENGINE",
                        value = if (uiState.faceDetected) "${uiState.fps.toInt()} FPS" else "IDLE",
                        accent = if (uiState.faceDetected) Emerald400 else Slate400,
                        modifier = Modifier.weight(0.9f),
                    )
                    MetricPillCard(
                        label = "GAZE",
                        value = formatGaze(uiState.samples.lastOrNull()?.gazeOffset ?: 0f),
                        accent = Violet400,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        cameraToggleBlock()
                    }
                    Column(
                        modifier = Modifier.weight(1.25f),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        statsRow()
                        SmoothMultiLineChart(
                            title = "Smoothed Blendshape Curves",
                            subtitle = "EMA-filtered live expression intensities (0–100%)",
                            series = chartSeries,
                            onToggleSeries = viewModel::toggleSeries,
                        )
                    }
                }
            } else {
                cameraToggleBlock()
                statsRow()
                SmoothMultiLineChart(
                    title = "Smoothed Blendshape Curves",
                    subtitle = "EMA-filtered live expression intensities (0–100%)",
                    series = chartSeries,
                    onToggleSeries = viewModel::toggleSeries,
                )
            }

            AiSummaryCard(
                state = uiState.aiSummary,
                canGenerate = uiState.samples.size >= 3,
                buttonLabel = stringResource(R.string.ai_summary_action),
                onGenerateClick = { viewModel.generateAiSummary() },
                testTag = "expressions_ai_summary_button",
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MetricPillCard(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), MaterialTheme.shapes.medium)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                icon?.invoke()
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate400,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent.copy(alpha = 0.08f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

private fun formatGaze(offset: Float): String = when {
    offset > 0.22f -> "Right"
    offset < -0.22f -> "Left"
    else -> "Center"
}
