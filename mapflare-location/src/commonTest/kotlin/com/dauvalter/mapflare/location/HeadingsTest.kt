package com.dauvalter.mapflare.location

import kotlin.test.Test
import kotlin.test.assertEquals

class HeadingsTest {
    @Test
    fun tremblingIsIgnored() {
        assertEquals(90.0, steadyHeading(old = 90.0, new = 91.5))
        assertEquals(359.5, steadyHeading(old = 359.5, new = 0.5))
    }

    @Test
    fun turnsAreReportedFromZeroTo360() {
        assertEquals(93.0, steadyHeading(old = 90.0, new = 93.0))
        assertEquals(2.0, steadyHeading(old = 359.0, new = 362.0))
        assertEquals(350.0, steadyHeading(old = null, new = -10.0))
    }
}
