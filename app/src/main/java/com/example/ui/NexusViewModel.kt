package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LocalAppSettings
import com.example.data.local.OfflineRegionEntity
import com.example.data.local.PreferencesManager
import com.example.data.model.ApiMetric
import com.example.data.model.CommunityReport
import com.example.data.model.DistanceUnit
import com.example.data.model.ElevationPoint
import com.example.data.model.GeoPlace
import com.example.data.model.GeoPoint
import com.example.data.model.MapProvider
import com.example.data.model.NasaEarthEvent
import com.example.data.model.PlaceCategory
import com.example.data.model.ReportStatus
import com.example.data.model.ReportType
import com.example.data.model.RouteOption
import com.example.data.model.SavedPlace
import com.example.data.model.ShareSession
import com.example.data.model.SystemConfig
import com.example.data.model.ThemePreference
import com.example.data.model.TravelMode
import com.example.data.model.UserProfile
import com.example.data.model.WeatherTelemetry
import com.example.data.repository.FirestoreRepository
import com.example.data.repository.GeoRepository
import com.example.data.repository.NexusAiRepository
import com.example.util.DeviceOrientation
import com.example.util.GpsReading
import com.example.util.LocationAndSensorTracker
import com.example.util.TileMath
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "NexusViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val toolsInvoked: List<String> = emptyList(),
    val places: List<GeoPlace> = emptyList(),
    val routes: List<RouteOption> = emptyList(),
    val isError: Boolean = false,
)

data class MapScreenState(
    val center: GeoPoint = GeoPoint(37.7749, -122.4194),
    val zoom: Int = 13,
    val searchQuery: String = "",
    val selectedCategory: PlaceCategory? = null,
    val searchResults: List<GeoPlace> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val selectedPlace: GeoPlace? = null,
    val travelMode: TravelMode = TravelMode.DRIVING,
    val waypoints: List<GeoPlace> = emptyList(),
    val routes: List<RouteOption> = emptyList(),
    val selectedRouteIndex: Int = 0,
    val isRouting: Boolean = false,
    val routeError: String? = null,
    val isNavigating: Boolean = false,
    val activeStepIndex: Int = 0,
    val measureMode: Boolean = false,
    val measurePoints: List<GeoPoint> = emptyList(),
)

data class EarthIntelligenceState(
    val selectedPoint: GeoPoint = GeoPoint(35.6762, 139.6503),
    val telemetry: WeatherTelemetry? = null,
    val elevationProfile: List<ElevationPoint> = emptyList(),
    val nasaEvents: List<NasaEarthEvent> = emptyList(),
    val isLoadingTelemetry: Boolean = false,
    val telemetryError: String? = null,
    val activeLayer: String = "Climate & AQI",
)

