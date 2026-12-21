package com.example.wifisensemobile.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class CloudUser(val uid: String, val email: String)

/** The cloud account and storage. [NoCloud] is used when the build has no Firebase config; the offline flavour uses OfflineCloud. */
interface CloudBackend {
    /** False when this build has no `google-services.json`: the UI says so and offers nothing. */
    val configured: Boolean
    /** What Settings says when [configured] is false. */
    val unavailableText: String get() = "Cloud not set up in this build"
    val user: StateFlow<CloudUser?>
    suspend fun signIn(email: String, password: String)
    suspend fun register(email: String, password: String)
    fun signOut()
    /** The signed-in user's store, or null when signed out. */
    fun store(): CloudStore?
    /** Reads a shared object; needs no account. */
    suspend fun getShared(objectId: String): ByteArray?
    /** Deletes all cloud data, then the auth user (re-checks the password first). */
    suspend fun deleteAccountAndData(password: String)
}

object NoCloud : CloudBackend {
    override val configured = false
    override val user: StateFlow<CloudUser?> = MutableStateFlow(null)
    override suspend fun signIn(email: String, password: String) = error("Cloud not set up in this build")
    override suspend fun register(email: String, password: String) = error("Cloud not set up in this build")
    override fun signOut() {}
    override fun store(): CloudStore? = null
    override suspend fun getShared(objectId: String): ByteArray? = null
    override suspend fun deleteAccountAndData(password: String) = error("Cloud not set up in this build")
}
