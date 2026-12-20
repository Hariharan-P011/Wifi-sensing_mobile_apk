package com.example.wifisensemobile

import android.app.Application
import com.example.wifisensemobile.data.AppContainer

class WifiSenseApplication : Application() {
    val container by lazy { AppContainer(this) }
}
