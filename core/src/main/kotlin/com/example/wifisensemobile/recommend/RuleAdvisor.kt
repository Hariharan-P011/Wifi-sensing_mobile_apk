package com.example.wifisensemobile.recommend

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.Guidance
import com.example.wifisensemobile.plan.Plan
import kotlin.math.max

/**
 * Rule-based advice, cheapest fix first: 1 settings (channel, band), 2 move the router, 3 add an extender or a wired mesh unit,
 * then the internet line when Wi-Fi is fine but the internet is not; "no change" when nothing is worth doing.
 *
 * Spots are scored on the 0.5 m cell grid of the plan with the fitted model ([WallFit.predict]): the score is the weight of the
 * weak cells (below -67 dBm) an action removes, cells in important rooms counting [IMPORTANT_WEIGHT] times. An extender or mesh
 * unit is assumed to radiate like the router, so a cell's signal becomes max(router, new device).
 */
class RuleAdvisor : Advisor {
    override fun advise(facts: AdviceFacts): List<Action> {
        val cells = Recommendations.cellsOf(facts.plan).ifEmpty { return emptyList() }
        val g = Grid(facts, cells)
        val out = ArrayList<Action>()

        // Wi-Fi is fine at the spot that was checked but the internet is not: the cause is the line, not the radio.
        val d = facts.diagnose
        if (d != null && d.linkGood && d.internetValidated == false) out += Action(ActionKind.ISP_LINE,
            "Check your internet line or plan",
            "The Wi-Fi signal and the router both look fine here, but there is no internet behind it, so the problem is past your router.",
            note = "Restart the modem, then call your provider if it stays down. Moving the router or adding devices will not help.")

        facts.channels.forEach { r ->
            val cur = r.current
            if (cur != null && cur.channel != r.best.channel && cur.score - r.best.score >= CHANNEL_GAIN)
                out += Action(ActionKind.SETTING, "Switch the router to channel ${r.best.channel} on ${r.band.label}", r.message)
        }
        facts.band?.let { b ->
            out += Action(ActionKind.SETTING, if (b.pct5 < b.pct24) "Use 2.4 GHz in the far part of the home" else "Prefer 5 GHz where it is strong", b.message)
        }

        var moveFixes = false
        if (facts.routerMovable != false) {
            val p = Recommendations.placement(facts.plan, facts.router, facts.fit)
            if (p != null && p.moved) {
                val after = g.signalFrom(p.best)
                moveFixes = g.weakShare(after) <= WEAK_OK
                out += Action(ActionKind.MOVE_ROUTER, "Move the router to about ${xy(p.best)}", "Simulated with your readings: ${p.bestCoverage.pctAbove67}% of the area would be at -67 dBm or better, up from ${p.current.pctAbove67}%.",
                    g.effect(after), p.best, if (facts.routerMovable == null) "Only if you can move the router." else null)
            }
        }

        if (!moveFixes && g.weakShare(g.base) > WEAK_OK) {
            val minGain = MIN_GAIN * g.totalWeight
            val cand = candidates(facts.plan)
            fun best(backhaul: Boolean): Pair<Point2, DoubleArray>? {
                var bp: Point2? = null; var bGain = 0.0; var bArr: DoubleArray? = null; var bD = 0.0
                for (c in cand) {
                    if (backhaul && facts.fit.predict(facts.router, c) < BACKHAUL_DBM) continue
                    val arr = g.withDevice(c)
                    val gain = g.weakWeight(g.base) - g.weakWeight(arr)
                    if (gain < minGain) continue
                    val dist = facts.router.distanceTo(c)
                    // Most weak weight removed; on a tie the spot closer to the router (a steadier backhaul).
                    if (bp == null || gain > bGain + 1e-9 || (gain > bGain - 1e-9 && dist < bD)) { bp = c; bGain = gain; bArr = arr; bD = dist }
                }
                return bp?.let { it to bArr!! }
            }
            val ext = best(true)?.let { (p, arr) -> Action(ActionKind.ADD_EXTENDER, "Add an extender near ${xy(p)}${g.inRoom(p)}", "It sits where it still hears the router well (-65 dBm or better) and lifts the weak area behind it. ${g.gainText(arr)}",
                g.effect(arr), p, "Check the extender's own signal first. An extender on the same band roughly halves the speed of devices that use it, so use it for reach, not for speed.") }
            val mesh = if (facts.cablePossible == false) null else best(false)?.let { (p, arr) -> Action(ActionKind.ADD_WIRED_MESH, "Add a wired mesh unit near ${xy(p)}${g.inRoom(p)}", "A mesh unit joined by a network cable can go where the router's signal is too weak for an extender. ${g.gainText(arr)}",
                g.effect(arr), p, if (facts.cablePossible == null) "Only if you can run a network cable there. A wired unit keeps full speed." else "A wired unit keeps full speed.") }
            val meshFirst = mesh != null && facts.cablePossible == true && (ext == null || (mesh.effect!!.goodAfterPct >= ext.effect!!.goodAfterPct))
            out += if (meshFirst) listOfNotNull(mesh, ext) else listOfNotNull(ext, mesh)
        }

        if (out.isEmpty()) out += if (g.weakShare(g.base) <= WEAK_OK) Action(ActionKind.NO_CHANGE, "No change needed", "The signal is good across ${g.goodPct(g.base)}% of your space.", g.effect(g.base))
        else Action(ActionKind.NO_CHANGE, "No simple fix found", "${g.goodPct(g.base)}% of your space has a good signal, and no setting, move or extra device would lift it noticeably.", g.effect(g.base))
        return out
    }

