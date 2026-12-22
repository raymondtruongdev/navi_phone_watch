package dev.gpsmock.core

import java.text.Normalizer

/** Lower case without Vietnamese marks, so "mien tay" matches "Miền Tây". */
fun fold(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .replace('đ', 'd')

/** Whether [text] contains the first word of [query]; if no result does, the geocoder has wandered off. */
fun matchesFirstWord(text: String, query: String): Boolean =
    fold(query).split(Regex("\\s+")).firstOrNull { it.isNotEmpty() }?.let { it in fold(text) } ?: true

/** [query] without its last word, or null when there is only one. */
fun dropLastWord(query: String): String? {
    val words = query.trim().split(Regex("\\s+"))
    return if (words.size < 2) null else words.dropLast(1).joinToString(" ")
}

/** Nearest to [near] first. */
fun <T> sortByDistance(results: List<T>, near: GeoPoint, point: (T) -> GeoPoint): List<T> =
    results.sortedBy { Geo.distance(near, point(it)) }
