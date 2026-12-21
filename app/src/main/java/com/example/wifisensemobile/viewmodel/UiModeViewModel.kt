package com.example.wifisensemobile.viewmodel

import androidx.lifecycle.ViewModel
import com.example.wifisensemobile.data.UiSettings
import com.example.wifisensemobile.mode.UiMode
import kotlinx.coroutines.flow.StateFlow

/** The Simple / Advanced / Expert mode for the whole app shell and Settings. */
class UiModeViewModel(private val settings: UiSettings) : ViewModel() {
    val mode: StateFlow<UiMode> = settings.mode
    fun setMode(m: UiMode) = settings.setMode(m)

    val introSeen: StateFlow<Boolean> = settings.introSeen
    fun dismissIntro() = settings.markIntroSeen()
}
