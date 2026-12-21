package com.example.wifisensemobile.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.wifisensemobile.data.BackdropFiles
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.database.DiagnosisDao
import com.example.wifisensemobile.database.DiagnosisEntity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The phone's side of a sync, over Room, the private photo folder and the diagnosis history. */
class RoomLocalSurveys(private val repo: SurveyRepository, private val files: BackdropFiles, private val diagnoses: DiagnosisDao) : LocalSurveys {
    override suspend fun entries() = repo.syncEntries()

    override suspend fun export(syncId: String, withPhoto: Boolean): SurveyBundle? {
        val (bundle, file) = repo.exportBundle(syncId) ?: return null
        val photo = if (withPhoto && file != null) files.readBytes(file) else null
        return if (photo != null) bundle.copy(backdropJpegBase64 = java.util.Base64.getEncoder().encodeToString(photo)) else bundle
    }

    override suspend fun import(bundle: SurveyBundle) {
        val stored = bundle.backdropJpegBase64?.let { b64 -> try { files.saveBytes(java.util.Base64.getDecoder().decode(b64)) } catch (_: IllegalArgumentException) { null } }
        repo.importBundle(bundle, stored)?.let(files::delete)
    }

    override suspend fun deleteLocal(syncId: String) { repo.deleteFromCloud(syncId)?.let(files::delete) }

    override suspend fun diagnoses() = diagnoses.all().map { BundleDiagnosis(it.createdAt, it.label, it.ssid, it.summary, it.findings) }

    override suspend fun deletedDiagnoses() = diagnoses.deletedTombstones().mapNotNull { it.removePrefix("diag:").toLongOrNull() }.toSet()

    override suspend fun removeDiagnoses(createdAts: Set<Long>) {
        if (createdAts.isEmpty()) return
        createdAts.forEach { diagnoses.insertTombstone(com.example.wifisensemobile.database.SyncTombstoneEntity("diag:$it", System.currentTimeMillis())) }
        diagnoses.deleteByCreatedAt(createdAts.toList())
    }

    override suspend fun addDiagnoses(items: List<BundleDiagnosis>) {
        for (d in items) diagnoses.insert(DiagnosisEntity(createdAt = d.createdAt, label = d.label, ssid = d.ssid, summary = d.summary, findings = d.findings))
    }
}

/** Where the unwrapped data key lives on this phone (so the passphrase is asked once per sign-in, not every sync). */
interface KeyVault {
    fun load(uid: String): ByteArray?
    fun store(uid: String, key: ByteArray)
    fun clear(uid: String)
}

/** The data key, encrypted with a non-exportable AES key in the Android Keystore; the ciphertext sits in private preferences. */
class KeystoreKeyVault(context: Context) : KeyVault {
    private val prefs = context.applicationContext.getSharedPreferences("cloud_keys", Context.MODE_PRIVATE)

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }

    override fun load(uid: String): ByteArray? = try {
        val raw = Base64.decode(prefs.getString(uid, null) ?: return null, Base64.NO_WRAP)
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, raw, 0, 12)); doFinal(raw, 12, raw.size - 12)
        }
    } catch (_: Exception) { null }       // key lost (for example a restored phone): the user enters the passphrase again

    override fun store(uid: String, key: ByteArray) {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, wrapKey()) }
        prefs.edit().putString(uid, Base64.encodeToString(c.iv + c.doFinal(key), Base64.NO_WRAP)).apply()
    }

    override fun clear(uid: String) { prefs.edit().remove(uid).apply() }

    private companion object { const val ALIAS = "wifisense_cloud_data_key" }
}

/** The user's cloud choices. */
interface CloudPrefs {
    var backup: Boolean
    var sync: Boolean
    var photos: Boolean
    var diagnoses: Boolean
    var periodic: Boolean
    var lastSyncAt: Long
    var lastSyncText: String?
}

class SharedCloudPrefs(context: Context) : CloudPrefs {
    private val p = context.applicationContext.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    override var backup get() = p.getBoolean("backup", true); set(v) = p.edit().putBoolean("backup", v).apply()
    override var sync get() = p.getBoolean("sync", true); set(v) = p.edit().putBoolean("sync", v).apply()
    override var photos get() = p.getBoolean("photos", false); set(v) = p.edit().putBoolean("photos", v).apply()
    override var diagnoses get() = p.getBoolean("diagnoses", false); set(v) = p.edit().putBoolean("diagnoses", v).apply()
    override var periodic get() = p.getBoolean("periodic", false); set(v) = p.edit().putBoolean("periodic", v).apply()
    override var lastSyncAt get() = p.getLong("lastSyncAt", 0); set(v) = p.edit().putLong("lastSyncAt", v).apply()
    override var lastSyncText get() = p.getString("lastSyncText", null); set(v) = p.edit().putString("lastSyncText", v).apply()
}
