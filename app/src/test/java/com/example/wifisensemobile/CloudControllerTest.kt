package com.example.wifisensemobile

import com.example.wifisensemobile.cloud.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryStore : CloudStore {
    val misc = mutableMapOf<String, ByteArray>()
    val surveys = mutableMapOf<String, Pair<Long, ByteArray>>()
    val shared = mutableMapOf<String, ByteArray>()
    override suspend fun list() = surveys.map { RemoteEntry(it.key, it.value.first, false, it.value.second.size.toLong()) }
    override suspend fun getSurvey(syncId: String) = surveys[syncId]?.second
    override suspend fun putSurvey(syncId: String, updatedAt: Long, sealed: ByteArray) { surveys[syncId] = updatedAt to sealed }
    override suspend fun putTombstone(syncId: String, deletedAt: Long) { surveys.remove(syncId) }
    override suspend fun getMisc(name: String) = misc[name]
    override suspend fun putMisc(name: String, sealed: ByteArray) { misc[name] = sealed }
    override suspend fun putShared(objectId: String, sealed: ByteArray) { shared[objectId] = sealed }
    override suspend fun deleteAllMine() { misc.clear(); surveys.clear(); shared.clear() }
}

class FakeBackend(val store: MemoryStore = MemoryStore(), private val email: String = "me@example.com") : CloudBackend {
    override val configured = true
    override val user = MutableStateFlow<CloudUser?>(null)
    var deleted = false
    override suspend fun signIn(email: String, password: String) { if (password != "pw") error("The password is invalid"); user.value = CloudUser("uid1", email) }
    override suspend fun register(email: String, password: String) { user.value = CloudUser("uid1", email) }
    override fun signOut() { user.value = null }
    override fun store(): CloudStore? = if (user.value != null) store else null
    override suspend fun getShared(objectId: String) = store.shared[objectId]
    override suspend fun deleteAccountAndData(password: String) { if (password != "pw") error("The password is invalid"); store.deleteAllMine(); user.value = null; deleted = true }
}

class MemoryVault : KeyVault {
    val keys = mutableMapOf<String, ByteArray>()
    override fun load(uid: String) = keys[uid]
    override fun store(uid: String, key: ByteArray) { keys[uid] = key }
    override fun clear(uid: String) { keys.remove(uid) }
}

class MemoryPrefs : CloudPrefs {
    override var backup = true; override var sync = true; override var photos = false; override var diagnoses = false; override var periodic = false
    override var lastSyncAt = 0L; override var lastSyncText: String? = null
}

class FakeLocal : LocalSurveys {
    val rows = mutableMapOf<String, SurveyBundle>()
    override suspend fun entries() = rows.values.map { LocalEntry(it.syncId, it.updatedAt, false) }
    override suspend fun export(syncId: String, withPhoto: Boolean) = rows[syncId]
    override suspend fun import(bundle: SurveyBundle) { rows[bundle.syncId] = bundle }
    override suspend fun deleteLocal(syncId: String) { rows.remove(syncId) }
    override suspend fun diagnoses() = emptyList<BundleDiagnosis>()
    override suspend fun addDiagnoses(items: List<BundleDiagnosis>) {}
}

class CloudControllerTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    private fun await(c: CloudController, cond: (CloudUiState) -> Boolean = { true }) {
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) { val s = c.state.value; if (!s.busy && cond(s)) return; Thread.sleep(20) }
        throw AssertionError("timeout: ${c.state.value}")
    }

    private fun controller(b: FakeBackend, v: MemoryVault = MemoryVault(), local: FakeLocal = FakeLocal(), p: MemoryPrefs = MemoryPrefs()) = CloudController(b, v, p, local, scope)

    private fun survey(id: String, at: Long) = SurveyBundle(syncId = id, updatedAt = at, name = "Kitchen", widthM = 3.0, lengthM = 3.0, hotspotX = 1.0, hotspotY = 1.0, hotspotSsid = "N", hotspotBssid = "aa", createdAt = 1)

    @Test fun notConfiguredBuildDoesNothing() {
        val c = CloudController(NoCloud, MemoryVault(), MemoryPrefs(), FakeLocal(), scope)
        assertEquals(false, c.state.value.configured); assertEquals(KeyState.NONE, c.state.value.keyState)
    }

    @Test fun twoPhonesShareASurveyThroughTheCloud() {
        val store = MemoryStore()
        val a = FakeBackend(store); val local = FakeLocal().also { it.rows["s1"] = survey("s1", 5) }
        val ca = controller(a, local = local)
        ca.signIn("me@example.com", "pw"); await(ca) { it.keyState == KeyState.NEEDS_CREATE }
        ca.createPassphrase("correct horse battery staple", "correct horse battery staple"); await(ca) { it.keyState == KeyState.READY }
        ca.syncNow(); await(ca) { it.lastSync != null }
        // the server only has ciphertext
        assertTrue("Kitchen" !in String(store.surveys.getValue("s1").second, Charsets.ISO_8859_1))

        val b = FakeBackend(store); val localB = FakeLocal(); val cb = controller(b, local = localB)
        cb.signIn("me@example.com", "pw"); await(cb) { it.keyState == KeyState.NEEDS_UNLOCK }
        cb.unlock("wrong wrong wrong wrong"); await(cb) { it.error != null }
        assertEquals("Wrong passphrase", cb.state.value.error); assertEquals(KeyState.NEEDS_UNLOCK, cb.state.value.keyState)
        cb.unlock("correct horse battery staple"); await(cb) { it.keyState == KeyState.READY }
        cb.syncNow(); await(cb) { it.lastSync != null }
        assertEquals("Kitchen", localB.rows.getValue("s1").name)
    }

    @Test fun mismatchedOrShortPassphraseIsRefused() {
        val b = FakeBackend(); val c = controller(b)
        c.signIn("me@example.com", "pw"); await(c) { it.keyState == KeyState.NEEDS_CREATE }
        c.createPassphrase("aaaa", "aaaa"); assertEquals("Use at least 12 characters", c.state.value.error)
        c.createPassphrase("correct horse battery staple", "different"); assertEquals("The two passphrases differ", c.state.value.error)
        assertNull(b.store.misc["key"])
    }

    @Test fun anExistingKeyIsNeverOverwritten() {
        val b = FakeBackend(); val c = controller(b)
        c.signIn("me@example.com", "pw"); await(c) { it.keyState == KeyState.NEEDS_CREATE }
        val other = byteArrayOf(1, 2, 3); b.store.misc["key"] = other          // another phone created it meanwhile
        c.createPassphrase("correct horse battery staple", "correct horse battery staple"); await(c) { it.error != null }
        assertTrue(other.contentEquals(b.store.misc["key"])); assertEquals(KeyState.NEEDS_UNLOCK, c.state.value.keyState)
    }

    @Test fun wrongPasswordShowsAFriendlyError() {
        val c = controller(FakeBackend())
        c.signIn("me@example.com", "nope"); await(c) { it.error != null }
        assertEquals("Wrong email or password", c.state.value.error)
    }

    @Test fun signOutForgetsTheKeyAndDeleteRemovesEverything() {
        val b = FakeBackend(); val v = MemoryVault(); val c = controller(b, v)
        c.signIn("me@example.com", "pw"); await(c) { it.keyState == KeyState.NEEDS_CREATE }
        c.createPassphrase("correct horse battery staple", "correct horse battery staple"); await(c) { it.keyState == KeyState.READY }
        assertNotNull(v.load("uid1"))
        c.signOut(); assertNull(v.load("uid1")); assertEquals(KeyState.NONE, c.state.value.keyState)
        c.signIn("me@example.com", "pw"); await(c) { it.keyState == KeyState.NEEDS_UNLOCK }
        c.unlock("correct horse battery staple"); await(c) { it.keyState == KeyState.READY }
        c.deleteEverything("bad"); await(c) { it.error != null }
        assertTrue(!b.deleted)
        c.clearMessage(); c.deleteEverything("pw"); await(c) { it.email == null }
        assertTrue(b.deleted); assertTrue(b.store.misc.isEmpty()); assertNull(v.load("uid1"))
    }

    @Test fun shareLinkOpensWithItsFragmentKeyOnly() {
        val b = FakeBackend(); val local = FakeLocal().also { it.rows["s1"] = survey("s1", 5) }; val c = controller(b, local = local)
        c.signIn("me@example.com", "pw"); await(c) { it.keyState == KeyState.NEEDS_CREATE }
        c.createPassphrase("correct horse battery staple", "correct horse battery staple"); await(c) { it.keyState == KeyState.READY }
        val url = runBlocking { c.share("s1") }!!
        val link = ShareLink.parse(url)!!
        val opened = SurveyBundle.decode(CloudCrypto.open(link.key, b.store.shared.getValue(link.objectId), link.objectId))
        assertEquals("Kitchen", opened.name)
    }
}
