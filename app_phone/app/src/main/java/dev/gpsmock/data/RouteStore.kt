package dev.gpsmock.data

import android.content.Context
import dev.gpsmock.core.GeoPoint
import org.json.JSONArray
import org.json.JSONObject

data class SavedRoute(
    val name: String,
    val waypoints: List<GeoPoint>,
    val followRoads: Boolean,
    val profile: Profile,
)

/** Saved routes, plus the draft being edited so it survives a restart. */
class RouteStore(context: Context) {
    private val prefs = context.getSharedPreferences("routes", Context.MODE_PRIVATE)

    fun saved(): List<SavedRoute> = read("saved")

    fun save(route: SavedRoute) = write("saved", saved().filter { it.name != route.name } + route)

    fun delete(name: String) = write("saved", saved().filter { it.name != name })

    fun draft(): SavedRoute? = read("draft").firstOrNull()

    fun saveDraft(route: SavedRoute) = write("draft", listOf(route))

    private fun read(key: String): List<SavedRoute> = runCatching {
        val array = JSONArray(prefs.getString(key, "[]"))
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val points = o.getJSONArray("points")
            SavedRoute(
                o.getString("name"),
                List(points.length()) { j ->
                    val p = points.getJSONArray(j)
                    GeoPoint(p.getDouble(0), p.getDouble(1))
                },
                o.getBoolean("followRoads"),
                // Routes saved by earlier versions have no profile.
                Profile.entries.firstOrNull { it.name == o.optString("profile") } ?: Profile.FOOT,
            )
        }
    }.getOrDefault(emptyList())

    private fun write(key: String, routes: List<SavedRoute>) {
        val array = JSONArray()
        for (route in routes) {
            val points = JSONArray()
            route.waypoints.forEach { points.put(JSONArray().put(it.lat).put(it.lon)) }
            array.put(
                JSONObject().put("name", route.name).put("points", points).put("followRoads", route.followRoads)
                    .put("profile", route.profile.name)
            )
        }
        prefs.edit().putString(key, array.toString()).apply()
    }
}
