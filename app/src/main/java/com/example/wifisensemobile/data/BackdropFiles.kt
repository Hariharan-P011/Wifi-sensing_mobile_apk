package com.example.wifisensemobile.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlin.math.max

/** Photos behind floor plans. They stay in the app's private storage and are never shared or backed up. */
interface BackdropFiles {
    /** Copies the picked photo into private storage (re-encoded, no metadata, at most [MAX_SIDE] px). Returns its file name or null. */
    fun importImage(uri: Uri): String?
    fun load(name: String): Bitmap?
    fun delete(name: String)
    /** A separate copy, for "new survey on this plan" (deleting one survey must not remove the other's photo). */
    fun duplicate(name: String): String?
    /** The stored JPEG as bytes (cloud upload), or null. */
    fun readBytes(name: String): ByteArray? = null
    /** Stores a JPEG that came from the cloud after checking it decodes as a reasonably sized image. Returns its file name or null. */
    fun saveBytes(bytes: ByteArray): String? = null

    companion object { const val MAX_SIDE = 2048 }
}

object NoBackdropFiles : BackdropFiles {
    override fun importImage(uri: Uri): String? = null
    override fun load(name: String): Bitmap? = null
    override fun delete(name: String) {}
    override fun duplicate(name: String): String? = null
}

/**
 * Files live in `filesDir/plans/`. That is the "file" domain, which both backup rule files exclude
 * (and `allowBackup` is off), so the photos are never uploaded or transferred.
 */
class PrivateBackdropFiles(context: Context) : BackdropFiles {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "plans").apply { mkdirs() }

    private fun file(name: String) = File(dir, File(name).name)          // a bare name only: no path tricks

    override fun importImage(uri: Uri): String? = try {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else {
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > BackdropFiles.MAX_SIDE * 2) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            val rotation = resolver.openInputStream(uri)?.use { exifDegrees(it) } ?: 0
            if (bmp != null) {
                val scale = BackdropFiles.MAX_SIDE.toFloat() / max(bmp.width, bmp.height)
                val m = Matrix().apply { if (scale < 1f) postScale(scale, scale); if (rotation != 0) postRotate(rotation.toFloat()) }
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                val name = "bd_${UUID.randomUUID()}.jpg"
                file(name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                name
            } else null
        }
    } catch (_: Exception) { null }

    private fun exifDegrees(input: java.io.InputStream): Int =
        when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    override fun load(name: String): Bitmap? = file(name).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    override fun delete(name: String) { file(name).delete() }

    override fun readBytes(name: String): ByteArray? = file(name).takeIf { it.exists() }?.readBytes()

    override fun saveBytes(bytes: ByteArray): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || max(bounds.outWidth, bounds.outHeight) > 8192) return null
        val name = "bd_${UUID.randomUUID()}.jpg"
        file(name).writeBytes(bytes)
        return name
    }

    override fun duplicate(name: String): String? {
        val src = file(name).takeIf { it.exists() } ?: return null
        val copy = "bd_${UUID.randomUUID()}.jpg"
        src.copyTo(file(copy))
        return copy
    }
}
