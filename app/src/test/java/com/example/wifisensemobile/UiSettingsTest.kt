package com.example.wifisensemobile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.data.UiSettings
import com.example.wifisensemobile.mode.UiMode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UiSettingsTest {
    private val prefs get() = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("ui-test", Context.MODE_PRIVATE)

    @Test fun newInstallIsSimpleAndTheChoiceSurvivesARestart() {
        prefs.edit().clear().commit()
        assertEquals(UiMode.SIMPLE, UiSettings(prefs).mode.value)
        UiSettings(prefs).setMode(UiMode.EXPERT)
        assertEquals(UiMode.EXPERT, UiSettings(prefs).mode.value)         // a new instance = a new launch
    }

    @Test fun theWelcomeCardShowsUntilDismissedAndStaysDismissed() {
        prefs.edit().clear().commit()
        assertEquals(false, UiSettings(prefs).introSeen.value)
        UiSettings(prefs).markIntroSeen()
        assertEquals(true, UiSettings(prefs).introSeen.value)
    }

    @Test fun aCorruptStoredValueFallsBackToSimple() {
        prefs.edit().putString("mode", "TURBO").commit()
        assertEquals(UiMode.SIMPLE, UiSettings(prefs).mode.value)
    }
}
