package com.example.wifisensemobile.mode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeTest {
    @Test fun modesNestSimpleInAdvancedInExpert() {
        assertTrue(UiMode.EXPERT.atLeast(UiMode.ADVANCED)); assertTrue(UiMode.ADVANCED.atLeast(UiMode.SIMPLE))
        assertFalse(UiMode.SIMPLE.atLeast(UiMode.ADVANCED)); assertTrue(UiMode.SIMPLE.atLeast(UiMode.SIMPLE))
    }

    @Test fun storedNamesRoundTripAndBadOnesFallBackToSimple() {
        UiMode.entries.forEach { assertEquals(it, UiMode.fromName(it.name)) }
        assertEquals(UiMode.SIMPLE, UiMode.fromName(null)); assertEquals(UiMode.SIMPLE, UiMode.fromName("junk"))
    }

    @Test fun searchNeedsEveryWord() {
        assertTrue(SettingsSearch.matches("", "Auto scan"))
        assertTrue(SettingsSearch.matches("AUTO sc", "Auto scan", "Scan every 30 s"))
        assertFalse(SettingsSearch.matches("auto cloud", "Auto scan"))
        assertTrue(SettingsSearch.matches("backup", "Cloud", "sync and backup"))
    }

    @Test fun glossaryIsPlainAndComplete() {
        assertEquals(Glossary.terms.size, Glossary.terms.map { it.lowercase() }.toSet().size)     // no duplicate keys
        Glossary.terms.forEach { t ->
            val e = Glossary.lookup(t)!!
            assertTrue("$t: one sentence", e.text.endsWith(".") && !e.text.contains(". "))
            assertTrue("$t: short", e.text.length in 20..200)
        }
        assertNotNull(Glossary.lookup("  DBM ")); assertEquals(null, Glossary.lookup("nonsense"))
        listOf("dBm", "RSSI", "channel", "band", "BSSID", "access point", "router", "RMSE", "P0", "path loss", "leave-one-out", "congestion", "extender", "mesh", "backhaul")
            .forEach { assertNotNull(it, Glossary.lookup(it)) }
    }
}
