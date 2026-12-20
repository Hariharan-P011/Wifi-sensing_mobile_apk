package com.example.wifisensemobile.cloud

/** What the server knows about one survey: an opaque id, a timestamp, a size. Never a name, SSID or BSSID. */
data class RemoteEntry(val syncId: String, val updatedAt: Long, val deleted: Boolean, val size: Long)

/** The signed-in user's cloud space. Everything passed in or out of it is already encrypted ("sealed"). */
interface CloudStore {
    suspend fun list(): List<RemoteEntry>
    suspend fun getSurvey(syncId: String): ByteArray?
    suspend fun putSurvey(syncId: String, updatedAt: Long, sealed: ByteArray)
    /** Marks a survey as deleted (and removes its data) so the deletion reaches the user's other phones. */
    suspend fun putTombstone(syncId: String, deletedAt: Long)
    /** Small named objects: "key" (the wrapped data key) and "diagnoses". */
    suspend fun getMisc(name: String): ByteArray?
    suspend fun putMisc(name: String, sealed: ByteArray)
    /** A shared copy of one survey, readable by anyone who has the object id (and the key, which the server never sees). */
    suspend fun putShared(objectId: String, sealed: ByteArray)
    /** Deletes every object of this user (surveys, misc, shared copies and their metadata), not the account. */
    suspend fun deleteAllMine()
}

/** Largest object the rules and the app accept. */
const val MAX_OBJECT_BYTES = 6L * 1024 * 1024
