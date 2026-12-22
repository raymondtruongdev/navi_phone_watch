package dev.gpsmock.ui

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.gpsmock.R
import dev.gpsmock.core.Geo
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.Route
import dev.gpsmock.core.RouteOption
import dev.gpsmock.core.guidanceAt
import dev.gpsmock.data.OsmApi
import dev.gpsmock.data.Profile
import dev.gpsmock.nav.Nav
import dev.gpsmock.nav.NavStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A tap this close to a grey way chooses it. */
private const val PICK_METRES = 60.0

/**
 * The map as an ordinary map app: search a place, ask for directions, pick one of the ways and be guided
 * along it by the phone's real GPS. None of the fake-location controls are here.
 */
@Composable
fun ExploreScreen(
    map: RouteMap,
    device: DeviceLocation,
    onMyLocation: () -> Unit,
    onStartNavigation: (RouteOption, GeoPoint, Profile) -> Unit,
    onStopNavigation: () -> Unit,
    onOpenMock: () -> Unit,
) {
    val nav by Nav.state.collectAsState()
    val navigating = nav.status != NavStatus.IDLE
    var follow by remember { mutableStateOf(true) }
    var showMapTypes by remember { mutableStateOf(false) }
    var mapType by remember { mutableStateOf(map.type) }
    var street by remember { mutableStateOf<String?>(null) }
    // A place picked by long press or search, before directions are asked for.
    var selected by remember { mutableStateOf<Pair<GeoPoint, String>?>(null) }
    var destination by remember { mutableStateOf<Pair<GeoPoint, String>?>(null) }
    var profile by rememberSaveable { mutableStateOf(Profile.CAR) }
    var options by remember { mutableStateOf(emptyList<RouteOption>()) }
    var chosen by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun select(point: GeoPoint, name: String) {
        selected = point to name
        map.showSelection(point, name)
        follow = false
    }
    fun closeDirections() {
        destination = null
        options = emptyList()
        error = null
        map.showPins(emptyList())
        map.update(emptyList(), emptyList())
        map.showAlternatives(emptyList())
    }

    // Back closes the card or the directions first, as in other map apps.
    BackHandler(enabled = !navigating && (destination != null || selected != null)) {
        if (destination != null) closeDirections() else {
            map.showSelection(null)
            selected = null
        }
    }

    map.editable = false
    map.onLongPress = { select(it, "") }
    map.onSelectionCleared = { selected = null }
    // A tap near one of the grey ways chooses it.
    map.onMapTap = { point ->
        if (destination != null) {
            val near = options.withIndex()
                .map { (i, option) -> i to Geo.distanceToLine(point, option.path) }
                .filter { it.second < PICK_METRES }
                .minByOrNull { it.second }
            near?.let { chosen = it.first }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            map.onMapTap = null
            map.navigating = false
            map.showSelection(null)
            map.showPins(emptyList())
            map.update(emptyList(), emptyList())
            map.showAlternatives(emptyList())
            map.showProgress(emptyList())
        }
    }

    LaunchedEffect(destination, profile) {
        val goal = destination ?: return@LaunchedEffect
        val origin = device.position
        if (origin == null) {
            options = emptyList()
            error = "Chưa có vị trí của bạn. Hãy bật GPS và cấp quyền vị trí"
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            options = withContext(Dispatchers.IO) { OsmApi.routes(listOf(origin, goal.first), profile, alternatives = true) }
            chosen = 0
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            options = emptyList()
            error = "Không tìm được đường: ${e.message}"
        } finally {
            loading = false
        }
    }
    // The ways on offer: the chosen one in blue, the others grey.
    LaunchedEffect(options, chosen, navigating) {
        if (navigating || destination == null) return@LaunchedEffect
        map.update(emptyList(), options.getOrNull(chosen)?.path ?: emptyList())
        map.showAlternatives(options.filterIndexed { i, _ -> i != chosen }.map { it.path })
    }
    LaunchedEffect(options) {
        if (!navigating) options.firstOrNull()?.let { map.fit(it.path) }
    }

    // The way being followed, with what is behind in grey.
    val navPath = nav.option?.path
    LaunchedEffect(navPath, navigating) {
        if (navigating && navPath != null) {
            map.update(emptyList(), navPath)
            map.showAlternatives(emptyList())
        }
    }
    val navRoute = remember(navPath) { navPath?.takeIf { it.size >= 2 }?.let { Route(it) } }
    LaunchedEffect(navRoute, nav.along) { map.showProgress(navRoute?.covered(nav.along) ?: emptyList()) }
    LaunchedEffect(navigating) {
        if (!navigating) {
            street = null
            // Navigation ended, on arrival or by the user: forget the trip.
            destination = null
            options = emptyList()
            map.showPins(emptyList())
            map.update(emptyList(), emptyList())
            map.showAlternatives(emptyList())
            map.showProgress(emptyList())
        }
    }

    // Like other map apps, open on where the phone is, not where the map was left, and again each time the
    // ordinary map comes back from the fake mode.
    // A fix the system only remembered may be old, so once a live one arrives the map moves again.
    var centred by remember { mutableStateOf(false) }
    var centredLive by remember { mutableStateOf(false) }
    LaunchedEffect(device.position, device.live) {
        val here = device.position
        if (here != null && !navigating && !centredLive && (!centred || device.live)) {
            centred = true
            centredLive = device.live
            map.moveTo(here, 16.0)
        }
    }

    val marker = if (navigating) nav.position else device.position
    val bearing = if (navigating) nav.bearing else device.heading
    LaunchedEffect(marker, bearing, navigating) { map.showPosition(marker, bearing, false) }
    SideEffect { map.navigating = navigating && follow }
    map.onUserPan = { follow = false }
    map.onStreet = { street = it }

    val view = LocalView.current
    DisposableEffect(navigating) {
        view.keepScreenOn = navigating
        onDispose { view.keepScreenOn = false }
    }

    AppTheme {
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { map.view.also { (it.parent as? ViewGroup)?.removeView(it) } },
                modifier = Modifier.fillMaxSize(),
            )

            Column(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = if (navigating) 120.dp else 84.dp, end = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MapButton(R.drawable.ic_layers, "Loại bản đồ", { showMapTypes = true })
                val turned = map.cameraBearing.let { it > 0.5 && it < 359.5 } || map.cameraTilt > 0.5
                if (turned) MapButton(R.drawable.ic_compass, "Hướng bắc", map::resetView, rotation = -map.cameraBearing.toFloat())
            }

            if (navigating) {
                val guidance = guidanceAt(nav.option?.maneuvers.orEmpty(), nav.along)
                TurnBanner(
                    guidance.next, guidance.metresToNext, Modifier.statusBarsPadding(),
                    message = when (nav.status) {
                        NavStatus.REROUTING -> "Đang tính lại đường…"
                        NavStatus.ARRIVED -> "Đã đến nơi"
                        else -> null
                    },
                ) 
            } else {
                SearchBar(
                    map, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(8.dp),
                    onPicked = {}, onPlace = ::select,
                )
                ModeSwitch(
                    mock = false, enabled = true, onChange = { onOpenMock() },
                    modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = 84.dp, start = 16.dp),
                )
            }

            val panel = navigating || destination != null || selected != null
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(if (panel) Modifier else Modifier.navigationBarsPadding()),
                horizontalAlignment = Alignment.End,
            ) {
                Column(Modifier.padding(end = 12.dp, bottom = 12.dp)) {
                    MapButton(R.drawable.ic_my_location, "Vị trí của tôi", {
                        // Back to following after moving the map away.
                        if (navigating) follow = true else onMyLocation()
                    })
                }
                when {
                    navigating -> {
                        street?.let { StreetChip(it, Modifier.align(Alignment.CenterHorizontally)) }
                        val option = nav.option
                        val left = option?.let { (it.distance - nav.along).coerceAtLeast(0.0) } ?: 0.0
                        val seconds = option?.takeIf { it.distance > 0 }?.let { it.duration * left / it.distance } ?: 0.0
                        NavBar(
                            if (nav.status == NavStatus.ARRIVED) {
                                listOf("Đã đến nơi" to "Trạng thái", km(option?.distance ?: 0.0) to "Quãng đường")
                            } else {
                                listOf(arrivalClock(seconds) to "Giờ đến", durationLabel(seconds) to "Còn lại", km(left) to "Quãng đường")
                            },
                            expanded = false, onExpand = {}, onStop = onStopNavigation, expandable = false,
                        )
                    }
                    destination != null -> DirectionsPanel(
                        name = destination!!.second,
                        profile = profile, onProfile = { profile = it },
                        options = options, chosen = chosen, onChoose = { chosen = it },
                        loading = loading, error = error,
                        onStart = {
                            follow = true
                            onStartNavigation(options[chosen], destination!!.first, profile)
                        },
                        onClose = ::closeDirections,
                    )
                    selected != null -> selected?.let { (point, name) ->
                        DestinationCard(
                            point, name,
                            onDirections = {
                                map.showSelection(null)
                                map.showPins(listOf(point to name.ifEmpty { "Điểm đến" }))
                                selected = null
                                destination = point to name.ifEmpty { "vị trí đã chọn" }
                            },
                            onClose = {
                                map.showSelection(null)
                                selected = null
                            },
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
    }
}

/** The card for a picked place, with the way to ask for directions to it. */
@Composable
private fun DestinationCard(point: GeoPoint, name: String, onDirections: () -> Unit, onClose: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        name.ifEmpty { "Vị trí đã chọn" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        String.format(java.util.Locale.US, "%.5f, %.5f", point.lat, point.lon),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "Bỏ chọn") }
            }
            Button(onClick = onDirections, Modifier.padding(top = 8.dp, end = 8.dp)) {
                Icon(painterResource(R.drawable.ic_directions), null, Modifier.size(18.dp))
                Text("  Đường đi")
            }
        }
    }
}

