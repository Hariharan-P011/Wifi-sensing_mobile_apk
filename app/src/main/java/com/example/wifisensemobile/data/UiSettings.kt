package com.example.wifisensemobile.data

import android.content.Context
import android.content.SharedPreferences
import com.example.wifisensemobile.mode.UiMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** App-wide display settings, remembered across launches. Today: the Simple / Advanced / Expert mode. */
class UiSettings(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE))

    private val _mode = MutableStateFlow(UiMode.fromName(prefs.getString(KEY_MODE, null)))
    val mode: StateFlow<UiMode> = _mode

    /** The Diagnose welcome card (what the app does, why Location is needed) has been dismissed once. */
    private val _introSeen = MutableStateFlow(prefs.getBoolean(KEY_INTRO, false))
    val introSeen: StateFlow<Boolean> = _introSeen

    fun markIntroSeen() {
        prefs.edit().putBoolean(KEY_INTRO, true).apply()
        _introSeen.value = true
    }

    fun setMode(m: UiMode) {
        prefs.edit().putString(KEY_MODE, m.name).apply()
        _mode.value = m
    }

    private companion object { const val KEY_MODE = "mode"; const val KEY_INTRO = "diagnose_intro_seen" }
}