class NexusViewModel(
    private val geoRepository: GeoRepository,
    private val firestoreRepository: FirestoreRepository,
    private val aiRepository: NexusAiRepository,
    private val preferencesManager: PreferencesManager,
    private val locationTracker: LocationAndSensorTracker,
    val currentUserId: String,
) : ViewModel() {

    val localSettings: StateFlow<LocalAppSettings> = preferencesManager.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LocalAppSettings())

    val userProfile: StateFlow<UserProfile?> = firestoreRepository.observeUserProfile(currentUserId)
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Profile observation error", fsErr ?: error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val savedPlacesState: StateFlow<UiState<List<SavedPlace>>> = firestoreRepository.observeSavedPlaces(currentUserId)
        .map<List<SavedPlace>, UiState<List<SavedPlace>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Saved places error", root)
            emit(UiState.Error(root.message ?: "Unable to sync saved places"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val shareSessionsState: StateFlow<UiState<List<ShareSession>>> = firestoreRepository.observeMyShareSessions(currentUserId)
        .map<List<ShareSession>, UiState<List<ShareSession>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            emit(UiState.Error(root.message ?: "Unable to sync share sessions"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val communityReportsState: StateFlow<UiState<List<CommunityReport>>> = firestoreRepository.observeCommunityReports(currentUserId)
        .map<List<CommunityReport>, UiState<List<CommunityReport>>> { UiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            emit(UiState.Error(root.message ?: "Unable to load community reports"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val systemConfig: StateFlow<SystemConfig?> = firestoreRepository.observeSystemConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val offlineRegions: StateFlow<List<OfflineRegionEntity>> = geoRepository.offlineRegions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val cachedTileCount: StateFlow<Int> = geoRepository.cachedTileCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val cachedRoutes: StateFlow<List<RouteOption>> = geoRepository.cachedRoutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val apiMetrics: StateFlow<Map<String, ApiMetric>> = geoRepository.apiMetrics

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _gpsReading = MutableStateFlow<GpsReading?>(null)
    val gpsReading: StateFlow<GpsReading?> = _gpsReading.asStateFlow()

    private val _hasLocationPermission = MutableStateFlow(false)
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    private val _orientation = MutableStateFlow(DeviceOrientation())
    val orientation: StateFlow<DeviceOrientation> = _orientation.asStateFlow()

    private val _mapState = MutableStateFlow(MapScreenState())
    val mapState: StateFlow<MapScreenState> = _mapState.asStateFlow()

    private val _earthState = MutableStateFlow(EarthIntelligenceState())
    val earthState: StateFlow<EarthIntelligenceState> = _earthState.asStateFlow()

    private val _aiMessages = MutableStateFlow(
        listOf(
            AiChatMessage(
                id = "welcome",
                isUser = false,
                text = "NEXUS AI online. Ask me in any language to discover real places, compare routes, check live weather/AQI, or inspect elevation across the globe.",
            )
        )
    )
    val aiMessages: StateFlow<List<AiChatMessage>> = _aiMessages.asStateFlow()

    private val _isAiThinking = MutableStateFlow(false)
    val isAiThinking: StateFlow<Boolean> = _isAiThinking.asStateFlow()

    private val aiHistory = mutableListOf<Content>()

    private val _friendShareSession = MutableStateFlow<ShareSession?>(null)
    val friendShareSession: StateFlow<ShareSession?> = _friendShareSession.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _isDownloadingRegion = MutableStateFlow(false)
    val isDownloadingRegion: StateFlow<Boolean> = _isDownloadingRegion.asStateFlow()

    private var gpsJob: Job? = null
    private var sensorJob: Job? = null

    init {
        viewModelScope.launch {
            firestoreRepository.ensureUserProfile()
            _isAdmin.value = firestoreRepository.checkIsAdmin(currentUserId)
        }
        refreshEarthIntelligence(_earthState.value.selectedPoint)
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _hasLocationPermission.value = granted
        if (granted && gpsJob == null) {
            gpsJob = viewModelScope.launch {
                locationTracker.observeGpsLocation()
                    .catch { e -> Log.w(TAG, "GPS error", e) }
                    .collect { reading ->
                        val wasNull = _gpsReading.value == null
                        _gpsReading.value = reading
                        if (wasNull) {
                            _mapState.update { it.copy(center = reading.point) }
                            preferencesManager.saveLastCenter(reading.point.latitude, reading.point.longitude)
                        }
                    }
            }
        }
    }

    fun startCompassSensors() {
        if (sensorJob != null) return
        sensorJob = viewModelScope.launch {
            locationTracker.observeOrientation()
                .catch { e -> Log.w(TAG, "Orientation sensor error", e) }
                .collect { _orientation.value = it }
        }
    }

    fun stopCompassSensors() {
        sensorJob?.cancel()
        sensorJob = null
    }

    // --- Map & Discovery Actions ---

    fun updateMapViewport(center: GeoPoint, zoom: Int) {
        _mapState.update {
            it.copy(
                center = GeoPoint(center.latitude.coerceIn(-85.0, 85.0), TileMath.normalizeLon(center.longitude)),
                zoom = zoom.coerceIn(2, 18),
            )
        }
    }

    fun centerOnGps() {
        val gps = _gpsReading.value?.point
        if (gps != null) {
            _mapState.update { it.copy(center = gps, zoom = maxOf(it.zoom, 15)) }
        } else {
            _statusToast.value = "Waiting for GPS fix. Grant location permission or move outdoors."
        }
    }

    fun updateSearchQuery(q: String) {
        _mapState.update { it.copy(searchQuery = q) }
    }

    fun searchPlaces(query: String = _mapState.value.searchQuery) {
        if (query.isBlank()) return
        val center = _mapState.value.center
        val offlineOnly = localSettings.value.offlineModeOnly
        viewModelScope.launch {
            _mapState.update { it.copy(isSearching = true, searchError = null, selectedCategory = null) }
            geoRepository.searchPlaces(query, center.latitude, center.longitude, offlineOnly)
                .onSuccess { places ->
                    _mapState.update { state ->
                        val first = places.firstOrNull()
                        state.copy(
                            isSearching = false,
                            searchResults = places,
                            selectedPlace = first,
                            center = if (first != null) GeoPoint(first.latitude, first.longitude) else state.center,
                            zoom = if (first != null) 14 else state.zoom,
                            searchError = if (places.isEmpty()) "No matching locations found." else null,
                        )
                    }
                }
                .onFailure { err ->
                    _mapState.update {
                        it.copy(isSearching = false, searchError = err.message ?: "Search failed")
                    }
                }
        }
    }

    fun selectCategory(category: PlaceCategory) {
        val center = _mapState.value.center
        val offlineOnly = localSettings.value.offlineModeOnly
        viewModelScope.launch {
            _mapState.update { it.copy(selectedCategory = category, isSearching = true, searchError = null) }
            geoRepository.discoverCategory(category, center.latitude, center.longitude, offlineOnly)
                .onSuccess { places ->
                    _mapState.update {
                        it.copy(
                            isSearching = false,
                            searchResults = places,
                            selectedPlace = places.firstOrNull(),
                            searchError = if (places.isEmpty()) "No ${category.label.lowercase()} found nearby." else null,
                        )
                    }
                }
                .onFailure { err ->
                    _mapState.update { it.copy(isSearching = false, searchError = err.message ?: "Discovery failed") }
                }
        }
    }

    fun onMapTapped(point: GeoPoint) {
        val current = _mapState.value
        if (current.measureMode) {
            _mapState.update { it.copy(measurePoints = it.measurePoints + point) }
            return
        }
        if (localSettings.value.offlineModeOnly) {
            _mapState.update {
                it.copy(
                    selectedPlace = GeoPlace(
                        id = "pin_${System.currentTimeMillis()}",
                        name = "Pinned Coordinate",
                        category = "Coordinate",
                        address = TileMath.formatCoords(point.latitude, point.longitude),
                        latitude = point.latitude,
                        longitude = point.longitude,
                        source = "Offline Coordinate Pin",
                        isFromOfflineCache = true,
                    )
                )
            }
            return
        }
        viewModelScope.launch {
            val place = geoRepository.reverseGeocode(point.latitude, point.longitude)
                ?: GeoPlace(
                    id = "pin_${System.currentTimeMillis()}",
                    name = "Pinned Coordinate",
                    category = "Coordinate",
                    address = TileMath.formatCoords(point.latitude, point.longitude),
                    latitude = point.latitude,
                    longitude = point.longitude,
                )
            _mapState.update { it.copy(selectedPlace = place) }
        }
    }

    fun selectPlace(place: GeoPlace) {
        _mapState.update {
            it.copy(
                selectedPlace = place,
                center = GeoPoint(place.latitude, place.longitude),
                zoom = maxOf(it.zoom, 14),
            )
        }
    }

    fun dismissSelectedPlace() {
        _mapState.update { it.copy(selectedPlace = null) }
    }

    fun toggleMeasureMode() {
        _mapState.update {
            it.copy(measureMode = !it.measureMode, measurePoints = emptyList())
        }
    }

    fun clearMeasurePoints() {
        _mapState.update { it.copy(measurePoints = emptyList()) }
    }

    // --- Routing & Navigation ---

    fun setTravelMode(mode: TravelMode) {
        _mapState.update { it.copy(travelMode = mode) }
        val current = _mapState.value
        if (current.waypoints.size >= 2) {
            calculateRouteWithWaypoints(current.waypoints, mode)
        } else if (current.selectedPlace != null) {
            navigateToPlace(current.selectedPlace, mode)
        }
    }

    fun addStopToRoute(place: GeoPlace) {
        val current = _mapState.value
        val start = _gpsReading.value?.point?.let {
            GeoPlace("gps_origin", "Current GPS", "Origin", TileMath.formatCoords(it.latitude, it.longitude), it.latitude, it.longitude)
        } ?: GeoPlace("map_origin", "Map Center", "Origin", TileMath.formatCoords(current.center.latitude, current.center.longitude), current.center.latitude, current.center.longitude)

        val updatedStops = if (current.waypoints.isEmpty()) listOf(start, place) else current.waypoints + place
        calculateRouteWithWaypoints(updatedStops, current.travelMode)
    }

    fun navigateToPlace(place: GeoPlace, mode: TravelMode = _mapState.value.travelMode) {
        val current = _mapState.value
        val originPoint = _gpsReading.value?.point ?: current.center
        val origin = GeoPlace(
            id = "origin",
            name = if (_gpsReading.value != null) "Current GPS" else "Map Center",
            category = "Origin",
            address = TileMath.formatCoords(originPoint.latitude, originPoint.longitude),
            latitude = originPoint.latitude,
            longitude = originPoint.longitude,
        )
        calculateRouteWithWaypoints(listOf(origin, place), mode)
    }

    private fun calculateRouteWithWaypoints(waypoints: List<GeoPlace>, mode: TravelMode) {
        val offlineOnly = localSettings.value.offlineModeOnly
        viewModelScope.launch {
            _mapState.update { it.copy(waypoints = waypoints, isRouting = true, routeError = null) }
            geoRepository.calculateRoutes(
                waypoints = waypoints.map { GeoPoint(it.latitude, it.longitude) },
                mode = mode,
                offlineOnly = offlineOnly,
            ).onSuccess { routes ->
                _mapState.update {
                    it.copy(
                        isRouting = false,
                        routes = routes,
                        selectedRouteIndex = 0,
                        isNavigating = false,
                        activeStepIndex = 0,
                        selectedPlace = null,
                    )
                }
            }.onFailure { err ->
                _mapState.update {
                    it.copy(isRouting = false, routeError = err.message ?: "Unable to calculate route")
                }
            }
        }
    }

    fun selectAlternativeRoute(index: Int) {
        _mapState.update { it.copy(selectedRouteIndex = index, activeStepIndex = 0) }
    }

    fun loadOfflineRoute(route: RouteOption) {
        _mapState.update {
            it.copy(
                routes = listOf(route),
                selectedRouteIndex = 0,
                isNavigating = true,
                activeStepIndex = 0,
                center = route.geometry.firstOrNull() ?: it.center,
                zoom = 14,
            )
        }
    }

    fun startTurnByTurn() {
        _mapState.update { it.copy(isNavigating = true, activeStepIndex = 0) }
    }

    fun advanceNavStep(delta: Int) {
        val route = _mapState.value.routes.getOrNull(_mapState.value.selectedRouteIndex) ?: return
        val next = (_mapState.value.activeStepIndex + delta).coerceIn(0, (route.steps.size - 1).coerceAtLeast(0))
        val stepLoc = route.steps.getOrNull(next)?.location
        _mapState.update {
            it.copy(
                activeStepIndex = next,
                center = stepLoc ?: it.center,
            )
        }
    }

    fun clearRoute() {
        _mapState.update {
            it.copy(
                waypoints = emptyList(),
                routes = emptyList(),
                isNavigating = false,
                activeStepIndex = 0,
                routeError = null,
            )
        }
    }

    // --- Earth Intelligence ---

    fun refreshEarthIntelligence(point: GeoPoint) {
        viewModelScope.launch {
            _earthState.update { it.copy(selectedPoint = point, isLoadingTelemetry = true, telemetryError = null) }
            val telRes = geoRepository.getEarthTelemetry(point.latitude, point.longitude)
            val eventsRes = if (_earthState.value.nasaEvents.isEmpty()) {
                geoRepository.getNasaEarthEvents()
            } else {
                Result.success(_earthState.value.nasaEvents)
            }
            val endPt = GeoPoint(
                (point.latitude + 0.15).coerceIn(-85.0, 85.0),
                TileMath.normalizeLon(point.longitude + 0.25),
            )
            val profileRes = geoRepository.getElevationProfile(point, endPt, samples = 10)

            _earthState.update {
                it.copy(
                    isLoadingTelemetry = false,
                    telemetry = telRes.getOrNull(),
                    elevationProfile = profileRes.getOrDefault(emptyList()),
                    nasaEvents = eventsRes.getOrDefault(it.nasaEvents),
                    telemetryError = telRes.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun setEarthLayer(layer: String) {
        _earthState.update { it.copy(activeLayer = layer) }
    }

    // --- NEXUS AI ---

    fun sendAiMessage(prompt: String) {
        if (prompt.isBlank() || _isAiThinking.value) return
        val userMsg = AiChatMessage(
            id = "u_${System.currentTimeMillis()}",
            isUser = true,
            text = prompt.trim(),
        )
        _aiMessages.update { it + userMsg }
        _isAiThinking.value = true

        val savedList = (savedPlacesState.value as? UiState.Success)?.data ?: emptyList()
        val aiMemory = userProfile.value?.aiMemoryEnabled ?: true
        val offlineOnly = localSettings.value.offlineModeOnly
        val refLocation = _gpsReading.value?.point ?: _mapState.value.center

        viewModelScope.launch {
            try {
                val res = aiRepository.sendMessageWithTools(
                    userPrompt = prompt.trim(),
                    history = aiHistory.toList(),
                    currentLocation = refLocation,
                    savedPlaces = savedList,
                    aiMemoryEnabled = aiMemory,
                    offlineOnly = offlineOnly,
                )
                aiHistory.add(content("user") { text(prompt.trim()) })
                aiHistory.add(content("model") { text(res.replyText) })

                _aiMessages.update {
                    it + AiChatMessage(
                        id = "ai_${System.currentTimeMillis()}",
                        isUser = false,
                        text = res.replyText,
                        toolsInvoked = res.toolsInvoked,
                        places = res.discoveredPlaces,
                        routes = res.computedRoutes,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "NEXUS AI error", e)
                _aiMessages.update {
                    it + AiChatMessage(
                        id = "err_${System.currentTimeMillis()}",
                        isUser = false,
                        text = e.localizedMessage ?: "AI request failed.",
                        isError = true,
                    )
                }
            } finally {
                _isAiThinking.value = false
            }
        }
    }

    // --- Offline, Social, Preferences & Admin ---

    fun downloadCurrentRegion(regionName: String) {
        if (_isDownloadingRegion.value) return
        val center = _mapState.value.center
        val zoom = _mapState.value.zoom
        val provider = localSettings.value.mapProvider
        viewModelScope.launch {
            _isDownloadingRegion.value = true
            geoRepository.downloadOfflineRegion(regionName, center, zoom, provider)
                .onSuccess { reg ->
                    _statusToast.value = "Downloaded ${reg.tileCount} tiles (${reg.sizeBytes / 1024} KB) for offline use."
                }
                .onFailure { err ->
                    _statusToast.value = err.message ?: "Offline download failed."
                }
            _isDownloadingRegion.value = false
        }
    }

    fun deleteOfflineRegion(regionId: Long) {
        viewModelScope.launch {
            geoRepository.deleteOfflineRegion(regionId)
            _statusToast.value = "Offline region removed."
        }
    }

    fun savePlaceToCloud(place: GeoPlace, collectionName: String = "Favorites", notes: String = "") {
        viewModelScope.launch {
            val saved = SavedPlace(
                userId = currentUserId,
                name = place.name,
                category = place.category,
                address = place.address,
                latitude = place.latitude,
                longitude = place.longitude,
                collectionName = collectionName,
                notes = notes,
            )
            firestoreRepository.savePlace(saved)
                .onSuccess { _statusToast.value = "Saved ${place.name} to $collectionName." }
                .onFailure { _statusToast.value = it.message ?: "Save failed." }
        }
    }

    fun deleteSavedPlace(placeId: String) {
        viewModelScope.launch {
            firestoreRepository.deleteSavedPlace(placeId)
                .onSuccess { _statusToast.value = "Removed saved place." }
                .onFailure { _statusToast.value = it.message ?: "Delete failed." }
        }
    }

    fun startLocationShare(label: String, durationMinutes: Int) {
        val loc = _gpsReading.value?.point ?: _mapState.value.center
        viewModelScope.launch {
            firestoreRepository.createShareSession(label, loc.latitude, loc.longitude, durationMinutes)
                .onSuccess { sessionId ->
                    _statusToast.value = "Live share session active. Share Code: $sessionId"
                }
                .onFailure { _statusToast.value = it.message ?: "Could not start share session." }
        }
    }

    fun stopLocationShare(sessionId: String) {
        viewModelScope.launch {
            firestoreRepository.stopShareSession(sessionId)
                .onSuccess { _statusToast.value = "Location sharing stopped." }
                .onFailure { _statusToast.value = it.message ?: "Could not stop share." }
        }
    }

    fun lookupFriendShare(sessionId: String) {
        viewModelScope.launch {
            firestoreRepository.getShareSessionById(sessionId)
                .onSuccess { session ->
                    _friendShareSession.value = session
                    if (session == null) {
                        _statusToast.value = "Share session not found or expired."
                    }
                }
                .onFailure { _statusToast.value = it.message ?: "Unable to access share session." }
        }
    }

    fun submitReport(placeName: String, type: ReportType, rating: Int, comment: String, lat: Double, lon: Double) {
        viewModelScope.launch {
            firestoreRepository.submitCommunityReport(placeName, type, rating, comment, lat, lon)
                .onSuccess { _statusToast.value = "Community report submitted." }
                .onFailure { _statusToast.value = it.message ?: "Submission failed." }
        }
    }

    fun moderateReport(reportId: String, status: ReportStatus) {
        viewModelScope.launch {
            firestoreRepository.moderateReport(reportId, status)
                .onSuccess { _statusToast.value = "Report marked ${status.label}." }
                .onFailure { _statusToast.value = it.message ?: "Moderation failed." }
        }
    }

    fun updatePreferences(
        theme: ThemePreference = localSettings.value.themePreference,
        provider: MapProvider = localSettings.value.mapProvider,
        unit: DistanceUnit = localSettings.value.distanceUnit,
        offlineOnly: Boolean = localSettings.value.offlineModeOnly,
        voiceGuidance: Boolean = localSettings.value.voiceGuidanceEnabled,
        aiMemory: Boolean = userProfile.value?.aiMemoryEnabled ?: true,
    ) {
        viewModelScope.launch {
            preferencesManager.setTheme(theme)
            preferencesManager.setMapProvider(provider)
            preferencesManager.setDistanceUnit(unit)
            preferencesManager.setOfflineModeOnly(offlineOnly)
            preferencesManager.setVoiceGuidanceEnabled(voiceGuidance)
            firestoreRepository.updatePreferences(currentUserId, theme, provider, unit, aiMemory)
        }
    }

    fun updateSystemConfig(
        defaultProvider: MapProvider,
        satelliteEnabled: Boolean,
        arEnabled: Boolean,
        aiEnabled: Boolean,
        notice: String,
    ) {
        viewModelScope.launch {
            firestoreRepository.updateSystemConfig(defaultProvider, satelliteEnabled, arEnabled, aiEnabled, notice)
                .onSuccess { _statusToast.value = "System config updated globally." }
                .onFailure { _statusToast.value = it.message ?: "Config update failed." }
        }
    }

    fun deleteAccount(onComplete: () -> Unit) {
        viewModelScope.launch {
            firestoreRepository.deleteUserAccountData(currentUserId)
                .onSuccess { onComplete() }
                .onFailure { _statusToast.value = it.message ?: "Re-sign-in may be required before account deletion." }
        }
    }

    suspend fun loadMapTile(provider: MapProvider, z: Int, x: Int, y: Int): ByteArray? =
        geoRepository.getTileBytes(provider, z, x, y, localSettings.value.offlineModeOnly)
}
