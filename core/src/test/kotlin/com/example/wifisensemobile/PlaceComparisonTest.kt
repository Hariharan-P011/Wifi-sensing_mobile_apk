package com.example.wifisensemobile

import com.example.wifisensemobile.diagnose.PlaceCheck
import com.example.wifisensemobile.diagnose.PlaceComparison
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceComparisonTest {
    @Test fun groupsByLabelIgnoringCaseAndUsesTheNewestCheck() {
        val groups = PlaceComparison.group(listOf(
            PlaceCheck("Office", 100, -62.0, 0), PlaceCheck(" Office ", 300, -76.0, 2),
            PlaceCheck("Living room", 200, -55.0, 0)
        ))
        assertEquals("Office: Weak (2 checks) · Living room: Good", PlaceComparison.summary(groups))
        assertEquals(2, groups[0].checks.size); assertEquals(300L, groups[0].checks[0].at)
    }

    @Test fun oldRunsWithoutANumberFallBackToTheirFindings() {
        val g = PlaceComparison.group(listOf(PlaceCheck("", 5, null, 3), PlaceCheck("Hall", 4, null, 0)))
        assertEquals("No place named: Bad · Hall: Good", PlaceComparison.summary(g))
    }
}
