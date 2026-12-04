package com.example.ui.map

import android.graphics.BitmapFactory
import android.speech.tts.TextToSpeech
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.DistanceUnit
import com.example.data.model.GeoPlace
import com.example.data.model.GeoPoint
import com.example.data.model.MapProvider
import com.example.data.model.PlaceCategory
import com.example.data.model.ReportType
import com.example.data.model.SavedPlace
import com.example.data.model.TravelMode
import com.example.ui.NexusViewModel
import com.example.ui.UiState
import com.example.ui.components.GlassPanel
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TelemetryAmber
import com.example.util.TileMath
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun MapScreen(
    viewModel: NexusViewModel,
    onOpenAr: () -> Unit,
    onRequestLocationPermission: () -> Unit,
) {
    val mapState by viewModel.mapState.collectAsStateWithLifecycle()
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val gps by viewModel.gpsReading.collectAsStateWithLifecycle()
    val savedState by viewModel.savedPlacesState.collectAsStateWithLifecycle()
    val hasLocationPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
    val savedPlaces = (savedState as? UiState.Success)?.data ?: emptyList()

    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var showLayerDialog by remember { mutableStateOf(false) }
    var reportPlaceTarget by remember { mutableStateOf<GeoPlace?>(null) }

    // Android TextToSpeech for real turn-by-turn voice instructions
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale.getDefault()
                ttsReady = true
            }
        }
        instance
    }
    DisposableEffect(tts) {
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val activeRoute = mapState.routes.getOrNull(mapState.selectedRouteIndex)
    val currentStep = activeRoute?.steps?.getOrNull(mapState.activeStepIndex)
    LaunchedEffect(mapState.isNavigating, mapState.activeStepIndex, settings.voiceGuidanceEnabled) {
        if (mapState.isNavigating && settings.voiceGuidanceEnabled && ttsReady && currentStep != null) {
            tts.speak(currentStep.instruction, TextToSpeech.QUEUE_FLUSH, null, "nav_${mapState.activeStepIndex}")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Live Interactive XYZ Tile Map Canvas
        InteractiveTileMapCanvas(
            center = mapState.center,
            zoom = mapState.zoom,
            provider = settings.mapProvider,
            gpsPoint = gps?.point,
            places = mapState.searchResults,
            savedPlaces = savedPlaces,
            selectedPlace = mapState.selectedPlace,
            routes = mapState.routes,
            selectedRouteIndex = mapState.selectedRouteIndex,
            measurePoints = mapState.measurePoints,
            offlineOnly = settings.offlineModeOnly,
            tileLoader = { p, z, x, y -> viewModel.loadMapTile(p, z, x, y) },
            onViewportChange = { newCenter, newZoom -> viewModel.updateMapViewport(newCenter, newZoom) },
            onMapTap = { tapped -> viewModel.onMapTapped(tapped) },
            onPlaceTap = { place -> viewModel.selectPlace(place) },
        )

        // 2. Top Search Bar & Discovery Categories
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                    OutlinedTextField(
                        value = mapState.searchQuery,
                        onValueChange = { viewModel.updateSearchQuery(it) },
                        placeholder = { Text("Search places, cities, coordinates...") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboard?.hide()
                            viewModel.searchPlaces()
                        }),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("map_search_input"),
                    )
                    if (mapState.isSearching) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else if (mapState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                    IconButton(
                        onClick = { showLayerDialog = true },
                        modifier = Modifier.testTag("map_layers_button"),
                    ) {
                        Icon(
                            Icons.Default.Layers,
                            contentDescription = "Map layers",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
            ) {
                items(PlaceCategory.entries) { category ->
                    val selected = mapState.selectedCategory == category
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.selectCategory(category) },
                        label = { Text(category.label, style = MaterialTheme.typography.labelLarge) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TelemetryPill(
                    label = "${settings.mapProvider.displayName} • ${TileMath.formatCoords(mapState.center.latitude, mapState.center.longitude)} • z${mapState.zoom}",
                    isOnline = !settings.offlineModeOnly,
                )
                if (mapState.measureMode) {
                    val dist = TileMath.totalPolylineMeters(mapState.measurePoints)
                    TelemetryPill(
                        label = "Measure: ${TileMath.formatDistance(dist, settings.distanceUnit)}",
                        accentColor = TelemetryAmber,
                    )
                }
            }

            if (mapState.searchError != null) {
                GlassPanel(cornerRadius = 12.dp) {
                    Text(
                        text = mapState.searchError!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // 3. Right Side Map Controls (Zoom, Measure, AR, GPS)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmallFloatingActionButton(
                onClick = { viewModel.updateMapViewport(mapState.center, mapState.zoom + 1) },
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                modifier = Modifier.testTag("zoom_in_button"),
            ) {
                Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in")
            }
            SmallFloatingActionButton(
                onClick = { viewModel.updateMapViewport(mapState.center, mapState.zoom - 1) },
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                modifier = Modifier.testTag("zoom_out_button"),
            ) {
                Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out")
            }
            SmallFloatingActionButton(
                onClick = { viewModel.toggleMeasureMode() },
                containerColor = if (mapState.measureMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                contentColor = if (mapState.measureMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("measure_toggle_button"),
            ) {
                Icon(Icons.Default.Straighten, contentDescription = "Measure distance")
            }
            SmallFloatingActionButton(
                onClick = onOpenAr,
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                modifier = Modifier.testTag("open_ar_button"),
            ) {
                Icon(Icons.Default.ViewInAr, contentDescription = "Open AR Navigation")
            }
            SmallFloatingActionButton(
                onClick = {
                    if (!hasLocationPermission) onRequestLocationPermission() else viewModel.centerOnGps()
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("gps_center_button"),
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Center on GPS")
            }
        }

        // 4. Bottom Interactive Sheets (Turn-by-Turn / Route Planner / Place Details / Search Strip)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = settings.mapProvider.attribution,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )

            when {
                mapState.isNavigating && activeRoute != null -> {
                    TurnByTurnHud(
                        route = activeRoute,
                        stepIndex = mapState.activeStepIndex,
                        unit = settings.distanceUnit,
                        voiceEnabled = settings.voiceGuidanceEnabled,
                        onToggleVoice = { viewModel.updatePreferences(voiceGuidance = !settings.voiceGuidanceEnabled) },
                        onPrevStep = { viewModel.advanceNavStep(-1) },
                        onNextStep = { viewModel.advanceNavStep(1) },
                        onStop = { viewModel.clearRoute() },
                    )
                }
                mapState.isRouting -> {
                    GlassPanel(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Text("Calculating ${mapState.travelMode.label.lowercase()} route via OSRM...")
                        }
                    }
                }
                mapState.routeError != null -> {
                    GlassPanel(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = mapState.routeError!!,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { viewModel.clearRoute() }) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss route error")
                            }
                        }
                    }
                }
                activeRoute != null -> {
                    RoutePreviewCard(
                        routes = mapState.routes,
                        selectedIndex = mapState.selectedRouteIndex,
                        travelMode = mapState.travelMode,
                        unit = settings.distanceUnit,
                        onSelectMode = { viewModel.setTravelMode(it) },
                        onSelectRoute = { viewModel.selectAlternativeRoute(it) },
                        onStartNav = { viewModel.startTurnByTurn() },
                        onClear = { viewModel.clearRoute() },
                    )
                }
                mapState.selectedPlace != null -> {
                    val place = mapState.selectedPlace!!
                    PlaceDetailCard(
                        place = place,
                        gpsPoint = gps?.point,
                        unit = settings.distanceUnit,
                        hasExistingRoute = mapState.waypoints.isNotEmpty(),
                        onNavigate = { viewModel.navigateToPlace(place) },
                        onAddStop = { viewModel.addStopToRoute(place) },
                        onSave = { viewModel.savePlaceToCloud(place) },
                        onReport = { reportPlaceTarget = place },
                        onOpenAr = onOpenAr,
                        onDismiss = { viewModel.dismissSelectedPlace() },
                    )
                }
                mapState.searchResults.isNotEmpty() -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(mapState.searchResults.take(10), key = { it.id }) { place ->
                            GlassPanel(
                                cornerRadius = 14.dp,
                                modifier = Modifier
                                    .width(220.dp)
                                    .clickable { viewModel.selectPlace(place) },
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = place.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = place.category,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = place.address,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLayerDialog) {
        AlertDialog(
            onDismissRequest = { showLayerDialog = false },
            title = { Text("Map Data Provider") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapProvider.entries.forEach { provider ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    viewModel.updatePreferences(provider = provider)
                                    showLayerDialog = false
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = settings.mapProvider == provider,
                                onClick = {
                                    viewModel.updatePreferences(provider = provider)
                                    showLayerDialog = false
                                },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(provider.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLayerDialog = false }) { Text("Close") }
            },
        )
    }

    if (reportPlaceTarget != null) {
        ReportPlaceDialog(
            place = reportPlaceTarget!!,
            onDismiss = { reportPlaceTarget = null },
            onSubmit = { type, rating, comment ->
                viewModel.submitReport(
                    placeName = reportPlaceTarget!!.name,
                    type = type,
                    rating = rating,
                    comment = comment,
                    lat = reportPlaceTarget!!.latitude,
                    lon = reportPlaceTarget!!.longitude,
                )
                reportPlaceTarget = null
            },
        )
    }
}

@Composable
private fun InteractiveTileMapCanvas(
    center: GeoPoint,
    zoom: Int,
    provider: MapProvider,
    gpsPoint: GeoPoint?,
    places: List<GeoPlace>,
    savedPlaces: List<SavedPlace>,
    selectedPlace: GeoPlace?,
    routes: List<com.example.data.model.RouteOption>,
    selectedRouteIndex: Int,
    measurePoints: List<GeoPoint>,
    offlineOnly: Boolean,
    tileLoader: suspend (MapProvider, Int, Int, Int) -> ByteArray?,
    onViewportChange: (GeoPoint, Int) -> Unit,
    onMapTap: (GeoPoint) -> Unit,
    onPlaceTap: (GeoPlace) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val tileCache = remember { LruCache<String, ImageBitmap>(96) }
    var tileTrigger by remember { mutableIntStateOf(0) }
    var canvasWidth by remember { mutableFloatStateOf(1f) }
    var canvasHeight by remember { mutableFloatStateOf(1f) }
    var accumZoomScale by remember { mutableFloatStateOf(1f) }

    val (centerWorldX, centerWorldY) = remember(center, zoom) {
        TileMath.latLonToWorldPixel(center.latitude, center.longitude, zoom)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(center, zoom) {
                detectTransformGestures { _, pan, zoomChange, _ ->
                    val newWorldX = centerWorldX - pan.x
                    val newWorldY = centerWorldY - pan.y
                    val newCenter = TileMath.worldPixelToLatLon(newWorldX, newWorldY, zoom)

                    accumZoomScale *= zoomChange
                    var nextZoom = zoom
                    if (accumZoomScale > 1.35f) {
                        nextZoom = (zoom + 1).coerceAtMost(18)
                        accumZoomScale = 1f
                    } else if (accumZoomScale < 0.72f) {
                        nextZoom = (zoom - 1).coerceAtLeast(2)
                        accumZoomScale = 1f
                    }
                    onViewportChange(newCenter, nextZoom)
                }
            }
            .pointerInput(center, zoom, places) {
                detectTapGestures { tapOffset ->
                    val tapWorldX = centerWorldX + (tapOffset.x - canvasWidth / 2f)
                    val tapWorldY = centerWorldY + (tapOffset.y - canvasHeight / 2f)
                    val tappedGeo = TileMath.worldPixelToLatLon(tapWorldX, tapWorldY, zoom)

                    // Check if user tapped near an existing search marker
                    val hitPlace = places.firstOrNull { p ->
                        val (px, py) = TileMath.latLonToWorldPixel(p.latitude, p.longitude, zoom)
                        val sx = canvasWidth / 2f + (px - centerWorldX).toFloat()
                        val sy = canvasHeight / 2f + (py - centerWorldY).toFloat()
                        kotlin.math.hypot(sx - tapOffset.x, sy - tapOffset.y) < 48f
                    }
                    if (hitPlace != null) {
                        onPlaceTap(hitPlace)
                    } else {
                        onMapTap(tappedGeo)
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            canvasWidth = size.width
            canvasHeight = size.height
            val triggerRead = tileTrigger // force redraw when tiles finish loading

            val topLeftWorldX = centerWorldX - size.width / 2.0
            val topLeftWorldY = centerWorldY - size.height / 2.0
            val tileSize = TileMath.TILE_SIZE_PX
            val maxTile = (1 shl zoom) - 1

            val startTileX = floor(topLeftWorldX / tileSize).toInt().coerceIn(0, maxTile)
            val endTileX = ceil((topLeftWorldX + size.width) / tileSize).toInt().coerceIn(0, maxTile)
            val startTileY = floor(topLeftWorldY / tileSize).toInt().coerceIn(0, maxTile)
            val endTileY = ceil((topLeftWorldY + size.height) / tileSize).toInt().coerceIn(0, maxTile)

            for (tx in startTileX..endTileX) {
                for (ty in startTileY..endTileY) {
                    val key = "${provider.name}_${zoom}_${tx}_${ty}_$offlineOnly"
                    val img = tileCache.get(key)
                    val dstX = (tx * tileSize - topLeftWorldX).roundToInt()
                    val dstY = (ty * tileSize - topLeftWorldY).roundToInt()
                    val dstSize = ceil(tileSize).toInt() + 1

                    if (img != null) {
                        drawImage(
                            image = img,
                            dstOffset = IntOffset(dstX, dstY),
                            dstSize = IntSize(dstSize, dstSize),
                        )
                    } else {
                        // Subtle futuristic grid cell while tile loads
                        drawRect(
                            color = Color(0xFF0C152B),
                            topLeft = Offset(dstX.toFloat(), dstY.toFloat()),
                            size = androidx.compose.ui.geometry.Size(dstSize.toFloat(), dstSize.toFloat()),
                        )
                        drawRect(
                            color = Color(0xFF1A2A4F),
                            topLeft = Offset(dstX.toFloat(), dstY.toFloat()),
                            size = androidx.compose.ui.geometry.Size(dstSize.toFloat(), dstSize.toFloat()),
                            style = Stroke(width = 1f),
                        )
                        if (triggerRead >= 0) {
                            scope.launch {
                                if (tileCache.get(key) == null) {
                                    val bytes = tileLoader(provider, zoom, tx, ty)
                                    if (bytes != null) {
                                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                        if (bmp != null) {
                                            tileCache.put(key, bmp.asImageBitmap())
                                            tileTrigger++
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            fun geoToScreen(lat: Double, lon: Double): Offset {
                val (wx, wy) = TileMath.latLonToWorldPixel(lat, lon, zoom)
                return Offset(
                    x = (wx - topLeftWorldX).toFloat(),
                    y = (wy - topLeftWorldY).toFloat(),
                )
            }

            // Draw Routes
            routes.forEachIndexed { idx, route ->
                if (route.geometry.size >= 2) {
                    val isSelected = idx == selectedRouteIndex
                    val path = Path().apply {
                        route.geometry.forEachIndexed { ptIdx, pt ->
                            val screen = geoToScreen(pt.latitude, pt.longitude)
                            if (ptIdx == 0) moveTo(screen.x, screen.y) else lineTo(screen.x, screen.y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = if (isSelected) ElectricCyan else Color(0xFF64748B).copy(alpha = 0.7f),
                        style = Stroke(
                            width = if (isSelected) 10f else 6f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }

            // Draw Distance Measurement Polyline
            if (measurePoints.isNotEmpty()) {
                if (measurePoints.size >= 2) {
                    val path = Path().apply {
                        measurePoints.forEachIndexed { idx, pt ->
                            val s = geoToScreen(pt.latitude, pt.longitude)
                            if (idx == 0) moveTo(s.x, s.y) else lineTo(s.x, s.y)
                        }
                    }
                    drawPath(path, color = TelemetryAmber, style = Stroke(width = 6f, cap = StrokeCap.Round))
                }
                measurePoints.forEach { pt ->
                    val s = geoToScreen(pt.latitude, pt.longitude)
                    drawCircle(TelemetryAmber, radius = 10f, center = s)
                    drawCircle(Color.White, radius = 4f, center = s)
                }
            }

            // Draw Saved Places (Emerald)
            savedPlaces.forEach { sp ->
                val pos = geoToScreen(sp.latitude, sp.longitude)
                drawCircle(SignalEmerald.copy(alpha = 0.25f), radius = 20f, center = pos)
                drawCircle(SignalEmerald, radius = 9f, center = pos)
                drawCircle(Color.White, radius = 3.5f, center = pos)
            }

            // Draw Discovered Search Places
            places.forEach { pl ->
                val pos = geoToScreen(pl.latitude, pl.longitude)
                val isSel = selectedPlace?.id == pl.id
                drawCircle(
                    color = if (isSel) ElectricCyan.copy(alpha = 0.35f) else Color(0xFF29B6F6).copy(alpha = 0.25f),
                    radius = if (isSel) 26f else 18f,
                    center = pos,
                )
                drawCircle(
                    color = if (isSel) ElectricCyan else Color(0xFF29B6F6),
                    radius = if (isSel) 12f else 9f,
                    center = pos,
                )
                drawCircle(Color.White, radius = 4f, center = pos)
            }

            // Draw Selected Pin if not in list
            if (selectedPlace != null && places.none { it.id == selectedPlace.id }) {
                val pos = geoToScreen(selectedPlace.latitude, selectedPlace.longitude)
                drawCircle(ElectricCyan.copy(alpha = 0.3f), radius = 28f, center = pos)
                drawCircle(ElectricCyan, radius = 12f, center = pos)
                drawCircle(Color.White, radius = 4f, center = pos)
            }

            // Draw Live GPS Marker
            if (gpsPoint != null) {
                val pos = geoToScreen(gpsPoint.latitude, gpsPoint.longitude)
                drawCircle(Color(0xFF3B82F6).copy(alpha = 0.22f), radius = 34f, center = pos)
                drawCircle(Color.White, radius = 14f, center = pos)
                drawCircle(Color(0xFF2563EB), radius = 10f, center = pos)
            }
        }
    }
}

@Composable
private fun PlaceDetailCard(
    place: GeoPlace,
    gpsPoint: GeoPoint?,
    unit: DistanceUnit,
    hasExistingRoute: Boolean,
    onNavigate: () -> Unit,
    onAddStop: () -> Unit,
    onSave: () -> Unit,
    onReport: () -> Unit,
    onOpenAr: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(place.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = buildString {
                            append(place.category)
                            if (gpsPoint != null) {
                                val dist = TileMath.haversineMeters(
                                    gpsPoint.latitude, gpsPoint.longitude,
                                    place.latitude, place.longitude,
                                )
                                append(" • ${TileMath.formatDistance(dist, unit)} away")
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = place.address,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "Source: ${place.source}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close place details")
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onNavigate,
                    modifier = Modifier.testTag("navigate_place_button"),
                ) {
                    Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Route")
                }
                if (hasExistingRoute) {
                    OutlinedButton(onClick = onAddStop) {
                        Icon(Icons.Default.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Stop")
                    }
                }
                OutlinedButton(
                    onClick = onSave,
                    modifier = Modifier.testTag("save_place_button"),
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }
                OutlinedButton(onClick = onOpenAr) {
                    Icon(Icons.Default.ViewInAr, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("AR")
                }
                OutlinedButton(onClick = onReport) {
                    Icon(Icons.Default.RateReview, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Report")
                }
            }
        }
    }
}

@Composable
private fun RoutePreviewCard(
    routes: List<com.example.data.model.RouteOption>,
    selectedIndex: Int,
    travelMode: TravelMode,
    unit: DistanceUnit,
    onSelectMode: (TravelMode) -> Unit,
    onSelectRoute: (Int) -> Unit,
    onStartNav: () -> Unit,
    onClear: () -> Unit,
) {
    val active = routes.getOrNull(selectedIndex) ?: return
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TravelMode.entries.forEach { mode ->
                        val icon = when (mode) {
                            TravelMode.DRIVING -> Icons.Default.DirectionsCar
                            TravelMode.WALKING -> Icons.AutoMirrored.Filled.DirectionsWalk
                            TravelMode.CYCLING -> Icons.AutoMirrored.Filled.DirectionsBike
                        }
                        FilterChip(
                            selected = travelMode == mode,
                            onClick = { onSelectMode(mode) },
                            label = { Text(mode.label) },
                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        )
                    }
                }
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.Close, contentDescription = "Clear route")
                }
            }

            if (routes.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    routes.forEachIndexed { idx, opt ->
                        FilterChip(
                            selected = idx == selectedIndex,
                            onClick = { onSelectRoute(idx) },
                            label = {
                                Text("${TileMath.formatDuration(opt.durationSeconds)} (${TileMath.formatDistance(opt.distanceMeters, unit)})")
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${TileMath.formatDuration(active.durationSeconds)} • ${TileMath.formatDistance(active.distanceMeters, unit)}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Via ${active.summary} (${active.source})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = onStartNav,
                    modifier = Modifier.testTag("start_navigation_button"),
                ) {
                    Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start")
                }
            }
        }
    }
}

@Composable
private fun TurnByTurnHud(
    route: com.example.data.model.RouteOption,
    stepIndex: Int,
    unit: DistanceUnit,
    voiceEnabled: Boolean,
    onToggleVoice: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onStop: () -> Unit,
) {
    val step = route.steps.getOrNull(stepIndex)
    GlassPanel(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TelemetryPill(
                    label = "STEP ${stepIndex + 1}/${route.steps.size.coerceAtLeast(1)}",
                    isOnline = !route.isOfflineFallback,
                )
                Row {
                    IconButton(onClick = onToggleVoice) {
                        Icon(
                            imageVector = if (voiceEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Toggle voice guidance",
                        )
                    }
                    IconButton(onClick = onStop) {
                        Icon(Icons.Default.Close, contentDescription = "End navigation")
                    }
                }
            }
            Text(
                text = step?.instruction ?: "Follow route to destination",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            if (step != null) {
                Text(
                    text = "${TileMath.formatDistance(step.distanceMeters, unit)} • ${TileMath.formatDuration(step.durationSeconds)} • Total: ${TileMath.formatDistance(route.distanceMeters, unit)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                OutlinedButton(onClick = onPrevStep, enabled = stepIndex > 0) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Prev")
                }
                Button(onClick = onNextStep, enabled = stepIndex < route.steps.lastIndex) {
                    Text("Next Step")
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun ReportPlaceDialog(
    place: GeoPlace,
    onDismiss: () -> Unit,
    onSubmit: (ReportType, Int, String) -> Unit,
) {
    var selectedType by remember { mutableStateOf(ReportType.REVIEW) }
    var rating by remember { mutableIntStateOf(5) }
    var comment by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report or Review: ${place.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReportType.entries.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.label) },
                        )
                    }
                }
                if (selectedType == ReportType.REVIEW) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Rating:", style = MaterialTheme.typography.bodyMedium)
                        (1..5).forEach { star ->
                            FilterChip(
                                selected = rating == star,
                                onClick = { rating = star },
                                label = { Text("$star★") },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text("Observation or review") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedType, if (selectedType == ReportType.REVIEW) rating else 0, comment) },
                enabled = comment.isNotBlank(),
            ) {
                Text("Submit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
