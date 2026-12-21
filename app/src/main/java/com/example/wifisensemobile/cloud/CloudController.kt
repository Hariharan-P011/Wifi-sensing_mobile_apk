package com.example.wifisensemobile.cloud

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

enum class KeyState { NONE, NEEDS_CREATE, NEEDS_UNLOCK, READY }

/** Everything the Settings cloud section shows. Plain data, so screenshot tests can drive it with fakes. */
data class CloudUiState(
    val configured: Boolean = false,
    val googleSupported: Boolean = false,
    val usesPassword: Boolean = true,
    val unavailableText: String = "Cloud not set up in this build",
    val email: String? = null,
    val keyState: KeyState = KeyState.NONE,
    val backup: Boolean = true, val sync: Boolean = true, val photos: Boolean = false, val diagnoses: Boolean = false, val periodic: Boolean = false,
    val lastSync: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null
) {
    val signedIn get() = email != null
}

/**
 * Sign-in, recovery passphrase, sync and deletion, between the Settings screen and the [CloudBackend].
 * The data key is random; the passphrase only wraps it (see [KeyWrap]). Slow crypto runs on a background dispatcher.
 */
class CloudController(
    private val backend: CloudBackend, private val vault: KeyVault, private val prefs: CloudPrefs, private val local: LocalSurveys,
    private val scope: CoroutineScope, private val clock: () -> Long = System::currentTimeMillis,
    /** Turns the periodic background sync on or off (WorkManager in the app). */
    private val schedule: (Boolean) -> Unit = {}
) {
    private val _state = MutableStateFlow(
        CloudUiState(configured = backend.configured, googleSupported = backend.googleSupported, unavailableText = backend.unavailableText, backup = prefs.backup, sync = prefs.sync, photos = prefs.photos, diagnoses = prefs.diagnoses, periodic = prefs.periodic, lastSync = prefs.lastSyncText)
    )
    val state: StateFlow<CloudUiState> = _state.asStateFlow()

    init {
        if (backend.configured) scope.launch { backend.user.collectLatest { u -> onUser(u) } }
    }

    private suspend fun onUser(u: CloudUser?) {
        if (u == null) { _state.update { it.copy(email = null, keyState = KeyState.NONE) }; return }
        _state.update { it.copy(email = u.email, usesPassword = u.usesPassword) }
        if (vault.load(u.uid) != null) { _state.update { it.copy(keyState = KeyState.READY) }; return }
        try {
            val has = backend.store()?.getMisc(KEY_NAME) != null
            _state.update { it.copy(keyState = if (has) KeyState.NEEDS_UNLOCK else KeyState.NEEDS_CREATE) }
        } catch (e: Exception) { fail(e) }
    }

    private fun fail(e: Throwable) = _state.update { it.copy(busy = false, message = null, error = friendly(e)) }

    private fun friendly(e: Throwable): String = when {
        e is CloudCryptoException || e is CloudException -> e.message ?: "Encryption problem"
        e.message?.contains("password", true) == true || e.message?.contains("credential", true) == true -> "Wrong email or password"
        e.message?.contains("network", true) == true -> "No connection. Try again later."
        else -> e.message?.take(120) ?: "Something went wrong"
    }

    private fun run(msg: String? = null, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, message = msg, error = null) }
        scope.launch {
            try { block(); _state.update { it.copy(busy = false) } } catch (e: Exception) { fail(e) }
        }
    }

    fun signIn(email: String, password: String) = run("Signing in...") { backend.signIn(email.trim(), password); _state.update { it.copy(message = null) } }
    fun signInWithGoogle(activity: android.content.Context) = run("Signing in with Google...") { backend.signInWithGoogle(activity); _state.update { it.copy(message = null) } }
    fun register(email: String, password: String) = run("Creating account...") { backend.register(email.trim(), password); _state.update { it.copy(message = null) } }

    fun signOut() {
        backend.user.value?.let { vault.clear(it.uid) }     // the data key leaves this phone; the passphrase is needed again to sign back in
        backend.signOut(); schedule(false)
        _state.update { it.copy(email = null, keyState = KeyState.NONE, message = null, error = null, periodic = false) }
        prefs.periodic = false
    }

    /** First time: makes the random data key, wraps it with the passphrase and uploads the wrapped copy. */
    fun createPassphrase(passphrase: String, again: String) {
        if (passphrase != again) { _state.update { it.copy(error = "The two passphrases differ") }; return }
        if (PassphraseStrength.rate(passphrase) == PassphraseStrength.Level.TOO_SHORT) { _state.update { it.copy(error = "Use at least 12 characters") }; return }
        val u = backend.user.value ?: return
        run("Creating key...") {
            val key = CloudCrypto.randomKey()
            val record = withContext(Dispatchers.Default) { KeyWrap.wrap(key, passphrase) }
            if (backend.store()!!.getMisc(KEY_NAME) != null) {      // another phone made one meanwhile: never overwrite it (that would lock out its data)
                _state.update { it.copy(keyState = KeyState.NEEDS_UNLOCK) }
                throw CloudCryptoException("This account already has a recovery passphrase. Enter it to unlock.")
            }
            backend.store()!!.putMisc(KEY_NAME, record)
            vault.store(u.uid, key)
            _state.update { it.copy(keyState = KeyState.READY, message = "Recovery passphrase set") }
        }
    }

    /** Another phone or a reinstall: the passphrase opens the wrapped key stored in the cloud. */
    fun unlock(passphrase: String) {
        val u = backend.user.value ?: return
        run("Checking passphrase...") {
            val record = backend.store()!!.getMisc(KEY_NAME) ?: throw CloudCryptoException("No key in the cloud yet")
            val key = try { withContext(Dispatchers.Default) { KeyWrap.unwrap(record, passphrase) } } catch (e: CloudCryptoException) { throw CloudCryptoException("Wrong passphrase") }
            vault.store(u.uid, key)
            _state.update { it.copy(keyState = KeyState.READY, message = "Unlocked") }
        }
    }

    fun setBackup(v: Boolean) { prefs.backup = v; _state.update { it.copy(backup = v) } }
    fun setSync(v: Boolean) { prefs.sync = v; _state.update { it.copy(sync = v) } }
    fun setPhotos(v: Boolean) { prefs.photos = v; _state.update { it.copy(photos = v) } }
    fun setDiagnoses(v: Boolean) { prefs.diagnoses = v; _state.update { it.copy(diagnoses = v) } }
    fun setPeriodic(v: Boolean) { prefs.periodic = v; schedule(v); _state.update { it.copy(periodic = v) } }

    fun syncNow() = run("Syncing...") { _state.update { it.copy(message = null, lastSync = doSync()) } }

    /** One sync with the saved choices. Returns the status line; used by the button and the background worker. */
    suspend fun doSync(): String {
        val u = backend.user.value ?: throw CloudCryptoException("Not signed in")
        val key = vault.load(u.uid) ?: throw CloudCryptoException("Enter the recovery passphrase first")
        val store = backend.store() ?: throw CloudCryptoException("Not signed in")
        if (!prefs.backup && !prefs.sync) throw CloudCryptoException("Turn on backup or sync first")
        val res = withContext(Dispatchers.Default) { SyncEngine(local, store, key).run(SyncOptions(prefs.backup, prefs.sync, prefs.photos, prefs.diagnoses)) }
        val text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(clock())) + ": " + res.summary()
        prefs.lastSyncAt = clock(); prefs.lastSyncText = text
        return text
    }

    /** Uploads an encrypted copy and returns the link (the key is only in its fragment). Null if cloud is not ready. */
    suspend fun share(syncId: String): String? {
        val u = backend.user.value ?: return null
        if (vault.load(u.uid) == null) return null
        val bundle = local.export(syncId, true) ?: return null
        val link = ShareLink(ShareLink.newObjectId(), CloudCrypto.randomKey())
        backend.store()!!.putShared(link.objectId, CloudCrypto.seal(link.key, SurveyBundle.encode(bundle), link.objectId))
        return link.toUrl()
    }

    /** Deletes Storage + Firestore data, then the auth user. [password] is re-checked by the backend; a Google account confirms with the Google sheet instead ([activity]). */
    fun deleteEverything(password: String, activity: android.content.Context? = null) {
        val u = backend.user.value ?: return
        run("Deleting cloud data...") {
            if (!u.usesPassword) backend.reauthenticateWithGoogle(activity ?: throw CloudException("Open Settings to confirm with Google"))
            backend.deleteAccountAndData(password)
            vault.clear(u.uid); schedule(false); prefs.periodic = false; prefs.lastSyncText = null; prefs.lastSyncAt = 0
            _state.update { it.copy(email = null, keyState = KeyState.NONE, periodic = false, lastSync = null, message = "Cloud data and account deleted") }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null, error = null) }

    private companion object { const val KEY_NAME = "key" }
}
