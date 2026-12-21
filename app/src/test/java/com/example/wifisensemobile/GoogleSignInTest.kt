package com.example.wifisensemobile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.cloud.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A backend that offers Google sign-in; [googleReady] false mimics a build without the web client id. */
private class GoogleFake(val inner: FakeBackend, val googleReady: Boolean) : CloudBackend by inner {
    override val googleSupported = true
    var reauthed = false
    override suspend fun signInWithGoogle(activity: Context) {
        if (!googleReady) throw CloudException("Google sign-in is not set up in this build.")
        inner.user.value = CloudUser("uidG", "g@example.com", usesPassword = false)
    }
    override suspend fun reauthenticateWithGoogle(activity: Context) { reauthed = true }
    override suspend fun deleteAccountAndData(password: String) { inner.store.deleteAllMine(); inner.user.value = null; inner.deleted = true }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleSignInTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private fun controller(b: CloudBackend) = CloudController(b, MemoryVault(), MemoryPrefs(), FakeLocal(), CoroutineScope(Dispatchers.Unconfined))
    private fun await(c: CloudController, cond: (CloudUiState) -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) { val s = c.state.value; if (!s.busy && cond(s)) return; Thread.sleep(20) }
        throw AssertionError("timeout: ${c.state.value}")
    }

    @Test fun offlineAndPlainBackendsOfferNoGoogleButton() {
        assertFalse(controller(NoCloud).state.value.googleSupported)
        assertFalse(controller(FakeBackend()).state.value.googleSupported)
    }

    @Test fun missingGoogleSetupShowsItsMessageAndSignsNobodyIn() {
        val c = controller(GoogleFake(FakeBackend(), googleReady = false))
        assertTrue(c.state.value.googleSupported)
        c.signInWithGoogle(ctx); await(c) { it.error != null }
        assertEquals("Google sign-in is not set up in this build.", c.state.value.error)
        assertNull(c.state.value.email)
    }

    @Test fun googleUserSignsInAndDeletesAfterConfirmingWithGoogleNotAPassword() {
        val b = GoogleFake(FakeBackend(), googleReady = true); val c = controller(b)
        c.signInWithGoogle(ctx); await(c) { it.keyState == KeyState.NEEDS_CREATE }
        assertEquals("g@example.com", c.state.value.email); assertFalse(c.state.value.usesPassword)
        c.deleteEverything("", ctx); await(c) { it.email == null }
        assertTrue(b.reauthed); assertTrue(b.inner.deleted)
    }
}
