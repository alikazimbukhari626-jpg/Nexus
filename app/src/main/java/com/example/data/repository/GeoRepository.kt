package com.example.data.repository

import android.util.Log
import com.example.data.local.CachedPlaceEntity
import com.example.data.local.CachedRouteEntity
import com.example.data.local.CachedTileEntity
import com.example.data.local.NexusOfflineDao
import com.example.data.local.OfflineRegionEntity
import com.example.data.model.ApiMetric
import com.example.data.model.ElevationPoint
import com.example.data.model.GeoPlace
import com.example.data.model.GeoPoint
import com.example.data.model.MapProvider
import com.example.data.model.NasaEarthEvent
import com.example.data.model.PlaceCategory
import com.example.data.model.RouteOption
import com.example.data.model.RouteStep
import com.example.data.model.TravelMode
import com.example.data.model.WeatherTelemetry
import com.example.data.remote.NetworkClientFactory
import com.example.util.TileMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.roundToInt

private const val TAG = "GeoRepository"

class GeoRepository(
    private val offlineDao: NexusOfflineDao,
) {
    private val _apiMetrics = MutableStateFlow<Map<String, ApiMetric>>(emptyMap())
    val apiMetrics: StateFlow<Map<String, ApiMetric>> = _apiMetrics.asStateFlow()

    val offlineRegions: Flow<List<OfflineRegionEntity>> = offlineDao.observeOfflineRegions()
    val cachedTileCount: Flow<Int> = offlineDao.observeTileCount()
    val cachedPlaces: Flow<List<GeoPlace>> = offlineDao.observeCachedPlaces().map { list ->
        list.map {
            GeoPlace(
                id = it.id,
                name = it.name,
                category = it.category,
                address = it.address,
                latitude = it.latitude,
                longitude = it.longitude,
                source = it.source,
                isFromOfflineCache = true,
            )
        }
    }
    val cachedRoutes: Flow<List<RouteOption>> = offlineDao.observeCachedRoutes().map { list ->
        list.mapNotNull { entity -> runCatching { entityToRouteOption(entity) }.getOrNull() }
    }

    private suspend fun <T> trackedCall(serviceName: String, block: suspend () -> T): T {
        val start = System.currentTimeMillis()
        return try {
            val result = block()
            val latency = System.currentTimeMillis() - start
            _apiMetrics.update { current ->
                val prev = current[serviceName]
                current + (serviceName to ApiMetric(
                    serviceName = serviceName,
                    lastLatencyMs = latency,
                    successCount = (prev?.successCount ?: 0) + 1,
                    errorCount = prev?.errorCount ?: 0,
                    lastStatus = "OK ($latency ms)",
                    lastUpdatedEpochMs = System.currentTimeMillis(),
                ))
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - start
            _apiMetrics.update { current ->
                val prev = current[serviceName]
                current + (serviceName to ApiMetric(
                    serviceName = serviceName,
                    lastLatencyMs = latency,
                    successCount = prev?.successCount ?: 0,
                    errorCount = (prev?.errorCount ?: 0) + 1,
                    lastStatus = "ERR: ${e.message?.take(40) ?: "Failed"}",
                    lastUpdatedEpochMs = System.currentTimeMillis(),
                ))
            }
            throw e
        }
    }

    suspend fun searchPlaces(
        query: String,
        nearLat: Double?,
        nearLon: Double?,
        offlineOnly: Boolean = false,
    ): Result<List<GeoPlace>> = withContext(Dispatchers.IO) {
        try {
            if (query.isBlank()) return@withContext Result.success(emptyList())
            if (offlineOnly) {
                val cached = offlineDao.searchCachedPlaces(query.trim()).map {
                    GeoPlace(
                        id = it.id,
                        name = it.name,
                        category = it.category,
                        address = it.address,
                        latitude = it.latitude,
                        longitude = it.longitude,
                        source = "Offline Room Cache",
                        isFromOfflineCache = true,
                    )
                }
                return@withContext Result.success(cached)
            }

            val response = trackedCall("Photon OSM Search") {
                NetworkClientFactory.photonApi.search(
                    query = query.trim(),
                    lat = nearLat,
                    lon = nearLon,
                    limit = 15,
                )
            }
            val places = response.features.mapIndexedNotNull { idx, feature ->
                val coords = feature.geometry?.coordinates ?: return@mapIndexedNotNull null
                if (coords.size < 2) return@mapIndexedNotNull null
                val lon = coords[0]
                val lat = coords[1]
                val props = feature.properties
                val name = props?.name?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(props?.street, props?.housenumber).joinToString(" ").takeIf { it.isNotBlank() }
                    ?: props?.city
                    ?: return@mapIndexedNotNull null
                val addressParts = listOfNotNull(
                    listOfNotNull(props?.housenumber, props?.street).joinToString(" ").takeIf { it.isNotBlank() },
                    props?.city,
                    props?.state,
                    props?.country,
                )
                GeoPlace(
                    id = "osm_${props?.osmId ?: "${lat}_${lon}_$idx"}",
                    name = name,
                    category = props?.osmValue?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Place",
                    address = addressParts.joinToString(", ").ifBlank { TileMath.formatCoords(lat, lon) },
                    latitude = lat,
                    longitude = lon,
                    source = "OpenStreetMap / Photon",
                    isFromOfflineCache = false,
                )
            }
            if (places.isNotEmpty()) {
                offlineDao.upsertPlaces(
                    places.map {
                        CachedPlaceEntity(
                            id = it.id,
                            name = it.name,
                            category = it.category,
                            address = it.address,
                            latitude = it.latitude,
                            longitude = it.longitude,
                            source = it.source,
                        )
                    }
                )
            }
            Result.success(places)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Search failed, checking offline cache", e)
            val fallback = offlineDao.searchCachedPlaces(query.trim()).map {
                GeoPlace(
                    id = it.id,
                    name = it.name,
                    category = it.category,
                    address = it.address,
                    latitude = it.latitude,
                    longitude = it.longitude,
                    source = "Offline Room Cache",
                    isFromOfflineCache = true,
                )
            }
            if (fallback.isNotEmpty()) Result.success(fallback) else Result.failure(e)
        }
    }

    suspend fun discoverCategory(
        category: PlaceCategory,
        centerLat: Double,
        centerLon: Double,
        offlineOnly: Boolean = false,
    ): Result<List<GeoPlace>> = withContext(Dispatchers.IO) {
        if (offlineOnly) {
            val cached = offlineDao.searchCachedPlaces(category.label.dropLast(1)).map {
                GeoPlace(it.id, it.name, it.category, it.address, it.latitude, it.longitude, "Offline Room Cache", true)
            }
            return@withContext Result.success(cached)
        }

        // Try Overpass API first for radius-accurate OSM POIs, fallback to Photon near center
        try {
            val overpassQuery = "[out:json][timeout:12];(node(around:6000,$centerLat,$centerLon)[${category.overpassTag}];way(around:6000,$centerLat,$centerLon)[${category.overpassTag}];);out center 18;"
            val response = trackedCall("Overpass OSM POI") {
                NetworkClientFactory.overpassApi.query(overpassQuery)
            }
            val places = response.elements.mapNotNull { el ->
                val lat = el.lat ?: el.center?.lat ?: return@mapNotNull null
                val lon = el.lon ?: el.center?.lon ?: return@mapNotNull null
                val name = el.tags["name"]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val street = listOfNotNull(el.tags["addr:housenumber"], el.tags["addr:street"]).joinToString(" ")
                val city = el.tags["addr:city"]
                val addr = listOfNotNull(street.takeIf { it.isNotBlank() }, city).joinToString(", ")
                    .ifBlank { TileMath.formatCoords(lat, lon) }
                GeoPlace(
                    id = "ovp_${el.id}",
                    name = name,
                    category = category.label,
                    address = addr,
                    latitude = lat,
                    longitude = lon,
                    source = "OpenStreetMap / Overpass",
                    isFromOfflineCache = false,
                )
            }.sortedBy { TileMath.haversineMeters(centerLat, centerLon, it.latitude, it.longitude) }

            if (places.isNotEmpty()) {
                offlineDao.upsertPlaces(
                    places.map {
                        CachedPlaceEntity(it.id, it.name, it.category, it.address, it.latitude, it.longitude, it.source)
                    }
                )
                return@withContext Result.success(places)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Overpass failed for ${category.label}, trying Photon", e)
        }

        return@withContext searchPlaces(category.osmQuery, centerLat, centerLon, offlineOnly = false)
    }

    suspend fun reverseGeocode(lat: Double, lon: Double): GeoPlace? = withContext(Dispatchers.IO) {
        try {
            val response = trackedCall("Photon Reverse Geocode") {
                NetworkClientFactory.photonApi.reverse(lat, lon)
            }
            val feat = response.features.firstOrNull() ?: return@withContext null
            val props = feat.properties
            val name = props?.name?.takeIf { it.isNotBlank() }
                ?: listOfNotNull(props?.street, props?.housenumber).joinToString(" ").takeIf { it.isNotBlank() }
                ?: props?.city
                ?: "Pinned Coordinate"
            val addr = listOfNotNull(props?.street, props?.city, props?.state, props?.country)
                .joinToString(", ")
                .ifBlank { TileMath.formatCoords(lat, lon) }
            GeoPlace(
                id = "rev_${lat}_${lon}",
                name = name,
                category = props?.osmValue ?: "Location",
                address = addr,
                latitude = lat,
                longitude = lon,
                source = "OpenStreetMap / Photon",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Reverse geocode failed", e)
            null
        }
    }

    suspend fun calculateRoutes(
        waypoints: List<GeoPoint>,
        mode: TravelMode,
        offlineOnly: Boolean = false,
    ): Result<List<RouteOption>> = withContext(Dispatchers.IO) {
        if (waypoints.size < 2) return@withContext Result.failure(IllegalArgumentException("At least 2 points required"))
        if (offlineOnly) {
            return@withContext Result.failure(IllegalStateException("Fresh multi-turn routing requires internet. View saved routes in Offline Hub."))
        }
        try {
            val coordParam = waypoints.joinToString(";") { "${it.longitude},${it.latitude}" }
            val response = trackedCall("OSRM Routing (${mode.label})") {
                NetworkClientFactory.osrmApi.getRoute(
                    profile = mode.osrmProfile,
                    coordinates = coordParam,
                    alternatives = waypoints.size == 2,
                )
            }
            if (response.code != "Ok" || response.routes.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("No ${mode.label.lowercase()} route found between these coordinates."))
            }
            val options = response.routes.mapIndexed { idx, route ->
                val points = route.geometry?.coordinates?.mapNotNull { pair ->
                    if (pair.size >= 2) GeoPoint(pair[1], pair[0]) else null
                } ?: waypoints
                val steps = route.legs.flatMap { leg ->
                    leg.steps.map { step ->
                        val loc = step.maneuver?.location
                        val point = if (loc != null && loc.size >= 2) GeoPoint(loc[1], loc[0]) else waypoints.first()
                        RouteStep(
                            instruction = buildManeuverInstruction(
                                type = step.maneuver?.type ?: "continue",
                                modifier = step.maneuver?.modifier,
                                streetName = step.name,
                            ),
                            streetName = step.name.ifBlank { "Unnamed Road" },
                            distanceMeters = step.distance,
                            durationSeconds = step.duration,
                            maneuverType = step.maneuver?.type ?: "continue",
                            maneuverModifier = step.maneuver?.modifier,
                            location = point,
                        )
                    }
                }
                val summary = route.legs.joinToString(" • ") { it.summary.ifBlank { "${mode.label} Route" } }
                    .ifBlank { "${mode.label} Route ${idx + 1}" }
                RouteOption(
                    id = "osrm_${mode.name}_${idx}_${System.currentTimeMillis()}",
                    summary = summary,
                    travelMode = mode,
                    distanceMeters = route.distance,
                    durationSeconds = route.duration,
                    geometry = points,
                    steps = steps,
                    source = "OSRM / OpenStreetMap",
                )
            }
            options.firstOrNull()?.let { primary ->
                offlineDao.upsertRoute(routeOptionToEntity(primary, waypoints.first(), waypoints.last()))
            }
            Result.success(options)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "OSRM routing error", e)
            Result.failure(e)
        }
    }

    suspend fun getEarthTelemetry(lat: Double, lon: Double): Result<WeatherTelemetry> = withContext(Dispatchers.IO) {
        try {
            val weather = trackedCall("Open-Meteo Weather") {
                NetworkClientFactory.openMeteoWeatherApi.getForecast(lat, lon)
            }
            val aqi = runCatching {
                trackedCall("Open-Meteo Air Quality") {
                    NetworkClientFactory.openMeteoAirQualityApi.getAirQuality(lat, lon)
                }
            }.getOrNull()
            val elev = runCatching {
                trackedCall("Open-Meteo Elevation") {
                    NetworkClientFactory.openMeteoWeatherApi.getElevation(lat.toString(), lon.toString())
                }
            }.getOrNull()

            val curr = weather.current ?: return@withContext Result.failure(IllegalStateException("Weather telemetry unavailable"))
            Result.success(
                WeatherTelemetry(
                    latitude = lat,
                    longitude = lon,
                    temperatureC = curr.temperature2m,
                    humidityPercent = curr.relativeHumidity2m,
                    windSpeedKmh = curr.windSpeed10m,
                    cloudCoverPercent = curr.cloudCover,
                    weatherDescription = decodeWmoWeatherCode(curr.weatherCode),
                    europeanAqi = aqi?.current?.europeanAqi,
                    pm25 = aqi?.current?.pm25,
                    uvIndex = aqi?.current?.uvIndex,
                    elevationMeters = elev?.elevation?.firstOrNull(),
                    observedAtIso = curr.time,
                    source = "Open-Meteo / ECMWF / Copernicus",
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getElevationProfile(start: GeoPoint, end: GeoPoint, samples: Int = 10): Result<List<ElevationPoint>> =
        withContext(Dispatchers.IO) {
            try {
                val points = (0 until samples).map { idx ->
                    val t = idx.toDouble() / (samples - 1).coerceAtLeast(1)
                    GeoPoint(
                        latitude = start.latitude + (end.latitude - start.latitude) * t,
                        longitude = start.longitude + (end.longitude - start.longitude) * t,
                    )
                }
                val lats = points.joinToString(",") { String.format("%.5f", it.latitude) }
                val lons = points.joinToString(",") { String.format("%.5f", it.longitude) }
                val response = trackedCall("Open-Meteo Elevation Profile") {
                    NetworkClientFactory.openMeteoWeatherApi.getElevation(lats, lons)
                }
                val totalKm = TileMath.haversineMeters(start.latitude, start.longitude, end.latitude, end.longitude) / 1000.0
                val profile = points.mapIndexed { idx, pt ->
                    val elev = response.elevation.getOrNull(idx) ?: 0.0
                    val distKm = totalKm * (idx.toDouble() / (samples - 1).coerceAtLeast(1))
                    ElevationPoint(distKm, elev, pt)
                }
                Result.success(profile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun getNasaEarthEvents(): Result<List<NasaEarthEvent>> = withContext(Dispatchers.IO) {
        try {
            val response = trackedCall("NASA EONET") {
                NetworkClientFactory.nasaEonetApi.getOpenEvents(limit = 15)
            }
            val events = response.events.mapNotNull { ev ->
                val geom = ev.geometry.lastOrNull() ?: return@mapNotNull null
                val coords = geom.coordinates
                // Point coordinates are [lon, lat]
                val lon = (coords.getOrNull(0) as? Number)?.toDouble() ?: return@mapNotNull null
                val lat = (coords.getOrNull(1) as? Number)?.toDouble() ?: return@mapNotNull null
                NasaEarthEvent(
                    id = ev.id,
                    title = ev.title,
                    category = ev.categories.firstOrNull()?.title ?: "Earth Event",
                    dateIso = geom.date,
                    latitude = lat,
                    longitude = lon,
                    sourceUrl = ev.link,
                )
            }
            Result.success(events)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getTileBytes(provider: MapProvider, z: Int, x: Int, y: Int, offlineOnly: Boolean): ByteArray? =
        withContext(Dispatchers.IO) {
            val key = "${provider.name}_${z}_${x}_$y"
            val cached = offlineDao.getTileBytes(key)
            if (cached != null) return@withContext cached
            if (offlineOnly) return@withContext null

            return@withContext try {
                val req = Request.Builder().url(provider.tileUrl(z, x, y)).build()
                NetworkClientFactory.okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.bytes() else null
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun downloadOfflineRegion(
        name: String,
        center: GeoPoint,
        zoom: Int,
        provider: MapProvider,
    ): Result<OfflineRegionEntity> = withContext(Dispatchers.IO) {
        try {
            val clampedZoom = zoom.coerceIn(10, 14)
            val (cx, cy) = TileMath.latLonToTile(center.latitude, center.longitude, clampedZoom)
            val maxTile = (1 shl clampedZoom) - 1
            val regionId = offlineDao.insertRegion(
                OfflineRegionEntity(
                    name = name.ifBlank { "Region ${TileMath.formatCoords(center.latitude, center.longitude)}" },
                    providerName = provider.name,
                    centerLat = center.latitude,
                    centerLon = center.longitude,
                    zoomLevel = clampedZoom,
                    tileCount = 0,
                    sizeBytes = 0L,
                )
            )
            val tiles = mutableListOf<CachedTileEntity>()
            var totalBytes = 0L
            for (dx in -2..2) {
                for (dy in -2..2) {
                    val tx = (cx + dx).coerceIn(0, maxTile)
                    val ty = (cy + dy).coerceIn(0, maxTile)
                    val req = Request.Builder().url(provider.tileUrl(clampedZoom, tx, ty)).build()
                    val bytes = runCatching {
                        NetworkClientFactory.okHttpClient.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) resp.body?.bytes() else null
                        }
                    }.getOrNull()
                    if (bytes != null) {
                        totalBytes += bytes.size
                        tiles.add(
                            CachedTileEntity(
                                tileKey = "${provider.name}_${clampedZoom}_${tx}_$ty",
                                providerName = provider.name,
                                z = clampedZoom,
                                x = tx,
                                y = ty,
                                regionId = regionId,
                                pngBytes = bytes,
                            )
                        )
                    }
                }
            }
            if (tiles.isEmpty()) {
                offlineDao.deleteRegion(regionId)
                return@withContext Result.failure(IllegalStateException("Unable to download map tiles. Check internet connection."))
            }
            offlineDao.insertTiles(tiles)
            val updated = OfflineRegionEntity(
                id = regionId,
                name = name.ifBlank { "Region ${TileMath.formatCoords(center.latitude, center.longitude)}" },
                providerName = provider.name,
                centerLat = center.latitude,
                centerLon = center.longitude,
                zoomLevel = clampedZoom,
                tileCount = tiles.size,
                sizeBytes = totalBytes,
            )
            offlineDao.insertRegion(updated)
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteOfflineRegion(regionId: Long) = withContext(Dispatchers.IO) {
        offlineDao.deleteTilesForRegion(regionId)
        offlineDao.deleteRegion(regionId)
    }

    suspend fun deleteCachedRoute(routeId: String) = withContext(Dispatchers.IO) {
        offlineDao.deleteRoute(routeId)
    }

    private fun buildManeuverInstruction(type: String, modifier: String?, streetName: String): String {
        val streetSuffix = if (streetName.isNotBlank()) " onto $streetName" else ""
        val modText = modifier?.replace('_', ' ') ?: ""
        return when (type) {
            "depart" -> "Start$streetSuffix"
            "arrive" -> "Arrive at destination"
            "turn" -> "Turn $modText$streetSuffix"
            "new name" -> "Continue$streetSuffix"
            "merge" -> "Merge $modText$streetSuffix"
            "on ramp" -> "Take ramp $modText$streetSuffix"
            "off ramp" -> "Take exit $modText$streetSuffix"
            "fork" -> "Keep $modText at fork$streetSuffix"
            "roundabout", "rotary" -> "Enter roundabout$streetSuffix"
            else -> "Continue $modText$streetSuffix".trim()
        }
    }

    private fun decodeWmoWeatherCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2, 3 -> "Partly cloudy"
        45, 48 -> "Fog / mist"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snowfall"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Atmospheric code $code"
    }

    private fun routeOptionToEntity(route: RouteOption, start: GeoPoint, end: GeoPoint): CachedRouteEntity {
        val geomArr = JSONArray().apply {
            route.geometry.forEach { pt ->
                put(JSONArray().put(pt.latitude).put(pt.longitude))
            }
        }
        val stepsArr = JSONArray().apply {
            route.steps.forEach { s ->
                put(
                    JSONObject().apply {
                        put("instruction", s.instruction)
                        put("streetName", s.streetName)
                        put("distanceMeters", s.distanceMeters)
                        put("durationSeconds", s.durationSeconds)
                        put("maneuverType", s.maneuverType)
                        put("maneuverModifier", s.maneuverModifier ?: "")
                        put("lat", s.location.latitude)
                        put("lon", s.location.longitude)
                    }
                )
            }
        }
        return CachedRouteEntity(
            id = route.id,
            summary = route.summary,
            travelMode = route.travelMode.name,
            startLat = start.latitude,
            startLon = start.longitude,
            endLat = end.latitude,
            endLon = end.longitude,
            distanceMeters = route.distanceMeters,
            durationSeconds = route.durationSeconds,
            geometryJson = geomArr.toString(),
            stepsJson = stepsArr.toString(),
        )
    }

    private fun entityToRouteOption(entity: CachedRouteEntity): RouteOption {
        val geomArr = JSONArray(entity.geometryJson)
        val geometry = (0 until geomArr.length()).map { i ->
            val pair = geomArr.getJSONArray(i)
            GeoPoint(pair.getDouble(0), pair.getDouble(1))
        }
        val stepsArr = JSONArray(entity.stepsJson)
        val steps = (0 until stepsArr.length()).map { i ->
            val obj = stepsArr.getJSONObject(i)
            RouteStep(
                instruction = obj.getString("instruction"),
                streetName = obj.getString("streetName"),
                distanceMeters = obj.getDouble("distanceMeters"),
                durationSeconds = obj.getDouble("durationSeconds"),
                maneuverType = obj.getString("maneuverType"),
                maneuverModifier = obj.optString("maneuverModifier").takeIf { it.isNotBlank() },
                location = GeoPoint(obj.getDouble("lat"), obj.getDouble("lon")),
            )
        }
        val mode = TravelMode.entries.firstOrNull { it.name == entity.travelMode } ?: TravelMode.DRIVING
        return RouteOption(
            id = entity.id,
            summary = entity.summary,
            travelMode = mode,
            distanceMeters = entity.distanceMeters,
            durationSeconds = entity.durationSeconds,
            geometry = geometry,
            steps = steps,
            source = "Offline Cached Route",
            isOfflineFallback = true,
        )
    }
}
