package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.camera.CameraController
import com.example.camera.HorizonLevelMonitor
import com.example.camera.HorizonTilt
import com.example.data.CompositionAnalyzer
import com.example.data.FirebaseCompositionAnalyzer
import com.example.data.ImageProcessor
import com.example.data.MediaStoreRepository
import com.example.data.OfflineException
import com.example.model.CameraUiState
import com.example.model.CompositionResult
import com.example.model.FocusTapIndicator
import com.example.model.SaveMode
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONException

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val analyzer: CompositionAnalyzer = FirebaseCompositionAnalyzer(application)
    private val mediaStoreRepository = MediaStoreRepository(application)
    private val horizonMonitor = HorizonLevelMonitor(application)

    val cameraController = CameraController(application)

    private val _uiState = MutableStateFlow<CameraUiState>(CameraUiState.Idle)
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private val _saveMode = MutableStateFlow(SaveMode.FULL)
    val saveMode: StateFlow<SaveMode> = _saveMode.asStateFlow()

    private val _showGrid = MutableStateFlow(true)
    val showGrid: StateFlow<Boolean> = _showGrid.asStateFlow()

    private val _isCapturing = MutableStateFlow(false)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    private val _shutterFlashVisible = MutableStateFlow(false)
    val shutterFlashVisible: StateFlow<Boolean> = _shutterFlashVisible.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _focusIndicator = MutableStateFlow<FocusTapIndicator?>(null)
    val focusIndicator: StateFlow<FocusTapIndicator?> = _focusIndicator.asStateFlow()

    val horizonTilt: StateFlow<HorizonTilt> = horizonMonitor.observeTilt()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = HorizonTilt(),
        )

    private var scanJob: Job? = null
    private var statusClearJob: Job? = null
    private var focusClearJob: Job? = null

    fun scanCurrentFrame() {
        if (_uiState.value is CameraUiState.Scanning) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.value = CameraUiState.Scanning
            var frameBitmapToRecycle: android.graphics.Bitmap? = null
            try {
                val frame = cameraController.grabAnalysisFrame()
                if (frame == null) {
                    _uiState.value = CameraUiState.Error("Camera frame not ready yet. Please try again.")
                    return@launch
                }
                frameBitmapToRecycle = frame.uprightBitmap
                val result = analyzer.analyzeFrame(frame)
                _uiState.value = CameraUiState.Guided(result)
            } catch (e: OfflineException) {
                Log.w(TAG, "Scan aborted: offline", e)
                _uiState.value = CameraUiState.Error(e.message ?: "You appear offline. Connect to analyze framing.")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Vision scan timed out", e)
                _uiState.value = CameraUiState.Error("Analysis timed out. Check signal and retry.")
            } catch (e: RequestTimeoutException) {
                Log.e(TAG, "Vision request timed out", e)
                _uiState.value = CameraUiState.Error("Request timed out. Tap Retry to scan again.")
            } catch (e: QuotaExceededException) {
                Log.e(TAG, "Vision quota exceeded", e)
                _uiState.value = CameraUiState.Error("Rate limit reached. Wait a moment and retry.")
            } catch (e: ServerException) {
                Log.e(TAG, "Vision server error", e)
                val friendly = when {
                    e.message?.contains("429") == true -> "Too many requests. Wait a moment and retry."
                    e.message?.contains("403") == true -> "Vision service access denied. Check app setup."
                    else -> "Vision service temporarily unavailable. Tap Retry."
                }
                _uiState.value = CameraUiState.Error(friendly)
            } catch (e: JSONException) {
                Log.e(TAG, "Malformed JSON from vision model", e)
                _uiState.value = CameraUiState.Error("Unexpected composition response. Tap Retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision scan failed", e)
                _uiState.value = CameraUiState.Error(
                    e.localizedMessage?.take(80) ?: "Unable to analyze scene. Tap Retry."
                )
            } finally {
                frameBitmapToRecycle?.recycle()
            }
        }
    }

    fun captureAndSave() {
        if (_isCapturing.value) return
        viewModelScope.launch {
            _isCapturing.value = true
            triggerVisualShutterFlash()
            var fullBitmap: android.graphics.Bitmap? = null
            var bitmapToSave: android.graphics.Bitmap? = null
            try {
                fullBitmap = cameraController.capturePhotoBitmap()
                if (fullBitmap == null) {
                    showTransientStatus("Could not capture photo. Please try again.")
                    return@launch
                }

                val activeGuide: CompositionResult? = (_uiState.value as? CameraUiState.Guided)?.result
                val shouldCrop = _saveMode.value == SaveMode.SUGGESTED_CROP && activeGuide != null

                bitmapToSave = if (shouldCrop && activeGuide != null) {
                    ImageProcessor.cropNormalized(
                        source = fullBitmap,
                        left = activeGuide.left,
                        top = activeGuide.top,
                        right = activeGuide.right,
                        bottom = activeGuide.bottom,
                    )
                } else {
                    fullBitmap
                }

                val saveResult = mediaStoreRepository.saveJpegToGallery(
                    bitmap = bitmapToSave,
                    isCropped = shouldCrop,
                )
                saveResult.fold(
                    onSuccess = {
                        val message = if (shouldCrop) {
                            "Saved suggested crop to Gallery"
                        } else {
                            "Saved full photo to Gallery"
                        }
                        showTransientStatus(message)
                    },
                    onFailure = { error ->
                        Log.e(TAG, "MediaStore save failed", error)
                        showTransientStatus("Failed to save photo: ${error.localizedMessage ?: "Storage error"}")
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Capture failed", e)
                showTransientStatus("Could not capture photo. Please try again.")
            } finally {
                if (bitmapToSave != null && bitmapToSave !== fullBitmap) {
                    bitmapToSave.recycle()
                }
                fullBitmap?.recycle()
                _isCapturing.value = false
            }
        }
    }

    fun toggleSaveMode() {
        _saveMode.value = if (_saveMode.value == SaveMode.FULL) {
            SaveMode.SUGGESTED_CROP
        } else {
            SaveMode.FULL
        }
    }

    fun setSaveMode(mode: SaveMode) {
        _saveMode.value = mode
    }

    fun toggleGrid() {
        _showGrid.value = !_showGrid.value
    }

    fun clearGuidance() {
        scanJob?.cancel()
        _uiState.value = CameraUiState.Idle
    }

    fun onCameraBindError(message: String) {
        _uiState.value = CameraUiState.Error(message, canRetry = false)
    }

    fun applySuggestedZoom(zoom: Float) {
        cameraController.setZoomRatio(zoom)
    }

    fun showFocusIndicator(x: Float, y: Float) {
        focusClearJob?.cancel()
        val indicator = FocusTapIndicator(x = x, y = y, id = System.currentTimeMillis())
        _focusIndicator.value = indicator
        focusClearJob = viewModelScope.launch {
            delay(1_100L)
            if (_focusIndicator.value?.id == indicator.id) {
                _focusIndicator.value = null
            }
        }
    }

    private fun triggerVisualShutterFlash() {
        viewModelScope.launch {
            _shutterFlashVisible.value = true
            delay(110L)
            _shutterFlashVisible.value = false
        }
    }

    private fun showTransientStatus(message: String) {
        statusClearJob?.cancel()
        _statusBanner.value = message
        statusClearJob = viewModelScope.launch {
            delay(2_600L)
            _statusBanner.value = null
        }
    }

    override fun onCleared() {
        super.onCleared()
        cameraController.release()
    }

    private companion object {
        const val TAG = "CameraViewModel"
    }
}
