package com.example.data.repository

import android.util.Log
import com.example.data.model.GeoPlace
import com.example.data.model.GeoPoint
import com.example.data.model.RouteOption
import com.example.data.model.SavedPlace
import com.example.data.model.TravelMode
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val TAG = "NexusAiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded",
)

data class AiToolExecutionResult(
    val replyText: String,
    val discoveredPlaces: List<GeoPlace>,
    val computedRoutes: List<RouteOption>,
    val toolsInvoked: List<String>,
)

class NexusAiRepository(
    private val geoRepository: GeoRepository,
) {
    private val searchPlacesTool = FunctionDeclaration(
        name = "search_places",
        description = "Search real OpenStreetMap geographic databases for places, landmarks, hospitals, restaurants, airports, or addresses near coordinates.",
        parameters = mapOf(
            "query" to Schema.string("Place name, category, or address to search for."),
            "latitude" to Schema.double("Reference latitude in decimal degrees."),
            "longitude" to Schema.double("Reference longitude in decimal degrees."),
        ),
        optionalParameters = listOf("latitude", "longitude"),
    )

    private val calculateRouteTool = FunctionDeclaration(
        name = "calculate_route",
        description = "Calculate a real road, walking, or cycling route between two coordinates using OSRM.",
        parameters = mapOf(
            "start_lat" to Schema.double("Starting latitude"),
            "start_lon" to Schema.double("Starting longitude"),
            "end_lat" to Schema.double("Destination latitude"),
            "end_lon" to Schema.double("Destination longitude"),
            "mode" to Schema.enumeration(listOf("DRIVING", "WALKING", "CYCLING"), "Travel mode"),
        ),
    )

    private val earthEnvironmentTool = FunctionDeclaration(
        name = "get_earth_environment",
        description = "Fetch real-time weather, air quality (AQI), wind speed, elevation, and observation time from Open-Meteo for coordinates.",
        parameters = mapOf(
            "latitude" to Schema.double("Target latitude"),
            "longitude" to Schema.double("Target longitude"),
        ),
    )

    private val systemPrompt = content {
        text(
            "You are NEXUS AI, the geographic intelligence engine of NEXUS MAPS. " +
                "You MUST understand natural language, multi-language requests, journey planning, and route comparisons. " +
                "CRITICAL INTEGRITY RULE: You must NEVER invent a business, address, road closure, travel time, distance, weather metric, or geographical fact. " +
                "Whenever the user asks about places, routes, travel times, weather, or elevation, ALWAYS invoke the provided function tools (`search_places`, `calculate_route`, `get_earth_environment`) to retrieve real verified data. " +
                "Cite exact distances, durations, coordinates, and data sources returned by the tools. Keep responses concise, structured, and helpful."
        )
    }

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = listOf(
                Tool.functionDeclarations(
                    listOf(searchPlacesTool, calculateRouteTool, earthEnvironmentTool)
                )
            ),
            systemInstruction = systemPrompt,
        )

    private val primaryModel by lazy {
        buildModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        buildModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun sendMessageWithTools(
        userPrompt: String,
        history: List<Content>,
        currentLocation: GeoPoint,
        savedPlaces: List<SavedPlace>,
        aiMemoryEnabled: Boolean,
        offlineOnly: Boolean,
    ): AiToolExecutionResult {
        if (offlineOnly) {
            throw IllegalStateException("NEXUS AI cloud reasoning requires internet access. Switch off Offline-Only mode to query Gemini.")
        }

        val contextNote = buildString {
            append("[Telemetry Context: User is near lat=${String.format("%.4f", currentLocation.latitude)}, lon=${String.format("%.4f", currentLocation.longitude)}.")
            if (aiMemoryEnabled && savedPlaces.isNotEmpty()) {
                append(" User-approved saved places: ")
                append(savedPlaces.take(5).joinToString("; ") { "${it.name} (${it.latitude}, ${it.longitude})" })
            }
            append("]\n")
            append(userPrompt)
        }

        val discoveredPlaces = mutableListOf<GeoPlace>()
        val computedRoutes = mutableListOf<RouteOption>()
        val toolsInvoked = mutableListOf<String>()

        val finalText = runWithFallback { model ->
            val chat = model.startChat(history = history)
            var response = chat.sendMessage(contextNote)
            var hops = 0
            while (response.functionCalls.isNotEmpty() && hops < 4) {
                hops++
                val toolResponses = mutableListOf<FunctionResponsePart>()
                for (call in response.functionCalls) {
                    toolsInvoked.add(call.name)
                    val resultJson: JsonObject = when (call.name) {
                        "search_places" -> {
                            val q = call.args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val lat = call.args["latitude"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.latitude
                            val lon = call.args["longitude"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.longitude
                            val res = geoRepository.searchPlaces(q, lat, lon, offlineOnly = false)
                            val places = res.getOrDefault(emptyList())
                            discoveredPlaces.addAll(places.take(6))
                            buildJsonObject {
                                put("source", "OpenStreetMap / Photon")
                                put("count", places.size)
                                put("places", buildJsonArray {
                                    places.take(6).forEach { p ->
                                        add(buildJsonObject {
                                            put("name", p.name)
                                            put("category", p.category)
                                            put("address", p.address)
                                            put("latitude", p.latitude)
                                            put("longitude", p.longitude)
                                        })
                                    }
                                })
                            }
                        }
                        "calculate_route" -> {
                            val sLat = call.args["start_lat"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.latitude
                            val sLon = call.args["start_lon"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.longitude
                            val eLat = call.args["end_lat"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.latitude
                            val eLon = call.args["end_lon"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.longitude
                            val modeStr = call.args["mode"]?.jsonPrimitive?.contentOrNull ?: "DRIVING"
                            val mode = TravelMode.entries.firstOrNull { it.name == modeStr } ?: TravelMode.DRIVING
                            val res = geoRepository.calculateRoutes(
                                listOf(GeoPoint(sLat, sLon), GeoPoint(eLat, eLon)),
                                mode = mode,
                                offlineOnly = false,
                            )
                            val routes = res.getOrDefault(emptyList())
                            computedRoutes.addAll(routes.take(2))
                            buildJsonObject {
                                put("source", "OSRM / OpenStreetMap")
                                put("routes", buildJsonArray {
                                    routes.take(2).forEach { r ->
                                        add(buildJsonObject {
                                            put("summary", r.summary)
                                            put("mode", r.travelMode.label)
                                            put("distance_km", String.format("%.2f", r.distanceMeters / 1000.0))
                                            put("duration_min", (r.durationSeconds / 60.0).toInt())
                                        })
                                    }
                                })
                            }
                        }
                        "get_earth_environment" -> {
                            val lat = call.args["latitude"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.latitude
                            val lon = call.args["longitude"]?.jsonPrimitive?.doubleOrNull ?: currentLocation.longitude
                            val res = geoRepository.getEarthTelemetry(lat, lon)
                            val tel = res.getOrNull()
                            if (tel != null) {
                                buildJsonObject {
                                    put("source", tel.source)
                                    put("observed_at", tel.observedAtIso)
                                    put("temperature_c", tel.temperatureC)
                                    put("humidity_percent", tel.humidityPercent)
                                    put("wind_kmh", tel.windSpeedKmh)
                                    put("condition", tel.weatherDescription)
                                    put("elevation_m", tel.elevationMeters ?: 0.0)
                                    put("european_aqi", tel.europeanAqi ?: -1)
                                }
                            } else {
                                buildJsonObject {
                                    put("error", "Unable to retrieve telemetry")
                                }
                            }
                        }
                        else -> buildJsonObject { put("error", "Unknown tool ${call.name}") }
                    }
                    toolResponses.add(FunctionResponsePart(call.name, resultJson))
                }
                val functionContent = content("function") {
                    toolResponses.forEach { part(it) }
                }
                response = chat.sendMessage(functionContent)
            }
            response.text.orEmpty()
        }

        return AiToolExecutionResult(
            replyText = finalText.ifBlank { "Unable to formulate a geographic response." },
            discoveredPlaces = discoveredPlaces.distinctBy { it.id },
            computedRoutes = computedRoutes,
            toolsInvoked = toolsInvoked.distinct(),
        )
    }
}
