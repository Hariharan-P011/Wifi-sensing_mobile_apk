package com.example.wifisensemobile.text

import org.junit.Assert.assertEquals
import org.junit.Test

class PluralsTest {
    @Test fun oneAndMany() {
        assertEquals("1 reading", plural(1, "reading"))
        assertEquals("0 readings", plural(0, "reading"))
        assertEquals("2 phones", plural(2, "phone"))
        assertEquals("1 access point", plural(1, "access point"))
    }
}
