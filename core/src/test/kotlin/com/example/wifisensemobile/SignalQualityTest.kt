package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.SignalQuality
import com.example.wifisensemobile.heatmap.SignalQuality.*
import org.junit.Assert.assertEquals
import org.junit.Test

class SignalQualityTest {
    @Test fun wordsFollowTheAppsThresholds() {
        assertEquals(EXCELLENT, SignalQuality.of(-45)); assertEquals(EXCELLENT, SignalQuality.of(-50))
        assertEquals(GOOD, SignalQuality.of(-51)); assertEquals(GOOD, SignalQuality.of(-67))   // -67 is the "good" line of the advice
        assertEquals(OK, SignalQuality.of(-68)); assertEquals(OK, SignalQuality.of(-69))
        assertEquals(WEAK, SignalQuality.of(-70)); assertEquals(WEAK, SignalQuality.of(-79))   // Diagnose calls <= -70 weak
        assertEquals(BAD, SignalQuality.of(-80)); assertEquals(BAD, SignalQuality.of(-95))
    }

    @Test fun barsFallWithTheSignal() {
        val bars = listOf(-40, -60, -68, -75, -90).map { SignalQuality.of(it).bars }
        assertEquals(listOf(5, 4, 3, 2, 1), bars)
    }
}
