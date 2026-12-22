package dev.gpsmock.core

/** Decodes Google's encoded polyline format. Valhalla uses it with 6 decimal places. */
fun decodePolyline(encoded: String, decimals: Int): List<GeoPoint> {
    var scale = 1.0
    repeat(decimals) { scale *= 10 }
    var index = 0
    fun next(): Int {
        var result = 0
        var shift = 0
        do {
            val chunk = encoded[index++].code - 63
            result = result or ((chunk and 0x1f) shl shift)
            shift += 5
        } while (chunk >= 0x20)
        return if (result and 1 != 0) (result shr 1).inv() else result shr 1
    }
    val points = mutableListOf<GeoPoint>()
    var lat = 0
    var lon = 0
    while (index < encoded.length) {
        lat += next()
        lon += next()
        points += GeoPoint(lat / scale, lon / scale)
    }
    return points
}
