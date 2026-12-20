package com.example.wifisensemobile

import com.example.wifisensemobile.model.frequencyToChannel
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelsTest {
    @Test fun twoPointFourGhz() {
        assertEquals(1, frequencyToChannel(2412))
        assertEquals(6, frequencyToChannel(2437))
        assertEquals(13, frequencyToChannel(2472))
        assertEquals(14, frequencyToChannel(2484))
    }

    @Test fun fiveGhz() {
        assertEquals(36, frequencyToChannel(5180))
        assertEquals(149, frequencyToChannel(5745))
        assertEquals(177, frequencyToChannel(5885))
    }

    @Test fun sixGhz() {
        assertEquals(1, frequencyToChannel(5955))
        assertEquals(233, frequencyToChannel(7115))
    }

    @Test fun unknownFrequenciesGiveMinusOne() {
        assertEquals(-1, frequencyToChannel(0))
        assertEquals(-1, frequencyToChannel(2400))
        assertEquals(-1, frequencyToChannel(3000))
        assertEquals(-1, frequencyToChannel(7200))
    }
}
