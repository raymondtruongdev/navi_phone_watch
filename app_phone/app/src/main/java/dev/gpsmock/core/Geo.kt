package dev.gpsmock.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

object Geo {
    private const val EARTH_RADIUS = 6_371_000.0

    /** Great-circle distance in metres. */
    fun distance(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).let { it * it } +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).let { it * it }
        return 2 * EARTH_RADIUS * asin(min(1.0, sqrt(h)))
    }

    /** Initial bearing from [a] to [b], degrees clockwise from north in [0, 360). */
    fun bearing(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** Shortest distance in metres from [p] to the polyline [line]; fine for the short spans of a map tile. */
    fun distanceToLine(p: GeoPoint, line: List<GeoPoint>): Double {
        if (line.isEmpty()) return Double.MAX_VALUE
        val metresPerDegree = Math.toRadians(1.0) * EARTH_RADIUS
        val scaleX = cos(Math.toRadians(p.lat)) * metresPerDegree
        fun x(q: GeoPoint) = (q.lon - p.lon) * scaleX
        fun y(q: GeoPoint) = (q.lat - p.lat) * metresPerDegree
        if (line.size == 1) return hypot(x(line[0]), y(line[0]))
        var best = Double.MAX_VALUE
        for (i in 1 until line.size) {
            val ax = x(line[i - 1])
            val ay = y(line[i - 1])
            val dx = x(line[i]) - ax
            val dy = y(line[i]) - ay
            val lengthSquared = dx * dx + dy * dy
            // How far along the segment the closest point lies, from 0 to 1.
            val t = if (lengthSquared == 0.0) 0.0 else ((-ax * dx - ay * dy) / lengthSquared).coerceIn(0.0, 1.0)
            best = min(best, hypot(ax + t * dx, ay + t * dy))
        }
        return best
    }

    /** Turns [current] towards [target] by [fraction] of the way, the short way round the circle. */
    fun approachAngle(current: Double, target: Double, fraction: Double): Double {
        val difference = ((target - current + 540) % 360) - 180
        return (current + difference * fraction + 360) % 360
    }

    /** Moves [p] by the given metres; good enough for the few metres of GPS noise. */
    fun offset(p: GeoPoint, north: Double, east: Double) = GeoPoint(
        p.lat + Math.toDegrees(north / EARTH_RADIUS),
        p.lon + Math.toDegrees(east / (EARTH_RADIUS * cos(Math.toRadians(p.lat)))),
    )
}
