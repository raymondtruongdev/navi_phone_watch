package dev.gpsmock.ui

import android.view.ViewGroup
import dev.gpsmock.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.guidanceAt
import dev.gpsmock.core.RepeatMode
import androidx.compose.runtime.SideEffect
import java.text.SimpleDateFormat
import java.util.Date
import dev.gpsmock.core.Route
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import dev.gpsmock.data.SavedRoute
import dev.gpsmock.sim.MockLocationService
import dev.gpsmock.sim.SimSettings
import dev.gpsmock.sim.Sim
import dev.gpsmock.sim.Status
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MainScreen(
    map: RouteMap,
    editor: RouteEditor,
    device: DeviceLocation,
    onStart: () -> Unit,
    onTeleport: (GeoPoint) -> Unit,
    onMyLocation: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onOpenSetup: () -> Unit,
    onExitMock: () -> Unit,
) {
    val context = LocalContext.current
    val state by Sim.state.collectAsState()
    val settings by Sim.settings.collectAsState()
    val active = state.status != Status.IDLE
    // Standing still at a place picked by hand: a route can still be drawn from there, and Start walks it.
    val standing = active && Sim.path.size == 1
    val planning = standing && editor.waypoints.size >= 2 && editor.waypoints.first() == Sim.path[0]
    // A route is being followed, so it must not change.
    val busy = active && !standing
    var follow by remember { mutableStateOf(true) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showRoutes by remember { mutableStateOf(false) }
    var showMapTypes by remember { mutableStateOf(false) }
    var mapType by remember { mutableStateOf(map.type) }
    var street by remember { mutableStateOf<String?>(null) }
    // A place the user picked by long press or search, waiting for "use as fake location" or "add to route".
    var selected by remember { mutableStateOf<Pair<GeoPoint, String>?>(null) }
    fun select(point: GeoPoint, name: String) {
        selected = point to name
        map.showSelection(point, name)
        expanded = false
        // Or the camera would be pulled back to the fake location while the user looks at the pick.
        follow = false
    }
    fun deselect() {
        selected = null
        map.showSelection(null)
    }

    LaunchedEffect(Unit) {
        if (!active) {
            val preset = presets.first { it.profile == editor.profile }
            Sim.settings.value = Sim.settings.value.copy(speedKmh = preset.speed)
        }
    }
    LaunchedEffect(editor.revision, editor.profile) { editor.refreshPath() }

    map.editable = !busy
    fun addPoint(point: GeoPoint) {
        if (standing && editor.waypoints.firstOrNull() != Sim.path[0]) editor.startAt(Sim.path[0])
        editor.add(point)
    }
    map.onTap = ::addPoint
    map.onPointMoved = editor::move
    map.onPointTapped = editor::remove
    map.onPointInserted = editor::insert
    map.onLongPress = { select(it, "") }
    map.onSelectionCleared = { selected = null }
    val shownPath = if (busy || (standing && !planning)) Sim.path else editor.path
    // A fake location set by hand is a single point; the route being edited is not part of it.
    val shownWaypoints = if (standing && !planning) emptyList() else editor.waypoints
    LaunchedEffect(shownWaypoints, shownPath) { map.update(shownWaypoints, shownPath) }
    // Fixes cached during a simulation are fake, so start over once it ends.
    LaunchedEffect(active) {
        if (!active && device.position != null) {
            device.reset()
            device.start()
        }
    }
    val marker = if (active) state.position else device.position
    val bearing = if (active) state.bearing else device.heading
    LaunchedEffect(marker, bearing, active) { map.showPosition(marker, bearing, active) }
    // While a route runs and the map follows it, the map is drawn like a navigation app. Standing still it
    // stays free, or the map could not be moved to draw a route.
    val navigating = busy && follow
    SideEffect { map.navigating = navigating }
    // Moving the map with a finger ends following; the "my location" button resumes it.
    map.onUserPan = { follow = false }
    map.onStreet = { street = it }
    LaunchedEffect(navigating) { if (!navigating) street = null }

    val length = remember(shownPath) { if (shownPath.isEmpty()) 0.0 else Route(shownPath).length }
    // Like a navigation app, the turns along the route are announced. Going back and forth has no one direction.
    val showBanner = busy && Sim.maneuvers.isNotEmpty() && settings.repeat != RepeatMode.ROUND_TRIP
    val topInset = if (showBanner) 120.dp else 84.dp
    val route = remember(shownPath, busy) { if (busy && shownPath.size >= 2) Route(shownPath) else null }
    // The walked part of the route turns grey. Going back and forth has no single walked part.
    LaunchedEffect(route, state.travelled, settings.repeat) {
        val walked = when {
            route == null || route.length <= 0.0 || settings.repeat == RepeatMode.ROUND_TRIP -> emptyList()
            settings.repeat == RepeatMode.LOOP -> route.covered(state.travelled % route.length)
            else -> route.covered(state.travelled)
        }
        map.showProgress(walked)
    }

    AppTheme {
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                // The map outlives this screen, so detach it from a previous composition first.
                factory = { map.view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                modifier = Modifier.fillMaxSize())

            // Below the search bar, and drawn first so that search results cover it.
            Column(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = topInset, end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MapButton(R.drawable.ic_layers, "Loại bản đồ", { showMapTypes = true })
                // Like Google Maps: only once the map has been turned or tilted, and it brings it back.
                val turned = map.cameraBearing.let { it > 0.5 && it < 359.5 } || map.cameraTilt > 0.5
                if (turned) MapButton(R.drawable.ic_compass, "Hướng bắc", map::resetView, rotation = -map.cameraBearing.toFloat())
            }

            // Never mistaken for the ordinary map: the phone's location is fake while this is on. It can
            // only be switched off once the simulation has stopped.
            ModeSwitch(
                mock = true, enabled = !active, onChange = { onExitMock() },
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = topInset, start = 16.dp),
            )

            if (showBanner) {
                val along = if (settings.repeat == RepeatMode.LOOP && length > 0) state.travelled % length else state.travelled
                val guidance = guidanceAt(Sim.maneuvers, along)
                TurnBanner(
                    guidance.next, guidance.metresToNext, Modifier.align(Alignment.TopCenter).statusBarsPadding(),
                    message = if (state.status == Status.ARRIVED) "Đã đến nơi" else null,
                )
            } else {
                // Picking a place folds the sheet away, or it would cover the pin.
                SearchBar(
                    map, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(8.dp),
                    onPicked = { expanded = false }, onPlace = ::select,
                )
            }

            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.End) {
                Column(
                    Modifier.padding(end = 12.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Undo brings a deleted route back, so no confirmation is asked.
                    if (!busy && shownWaypoints.isNotEmpty()) MapButton(
                        R.drawable.ic_delete, "Xoá route", editor::clear, danger = true,
                    )
                    if (!busy && editor.canUndo) MapButton(R.drawable.ic_undo, "Hoàn tác", editor::undo)
                    MapButton(R.drawable.ic_my_location, "Vị trí của tôi", {
                        // Back to following the route after moving the map away.
                        if (busy) follow = true else onMyLocation()
                    })
                    // While a route runs the dark bar below has the stop button.
                    if (active && !busy) MapButton(R.drawable.ic_stop, "Dừng", {
                        MockLocationService.send(context, MockLocationService.STOP)
                    })
                    val paused = state.status == Status.PAUSED
                    when {
                        !busy -> MapButton(
                            R.drawable.ic_play, "Start", { follow = true; onStart() }, primary = true,
                            // Standing still, only the route drawn from the fake location may start.
                            enabled = (if (standing) planning else editor.waypoints.isNotEmpty()) && editor.pathReady,
                        )
                        state.status != Status.ARRIVED -> MapButton(
                            if (paused) R.drawable.ic_play else R.drawable.ic_pause,
                            if (paused) "Tiếp tục" else "Tạm dừng",
                            {
                                MockLocationService.send(
                                    context, if (paused) MockLocationService.RESUME else MockLocationService.PAUSE,
                                )
                            },
                            primary = true,
                        )
                    }
                }

                selected?.let { (point, name) ->
                    PlaceCard(
                        point, name, canAddToRoute = !busy,
                        onUse = { onTeleport(point); deselect() },
                        onAdd = { addPoint(point); deselect() },
                        onClose = ::deselect,
                    )
                }

                val controlPanel: @Composable () -> Unit = {
                    ControlPanel(
                        selected = if (busy) {
                            presets.firstOrNull { it.speed == settings.speedKmh }?.profile ?: editor.profile
                        } else editor.profile,
                        onPreset = { preset ->
                            // The path must not change under a running simulation.
                            if (!busy) editor.selectProfile(preset.profile)
                            Sim.settings.value = settings.copy(speedKmh = preset.speed)
                        },
                        settings = settings,
                        onSettings = { Sim.settings.value = it },
                        followRoads = editor.followRoads,
                        onFollowRoads = editor::toggleFollowRoads,
                        canChangeRoads = !busy,
                        follow = follow,
                        onFollow = { follow = it },
                    )
                }

                if (busy) {
                    street?.let { StreetChip(it, Modifier.align(Alignment.CenterHorizontally)) }
                    if (expanded) Surface(
                        shadowElevation = 8.dp,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    ) { controlPanel() }
                    NavBar(
                        tripStats(state.status, state.travelled, length, settings),
                        expanded, { expanded = it },
                        onStop = { MockLocationService.send(context, MockLocationService.STOP) },
                    )
                } else {
                    Surface(
                        shadowElevation = 8.dp,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            SheetHeader(expanded, { expanded = it }) {
                                Column {
                                    Row {
                                        val points = editor.waypoints.size
                                        val (title, detail) = when {
                                            standing && !planning -> "Đang ở vị trí giả" to "Chạm bản đồ để vẽ route"
                                            busy && state.status == Status.ARRIVED -> "Đã đến nơi" to km(length)
                                            busy -> "Đã đi ${km(state.travelled)}" to
                                                "Route ${km(length)} · ${settings.speedKmh.roundToInt()} km/h"
                                            points == 0 -> "Chưa có route" to "Chạm bản đồ để thêm điểm"
                                            points == 1 -> "1 điểm" to "Thêm điểm nữa, hoặc Start"
                                            else -> duration(length, settings.speedKmh) to "${km(length)} · $points điểm"
                                        }
                                        // One line, so the sheet leaves more of the map visible.
                                        Text(
                                            title,
                                            Modifier.alignByBaseline(),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                        Text(
                                            detail,
                                            Modifier.weight(1f, fill = false).padding(start = 10.dp).alignByBaseline(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (editor.routing) CircularProgressIndicator(
                                            Modifier.padding(start = 10.dp).size(20.dp).align(Alignment.CenterVertically),
                                            strokeWidth = 2.dp,
                                        )
                                    }
                                    (state.error ?: editor.routingError)?.let {
                                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }

                            if (expanded) controlPanel()
                        }
                    }

                    NavigationBar {
                        NavigationBarItem(
                            selected = expanded,
                            onClick = { expanded = !expanded },
                            icon = { Icon(painterResource(R.drawable.ic_route), null) },
                            label = { TabLabel("Route") },
                        )
                        NavigationBarItem(
                            selected = showRoutes,
                            onClick = { showRoutes = true },
                            enabled = !active,
                            icon = { Icon(painterResource(R.drawable.ic_bookmark), null) },
                            label = { TabLabel("Đã lưu") },
                        )
                        NavigationBarItem(
                            selected = false,
                            onClick = onOpenSetup,
                            enabled = !active,
                            icon = { Icon(painterResource(R.drawable.ic_settings), null) },
                            label = { TabLabel("Thiết lập") },
                        )
                    }
                }
            }
        }

        if (showMapTypes) MapTypeSheet(
            selected = mapType,
            onSelect = {
                map.show(it)
                mapType = it
            },
            onClose = { showMapTypes = false },
        )

        if (showRoutes) RoutesDialog(map, editor) { showRoutes = false }

        if (editor.showMockHelp) {
            AlertDialog(
                onDismissRequest = { editor.showMockHelp = false },
                title = { Text("Chọn app làm mock location") },
                text = {
                    Text(
                        "1. Nếu chưa bật Developer options: Settings > About phone, chạm 7 lần vào Build number.\n\n" +
                            "2. Trong Developer options, chọn \"Select mock location app\" rồi chọn Navi Watch.\n\n" +
                            "3. Quay lại đây và bấm Start."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { editor.showMockHelp = false; onOpenDeveloperOptions() }) { Text("Mở cài đặt") }
                },
                dismissButton = { TextButton(onClick = { editor.showMockHelp = false }) { Text("Đóng") } },
            )
        }
    }
}

/** The card for a picked place: use it as the fake location, or add it to the route. */
@Composable
private fun PlaceCard(
    point: GeoPoint,
    name: String,
    canAddToRoute: Boolean,
    onUse: () -> Unit,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        name.ifEmpty { "Vị trí đã chọn" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        coordinates(point),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "Bỏ chọn") }
            }
            Row(Modifier.padding(end = 8.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onUse, Modifier.weight(1f)) { Text("Đặt làm vị trí giả") }
                OutlinedButton(onClick = onAdd, Modifier.weight(1f), enabled = canAddToRoute) { Text("Thêm vào route") }
            }
        }
    }
}

