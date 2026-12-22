package dev.gpsmock.core

import kotlin.math.max

enum class Turn { DEPART, STRAIGHT, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT, UTURN, ROUNDABOUT, ARRIVE }

/** One instruction of a route: do [turn] at [point], onto [street], which is [along] metres from the start. */
data class Maneuver(
    val turn: Turn,
    val street: String,
    val point: GeoPoint,
    /** For a roundabout, which exit to take; 0 when unknown. */
    val exit: Int = 0,
    val along: Double = 0.0,
)

/** A way to get somewhere: the line to draw, what to do along it, and how long and far it is. */
data class RouteOption(
    val path: List<GeoPoint>,
    val maneuvers: List<Maneuver>,
    val distance: Double,
    val duration: Double,
)

fun Maneuver.instruction(): String {
    val onto = if (street.isEmpty()) "" else " vào $street"
    return when (turn) {
        Turn.DEPART -> if (street.isEmpty()) "Bắt đầu" else "Đi theo $street"
        Turn.STRAIGHT -> if (street.isEmpty()) "Đi thẳng" else "Đi thẳng trên $street"
        Turn.LEFT -> "Rẽ trái$onto"
        Turn.RIGHT -> "Rẽ phải$onto"
        Turn.SLIGHT_LEFT -> "Chếch sang trái$onto"
        Turn.SLIGHT_RIGHT -> "Chếch sang phải$onto"
        Turn.SHARP_LEFT -> "Rẽ gấp sang trái$onto"
        Turn.SHARP_RIGHT -> "Rẽ gấp sang phải$onto"
        Turn.UTURN -> "Quay đầu"
        Turn.ROUNDABOUT -> (if (exit > 0) "Vào vòng xuyến, ra lối thứ $exit" else "Vào vòng xuyến") +
            if (street.isEmpty()) "" else " vào $street"
        Turn.ARRIVE -> "Đã đến nơi"
    }
}

/** What to do next, and how far away it is. */
data class Guidance(val next: Maneuver?, val metresToNext: Double)

fun guidanceAt(maneuvers: List<Maneuver>, along: Double): Guidance {
    // One just passed still counts for a few metres, so GPS noise does not flip the banner back and forth.
    val next = maneuvers.firstOrNull { it.turn != Turn.DEPART && it.along >= along - PASSED }
    return Guidance(next, max(0.0, (next?.along ?: along) - along))
}

private const val PASSED = 3.0

/** A distance for a banner: whole tens of metres, then kilometres with a decimal. */
fun distanceLabel(metres: Double): String =
    if (metres < 1000) "${Math.round(metres / 10) * 10} m" else String.format(java.util.Locale.US, "%.1f km", metres / 1000)

/** Fills in how far along [path] each maneuver is, going through them in order. */
fun placeManeuvers(path: List<GeoPoint>, raw: List<Maneuver>): List<Maneuver> {
    if (path.size < 2) return raw
    val route = Route(path)
    var from = 0.0
    return raw.map { m ->
        val along = if (m.turn == Turn.ARRIVE) route.length else route.project(m.point, from = from).along
        from = max(from, along)
        m.copy(along = along)
    }
}

/**
 * Follows a traveller along [option]: how far they have got, whether they have left the route, and whether
 * they have arrived.
 */
class Tracker(private val option: RouteOption) {
    private val route = Route(option.path)
    private var offRouteFixes = 0

    val length get() = route.length

    var along = 0.0
        private set

    data class Progress(val along: Double, val offset: Double, val offRoute: Boolean, val arrived: Boolean)

    fun update(p: GeoPoint): Progress {
        // Looking only near the last position keeps a route that passes the same place twice from jumping.
        val local = route.project(p, from = along - BACK, to = along + AHEAD)
        var best = local
        if (local.offset > NEAR) {
            val anywhere = route.project(p)
            if (anywhere.offset < local.offset) best = anywhere
        }
        if (best.offset <= NEAR) {
            along = if (best === local) max(along, best.along) else best.along
            offRouteFixes = 0
        } else {
            offRouteFixes++
        }
        return Progress(along, best.offset, offRouteFixes >= OFF_FIXES, length - along <= ARRIVE)
    }

    private companion object {
        const val BACK = 50.0
        const val AHEAD = 500.0
        /** Further than this from the line is off the route. */
        const val NEAR = 40.0
        /** Fixes in a row off the route before it counts; one wild fix is not leaving it. */
        const val OFF_FIXES = 3
        const val ARRIVE = 25.0
    }
}
