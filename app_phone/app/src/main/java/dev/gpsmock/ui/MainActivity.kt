package dev.gpsmock.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.location.LocationCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.RouteOption
import dev.gpsmock.data.Profile
import dev.gpsmock.data.RouteStore
import dev.gpsmock.nav.Nav
import dev.gpsmock.nav.NavRequest
import dev.gpsmock.nav.NavStatus
import dev.gpsmock.nav.NavigationService
import dev.gpsmock.sim.MockLocationProvider
import dev.gpsmock.sim.MockLocationService
import dev.gpsmock.sim.Sim
import dev.gpsmock.sim.Status
import dev.gpsmock.watch.HeadingSensor
import dev.gpsmock.watch.WatchServer

class MainActivity : ComponentActivity() {
    private lateinit var map: RouteMap
    private lateinit var editor: RouteEditor
    private lateinit var device: DeviceLocation
    private var afterPermission: (() -> Unit)? = null
    private var setupItems by mutableStateOf(emptyList<SetupItem>())
    private var setupDone by mutableStateOf(false)
    private val setupPrefs by lazy { getSharedPreferences("setup", MODE_PRIVATE) }
    private val modePrefs by lazy { getSharedPreferences("mode", MODE_PRIVATE) }
    /** Fake location on or off: the ordinary map is the default. */
    private var mockMode by mutableStateOf(false)