    private fun candidates(plan: Plan): List<Point2> = Guidance.standingCells(plan).filter { p ->
        (p.x / Guidance.CELL_M).toInt() % STEP == 0 && (p.y / Guidance.CELL_M).toInt() % STEP == 0
    }

    private fun xy(p: Point2) = "(${"%.1f".format(p.x)}, ${"%.1f".format(p.y)}) m"

    /** Per-plan lookups computed once: cell list, room of each cell, weights and the router's own signal. */
    private class Grid(val f: AdviceFacts, val cells: List<Point2>) {
        val room = IntArray(cells.size) { i -> f.plan.rooms.indexOfFirst { Geometry.pointInPolygon(cells[i], it.vertices) } }
        val weight = DoubleArray(cells.size) { if (room[it] in f.importantRooms) IMPORTANT_WEIGHT else 1.0 }
        val totalWeight = weight.sum()
        val base = signalFrom(f.router)

        fun signalFrom(at: Point2) = DoubleArray(cells.size) { f.fit.predict(at, cells[it]) }
        fun withDevice(at: Point2) = DoubleArray(cells.size) { max(base[it], f.fit.predict(at, cells[it])) }
        fun weakWeight(s: DoubleArray): Double { var w = 0.0; for (i in s.indices) if (s[i] < GOOD_DBM) w += weight[i]; return w }
        fun weakShare(s: DoubleArray) = weakWeight(s) / totalWeight
        fun goodPct(s: DoubleArray) = Math.round(100.0 * s.count { it >= GOOD_DBM } / s.size).toInt()
        fun inRoom(p: Point2): String { val i = f.plan.rooms.indexOfFirst { Geometry.pointInPolygon(p, it.vertices) }; return f.roomNames[i]?.let { " in $it" }.orEmpty() }

        fun effect(after: DoubleArray): Effect {
            val rooms = f.plan.rooms.indices.mapNotNull { r ->
                val idx = cells.indices.filter { room[it] == r }.ifEmpty { return@mapNotNull null }
                fun pct(s: DoubleArray) = Math.round(100.0 * idx.count { s[it] >= GOOD_DBM } / idx.size).toInt()
                RoomEffect(r, f.roomNames[r], r in f.importantRooms, pct(base), pct(after))
            }
            return Effect(goodPct(base), goodPct(after), rooms)
        }

        fun gainText(after: DoubleArray): String {
            val head = "The share of your space with a good signal goes from ${goodPct(base)}% to ${goodPct(after)}%."
            val flips = effect(after).rooms.filter { it.important && it.before != it.after && it.after == RoomVerdict.GOOD }
                .joinToString(" ") { "${it.name ?: "Room ${it.room + 1}"} goes from ${it.before.label} to Good." }
            return if (flips.isEmpty()) head else "$head $flips"
        }
    }

    companion object {
        const val IMPORTANT_WEIGHT = 3.0
        const val GOOD_DBM = -67.0
        const val BACKHAUL_DBM = -65.0
        /** An action must remove at least this share of the (weighted) plan's weak area to be offered. */
        const val MIN_GAIN = 0.05
        /** At most this share of the (weighted) plan may be weak for the signal to count as Good. */
        const val WEAK_OK = 0.05
        private const val CHANNEL_GAIN = 10
        private const val STEP = 2
    }
}
