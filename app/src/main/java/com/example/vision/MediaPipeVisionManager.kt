package com.example.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "MediaPipeVision"
private const val FACE_MODEL_ASSET = "face_landmarker.task"
private const val HAND_MODEL_ASSET = "hand_landmarker.task"

/**
 * Local-only CameraX + MediaPipe FaceLandmarker / HandLandmarker pipeline.
 *
 * Uses ImageProxy.toBitmap() to handle arbitrary rowStride/pixelStride padding cleanly
 * across devices and emulators, enforces strictly monotonic timestamps for MediaPipe
 * RunningMode.VIDEO, and keeps all frame processing strictly in memory.
 */
class MediaPipeVisionManager(private val context: Context) {

    private val analyzerExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val isReleased = AtomicBoolean(false)
    private val sessionGeneration = AtomicInteger(0)

    private var cameraProvider: ProcessCameraProvider? = null
    private var faceLandmarker: FaceLandmarker? = null
    private var handLandmarker: HandLandmarker? = null
    private var activeMode: VisionPipelineMode = VisionPipelineMode.FACE_ONLY
    private var lastFrameTimeMs: Long = 0L
    private var lastInferenceTimestampMs: Long = 0L
    private var smoothedFps: Float = 0f

    private val _cameraState = MutableStateFlow<VisionCameraState>(VisionCameraState.Idle)
    val cameraState: StateFlow<VisionCameraState> = _cameraState.asStateFlow()

    private val _latestFrame = MutableStateFlow<VisionFrame?>(null)
    val latestFrame: StateFlow<VisionFrame?> = _latestFrame.asStateFlow()

    private var onFrameListener: ((VisionFrame) -> Unit)? = null

    fun setOnFrameListener(listener: ((VisionFrame) -> Unit)?) {
        onFrameListener = listener
    }

    fun start(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        mode: VisionPipelineMode,
    ) {
        if (isReleased.get()) return
        val generation = sessionGeneration.incrementAndGet()
        _cameraState.value = VisionCameraState.Starting
        activeMode = mode

        analyzerExecutor.execute {
            if (isReleased.get() || sessionGeneration.get() != generation) return@execute
            try {
                ensureDetectorsInitialized(mode)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize MediaPipe detectors", e)
                if (sessionGeneration.get() == generation) {
                    _cameraState.value = VisionCameraState.Error(
                        e.localizedMessage ?: "Failed to load on-device vision models.",
                    )
                }
                return@execute
            }

            ContextCompat.getMainExecutor(context).execute {
                if (isReleased.get() || sessionGeneration.get() != generation) return@execute
                bindCamera(lifecycleOwner, previewView, generation)
            }
        }
    }

    fun stop() {
        sessionGeneration.incrementAndGet()
        val provider = cameraProvider
        if (provider != null) {
            ContextCompat.getMainExecutor(context).execute {
                try {
                    provider.unbindAll()
                } catch (e: Exception) {
                    Log.w(TAG, "Error unbinding camera provider", e)
                }
            }
        }
        _cameraState.value = VisionCameraState.Idle
        _latestFrame.value = null
    }

    fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        stop()
        analyzerExecutor.execute {
            runCatching { faceLandmarker?.close() }
            runCatching { handLandmarker?.close() }
            faceLandmarker = null
            handLandmarker = null
        }
        analyzerExecutor.shutdown()
    }

    private fun ensureDetectorsInitialized(mode: VisionPipelineMode) {
        if (faceLandmarker == null) {
            val faceBaseOptions = BaseOptions.builder()
                .setModelAssetPath(FACE_MODEL_ASSET)
                .build()
            val faceOptions = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(faceBaseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumFaces(1)
                .setMinFaceDetectionConfidence(0.4f)
                .setMinFacePresenceConfidence(0.4f)
                .setMinTrackingConfidence(0.4f)
                .setOutputFaceBlendshapes(true)
                .build()
            faceLandmarker = FaceLandmarker.createFromOptions(context, faceOptions)
        }

        if (mode == VisionPipelineMode.FACE_AND_HANDS && handLandmarker == null) {
            val handBaseOptions = BaseOptions.builder()
                .setModelAssetPath(HAND_MODEL_ASSET)
                .build()
            val handOptions = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(handBaseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.4f)
                .setMinHandPresenceConfidence(0.4f)
                .setMinTrackingConfidence(0.4f)
                .build()
            handLandmarker = HandLandmarker.createFromOptions(context, handOptions)
        }
    }

    private fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        generation: Int,
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (isReleased.get() || sessionGeneration.get() != generation) return@addListener
                try {
                    val provider = future.get()
                    cameraProvider = provider
                    provider.unbindAll()

                    val preview = Preview.Builder()
                        .build()
                        .also { it.setSurfaceProvider(previewView.surfaceProvider) }

                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()
                        .also {
                            it.setAnalyzer(analyzerExecutor, ::analyzeImageProxy)
                        }

                    val selector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    _cameraState.value = VisionCameraState.Active
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to bind CameraX use cases", e)
                    _cameraState.value = VisionCameraState.Error(
                        e.localizedMessage ?: "Unable to start front camera.",
                    )
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun analyzeImageProxy(imageProxy: ImageProxy) {
        var rawBitmap: Bitmap? = null
        var uprightBitmap: Bitmap? = null
        try {
            if (isReleased.get()) return

            // Guarantee strictly increasing timestamps required by MediaPipe RunningMode.VIDEO.
            val nowMs = SystemClock.uptimeMillis()
            val safeTimestampMs = maxOf(nowMs, lastInferenceTimestampMs + 1L)
            lastInferenceTimestampMs = safeTimestampMs

            val dt = (nowMs - lastFrameTimeMs).coerceAtLeast(1L)
            if (lastFrameTimeMs > 0L) {
                val instantFps = 1000f / dt
                smoothedFps = if (smoothedFps == 0f) instantFps else smoothedFps * 0.8f + instantFps * 0.2f
            }
            lastFrameTimeMs = nowMs

            // CameraX toBitmap() handles plane rowStride/pixelStride padding reliably on all devices.
            rawBitmap = imageProxy.toBitmap()

            val rotation = imageProxy.imageInfo.rotationDegrees.toFloat()
            uprightBitmap = if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            } else {
                rawBitmap
            }

            val mpImage = BitmapImageBuilder(uprightBitmap).build()
            val faceResult = faceLandmarker?.detectForVideo(mpImage, safeTimestampMs)
            val blendshapes = mutableMapOf<String, Float>()
            val faceLandmarks = mutableListOf<NormalizedPoint>()
            var faceDetected = false

            if (faceResult != null && faceResult.faceLandmarks().isNotEmpty()) {
                faceDetected = true
                faceResult.faceLandmarks()[0].forEach { lm ->
                    faceLandmarks.add(NormalizedPoint(lm.x(), lm.y()))
                }
                if (faceResult.faceBlendshapes().isPresent && faceResult.faceBlendshapes().get().isNotEmpty()) {
                    faceResult.faceBlendshapes().get()[0].forEach { category ->
                        blendshapes[category.categoryName()] = category.score()
                    }
                }
            }

            val hands = mutableListOf<HandData>()
            if (activeMode == VisionPipelineMode.FACE_AND_HANDS) {
                val handResult = handLandmarker?.detectForVideo(mpImage, safeTimestampMs)
                if (handResult != null) {
                    handResult.landmarks().forEachIndexed { index, handLms ->
                        val label = handResult.handednesses()
                            .getOrNull(index)
                            ?.firstOrNull()
                            ?.categoryName()
                            ?: "Hand"
                        val points = handLms.map { lm -> NormalizedPoint(lm.x(), lm.y()) }
                        hands.add(HandGestureClassifier.classify(label, points))
                    }
                }
            }

            val frame = VisionFrame(
                timestampMs = safeTimestampMs,
                fps = smoothedFps,
                faceFrame = FaceFrame(
                    timestampMs = safeTimestampMs,
                    faceDetected = faceDetected,
                    blendshapes = blendshapes,
                    landmarks = faceLandmarks,
                    blendshapeCount = blendshapes.size,
                ),
                hands = hands,
                frameWidth = uprightBitmap.width,
                frameHeight = uprightBitmap.height,
            )
            _latestFrame.value = frame
            onFrameListener?.invoke(frame)
        } catch (e: Exception) {
            Log.e(TAG, "Frame analysis error", e)
            _cameraState.value = VisionCameraState.Error(
                e.localizedMessage ?: "Frame analysis error.",
            )
        } finally {
            if (uprightBitmap != null && uprightBitmap !== rawBitmap) {
                uprightBitmap.recycle()
            }
            rawBitmap?.recycle()
            imageProxy.close()
        }
    }
}
