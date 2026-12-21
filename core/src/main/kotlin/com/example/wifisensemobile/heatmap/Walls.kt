package com.example.wifisensemobile.heatmap

/**
 * Wall materials with a typical 2.4 GHz-ish loss in dB, used as the prior for the model. One table, edit here.
 * [obstacleDbPerM] is the prior attenuation per metre of a signal line inside an obstacle (furniture, cabinet) of that material.
 */
enum class WallMaterial(val label: String, val priorDb: Double, val obstacleDbPerM: Double) {
    DRYWALL("Drywall", 3.0, 20.0),
    WOOD("Wood / door", 4.0, 8.0),
    GLASS("Glass", 2.0, 10.0),
    BRICK("Brick", 8.0, 40.0),
    CONCRETE("Concrete", 12.0, 50.0),
    METAL("Metal", 20.0, 40.0);

    companion object {
        fun parse(name: String?): WallMaterial = entries.firstOrNull { it.name == name } ?: DRYWALL
    }
}

/** A wall segment in room metres. */
data class Wall(val x1: Double, val y1: Double, val x2: Double, val y2: Double, val material: WallMaterial) {
    val a: Point2 get() = Point2(x1, y1)
    val b: Point2 get() = Point2(x2, y2)

    /** True when the straight line [from] -> [to] passes through this wall (touching an end does not count). */
    fun crossedBy(from: Point2, to: Point2): Boolean {
        fun side(p: Point2, q: Point2, r: Point2) = (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        val d1 = side(a, b, from); val d2 = side(a, b, to)
        val d3 = side(from, to, a); val d4 = side(from, to, b)
        return d1 * d2 < 0 && d3 * d4 < 0
    }
}

/** What one line crosses of a [Volume]: [chordM] metres inside it, entering/leaving through [edges] of its edges. */
data class Pass(val chordM: Double, val edges: Int)

/**
 * An obstacle as seen by the signal model: loss = [SURFACE_DB] per edge crossed + dB per metre x length inside.
 * A line that only clips a corner is inside for a few centimetres and costs little; a lengthwise pass costs the most.
 */
data class Volume(val vertices: List<Point2>, val material: WallMaterial) {
    fun pass(from: Point2, to: Point2): Pass {
        val dx = to.x - from.x; val dy = to.y - from.y
        val ts = arrayListOf(0.0, 1.0)
        var edges = 0
        for ((i, a) in vertices.withIndex()) {
            val b = vertices[(i + 1) % vertices.size]
            val ex = b.x - a.x; val ey = b.y - a.y
            val den = dx * ey - dy * ex
            if (kotlin.math.abs(den) < 1e-12) continue                      // parallel: touches only along an edge
            val s = ((a.x - from.x) * ey - (a.y - from.y) * ex) / den        // along the line
            val u = ((a.x - from.x) * dy - (a.y - from.y) * dx) / den        // along the edge
            if (u in 0.0..1.0 && s in 0.0..1.0) { ts += s; if (s > 0.0 && s < 1.0) edges++ }
        }
        ts.sort()
        var inside = 0.0
        for (k in 0 until ts.size - 1) {
            val m = (ts[k] + ts[k + 1]) / 2
            if (ts[k + 1] > ts[k] && inPolygon(Point2(from.x + m * dx, from.y + m * dy))) inside += ts[k + 1] - ts[k]
        }
        return Pass(inside * kotlin.math.hypot(dx, dy), edges)
    }

    private fun inPolygon(p: Point2): Boolean {
        var hit = false
        for ((i, a) in vertices.withIndex()) {
            val b = vertices[(i + 1) % vertices.size]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) hit = !hit
        }
        return hit
    }

    companion object { const val SURFACE_DB = 0.5 }
}
