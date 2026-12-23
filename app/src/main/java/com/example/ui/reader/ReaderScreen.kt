package com.example.ui.reader

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.CameraPreviewWithOverlay
import com.example.ui.components.hasCameraPermission
import com.example.ui.theme.Amber400
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Indigo600
import com.example.ui.theme.Rose400
import com.example.ui.theme.Slate400
import com.example.ui.theme.Slate700
import com.example.vision.CalibrationPhase
import com.example.vision.MediaPipeVisionManager
import com.example.vision.ReaderGestureType
import com.example.vision.SensitivityPreset
import com.example.vision.VisionPipelineMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    visionManager: MediaPipeVisionManager,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cameraState by visionManager.cameraState.collectAsStateWithLifecycle()
    val latestFrame by visionManager.latestFrame.collectAsStateWithLifecycle()

    var hasPermission by remember { mutableStateOf(hasCameraPermission(context)) }
    val scrollState = rememberScrollState()
    val wordYOffsets = remember(uiState.passageIndex) { mutableStateMapOf<Int, Int>() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (granted) {
            viewModel.setFacialControlEnabled(true)
        } else {
            viewModel.onPermissionDenied()
        }
    }

    // Bind frame listener exclusively while inside Reader and unbind/stop camera on exit.
    DisposableEffect(visionManager) {
        visionManager.setOnFrameListener { frame ->
            viewModel.onVisionFrame(frame)
        }
        onDispose {
            visionManager.setOnFrameListener(null)
            viewModel.onExitReader()
        }
    }

    // Smooth auto-scroll to keep the highlighted word centered in the reading viewport.
    LaunchedEffect(uiState.currentWordIndex) {
        val targetY = wordYOffsets[uiState.currentWordIndex]
        if (targetY != null) {
            scrollState.animateScrollTo((targetY - 120).coerceAtLeast(0))
        }
    }

    val passage = uiState.activePassage
    val words = passage.words
    val progress = if (words.isNotEmpty()) (uiState.currentWordIndex + 1).toFloat() / words.size else 0f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isWide = maxWidth >= 700.dp

        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.reader_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.reader_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate400,
                    )
                }
                IconButton(
                    onClick = { viewModel.setShowCalibrationSheet(true) },
                    modifier = Modifier.testTag("reader_guide_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HelpOutline,
                        contentDescription = stringResource(R.string.reader_guide_button),
                        tint = Indigo400,
                    )
                }
            }

            // Facial Control Toggle Card (starts OFF; requests camera permission only when enabled)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .border(
                            1.dp,
                            if (uiState.facialControlEnabled) Indigo400.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
                            MaterialTheme.shapes.large,
                        )
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.reader_toggle_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (uiState.facialControlEnabled) {
                                    "Right gesture → +1 word · Left gesture → -1 word"
                                } else {
                                    "Off by default. Camera starts only when enabled."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate400,
                            )
                        }
                        Switch(
                            checked = uiState.facialControlEnabled,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    if (hasCameraPermission(context)) {
                                        hasPermission = true
                                        viewModel.setFacialControlEnabled(true)
                                    } else {
                                        permissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                } else {
                                    viewModel.setFacialControlEnabled(false)
                                }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = Indigo600),
                            modifier = Modifier.testTag("reader_facial_control_toggle"),
                        )
                    }

                    if (uiState.permissionDenied) {
                        Text(
                            text = stringResource(R.string.camera_permission_denied),
                            style = MaterialTheme.typography.bodySmall,
                            color = Rose400,
                            modifier = Modifier.testTag("reader_permission_denied_notice"),
                        )
                    }

                    // Active Camera Preview + Calibration Actions (only visible while toggle is ON)
                    AnimatedVisibility(visible = uiState.facialControlEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CameraPreviewWithOverlay(
                                    visionManager = visionManager,
                                    cameraEnabled = uiState.facialControlEnabled,
                                    hasPermission = hasPermission,
                                    pipelineMode = VisionPipelineMode.FACE_ONLY,
                                    cameraState = cameraState,
                                    latestFrame = latestFrame,
                                    showPrivacyBadge = false,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(if (isWide) 160.dp else 130.dp),
                                    placeholderText = "Camera off",
                                )

                                Column(
                                    modifier = Modifier.weight(1.1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val calPhase = uiState.calibration.phase
                                    Text(
                                        text = when (calPhase) {
                                            CalibrationPhase.UNCALIBRATED -> "Step 1: Calibrate neutral"
                                            CalibrationPhase.CALIBRATING -> "Hold still (${uiState.calibration.samplesCollected}/${uiState.calibration.targetSamples})"
                                            CalibrationPhase.CALIBRATED -> "Calibrated & ready"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when (calPhase) {
                                            CalibrationPhase.CALIBRATED -> Emerald400
                                            CalibrationPhase.CALIBRATING -> Amber400
                                            CalibrationPhase.UNCALIBRATED -> Indigo400
                                        },
                                    )

                                    if (calPhase == CalibrationPhase.CALIBRATING) {
                                        LinearProgressIndicator(
                                            progress = { uiState.calibration.progress },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = Indigo400,
                                        )
                                    }

                                    Button(
                                        onClick = { viewModel.startCalibration() },
                                        colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("reader_calibrate_button"),
                                    ) {
                                        Icon(Icons.Rounded.CenterFocusStrong, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text(
                                            if (calPhase == CalibrationPhase.CALIBRATED) {
                                                stringResource(R.string.reader_recalibrate)
                                            } else {
                                                stringResource(R.string.reader_calibrate)
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = { viewModel.setShowCalibrationSheet(true) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("reader_open_guide_button"),
                                    ) {
                                        Text("Test gestures & limits", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }

                            // Rotary-phone style chin/head dial arc indicator
                            RotaryHeadDialIndicator(
                                yawNormalized = uiState.headYawNormalized,
                                threshold = when (uiState.sensitivityPreset) {
                                    SensitivityPreset.HIGH -> 0.22f
                                    SensitivityPreset.BALANCED -> 0.30f
                                    SensitivityPreset.STRICT -> 0.40f
                                },
                                waitingForNeutral = uiState.waitingForNeutral,
                            )

                            // One-tap Sensitivity Preset chips (High / Balanced / Strict)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Sensitivity:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate400,
                                )
                                SensitivityPreset.entries.forEach { preset ->
                                    val selected = uiState.sensitivityPreset == preset
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(50))
                                            .background(if (selected) Indigo600 else MaterialTheme.colorScheme.surfaceContainerHigh)
                                            .border(
                                                1.dp,
                                                if (selected) Indigo400 else Slate700,
                                                RoundedCornerShape(50),
                                            )
                                            .clickable { viewModel.setSensitivityPreset(preset) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                            .testTag("reader_sensitivity_${preset.name.lowercase()}"),
                                    ) {
                                        Text(
                                            text = preset.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.onBackground else Slate400,
                                        )
                                    }
                                }
                            }

                            // Compact live blendshape telemetry pills so users immediately verify every muscle reacts.
                            if (uiState.meters.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    uiState.meters.forEach { m ->
                                        val isHit = !m.bilateralOnly && (m.leftValue >= m.threshold || m.rightValue >= m.threshold)
                                        val chipColor = when {
                                            !m.supported -> Rose400
                                            isHit -> Emerald400
                                            m.bilateralOnly -> Slate400
                                            else -> Cyan400
                                        }
                                        val label = if (m.bilateralOnly) {
                                            "${m.familyName} ${(m.leftValue * 100).toInt()}%"
                                        } else {
                                            "${m.familyName} L${(m.leftValue * 100).toInt()}/R${(m.rightValue * 100).toInt()}"
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(chipColor.copy(alpha = 0.14f))
                                                .border(1.dp, chipColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                                                .padding(horizontal = 9.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = chipColor,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Cyan400, modifier = Modifier.size(13.dp))
                                    Text(
                                        text = if (uiState.faceDetected) {
                                            "Local · ${uiState.blendshapeCount} blendshapes live"
                                        } else {
                                            stringResource(R.string.privacy_local_only)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Cyan400,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (uiState.invertSideMapping) Indigo600
                                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        )
                                        .border(1.dp, Slate700, RoundedCornerShape(50))
                                        .clickable { viewModel.toggleInvertSideMapping() }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                        .testTag("reader_invert_sides_chip"),
                                ) {
                                    Text(
                                        text = if (uiState.invertSideMapping) "L/R Inverted" else "Normal L/R",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Discreet Live Gesture Recognition Pill
            GestureFeedbackBanner(
                uiState = uiState,
                modifier = Modifier.testTag("reader_gesture_indicator"),
            )

            // Passage Selector & Text Size Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ReaderPassages.all.forEachIndexed { idx, item ->
                        val selected = idx == uiState.passageIndex
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) Indigo600 else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(
                                    1.dp,
                                    if (selected) Indigo400 else Slate700,
                                    RoundedCornerShape(50),
                                )
                                .clickable { viewModel.selectPassage(idx) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("reader_passage_$idx"),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onBackground else Slate400,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.adjustFontSize(-2f) },
                        modifier = Modifier.testTag("reader_font_dec"),
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease font size", tint = Slate400)
                    }
                    IconButton(
                        onClick = { viewModel.adjustFontSize(2f) },
                        modifier = Modifier.testTag("reader_font_inc"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase font size", tint = Slate400)
                    }
                }
            }

            // Highlighted Single-Word Reading Canvas
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), MaterialTheme.shapes.large)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Word ${uiState.currentWordIndex + 1} of ${words.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Cyan400,
                            modifier = Modifier.testTag("reader_word_counter"),
                        )
                        Text(
                            text = "${(progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = Slate400,
                        )
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(50)),
                        color = Indigo400,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        words.forEachIndexed { idx, word ->
                            val isActive = idx == uiState.currentWordIndex
                            val bgColor by animateColorAsState(
                                targetValue = if (isActive) Indigo600 else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0f),
                                label = "word_highlight",
                            )
                            Text(
                                text = word,
                                fontSize = uiState.fontSizeSp.sp,
                                lineHeight = (uiState.fontSizeSp * 1.45f).sp,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.onBackground
                                } else if (idx < uiState.currentWordIndex) {
                                    Slate400.copy(alpha = 0.72f)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier
                                    .onGloballyPositioned { coords ->
                                        wordYOffsets[idx] = coords.positionInParent().y.toInt()
                                    }
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bgColor)
                                    .border(
                                        width = if (isActive) 1.dp else 0.dp,
                                        color = if (isActive) Cyan400.copy(alpha = 0.8f) else androidx.compose.ui.graphics.Color.Transparent,
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .clickable { viewModel.jumpToWord(idx) }
                                    .padding(horizontal = if (isActive) 6.dp else 2.dp, vertical = 2.dp)
                                    .let { mod ->
                                        if (isActive) mod.testTag("reader_active_word") else mod
                                    },
                            )
                        }
                    }
                }
            }

            // Always-Available Manual Reading Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { viewModel.previousWord() },
                    enabled = uiState.currentWordIndex > 0,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reader_prev_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Prev")
                }
                OutlinedButton(
                    onClick = { viewModel.resetReadingPosition() },
                    modifier = Modifier.testTag("reader_reset_button"),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.reader_reset), modifier = Modifier.size(18.dp))
                }
                Button(
                    onClick = { viewModel.nextWord() },
                    enabled = uiState.currentWordIndex < (words.size - 1).coerceAtLeast(0),
                    colors = ButtonDefaults.buttonColors(containerColor = Indigo600),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("reader_next_button"),
                ) {
                    Text("Next")
                    Spacer(Modifier.size(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            // Compact capability transparency note directly visible on Reader
            Text(
                text = "Supported: Rotary chin/head dial (nudge side & return to center), hybrid iris+blendshape gaze, fast single-eye wink, unilateral brow raise/furrow, corner smile, and cheek lift. Forehead raise (browInnerUp) and cheek puff are bilateral-only live readouts.",
                style = MaterialTheme.typography.bodySmall,
                color = Slate400,
                modifier = Modifier.padding(bottom = 16.dp),
            )
        }
    }

    if (uiState.showCalibrationSheet) {
        ReaderCalibrationDialog(
            uiState = uiState,
            onStartCalibration = { viewModel.startCalibration() },
            onDismiss = { viewModel.setShowCalibrationSheet(false) },
        )
    }
}

