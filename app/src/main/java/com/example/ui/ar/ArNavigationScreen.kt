package com.example.ui.ar

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.GeoPlace
import com.example.ui.NexusViewModel
import com.example.ui.UiState
import com.example.ui.components.GlassPanel
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TelemetryAmber
import com.example.util.TileMath
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ArNavigationScreen(
    viewModel: NexusViewModel,
    onBackToMap: () -> Unit,
) {
    val context = LocalContext.current
    val orientation by viewModel.orientation.collectAsStateWithLifecycle()
    val gps by viewModel.gpsReading.collectAsStateWithLifecycle()
    val mapState by viewModel.mapState.collectAsStateWithLifecycle()
    val savedState by viewModel.savedPlacesState.collectAsStateWithLifecycle()
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    DisposableEffect(Unit) {
        viewModel.startCompassSensors()
        onDispose { viewModel.stopCompassSensors() }
    }

    val referencePoint = gps?.point ?: mapState.center
    val savedPlaces = (savedState as? UiState.Success)?.data.orEmpty().map {
        GeoPlace(it.id, it.name, it.category, it.address, it.latitude, it.longitude)
    }
    val arTargets: List<GeoPlace> = remember(mapState.selectedPlace, mapState.searchResults, savedPlaces) {
        buildList {
            mapState.selectedPlace?.let { add(it) }
            addAll(mapState.searchResults.take(5))
            addAll(savedPlaces.take(5))
        }.distinctBy { it.name }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (hasCameraPermission) {
            CameraPreviewLayer(modifier = Modifier.fillMaxSize())
        } else {
            // Sensor-only radar backdrop when camera permission hasn't been granted yet
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                GlassPanel(modifier = Modifier.padding(24.dp)) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                        Text("AR Camera Permission Needed", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Grant camera access to project live directional AR waypoints over your physical surroundings. Compass & GPS HUD remain active.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.testTag("grant_camera_button"),
                        ) {
                            Text("Enable AR Camera")
                        }
                    }
                }
            }
        }

        // AR HUD Graphics Layer
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f

            // Horizon Pitch Indicator
            val pitchOffset = (orientation.pitchDeg / 45f) * (size.height * 0.15f)
            drawLine(
                color = ElectricCyan.copy(alpha = 0.5f),
                start = Offset(cx - 120f, cy - pitchOffset),
                end = Offset(cx + 120f, cy - pitchOffset),
                strokeWidth = 2f,
            )
            // Center reticle
            drawCircle(ElectricCyan.copy(alpha = 0.7f), radius = 26f, center = Offset(cx, cy), style = Stroke(2f))
            drawCircle(Color.White, radius = 4f, center = Offset(cx, cy))

            // Primary target directional chevron
            val primaryTarget = mapState.selectedPlace ?: arTargets.firstOrNull()
            if (primaryTarget != null) {
                val bearing = TileMath.bearingDegrees(
                    referencePoint.latitude, referencePoint.longitude,
                    primaryTarget.latitude, primaryTarget.longitude,
                )
                val delta = normalizeAngleDelta(bearing.toFloat() - orientation.azimuthDeg)
                val chevronX = (cx + (delta / 35f) * (size.width * 0.4f)).coerceIn(60f, size.width - 60f)
                val chevronY = cy + 120f
                val path = Path().apply {
                    moveTo(chevronX, chevronY - 26f)
                    lineTo(chevronX + 22f, chevronY + 14f)
                    lineTo(chevronX, chevronY + 2f)
                    lineTo(chevronX - 22f, chevronY + 14f)
                    close()
                }
                drawPath(path, color = SignalEmerald)
            }
        }

        // Floating AR Landmark Overlays in Field of View
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val widthPx = constraints.maxWidth.toFloat()
            val heightPx = constraints.maxHeight.toFloat()

            arTargets.forEachIndexed { idx, target ->
                val bearing = TileMath.bearingDegrees(
                    referencePoint.latitude, referencePoint.longitude,
                    target.latitude, target.longitude,
                )
                val delta = normalizeAngleDelta(bearing.toFloat() - orientation.azimuthDeg)
                if (abs(delta) <= 45f) {
                    val xFraction = (delta + 45f) / 90f
                    val xPx = (xFraction * widthPx - 140f).roundToInt().coerceIn(16, (widthPx - 280f).roundToInt().coerceAtLeast(16))
                    val yPx = (heightPx * (0.28f + (idx % 3) * 0.11f)).roundToInt()
                    val distMeters = TileMath.haversineMeters(
                        referencePoint.latitude, referencePoint.longitude,
                        target.latitude, target.longitude,
                    )

                    GlassPanel(
                        cornerRadius = 14.dp,
                        modifier = Modifier.offset { IntOffset(xPx, yPx) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                            Column {
                                Text(target.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                Text(
                                    "${TileMath.formatDistance(distMeters, settings.distanceUnit)} • ${bearing.roundToInt()}°",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Calibration & Positioning Confidence Bar
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text(
                                text = "HDG ${orientation.azimuthDeg.roundToInt()}° • PITCH ${orientation.pitchDeg.roundToInt()}°",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = gps?.let { "GPS ±${it.accuracyMeters.roundToInt()}m" } ?: "Using Map Center (No GPS Lock)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TelemetryPill(
                        label = orientation.confidenceLabel,
                        isOnline = orientation.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM,
                        accentColor = if (orientation.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_HIGH) SignalEmerald else TelemetryAmber,
                    )
                }
            }
        }

        // Bottom AR Control Bar
        GlassPanel(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val activeTarget = mapState.selectedPlace ?: arTargets.firstOrNull()
                    Text(
                        text = activeTarget?.name ?: "Point camera to scan landmarks",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = activeTarget?.let {
                            val dist = TileMath.haversineMeters(referencePoint.latitude, referencePoint.longitude, it.latitude, it.longitude)
                            "${TileMath.formatDistance(dist, settings.distanceUnit)} • ${arTargets.size} landmarks tracked"
                        } ?: "Search or save places on Map to anchor AR markers",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onBackToMap) {
                    Text("2D Map")
                }
            }
        }
    }
}

@Composable
private fun CameraPreviewLayer(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                )
            }
        }
        cameraProviderFuture.addListener(listener, executor)
        onDispose {
            runCatching { cameraProviderFuture.get().unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}

private fun normalizeAngleDelta(angle: Float): Float {
    var d = angle % 360f
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}
