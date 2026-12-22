package dev.gpsmock.watch

import dev.gpsmock.core.Geo
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.Maneuver
import dev.gpsmock.core.RepeatMode
import dev.gpsmock.core.Turn
import dev.gpsmock.core.guidanceAt
import dev.gpsmock.nav.Nav
import dev.gpsmock.nav.NavStatus
import dev.gpsmock.sim.Sim
import dev.gpsmock.sim.Status
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A road near the traveller, as drawn on the watch. [tier] 0 is a small street, 2 a main road. */
class RoadLine(val tier: Int, val points: List<GeoPoint>, val name: String = "")

/** A park or a stretch of water, as the outline of a filled shape. */
class Area(val kind: Int, val ring: List<GeoPoint>) {
    companion object {
        const val GREEN = 0
        const val WATER = 1
    }
}

/**
 * What the watch is told. The watch cannot draw a real map, so it is sent two small things:
 *
 *  - `/state`, every second or so: where the traveller is, the next turn, speed and arrival time. The
 *    position is in metres from the map's anchor, so it stays small.
 *  - `/map`, only when its `mid` changes: the roads and the route in metres east and north of the anchor.
 *    The watch turns and scales them to fit its screen.
 *
 * Everything is computed from the same shared state that drives the phone's own screen ([Nav] and [Sim]).
 */
object WatchFeed {
    private data class Source(
        val status: String,
        val path: List<GeoPoint>,
        val maneuvers: List<Maneuver>,
        val position: GeoPoint,
        val bearing: Float,
        val along: Double,
        val total: Double,
        val duration: Double,
        val speedKmh: Double,
        val simulated: Boolean,
    )

    private var anchor: GeoPoint? = null
    private var mapId = 0
    private var routeKey: List<GeoPoint>? = null
    private var roads: List<RoadLine> = emptyList()
    private var areas: List<Area> = emptyList()
    private var labels: List<RoadLine> = emptyList()
    private var lastRoadAsk = 0L
    private var lastSource: Source? = null
    /** True once the phone's map has been published for browsing, with or without a route. */
    private var browse = false
    private var device: GeoPoint? = null
    /** The course from the last few metres moved, and when; the compass is used when standing still. */
    private var course: Float? = null
    private var courseAt = 0L
    private var coursePoint: GeoPoint? = null
    private var compass: Float? = null

    private fun source(): Source? {
        val nav = Nav.state.value
        val option = nav.option
        val here = nav.position
        if (nav.status != NavStatus.IDLE && option != null && here != null) {
            val status = when (nav.status) {
                NavStatus.REROUTING -> "reroute"
                NavStatus.ARRIVED -> "arrived"
                else -> "nav"
            }
            return Source(
                status, option.path, option.maneuvers, here, nav.bearing ?: 0f, nav.along,
                option.distance, option.duration, nav.speed * 3.6, false,
            )
        }
        val sim = Sim.state.value
        val there = sim.position
        if (sim.status != Status.IDLE && there != null && Sim.path.size > 1) {
            val settings = Sim.settings.value
            val total = sim.routeLength
            val along = if (settings.repeat == RepeatMode.LOOP && total > 0) sim.travelled % total else sim.travelled
            val mps = (settings.speedKmh / 3.6).coerceAtLeast(0.1)
            return Source(
                if (sim.status == Status.ARRIVED) "arrived" else "nav",
                Sim.path,
                if (settings.repeat == RepeatMode.ROUND_TRIP) emptyList() else Sim.maneuvers,
                there, sim.bearing, along, total, total / mps,
                if (sim.status == Status.PAUSED) 0.0 else settings.speedKmh, true,
            )
        }
        return null
    }

    /** Called by the map when it has a fresh look at the roads around [around]. */
    @Synchronized
    fun publishRoads(around: GeoPoint, lines: List<RoadLine>, shapes: List<Area>, named: List<RoadLine>) {
        anchor = around
        roads = lines
        areas = shapes
        labels = named
        mapId++
    }

