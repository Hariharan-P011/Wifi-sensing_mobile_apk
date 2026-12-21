package com.example.wifisensemobile.cloud

import android.content.Context

/** Cloud flavour: Firebase when the build has google-services.json, else the "not set up" stand-in. */
object CloudFactory {
    fun create(context: Context): CloudBackend = FirebaseCloud.createOrNull(context) ?: NoCloud
}
