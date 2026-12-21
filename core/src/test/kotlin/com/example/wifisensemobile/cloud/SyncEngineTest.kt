package com.example.wifisensemobile.cloud

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeStore : CloudStore {
    val entries = mutableMapOf<String, RemoteEntry>()
    val blobs = mutableMapOf<String, ByteArray>()
    val misc = mutableMapOf<String, ByteArray>()
    val shared = mutableMapOf<String, ByteArray>()
    override suspend fun list() = entries.values.toList()
    var failFor: String? = null
    override suspend fun getSurvey(syncId: String): ByteArray? { if (syncId == failFor) throw java.io.IOException("network"); return blobs[syncId] }
    override suspend fun putSurvey(syncId: String, updatedAt: Long, sealed: ByteArray) { blobs[syncId] = sealed; entries[syncId] = RemoteEntry(syncId, updatedAt, false, sealed.size.toLong()) }
    override suspend fun putTombstone(syncId: String, deletedAt: Long) { blobs.remove(syncId); entries[syncId] = RemoteEntry(syncId, deletedAt, true, 0) }
    override suspend fun getMisc(name: String) = misc[name]
    override suspend fun putMisc(name: String, sealed: ByteArray) { misc[name] = sealed }
    override suspend fun putShared(objectId: String, sealed: ByteArray) { shared[objectId] = sealed }
    override suspend fun deleteAllMine() { entries.clear(); blobs.clear(); misc.clear(); shared.clear() }
}

private class FakePhone : LocalSurveys {
    val surveys = mutableMapOf<String, SurveyBundle>()
    val tombstones = mutableMapOf<String, Long>()
    val diag = mutableListOf<BundleDiagnosis>()
    var lastExportWithPhoto: Boolean? = null
    fun edit(id: String, name: String, at: Long) { surveys[id] = (surveys[id] ?: bundle(id, at)).copy(name = name, updatedAt = at); tombstones.remove(id) }
    fun delete(id: String, at: Long) { surveys.remove(id); tombstones[id] = at }
    override suspend fun entries() = surveys.values.map { LocalEntry(it.syncId, it.updatedAt, false) } + tombstones.map { LocalEntry(it.key, it.value, true) }
    override suspend fun export(syncId: String, withPhoto: Boolean): SurveyBundle? { lastExportWithPhoto = withPhoto; return surveys[syncId]?.let { if (withPhoto) it else it.copy(backdropJpegBase64 = null) } }
    override suspend fun import(bundle: SurveyBundle) { surveys[bundle.syncId] = bundle; tombstones.remove(bundle.syncId) }
    override suspend fun deleteLocal(syncId: String) { surveys.remove(syncId) }
    override suspend fun diagnoses() = diag.toList()
    override suspend fun addDiagnoses(items: List<BundleDiagnosis>) { diag += items }
    val diagDeleted = mutableSetOf<Long>()
    fun deleteDiag(createdAt: Long) { diag.removeAll { it.createdAt == createdAt }; diagDeleted += createdAt }
    override suspend fun deletedDiagnoses() = diagDeleted.toSet()
    override suspend fun removeDiagnoses(createdAts: Set<Long>) { diag.removeAll { it.createdAt in createdAts }; diagDeleted += createdAts }
}

private fun bundle(id: String, at: Long) = SurveyBundle(syncId = id, updatedAt = at, name = "n", widthM = 4.0, lengthM = 3.0, hotspotX = 1.0, hotspotY = 1.0,
    hotspotSsid = "Net", hotspotBssid = "aa:bb:cc:dd:ee:ff", createdAt = 1, backdropJpegBase64 = "UEhPVE8=")

class SyncEngineTest {
    private val key = CloudCrypto.randomKey()
    private val store = FakeStore()
    private fun engine(p: FakePhone, k: ByteArray = key) = SyncEngine(p, store, k)
    private fun sync(p: FakePhone, o: SyncOptions = SyncOptions(), k: ByteArray = key) = runBlocking { engine(p, k).run(o) }

