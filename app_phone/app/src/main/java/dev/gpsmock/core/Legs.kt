package dev.gpsmock.core

/**
 * Where to insert a waypoint dragged out of [segment] of [path] (the piece from vertex `segment` to the
 * next one), so that it lands between the two waypoints that piece connects.
 */
fun insertionIndex(waypoints: List<GeoPoint>, path: List<GeoPoint>, segment: Int): Int {
    if (waypoints.size < 2) return waypoints.size
    return waypointVertices(waypoints, path).count { it <= segment }.coerceIn(1, waypoints.size - 1)
}

/**
 * The path vertex each waypoint sits at. Chosen together, in order and with the smallest total
 * distance, because a route may pass the same street more than once.
 */
private fun waypointVertices(waypoints: List<GeoPoint>, path: List<GeoPoint>): IntArray {
    val from = Array(waypoints.size) { IntArray(path.size) }
    // The path starts at the first waypoint.
    var cost = DoubleArray(path.size) { if (it == 0) 0.0 else Double.POSITIVE_INFINITY }
    for (k in 1 until waypoints.size) {
        val next = DoubleArray(path.size)
        var best = 0
        for (j in path.indices) {
            if (cost[j] < cost[best]) best = j
            from[k][j] = best
            next[j] = cost[best] + Geo.distance(waypoints[k], path[j])
        }
        cost = next
    }
    val result = IntArray(waypoints.size)
    result[waypoints.lastIndex] = path.lastIndex
    for (k in waypoints.lastIndex downTo 1) result[k - 1] = from[k][result[k]]
    return result
}
