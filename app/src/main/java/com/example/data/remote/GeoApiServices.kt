package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit

// --- Photon (OpenStreetMap Geocoder & Search) ---
@JsonClass(generateAdapter = true)
data class PhotonResponse(
    val features: List<PhotonFeature> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class PhotonFeature(
    val geometry: PhotonGeometry? = null,
    val properties: PhotonProperties? = null,
)

@JsonClass(generateAdapter = true)
data class PhotonGeometry(
    val coordinates: List<Double> = emptyList(), // [lon, lat]
)

@JsonClass(generateAdapter = true)
data class PhotonProperties(
    @Json(name = "osm_id") val osmId: Long? = null,
    val name: String? = null,
    val country: String? = null,
    val city: String? = null,
    val state: String? = null,
    val street: String? = null,
    val housenumber: String? = null,
    @Json(name = "osm_value") val osmValue: String? = null,
    @Json(name = "osm_key") val osmKey: String? = null,
)

interface PhotonApi {
    @GET("api/")
    suspend fun search(
        @Query("q") query: String,
        @Query("lat") lat: Double? = null,
        @Query("lon") lon: Double? = null,
        @Query("limit") limit: Int = 15,
        @Query("lang") lang: String = "en",
    ): PhotonResponse

    @GET("reverse")
    suspend fun reverse(
        @Query("lat") lat: Double,
        @Query("lon") lon: Double,
    ): PhotonResponse
}

// --- Overpass (OpenStreetMap Category Amenity Discovery) ---
@JsonClass(generateAdapter = true)
data class OverpassResponse(
    val elements: List<OverpassElement> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OverpassElement(
    val id: Long = 0L,
    val lat: Double? = null,
    val lon: Double? = null,
    val center: OverpassCenter? = null,
    val tags: Map<String, String> = emptyMap(),
)

@JsonClass(generateAdapter = true)
data class OverpassCenter(
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

interface OverpassApi {
    @GET("api/interpreter")
    suspend fun query(@Query("data") query: String): OverpassResponse
}

// --- OSRM (Open Source Routing Machine) ---
@JsonClass(generateAdapter = true)
data class OsrmRouteResponse(
    val code: String = "",
    val routes: List<OsrmRoute> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OsrmRoute(
    val distance: Double = 0.0,
    val duration: Double = 0.0,
    val geometry: OsrmGeometry? = null,
    val legs: List<OsrmLeg> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OsrmGeometry(
    val coordinates: List<List<Double>> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OsrmLeg(
    val summary: String = "",
    val steps: List<OsrmStep> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OsrmStep(
    val distance: Double = 0.0,
    val duration: Double = 0.0,
    val name: String = "",
    val maneuver: OsrmManeuver? = null,
)

@JsonClass(generateAdapter = true)
data class OsrmManeuver(
    val type: String = "continue",
    val modifier: String? = null,
    val location: List<Double> = emptyList(),
)

interface OsrmApi {
    @GET("route/v1/{profile}/{coordinates}")
    suspend fun getRoute(
        @Path("profile") profile: String,
        @Path("coordinates") coordinates: String,
        @Query("alternatives") alternatives: Boolean = true,
        @Query("steps") steps: Boolean = true,
        @Query("geometries") geometries: String = "geojson",
        @Query("overview") overview: String = "full",
    ): OsrmRouteResponse
}

// --- Open-Meteo Weather & Elevation ---
@JsonClass(generateAdapter = true)
data class OpenMeteoForecastResponse(
    val current: OpenMeteoCurrent? = null,
)

@JsonClass(generateAdapter = true)
data class OpenMeteoCurrent(
    val time: String = "",
    @Json(name = "temperature_2m") val temperature2m: Double = 0.0,
    @Json(name = "relative_humidity_2m") val relativeHumidity2m: Int = 0,
    @Json(name = "wind_speed_10m") val windSpeed10m: Double = 0.0,
    @Json(name = "cloud_cover") val cloudCover: Int = 0,
    @Json(name = "weather_code") val weatherCode: Int = 0,
)

@JsonClass(generateAdapter = true)
data class OpenMeteoElevationResponse(
    val elevation: List<Double> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class OpenMeteoAirQualityResponse(
    val current: OpenMeteoAirCurrent? = null,
)

@JsonClass(generateAdapter = true)
data class OpenMeteoAirCurrent(
    @Json(name = "european_aqi") val europeanAqi: Int? = null,
    @Json(name = "pm2_5") val pm25: Double? = null,
    @Json(name = "uv_index") val uvIndex: Double? = null,
)

interface OpenMeteoWeatherApi {
    @GET("v1/forecast")
    suspend fun getForecast(
        @Query("latitude") lat: Double,
        @Query("longitude") lon: Double,
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,wind_speed_10m,cloud_cover,weather_code",
    ): OpenMeteoForecastResponse

    @GET("v1/elevation")
    suspend fun getElevation(
        @Query("latitude") latitudes: String,
        @Query("longitude") longitudes: String,
    ): OpenMeteoElevationResponse
}

interface OpenMeteoAirQualityApi {
    @GET("v1/air-quality")
    suspend fun getAirQuality(
        @Query("latitude") lat: Double,
        @Query("longitude") lon: Double,
        @Query("current") current: String = "european_aqi,pm2_5,uv_index",
    ): OpenMeteoAirQualityResponse
}

// --- NASA EONET Live Earth Observatory Events ---
@JsonClass(generateAdapter = true)
data class EonetResponse(
    val events: List<EonetEvent> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class EonetEvent(
    val id: String = "",
    val title: String = "",
    val link: String = "",
    val categories: List<EonetCategory> = emptyList(),
    val geometry: List<EonetGeometry> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class EonetCategory(
    val title: String = "",
)

@JsonClass(generateAdapter = true)
data class EonetGeometry(
    val date: String = "",
    val coordinates: List<Any> = emptyList(),
)

interface NasaEonetApi {
    @GET("api/v3/events")
    suspend fun getOpenEvents(
        @Query("limit") limit: Int = 15,
        @Query("status") status: String = "open",
    ): EonetResponse
}

object NetworkClientFactory {
    val moshi: Moshi by lazy {
        Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req: Request = chain.request().newBuilder()
                    .header("User-Agent", "NexusMapsAndroid/1.0 (https://nexusmaps.app)")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    private fun buildRetrofit(baseUrl: String): Retrofit =
        Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()

    val photonApi: PhotonApi by lazy { buildRetrofit("https://photon.komoot.io/").create(PhotonApi::class.java) }
    val overpassApi: OverpassApi by lazy { buildRetrofit("https://overpass-api.de/").create(OverpassApi::class.java) }
    val osrmApi: OsrmApi by lazy { buildRetrofit("https://router.project-osrm.org/").create(OsrmApi::class.java) }
    val openMeteoWeatherApi: OpenMeteoWeatherApi by lazy { buildRetrofit("https://api.open-meteo.com/").create(OpenMeteoWeatherApi::class.java) }
    val openMeteoAirQualityApi: OpenMeteoAirQualityApi by lazy { buildRetrofit("https://air-quality-api.open-meteo.com/").create(OpenMeteoAirQualityApi::class.java) }
    val nasaEonetApi: NasaEonetApi by lazy { buildRetrofit("https://eonet.gsfc.nasa.gov/").create(NasaEonetApi::class.java) }
}