    /** The phone's own position, shown on the watch when browsing. */
    @Synchronized
    fun setDevice(position: GeoPoint?, bearing: Float?) {
        device = position
        if (position == null) return
        val before = coursePoint
        if (before == null) coursePoint = position
        else if (Geo.distance(before, position) >= COURSE_METRES) {
            // Moving: the way the last few metres went is the way the phone is heading.
            course = (bearing ?: Geo.bearing(before, position).toFloat())
            courseAt = System.currentTimeMillis()
            coursePoint = position
        }
    }

    @Synchronized
    fun setCompass(degrees: Float) {
        compass = degrees
    }

    /** Where the phone is heading: its course while moving, otherwise where it points; null if unknown. */
    private fun heading(): Float? =
        if (course != null && System.currentTimeMillis() - courseAt < COURSE_FRESH_MS) course else compass ?: course

    /** The map the phone is looking at, for the watch to browse while nothing is being navigated. */
    @Synchronized
    fun publishBrowse(around: GeoPoint, lines: List<RoadLine>, shapes: List<Area>, named: List<RoadLine>) {
        if (source() != null) return
        anchor = around
        roads = lines
        areas = shapes
        labels = named
        browse = true
        mapId++
    }

    /** The map asks this before the costly query of roads, so it is only done when the watch needs them. */
    @Synchronized
    fun wantsRoads(position: GeoPoint, now: Long): Boolean {
        if (lastSource == null && source() == null) return false
        if (now - lastRoadAsk < ROAD_RETRY_MS) return false
        val a = anchor
        val wants = a == null || roads.isEmpty() || Geo.distance(a, position) > ROAD_REFRESH_METRES
        if (wants) lastRoadAsk = now
        return wants
    }

