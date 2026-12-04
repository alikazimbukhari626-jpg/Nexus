package com.example.util

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Looper
import com.example.data.model.GeoPoint
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class DeviceOrientation(
    val azimuthDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val accuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE,
    val hasSensor: Boolean = false,
) {
    val confidenceLabel: String
        get() = when {
            !hasSensor -> "Sensor Unavailable"
            accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "High Calibration"
            accuracy == SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Medium Calibration"
            else -> "Calibrate (Figure-8)"
        }
}

data class GpsReading(
    val point: GeoPoint,
    val accuracyMeters: Float,
    val speedMps: Float,
    val altitudeMeters: Double,
    val timestampMs: Long,
)

class LocationAndSensorTracker(private val context: Context) {

    @SuppressLint("MissingPermission")
    fun observeGpsLocation(intervalMs: Long = 3000L): Flow<GpsReading> = callbackFlow {
        val client = LocationServices.getFusedLocationProviderClient(context)

        client.lastLocation.addOnSuccessListener { loc: Location? ->
            if (loc != null) {
                trySend(
                    GpsReading(
                        point = GeoPoint(loc.latitude, loc.longitude),
                        accuracyMeters = loc.accuracy,
                        speedMps = loc.speed,
                        altitudeMeters = loc.altitude,
                        timestampMs = loc.time,
                    )
                )
            }
        }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(1500L)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                trySend(
                    GpsReading(
                        point = GeoPoint(loc.latitude, loc.longitude),
                        accuracyMeters = loc.accuracy,
                        speedMps = loc.speed,
                        altitudeMeters = loc.altitude,
                        timestampMs = loc.time,
                    )
                )
            }
        }

        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (se: SecurityException) {
            close(se)
        }

        awaitClose {
            client.removeLocationUpdates(callback)
        }
    }

    fun observeOrientation(): Flow<DeviceOrientation> = callbackFlow {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (rotationSensor == null) {
            trySend(DeviceOrientation(hasSensor = false))
            awaitClose { }
            return@callbackFlow
        }

        val rotationMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        var currentAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                SensorManager.getOrientation(rotationMatrix, orientationAngles)
                val azimuth = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0).toFloat()
                val pitch = Math.toDegrees(orientationAngles[1].toDouble()).toFloat()
                val roll = Math.toDegrees(orientationAngles[2].toDouble()).toFloat()
                trySend(
                    DeviceOrientation(
                        azimuthDeg = azimuth,
                        pitchDeg = pitch,
                        rollDeg = roll,
                        accuracy = currentAccuracy,
                        hasSensor = true,
                    )
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                currentAccuracy = accuracy
            }
        }

        sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose {
            sensorManager.unregisterListener(listener)
        }
    }
}
