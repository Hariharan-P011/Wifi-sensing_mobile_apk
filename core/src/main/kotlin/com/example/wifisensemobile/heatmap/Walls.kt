package com.example.wifisensemobile.heatmap

/** Wall materials with a typical 2.4 GHz-ish loss in dB, used as the prior for the model. One table, edit here. */
enum class WallMaterial(val label: String, val priorDb: Double) {
    DRYWALL("Drywall", 3.0),
    WOOD("Wood / door", 4.0),
    GLASS("Glass", 2.0),
    BRICK("Brick", 8.0),
    CONCRETE("Concrete", 12.0),
    METAL("Metal", 20.0);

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
