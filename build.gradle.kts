plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.2.21" apply false
    id("io.github.takahirom.roborazzi") version "1.59.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.21" apply false
    id("com.google.devtools.ksp") version "2.3.2" apply false
    // Applied by :app only when app/google-services.json exists (the optional cloud build).
    id("com.google.gms.google-services") version "4.6.0" apply false
}
