package dev.gpsmock.data

import dev.gpsmock.core.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteParsersTest {
    private val osrm = """
        {"code":"Ok","routes":[
          {"distance":2222.0,"duration":300.0,
           "geometry":{"coordinates":[[0.0,0.0],[0.01,0.0],[0.01,0.01]]},
           "legs":[{"steps":[
             {"name":"Đường A","maneuver":{"type":"depart","location":[0.0,0.0]}},
             {"name":"Đường B","maneuver":{"type":"turn","modifier":"left","location":[0.01,0.0]}},
             {"name":"","maneuver":{"type":"roundabout","exit":2,"location":[0.01,0.005]}},
             {"name":"","maneuver":{"type":"exit roundabout","location":[0.01,0.006]}},
             {"name":"Đường B","maneuver":{"type":"arrive","location":[0.01,0.01]}}]}]},
          {"distance":2500.0,"duration":330.0,
           "geometry":{"coordinates":[[0.0,0.0],[0.0,0.01],[0.01,0.01]]},
           "legs":[{"steps":[
             {"name":"Đường C","maneuver":{"type":"depart","location":[0.0,0.0]}},
             {"name":"Đường D","maneuver":{"type":"turn","modifier":"right","location":[0.0,0.01]}},
             {"name":"Đường D","maneuver":{"type":"arrive","location":[0.01,0.01]}}]}]}]}
    """

    @Test fun osrmGivesEveryRouteItsOwnManeuvers() {
        val options = RouteParsers.osrm(osrm)
        assertEquals(2, options.size)
        val first = options[0]
        assertEquals(2222.0, first.distance, 1e-9)
        assertEquals(300.0, first.duration, 1e-9)
        assertEquals(3, first.path.size)
        // OSRM writes longitude first.
        assertEquals(0.0, first.path[1].lat, 1e-9)
        assertEquals(0.01, first.path[1].lon, 1e-9)
        // The exit of a roundabout is left out: it was announced on the way in.
        assertEquals(
            listOf(Turn.DEPART, Turn.LEFT, Turn.ROUNDABOUT, Turn.ARRIVE),
            first.maneuvers.map { it.turn },
        )
        assertEquals("Đường B", first.maneuvers[1].street)
        assertEquals(2, first.maneuvers[2].exit)
        assertEquals(listOf(Turn.DEPART, Turn.RIGHT, Turn.ARRIVE), options[1].maneuvers.map { it.turn })
    }

    @Test fun osrmPlacesManeuversAlongTheLine() {
        val m = RouteParsers.osrm(osrm)[0].maneuvers
        assertEquals(0.0, m[0].along, 1.0)
        assertEquals(1111.95, m[1].along, 2.0)
        assertTrue(m[2].along > m[1].along)
        assertEquals(2223.9, m.last().along, 3.0)
    }

    @Test fun osrmKeepsOnlyTheEndsOfTheWholeTripWhenThereAreWaypoints() {
        val body = """
            {"code":"Ok","routes":[{"distance":2.0,"duration":2.0,
             "geometry":{"coordinates":[[0.0,0.0],[0.01,0.0],[0.02,0.0]]},
             "legs":[
              {"steps":[{"name":"A","maneuver":{"type":"depart","location":[0.0,0.0]}},
                        {"name":"A","maneuver":{"type":"arrive","location":[0.01,0.0]}}]},
              {"steps":[{"name":"A","maneuver":{"type":"depart","location":[0.01,0.0]}},
                        {"name":"A","maneuver":{"type":"arrive","location":[0.02,0.0]}}]}]}]}
        """
        assertEquals(listOf(Turn.DEPART, Turn.ARRIVE), RouteParsers.osrm(body)[0].maneuvers.map { it.turn })
    }

    @Test fun osrmFailureIsAnError() {
        val failed = runCatching { RouteParsers.osrm("""{"code":"NoRoute","message":"nope"}""") }
        assertEquals("nope", failed.exceptionOrNull()?.message)
    }

    private val shape = encode(listOf(0.0 to 0.0, 0.0 to 0.01, 0.01 to 0.01))

    @Test fun valhallaReadsTheLegShapeAndManeuverIndexes() {
        val body = """
            {"trip":{"summary":{"length":2.2,"time":300.0},
              "legs":[{"shape":"$shape","maneuvers":[
                {"type":1,"begin_shape_index":0,"street_names":["Đường A"]},
                {"type":15,"begin_shape_index":1,"street_names":["Đường B"]},
                {"type":4,"begin_shape_index":2}]}]},
             "alternates":[{"trip":{"summary":{"length":2.5,"time":360.0},
              "legs":[{"shape":"$shape","maneuvers":[
                {"type":1,"begin_shape_index":0},{"type":10,"begin_shape_index":1},{"type":4,"begin_shape_index":2}]}]}}]}
        """
        val options = RouteParsers.valhalla(body)
        assertEquals(2, options.size)
        assertEquals(2200.0, options[0].distance, 1e-9)
        assertEquals(300.0, options[0].duration, 1e-9)
        assertEquals(listOf(Turn.DEPART, Turn.LEFT, Turn.ARRIVE), options[0].maneuvers.map { it.turn })
        assertEquals("Đường B", options[0].maneuvers[1].street)
        assertEquals(1111.95, options[0].maneuvers[1].along, 2.0)
        assertEquals(Turn.RIGHT, options[1].maneuvers[1].turn)
        assertEquals("", options[1].maneuvers[1].street)
    }

    @Test fun valhallaFailureIsAnError() {
        val failed = runCatching { RouteParsers.valhalla("""{"error":"No path could be found"}""") }
        assertEquals("No path could be found", failed.exceptionOrNull()?.message)
    }
}

/** Google's polyline format with 6 decimals, the inverse of what the app decodes. */
private fun encode(points: List<Pair<Double, Double>>): String {
    val out = StringBuilder()
    var lat = 0
    var lon = 0
    fun put(value: Int) {
        var v = if (value < 0) (value shl 1).inv() else value shl 1
        while (v >= 0x20) {
            out.append(((0x20 or (v and 0x1f)) + 63).toChar())
            v = v shr 5
        }
        out.append((v + 63).toChar())
    }
    for ((a, b) in points) {
        val la = Math.round(a * 1e6).toInt()
        val lo = Math.round(b * 1e6).toInt()
        put(la - lat)
        put(lo - lon)
        lat = la
        lon = lo
    }
    return out.toString()
}
