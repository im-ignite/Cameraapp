package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GridOff
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.CameraUiState
import com.example.model.SaveMode
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CoralError
import com.example.ui.theme.CrispWhite
import com.example.ui.theme.LevelEmerald
import com.example.ui.theme.MutedWhite
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SoftCyan
import com.example.ui.theme.TranslucentPill
import com.example.ui.theme.TranslucentPillBorder
import java.util.Locale

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasRequestedPermission by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasRequestedPermission = true
        hasCameraPermission = granted
    }

    // Re-check permission when returning from App Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Prompt once automatically on first launch if not yet granted
    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !hasRequestedPermission) {
            hasRequestedPermission = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        val activity = context as? ComponentActivity
        val shouldShowRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } ?: false

        PermissionScreen(
            showSettingsFallback = hasRequestedPermission && !shouldShowRationale,
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            },
            modifier = modifier,
        )
        return
    }

    CameraViewfinderContent(
        viewModel = viewModel,
        modifier = modifier,
    )
}

@Composable
private fun CameraViewfinderContent(
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val saveMode by viewModel.saveMode.collectAsStateWithLifecycle()
    val showGrid by viewModel.showGrid.collectAsStateWithLifecycle()
    val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
    val shutterFlashVisible by viewModel.shutterFlashVisible.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val focusIndicator by viewModel.focusIndicator.collectAsStateWithLifecycle()
    val horizonTilt by viewModel.horizonTilt.collectAsStateWithLifecycle()
    val currentZoom by viewModel.cameraController.zoomRatio.collectAsStateWithLifecycle()

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
    }

    DisposableEffect(lifecycleOwner, previewView) {
        viewModel.cameraController.bindToLifecycle(
            lifecycleOwner = lifecycleOwner,
            previewView = previewView,
            onBindError = viewModel::onCameraBindError,
        )
        onDispose { }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Live Viewfinder Canvas + Overlay
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(AmoledBlack)
                    .pointerInput(previewView) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) {
                                viewModel.cameraController.zoomByScale(zoom)
                            }
                        }
                    }
                    .pointerInput(previewView) {
                        detectTapGestures { offset ->
                            viewModel.cameraController.focusAt(previewView, offset.x, offset.y)
                            viewModel.showFocusIndicator(offset.x, offset.y)
                        }
                    },
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize(),
                )

                FramingOverlay(
                    uiState = uiState,
                    showGrid = showGrid,
                    horizonTilt = horizonTilt,
                    focusIndicator = focusIndicator,
                    currentZoom = currentZoom,
                    onApplySuggestedZoom = viewModel::applySuggestedZoom,
                    onClearGuidance = viewModel::clearGuidance,
                )

                // Top edge-to-edge HUD bar
                TopHudBar(
                    currentZoom = currentZoom,
                    showGrid = showGrid,
                    uiState = uiState,
                    statusBanner = statusBanner,
                    onResetZoom = { viewModel.cameraController.setZoomRatio(1.0f) },
                    onToggleGrid = viewModel::toggleGrid,
                    onRetryScan = viewModel::scanCurrentFrame,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )

                // Visual-only shutter flash
                androidx.compose.animation.AnimatedVisibility(
                    visible = shutterFlashVisible,
                    enter = fadeIn(tween(35)),
                    exit = fadeOut(tween(140)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.72f)),
                    )
                }
            }

            // Pure-black AMOLED Bottom Control Deck
            BottomControlDeck(
                uiState = uiState,
                saveMode = saveMode,
                isCapturing = isCapturing,
                onSelectSaveMode = viewModel::setSaveMode,
                onScanClick = viewModel::scanCurrentFrame,
                onCaptureClick = viewModel::captureAndSave,
            )
        }
    }
}

