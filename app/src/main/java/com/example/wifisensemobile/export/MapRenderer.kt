package com.example.wifisensemobile.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.ui.materialColor
import com.example.wifisensemobile.viewmodel.SurveyUiState
import kotlin.math.min

/** Draws a layer of the plan on an Android canvas (the report PDF and PNG). Units are the canvas's own (pt or px). */
object MapRenderer {
    /** Draws the map in the box (x, y, w, at most maxH tall), then its legend; returns the height used. */
    fun draw(c: Canvas, x: Float, y: Float, w: Float, maxH: Float, s: SurveyUiState, spec: LayerSpec, unit: Float): Float {
        val room = s.room ?: return 0f
        val scale = min(w / room.widthM.toFloat(), maxH / room.lengthM.toFloat())
        val mw = room.widthM.toFloat() * scale; val mh = room.lengthM.toFloat() * scale
        val ox = x + (w - mw) / 2f
        fun px(p: Point2) = floatArrayOf(ox + p.x.toFloat() * scale, y + p.y.toFloat() * scale)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFEEF2F5.toInt(); c.drawRect(ox, y, ox + mw, y + mh, paint)
        val g = spec.grid; val cell = g.cellM.toFloat() * scale
        for (r in 0 until g.rows) for (col in 0 until g.cols) {
            if (!s.plan.contains(Point2((col + 0.5) * g.cellM, (r + 0.5) * g.cellM))) continue
            paint.color = spec.color(col, r)
            c.drawRect(ox + col * cell, y + r * cell, ox + (col + 1) * cell + 0.5f, y + (r + 1) * cell + 0.5f, paint)
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.2f * unit; paint.strokeCap = Paint.Cap.ROUND
        for (wall in s.walls) { paint.color = materialColor(wall.material).toArgb(); val a = px(wall.a); val b = px(wall.b); c.drawLine(a[0], a[1], b[0], b[1], paint) }
        paint.style = Paint.Style.FILL
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 7f * unit; color = Color.BLACK }
        for (p in s.points) {
            val o = px(p.pos)
            paint.color = Color.BLACK; c.drawCircle(o[0], o[1], 3.2f * unit, paint)
            paint.color = Color.WHITE; c.drawCircle(o[0], o[1], 2.2f * unit, paint)
            if (spec.id == "hotspot") { text.color = Color.WHITE; text.setShadowLayer(2f, 0f, 0f, Color.BLACK); c.drawText(p.rssi.toInt().toString(), o[0] + 4f * unit, o[1] - 3f * unit, text); text.clearShadowLayer() }
        }
        s.hotspotPos?.let {
            val o = px(it)
            paint.color = Color.BLACK; c.drawCircle(o[0], o[1], 5f * unit, paint)
            paint.color = Color.WHITE; c.drawCircle(o[0], o[1], 3.8f * unit, paint)
            paint.color = 0xFFF59E0B.toInt(); c.drawCircle(o[0], o[1], 2.2f * unit, paint)
        }
        // legend bar and labels
        val ly = y + mh + 6f * unit
        paint.shader = LinearGradient(ox, 0f, ox + mw, 0f, spec.legendColors.toIntArray(), null, Shader.TileMode.CLAMP)
        c.drawRect(ox, ly, ox + mw, ly + 5f * unit, paint); paint.shader = null
        text.color = 0xFF444444.toInt(); text.textSize = 6.5f * unit
        text.textAlign = Paint.Align.LEFT; c.drawText(spec.low, ox, ly + 13f * unit, text)
        text.textAlign = Paint.Align.CENTER; c.drawText(spec.mid, ox + mw / 2, ly + 13f * unit, text)
        text.textAlign = Paint.Align.RIGHT; c.drawText(spec.high, ox + mw, ly + 13f * unit, text)
        return mh + 16f * unit
    }
}
