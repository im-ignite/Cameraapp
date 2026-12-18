package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.data.ImageProcessor
import com.example.data.PreparedFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class CameraController(private val context: Context) {

    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val pendingScanFrame = AtomicReference<CompletableDeferred<PreparedFrame?>?>(null)

    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null

    private val _zoomRatio = MutableStateFlow(1.0f)
    val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    private val _zoomRange = MutableStateFlow(1.0f..8.0f)
    val zoomRange: StateFlow<ClosedFloatingPointRange<Float>> = _zoomRange.asStateFlow()

    private val _isCameraReady = MutableStateFlow(false)
    val isCameraReady: StateFlow<Boolean> = _isCameraReady.asStateFlow()

    fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onBindError: (String) -> Unit,
    ) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                try {
                    val provider = providerFuture.get()
                    cameraProvider = provider

                    val resolutionSelector = ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .build()

                    val preview = Preview.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .build()
                        .also { it.surfaceProvider = previewView.surfaceProvider }

                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setResolutionSelector(resolutionSelector)
                        .build()

                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setResolutionSelector(resolutionSelector)
                        .build()
                        .also { analyzer ->
                            analyzer.setAnalyzer(cameraExecutor) { imageProxy ->
                                handleAnalysisFrame(imageProxy)
                            }
                        }

                    provider.unbindAll()
                    val boundCamera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        capture,
                        analysis,
                    )

                    camera = boundCamera
                    imageCapture = capture
                    _isCameraReady.value = true

                    boundCamera.cameraInfo.zoomState.observe(lifecycleOwner) { state ->
                        if (state != null) {
                            _zoomRatio.value = state.zoomRatio
                            _zoomRange.value = state.minZoomRatio..state.maxZoomRatio
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to bind CameraX use cases", e)
                    _isCameraReady.value = false
                    onBindError(e.localizedMessage ?: "Unable to start camera preview.")
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun handleAnalysisFrame(imageProxy: ImageProxy) {
        try {
            val request = pendingScanFrame.getAndSet(null)
            if (request != null && request.isActive) {
                val prepared = ImageProcessor.prepareFrameForAnalysis(imageProxy)
                request.complete(prepared)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare analysis frame", e)
        } finally {
            imageProxy.close()
        }
    }

    suspend fun grabAnalysisFrame(): PreparedFrame? {
        val deferred = CompletableDeferred<PreparedFrame?>()
        pendingScanFrame.getAndSet(deferred)?.cancel()
        val fromAnalysis = withTimeoutOrNull(1_500L) {
            deferred.await()
        }
        if (fromAnalysis != null) {
            return fromAnalysis
        }
        pendingScanFrame.compareAndSet(deferred, null)

        // Fallback to an in-memory ImageCapture frame if analysis hasn't emitted yet.
        val captured = capturePhotoBitmap() ?: return null
        return ImageProcessor.prepareBitmapForAnalysis(captured)
    }

    suspend fun capturePhotoBitmap(): Bitmap? {
        val capture = imageCapture ?: return null
        return suspendCancellableCoroutine { continuation ->
            capture.takePicture(
                cameraExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        try {
                            val upright = ImageProcessor.imageProxyToUprightBitmap(image)
                            if (continuation.isActive) {
                                continuation.resume(upright)
                            } else {
                                upright.recycle()
                            }
                        } catch (e: Exception) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(e)
                            }
                        } finally {
                            image.close()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(exception)
                        }
                    }
                },
            )
        }
    }

    fun zoomByScale(scaleFactor: Float) {
        val current = _zoomRatio.value
        setZoomRatio(current * scaleFactor)
    }

    fun setZoomRatio(targetRatio: Float) {
        val cam = camera ?: return
        val range = _zoomRange.value
        val clamped = targetRatio.coerceIn(range.start, range.endInclusive)
        cam.cameraControl.setZoomRatio(clamped)
    }

    fun focusAt(previewView: PreviewView, x: Float, y: Float) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    fun release() {
        pendingScanFrame.getAndSet(null)?.cancel()
        cameraProvider?.unbindAll()
        camera = null
        imageCapture = null
        _isCameraReady.value = false
        cameraExecutor.shutdown()
    }

    private companion object {
        const val TAG = "CameraController"
    }
}
