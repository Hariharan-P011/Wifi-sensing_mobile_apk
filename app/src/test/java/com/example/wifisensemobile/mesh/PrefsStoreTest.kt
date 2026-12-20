package com.example.wifisensemobile.mesh

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PrefsStoreTest {
    @Test fun offsetsSurviveARestartEvenWithOddModelNames() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("t", Context.MODE_PRIVATE)
        PrefsCalibrationStore(prefs).save(mapOf("Pixel 8 Pro" to -2.5, "We;ird=Name" to 4.0))
        val back = PrefsCalibrationStore(prefs).load()
        assertEquals(-2.5, back["Pixel 8 Pro"]!!, 0.0)
        assertEquals(4.0, back["We ird Name"]!!, 0.0)
    }
}
