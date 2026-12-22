package dev.gpsmock.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import dev.gpsmock.core.Geo
import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.insertionIndex
import dev.gpsmock.data.OsmApi
import dev.gpsmock.watch.Area
import dev.gpsmock.watch.RoadLine
import dev.gpsmock.watch.WatchFeed
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.gestures.MoveGestureDetector
import org.maplibre.android.gestures.RotateGestureDetector
import org.maplibre.android.gestures.ShoveGestureDetector
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconPitchAlignment
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconRotate
import org.maplibre.android.style.layers.PropertyFactory.iconRotationAlignment
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.symbolPlacement
import org.maplibre.android.style.layers.PropertyFactory.symbolSpacing
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textAnchor
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textOffset
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.MultiPolygon
import org.maplibre.geojson.Polygon
import org.maplibre.geojson.Point
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max

/**
 * The OpenStreetMap view: tap adds a waypoint, dragging a waypoint moves it, tapping one removes it,
 * and dragging the route line pulls a new waypoint out of it.
 */
@SuppressLint("ClickableViewAccessibility")
class RouteMap(context: Context) {
    var onTap: (GeoPoint) -> Unit = {}
    var onPointMoved: (Int, GeoPoint) -> Unit = { _, _ -> }
    var onPointTapped: (Int) -> Unit = {}
    var onPointInserted: (Int, GeoPoint) -> Unit = { _, _ -> }
    /** A long press picks a place to act on, instead of adding a waypoint. */
    var onLongPress: (GeoPoint) -> Unit = {}
    /** The chosen place was dismissed by tapping the map. */
    var onSelectionCleared: () -> Unit = {}
    var editable = true

    /** Called when a gesture starts; returning true swallows the whole gesture. */
    var onTouchStart: () -> Boolean = { false }
    private var swallowing = false

    val view: MapView
    private var map: MapLibreMap? = null
    /**
     * The style that is loaded right now, or null while one is loading. Asked of the map each time: a copy
     * kept here would go stale when the map clears its style as the activity stops.
     */
    private val style: Style? get() = map?.style

    private var waypoints: List<GeoPoint> = emptyList()
    private var path: List<GeoPoint> = emptyList()
    private var position: GeoPoint? = null
    /** Where the marker is drawn right now; it glides towards [position]. */
    private var displayed: GeoPoint? = null
    private var glide: ValueAnimator? = null
    /** A finger is on the map, so the camera must not move under it. */
    private var touching = false
    /**
     * Drives like a navigation app: the map turns so the heading points up, tilts, and keeps the marker
     * in the lower part of the screen. Turned off, the map goes back to north up.
     */
    var navigating = false
        set(value) {
            if (field == value) return
            field = value
            if (value) enterNavigation() else leaveNavigation()
        }
    private var navPose = false
    private var keepView = false
    private var holdUntil = 0L
    private var shownBearing = 0.0
    private var lastFrame = 0L

    /** The map's heading and tilt, for the compass button. Not updated while navigating. */
    var cameraBearing by mutableStateOf(0.0)
        private set
    var cameraTilt by mutableStateOf(0.0)
        private set

    /** The finger moved the map while navigating. */
    var onUserPan: () -> Unit = {}
    /** The street the marker is on, while navigating. */
    var onStreet: (String?) -> Unit = {}
    private var covered: List<GeoPoint> = emptyList()
    private var alternatives: List<List<GeoPoint>> = emptyList()

    /** A tap that the map is not locked against: used to choose between ways when asking for directions. */
    var onMapTap: ((GeoPoint) -> Unit)? = null
    private var bearing: Float? = null
    private var simulated = false
    private var pins: List<Pair<GeoPoint, String>> = emptyList()
    private var onPick: (Int?) -> Unit = {}
    private var selection: Pair<GeoPoint, String>? = null

    private var dragIndex = -1
    private var dragged = false
    /** While a finger is on the route line: the touch-down event, and the path segment under it. */
    private var lineDown: MotionEvent? = null
    private var lineSegment = -1
    private var downX = 0f
    private var downY = 0f
    private val density = context.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val prefs = context.getSharedPreferences("map", Context.MODE_PRIVATE)

