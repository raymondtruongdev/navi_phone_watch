package dev.gpsmock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gpsmock.R
import dev.gpsmock.core.Geo
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.data.OsmApi
import dev.gpsmock.data.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Pins further than this from the nearest result stay off screen, so the map is not zoomed out to a continent. */
private const val FIT_METRES = 30_000.0

private val Place.title get() = name.substringBefore(", ")
private val Place.address get() = name.substringAfter(", ", "")

/** The search box, its result list, and the result pins on [map]. */
@Composable
fun SearchBar(
    map: RouteMap,
    modifier: Modifier,
    onPicked: () -> Unit,
    onPlace: (GeoPoint, String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var typing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Place>()) }
    var message by remember { mutableStateOf<String?>(null) }
    var near by remember { mutableStateOf(GeoPoint(10.7769, 106.7009)) }

    fun dismissKeyboard() {
        keyboard?.hide()
        focus.clearFocus()
    }

    fun clear() {
        results = emptyList()
        message = null
        map.showPins(emptyList())
    }

    /** Keeps only the chosen place on the map, and offers to use it. */
    fun pick(place: Place) {
        results = emptyList()
        message = null
        query = place.title
        dismissKeyboard()
        map.showPins(emptyList())
        onPlace(place.point, place.title)
        map.moveTo(place.point, 16.0)
        onPicked()
    }

    map.onTouchStart = {
        typing.also { if (it) dismissKeyboard() }
    }
    DisposableEffect(map) { onDispose { map.showPins(emptyList()) } }
    BackHandler(enabled = typing || results.isNotEmpty()) {
        clear()
        dismissKeyboard()
    }

    fun search() {
        dismissKeyboard()
        if (query.isBlank()) return
        clear()
        message = "Đang tìm…"
        map.center()?.let { near = it }
        scope.launch {
            try {
                val asked = query
                val found = withContext(Dispatchers.IO) { OsmApi.search(asked, near) }
                val places = found.places
                results = places
                message = when {
                    places.isEmpty() -> "Không tìm thấy"
                    found.shown != asked -> "Không thấy \"$asked\", đang hiện kết quả cho \"${found.shown}\""
                    else -> null
                }
                if (places.isEmpty()) return@launch
                onPicked()
                if (places.size == 1) {
                    pick(places[0])
                    return@launch
                }
                map.showPins(places.map { it.point to it.title }) { index ->
                    if (index == null) clear() else pick(places[index])
                }
                val closest = places[0].point
                map.fitResults(places.map { it.point }.filter { Geo.distance(closest, it) <= FIT_METRES })
            } catch (e: org.json.JSONException) {
                message = "Lỗi tìm kiếm: máy chủ trả dữ liệu lạ"
            } catch (e: java.io.IOException) {
                message = "Lỗi tìm kiếm: ${e.message}"
            }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shadowElevation = 4.dp, shape = RoundedCornerShape(28.dp)) {
            TextField(
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                value = query,
                onValueChange = {
                    query = it
                    clear()
                },
                placeholder = { Text("Tìm địa điểm") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                trailingIcon = {
                    Row {
                        if (query.isNotEmpty()) IconButton(onClick = { query = ""; clear() }) {
                            Icon(painterResource(R.drawable.ic_close), "Xoá tìm kiếm")
                        }
                        IconButton(onClick = { search() }) {
                            Icon(painterResource(R.drawable.ic_search), "Tìm", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(4.dp).onFocusChanged { typing = it.isFocused },
            )
        }
        if (message != null || results.isNotEmpty()) {
            Surface(Modifier.fillMaxWidth(), shadowElevation = 4.dp, shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    message?.let {
                        Text(
                            it,
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    results.forEachIndexed { index, place ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp))
                        ResultRow(index + 1, place, Geo.distance(near, place.point)) { pick(place) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(number: Int, place: Place, metres: Double, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The same number as on the pin.
        Box(Modifier.size(28.dp).background(Color(0xFFD93025), CircleShape), contentAlignment = Alignment.Center) {
            Text("$number", color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                place.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (place.address.isNotEmpty()) Text(
                place.address,
                color = muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(km(metres), color = muted, style = MaterialTheme.typography.labelMedium)
    }
}