@Composable
private fun GestureFeedbackBanner(
    uiState: ReaderUiState,
    modifier: Modifier = Modifier,
) {
    val dotColor = when {
        !uiState.facialControlEnabled -> Slate400
        uiState.symmetricSuppressed -> Amber400
        uiState.waitingForNeutral -> Cyan400
        uiState.lastRecognizedGesture != ReaderGestureType.NONE -> Emerald400
        else -> Indigo400
    }
    val statusText = when {
        !uiState.facialControlEnabled -> "Manual mode · Facial control off"
        uiState.calibration.phase == CalibrationPhase.UNCALIBRATED -> "Calibrate neutral face to arm gestures"
        uiState.calibration.phase == CalibrationPhase.CALIBRATING -> "Calibrating neutral baseline…"
        !uiState.faceDetected -> "Searching for face…"
        uiState.symmetricSuppressed -> "Symmetric expression ignored"
        uiState.waitingForNeutral -> "Detected ${uiState.lastRecognizedGesture.label} · Return to neutral"
        uiState.lastRecognizedGesture != ReaderGestureType.NONE -> {
            val deltaText = if (uiState.lastRecognizedDirection > 0) "+1 word" else "-1 word"
            "Last: ${uiState.lastRecognizedGesture.label} ($deltaText)"
        }
        else -> "Ready · Neutral face detected"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, dotColor.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun RotaryHeadDialIndicator(
    yawNormalized: Float,
    threshold: Float,
    waitingForNeutral: Boolean,
    modifier: Modifier = Modifier,
) {
    val clamped = yawNormalized.coerceIn(-1f, 1f)
    val dialColor = when {
        waitingForNeutral -> Cyan400
        clamped >= threshold -> Emerald400
        clamped <= -threshold -> Cyan400
        else -> Indigo400
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), MaterialTheme.shapes.small)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(
            modifier = Modifier
                .size(width = 64.dp, height = 38.dp),
        ) {
            val stroke = 4.dp.toPx()
            val arcSize = Size(size.width - stroke, (size.height - stroke) * 1.9f)
            val topLeft = Offset(stroke * 0.5f, stroke * 0.5f)
            // Semicircle track (180° left to 360° right)
            drawArc(
                color = Slate700,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            // Trigger zone arcs on left and right edges
            val sweepTrigger = (1f - threshold.coerceIn(0.1f, 0.8f)) * 90f
            drawArc(
                color = Cyan400.copy(alpha = 0.45f),
                startAngle = 180f,
                sweepAngle = sweepTrigger,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = Emerald400.copy(alpha = 0.45f),
                startAngle = 360f - sweepTrigger,
                sweepAngle = sweepTrigger,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            // Needle pivoting from center bottom of arc
            val pivot = Offset(size.width * 0.5f, size.height - 4.dp.toPx())
            val radius = size.height - 8.dp.toPx()
            val angleRad = Math.toRadians((-90.0) + (clamped * 80.0))
            val tip = Offset(
                x = pivot.x + (radius * kotlin.math.sin(angleRad + Math.PI * 0.5)).toFloat(),
                y = pivot.y - (radius * kotlin.math.cos(angleRad + Math.PI * 0.5)).toFloat(),
            )
            drawLine(
                color = dialColor,
                start = pivot,
                end = tip,
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color = dialColor, radius = 4.dp.toPx(), center = pivot)
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when {
                    waitingForNeutral -> "Spring back to center"
                    clamped >= threshold -> "Chin Right → +1 word"
                    clamped <= -threshold -> "Chin Left → -1 word"
                    else -> "Chin / Head Dial · Center"
                },
                style = MaterialTheme.typography.labelMedium,
                color = dialColor,
            )
            Text(
                text = "Nudge chin slightly right/left, then return to start",
                style = MaterialTheme.typography.labelSmall,
                color = Slate400,
            )
        }

        Text(
            text = "${(clamped * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