    private val setupPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        refreshSetup()
        if (hasLocationPermission()) device.start()
        // After repeated refusals Android stops showing its dialog, so send the user to settings.
        val blocked = result.filterValues { !it }.keys.firstOrNull { !shouldShowRequestPermissionRationale(it) }
        if (blocked == Manifest.permission.ACCESS_FINE_LOCATION) Setup.openSettings(this, Step.LOCATION)
        if (blocked == Manifest.permission.POST_NOTIFICATIONS) Setup.openSettings(this, Step.NOTIFICATIONS)
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val action = afterPermission
        afterPermission = null
        if (hasLocationPermission()) {
            device.start()
            action?.invoke()
        } else toast("Cần quyền vị trí để chạy giả lập")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        map = RouteMap(this)
        WatchServer.start()
        editor = RouteEditor(RouteStore(applicationContext))
        device = DeviceLocation(this)
        // A fresh process has no simulation running, so anything fake still installed is a leftover.
        if (Sim.state.value.status == Status.IDLE) MockLocationProvider.removeLeftovers(this)
        setupDone = setupPrefs.getBoolean("done", false)
        // A simulation that is still running keeps the screen of the fake mode.
        mockMode = modePrefs.getBoolean("mock", false) || Sim.state.value.status != Status.IDLE
        refreshSetup()
        setContent {
            val active = Sim.state.collectAsState().value.status != Status.IDLE
            val guiding = Nav.state.collectAsState().value.status != NavStatus.IDLE
            val missing = setupItems.any { it.required && it.done != true }
            when {
                !mockMode -> ExploreScreen(
                    map, device,
                    onMyLocation = ::showMyLocation,
                    onStartNavigation = ::startNavigation,
                    onStopNavigation = { NavigationService.send(this, NavigationService.STOP) },
                    onOpenMock = { if (guiding) toast("Hãy dừng dẫn đường trước") else setMock(true) },
                )
                // Shown on first use of the fake mode, and again if something required is later switched off.
                !active && (!setupDone || missing) -> SetupScreen(
                    setupItems, onGrant = ::grant, onContinue = ::finishSetup, onBack = { setMock(false) },
                )
                else -> MainScreen(
                    map, editor, device,
                    onStart = ::start, onTeleport = ::teleport, onMyLocation = ::showMyLocation,
                    onOpenDeveloperOptions = ::openDeveloperOptions, onOpenSetup = { setupDone = false },
                    onExitMock = { setMock(false) },
                )
            }
        }
        // The first time, the ordinary map asks for the location it needs and shows where the phone is.
        if (!mockMode && !hasLocationPermission()) withLocationPermission { showMyLocation() }
    }

    private fun setMock(on: Boolean) {
        mockMode = on
        modePrefs.edit().putBoolean("mock", on).apply()
    }

    private fun startNavigation(option: RouteOption, destination: GeoPoint, profile: Profile) = withLocationPermission {
        Nav.request = NavRequest(option, destination, profile)
        NavigationService.send(this, NavigationService.START)
    }

    private fun refreshSetup() {
        setupItems = Setup.items(this)
    }

    private fun grant(step: Step) {
        when (step) {
            Step.LOCATION -> setupPermissions.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            Step.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) {
                setupPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
            // The developer page closes itself while developer options are off.
            Step.MOCK_APP -> if (setupItems.any { it.step == Step.DEVELOPER && it.done == false }) {
                toast("Hãy bật Developer options trước")
                Setup.openSettings(this, Step.DEVELOPER)
            } else {
                Setup.openSettings(this, step)
            }
            else -> Setup.openSettings(this, step)
        }
    }

    private fun finishSetup() {
        setupDone = true
        setupPrefs.edit().putBoolean("done", true).apply()
    }

    private fun start() = withLocationPermission {
        if (!MockLocationProvider.isAllowed(this)) {
            editor.showMockHelp = true
        } else {
            Sim.path = editor.path.toList()
            Sim.maneuvers = editor.maneuvers
            MockLocationService.send(this, MockLocationService.START)
        }
    }

    /** Puts the device at [point] and keeps it there; also works while a simulation is running. */
    private fun teleport(point: GeoPoint) = withLocationPermission {
        if (!MockLocationProvider.isAllowed(this)) {
            editor.showMockHelp = true
        } else {
            Sim.path = listOf(point)
            Sim.maneuvers = emptyList()
            MockLocationService.send(this, MockLocationService.START)
            map.moveTo(point, 16.0)
            toast("Đã đặt vị trí giả")
        }
    }

    /**
     * Asks Play services and the platform providers at once and uses whichever answers first. On some
     * ROMs (for example Chinese ones) Play services gets no fix while the system's network provider does.
     */
    @SuppressLint("MissingPermission")
    private fun showMyLocation() = withLocationPermission {
        // While faking, "my location" is the fake one; otherwise only the phone's real GPS counts.
        val faked = if (mockMode) Sim.state.value.position else null
        (faked ?: device.position)?.let { map.moveTo(it) }
        if (faked == null) locate()
    }

    @SuppressLint("MissingPermission")
    private fun locate() {
        val manager = getSystemService(LocationManager::class.java)
        // Jump to the last known fix right away; a fresh one can take a while or never come.
        // A fake fix the system still remembers, or a very old one, would send the map to the wrong place.
        val last = manager.allProviders
            .mapNotNull { manager.getLastKnownLocation(it) }
            .filter { DeviceLocation.isUsable(it) }
            .maxByOrNull { it.elapsedRealtimeNanos }
        last?.let { map.moveTo(GeoPoint(it.latitude, it.longitude)) }

        val providers = manager.getProviders(true) - LocationManager.PASSIVE_PROVIDER
        var pending = providers.size + 1
        var answered = false
        fun onFix(location: Location?) {
            pending--
            val real = location?.takeIf { !LocationCompat.isMock(it) }
            real?.let(device::offer)
            if (real != null && !answered) {
                answered = true
                map.moveTo(GeoPoint(real.latitude, real.longitude))
            } else if (pending == 0 && !answered && last == null) {
                toast("Chưa lấy được vị trí. Hãy kiểm tra Location đã bật và thử ở nơi thoáng hơn")
            }
        }
        LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnCompleteListener { onFix(if (it.isSuccessful) it.result else null) }
        for (provider in providers) {
            LocationManagerCompat.getCurrentLocation(
                manager, provider, null as CancellationSignal?, ContextCompat.getMainExecutor(this),
            ) { onFix(it) }
        }
    }

    private fun hasLocationPermission() =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun withLocationPermission(action: () -> Unit) {
        if (hasLocationPermission()) return action()
        afterPermission = action
        val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(wanted.toTypedArray())
    }

    private fun openDeveloperOptions() {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun onStart() {
        super.onStart()
        map.view.onStart()
    }

    override fun onResume() {
        super.onResume()
        refreshSetup()
        map.view.onResume()
        device.start()
        HeadingSensor.start(this)
    }

    override fun onPause() {
        device.stop()
        HeadingSensor.stop()
        map.saveCamera()
        map.view.onPause()
        super.onPause()
    }

    override fun onStop() {
        map.pause()
        map.view.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        map.view.onDestroy()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        @Suppress("DEPRECATION")
        super.onLowMemory()
        map.view.onLowMemory()
    }
}
