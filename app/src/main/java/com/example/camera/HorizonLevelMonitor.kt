package com.example.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.round

data class HorizonTilt(
    val tiltDegrees: Float = 0f,
    val isLevel: Boolean = true,
    val isFlat: Boolean = false,
)

class HorizonLevelMonitor(context: Context) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    fun observeTilt(): Flow<HorizonTilt> = callbackFlow {
        val manager = sensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (manager == null || sensor == null) {
            trySend(HorizonTilt())
            awaitClose { }
            return@callbackFlow
        }

        var smoothedX = 0f
        var smoothedY = 9.81f
        val alpha = 0.18f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rawX = event.values[0]
                val rawY = event.values[1]
                smoothedX += alpha * (rawX - smoothedX)
                smoothedY += alpha * (rawY - smoothedY)

                val xyMagnitude = hypot(smoothedX, smoothedY)
                if (xyMagnitude < 2.2f) {
                    trySend(HorizonTilt(tiltDegrees = 0f, isLevel = true, isFlat = true))
                    return
                }

                // Angle relative to vertical axis in degrees; nearest 90-degree cardinal handles portrait/landscape.
                val rawAngleDeg = (atan2(smoothedX.toDouble(), smoothedY.toDouble()) * 180.0 / PI).toFloat()
                val nearestCardinal = round(rawAngleDeg / 90f) * 90f
                val deviation = rawAngleDeg - nearestCardinal
                trySend(
                    HorizonTilt(
                        tiltDegrees = deviation,
                        isLevel = abs(deviation) <= 1.5f,
                        isFlat = false,
                    )
                )
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose {
            manager.unregisterListener(listener)
        }
    }
}
