package com.example.wifisensemobile.cloud

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One survey as it travels to the cloud (before encryption). Mirrors the database rows but has no Android or Room types. */
@Serializable
data class SurveyBundle(
    val format: Int = FORMAT,
    val syncId: String,
    val updatedAt: Long,
    val name: String,
    val widthM: Double, val lengthM: Double,
    val hotspotX: Double, val hotspotY: Double, val hotspotSsid: String, val hotspotBssid: String,
    val createdAt: Long, val floor: Int = 0,
    val backdropMPerPx: Double? = null, val backdropAlpha: Double = 0.5,
    val backdropOffsetX: Double = 0.0, val backdropOffsetY: Double = 0.0, val backdropRotationDeg: Double = 0.0,
    val shapes: List<BundleShape> = emptyList(),
    val walls: List<BundleWall> = emptyList(),
    val points: List<BundlePoint> = emptyList(),
    /** Optional (user setting): a JPEG of the plan photo, base64. */
    val backdropJpegBase64: String? = null
) {
    companion object {
        const val FORMAT = 1
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(b: SurveyBundle): ByteArray = json.encodeToString(serializer(), b).toByteArray(Charsets.UTF_8)

        /** Rejects a newer format than this app understands. */
        fun decode(bytes: ByteArray): SurveyBundle {
            val b = try { json.decodeFromString(serializer(), bytes.toString(Charsets.UTF_8)) } catch (e: Exception) { throw CloudCryptoException("not a survey bundle") }
            if (b.format != FORMAT) throw CloudCryptoException("unsupported bundle format ${b.format}")
            return b
        }
    }
}

@Serializable data class BundleShape(val kind: String, val material: String, val points: String)
@Serializable data class BundleWall(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val material: String)
@Serializable data class BundlePoint(
    val x: Double, val y: Double, val rssi: Double, val recordedAt: Long,
    val deviceId: String? = null, val sessionId: String? = null, val bssid: String? = null, val band: String? = null, val source: String? = null,
    val sampleCount: Int = 1, val stdDev: Double? = null, val z: Double? = null,
    val readings: List<BundleReading> = emptyList()
)
@Serializable data class BundleReading(val bssid: String, val ssid: String, val band: String, val rssi: Int, val frequencyMhz: Int = 0, val widthMhz: Int = 20)
@Serializable data class BundleDiagnosis(val createdAt: Long, val label: String, val ssid: String, val summary: String, val findings: String)

/** All saved Diagnose runs, as one optional object ("diagnoses"); merged by set union, never overwritten. */
@Serializable
data class DiagnosisArchive(val format: Int = 1, val items: List<BundleDiagnosis> = emptyList()) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun encode(a: DiagnosisArchive): ByteArray = json.encodeToString(serializer(), a).toByteArray(Charsets.UTF_8)
        fun decode(bytes: ByteArray): DiagnosisArchive {
            val a = try { json.decodeFromString(serializer(), bytes.toString(Charsets.UTF_8)) } catch (e: Exception) { throw CloudCryptoException("not a diagnosis archive") }
            if (a.format != 1) throw CloudCryptoException("unsupported archive format ${a.format}")
            return a
        }
    }
}
