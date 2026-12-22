package com.gps_logger.gps_logger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExclusionTest {
    // Values are exact in binary, so the edge can be tested without rounding errors.
    private val exclusion = Exclusion(10.0, 20.0, 0.5)

    @Test
    fun containsCenterAndEdge() {
        assertTrue(exclusion.contains(10.0, 20.0))
        assertTrue(exclusion.contains(10.5, 20.0))
        assertTrue(exclusion.contains(10.0, 19.5))
    }

    @Test
    fun doesNotContainPointsOutsideTheCircle() {
        assertFalse(exclusion.contains(10.501, 20.0))
        assertFalse(exclusion.contains(10.0, 19.499))
        // Inside the bounding box, but outside the circle.
        assertFalse(exclusion.contains(10.4, 20.4))
    }

    @Test
    fun parsesExclusionsAndSkipsCommentsAndEmptyLines() {
        assertEquals(
            listOf(Exclusion(10.0, 20.0, 0.5), Exclusion(-1.0, 2.0, 0.25)),
            Exclusion.parse("# lat,lon,radius\n10.0,20.0,0.5\n\n-1.0, 2.0, 0.25\n")
        )
    }

    @Test
    fun rejectsMalformedLines() {
        assertThrows(IllegalArgumentException::class.java) { Exclusion.parse("10.0,20.0") }
        assertThrows(IllegalArgumentException::class.java) { Exclusion.parse("10.0,20.0,x") }
    }
}