/** The ways to a place for one kind of vehicle, and the button that starts guiding along the chosen one. */
@Composable
private fun DirectionsPanel(
    name: String,
    profile: Profile,
    onProfile: (Profile) -> Unit,
    options: List<RouteOption>,
    chosen: Int,
    onChoose: (Int) -> Unit,
    loading: Boolean,
    error: String?,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        Modifier.fillMaxWidth(),
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Đường đi đến $name",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "Đóng") }
            }
            ProfileTabs(profile, onProfile)
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loading) Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("  Đang tìm đường…")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                options.forEachIndexed { i, option ->
                    val active = i == chosen
                    Surface(
                        Modifier.fillMaxWidth().clickable { onChoose(i) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(durationLabel(option.duration), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "  ·  ${km(option.distance)}",
                                Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (i == 0) Text("Nhanh nhất", color = Color(0xFF0B6E4F), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            Button(onClick = onStart, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = options.isNotEmpty()) {
                Text("Bắt đầu")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileTabs(selected: Profile, onSelect: (Profile) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        presets.forEachIndexed { index, preset ->
            SegmentedButton(
                selected = preset.profile == selected,
                onClick = { onSelect(preset.profile) },
                shape = SegmentedButtonDefaults.itemShape(index, presets.size),
                icon = {},
                label = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(preset.icon), null, Modifier.size(18.dp))
                        Text("  ${preset.label}")
                    }
                },
            )
        }
    }
}
