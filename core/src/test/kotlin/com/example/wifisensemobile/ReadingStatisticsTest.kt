package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.ReadingStatistics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingStatisticsTest {
    private fun s(vararg v: Int) = ReadingStatistics.summarize(v.map { it.toDouble() })

    @Test fun medianOddAndEven() {
        assertEquals(-60.0, ReadingStatistics.median(listOf(-70.0, -60.0, -50.0)), 0.0)
        assertEquals(-55.0, ReadingStatistics.median(listOf(-60.0, -50.0, -70.0, -40.0)), 0.0)
    }

    @Test fun outlierIsRejected() {
        val r = s(-60, -61, -60, -59, -60, -85)
        assertEquals(1, r.rejected)
        assertEquals(5, r.count)
        assertEquals(-60.0, r.median, 0.0)
        assertTrue(r.stdDev < 1.0)
    }

    @Test fun oneDbJitterIsNotRejected() {
        val r = s(-60, -60, -60, -61, -59, -60)
        assertEquals(0, r.rejected)
        assertEquals(6, r.count)
    }

    @Test fun keepsAtLeastThree() {
        val r = s(-50, -60, -70, -80, -90, -100)
        assertTrue(r.count >= 3)
    }

    @Test fun fewSamplesAreAllKept() {
        val r = s(-60, -90)
        assertEquals(2, r.count)
        assertEquals(0, r.rejected)
        assertEquals(-75.0, r.median, 0.0)
    }

    @Test fun singleSampleHasNoSpread() {
        val r = s(-70)
        assertEquals(1, r.count)
        assertEquals(0.0, r.stdDev, 0.0)
        assertFalse(r.wide)
    }

    @Test fun wideSpreadFlag() {
        assertTrue(s(-55, -60, -65, -50, -70, -60).wide)
        assertFalse(s(-60, -61, -59, -60, -60, -61).wide)
    }

    @Test fun stdDevIsSampleStdDev() {
        // -62, -60, -58: sample sd = 2
        assertEquals(2.0, s(-62, -60, -58).stdDev, 1e-9)
    }
}
