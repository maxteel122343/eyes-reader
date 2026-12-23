package com.example.ui.components

import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Indigo400
import com.example.ui.theme.Rose400
import com.example.ui.theme.Slate400
import com.example.vision.HandGestureClassifier
import com.example.vision.MediaPipeVisionManager
import com.example.vision.VisionCameraState
import com.example.vision.VisionFrame
import com.example.vision.VisionPipelineMode

fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

@Composable
fun CameraPreviewWithOverlay(
    visionManager: MediaPipeVisionManager,
    cameraEnabled: Boolean,
    hasPermission: Boolean,
    pipelineMode: VisionPipelineMode,
    cameraState: VisionCameraState,
    latestFrame: VisionFrame?,
    modifier: Modifier = Modifier,
    showPrivacyBadge: Boolean = true,
    placeholderText: String = "Camera paused — processed locally when active",
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    // Bind camera only when enabled + permitted + lifecycle started, and unbind cleanly on exit/pause.
    DisposableEffect(visionManager, cameraEnabled, hasPermission, pipelineMode, lifecycleOwner) {
        if (cameraEnabled && hasPermission) {
            visionManager.start(lifecycleOwner, previewView, pipelineMode)
        } else {
            visionManager.stop()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                -> visionManager.stop()
                Lifecycle.Event.ON_RESUME -> {
                    if (cameraEnabled && hasCameraPermission(context)) {
                        visionManager.start(lifecycleOwner, previewView, pipelineMode)
                    } else {
                        visionManager.stop()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            visionManager.stop()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(
                width = 1.dp,
                color = if (cameraEnabled && cameraState is VisionCameraState.Active) {
                    Indigo400.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = MaterialTheme.shapes.large,
            ),
    ) {
        if (cameraEnabled && hasPermission) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )

            // Mirrored landmark overlay aligns with front PreviewView while preserving anatomical blendshape sides.
            if (latestFrame != null) {
                LandmarkOverlayCanvas(
                    frame = latestFrame,
                    showHands = pipelineMode == VisionPipelineMode.FACE_AND_HANDS,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (cameraState is VisionCameraState.Starting) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x990B1120)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = Indigo400,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "Initializing local MediaPipe models…",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                        )
                    }
                }
            } else if (cameraState is VisionCameraState.Error) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xCC0B1120))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cameraState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Rose400,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = if (cameraEnabled && !hasPermission) {
                        Icons.Rounded.VideocamOff
                    } else {
                        Icons.Rounded.Videocam
                    },
                    contentDescription = "Camera status",
                    tint = Slate400,
                    modifier = Modifier.size(34.dp),
                )
                Text(
                    text = placeholderText,
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate400,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        // Status HUD pill (top-left)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xCC0B1120))
                .border(1.dp, Color(0x55334155), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val isLive = cameraEnabled && hasPermission && cameraState is VisionCameraState.Active
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isLive) Emerald400 else Slate400),
            )
            Text(
                text = if (isLive) {
                    val fps = latestFrame?.fps?.toInt() ?: 0
                    val faceTag = if (latestFrame?.faceFrame?.faceDetected == true) "Face" else "Searching"
                    "$faceTag · ${fps}fps"
                } else {
                    "Standby"
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
            )
        }

        if (showPrivacyBadge) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC0B1120))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "On-device only",
                    tint = Cyan400,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = "Local only",
                    style = MaterialTheme.typography.labelSmall,
                    color = Cyan400,
                )
            }
        }
    }
}

@Composable
private fun LandmarkOverlayCanvas(
    frame: VisionFrame,
    showHands: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Draw subtle face mesh points (mirror X to match front-camera PreviewView).
        val facePoints = frame.faceFrame.landmarks
        if (facePoints.isNotEmpty()) {
            val dotRadius = 1.6.dp.toPx()
            for (i in facePoints.indices step 2) {
                val pt = facePoints[i]
                drawCircle(
                    color = Cyan400.copy(alpha = 0.58f),
                    radius = dotRadius,
                    center = Offset((1f - pt.x) * w, pt.y * h),
                )
            }
        }

        if (showHands) {
            frame.hands.forEachIndexed { handIdx, hand ->
                val boneColor = if (handIdx == 0) Indigo400 else Emerald400
                val lms = hand.landmarks
                if (lms.size >= 21) {
                    HandGestureClassifier.HAND_CONNECTIONS.forEach { (startIdx, endIdx) ->
                        val a = lms[startIdx]
                        val b = lms[endIdx]
                        drawLine(
                            color = boneColor.copy(alpha = 0.85f),
                            start = Offset((1f - a.x) * w, a.y * h),
                            end = Offset((1f - b.x) * w, b.y * h),
                            strokeWidth = 2.4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    lms.forEachIndexed { idx, pt ->
                        val isTip = idx == 4 || idx == 8 || idx == 12 || idx == 16 || idx == 20
                        drawCircle(
                            color = if (isTip) Color.White else boneColor,
                            radius = if (isTip) 4.dp.toPx() else 2.5.dp.toPx(),
                            center = Offset((1f - pt.x) * w, pt.y * h),
                        )
                    }
                }
            }
        }
    }
}
