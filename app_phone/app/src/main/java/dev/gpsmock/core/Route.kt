package dev.gpsmock.core

import kotlin.math.cos
import kotlin.math.hypot

enum class RepeatMode { ONCE, LOOP, ROUND_TRIP }

data class Position(val point: GeoPoint, val bearing: Double, val finished: Boolean)

/** A polyline that can be sampled by the distance travelled along it. */
class Route(points: List<GeoPoint>) {
    // Repeated points have no direction, so they are dropped.
    private val points = points.filterIndexed { i, p -> i == 0 || Geo.distance(points[i - 1], p) > 0.01 }
    private val cumulative: DoubleArray

    init {
        require(this.points.isNotEmpty()) { "A route needs at least one point" }
        cumulative = DoubleArray(this.points.size)
        for (i in 1 until this.points.size) {
            cumulative[i] = cumulative[i - 1] + Geo.distance(this.points[i - 1], this.points[i])
        }
    }

    val length: Double get() = cumulative.last()

    /** Where a traveller is after covering [travelled] metres. */
    fun positionAt(travelled: Double, mode: RepeatMode): Position {
        if (length == 0.0) return Position(points.first(), 0.0, mode == RepeatMode.ONCE)
        val d = travelled.coerceAtLeast(0.0)
        return when (mode) {
            RepeatMode.ONCE -> sample(d.coerceAtMost(length), false, d >= length)
            // LOOP jumps back to the start when the end is reached.
            RepeatMode.LOOP -> sample(d % length, false, false)
            RepeatMode.ROUND_TRIP -> {
                val phase = d % (2 * length)
                if (phase <= length) sample(phase, false, false)
                else sample(2 * length - phase, true, false)
            }
        }
    }

    /** Where a point lies along the route ([along], in metres) and how far off it is ([offset], in metres). */
    data class Projection(val along: Double, val offset: Double)

    /** The closest place on the route to [p], looking only at the part from [from] to [to] metres along. */
    fun project(p: GeoPoint, from: Double = 0.0, to: Double = length): Projection {
        val metresPerDegree = Math.toRadians(1.0) * 6_371_000.0
        val scaleX = cos(Math.toRadians(p.lat)) * metresPerDegree
        var best = Projection(from.coerceIn(0.0, length), Double.MAX_VALUE)
        for (i in 1..points.lastIndex) {
            if (cumulative[i] < from || cumulative[i - 1] > to) continue
            val ax = (points[i - 1].lon - p.lon) * scaleX
            val ay = (points[i - 1].lat - p.lat) * metresPerDegree
            val dx = (points[i].lon - points[i - 1].lon) * scaleX
            val dy = (points[i].lat - points[i - 1].lat) * metresPerDegree
            val lengthSquared = dx * dx + dy * dy
            val t = if (lengthSquared == 0.0) 0.0 else ((-ax * dx - ay * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val offset = hypot(ax + t * dx, ay + t * dy)
            if (offset < best.offset) {
                best = Projection(cumulative[i - 1] + t * (cumulative[i] - cumulative[i - 1]), offset)
            }
        }
        return best
    }

    /** The stretch behind a traveller who has covered [travelled] metres, ending at their position. */
    fun covered(travelled: Double): List<GeoPoint> {
        val d = travelled.coerceIn(0.0, length)
        if (d <= 0.0) return emptyList()
        return points.subList(0, cumulative.count { it < d }) + sample(d, false, false).point
    }

    private fun sample(d: Double, backwards: Boolean, finished: Boolean): Position {
        val found = cumulative.binarySearch(d)
        val end = (if (found >= 0) found else -found - 1).coerceIn(1, points.lastIndex)
        val a = points[end - 1]
        val b = points[end]
        val t = ((d - cumulative[end - 1]) / (cumulative[end] - cumulative[end - 1])).coerceIn(0.0, 1.0)
        val point = GeoPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
        val bearing = if (backwards) Geo.bearing(b, a) else Geo.bearing(a, b)
        return Position(point, bearing, finished)
    }
}
