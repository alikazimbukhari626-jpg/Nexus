package com.example

import com.example.data.model.DistanceUnit
import com.example.data.model.GeoPoint
import com.example.util.TileMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileMathTest {
    @Test
    fun worldPixelRoundTripPreservesCoordinates() {
        val lat = 37.7749
        val lon = -122.4194
        val zoom = 13
        val (wx, wy) = TileMath.latLonToWorldPixel(lat, lon, zoom)
        val roundTrip = TileMath.worldPixelToLatLon(wx, wy, zoom)
        assertEquals(lat, roundTrip.latitude, 0.0001)
        assertEquals(lon, roundTrip.longitude, 0.0001)
    }

    @Test
    fun haversineAndBearingMatchExpectedGeography() {
        // San Francisco to Los Angeles (~559 km, SE bearing ~137 deg)
        val distMeters = TileMath.haversineMeters(37.7749, -122.4194, 34.0522, -118.2437)
        assertTrue(distMeters in 545_000.0..575_000.0)

        val bearing = TileMath.bearingDegrees(37.7749, -122.4194, 34.0522, -118.2437)
        assertTrue(bearing in 125.0..150.0)
    }

    @Test
    fun polylineAndFormattingWorkForKmAndMi() {
        val pts = listOf(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0))
        val meters = TileMath.totalPolylineMeters(pts)
        assertTrue(meters > 110_000.0)
        assertTrue(TileMath.formatDistance(meters, DistanceUnit.KM).endsWith("km"))
        assertTrue(TileMath.formatDistance(meters, DistanceUnit.MI).endsWith("mi"))
    }
}
