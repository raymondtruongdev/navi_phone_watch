package dev.gpsmock.data

import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.Maneuver
import dev.gpsmock.core.RouteOption
import dev.gpsmock.core.Turn
import dev.gpsmock.core.decodePolyline
import dev.gpsmock.core.placeManeuvers
import org.json.JSONObject
import java.io.IOException

/** Reads the answers of the two routing services into [RouteOption]s. */
object RouteParsers {
    /** OSRM: the line is GeoJSON and each leg lists its steps. */
    fun osrm(body: String): List<RouteOption> {
        val json = JSONObject(body)
        if (json.getString("code") != "Ok") throw IOException(json.optString("message", "No route"))
        val routes = json.getJSONArray("routes")
        return List(routes.length()) { r ->
            val route = routes.getJSONObject(r)
            val line = route.getJSONObject("geometry").getJSONArray("coordinates")
            val path = List(line.length()) { i -> line.getJSONArray(i).let { GeoPoint(it.getDouble(1), it.getDouble(0)) } }
            val legs = route.getJSONArray("legs")
            val raw = mutableListOf<Maneuver>()
            for (l in 0 until legs.length()) {
                val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                for (s in 0 until steps.length()) {
                    val step = steps.getJSONObject(s)
                    val maneuver = step.getJSONObject("maneuver")
                    val turn = osrmTurn(maneuver.optString("type"), maneuver.optString("modifier")) ?: continue
                    // A leg ends at a waypoint, which is neither the start nor the end of the trip.
                    if (turn == Turn.DEPART && (l > 0 || s > 0)) continue
                    if (turn == Turn.ARRIVE && (l < legs.length() - 1 || s < steps.length() - 1)) continue
                    val at = maneuver.getJSONArray("location")
                    raw += Maneuver(
                        turn, step.optString("name"), GeoPoint(at.getDouble(1), at.getDouble(0)),
                        exit = maneuver.optInt("exit"),
                    )
                }
            }
            RouteOption(path, placeManeuvers(path, raw), route.getDouble("distance"), route.getDouble("duration"))
        }
    }

    private fun osrmTurn(type: String, modifier: String): Turn? = when (type) {
        "depart" -> Turn.DEPART
        "arrive" -> Turn.ARRIVE
        "roundabout", "rotary", "roundabout turn" -> Turn.ROUNDABOUT
        // Leaving a roundabout was announced when entering it.
        "exit roundabout", "exit rotary" -> null
        else -> when (modifier) {
            "left" -> Turn.LEFT
            "right" -> Turn.RIGHT
            "slight left" -> Turn.SLIGHT_LEFT
            "slight right" -> Turn.SLIGHT_RIGHT
            "sharp left" -> Turn.SHARP_LEFT
            "sharp right" -> Turn.SHARP_RIGHT
            "uturn" -> Turn.UTURN
            "straight" -> Turn.STRAIGHT
            else -> if (type == "new name") Turn.STRAIGHT else null
        }
    }

    /** Valhalla: the line is an encoded polyline per leg, and a maneuver says where in it it begins. */
    fun valhalla(body: String): List<RouteOption> {
        val json = JSONObject(body)
        val main = json.optJSONObject("trip") ?: throw IOException(json.optString("error", "No route"))
        val trips = mutableListOf(main)
        json.optJSONArray("alternates")?.let { alternates ->
            for (i in 0 until alternates.length()) alternates.getJSONObject(i).optJSONObject("trip")?.let(trips::add)
        }
        return trips.map { trip ->
            val legs = trip.getJSONArray("legs")
            val path = mutableListOf<GeoPoint>()
            val raw = mutableListOf<Maneuver>()
            for (l in 0 until legs.length()) {
                val leg = legs.getJSONObject(l)
                val offset = path.size
                path += decodePolyline(leg.getString("shape"), 6)
                val maneuvers = leg.optJSONArray("maneuvers") ?: continue
                for (m in 0 until maneuvers.length()) {
                    val maneuver = maneuvers.getJSONObject(m)
                    val turn = valhallaTurn(maneuver.optInt("type")) ?: continue
                    if (turn == Turn.DEPART && (l > 0 || m > 0)) continue
                    if (turn == Turn.ARRIVE && (l < legs.length() - 1 || m < maneuvers.length() - 1)) continue
                    val at = path[(offset + maneuver.getInt("begin_shape_index")).coerceIn(0, path.lastIndex)]
                    raw += Maneuver(
                        turn, maneuver.optJSONArray("street_names")?.optString(0).orEmpty(), at,
                        exit = maneuver.optInt("roundabout_exit_count"),
                    )
                }
            }
            val summary = trip.getJSONObject("summary")
            RouteOption(path, placeManeuvers(path, raw), summary.getDouble("length") * 1000, summary.getDouble("time"))
        }
    }

    private fun valhallaTurn(type: Int): Turn? = when (type) {
        1, 2, 3 -> Turn.DEPART
        4, 5, 6 -> Turn.ARRIVE
        7, 8, 17, 22, 25 -> Turn.STRAIGHT
        9, 18, 20, 23, 37 -> Turn.SLIGHT_RIGHT
        10 -> Turn.RIGHT
        11 -> Turn.SHARP_RIGHT
        12, 13 -> Turn.UTURN
        14 -> Turn.SHARP_LEFT
        15 -> Turn.LEFT
        16, 19, 21, 24, 38 -> Turn.SLIGHT_LEFT
        26 -> Turn.ROUNDABOUT
        else -> null
    }
}