    var type = MapType.entries.firstOrNull { it.name == prefs.getString("type", null) } ?: MapType.DEFAULT
        private set

    init {
        MapLibre.getInstance(context)
        // Keep more tiles than the 50 MB default, so places already visited appear at once.
        OfflineManager.getInstance(context).setMaximumAmbientCacheSize(CACHE_BYTES, null)
        view = MapView(context)
        view.onCreate(null)
        view.getMapAsync { map ->
            this.map = map
            map.cameraPosition = CameraPosition.Builder()
                .target(
                    LatLng(
                        prefs.getFloat("lat", 10.7769f).toDouble(),
                        prefs.getFloat("lon", 106.7009f).toDouble(),
                    )
                )
                .zoom(prefs.getFloat("zoom", 13f).toDouble())
                .build()
            // The app has its own compass button, which appears like Google Maps' does.
            map.uiSettings.isCompassEnabled = false
            map.uiSettings.isRotateGesturesEnabled = true
            map.uiSettings.isTiltGesturesEnabled = true
            map.addOnCameraMoveListener { updateCompass() }
            map.addOnCameraIdleListener {
                updateCompass()
                publishForBrowsing()
            }
            map.addOnMoveListener(object : MapLibreMap.OnMoveListener {
                override fun onMoveBegin(detector: MoveGestureDetector) {
                    if (!navigating) return
                    // Leave the map as the user sees it instead of turning it back to north.
                    keepView = true
                    onUserPan()
                }
                override fun onMove(detector: MoveGestureDetector) {}
                override fun onMoveEnd(detector: MoveGestureDetector) {}
            })
            // As in Google Maps, turning or tilting the map by hand while guided stops it following the
            // heading, and the button for the phone's position brings the following back.
            map.addOnRotateListener(object : MapLibreMap.OnRotateListener {
                override fun onRotateBegin(detector: RotateGestureDetector) = leaveFollowing()
                override fun onRotate(detector: RotateGestureDetector) {}
                override fun onRotateEnd(detector: RotateGestureDetector) {}
            })
            map.addOnShoveListener(object : MapLibreMap.OnShoveListener {
                override fun onShoveBegin(detector: ShoveGestureDetector) = leaveFollowing()
                override fun onShove(detector: ShoveGestureDetector) {}
                override fun onShoveEnd(detector: ShoveGestureDetector) {}
            })
            // Keep the OpenStreetMap attribution above the bottom sheet and tab bar.
            val above = (170 * density).toInt()
            map.uiSettings.setLogoMargins((8 * density).toInt(), 0, 0, above)
            map.uiSettings.setAttributionMargins((100 * density).toInt(), 0, 0, above)
            map.addOnMapClickListener {
                tap(GeoPoint(it.latitude, it.longitude))
                true
            }
            map.addOnMapLongClickListener {
                onLongPress(GeoPoint(it.latitude, it.longitude))
                true
            }
            applyStyle(map)
        }
        view.setOnTouchListener { _, event -> handleDrag(event) }
    }

    fun show(type: MapType) {
        if (type == this.type) return
        this.type = type
        prefs.edit().putString("type", type.name).apply()
        map?.let(::applyStyle)
    }

    /** A new style starts empty, so the route layers are added again each time. */
    private fun applyStyle(map: MapLibreMap) {
        map.setStyle(type.style()) {
            addLayers(it)
            render()
        }
    }

    fun update(waypoints: List<GeoPoint>, path: List<GeoPoint>) {
        this.waypoints = waypoints
        this.path = path
        render()
    }

