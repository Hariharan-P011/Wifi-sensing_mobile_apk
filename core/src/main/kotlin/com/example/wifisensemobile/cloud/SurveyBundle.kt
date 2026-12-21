package com.example.wifisensemobile.cloud

import com.example.wifisensemobile.plan.PointsCodec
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
    val backdropJpegBase64: String? = null,
    /** The ask-once answers of this survey (null = not asked). Optional, so bundles from older versions still decode. */
    val routerMovable: Boolean? = null, val cablePossible: Boolean? = null
) {
    companion object {
        const val FORMAT = 1
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(b: SurveyBundle): ByteArray = json.encodeToString(serializer(), b).toByteArray(Charsets.UTF_8)

        /** Rejects a newer format than this app understands. */
        fun decode(bytes: ByteArray): SurveyBundle {
            val b = try { json.decodeFromString(serializer(), bytes.toString(Charsets.UTF_8)) } catch (e: Exception) { throw CloudCryptoException("not a survey bundle") }
            if (b.format != FORMAT) throw CloudCryptoException("unsupported bundle format ${b.format}")
            validate(b)
            return b
        }

        private const val MAX_SIZE_M = 500.0
        private const val MARGIN_M = 5.0
        /** Longest room name accepted (the app itself stops at 40). */
        const val MAX_NAME = 80

        /** Shared links are untrusted input: every number must be finite and the sizes and places sane. Throws [InvalidBundleException]. */
        fun validate(b: SurveyBundle) {
            fun bad(what: String): Nothing = throw InvalidBundleException("invalid survey data: $what")
            fun size(v: Double) = v.isFinite() && v > 0 && v <= MAX_SIZE_M
            if (!size(b.widthM) || !size(b.lengthM)) bad("room size")
            fun x(v: Double) = v.isFinite() && v >= -MARGIN_M && v <= b.widthM + MARGIN_M
            fun y(v: Double) = v.isFinite() && v >= -MARGIN_M && v <= b.lengthM + MARGIN_M
            if (!x(b.hotspotX) || !y(b.hotspotY)) bad("hotspot")
            if (b.walls.any { !x(it.x1) || !x(it.x2) || !y(it.y1) || !y(it.y2) }) bad("walls")
            if (b.points.any { !x(it.x) || !y(it.y) || !it.rssi.isFinite() || it.stdDev?.isFinite() == false || it.z?.isFinite() == false }) bad("points")
            for (s in b.shapes) {
                if ((s.name?.length ?: 0) > MAX_NAME) bad("room name")
                val v = s.points.split(';').filter { it.isNotBlank() }
                if (PointsCodec.decode(s.points).size != v.size) bad("shape")           // a malformed or non-finite vertex
                if (PointsCodec.decode(s.points).any { !x(it.x) || !y(it.y) }) bad("shape")
            }
            if (listOf(b.backdropAlpha, b.backdropOffsetX, b.backdropOffsetY, b.backdropRotationDeg).any { !it.isFinite() } || b.backdropMPerPx?.let { !it.isFinite() || it <= 0 } == true) bad("photo")
        }
    }
}

/** [name] and [important] are for rooms only; optional so bundles from older versions still decode. */
@Serializable data class BundleShape(val kind: String, val material: String, val points: String, val name: String? = null, val important: Boolean = false)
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
data class DiagnosisArchive(val format: Int = 1, val items: List<BundleDiagnosis> = emptyList(), val deleted: List<Long> = emptyList()) {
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
