package com.example.ui.earth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ElevationPoint
import com.example.data.model.GeoPoint
import com.example.data.model.NasaEarthEvent
import com.example.ui.NexusViewModel
import com.example.ui.components.GlassPanel
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TelemetryAmber
import com.example.util.TileMath
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private data class GlobePreset(val name: String, val point: GeoPoint)

private val GLOBAL_PRESETS = listOf(
    GlobePreset("Tokyo", GeoPoint(35.6762, 139.6503)),
    GlobePreset("San Francisco", GeoPoint(37.7749, -122.4194)),
    GlobePreset("London", GeoPoint(51.5072, -0.1276)),
    GlobePreset("Cairo", GeoPoint(30.0444, 31.2357)),
    GlobePreset("Andes", GeoPoint(-13.1631, -72.5450)),
    GlobePreset("Reykjavik", GeoPoint(64.1466, -21.9426)),
)

// Simplified real-world continental outlines (lat, lon) for 3D globe rendering
private val CONTINENT_OUTLINES = listOf(
    // North America
    listOf(60.0 to -160.0, 70.0 to -140.0, 62.0 to -90.0, 48.0 to -65.0, 30.0 to -81.0, 20.0 to -90.0, 15.0 to -85.0, 22.0 to -106.0, 34.0 to -120.0, 50.0 to -128.0, 60.0 to -160.0),
    // South America
    listOf(10.0 to -75.0, 5.0 to -52.0, -6.0 to -35.0, -23.0 to -43.0, -40.0 to -62.0, -54.0 to -68.0, -42.0 to -74.0, -18.0 to -71.0, -5.0 to -81.0, 10.0 to -75.0),
    // Europe + Asia
    listOf(36.0 to -9.0, 44.0 to -2.0, 52.0 to 4.0, 58.0 to 10.0, 68.0 to 20.0, 70.0 to 60.0, 72.0 to 130.0, 64.0 to 175.0, 42.0 to 142.0, 30.0 to 121.0, 20.0 to 106.0, 8.0 to 99.0, 10.0 to 77.0, 23.0 to 68.0, 25.0 to 56.0, 14.0 to 44.0, 31.0 to 34.0, 37.0 to 22.0, 36.0 to -9.0),
    // Africa
    listOf(35.0 to -6.0, 32.0 to 12.0, 31.0 to 32.0, 12.0 to 44.0, 10.0 to 51.0, -10.0 to 40.0, -34.0 to 20.0, -18.0 to 12.0, 4.0 to 9.0, 6.0 to -11.0, 20.0 to -17.0, 35.0 to -6.0),
    // Australia
    listOf(-12.0 to 130.0, -18.0 to 146.0, -34.0 to 151.0, -38.0 to 142.0, -32.0 to 115.0, -20.0 to 118.0, -12.0 to 130.0),
)

