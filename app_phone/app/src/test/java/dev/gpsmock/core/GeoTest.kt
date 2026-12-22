package dev.gpsmock.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoTest {
    private val origin = GeoPoint(0.0, 0.0)
    private val east = GeoPoint(0.0, 0.01)
    private val metresPerDegree = Geo.distance(origin, GeoPoint(0.0, 1.0))

    @Test fun distanceToLineIsMeasuredToTheSegmentNotTheEnds() {
        val above = GeoPoint(0.001, 0.005)
        assertEquals(0.001 * metresPerDegree, Geo.distanceToLine(above, listOf(origin, east)), 1.0)
    }

    @Test fun distanceToLineBeyondAnEndIsMeasuredToThatEnd() {
        val past = GeoPoint(0.0, 0.011)
        assertEquals(Geo.distance(east, past), Geo.distanceToLine(past, listOf(origin, east)), 1.0)
    }

    @Test fun distanceToLineOnTheLineIsZero() {
        assertEquals(0.0, Geo.distanceToLine(GeoPoint(0.0, 0.004), listOf(origin, east)), 0.5)
    }

    @Test fun approachAngleTakesTheShortWayRound() {
        assertEquals(355.0, Geo.approachAngle(350.0, 10.0, 0.25), 1e-9)
        assertEquals(5.0, Geo.approachAngle(10.0, 350.0, 0.25), 1e-9)
        assertEquals(90.0, Geo.approachAngle(0.0, 90.0, 1.0), 1e-9)
    }
}