    /** The location marker: red while simulating, blue for the phone's real location. */
    fun showPosition(position: GeoPoint?, bearing: Float?, simulated: Boolean) {
        val from = displayed
        // Real fixes glide too while navigating; the phone's own marker outside navigation just jumps.
        val glides = (simulated || navigating) && this.simulated == simulated && from != null && position != null &&
            Geo.distance(from, position) < MAX_GLIDE_METRES
        this.position = position
        this.bearing = bearing
        this.simulated = simulated
        // While faking the location this is where the phone claims to be, which is what the watch shows.
        if (position != null) WatchFeed.setDevice(position, bearing)
        glide?.cancel()
        if (navigating && position != null) {
            queryStreet(position)
            queryRoadsForWatch(position)
        }
        if (!glides) {
            displayed = position
            renderPosition()
            if (simulated || navigating) centerOnMarker(SNAP)
            return
        }
        // Fixes arrive once a second. Moving the marker and the camera together between them keeps the
        // marker still on screen instead of jumping ahead and being chased by the camera.
        val to = position!!
        lastFrame = SystemClock.uptimeMillis()
        glide = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = GLIDE_MS
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                displayed = GeoPoint(from!!.lat + (to.lat - from.lat) * t, from.lon + (to.lon - from.lon) * t)
                renderPosition()
                val now = SystemClock.uptimeMillis()
                centerOnMarker(((now - lastFrame) / 1000.0).coerceAtMost(0.1))
                lastFrame = now
            }
            start()
        }
    }

    /** Keeps the camera on the marker while navigating; [seconds] since the last frame smooths the turning. */
    private fun centerOnMarker(seconds: Double) {
        val point = displayed ?: return
        val map = map ?: return
        if (!navigating || touching) return
        if (!navPose) return enterNavigation()
        if (SystemClock.uptimeMillis() < holdUntil) return
        bearing?.let { shownBearing = Geo.approachAngle(shownBearing, it.toDouble(), 1 - exp(-seconds / TURN_SECONDS)) }
        map.moveCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(map.cameraPosition).target(point.latLng()).bearing(shownBearing).build()
            )
        )
    }

    /** The user turned or tilted the map while it was following the heading. */
    private fun leaveFollowing() {
        if (!navigating) return
        // Leave the map as the user sees it instead of turning it back to north.
        keepView = true
        onUserPan()
    }

    private fun enterNavigation() {
        val map = map ?: return
        val target = displayed ?: position ?: return
        navPose = true
        shownBearing = bearing?.toDouble() ?: map.cameraPosition.bearing
        holdUntil = SystemClock.uptimeMillis() + ENTER_MS
        // The padding pushes the marker down to about 70% of the screen height, to show the road ahead.
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(target.latLng())
                    .bearing(shownBearing)
                    .tilt(NAV_TILT)
                    .zoom(max(map.cameraPosition.zoom, NAV_ZOOM))
                    .padding(0.0, view.height * 0.4, 0.0, 0.0)
                    .build()
            ),
            ENTER_MS.toInt(),
        )
    }

    private fun leaveNavigation() {
        navPose = false
        onStreet(null)
        val map = map ?: return
        map.uiSettings.isRotateGesturesEnabled = true
        map.uiSettings.isTiltGesturesEnabled = true
        if (keepView) keepView = false else resetView()
    }

    /** North up, flat, as when the map was opened; what the compass button does. */
    fun resetView() {
        val map = map ?: return
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(map.cameraPosition).bearing(0.0).tilt(0.0).padding(0.0, 0.0, 0.0, 0.0).build()
            ),
            500,
        )
    }

    /** The activity is stopping and the map drops its style, so nothing may be drawn until it is back. */
    fun pause() {
        glide?.cancel()
    }

    private fun updateCompass() {
        if (navigating) return
        val camera = map?.cameraPosition ?: return
        cameraBearing = camera.bearing
        cameraTilt = camera.tilt
    }

    /** The name of the road whose label is on screen and closest to [point], if one is near enough. */
    private fun queryStreet(point: GeoPoint) {
        val map = map ?: return
        val whole = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        var best: String? = null
        var nearest = STREET_METRES
        for (feature in map.queryRenderedFeatures(whole, "roads")) {
            val name = feature.getStringProperty("name") ?: continue
            val lines = when (val geometry = feature.geometry()) {
                is LineString -> listOf(geometry)
                is MultiLineString -> geometry.lineStrings()
                else -> continue
            }
            for (line in lines) {
                val distance = Geo.distanceToLine(point, line.coordinates().map { GeoPoint(it.latitude(), it.longitude()) })
                if (distance < nearest) {
                    nearest = distance
                    best = name
                }
            }
        }
        if (best != null) onStreet(best)
    }

    /**
     * Hands the roads, water and parks on screen to the watch, which cannot draw a map itself. Only runs
     * when the watch needs a fresh set, as the queries walk every feature in view.
     */
    private fun queryRoadsForWatch(point: GeoPoint) {
        if (!WatchFeed.wantsRoads(point, SystemClock.uptimeMillis())) return
        val (roads, areas, labels) = collectForWatch(point) ?: return
        if (roads.isNotEmpty() || areas.isNotEmpty()) WatchFeed.publishRoads(point, roads, areas, labels)
    }

    /** With no navigation, the watch shows the area the phone's map is looking at, to browse. */
    private fun publishForBrowsing() {
        val map = map ?: return
        if (navigating || map.cameraPosition.zoom < BROWSE_MIN_ZOOM) return
        val target = map.cameraPosition.target ?: return
        val centre = GeoPoint(target.latitude, target.longitude)
        val (roads, areas, labels) = collectForWatch(centre) ?: return
        if (roads.isNotEmpty() || areas.isNotEmpty()) WatchFeed.publishBrowse(centre, roads, areas, labels)
    }

    /**
     * Roads, parks, water and street names within the watch's range of [centre]. They are read from the
     * tiles the map has loaded, not from what is on screen, so the watch gets a wider area than the phone
     * shows and can be moved around without running out of map.
     */
    private fun collectForWatch(centre: GeoPoint): Triple<List<RoadLine>, List<Area>, List<RoadLine>>? {
        val source = map?.style?.getSourceAs<VectorSource>("names") ?: return null
        // The box round the centre, in degrees, that the watch can show.
        val dLat = Math.toDegrees(WatchFeed.RADIUS / 6_371_000.0)
        val dLon = dLat / cos(Math.toRadians(centre.lat))
        fun overlaps(points: List<GeoPoint>) =
            points.maxOf { it.lat } >= centre.lat - dLat && points.minOf { it.lat } <= centre.lat + dLat &&
                points.maxOf { it.lon } >= centre.lon - dLon && points.minOf { it.lon } <= centre.lon + dLon

        fun features(layer: String): List<Feature> = try {
            source.querySourceFeatures(arrayOf(layer), null)
        } catch (e: Exception) {
            emptyList()
        }

        fun lines(layer: String): List<Triple<String, String, List<GeoPoint>>> = features(layer).flatMap { feature ->
            val name = feature.getStringProperty("name").orEmpty()
            val kind = feature.getStringProperty("class").orEmpty()
            val parts = when (val geometry = feature.geometry()) {
                is LineString -> listOf(geometry)
                is MultiLineString -> geometry.lineStrings()
                else -> emptyList()
            }
            parts.mapNotNull { line ->
                val kept = ArrayList<GeoPoint>()
                for (c in line.coordinates()) {
                    val p = GeoPoint(c.latitude(), c.longitude())
                    // Points a few metres apart add nothing to a watch screen.
                    if (kept.isEmpty() || Geo.distance(kept.last(), p) >= ROAD_SPACING) kept.add(p)
                }
                if (kept.size >= 2 && overlaps(kept)) Triple(name, kind, kept) else null
            }
        }

        // The closest roads first, so that the cap drops the far ones. A road in two tiles is in both lists.
        val tiers = mapOf(
            "minor" to 0, "service" to 0, "secondary" to 1, "tertiary" to 1,
            "primary" to 2, "trunk" to 2, "motorway" to 2,
        )
        val seen = HashSet<String>()
        val found = ArrayList<Pair<Double, RoadLine>>()
        for ((_, kind, kept) in lines("transportation")) {
            val tier = tiers[kind] ?: continue
            if (!seen.add("$tier ${kept.first()} ${kept.last()} ${kept.size}")) continue
            found.add(Geo.distanceToLine(centre, kept) to RoadLine(tier, kept))
        }
        var points = 0
        val roads = ArrayList<RoadLine>()
        for ((_, road) in found.sortedBy { it.first }) {
            if (points + road.points.size > MAX_ROAD_POINTS) continue
            points += road.points.size
            roads.add(road)
        }

        val areas = ArrayList<Area>()
        var areaPoints = 0
        val ringsSeen = HashSet<String>()
        for ((kind, layer) in listOf(Area.GREEN to "landcover", Area.GREEN to "park", Area.WATER to "water")) {
            for (feature in features(layer)) {
                // Landcover also has farmland, ice and more; only grass and woods are drawn.
                if (layer == "landcover" && feature.getStringProperty("class") !in setOf("grass", "wood")) continue
                val polygons = when (val geometry = feature.geometry()) {
                    is Polygon -> listOf(geometry)
                    is MultiPolygon -> geometry.polygons()
                    else -> continue
                }
                for (polygon in polygons) {
                    val ring = ArrayList<GeoPoint>()
                    for (c in polygon.outer()?.coordinates().orEmpty()) {
                        val p = GeoPoint(c.latitude(), c.longitude())
                        if (ring.isEmpty() || Geo.distance(ring.last(), p) >= AREA_SPACING) ring.add(p)
                    }
                    if (ring.size < 3 || !overlaps(ring) || areaPoints + ring.size > MAX_AREA_POINTS) continue
                    if (!ringsSeen.add("$kind ${ring.first()} ${ring.size}")) continue
                    areaPoints += ring.size
                    areas.add(Area(kind, ring))
                }
            }
        }
        // Street names come from the layer of names.
        val labels = lines("transportation_name").filter { it.first.isNotEmpty() }
            .map { (name, kind, kept) -> RoadLine(tiers[kind] ?: 0, kept, name) }
        return Triple(roads, areas, labels)
    }

    /** Other ways to the same place, drawn grey under the chosen one. */
    fun showAlternatives(paths: List<List<GeoPoint>>) {
        alternatives = paths
        renderAlternatives()
    }

    /** Draws the part of the route already walked in grey, over the blue line. */
    fun showProgress(done: List<GeoPoint>) {
        covered = done
        renderProgress()
    }

    /**
     * Marks search results as (place, name). Several are numbered, and [onPick] gets the index of
     * the one tapped, or null for a tap elsewhere. A single one is named, and tapping it adds it.
     */
    fun showPins(results: List<Pair<GeoPoint, String>>, onPick: (Int?) -> Unit = {}) {
        pins = results
        this.onPick = onPick
        renderPins()
    }

    /** Marks the one place the user chose (null to remove it). It is dismissed by tapping the map. */
    fun showSelection(point: GeoPoint?, name: String = "") {
        selection = point?.let { it to name }
        renderPins()
    }

    private fun tap(point: GeoPoint) {
        val map = map ?: return
        if (selection != null) {
            showSelection(null)
            onSelectionCleared()
            return
        }
        val touch = map.projection.toScreenLocation(point.latLng())
        // The nearest pin whose head is under the finger; the tip of a pin is below its head.
        val hit = pins.indices.map { i ->
            val tip = map.projection.toScreenLocation(pins[i].first.latLng())
            i to hypot(tip.x - touch.x, tip.y - 24 * density - touch.y)
        }.filter { it.second <= 26 * density }.minByOrNull { it.second }?.first
        if (pins.size > 1) {
            onPick(hit)
            return
        }
        onMapTap?.let {
            it(point)
            return
        }
        if (!editable) return
        val marked = hit?.let { pins[it].first }
        showPins(emptyList())
        onTap(marked ?: point)
    }

    /** Shows the given search results together, in the part of the map below the result list. */
    fun fitResults(points: List<GeoPoint>) {
        if (points.distinct().size < 2) {
            points.firstOrNull()?.let { moveTo(it, 16.0) }
            return
        }
        val bounds = LatLngBounds.Builder().includes(points.map { it.latLng() }).build()
        val side = (48 * density).toInt()
        map?.animateCamera(
            CameraUpdateFactory.newLatLngBounds(bounds, side, (view.height * 0.55).toInt(), side, (view.height * 0.27).toInt())
        )
    }

    /** The middle of the area on screen. */
    fun center(): GeoPoint? = map?.cameraPosition?.target?.let { GeoPoint(it.latitude, it.longitude) }

    fun moveTo(point: GeoPoint, zoom: Double = 15.0) {
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(point.latLng(), zoom))
    }

    fun fit(points: List<GeoPoint>) {
        if (points.distinct().size < 2) {
            points.firstOrNull()?.let { moveTo(it) }
            return
        }
        val bounds = LatLngBounds.Builder().includes(points.map { it.latLng() }).build()
        // Leave room for the search bar on top and the control panel below.
        val side = (48 * density).toInt()
        map?.animateCamera(
            CameraUpdateFactory.newLatLngBounds(bounds, side, (view.height * 0.18).toInt(), side, (view.height * 0.42).toInt())
        )
    }

    fun saveCamera() {
        val camera = map?.cameraPosition ?: return
        val target = camera.target ?: return
        prefs.edit()
            .putFloat("lat", target.latitude.toFloat())
            .putFloat("lon", target.longitude.toFloat())
            .putFloat("zoom", camera.zoom.toFloat())
            .apply()
    }

    private fun handleDrag(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touching = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false
        }
        val map = map ?: return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) swallowing = onTouchStart()
        if (swallowing) return true
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            endLine()
            dragIndex = if (editable) hitTest(map, event.x, event.y) else -1
            dragged = false
            downX = event.x
            downY = event.y
            if (editable && dragIndex < 0) {
                lineSegment = hitLine(map, event.x, event.y)
                if (lineSegment >= 0) lineDown = MotionEvent.obtain(event)
            }
        }
        if (lineDown != null) return handleLineDrag(map, event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (dragIndex >= 0) {
                if (!dragged && hypot(event.x - downX, event.y - downY) > touchSlop) dragged = true
                if (dragged) {
                    waypoints = waypoints.toMutableList().also { it[dragIndex] = toGeo(map, event) }
                    renderPoints()
                }
            }
            MotionEvent.ACTION_UP -> if (dragIndex >= 0) {
                if (dragged) onPointMoved(dragIndex, toGeo(map, event)) else onPointTapped(dragIndex)
                dragIndex = -1
                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> if (dragIndex >= 0) {
                dragIndex = -1
                return true
            }
        }
        // Consuming the gesture keeps the map from panning while a waypoint is held.
        return dragIndex >= 0
    }

    private fun handleLineDrag(map: MapLibreMap, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!dragged && hypot(event.x - downX, event.y - downY) > touchSlop) dragged = true
                if (dragged) {
                    val index = insertionIndex(waypoints, path, lineSegment)
                    renderPoints(waypoints.toMutableList().also { it.add(index, toGeo(map, event)) })
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragged) onPointInserted(insertionIndex(waypoints, path, lineSegment), toGeo(map, event))
                else tap(toGeo(map, event))
                endLine()
            }
            MotionEvent.ACTION_CANCEL -> {
                endLine()
                renderPoints()
            }
            // A second finger means zooming, so give the gesture back to the map.
            MotionEvent.ACTION_POINTER_DOWN -> if (!dragged) {
                lineDown?.let(view::onTouchEvent)
                endLine()
                return false
            }
        }
        return true
    }

    private fun endLine() {
        lineDown?.recycle()
        lineDown = null
    }

    /** The path segment under the finger, or -1. */
    private fun hitLine(map: MapLibreMap, x: Float, y: Float): Int {
        if (waypoints.size < 2 || path.size < 2) return -1
        var best = -1
        var bestDistance = 16 * density
        var a = map.projection.toScreenLocation(path[0].latLng())
        for (i in 1 until path.size) {
            val b = map.projection.toScreenLocation(path[i].latLng())
            val dx = b.x - a.x
            val dy = b.y - a.y
            val length = dx * dx + dy * dy
            val t = if (length == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / length).coerceIn(0f, 1f)
            val d = hypot(a.x + t * dx - x, a.y + t * dy - y)
            if (d <= bestDistance) {
                best = i - 1
                bestDistance = d
            }
            a = b
        }
        return best
    }

    private fun toGeo(map: MapLibreMap, event: MotionEvent): GeoPoint {
        val latLng = map.projection.fromScreenLocation(PointF(event.x, event.y))
        return GeoPoint(latLng.latitude, latLng.longitude)
    }

    private fun hitTest(map: MapLibreMap, x: Float, y: Float): Int {
        var best = -1
        var bestDistance = 24 * density
        waypoints.forEachIndexed { i, p ->
            val screen = map.projection.toScreenLocation(p.latLng())
            val d = hypot(screen.x - x, screen.y - y)
            if (d <= bestDistance) {
                best = i
                bestDistance = d
            }
        }
        return best
    }

    /** Arrows on one-way streets, for the drawn maps. Placed under the street names. */
    private fun addOnewayArrows(style: Style) {
        style.addImage(ONEWAY, onewayBitmap(density))
        val oneway = Expression.get("oneway")
        style.addLayerBelow(
            SymbolLayer(ONEWAY, "names").apply {
                sourceLayer = "transportation"
                minZoom = 15f
                setFilter(Expression.any(Expression.eq(oneway, 1), Expression.eq(oneway, -1)))
                setProperties(
                    iconImage(ONEWAY), symbolPlacement(Property.SYMBOL_PLACEMENT_LINE), symbolSpacing(90f),
                    iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    // -1 means traffic runs against the direction the line is drawn in.
                    iconRotate(Expression.match(oneway, Expression.literal(0), Expression.stop(-1, 180))),
                )
            },
            "roads",
        )
    }

    private fun addLayers(style: Style) {
        if (type != MapType.SATELLITE) addOnewayArrows(style)
        style.addSource(GeoJsonSource(ALTS))
        style.addSource(GeoJsonSource(PATH))
        style.addSource(GeoJsonSource(DONE))
        style.addSource(GeoJsonSource(POINTS))
        style.addSource(GeoJsonSource(POSITION))
        style.addSource(GeoJsonSource(PINS))
        style.addLayer(
            LineLayer(ALTS, ALTS).withProperties(
                lineColor("#8FA0B4"), lineWidth(6f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        style.addLayer(
            LineLayer(PATH, PATH).withProperties(
                lineColor("#1565C0"), lineWidth(5f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        style.addLayer(
            LineLayer(DONE, DONE).withProperties(
                lineColor("#9AA7B5"), lineWidth(5f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
            )
        )
        style.addLayer(
            CircleLayer(POINTS, POINTS).withProperties(
                circleRadius(11f), circleColor("#1565C0"),
                circleStrokeColor("#FFFFFF"), circleStrokeWidth(2f),
            )
        )
        style.addLayer(
            SymbolLayer("labels", POINTS).withProperties(
                textField("{n}"), textFont(arrayOf("Noto Sans Regular")), textSize(12f),
                textColor("#FFFFFF"), textAllowOverlap(true), textIgnorePlacement(true),
            )
        )
        style.addImage(PIN, pinBitmap(density))
        for (n in 1..OsmApi.SEARCH_LIMIT) style.addImage("$PIN-$n", pinBitmap(density, n))
        style.addLayer(
            SymbolLayer(PINS, PINS).withProperties(
                iconImage("{icon}"), iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                iconAllowOverlap(true), iconIgnorePlacement(true),
                textField("{name}"), textFont(arrayOf("Noto Sans Regular")), textSize(14f),
                textAnchor(Property.TEXT_ANCHOR_TOP), textOffset(arrayOf(0f, 0.2f)),
                textColor("#B3261E"), textHaloColor("#FFFFFF"), textHaloWidth(2f),
                textAllowOverlap(true), textIgnorePlacement(true),
            )
        )
        for ((name, color) in listOf("real" to "#4285F4", "sim" to "#E53935")) {
            style.addImage(name, markerBitmap(density, Color.parseColor(color), arrow = false))
            style.addImage("$name-arrow", markerBitmap(density, Color.parseColor(color), arrow = true))
        }
        style.addLayer(
            SymbolLayer(POSITION, POSITION).withProperties(
                iconImage("{icon}"), iconRotate(Expression.get("bearing")),
                iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                // Upright on a tilted map, instead of lying flat on the ground.
                iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                iconAllowOverlap(true), iconIgnorePlacement(true),
            )
        )
    }

    private fun render() {
        val style = style ?: return
        val line = if (path.size < 2) FeatureCollection.fromFeatures(emptyList<Feature>())
        else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(path.map { it.point() })))
        style.getSourceAs<GeoJsonSource>(PATH)?.setGeoJson(line)
        renderPoints()
        renderPosition()
        renderPins()
        renderProgress()
        renderAlternatives()
    }

    private fun renderAlternatives() {
        val lines = alternatives.filter { it.size >= 2 }
            .map { Feature.fromGeometry(LineString.fromLngLats(it.map { p -> p.point() })) }
        style?.getSourceAs<GeoJsonSource>(ALTS)?.setGeoJson(FeatureCollection.fromFeatures(lines))
    }

    private fun renderProgress() {
        val line = if (covered.size < 2) FeatureCollection.fromFeatures(emptyList<Feature>())
        else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(covered.map { it.point() })))
        style?.getSourceAs<GeoJsonSource>(DONE)?.setGeoJson(line)
    }

    private fun renderPins() {
        selection?.let { (point, name) ->
            val feature = Feature.fromGeometry(point.point()).apply {
                addStringProperty("icon", PIN)
                addStringProperty("name", name)
            }
            style?.getSourceAs<GeoJsonSource>(PINS)?.setGeoJson(FeatureCollection.fromFeature(feature))
            return
        }
        // Last first, so that the nearest result is drawn on top.
        val features = pins.indices.reversed().map { i ->
            val (point, name) = pins[i]
            val single = pins.size == 1
            Feature.fromGeometry(point.point()).apply {
                addStringProperty("icon", if (single) PIN else "$PIN-${i + 1}")
                addStringProperty("name", if (single) name else "")
            }
        }
        style?.getSourceAs<GeoJsonSource>(PINS)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    private fun renderPosition() {
        val feature = (displayed ?: position)?.let {
            Feature.fromGeometry(it.point()).apply {
                val name = if (simulated) "sim" else "real"
                addStringProperty("icon", if (bearing == null) name else "$name-arrow")
                addNumberProperty("bearing", bearing ?: 0f)
            }
        }
        style?.getSourceAs<GeoJsonSource>(POSITION)?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(feature)))
    }

    private fun renderPoints(points: List<GeoPoint> = waypoints) {
        val features = points.mapIndexed { i, p ->
            Feature.fromGeometry(p.point()).apply { addStringProperty("n", (i + 1).toString()) }
        }
        style?.getSourceAs<GeoJsonSource>(POINTS)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    private fun GeoPoint.latLng() = LatLng(lat, lon)

    private fun GeoPoint.point() = Point.fromLngLat(lon, lat)

    private companion object {
        const val ONEWAY = "oneway"
        /** A little longer than the fix interval, so the glide never stops before the next fix. */
        const val GLIDE_MS = 1000L
        const val NAV_TILT = 55.0
        const val NAV_ZOOM = 17.0
        const val ENTER_MS = 700L
        /** How fast the map turns to a new heading; larger is slower and smoother. */
        const val TURN_SECONDS = 0.4
        /** Passed when a fix does not glide, so the heading is taken over at once. */
        const val SNAP = 100.0
        const val STREET_METRES = 30.0
        const val ROAD_SPACING = 10.0
        const val BROWSE_MIN_ZOOM = 14.5
        const val MAX_ROAD_POINTS = 1100
        const val AREA_SPACING = 12.0
        const val MAX_AREA_POINTS = 450
        const val MAX_GLIDE_METRES = 500.0
        const val CACHE_BYTES = 300L * 1024 * 1024
        const val PATH = "path"
        const val DONE = "path-done"
        const val ALTS = "path-alternatives"
        const val POINTS = "points"
        const val POSITION = "position"
        const val PIN = "pin"
        const val PINS = "pins"
    }
}
