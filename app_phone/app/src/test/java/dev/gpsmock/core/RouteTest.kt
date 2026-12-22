package dev.gpsmock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteTest {
    private val a = GeoPoint(0.0, 0.0)
    private val b = GeoPoint(0.0, 0.01)
    private val c = GeoPoint(0.01, 0.01)
    private val route = Route(listOf(a, b, c))
    private val leg = Geo.distance(a, b)

    @Test fun distanceAndBearing() {
        assertEquals(1111.95, leg, 0.5)
        assertEquals(90.0, Geo.bearing(a, b), 0.01)
        assertEquals(0.0, Geo.bearing(b, c), 0.01)
    }

    @Test fun interpolatesAlongLegs() {
        val first = route.positionAt(leg / 2, RepeatMode.ONCE)
        assertEquals(0.005, first.point.lon, 1e-6)
        assertEquals(90.0, first.bearing, 0.01)
        val second = route.positionAt(leg * 1.5, RepeatMode.ONCE)
        assertEquals(0.005, second.point.lat, 1e-6)
        assertEquals(0.0, second.bearing, 0.01)
    }

    @Test fun onceStopsAtTheEnd() {
        assertFalse(route.positionAt(route.length - 1, RepeatMode.ONCE).finished)
        val end = route.positionAt(route.length + 500, RepeatMode.ONCE)
        assertTrue(end.finished)
        assertEquals(c.lat, end.point.lat, 1e-9)
    }

    @Test fun loopRestarts() {
        val p = route.positionAt(route.length + leg / 2, RepeatMode.LOOP)
        assertEquals(0.005, p.point.lon, 1e-6)
    }

    @Test fun roundTripComesBackFacingTheOtherWay() {
        val p = route.positionAt(2 * route.length - leg / 2, RepeatMode.ROUND_TRIP)
        assertEquals(0.005, p.point.lon, 1e-6)
        assertEquals(270.0, p.bearing, 0.01)
    }

    @Test fun singleAndDuplicatePoints() {
        assertEquals(0.0, Route(listOf(a)).length, 0.0)
        assertEquals(a, Route(listOf(a, a)).positionAt(10.0, RepeatMode.LOOP).point)
        assertEquals(leg, Route(listOf(a, a, b, b)).length, 1e-6)
    }

    @Test fun offsetMovesByMetres() {
        assertEquals(5.0, Geo.distance(a, Geo.offset(a, 3.0, 4.0)), 0.01)
    }

    @Test fun coveredEndsAtTheTravellersPosition() {
        assertEquals(emptyList<GeoPoint>(), route.covered(0.0))
        val half = route.covered(leg / 2)
        assertEquals(listOf(a, GeoPoint(0.0, 0.005)), half.map { GeoPoint(it.lat, Math.round(it.lon * 1e6) / 1e6) })
        val past = route.covered(leg * 1.5)
        assertEquals(3, past.size)
        assertEquals(0.005, past.last().lat, 1e-6)
        assertEquals(listOf(a, b, c), route.covered(route.length + 100))
    }
}
