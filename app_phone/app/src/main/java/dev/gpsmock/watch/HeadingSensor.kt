package dev.gpsmock.watch

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2

/** The way the phone is pointing, from its compass, for the arrow on the watch while standing still. */
object HeadingSensor : SensorEventListener {
    private var manager: SensorManager? = null
    private val rotation = FloatArray(9)

    fun start(context: Context) {
        if (manager != null) return
        val m = context.getSystemService(SensorManager::class.java) ?: return
        val sensor = m.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return
        manager = m
        // The watch is told only every second or so, so there is no need for the fastest rate.
        m.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        manager?.unregisterListener(this)
        manager = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rotation, event.values)
        // The matrix turns phone axes into east, north and up. Lying flat, the top of the phone is where
        // it points; held upright, it is the back of the phone, as when taking a photo.
        val flat = abs(rotation[8]) > 0.7f
        val east = if (flat) rotation[1] else -rotation[2]
        val north = if (flat) rotation[4] else -rotation[5]
        val degrees = Math.toDegrees(atan2(east.toDouble(), north.toDouble()))
        WatchFeed.setCompass(((degrees + 360) % 360).toFloat())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
