package dev.gpsmock.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LegsTest {
    private fun p(x: Int) = GeoPoint(0.0, x / 1000.0)

    @Test fun findsTheLegThatWasDragged() {
        val waypoints = listOf(p(0), p(4), p(8))
        val path = (0..8).map(::p)
        assertEquals(1, insertionIndex(waypoints, path, 2))
        assertEquals(1, insertionIndex(waypoints, path, 3))
        assertEquals(2, insertionIndex(waypoints, path, 4))
        assertEquals(2, insertionIndex(waypoints, path, 7))
    }

    @Test fun tellsApartTheWayThereAndTheWayBack() {
        // Out to 4 and back over the same street.
        val waypoints = listOf(p(0), p(4), p(0))
        val path = listOf(0, 1, 2, 3, 4, 3, 2, 1, 0).map(::p)
        assertEquals(1, insertionIndex(waypoints, path, 1))
        assertEquals(2, insertionIndex(waypoints, path, 6))
    }

    @Test fun worksWithStraightLinesAndShortInputs() {
        val waypoints = listOf(p(0), p(5), p(9))
        assertEquals(1, insertionIndex(waypoints, waypoints, 0))
        assertEquals(2, insertionIndex(waypoints, waypoints, 1))
        assertEquals(1, insertionIndex(listOf(p(0)), listOf(p(0)), 0))
    }
}
