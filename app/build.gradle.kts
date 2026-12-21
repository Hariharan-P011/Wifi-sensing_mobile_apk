plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("io.github.takahirom.roborazzi")
}

// Optional cloud (the `cloud` flavour only): the plugin runs only when the (gitignored) config file is present; without it the cloud build
// still compiles and shows "Cloud not set up in this build". The `offline` flavour has no Firebase code or keys; it keeps INTERNET only for the local router test.
if (file("src/cloud/google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
    // The offline variants have no google-services.json by design.
    extensions.configure<com.google.gms.googleservices.GoogleServicesPlugin.GoogleServicesPluginConfig> {
        missingGoogleServicesStrategy = com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy.IGNORE
    }
}

android {
    namespace = "com.example.wifisensemobile"
    compileSdk = 36

    defaultConfig {
        // TODO(owner): pick the real applicationId before Play release
        applicationId = "com.example.wifisensemobile"
        minSdk = 26
        targetSdk = 36
        versionCode = 4
        versionName = "2.1.0-alpha01"
    }

    flavorDimensions += "distribution"
    productFlavors {
        // Default: nothing leaves the phone. No Firebase; INTERNET only for the local router test, ML Kit usage logging removed (app/src/offline manifest).
        create("offline") { dimension = "distribution"; isDefault = true; buildConfigField("boolean", "CLOUD", "false") }
        // Optional account, encrypted backup/sync and share links through Firebase (docs/CLOUD_SETUP.md).
        create("cloud") { dimension = "distribution"; buildConfigField("boolean", "CLOUD", "true") }
    }

    // Release signing: only when all four values are given (gradle properties or environment). No key in the repo.
    val signingValues = listOf("RELEASE_STORE_FILE", "RELEASE_STORE_PASSWORD", "RELEASE_KEY_ALIAS", "RELEASE_KEY_PASSWORD")
        .associateWith { providers.gradleProperty(it).orElse(providers.environmentVariable(it)).orNull }
    val canSign = signingValues.values.all { !it.isNullOrBlank() }
    if (canSign) {
        signingConfigs.create("release") {
            storeFile = file(signingValues.getValue("RELEASE_STORE_FILE")!!)
            storePassword = signingValues.getValue("RELEASE_STORE_PASSWORD")
            keyAlias = signingValues.getValue("RELEASE_KEY_ALIAS")
            keyPassword = signingValues.getValue("RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (canSign) signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // Icons: the extended set is large but R8 strips what is unused in release; one consistent icon family beats hand-drawn vectors.
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    // AR positioning (optional at runtime: the app works without ARCore). Plain ARCore + a small GL camera view: far lighter than a scene-graph library.
    implementation("com.google.ar:core:1.58.0")

    // Multi-phone session: Nearby Connections (Bluetooth only), Google's code scanner (no CAMERA permission) and zxing core to draw the QR.
    implementation("com.google.android.gms:play-services-nearby:19.3.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    implementation("com.google.zxing:core:3.5.3")
    // The Play services libraries pull in an old Fragment; ActivityResult (permission prompts) needs 1.3 or newer.
    implementation("androidx.fragment:fragment:1.8.9")

    // Optional cloud (Firebase): only in the `cloud` flavour, active when it has src/cloud/google-services.json; see docs/CLOUD_SETUP.md.
    "cloudImplementation"(platform("com.google.firebase:firebase-bom:34.19.0"))
    "cloudImplementation"("com.google.firebase:firebase-auth")
    "cloudImplementation"("com.google.firebase:firebase-firestore")
    "cloudImplementation"("com.google.firebase:firebase-storage")
    // Sign in with Google (cloud flavour): Credential Manager + the Google ID token helper, exchanged for a Firebase credential.
    "cloudImplementation"("androidx.credentials:credentials:1.5.0")
    "cloudImplementation"("androidx.credentials:credentials-play-services-auth:1.5.0")
    "cloudImplementation"("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("androidx.room:room-runtime:2.8.3")
    implementation("androidx.room:room-ktx:2.8.3")
    ksp("androidx.room:room-compiler:2.8.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.59.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.59.0")
    testImplementation(platform("androidx.compose:compose-bom:2025.10.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
