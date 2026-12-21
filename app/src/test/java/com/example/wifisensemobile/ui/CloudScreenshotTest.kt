package com.example.wifisensemobile.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.example.wifisensemobile.cloud.BundlePoint
import com.example.wifisensemobile.cloud.BundleShape
import com.example.wifisensemobile.cloud.BundleWall
import com.example.wifisensemobile.cloud.CloudUiState
import com.example.wifisensemobile.cloud.KeyState
import com.example.wifisensemobile.cloud.SurveyBundle
import com.example.wifisensemobile.viewmodel.ShareUiState
import com.example.wifisensemobile.viewmodel.SharedViewState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The optional cloud UI, light and dark, driven by fake state (no Firebase). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h1300dp-xhdpi")
class CloudScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String, dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent { WifiSenseTheme(dark = dark, dynamic = false) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Column(Modifier.padding(ScreenPadding)) { content() } } } }
        rule.onRoot().captureRoboImage("screenshots/$name-${if (dark) "dark" else "light"}.png")
    }

    private val configured = CloudUiState(configured = true, googleSupported = true)
    private val ready = configured.copy(email = "me@example.com", keyState = KeyState.READY, photos = false, lastSync = "21/12/26 03:15: 2 sent, 1 received, 0 deleted")

    @Test fun notConfiguredLight() = shot("cloud-not-configured", false) { CloudSection(CloudUiState()) }
    @Test fun notConfiguredDark() = shot("cloud-not-configured", true) { CloudSection(CloudUiState()) }
    @Test fun signedOutLight() = shot("cloud-signed-out", false) { CloudSection(configured) }
    @Test fun signedOutDark() = shot("cloud-signed-out", true) { CloudSection(configured) }
    @Test fun signedInLight() = shot("cloud-signed-in", false) { CloudSection(ready.copy(message = "Synced")) }
    @Test fun signedInDark() = shot("cloud-signed-in", true) { CloudSection(ready.copy(message = "Synced")) }
    @Test fun passphraseSetupLight() = shot("cloud-passphrase", false) { CloudSection(configured.copy(email = "me@example.com", keyState = KeyState.NEEDS_CREATE, error = "Use at least 12 characters")) }
    @Test fun passphraseSetupDark() = shot("cloud-passphrase", true) { CloudSection(configured.copy(email = "me@example.com", keyState = KeyState.NEEDS_CREATE, error = "Use at least 12 characters")) }
    @Test fun deleteConfirmLight() = shot("cloud-delete", false) { CloudSection(ready, initialPanel = CloudPanel.DELETE) }
    @Test fun deleteConfirmDark() = shot("cloud-delete", true) { CloudSection(ready, initialPanel = CloudPanel.DELETE) }

    @Test fun shareLinkLight() = shot("cloud-share", false) { SharePanel(ShareUiState(link = "wifisense://s/AbCdEfGhIjKlMnOpQrStUvWxYz012345#k=Zm9vYmFyZm9vYmFyZm9vYmFyZm9vYmFyZm9vYmFyMTI")) {} }
    @Test fun shareLinkDark() = shot("cloud-share", true) { SharePanel(ShareUiState(link = "wifisense://s/AbCdEfGhIjKlMnOpQrStUvWxYz012345#k=Zm9vYmFyZm9vYmFyZm9vYmFyZm9vYmFyZm9vYmFyMTI")) {} }

    private val sharedSurvey = SurveyBundle(
        syncId = "s", updatedAt = 1, name = "Living room", widthM = 6.0, lengthM = 4.0, hotspotX = 1.0, hotspotY = 1.0, hotspotSsid = "HomeNet", hotspotBssid = "aa", createdAt = 1,
        shapes = listOf(BundleShape("ROOM", "DRYWALL", "0.0,0.0;6.0,0.0;6.0,4.0;0.0,4.0")), walls = listOf(BundleWall(3.0, 0.0, 3.0, 2.5, "BRICK")),
        points = listOf(BundlePoint(1.0, 1.5, -45.0, 1), BundlePoint(2.5, 3.0, -58.0, 1), BundlePoint(4.0, 1.0, -68.0, 1), BundlePoint(5.2, 3.2, -80.0, 1))
    )
    @Test fun sharedSurveyLight() = shot("cloud-shared-view", false) { SharedSurveyScreen(SharedViewState.Loaded(sharedSurvey)) {} }
    @Test fun sharedSurveyDark() = shot("cloud-shared-view", true) { SharedSurveyScreen(SharedViewState.Loaded(sharedSurvey)) {} }
}
