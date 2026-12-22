package dev.gpsmock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    @Test
    fun matchingIgnoresCaseAndMarks() {
        assertEquals("ben xe mien tay, duong", fold("Bến xe Miền Tây, Đường"))
        assertTrue(matchesFirstWord("THISO Mall Tây Hồ Tây", "thiso small"))
        assertFalse(matchesFirstWord("small neighborhood, Ayiti", "thiso small"))
    }

    @Test
    fun dropsTheLastWordWhileThereAreTwo() {
        assertEquals("thiso", dropLastWord(" thiso  small "))
        assertNull(dropLastWord("thiso"))
    }

    @Test
    fun nearestComesFirst() {
        val here = GeoPoint(10.78, 106.70)
        val results = listOf(GeoPoint(21.06, 105.79), GeoPoint(10.84, 106.64), GeoPoint(10.77, 106.72))
        assertEquals(listOf(results[2], results[1], results[0]), sortByDistance(results, here) { it })
    }
}