    @Synchronized
    fun stateJson(): String {
        val s = source()
        lastSource = s
        val at0 = anchor
        if (s == null) {
            if (!browse || at0 == null) return JSONObject().put("v", 1).put("st", "idle").toString()
            val json = JSONObject().put("v", 1).put("st", "browse").put("mid", mapId).put("sim", false)
            device?.let {
                val (x, y) = local(at0, it)
                json.put("x", round1(x)).put("y", round1(y)).put("lat", it.lat).put("lon", it.lon)
                heading()?.let { b -> json.put("b", b.roundToInt() % 360) }
            }
            return json.toString()
        }

        // A new route, or a long way from where the roads were taken: start a new map around here.
        val a = anchor
        if (a == null || routeKey !== s.path || Geo.distance(a, s.position) > REANCHOR_METRES) {
            if (routeKey !== s.path) {
                roads = emptyList()
                areas = emptyList()
                labels = emptyList()
            }
            anchor = s.position
            routeKey = s.path
            mapId++
        }
        val at = anchor!!
        val (x, y) = local(at, s.position)
        val guidance = guidanceAt(s.maneuvers, s.along)
        val next = guidance.next
        val left = (s.total - s.along).coerceAtLeast(0.0)
        val seconds = if (s.total > 0) s.duration * left / s.total else 0.0
        val eta = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + (seconds * 1000).toLong()))
        val json = JSONObject()
            .put("v", 1)
            .put("st", s.status)
            .put("mid", mapId)
            .put("x", round1(x)).put("y", round1(y))
            // Where the phone is exactly, so that the watch can place it on whichever map it holds.
            .put("lat", s.position.lat).put("lon", s.position.lon)
            .put("b", s.bearing.roundToInt())
            .put("spd", s.speedKmh.roundToInt())
            .put("rem", left.roundToInt())
            .put("min", (seconds / 60).roundToInt())
            .put("eta", eta)
            .put("sim", s.simulated)
        if (next != null) {
            json.put("tn", next.turn.code()).put("d", guidance.metresToNext.roundToInt()).put("str", next.street)
            if (next.turn == Turn.ROUNDABOUT) json.put("ex", next.exit)
            // The turn after, shown small as "Then ..." when it comes soon after this one.
            val after = s.maneuvers.firstOrNull { it.along > next.along && it.turn != Turn.DEPART }
            if (after != null && after.along - next.along < THEN_METRES) {
                json.put("tn2", after.turn.code()).put("str2", after.street)
            }
        }
        return json.toString()
    }

    @Synchronized
    fun mapJson(): String {
        val json = JSONObject().put("v", 1).put("mid", mapId)
        val a = anchor
        val s = lastSource
        if (a == null) return json.put("roads", JSONArray()).put("route", JSONArray()).put("areas", JSONArray()).toString()


        json.put("lat", a.lat).put("lon", a.lon)
        val route = JSONArray()
        var run = JSONArray()
        var last: Pair<Double, Double>? = null
        fun flush() {
            if (run.length() >= 4) route.put(run)
            run = JSONArray()
            last = null
        }
        for (p in s?.path.orEmpty()) {
            val (x, y) = local(a, p)
            if (abs(x) > RADIUS || abs(y) > RADIUS) { flush(); continue }
            val l = last
            if (l != null && abs(l.first - x) + abs(l.second - y) < ROUTE_SPACING) continue
            run.put(x.roundToInt()).put(y.roundToInt())
            last = x to y
        }
        flush()

        val out = JSONArray()
        for (road in roads) {
            val run2 = JSONArray().put(road.tier)
            var n = 0
            for (p in road.points) {
                val (x, y) = local(a, p)
                run2.put(x.roundToInt()).put(y.roundToInt())
                n++
            }
            if (n >= 2) out.put(run2)
        }
        // The named roads, nearest the middle of the map first, as lines with their tier: tier, name, x, y,
        // x, y... The watch finds the part of each that is on screen at the zoom it is at and puts the name
        // there, so that zooming in shows the names of the streets close by.
        val names = JSONArray()
        var namedPoints = 0
        val seenNames = HashSet<String>()
        for (road in labels.sortedBy { Geo.distanceToLine(a, it.points) }) {
            if (road.name.isEmpty() || road.points.size < 2) continue
            if (namedPoints + road.points.size > MAX_NAMED_POINTS) continue
            if (!seenNames.add("${road.name} ${road.points.first()} ${road.points.size}")) continue
            val run = JSONArray().put(road.tier).put(road.name)
            for (p in road.points) {
                val (x, y) = local(a, p)
                run.put(x.roundToInt()).put(y.roundToInt())
            }
            names.put(run)
            namedPoints += road.points.size
        }

        val shapes = JSONArray()
        for (area in areas) {
            val ring = JSONArray().put(area.kind)
            for (p in area.ring) {
                val (x, y) = local(a, p)
                // Far corners of a big park are pulled in; the watch cannot show them anyway.
                ring.put(x.coerceIn(-CLAMP, CLAMP).roundToInt()).put(y.coerceIn(-CLAMP, CLAMP).roundToInt())
            }
            shapes.put(ring)
        }
        return json.put("route", route).put("roads", out).put("areas", shapes).put("names", names).toString()
    }

    /** Metres east and north of [from]. */
    private fun local(from: GeoPoint, to: GeoPoint): Pair<Double, Double> {
        val perDegree = Math.toRadians(1.0) * EARTH_RADIUS
        return (to.lon - from.lon) * perDegree * cos(Math.toRadians(from.lat)) to (to.lat - from.lat) * perDegree
    }

    private fun round1(v: Double) = Math.round(v * 10) / 10.0

    private fun Turn.code() = when (this) {
        Turn.DEPART -> "depart"
        Turn.STRAIGHT -> "straight"
        Turn.SLIGHT_LEFT -> "slight_left"
        Turn.LEFT -> "left"
        Turn.SHARP_LEFT -> "sharp_left"
        Turn.SLIGHT_RIGHT -> "slight_right"
        Turn.RIGHT -> "right"
        Turn.SHARP_RIGHT -> "sharp_right"
        Turn.UTURN -> "uturn"
        Turn.ROUNDABOUT -> "roundabout"
        Turn.ARRIVE -> "arrive"
    }

    private const val EARTH_RADIUS = 6_371_000.0
    /** Roads and route further than this from the anchor are left out. */
    const val RADIUS = 600.0
    private const val CLAMP = 1500.0
    private const val COURSE_METRES = 4.0
    private const val COURSE_FRESH_MS = 8_000L
    private const val MAX_NAMED_POINTS = 700
    private const val ROUTE_SPACING = 8.0
    private const val THEN_METRES = 300.0
    private const val ROAD_RETRY_MS = 3_000L
    private const val ROAD_REFRESH_METRES = 120.0
    private const val REANCHOR_METRES = 250.0
}
