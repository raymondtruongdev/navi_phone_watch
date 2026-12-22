package dev.gpsmock.data

import dev.gpsmock.core.GeoPoint
import dev.gpsmock.core.RouteOption
import dev.gpsmock.core.dropLastWord
import dev.gpsmock.core.matchesFirstWord
import dev.gpsmock.core.sortByDistance
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class Place(val name: String, val point: GeoPoint)

enum class Profile { FOOT, MOTO, CAR }

/** Free public OpenStreetMap services. Blocking calls: run them off the main thread. */
object OsmApi {
    const val SEARCH_LIMIT = 8

    /**
     * Ways through [waypoints] that follow roads, the best first. With [alternatives] there may be more
     * than one, but only for a trip of two points: the services offer none for more.
     */
    fun routes(waypoints: List<GeoPoint>, profile: Profile, alternatives: Boolean = false): List<RouteOption> =
        when (profile) {
            Profile.FOOT -> osrm(waypoints, "routed-foot", alternatives)
            Profile.MOTO -> motorbike(waypoints, alternatives)
            Profile.CAR -> osrm(waypoints, "routed-car", alternatives)
        }

    /** OSRM's public servers have no motorbike profile; Valhalla's scooter one keeps off motorways. */
    private fun motorbike(waypoints: List<GeoPoint>, alternatives: Boolean): List<RouteOption> {
        val locations = JSONArray()
        waypoints.forEach { locations.put(JSONObject().put("lat", it.lat).put("lon", it.lon)) }
        val request = JSONObject().put("locations", locations).put("costing", "motor_scooter")
        if (alternatives && waypoints.size == 2) request.put("alternates", 2)
        return RouteParsers.valhalla(
            get("https://valhalla1.openstreetmap.de/route?json=" + URLEncoder.encode(request.toString(), "UTF-8"))
        )
    }

    private fun osrm(waypoints: List<GeoPoint>, server: String, alternatives: Boolean): List<RouteOption> {
        val coords = waypoints.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) }
        val more = if (alternatives && waypoints.size == 2) "&alternatives=true" else ""
        return RouteParsers.osrm(
            get(
                "https://routing.openstreetmap.de/$server/route/v1/driving/$coords" +
                    "?overview=full&geometries=geojson&steps=true$more"
            )
        )
    }

    /** Results for [shown], which differs from the typed query when a mistyped last word was dropped. */
    class Found(val shown: String, val places: List<Place>)

    /** Places matching [query], preferring those around [near]. The service is shared: call only on submit. */
    fun search(query: String, near: GeoPoint): Found {
        val typed = photon(query, near)
        matching(typed, query).let { if (it.isNotEmpty()) return Found(query, nearest(it, near)) }
        dropLastWord(query)?.let { shorter ->
            val retried = matching(photon(shorter, near), shorter)
            if (retried.isNotEmpty()) return Found(shorter, nearest(retried, near))
        }
        return Found(query, nearest(typed, near))
    }

    private fun matching(places: List<Place>, query: String) = places.filter { matchesFirstWord(it.name, query) }

    private fun nearest(places: List<Place>, near: GeoPoint) =
        sortByDistance(places, near) { it.point }.distinctBy { it.name }

    private fun photon(query: String, near: GeoPoint): List<Place> {
        val q = URLEncoder.encode(query, "UTF-8")
        val json = JSONObject(
            get(
                "https://photon.komoot.io/api/?q=$q&limit=$SEARCH_LIMIT&lang=default&zoom=12" +
                    String.format(Locale.US, "&lat=%.4f&lon=%.4f", near.lat, near.lon)
            )
        )
        val features = json.getJSONArray("features")
        return List(features.length()) { i ->
            val feature = features.getJSONObject(i)
            val info = feature.getJSONObject("properties")
            val c = feature.getJSONObject("geometry").getJSONArray("coordinates")
            val name = listOf("name", "housenumber", "street", "district", "city", "state", "country")
                .map { info.optString(it) }.filter { it.isNotEmpty() }.distinct().joinToString(", ")
            Place(name, GeoPoint(c.getDouble(1), c.getDouble(0)))
        }
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "NaviWatch/1.0")
            connection.setRequestProperty("Accept-Language", "vi,en")
            val code = connection.responseCode
            // The router explains failures such as "NoRoute" in the body of a 400.
            if (code == 400) return connection.errorStream.bufferedReader().use { it.readText() }
            if (code != 200) throw IOException("HTTP $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
