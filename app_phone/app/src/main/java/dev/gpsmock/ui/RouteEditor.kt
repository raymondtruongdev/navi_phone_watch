package dev.gpsmock.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.Maneuver
import dev.gpsmock.data.OsmApi
import dev.gpsmock.data.Profile
import dev.gpsmock.data.RouteStore
import dev.gpsmock.data.SavedRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The route being edited. [path] is what gets drawn and driven; [waypoints] are what the user tapped. */
class RouteEditor(val store: RouteStore) {
    var waypoints by mutableStateOf(store.draft()?.waypoints ?: emptyList())
        private set
    var followRoads by mutableStateOf(store.draft()?.followRoads ?: true)
        private set
    var path by mutableStateOf(waypoints)
        private set
    /** The turns along [path]; empty for a straight line, which has none. */
    var maneuvers by mutableStateOf(emptyList<Maneuver>())
        private set
    var profile by mutableStateOf(store.draft()?.profile ?: Profile.FOOT)
        private set
    var routing by mutableStateOf(false)
        private set
    var routingError by mutableStateOf<String?>(null)
        private set
    var showMockHelp by mutableStateOf(false)
    /** Bumped on every edit, so the path is refetched even if the points end up identical. */
    var revision by mutableStateOf(0)
        private set
    private var history by mutableStateOf(emptyList<List<GeoPoint>>())

    val canUndo get() = history.isNotEmpty()

    /** False while the drawn path does not yet match the waypoints. */
    var pathReady by mutableStateOf(!followRoads || waypoints.size < 2)
        private set

    fun add(point: GeoPoint) = change(waypoints + point)

    /** Throws away the points drawn so far and starts a route at [point]. */
    fun startAt(point: GeoPoint) = change(listOf(point))

    fun insert(index: Int, point: GeoPoint) =
        change(waypoints.toMutableList().also { it.add(index, point) })

    fun move(index: Int, point: GeoPoint) = change(waypoints.toMutableList().also { it[index] = point })

    fun remove(index: Int) = change(waypoints.filterIndexed { i, _ -> i != index })

    fun clear() = change(emptyList())

    fun undo() {
        val previous = history.lastOrNull() ?: return
        history = history.dropLast(1)
        set(previous)
    }

    fun toggleFollowRoads(enabled: Boolean) {
        followRoads = enabled
        set(waypoints)
    }

    fun selectProfile(value: Profile) {
        profile = value
        saveDraft()
    }

    fun load(route: SavedRoute) {
        history = history + listOf(waypoints)
        followRoads = route.followRoads
        profile = route.profile
        set(route.waypoints)
    }

    private fun change(points: List<GeoPoint>) {
        history = (history + listOf(waypoints)).takeLast(50)
        set(points)
    }

    private fun set(points: List<GeoPoint>) {
        waypoints = points
        // Straight lines until the road path arrives.
        path = points
        maneuvers = emptyList()
        pathReady = !followRoads || points.size < 2
        routingError = null
        revision++
        saveDraft()
    }

    private fun saveDraft() = store.saveDraft(SavedRoute("", waypoints, followRoads, profile))

    /** Fetches the road path; the caller cancels it when the inputs change. */
    suspend fun refreshPath() {
        if (!followRoads || waypoints.size < 2) {
            path = waypoints
            maneuvers = emptyList()
            pathReady = true
            return
        }
        val points = waypoints
        val travel = profile
        pathReady = false
        routing = true
        routingError = null
        try {
            val found = withContext(Dispatchers.IO) { OsmApi.routes(points, travel).first() }
            path = found.path
            maneuvers = found.maneuvers
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            path = points
            maneuvers = emptyList()
            routingError = "Không tìm được đường (${e.message}), đang dùng đường thẳng"
        } finally {
            routing = false
        }
        pathReady = true
    }
}
