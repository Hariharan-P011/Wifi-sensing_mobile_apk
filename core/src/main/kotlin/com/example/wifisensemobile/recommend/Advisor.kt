package com.example.wifisensemobile.recommend

import com.example.wifisensemobile.congestion.ChannelRecommendation
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.plan.Plan

/** What kind of change an [Action] asks for, cheapest first (the ladder order). */
enum class ActionKind { SETTING, MOVE_ROUTER, ADD_EXTENDER, ADD_WIRED_MESH, ISP_LINE, NO_CHANGE }

/** How a room (or the whole plan) looks by the share of it with a good signal (-67 dBm or better). */
enum class RoomVerdict(val label: String) {
    GOOD("Good"), PARTLY("Partly weak"), WEAK("Weak");
    companion object { fun of(goodPct: Int) = when { goodPct >= 90 -> GOOD; goodPct >= 60 -> PARTLY; else -> WEAK } }
}

/** One room's good-signal share before and after an action. [room] indexes [Plan.rooms]; [name] is null until the user names it. */
data class RoomEffect(val room: Int, val name: String?, val important: Boolean, val beforePct: Int, val afterPct: Int) {
    val before: RoomVerdict get() = RoomVerdict.of(beforePct)
    val after: RoomVerdict get() = RoomVerdict.of(afterPct)
}

/** Expected result of an action under the fitted model (a simulation, not a measurement). */
data class Effect(val goodBeforePct: Int, val goodAfterPct: Int, val rooms: List<RoomEffect> = emptyList())

/**
 * One piece of advice. [title] is a single plain line, [why] the reason in plain words, [note] an honest caveat or condition,
 * [at] where to put the device on the plan (null for settings), [effect] the expected change (null when it is not about coverage).
 */
data class Action(
    val kind: ActionKind,
    val title: String,
    val why: String,
    val effect: Effect? = null,
    val at: Point2? = null,
    val note: String? = null
)

/** What a Diagnose run found at one spot. Every field is optional: null means "not measured". */
data class DiagnoseFacts(
    val rssi: Int? = null,
    val linkMbps: Int? = null,
    val routerAvgMs: Double? = null,
    val routerLossPct: Double? = null,
    val internetValidated: Boolean? = null
) {
    /** The Wi-Fi hop itself is fine: strong signal, a normal link rate, a quick answering router. False when unknown. */
    val linkGood: Boolean
        get() = rssi != null && rssi >= -67 && (linkMbps ?: 100) >= 25 && (routerLossPct ?: 0.0) < 2.0 && (routerAvgMs ?: 0.0) < 30.0
}

/**
 * Everything an [Advisor] may look at. Plain data only, so a different advisor (see the future-scope note in docs/V2_1_PLAN.md)
 * receives exactly the same input. Answers are tri-state: null = not asked / unknown.
 * [roomNames] and [importantRooms] are keyed by index into [Plan.rooms].
 */
data class AdviceFacts(
    val plan: Plan,
    val router: Point2,
    val fit: WallFit,
    val channels: List<ChannelRecommendation> = emptyList(),
    val band: BandAdvice? = null,
    val diagnose: DiagnoseFacts? = null,
    val routerMovable: Boolean? = null,
    val cablePossible: Boolean? = null,
    val roomNames: Map<Int, String> = emptyMap(),
    val importantRooms: Set<Int> = emptySet()
)

/**
 * The seam between the survey result and the advice shown to the user: facts in, ranked [Action]s out (best first, never empty
 * unless the plan has no room). [RuleAdvisor] is the default and needs no network. An AI-backed advisor would implement the same
 * interface; see "Future scope" in docs/V2_1_PLAN.md.
 */
interface Advisor {
    fun advise(facts: AdviceFacts): List<Action>
}
