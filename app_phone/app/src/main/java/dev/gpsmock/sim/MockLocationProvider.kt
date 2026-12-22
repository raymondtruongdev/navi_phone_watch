package dev.gpsmock.sim

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.location.LocationServices
import dev.gpsmock.core.GeoPoint

/** Feeds fake fixes to both the platform providers and Google's fused provider. */
@SuppressLint("MissingPermission")
class MockLocationProvider(context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val fused = LocationServices.getFusedLocationProviderClient(context)
    // Android 12 added a "fused" provider of its own, separate from Google's. Left unmocked it can
    // keep reporting another place, and apps listening to it see the position jump back and forth.
    private val providers = PROVIDERS

    /** Throws SecurityException when this app is not the selected mock location app. */
    fun start() {
        for (name in providers) {
            // A test provider left over from a killed process would make add fail.
            runCatching { manager.removeTestProvider(name) }
            @Suppress("DEPRECATION", "WrongConstant")
            manager.addTestProvider(
                name, false, false, false, false, true, true, true,
                Criteria.POWER_LOW, Criteria.ACCURACY_FINE,
            )
            manager.setTestProviderEnabled(name, true)
        }
        fused.setMockMode(true).addOnFailureListener { Log.w(TAG, "Fused mock mode failed", it) }
    }

    fun push(point: GeoPoint, speedMps: Double, bearing: Double) {
        for (name in providers) {
            manager.setTestProviderLocation(name, location(name, point, speedMps, bearing))
        }
        fused.setMockLocation(location("fused", point, speedMps, bearing))
            .addOnFailureListener { Log.w(TAG, "Fused mock location failed", it) }
    }

    fun stop() {
        for (name in providers) runCatching { manager.removeTestProvider(name) }
        runCatching { fused.setMockMode(false) }
    }

    private fun location(provider: String, point: GeoPoint, speedMps: Double, bearing: Double) =
        Location(provider).also {
            it.latitude = point.lat
            it.longitude = point.lon
            it.altitude = 10.0
            it.accuracy = 4f
            it.speed = speedMps.toFloat()
            it.bearing = bearing.toFloat()
            it.time = System.currentTimeMillis()
            it.elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            it.verticalAccuracyMeters = 4f
            it.speedAccuracyMetersPerSecond = 0.5f
            it.bearingAccuracyDegrees = 5f
        }

    companion object {
        private const val TAG = "MockLocation"

        private val PROVIDERS = listOfNotNull(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            if (Build.VERSION.SDK_INT >= 31) LocationManager.FUSED_PROVIDER else null,
        )

        /**
         * Removes fake providers left behind when a simulation was cut short, for example by the system
         * killing the app. Until they go, the phone's real location stays hidden behind the fake one.
         */
        @SuppressLint("MissingPermission")
        fun removeLeftovers(context: Context) {
            val manager = context.getSystemService(LocationManager::class.java)
            for (name in PROVIDERS) runCatching { manager.removeTestProvider(name) }
            runCatching { LocationServices.getFusedLocationProviderClient(context).setMockMode(false) }
        }

        /** True when the app is selected under Developer options > Select mock location app. */
        fun isAllowed(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val op = AppOpsManager.OPSTR_MOCK_LOCATION
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                ops.unsafeCheckOpNoThrow(op, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(op, Process.myUid(), context.packageName)
            }
            return mode == AppOpsManager.MODE_ALLOWED
        }
    }
}
