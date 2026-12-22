package dev.gpsmock.nav

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.gpsmock.R
import dev.gpsmock.core.Geo
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.Tracker
import dev.gpsmock.core.distanceLabel
import dev.gpsmock.core.guidanceAt
import dev.gpsmock.core.instruction
import dev.gpsmock.data.OsmApi
import dev.gpsmock.ui.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** Guides the real phone along a route from its real GPS fixes, also while the app is in the background. */
@SuppressLint("MissingPermission")
class NavigationService : Service(), LocationListener {
    private val handler = Handler(Looper.getMainLooper())
    private var manager: LocationManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var request: NavRequest? = null
    private var tracker: Tracker? = null
    private var rerouting = false
    private var lastTry = 0L
    private var lastBearing: Float? = null
    private var lastFix = 0L
    private var lastPoint: GeoPoint? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == START) start() else shutdown()
        return START_NOT_STICKY
    }

    private fun start() {
        val wanted = Nav.request ?: return shutdown()
        request = wanted
        tracker = Tracker(wanted.option)
        try {
            createChannel()
            Nav.state.value = NavState(NavStatus.NAVIGATING, wanted.option)
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
            val locations = getSystemService(LocationManager::class.java).also { manager = it }
            // Every provider, as on some phones only the network one answers at first; coarse fixes are
            // dropped below.
            for (provider in locations.getProviders(true) - LocationManager.PASSIVE_PROVIDER) {
                locations.requestLocationUpdates(provider, 1000L, 0f, this, Looper.getMainLooper())
                locations.getLastKnownLocation(provider)?.let(::onLocationChanged)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Cannot start", e)
            shutdown(if (e is SecurityException) "Chưa được cấp quyền vị trí" else "Không bắt đầu được: ${e.message}")
            return
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gpsmock:nav")
                .apply { acquire() }
        }
    }

    override fun onLocationChanged(location: Location) {
        val tracker = tracker ?: return
        val request = request ?: return
        // A fix older than one already used, or too vague to tell which street this is.
        val time = location.elapsedRealtimeNanos / 1_000_000
        if (time < lastFix || (location.hasAccuracy() && location.accuracy > MAX_ACCURACY)) return
        lastFix = time

        val here = GeoPoint(location.latitude, location.longitude)
        // The phone's own heading while it moves; failing that, the way the last few metres went.
        if (location.hasBearing() && location.speed > MOVING_MPS) {
            lastBearing = location.bearing
            lastPoint = here
        } else lastPoint?.let { before ->
            if (Geo.distance(before, here) > TURNING_METRES) {
                lastBearing = Geo.bearing(before, here).toFloat()
                lastPoint = here
            }
        } ?: run { lastPoint = here }
        val progress = tracker.update(here)
        if (progress.offRoute && !rerouting && SystemClock.elapsedRealtime() - lastTry > RETRY_MS) reroute(here, request)
        val status = when {
            progress.arrived -> NavStatus.ARRIVED
            rerouting -> NavStatus.REROUTING
            else -> NavStatus.NAVIGATING
        }
        Nav.state.value = Nav.state.value.copy(
            status = status, option = request.option, position = here, bearing = lastBearing,
            speed = if (location.hasSpeed()) location.speed else 0f,
            along = progress.along, error = null,
        )
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
    }

    /** Asks for a new way from where the traveller is now. */
    private fun reroute(from: GeoPoint, request: NavRequest) {
        rerouting = true
        lastTry = SystemClock.elapsedRealtime()
        Nav.state.value = Nav.state.value.copy(status = NavStatus.REROUTING)
        thread {
            val found = runCatching { OsmApi.routes(listOf(from, request.destination), request.profile).first() }
            handler.post {
                rerouting = false
                if (this.request == null) return@post
                found.onSuccess { option ->
                    this.request = request.copy(option = option)
                    tracker = Tracker(option)
                    Nav.state.value = Nav.state.value.copy(
                        status = NavStatus.NAVIGATING, option = option, along = 0.0, error = null,
                    )
                }.onFailure {
                    Log.w(TAG, "Reroute failed", it)
                    Nav.state.value = Nav.state.value.copy(status = NavStatus.NAVIGATING, error = "Không tính lại được đường")
                }
            }
        }
    }

    private fun shutdown(error: String? = null) {
        release()
        Nav.state.value = NavState(error = error)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun release() {
        manager?.removeUpdates(this)
        manager = null
        request = null
        tracker = null
        wakeLock?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        if (request != null) {
            release()
            Nav.state.value = NavState()
        }
        super.onDestroy()
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Dẫn đường", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun notification(): Notification {
        val state = Nav.state.value
        val option = state.option
        val guidance = option?.let { guidanceAt(it.maneuvers, state.along) }
        val next = guidance?.next
        val title = when {
            state.status == NavStatus.ARRIVED -> "Đã đến nơi"
            state.status == NavStatus.REROUTING -> "Đang tính lại đường…"
            next != null -> "${distanceLabel(guidance.metresToNext)} · ${next.instruction()}"
            else -> "Đang dẫn đường"
        }
        val text = option?.let {
            val left = (it.distance - state.along).coerceAtLeast(0.0)
            val seconds = if (it.distance > 0) it.duration * left / it.distance else 0.0
            val arrival = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + (seconds * 1000).toLong()))
            "Còn ${distanceLabel(left)} · đến lúc $arrival"
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, NavigationService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_pin)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Dừng", stop).build())
            .build()
    }

    companion object {
        const val START = "dev.gpsmock.NAV_START"
        const val STOP = "dev.gpsmock.NAV_STOP"
        private const val TAG = "Navigation"
        private const val CHANNEL = "nav"
        private const val NOTIFICATION_ID = 2
        /** Fixes vaguer than this are left out. */
        private const val MAX_ACCURACY = 60f
        private const val MOVING_MPS = 1f
        /** Moving this far gives a heading when the phone reports none. */
        private const val TURNING_METRES = 4.0
        private const val RETRY_MS = 10_000L

        fun send(context: Context, action: String) {
            val intent = Intent(context, NavigationService::class.java).setAction(action)
            if (action == START) ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        }
    }
}