@Composable
fun EarthIntelligenceScreen(
    viewModel: NexusViewModel,
    onJumpToMap: (GeoPoint) -> Unit,
) {
    val earthState by viewModel.earthState.collectAsStateWithLifecycle()
    val mapState by viewModel.mapState.collectAsStateWithLifecycle()
    var yawDeg by remember { mutableFloatStateOf(-20f) }
    var pitchDeg by remember { mutableFloatStateOf(20f) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("3D Earth Intelligence", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Orbital Globe, Terrain & Environmental Datasets",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshEarthIntelligence(earthState.selectedPoint) },
                    modifier = Modifier.testTag("refresh_earth_button"),
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Earth telemetry")
                }
            }
        }

        // Layer switcher
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Climate & AQI", "Terrain Elevation", "NASA EONET Live", "Orbital Grid").forEach { layer ->
                    FilterChip(
                        selected = earthState.activeLayer == layer,
                        onClick = { viewModel.setEarthLayer(layer) },
                        label = { Text(layer) },
                    )
                }
            }
        }

        // Interactive 3D Globe Canvas
        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(270.dp)
                            .pointerInput(Unit) {
                                detectDragGestures { _, dragAmount ->
                                    yawDeg += dragAmount.x * 0.45f
                                    pitchDeg = (pitchDeg + dragAmount.y * 0.35f).coerceIn(-75f, 75f)
                                }
                            }
                            .testTag("earth_3d_globe"),
                    ) {
                        EarthGlobe3DCanvas(
                            yawDeg = yawDeg,
                            pitchDeg = pitchDeg,
                            focusPoint = earthState.selectedPoint,
                            nasaEvents = earthState.nasaEvents,
                            activeLayer = earthState.activeLayer,
                        )
                        TelemetryPill(
                            label = "DRAG TO ROTATE • ${TileMath.formatCoords(earthState.selectedPoint.latitude, earthState.selectedPoint.longitude)}",
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GLOBAL_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    yawDeg = (-preset.point.longitude).toFloat()
                                    pitchDeg = preset.point.latitude.toFloat().coerceIn(-65f, 65f)
                                    viewModel.refreshEarthIntelligence(preset.point)
                                },
                                label = { Text(preset.name) },
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = {
                                yawDeg = (-mapState.center.longitude).toFloat()
                                pitchDeg = mapState.center.latitude.toFloat().coerceIn(-65f, 65f)
                                viewModel.refreshEarthIntelligence(mapState.center)
                            },
                            label = { Text("Map Center") },
                        )
                    }
                }
            }
        }

        // Live Weather, AQI & Elevation Card with explicit update date and source
        item {
            GlassPanel(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Atmospheric & Surface Telemetry", style = MaterialTheme.typography.titleLarge)
                        if (earthState.isLoadingTelemetry) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    }

                    val tel = earthState.telemetry
                    if (tel != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MetricBox(
                                icon = Icons.Default.Cloud,
                                label = "Temp",
                                value = "${tel.temperatureC}°C",
                                sub = tel.weatherDescription,
                                modifier = Modifier.weight(1f),
                            )
                            MetricBox(
                                icon = Icons.Default.Air,
                                label = "Air Quality",
                                value = tel.europeanAqi?.let { "AQI $it" } ?: "N/A",
                                sub = tel.pm25?.let { "PM2.5 ${it}" } ?: "Wind ${tel.windSpeedKmh} km/h",
                                modifier = Modifier.weight(1f),
                            )
                            MetricBox(
                                icon = Icons.Default.Terrain,
                                label = "Elevation",
                                value = tel.elevationMeters?.let { "${it.toInt()} m" } ?: "N/A",
                                sub = "UV ${tel.uvIndex ?: "-"}",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = "Updated: ${tel.observedAtIso} • Source: ${tel.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (earthState.telemetryError != null) {
                        Text(
                            text = earthState.telemetryError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        // Elevation Profile Chart
        if (earthState.elevationProfile.isNotEmpty()) {
            item {
                GlassPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Digital Terrain Elevation Profile", style = MaterialTheme.typography.titleMedium)
                        ElevationProfileChart(
                            points = earthState.elevationProfile,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp),
                        )
                        val minEl = earthState.elevationProfile.minOf { it.elevationMeters }.toInt()
                        val maxEl = earthState.elevationProfile.maxOf { it.elevationMeters }.toInt()
                        Text(
                            text = "Range: ${minEl}m – ${maxEl}m • Source: Open-Meteo SRTM/ASTER DEM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Live NASA EONET Earth Events
        item {
            Text("NASA EONET Active Earth Events", style = MaterialTheme.typography.titleLarge)
        }

        items(earthState.nasaEvents, key = { it.id }) { ev ->
            GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = TelemetryAmber)
                        Column {
                            Text(ev.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${ev.category} • ${ev.dateIso.take(10)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val pt = GeoPoint(ev.latitude, ev.longitude)
                            viewModel.refreshEarthIntelligence(pt)
                            onJumpToMap(pt)
                        },
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Map")
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun MetricBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun EarthGlobe3DCanvas(
    yawDeg: Float,
    pitchDeg: Float,
    focusPoint: GeoPoint,
    nasaEvents: List<NasaEarthEvent>,
    activeLayer: String,
) {
    val yawRad = Math.toRadians(yawDeg.toDouble())
    val pitchRad = Math.toRadians(pitchDeg.toDouble())

    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = min(size.width, size.height) * 0.43f

        // Atmosphere glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(ElectricBlue.copy(alpha = 0.25f), Color.Transparent),
                center = Offset(cx, cy),
                radius = radius * 1.25f,
            ),
            radius = radius * 1.25f,
            center = Offset(cx, cy),
        )

        // Deep Ocean Sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF102A54), Color(0xFF060E21)),
                center = Offset(cx - radius * 0.28f, cy - radius * 0.28f),
                radius = radius * 1.4f,
            ),
            radius = radius,
            center = Offset(cx, cy),
        )

        fun project(lat: Double, lon: Double): Pair<Offset, Double> {
            val phi = Math.toRadians(lat)
            val lambda = Math.toRadians(lon) + yawRad
            val x = cos(phi) * sin(lambda)
            val y0 = sin(phi)
            val z0 = cos(phi) * cos(lambda)
            // Apply pitch around X axis
            val y = y0 * cos(pitchRad) - z0 * sin(pitchRad)
            val z = y0 * sin(pitchRad) + z0 * cos(pitchRad)
            return Offset(cx + (x * radius).toFloat(), cy - (y * radius).toFloat()) to z
        }

        // Graticule meridians and parallels
        val gridColor = ElectricBlue.copy(alpha = 0.22f)
        for (lon in -150..180 step 30) {
            val path = Path()
            var drawing = false
            for (lat in -80..80 step 10) {
                val (pt, z) = project(lat.toDouble(), lon.toDouble())
                if (z > 0.0) {
                    if (!drawing) {
                        path.moveTo(pt.x, pt.y)
                        drawing = true
                    } else path.lineTo(pt.x, pt.y)
                } else {
                    drawing = false
                }
            }
            drawPath(path, color = gridColor, style = Stroke(width = 1.2f))
        }
        for (lat in -60..60 step 30) {
            val path = Path()
            var drawing = false
            for (lon in -180..180 step 10) {
                val (pt, z) = project(lat.toDouble(), lon.toDouble())
                if (z > 0.0) {
                    if (!drawing) {
                        path.moveTo(pt.x, pt.y)
                        drawing = true
                    } else path.lineTo(pt.x, pt.y)
                } else {
                    drawing = false
                }
            }
            drawPath(path, color = gridColor, style = Stroke(width = 1.2f))
        }

        // Continental outlines
        val landColor = when (activeLayer) {
            "Terrain Elevation" -> SignalEmerald
            "Climate & AQI" -> ElectricCyan
            else -> ElectricBlue
        }
        CONTINENT_OUTLINES.forEach { poly ->
            val path = Path()
            var drawing = false
            poly.forEach { (lat, lon) ->
                val (pt, z) = project(lat, lon)
                if (z > -0.05) {
                    if (!drawing) {
                        path.moveTo(pt.x, pt.y)
                        drawing = true
                    } else path.lineTo(pt.x, pt.y)
                } else {
                    drawing = false
                }
            }
            drawPath(path, color = landColor.copy(alpha = 0.85f), style = Stroke(width = 3f, cap = StrokeCap.Round))
        }

        // Plot NASA EONET live Earth Events
        nasaEvents.forEach { ev ->
            val (pt, z) = project(ev.latitude, ev.longitude)
            if (z > 0.0) {
                drawCircle(TelemetryAmber.copy(alpha = 0.35f), radius = 12f, center = pt)
                drawCircle(TelemetryAmber, radius = 5f, center = pt)
            }
        }

        // Plot Focus Point Target Reticle
        val (focusOffset, focusZ) = project(focusPoint.latitude, focusPoint.longitude)
        if (focusZ > 0.0) {
            drawCircle(ElectricCyan.copy(alpha = 0.3f), radius = 18f, center = focusOffset)
            drawCircle(ElectricCyan, radius = 8f, center = focusOffset, style = Stroke(width = 2.5f))
            drawCircle(Color.White, radius = 3f, center = focusOffset)
        }

        // Sphere Rim Highlight
        drawCircle(
            color = ElectricCyan.copy(alpha = 0.55f),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 2f),
        )
    }
}

@Composable
private fun ElevationProfileChart(
    points: List<ElevationPoint>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minE = points.minOf { it.elevationMeters }
        val maxE = points.maxOf { it.elevationMeters }.coerceAtLeast(minE + 10.0)
        val span = maxE - minE

        val path = Path()
        val fillPath = Path()
        points.forEachIndexed { idx, pt ->
            val x = (idx.toFloat() / (points.size - 1)) * size.width
            val norm = ((pt.elevationMeters - minE) / span).toFloat()
            val y = size.height - (norm * (size.height * 0.82f) + size.height * 0.08f)
            if (idx == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (idx == points.lastIndex) {
                fillPath.lineTo(x, size.height)
                fillPath.close()
            }
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(listOf(SignalEmerald.copy(alpha = 0.35f), Color.Transparent)),
        )
        drawPath(path = path, color = SignalEmerald, style = Stroke(width = 4f, cap = StrokeCap.Round))
    }
}
