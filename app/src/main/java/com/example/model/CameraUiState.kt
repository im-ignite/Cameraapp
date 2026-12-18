package com.example.model

sealed interface CameraUiState {
    data object Idle : CameraUiState
    data object Scanning : CameraUiState
    data class Guided(val result: CompositionResult) : CameraUiState
    data class Error(val message: String, val canRetry: Boolean = true) : CameraUiState
}

enum class SaveMode {
    FULL,
    SUGGESTED_CROP,
}

data class FocusTapIndicator(
    val x: Float,
    val y: Float,
    val id: Long,
)
