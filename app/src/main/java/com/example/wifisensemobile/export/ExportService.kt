package com.example.wifisensemobile.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.wifisensemobile.database.DiagnosisEntity
import com.example.wifisensemobile.viewmodel.SurveyUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** [layers] are layer ids (see [availableLayers]); [label] stands for the network when addresses are hidden. */
data class ExportOptions(val hideAddresses: Boolean = true, val label: String = "", val layers: List<String> = emptyList())

enum class ExportKind(val ext: String, val mime: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF report"), PNG("png", "image/png", "Map image"), CSV("csv", "text/csv", "Points (CSV)")
}

data class ExportedFile(val kind: ExportKind, val file: File)

/**
 * Builds report files in the app's cache folder (`cache/exports`), deleted after 24 hours. Nothing is shared until the user
 * taps Share, which hands a FileProvider uri to the system share sheet.
 */
class ExportService(private val context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private val dir get() = File(context.cacheDir, "exports").apply { mkdirs() }

    fun purgeOld() { dir.listFiles()?.filter { clock() - it.lastModified() > MAX_AGE_MS }?.forEach { it.delete() } }

    fun uri(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.exports", file)

    private fun salt() = ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    private fun target(kind: ExportKind): File {
        purgeOld()
        return File(dir, "wifi-report-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(clock())) + "." + kind.ext)
    }

    suspend fun create(kind: ExportKind, s: SurveyUiState, diag: DiagnosisEntity?, opt: ExportOptions): ExportedFile = withContext(Dispatchers.IO) {
        val anon = Anonymiser(opt.hideAddresses, opt.label.trim(), salt())
        val f = target(kind)
        when (kind) {
            ExportKind.CSV -> f.writeText(ExportCsv.points(s.points, anon))
            ExportKind.PNG -> png(s, opt, anon, f)
            ExportKind.PDF -> pdf(s, diag, opt, anon, f)
        }
        ExportedFile(kind, f)
    }

    private fun specs(s: SurveyUiState, ids: List<String>) = ids.ifEmpty { listOf(com.example.wifisensemobile.viewmodel.LAYER_HOTSPOT) }.mapNotNull { layerSpec(s, it) }

    /** The map as it is on screen (the first selected layer, else the signal layer), 1080 px wide, with title and legend. */
    private fun png(s: SurveyUiState, opt: ExportOptions, anon: Anonymiser, f: File) {
        val spec = specs(s, opt.layers.take(1)).firstOrNull() ?: error("no map yet")
        val room = s.room ?: error("no plan")
        val w = 1080; val unit = 3f; val pad = 40f
        val mapH = ((w - 2 * pad) * (room.lengthM / room.widthM)).toFloat().coerceAtMost(1400f)
        val bmp = Bitmap.createBitmap(w, (mapH + 220f).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.WHITE)
        val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; typeface = Typeface.DEFAULT_BOLD; color = Color.BLACK }
        c.drawText(spec.title, pad, 70f, title)
        title.textSize = 26f; title.typeface = Typeface.DEFAULT; title.color = 0xFF555555.toInt()
        c.drawText(anon.ssid(s.hotspotSsid), pad, 108f, title)
        MapRenderer.draw(c, pad, 130f, w - 2 * pad, mapH, s, spec, unit)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private fun pdf(s: SurveyUiState, diag: DiagnosisEntity?, opt: ExportOptions, anon: Anonymiser, f: File) {
        val doc = PdfDocument()
        val pw = PageWriter(doc)
        pw.heading("Wi-Fi survey report", 22f)
        pw.text(anon.ssid(s.hotspotSsid), 11f, 0xFF555555.toInt())
        for (spec in specs(s, opt.layers)) {
            pw.heading(spec.title, 14f)
            pw.map { c, x, y, w, maxH -> MapRenderer.draw(c, x, y, w, maxH, s, spec, 1f) }
            pw.text(spec.note, 8f, 0xFF555555.toInt())
        }
        for (sec in ReportText.sections(s, anon, diag, clock())) {
            pw.heading(sec.title, 14f)
            sec.lines.forEach { pw.text(it, 10f, Color.BLACK) }
        }
        pw.finish()
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    /** Flows headings, paragraphs and maps onto A4 pages (595 x 842 pt). */
    private class PageWriter(private val doc: PdfDocument) {
        private val pageW = 595; private val pageH = 842; private val m = 40f
        private var n = 0
        private var page: PdfDocument.Page? = null
        private var y = 0f
        private val width get() = pageW - 2 * m

        private fun ensure(h: Float) {
            if (page == null || y + h > pageH - m) { page?.let { doc.finishPage(it) }; page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++n).create()); y = m }
        }

        fun heading(t: String, size: Float) { y += 8f; text(t, size, Color.BLACK, bold = true) }

        fun text(t: String, size: Float, color: Int, bold: Boolean = false) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
            val l = StaticLayout.Builder.obtain(t, 0, t.length, p, width.toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.1f).build()
            ensure(l.height.toFloat())
            val c = page!!.canvas
            c.save(); c.translate(m, y); l.draw(c); c.restore()
            y += l.height + 4f
        }

        fun map(draw: (Canvas, Float, Float, Float, Float) -> Float) {
            ensure(300f)
            y += draw(page!!.canvas, m, y, width, minOf(380f, pageH - m - y - 40f)) + 4f
        }

        fun finish() { page?.let { doc.finishPage(it) } }
    }

    private companion object { const val MAX_AGE_MS = 24L * 3600 * 1000 }
}
