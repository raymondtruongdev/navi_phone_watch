package dev.gpsmock.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationManager
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.location.LocationCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import dev.gpsmock.core.GeoPoint
import kotlin.math.abs

/** The phone's real location and compass heading, tracked while the screen is visible. */
class DeviceLocation(private val activity: Activity) : SensorEventListener, LocationListenerCompat {
    var position by mutableStateOf<GeoPoint?>(null)
        private set

    /** True once a fix has arrived from the providers, as opposed to one the system remembered. */
    var live by mutableStateOf(false)
        private set

    /** Degrees clockwise from north; null until the compass or a moving fix reports one. */
    var heading by mutableStateOf<Float?>(null)
        private set

    private val locations = activity.getSystemService(LocationManager::class.java)
    private val sensors = activity.getSystemService(SensorManager::class.java)
    private val compass = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private var best: Location? = null

    @SuppressLint("MissingPermission")
    fun start() {
        stop()
        compass?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        if (activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val request = LocationRequestCompat.Builder(2000).build()
        for (provider in locations.getProviders(true) - LocationManager.PASSIVE_PROVIDER) {
            locations.getLastKnownLocation(provider)?.takeIf(::isUsable)?.let(::offer)
            LocationManagerCompat.requestLocationUpdates(locations, provider, request, activity.mainExecutor(), this)
        }
    }

    fun stop() {
        sensors.unregisterListener(this)
        LocationManagerCompat.removeUpdates(locations, this)
    }

    /** Drops what is known, for example the fake fixes left over from a simulation. */
    fun reset() {
        best = null
        position = null
        live = false
    }

    /** Keeps the fix unless a clearly better one arrived recently. Fake fixes are ignored. */
    fun offer(location: Location): Boolean {
        if (LocationCompat.isMock(location)) return false
        val old = best
        if (old != null) {
            val newerBy = (location.elapsedRealtimeNanos - old.elapsedRealtimeNanos) / 1_000_000_000.0
            if (newerBy < 0 || (newerBy < 10 && location.accuracy > old.accuracy * 1.5f)) return false
        }
        best = location
        position = GeoPoint(location.latitude, location.longitude)
        if (compass == null && location.hasBearing()) heading = location.bearing
        return true
    }

    override fun onLocationChanged(location: Location) {
        if (offer(location)) live = true
    }

    override fun onSensorChanged(event: SensorEvent) {
        val matrix = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        // The sensor's axes are those of the portrait screen.
        val (x, y) = when (@Suppress("DEPRECATION") activity.windowManager.defaultDisplay.rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        val rotated = FloatArray(9)
        SensorManager.remapCoordinateSystem(matrix, x, y, rotated)
        val azimuth = Math.toDegrees(SensorManager.getOrientation(rotated, FloatArray(3))[0].toDouble())
        val degrees = ((azimuth + 360) % 360).toFloat()
        val previous = heading
        // Ignore jitter so the map is not redrawn many times a second.
        if (previous == null || abs((degrees - previous + 540) % 360 - 180) > 3) heading = degrees
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val OLDEST_NS = 5L * 60 * 1_000_000_000

        /** A fix worth showing as where the phone is: not fake, and not left over from long ago. */
        fun isUsable(location: Location) = !LocationCompat.isMock(location) &&
            android.os.SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos < OLDEST_NS
    }

    private fun Activity.mainExecutor() = androidx.core.content.ContextCompat.getMainExecutor(this)
}