@Composable
private fun TopHudBar(
    currentZoom: Float,
    showGrid: Boolean,
    uiState: CameraUiState,
    statusBanner: String?,
    onResetZoom: () -> Unit,
    onToggleGrid: () -> Unit,
    onRetryScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // App badge + live zoom pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TranslucentPill,
                    border = BorderStroke(1.dp, TranslucentPillBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .background(SoftCyan, CircleShape),
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.labelLarge,
                            color = CrispWhite,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TranslucentPill,
                    border = BorderStroke(
                        1.dp,
                        if (currentZoom > 1.05f) SoftCyan.copy(alpha = 0.55f) else TranslucentPillBorder,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable { onResetZoom() }
                        .testTag("zoom_badge"),
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1fx", currentZoom),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (currentZoom > 1.05f) SoftCyan else CrispWhite,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = TranslucentPill,
                border = BorderStroke(1.dp, TranslucentPillBorder),
            ) {
                IconButton(
                    onClick = onToggleGrid,
                    modifier = Modifier.testTag("grid_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (showGrid) Icons.Rounded.GridOn else Icons.Rounded.GridOff,
                        contentDescription = stringResource(R.string.toggle_grid_cd),
                        tint = if (showGrid) SoftCyan else MutedWhite,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Scanning status pill
        AnimatedVisibility(
            visible = uiState is CameraUiState.Scanning,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = TranslucentPill,
                border = BorderStroke(1.dp, SoftCyan.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = SoftCyan,
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = stringResource(R.string.scanning_status),
                        style = MaterialTheme.typography.bodySmall,
                        color = CrispWhite,
                    )
                }
            }
        }

        // Retryable error pill
        val errorState = uiState as? CameraUiState.Error
        AnimatedVisibility(
            visible = errorState != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
        ) {
            if (errorState != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TranslucentPill,
                    border = BorderStroke(1.dp, CoralError.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .testTag("error_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = CoralError,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = errorState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrispWhite,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (errorState.canRetry) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CoralError.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, CoralError.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clickable { onRetryScan() }
                                    .testTag("retry_scan_button"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = CoralError,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.retry_action),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CrispWhite,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // MediaStore save status pill
        AnimatedVisibility(
            visible = statusBanner != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
        ) {
            if (statusBanner != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TranslucentPill,
                    border = BorderStroke(1.dp, LevelEmerald.copy(alpha = 0.6f)),
                    modifier = Modifier.testTag("save_status_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = LevelEmerald,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = statusBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrispWhite,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomControlDeck(
    uiState: CameraUiState,
    saveMode: SaveMode,
    isCapturing: Boolean,
    onSelectSaveMode: (SaveMode) -> Unit,
    onScanClick: () -> Unit,
    onCaptureClick: () -> Unit,
) {
    val isScanning = uiState is CameraUiState.Scanning
    val hasActiveGuide = uiState is CameraUiState.Guided

    val scanPulseTransition = rememberInfiniteTransition(label = "scanButtonPulse")
    val pulseBorderAlpha by scanPulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanBorderAlpha",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AmoledBlack)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Save Full vs Save Suggested Crop segmented toggle
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, TranslucentPillBorder),
            modifier = Modifier.widthIn(max = 380.dp),
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SaveModeChip(
                    label = stringResource(R.string.save_full),
                    icon = Icons.Rounded.PhotoCamera,
                    selected = saveMode == SaveMode.FULL,
                    onClick = { onSelectSaveMode(SaveMode.FULL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_full_button"),
                )
                SaveModeChip(
                    label = stringResource(R.string.save_crop),
                    icon = Icons.Rounded.Crop,
                    selected = saveMode == SaveMode.SUGGESTED_CROP,
                    accentBadge = saveMode == SaveMode.SUGGESTED_CROP && hasActiveGuide,
                    onClick = { onSelectSaveMode(SaveMode.SUGGESTED_CROP) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mode_crop_button"),
                )
            }
        }

        // Main action deck: Sparkle Scan + Centered Shutter + Balance spacer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Sparkle Scan button
            val scanBorderColor = if (isScanning) {
                SoftCyan.copy(alpha = pulseBorderAlpha)
            } else {
                SoftCyan.copy(alpha = 0.7f)
            }
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = if (isScanning) SoftCyan.copy(alpha = 0.16f) else ObsidianSurface,
                border = BorderStroke(1.4.dp, scanBorderColor),
                modifier = Modifier
                    .heightIn(min = 50.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .clickable(enabled = !isScanning) { onScanClick() }
                    .testTag("scan_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = SoftCyan,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SoftCyan,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.scan_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = CrispWhite,
                    )
                }
            }

            // Shutter Capture button (purely visual feedback, zero haptics)
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .border(
                        width = 3.dp,
                        brush = Brush.linearGradient(
                            colors = if (saveMode == SaveMode.SUGGESTED_CROP && hasActiveGuide) {
                                listOf(SoftCyan, CrispWhite)
                            } else {
                                listOf(CrispWhite, CrispWhite)
                            },
                        ),
                        shape = CircleShape,
                    )
                    .clickable(enabled = !isCapturing) { onCaptureClick() }
                    .testTag("capture_button"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isCapturing) 54.dp else 60.dp)
                        .background(
                            color = if (isCapturing) MutedWhite else CrispWhite,
                            shape = CircleShape,
                        ),
                )
            }

            // Right balancing status slot so Shutter remains dead-center
            Box(
                modifier = Modifier.width(104.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                val modeBadge = when {
                    saveMode == SaveMode.SUGGESTED_CROP && hasActiveGuide -> "CROP ON"
                    saveMode == SaveMode.SUGGESTED_CROP -> "SCAN 1ST"
                    else -> "FULL"
                }
                val badgeColor = if (saveMode == SaveMode.SUGGESTED_CROP && hasActiveGuide) {
                    SoftCyan
                } else {
                    MutedWhite
                }
                Text(
                    text = modeBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SaveModeChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentBadge: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) SoftCyan.copy(alpha = 0.18f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, SoftCyan.copy(alpha = 0.55f)) else null,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected || accentBadge) SoftCyan else MutedWhite,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) CrispWhite else MutedWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
