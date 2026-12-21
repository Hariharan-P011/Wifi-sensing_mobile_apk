package com.example.wifisensemobile.cloud

/** One survey on this phone: live ([deleted] false) or a tombstone left by deleting it. */
data class LocalEntry(val syncId: String, val updatedAt: Long, val deleted: Boolean)

/** The phone's side of a sync (Room in the app, a fake in tests). */
interface LocalSurveys {
    suspend fun entries(): List<LocalEntry>
    suspend fun export(syncId: String, withPhoto: Boolean): SurveyBundle?
    /** Insert or replace by syncId, keeping the bundle's updatedAt, and clear any tombstone for it. */
    suspend fun import(bundle: SurveyBundle)
    suspend fun deleteLocal(syncId: String)
    suspend fun diagnoses(): List<BundleDiagnosis>
    suspend fun addDiagnoses(items: List<BundleDiagnosis>)
    /** createdAt of every Diagnose run deleted on this phone (tombstones), so a sync does not bring them back. */
    suspend fun deletedDiagnoses(): Set<Long> = emptySet()
    /** Removes runs another phone deleted. */
    suspend fun removeDiagnoses(createdAts: Set<Long>) {}
}

data class SyncOptions(val upload: Boolean = true, val download: Boolean = true, val photos: Boolean = false, val diagnoses: Boolean = false)

data class SyncResult(val uploaded: Int = 0, val downloaded: Int = 0, val deletedHere: Int = 0, val deletedInCloud: Int = 0, val problems: List<String> = emptyList()) {
    val ok get() = problems.isEmpty()
    fun summary() = "$uploaded sent, $downloaded received, ${deletedHere + deletedInCloud} deleted" + if (problems.isEmpty()) "" else ", ${problems.size} problem(s): ${problems.first()}"
}

enum class SyncAction { NONE, UPLOAD, DOWNLOAD, DELETE_LOCAL, TOMBSTONE_UP }

/** Last write wins per survey by `updatedAt`; a deletion beats an older edit, an edit made after the deletion beats the deletion. */
object SyncPlanner {
    fun decide(l: LocalEntry?, r: RemoteEntry?): SyncAction = when {
        l == null && r == null -> SyncAction.NONE
        l == null -> if (r!!.deleted) SyncAction.NONE else SyncAction.DOWNLOAD
        r == null -> if (l.deleted) SyncAction.TOMBSTONE_UP else SyncAction.UPLOAD
        !l.deleted && !r.deleted -> when { l.updatedAt > r.updatedAt -> SyncAction.UPLOAD; l.updatedAt < r.updatedAt -> SyncAction.DOWNLOAD; else -> SyncAction.NONE }
        !l.deleted && r.deleted -> if (r.updatedAt >= l.updatedAt) SyncAction.DELETE_LOCAL else SyncAction.UPLOAD
        l.deleted && !r.deleted -> if (l.updatedAt >= r.updatedAt) SyncAction.TOMBSTONE_UP else SyncAction.DOWNLOAD
        else -> SyncAction.NONE
    }
}

/** Reconciles this phone with the cloud store. One bad object (damaged, wrong key, too big) is reported and skipped, never fatal. */
class SyncEngine(private val local: LocalSurveys, private val store: CloudStore, private val dataKey: ByteArray) {
    suspend fun run(o: SyncOptions): SyncResult {
        var up = 0; var down = 0; var delHere = 0; var delCloud = 0
        val problems = mutableListOf<String>()
        val locals = local.entries().associateBy { it.syncId }
        val remotes = store.list().associateBy { it.syncId }
        for (id in (locals.keys + remotes.keys).sorted()) {
            try {
                when (SyncPlanner.decide(locals[id], remotes[id])) {
                    SyncAction.UPLOAD -> if (o.upload) { if (upload(id, o.photos)) up++ else problems += "$id: could not be exported" }
                    SyncAction.TOMBSTONE_UP -> if (o.upload) { store.putTombstone(id, locals.getValue(id).updatedAt); delCloud++ }
                    SyncAction.DOWNLOAD -> if (o.download) { download(id, remotes.getValue(id)); down++ }
                    SyncAction.DELETE_LOCAL -> if (o.download) { local.deleteLocal(id); delHere++ }
                    SyncAction.NONE -> {}
                }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {          // damaged object, no connection for this one, ...: report it and go on with the others
                problems += "$id: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        if (o.diagnoses) try { syncDiagnoses(o) } catch (e: CloudCryptoException) { problems += "diagnoses: ${e.message}" }
        return SyncResult(up, down, delHere, delCloud, problems)
    }

    private suspend fun upload(id: String, photos: Boolean): Boolean {
        var bundle = local.export(id, photos) ?: return false
        var sealed = CloudCrypto.seal(dataKey, SurveyBundle.encode(bundle), id)
        if (sealed.size > MAX_OBJECT_BYTES && bundle.backdropJpegBase64 != null) {      // too big with the photo: send the survey without it
            bundle = bundle.copy(backdropJpegBase64 = null)
            sealed = CloudCrypto.seal(dataKey, SurveyBundle.encode(bundle), id)
        }
        if (sealed.size > MAX_OBJECT_BYTES) throw CloudCryptoException("too large to upload")
        store.putSurvey(id, bundle.updatedAt, sealed)
        return true
    }

    private suspend fun download(id: String, r: RemoteEntry) {
        if (r.size > MAX_OBJECT_BYTES) throw CloudCryptoException("too large")
        val sealed = store.getSurvey(id) ?: throw CloudCryptoException("missing in the cloud")
        val bundle = SurveyBundle.decode(CloudCrypto.open(dataKey, sealed, id))
        if (bundle.syncId != id) throw CloudCryptoException("object id mismatch")
        local.import(bundle.copy(updatedAt = r.updatedAt))
    }

    private fun BundleDiagnosis.key() = Triple(createdAt, ssid, summary)

    private suspend fun syncDiagnoses(o: SyncOptions) {
        val archive = store.getMisc(DIAG)?.let { DiagnosisArchive.decode(CloudCrypto.open(dataKey, it, DIAG)) }
        val remote = archive?.items.orEmpty()
        val remoteDeleted = archive?.deleted.orEmpty().toSet()
        val mine = local.diagnoses()
        val gone = remoteDeleted + local.deletedDiagnoses()          // deleted on either side: stays deleted (a run is identified by its createdAt)
        val remoteKeys = remote.map { it.key() }.toSet(); val myKeys = mine.map { it.key() }.toSet()
        if (o.download) {
            local.removeDiagnoses(mine.map { it.createdAt }.filter { it in remoteDeleted }.toSet())
            local.addDiagnoses(remote.filter { it.key() !in myKeys && it.createdAt !in gone })
        }
        if (o.upload) {
            val merged = (remote + mine.filter { it.key() !in remoteKeys }).filter { it.createdAt !in gone }
            if (merged.size != remote.size || gone != remoteDeleted) {
                store.putMisc(DIAG, CloudCrypto.seal(dataKey, DiagnosisArchive.encode(DiagnosisArchive(items = merged, deleted = gone.sorted())), DIAG))
            }
        }
    }

    companion object { const val DIAG = "diagnoses" }
}
