package dev.gpsmock.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PolylineTest {
    @Test fun decodesTheReferenceExample() {
        val points = decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@", 5)
        assertEquals(
            listOf(GeoPoint(38.5, -120.2), GeoPoint(40.7, -120.95), GeoPoint(43.252, -126.453)),
            points,
        )
    }
}
