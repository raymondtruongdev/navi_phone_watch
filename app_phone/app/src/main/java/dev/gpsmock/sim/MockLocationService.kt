package dev.gpsmock.sim

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import dev.gpsmock.core.Route
import dev.gpsmock.ui.MainActivity
import kotlinx.coroutines.flow.update
import java.util.Locale
import kotlin.random.Random

/** Moves the fake location along the route once a second, also while the app is in the background. */
class MockLocationService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var provider: MockLocationProvider? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var route: Route? = null
    private var travelled = 0.0
    private var lastTick = 0L
    private var noiseNorth = 0.0
    private var noiseEast = 0.0

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (route != null) handler.postDelayed(this, INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> start()
            PAUSE -> setStatus(Status.RUNNING, Status.PAUSED)
            RESUME -> setStatus(Status.PAUSED, Status.RUNNING)
            else -> shutdown()
        }
        return START_NOT_STICKY
    }

    private fun start() {
        try {
            createChannel()
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, notification(Status.RUNNING),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
            route = Route(Sim.path)
            provider = (provider ?: MockLocationProvider(this)).also { it.start() }
        } catch (e: Exception) {
            Log.e("MockLocation", "Cannot start", e)
            shutdown(
                if (e is SecurityException) "Chưa được cấp quyền vị trí hoặc chưa chọn làm mock location app"
                else "Không bắt đầu được: ${e.message}"
            )
            return
        }
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gpsmock:sim")
                .apply { acquire() }
        }
        travelled = 0.0
        noiseNorth = 0.0
        noiseEast = 0.0
        lastTick = SystemClock.elapsedRealtime()
        Sim.state.value = SimState(Status.RUNNING, routeLength = route!!.length)
        handler.removeCallbacks(ticker)
        ticker.run()
    }

    private fun tick() {
        val route = route ?: return
        val settings = Sim.settings.value
        val status = Sim.state.value.status
        val now = SystemClock.elapsedRealtime()
        val seconds = (now - lastTick) / 1000.0
        lastTick = now

        var speed = 0.0
        if (status == Status.RUNNING) {
            speed = settings.speedKmh / 3.6
            if (settings.jitter) speed *= Random.nextDouble(0.9, 1.1)
            travelled += speed * seconds
        }
        val position = route.positionAt(travelled, settings.repeat)
        if (position.finished) {
            travelled = route.length
            speed = 0.0
        }
        var point = position.point
        if (settings.jitter) {
            // Correlated noise: drifts by a metre or two instead of jumping around.
            noiseNorth = noiseNorth * 0.8 + Random.nextDouble(-1.0, 1.0)
            noiseEast = noiseEast * 0.8 + Random.nextDouble(-1.0, 1.0)
            point = Geo.offset(point, noiseNorth, noiseEast)
        }
        try {
            provider?.push(point, speed, position.bearing)
        } catch (e: Exception) {
            // Happens when the mock location app is changed while running.
            Log.e("MockLocation", "Cannot push location", e)
            shutdown("Mất quyền mock location: ${e.message}")
            return
        }

        // Keep sending the last fix after arriving, so the device does not jump back to its real place.
        val newStatus = when {
            position.finished -> Status.ARRIVED
            status == Status.ARRIVED -> Status.RUNNING
            else -> status
        }
        Sim.state.update {
            it.copy(status = newStatus, position = point, bearing = position.bearing.toFloat(), travelled = travelled, routeLength = route.length)
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(newStatus))
    }

    private fun setStatus(from: Status, to: Status) {
        if (route == null) return shutdown()
        if (Sim.state.value.status != from) return
        Sim.state.update { it.copy(status = to) }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(to))
    }

    private fun shutdown(error: String? = null) {
        release()
        Sim.state.value = SimState(error = error)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun release() {
        handler.removeCallbacks(ticker)
        route = null
        provider?.stop()
        provider = null
        wakeLock?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        if (route != null) {
            release()
            Sim.state.value = SimState()
        }
        super.onDestroy()
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Giả lập vị trí", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun notification(status: Status): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val standing = (route?.length ?: 0.0) == 0.0
        val title = when {
            standing -> "Đang giả lập vị trí"
            else -> when (status) {
            Status.PAUSED -> "Đang tạm dừng"
            Status.ARRIVED -> "Đã đến nơi"
            else -> "Đang giả lập vị trí"
        } }
        val text = if (standing) {
            Sim.state.value.position?.let { String.format(Locale.US, "Đứng yên tại %.5f, %.5f", it.lat, it.lon) }
                ?: "Đứng yên tại vị trí giả"
        } else String.format(
            Locale.US, "Đã đi %.2f km · route %.2f km · %.0f km/h",
            travelled / 1000, (route?.length ?: 0.0) / 1000, Sim.settings.value.speedKmh,
        )
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_pin)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (status == Status.RUNNING) builder.addAction(action("Tạm dừng", PAUSE))
        if (status == Status.PAUSED) builder.addAction(action("Tiếp tục", RESUME))
        builder.addAction(action("Dừng", STOP))
        return builder.build()
    }

    private fun action(label: String, action: String): Notification.Action {
        val intent = Intent(this, MockLocationService::class.java).setAction(action)
        val pending = PendingIntent.getService(this, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(null, label, pending).build()
    }

    companion object {
        const val START = "dev.gpsmock.START"
        const val PAUSE = "dev.gpsmock.PAUSE"
        const val RESUME = "dev.gpsmock.RESUME"
        const val STOP = "dev.gpsmock.STOP"
        private const val CHANNEL = "sim"
        private const val NOTIFICATION_ID = 1
        private const val INTERVAL_MS = 1000L

        fun send(context: Context, action: String) {
            val intent = Intent(context, MockLocationService::class.java).setAction(action)
            if (action == START) ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        }
    }
}
