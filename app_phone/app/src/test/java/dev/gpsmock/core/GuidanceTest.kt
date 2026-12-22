package dev.gpsmock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceTest {
    private val a = GeoPoint(0.0, 0.0)
    private val b = GeoPoint(0.0, 0.01)
    private val c = GeoPoint(0.01, 0.01)
    private val leg = Geo.distance(a, b)
    private val path = listOf(a, b, c)

    private fun option(vararg maneuvers: Maneuver) = RouteOption(path, placeManeuvers(path, maneuvers.toList()), 2 * leg, 300.0)

    @Test fun projectFindsTheDistanceAlongAndTheOffset() {
        val route = Route(path)
        val on = route.project(GeoPoint(0.0, 0.005))
        assertEquals(leg / 2, on.along, 1.0)
        assertEquals(0.0, on.offset, 0.5)
        val beside = route.project(GeoPoint(0.0005, 0.005))
        assertEquals(leg / 2, beside.along, 1.0)
        assertEquals(55.6, beside.offset, 1.0)
        val onSecondLeg = route.project(GeoPoint(0.005, 0.01))
        assertEquals(leg * 1.5, onSecondLeg.along, 1.0)
    }

    @Test fun projectRespectsTheWindow() {
        val back = Route(listOf(a, b, a))
        // The same place lies on both legs; only the window says which one is meant.
        assertEquals(leg / 2, back.project(GeoPoint(0.0, 0.005), to = leg).along, 1.0)
        assertEquals(leg * 1.5, back.project(GeoPoint(0.0, 0.005), from = leg + 10).along, 1.0)
    }

    @Test fun maneuversAreSpacedAlongTheRoute() {
        val o = option(
            Maneuver(Turn.DEPART, "A", a),
            Maneuver(Turn.LEFT, "B", b),
            Maneuver(Turn.ARRIVE, "", c),
        )
        assertEquals(0.0, o.maneuvers[0].along, 1.0)
        assertEquals(leg, o.maneuvers[1].along, 1.0)
        assertEquals(2 * leg, o.maneuvers[2].along, 1.0)
    }

    @Test fun guidanceNamesTheNextTurnAndSkipsPassedOnes() {
        val o = option(
            Maneuver(Turn.DEPART, "A", a),
            Maneuver(Turn.LEFT, "B", b),
            Maneuver(Turn.ARRIVE, "", c),
        )
        val start = guidanceAt(o.maneuvers, 0.0)
        assertEquals(Turn.LEFT, start.next?.turn)
        assertEquals(leg, start.metresToNext, 2.0)
        val after = guidanceAt(o.maneuvers, leg + 50)
        assertEquals(Turn.ARRIVE, after.next?.turn)
        assertEquals(leg - 50, after.metresToNext, 2.0)
        // Just past the turn still shows it, so one noisy fix does not flip the banner.
        assertEquals(Turn.LEFT, guidanceAt(o.maneuvers, leg + 2).next?.turn)
        assertNull(guidanceAt(emptyList(), 10.0).next)
    }

    @Test fun instructionsAreInVietnamese() {
        assertEquals("Rẽ trái vào Đường A", Maneuver(Turn.LEFT, "Đường A", a).instruction())
        assertEquals("Rẽ phải", Maneuver(Turn.RIGHT, "", a).instruction())
        assertEquals("Đi thẳng trên Đường B", Maneuver(Turn.STRAIGHT, "Đường B", a).instruction())
        assertEquals("Quay đầu", Maneuver(Turn.UTURN, "X", a).instruction())
        assertEquals("Vào vòng xuyến, ra lối thứ 2 vào Đường C", Maneuver(Turn.ROUNDABOUT, "Đường C", a, exit = 2).instruction())
        assertEquals("Đã đến nơi", Maneuver(Turn.ARRIVE, "Đường D", a).instruction())
    }

    @Test fun trackerFollowsTheTravellerAndNoticesArrival() {
        val tracker = Tracker(option())
        val first = tracker.update(GeoPoint(0.0, 0.002))
        assertEquals(leg * 0.2, first.along, 1.0)
        assertFalse(first.offRoute)
        assertFalse(first.arrived)
        // A small step back, as GPS noise does, never moves the traveller back along the route.
        assertEquals(first.along, tracker.update(GeoPoint(0.0, 0.0019)).along, 1e-9)
        assertTrue(tracker.update(GeoPoint(0.01, 0.01)).arrived)
    }

    @Test fun trackerNeedsSeveralFixesBeforeCallingItOffRoute() {
        val tracker = Tracker(option())
        val far = GeoPoint(0.002, 0.005)
        assertFalse(tracker.update(far).offRoute)
        assertFalse(tracker.update(far).offRoute)
        assertTrue(tracker.update(far).offRoute)
        // Back on the road and it is over.
        assertFalse(tracker.update(GeoPoint(0.0, 0.006)).offRoute)
    }

    @Test fun trackerDoesNotJumpToALaterPassOfTheSamePlace() {
        val loop = listOf(a, b, a)
        val tracker = Tracker(RouteOption(loop, emptyList(), 2 * leg, 300.0))
        val out = tracker.update(GeoPoint(0.0, 0.005))
        assertEquals(leg / 2, out.along, 1.0)
        // Still near the same place a moment later: the traveller has not already come back.
        assertEquals(leg / 2, tracker.update(GeoPoint(0.0, 0.0051)).along, 20.0)
    }
}
