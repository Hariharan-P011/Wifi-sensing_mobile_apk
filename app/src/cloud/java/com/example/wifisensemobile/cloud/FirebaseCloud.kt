package com.example.wifisensemobile.cloud

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.EmailAuthProvider
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel(kotlin.coroutines.cancellation.CancellationException("Task cancelled")) }
}

/**
 * Email + password sign-in (works once "Email/Password" is enabled in the Firebase console; no other setup) and Sign in with Google
 * (needs the Google provider enabled, this app's SHA-1 registered, and google-services.json downloaded after that: docs/CLOUD_SETUP.md).
 */
class FirebaseCloud private constructor() : CloudBackend {
    private val auth get() = FirebaseAuth.getInstance()
    private val db get() = FirebaseFirestore.getInstance()
    private val storage get() = FirebaseStorage.getInstance()

    override val configured = true
    override val googleSupported = true
    private val _user = MutableStateFlow<CloudUser?>(null)
    override val user: StateFlow<CloudUser?> = _user

    private fun current() = auth.currentUser?.let { u -> u.email?.let { CloudUser(u.uid, it, u.providerData.any { p -> p.providerId == EmailAuthProvider.PROVIDER_ID }) } }

    init {
        _user.value = current()      // available at once, so a background sync does not wait for the listener
        auth.addAuthStateListener { _user.value = current() }
    }

    override suspend fun signIn(email: String, password: String) { auth.signInWithEmailAndPassword(email, password).await() }
    override suspend fun register(email: String, password: String) { auth.createUserWithEmailAndPassword(email, password).await() }
    override suspend fun signInWithGoogle(activity: Context) { auth.signInWithCredential(GoogleAuthProvider.getCredential(googleIdToken(activity), null)).await() }

    override suspend fun reauthenticateWithGoogle(activity: Context) {
        val u = auth.currentUser ?: throw CloudException("Not signed in")
        u.reauthenticate(GoogleAuthProvider.getCredential(googleIdToken(activity), null)).await()
    }

    /** Shows the Google account sheet and returns the ID token. Failures become messages for the user. */
    private suspend fun googleIdToken(activity: Context): String {
        val res = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)       // generated from google-services.json once the Google provider is on
        val webClientId = if (res != 0) activity.getString(res) else ""
        if (webClientId.isBlank()) throw CloudException("Google sign-in is not set up in this build. Enable the Google provider in Firebase, add this build's SHA-1, and download google-services.json again (docs/CLOUD_SETUP.md).")
        val request = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build()).build()
        val cred = try { CredentialManager.create(activity).getCredential(activity, request).credential }
        catch (e: GetCredentialCancellationException) { throw CloudException("Google sign-in cancelled") }
        catch (e: NoCredentialException) { throw CloudException("No Google account on this phone. Add one in the phone's Settings, then try again.") }
        catch (e: GetCredentialException) { throw CloudException("Google sign-in failed: ${e.message?.take(80) ?: e.type}") }
        if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) return GoogleIdTokenCredential.createFrom(cred.data).idToken
        throw CloudException("Unexpected answer from Google sign-in")
    }

    override fun signOut() = auth.signOut()

    override fun store(): CloudStore? = auth.currentUser?.let { FirebaseStore(it.uid) }

    override suspend fun getShared(objectId: String): ByteArray? = try {
        storage.reference.child("shared/$objectId").getBytes(MAX_OBJECT_BYTES).await()
    } catch (e: com.google.firebase.storage.StorageException) {
        if (e.errorCode == com.google.firebase.storage.StorageException.ERROR_OBJECT_NOT_FOUND) null else throw e
    }

    override suspend fun deleteAccountAndData(password: String) {
        val u = auth.currentUser ?: error("Not signed in")
        if (u.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID }) u.reauthenticate(EmailAuthProvider.getCredential(u.email.orEmpty(), password)).await()   // account deletion needs a recent sign-in (a Google user was just re-checked by the controller)
        FirebaseStore(u.uid).deleteAllMine()
        u.delete().await()
    }

    private inner class FirebaseStore(private val uid: String) : CloudStore {
        private val surveys get() = db.collection("users").document(uid).collection("surveys")
        private val shares get() = db.collection("users").document(uid).collection("shares")
        private fun blob(path: String) = storage.reference.child("users/$uid/$path")

        override suspend fun list(): List<RemoteEntry> = surveys.get().await().documents.mapNotNull { d ->
            RemoteEntry(d.id, d.getLong("updatedAt") ?: return@mapNotNull null, d.getBoolean("deleted") == true, d.getLong("size") ?: 0)
        }

        override suspend fun getSurvey(syncId: String): ByteArray? = try {
            blob("surveys/$syncId").getBytes(MAX_OBJECT_BYTES).await()
        } catch (e: com.google.firebase.storage.StorageException) {
            if (e.errorCode == com.google.firebase.storage.StorageException.ERROR_OBJECT_NOT_FOUND) null else throw e
        }

        override suspend fun putSurvey(syncId: String, updatedAt: Long, sealed: ByteArray) {
            blob("surveys/$syncId").putBytes(sealed).await()
            surveys.document(syncId).set(mapOf("updatedAt" to updatedAt, "deleted" to false, "size" to sealed.size.toLong())).await()
        }

        override suspend fun putTombstone(syncId: String, deletedAt: Long) {
            surveys.document(syncId).set(mapOf("updatedAt" to deletedAt, "deleted" to true, "size" to 0L)).await()
            runCatching { blob("surveys/$syncId").delete().await() }
        }

        override suspend fun getMisc(name: String): ByteArray? = try {
            blob("misc/$name").getBytes(MAX_OBJECT_BYTES).await()
        } catch (e: com.google.firebase.storage.StorageException) {
            if (e.errorCode == com.google.firebase.storage.StorageException.ERROR_OBJECT_NOT_FOUND) null else throw e
        }

        override suspend fun putMisc(name: String, sealed: ByteArray) { blob("misc/$name").putBytes(sealed).await() }

        override suspend fun putShared(objectId: String, sealed: ByteArray) {
            val meta = StorageMetadata.Builder().setCustomMetadata("owner", uid).build()
            storage.reference.child("shared/$objectId").putBytes(sealed, meta).await()
            shares.document(objectId).set(mapOf("size" to sealed.size.toLong())).await()
        }

        override suspend fun deleteAllMine() {
            for (d in surveys.get().await().documents) { runCatching { blob("surveys/${d.id}").delete().await() }; d.reference.delete().await() }
            for (n in listOf("key", "diagnoses")) runCatching { blob("misc/$n").delete().await() }
            for (d in shares.get().await().documents) { runCatching { storage.reference.child("shared/${d.id}").delete().await() }; d.reference.delete().await() }
        }
    }

    companion object {
        /** Null when the build has no Firebase config (no google-services.json). */
        fun createOrNull(context: Context): FirebaseCloud? =
            if (FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null) FirebaseCloud() else null
    }
}
