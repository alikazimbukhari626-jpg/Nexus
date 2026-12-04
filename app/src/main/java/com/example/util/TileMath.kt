package com.example.util

import com.example.data.model.DistanceUnit
import com.example.data.model.GeoPoint
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

object TileMath {
    const val TILE_SIZE_PX = 256.0
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun latLonToWorldPixel(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val scale = TILE_SIZE_PX * 2.0.pow(zoom)
        val x = (lon + 180.0) / 360.0 * scale
        val latRad = Math.toRadians(clampedLat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * scale
        return x to y
    }

    fun worldPixelToLatLon(px: Double, py: Double, zoom: Int): GeoPoint {
        val scale = TILE_SIZE_PX * 2.0.pow(zoom)
        val lon = (px / scale) * 360.0 - 180.0
        val n = PI - 2.0 * PI * (py / scale)
        val lat = Math.toDegrees(atan(sinh(n)))
        return GeoPoint(
            latitude = lat.coerceIn(-85.0511, 85.0511),
            longitude = normalizeLon(lon),
        )
    }

    fun normalizeLon(lon: Double): Double {
        var normalized = lon
        while (normalized > 180.0) normalized -= 360.0
        while (normalized < -180.0) normalized += 360.0
        return normalized
    }

    fun latLonToTile(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val n = 2.0.pow(zoom)
        val x = ((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n.toInt() - 1)
        val latRad = Math.toRadians(clampedLat)
        val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt()
            .coerceIn(0, n.toInt() - 1)
        return x to y
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(rLat2)
        val x = cos(rLat1) * sin(rLat2) - sin(rLat1) * cos(rLat2) * cos(dLon)
        val brng = Math.toDegrees(atan2(y, x))
        return (brng + 360.0) % 360.0
    }

    fun totalPolylineMeters(points: List<GeoPoint>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 0 until points.lastIndex) {
            total += haversineMeters(
                points[i].latitude,
                points[i].longitude,
                points[i + 1].latitude,
                points[i + 1].longitude,
            )
        }
        return total
    }

    fun formatDistance(meters: Double, unit: DistanceUnit): String {
        return when (unit) {
            DistanceUnit.KM -> {
                if (meters < 1000.0) "${meters.roundToInt()} m"
                else String.format("%.2f km", meters / 1000.0)
            }
            DistanceUnit.MI -> {
                val miles = meters / 1609.344
                if (miles < 0.2) "${(meters * 3.28084).roundToInt()} ft"
                else String.format("%.2f mi", miles)
            }
        }
    }

    fun formatDuration(seconds: Double): String {
        val mins = (seconds / 60.0).roundToInt().coerceAtLeast(1)
        val hours = mins / 60
        val remMins = mins % 60
        return if (hours > 0) "${hours}h ${remMins}m" else "$mins min"
    }

    fun formatCoords(lat: Double, lon: Double): String {
        val latDir = if (lat >= 0) "N" else "S"
        val lonDir = if (lon >= 0) "E" else "W"
        return String.format("%.4f°%s, %.4f°%s", kotlin.math.abs(lat), latDir, kotlin.math.abs(lon), lonDir)
    }
}