    private fun e(updated: Long, deleted: Boolean = false) = if (deleted) LocalEntry("a", updated, true) else LocalEntry("a", updated, false)
    private fun r(updated: Long, deleted: Boolean = false) = RemoteEntry("a", updated, deleted, 1)

    @Test fun plannerDecisionTable() {
        assertEquals(SyncAction.UPLOAD, SyncPlanner.decide(e(5), null))
        assertEquals(SyncAction.DOWNLOAD, SyncPlanner.decide(null, r(5)))
        assertEquals(SyncAction.NONE, SyncPlanner.decide(null, r(5, true)))
        assertEquals(SyncAction.TOMBSTONE_UP, SyncPlanner.decide(e(5, true), null))
        assertEquals(SyncAction.UPLOAD, SyncPlanner.decide(e(6), r(5)))
        assertEquals(SyncAction.DOWNLOAD, SyncPlanner.decide(e(4), r(5)))
        assertEquals(SyncAction.NONE, SyncPlanner.decide(e(5), r(5)))
        assertEquals(SyncAction.DELETE_LOCAL, SyncPlanner.decide(e(5), r(6, true)))
        assertEquals(SyncAction.UPLOAD, SyncPlanner.decide(e(7), r(6, true)))      // edited after the deletion: the edit wins
        assertEquals(SyncAction.TOMBSTONE_UP, SyncPlanner.decide(e(6, true), r(5)))
        assertEquals(SyncAction.DOWNLOAD, SyncPlanner.decide(e(5, true), r(6)))
        assertEquals(SyncAction.NONE, SyncPlanner.decide(e(5, true), r(6, true)))
    }

    @Test fun surveyTravelsFromOnePhoneToAnother() {
        val a = FakePhone().also { it.edit("s1", "Kitchen", 10) }; val b = FakePhone()
        assertEquals(1, sync(a).uploaded)
        val res = sync(b)
        assertEquals(1, res.downloaded); assertTrue(res.ok)
        assertEquals("Kitchen", b.surveys.getValue("s1").name)
        val again = sync(b)
        assertEquals(0, again.downloaded + again.uploaded)
    }

    @Test fun newerEditWinsOnBothPhones() {
        val a = FakePhone().also { it.edit("s1", "v1", 10) }; val b = FakePhone()
        sync(a); sync(b)
        b.edit("s1", "v2 from B", 20); a.edit("s1", "v1.5 from A", 15)
        sync(b); sync(a)
        assertEquals("v2 from B", a.surveys.getValue("s1").name)
        sync(b)
        assertEquals("v2 from B", b.surveys.getValue("s1").name)
    }

    @Test fun deletionReachesTheOtherPhoneAndRemovesTheCloudBlob() {
        val a = FakePhone().also { it.edit("s1", "x", 10) }; val b = FakePhone()
        sync(a); sync(b)
        a.delete("s1", 30); sync(a)
        assertNull(store.blobs["s1"])
        assertEquals(1, sync(b).deletedHere)
        assertTrue(b.surveys.isEmpty())
    }

    @Test fun editAfterDeletionBringsTheSurveyBack() {
        val a = FakePhone().also { it.edit("s1", "x", 10) }; val b = FakePhone()
        sync(a); sync(b)
        a.delete("s1", 30); sync(a)
        b.edit("s1", "kept", 40)
        sync(b); sync(a)
        assertEquals("kept", a.surveys.getValue("s1").name)
    }

    @Test fun uploadOnlyAndDownloadOnlyRespectTheToggles() {
        val a = FakePhone().also { it.edit("s1", "x", 10) }; val b = FakePhone().also { it.edit("s2", "y", 11) }
        sync(a)
        sync(b, SyncOptions(upload = true, download = false))
        assertEquals(setOf("s2"), b.surveys.keys)
        assertEquals(setOf("s1", "s2"), store.entries.keys)
        sync(a, SyncOptions(upload = false, download = true))
        assertEquals(setOf("s1", "s2"), a.surveys.keys)
    }

