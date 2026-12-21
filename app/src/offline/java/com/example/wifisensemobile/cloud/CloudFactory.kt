package com.example.wifisensemobile.cloud

import android.content.Context

/** Offline flavour: no Firebase classes exist in this build. */
object CloudFactory {
    @Suppress("UNUSED_PARAMETER")
    fun create(context: Context): CloudBackend = OfflineCloud
}

/** The stand-in the offline flavour uses: Settings shows "Cloud not available in this build". */
object OfflineCloud : CloudBackend by NoCloud {
    override val unavailableText = "Cloud not available in this build"
}