/** The three figures of the navigation bar; a route that repeats has no end to count down to. */
private fun tripStats(status: Status, travelled: Double, length: Double, settings: SimSettings): List<Pair<String, String>> = when {
    status == Status.ARRIVED -> listOf("Đã đến nơi" to "Trạng thái", km(length) to "Quãng đường")
    settings.repeat == RepeatMode.ONCE -> {
        val left = (length - travelled).coerceAtLeast(0.0)
        val seconds = left / (settings.speedKmh / 3.6)
        val arrival = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + (seconds * 1000).toLong()))
        listOf(arrival to "Giờ đến", duration(left, settings.speedKmh) to "Còn lại", km(left) to "Quãng đường")
    }
    else -> listOf(km(travelled) to "Đã đi", "${settings.speedKmh.roundToInt()} km/h" to "Tốc độ", km(length) to "Route")
}

private fun coordinates(point: GeoPoint) = String.format(Locale.US, "%.5f, %.5f", point.lat, point.lon)

@Composable
private fun RoutesDialog(map: RouteMap, editor: RouteEditor, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var routes by remember { mutableStateOf(editor.store.saved()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Route đã lưu") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (editor.waypoints.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(name, { name = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Tên route") })
                        TextButton(
                            enabled = name.isNotBlank(),
                            onClick = {
                                editor.store.save(SavedRoute(name.trim(), editor.waypoints, editor.followRoads, editor.profile))
                                routes = editor.store.saved()
                                name = ""
                            },
                        ) { Text("Lưu") }
                    }
                }
                if (routes.isEmpty()) Text("Chưa có route nào.", Modifier.padding(vertical = 12.dp))
                routes.forEach { route ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${route.name} (${route.waypoints.size} điểm)",
                            Modifier.weight(1f).clickable {
                                editor.load(route)
                                presets.first { it.profile == route.profile }.let {
                                    Sim.settings.value = Sim.settings.value.copy(speedKmh = it.speed)
                                }
                                map.fit(route.waypoints)
                                onClose()
                            }.padding(vertical = 12.dp),
                        )
                        TextButton(onClick = {
                            editor.store.delete(route.name)
                            routes = editor.store.saved()
                        }) { Text("Xoá") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Đóng") } },
    )
}

internal fun km(metres: Double) =
    if (metres < 1000) "${metres.roundToInt()} m" else String.format(Locale.US, "%.2f km", metres / 1000)

private fun duration(metres: Double, speedKmh: Double): String {
    val minutes = (metres / (speedKmh / 3.6) / 60).roundToInt()
    return if (minutes < 60) "$minutes phút" else "${minutes / 60} giờ ${minutes % 60} phút"
}