    @Test fun photoOnlyTravelsWhenAsked() {
        val a = FakePhone().also { it.edit("s1", "x", 10) }
        sync(a, SyncOptions(photos = false))
        assertEquals(false, a.lastExportWithPhoto)
        val b = FakePhone(); sync(b)
        assertNull(b.surveys.getValue("s1").backdropJpegBase64)
    }

    @Test fun damagedOrForeignObjectIsReportedAndOthersStillSync() {
        val a = FakePhone().also { it.edit("s1", "x", 10); it.edit("s2", "y", 11) }; sync(a)
        store.blobs["s1"] = store.blobs.getValue("s1").also { it[20] = (it[20].toInt() xor 1).toByte() }
        val b = FakePhone(); val res = sync(b)
        assertFalse(res.ok); assertEquals(1, res.downloaded); assertNotNull(b.surveys["s2"]); assertNull(b.surveys["s1"])
        val wrong = sync(FakePhone(), k = CloudCrypto.randomKey())
        assertEquals(0, wrong.downloaded); assertEquals(2, wrong.problems.size)
    }

    @Test fun swappedBlobIsRejected() {                      // the server swaps two ciphertexts: the object id in the AAD catches it
        val a = FakePhone().also { it.edit("s1", "x", 10); it.edit("s2", "y", 11) }; sync(a)
        val t = store.blobs.getValue("s1"); store.blobs["s1"] = store.blobs.getValue("s2"); store.blobs["s2"] = t
        val res = sync(FakePhone()); assertEquals(0, res.downloaded); assertEquals(2, res.problems.size)
    }

    @Test fun deletedDiagnosesStayDeletedOnEveryPhone() {
        val d1 = BundleDiagnosis(1, "", "Net", "Weak", "[]"); val d2 = BundleDiagnosis(2, "", "Net", "Busy", "[]")
        val a = FakePhone().also { it.diag += d1; it.diag += d2 }; val b = FakePhone()
        val o = SyncOptions(diagnoses = true)
        sync(a, o); sync(b, o); assertEquals(2, b.diag.size)
        b.deleteDiag(1); sync(b, o)                       // the deletion reaches the cloud...
        sync(a, o); assertEquals(listOf(d2), a.diag)      // ...and the other phone
        sync(b, o); assertEquals(listOf(d2), b.diag)      // nobody brings it back
    }

    @Test fun oneBadObjectIsSkippedNotFatal() {
        val a = FakePhone().also { it.edit("s1", "A", 10); it.edit("s2", "B", 10) }; val b = FakePhone()
        sync(a); store.failFor = "s1"
        val res = sync(b)
        assertEquals(1, res.downloaded); assertEquals(1, res.problems.size); assertEquals("B", b.surveys.getValue("s2").name)
    }

    @Test fun diagnosesMergeAsAUnion() {
        val d1 = BundleDiagnosis(1, "", "Net", "Weak", "[]"); val d2 = BundleDiagnosis(2, "", "Net", "Busy", "[]")
        val a = FakePhone().also { it.diag += d1 }; val b = FakePhone().also { it.diag += d2 }
        val o = SyncOptions(diagnoses = true)
        sync(a, o); sync(b, o); sync(a, o)
        assertEquals(setOf(d1, d2), a.diag.toSet()); assertEquals(setOf(d1, d2), b.diag.toSet()); assertEquals(2, a.diag.size)
    }

    @Test fun serverHoldsOnlyCiphertextAndIds() {
        val a = FakePhone().also { it.edit("s1", "Kitchen", 10) }; sync(a, SyncOptions(photos = true))
        val all = String(store.blobs.getValue("s1"), Charsets.ISO_8859_1)
        assertTrue("Kitchen" !in all && "Net" !in all && "aa:bb" !in all)
    }
}
