package com.example.data.model

enum class ThemePreference {
    DARK,
    LIGHT,
    SYSTEM,
    ;

    companion object {
        fun safeParse(raw: String?): ThemePreference =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

enum class MapProvider(
    val displayName: String,
    val attribution: String,
    val description: String,
) {
    DARK_VECTOR(
        displayName = "Nexus Night",
        attribution = "© OpenStreetMap, © CARTO Dark Matter",
        description = "High-contrast dark cartography",
    ),
    OSM_STREET(
        displayName = "OSM Street",
        attribution = "© OpenStreetMap contributors",
        description = "Global community street map",
    ),
    SATELLITE(
        displayName = "Satellite",
        attribution = "Esri, Maxar, Earthstar Geographics",
        description = "Orbital high-res imagery",
    ),
    TERRAIN(
        displayName = "Topo Terrain",
        attribution = "© OpenTopoMap (CC-BY-SA)",
        description = "Elevation contours & relief",
    ),
    LIGHT_VECTOR(
        displayName = "Voyager Light",
        attribution = "© OpenStreetMap, © CARTO Voyager",
        description = "Clean daylight vector grid",
    ),
    ;

    fun tileUrl(z: Int, x: Int, y: Int): String = when (this) {
        DARK_VECTOR -> "https://basemaps.cartocdn.com/dark_all/$z/$x/$y.png"
        OSM_STREET -> "https://tile.openstreetmap.org/$z/$x/$y.png"
        SATELLITE -> "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
        TERRAIN -> "https://tile.opentopomap.org/$z/$x/$y.png"
        LIGHT_VECTOR -> "https://basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png"
    }

    companion object {
        fun safeParse(raw: String?): MapProvider =
            entries.firstOrNull { it.name == raw } ?: DARK_VECTOR
    }
}

enum class TravelMode(
    val label: String,
    val osrmProfile: String,
) {
    DRIVING("Drive", "driving"),
    WALKING("Walk", "walking"),
    CYCLING("Cycle", "cycling"),
    ;
}

enum class DistanceUnit(val label: String) {
    KM("km"),
    MI("mi"),
    ;

    companion object {
        fun safeParse(raw: String?): DistanceUnit =
            entries.firstOrNull { it.name == raw } ?: KM
    }
}

enum class PlaceCategory(
    val label: String,
    val osmQuery: String,
    val overpassTag: String,
) {
    HOSPITALS("Hospitals", "hospital", "\"amenity\"=\"hospital\""),
    RESTAURANTS("Restaurants", "restaurant", "\"amenity\"=\"restaurant\""),
    HOTELS("Hotels", "hotel", "\"tourism\"=\"hotel\""),
    UNIVERSITIES("Universities", "university", "\"amenity\"=\"university\""),
    SCHOOLS("Schools", "school", "\"amenity\"=\"school\""),
    SHOPPING("Shopping", "shopping mall", "\"shop\"=\"mall\""),
    ATTRACTIONS("Attractions", "tourist attraction", "\"tourism\"=\"attraction\""),
    FUEL("Fuel", "fuel station", "\"amenity\"=\"fuel\""),
    AIRPORTS("Airports", "airport", "\"aeroway\"=\"aerodrome\""),
    TRANSIT("Transit", "train station", "\"public_transport\"=\"station\""),
    PARKS("Parks", "park", "\"leisure\"=\"park\""),
    HISTORIC("Historic", "historic monument", "\"historic\""),
}

data class GeoPoint(
    val latitude: Double,
    val longitude: Double,
)

data class GeoPlace(
    val id: String,
    val name: String,
    val category: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val source: String = "OpenStreetMap",
    val isFromOfflineCache: Boolean = false,
)

data class RouteStep(
    val instruction: String,
    val streetName: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val maneuverType: String,
    val maneuverModifier: String?,
    val location: GeoPoint,
)

data class RouteOption(
    val id: String,
    val summary: String,
    val travelMode: TravelMode,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val geometry: List<GeoPoint>,
    val steps: List<RouteStep>,
    val source: String = "OSRM / OpenStreetMap",
    val isOfflineFallback: Boolean = false,
)

data class WeatherTelemetry(
    val latitude: Double,
    val longitude: Double,
    val temperatureC: Double,
    val humidityPercent: Int,
    val windSpeedKmh: Double,
    val cloudCoverPercent: Int,
    val weatherDescription: String,
    val europeanAqi: Int?,
    val pm25: Double?,
    val uvIndex: Double?,
    val elevationMeters: Double?,
    val observedAtIso: String,
    val source: String = "Open-Meteo / ECMWF / Copernicus",
)

data class ElevationPoint(
    val distanceKm: Double,
    val elevationMeters: Double,
    val coordinate: GeoPoint,
)

data class NasaEarthEvent(
    val id: String,
    val title: String,
    val category: String,
    val dateIso: String,
    val latitude: Double,
    val longitude: Double,
    val sourceUrl: String,
)

data class ApiMetric(
    val serviceName: String,
    val lastLatencyMs: Long,
    val successCount: Int,
    val errorCount: Int,
    val lastStatus: String,
    val lastUpdatedEpochMs: Long,
)
