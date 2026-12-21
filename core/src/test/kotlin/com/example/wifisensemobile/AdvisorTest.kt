package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.FittedWall
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.Wall
import com.example.wifisensemobile.heatmap.WallFit
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import com.example.wifisensemobile.recommend.AdviceFacts
import com.example.wifisensemobile.recommend.Action
import com.example.wifisensemobile.recommend.ActionKind
import com.example.wifisensemobile.recommend.Advisor
import com.example.wifisensemobile.recommend.DiagnoseFacts
import com.example.wifisensemobile.recommend.RoomVerdict
import com.example.wifisensemobile.recommend.RuleAdvisor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvisorTest {
    private val advisor: Advisor = RuleAdvisor()

    private fun room(x0: Double, x1: Double, y1: Double = 4.0) = PlanRoom(listOf(Point2(x0, 0.0), Point2(x1, 0.0), Point2(x1, y1), Point2(x0, y1)))
    private fun wallAt(x: Double, y1: Double = 4.0) = Wall(x, 0.0, x, y1, WallMaterial.BRICK)
    private fun fitOf(vararg w: Wall, loss: Double = 12.0) = WallFit(-38.0, 3.0, true, w.map { FittedWall(it, loss, true) }, 1.0)

    /** Three 5 x 4 m rooms in a row behind brick walls; the router is in the first one, the last is the dead room. */
    private val w1 = wallAt(5.0)
    private val w2 = wallAt(10.0)
    private val flat = Plan(listOf(room(0.0, 5.0), room(5.0, 10.0), room(10.0, 15.0)), listOf(w1, w2))
    private val flatFit = fitOf(w1, w2)
    private val router = Point2(1.0, 2.0)

    private fun List<Action>.of(k: ActionKind) = firstOrNull { it.kind == k }

    @Test fun extenderLandsBetweenRouterAndDeadRoomNeverInsideIt() {
        val ext = advisor.advise(AdviceFacts(flat, router, flatFit)).of(ActionKind.ADD_EXTENDER)
        assertNotNull(ext)
        val at = ext!!.at!!
        assertTrue("extender at $at", at.x < 10.0)                                  // not in the dead room
        assertTrue("backhaul", flatFit.predict(router, at) >= -65.0)
        assertTrue(ext.effect!!.goodAfterPct > ext.effect!!.goodBeforePct)
        assertTrue(ext.note!!.contains("halves"))
    }

    @Test fun wiredMeshMayGoInTheDeadRoom() {
        val acts = advisor.advise(AdviceFacts(flat, router, flatFit, cablePossible = true))
        val mesh = acts.of(ActionKind.ADD_WIRED_MESH)!!
        val ext = acts.of(ActionKind.ADD_EXTENDER)!!
        assertTrue("mesh at ${mesh.at}", mesh.at!!.x >= 10.0)
        assertTrue(mesh.effect!!.goodAfterPct >= ext.effect!!.goodAfterPct)
        assertEquals(ActionKind.ADD_WIRED_MESH, acts.first { it.kind == ActionKind.ADD_WIRED_MESH || it.kind == ActionKind.ADD_EXTENDER }.kind)
        assertNull(advisor.advise(AdviceFacts(flat, router, flatFit, cablePossible = false)).of(ActionKind.ADD_WIRED_MESH))
    }

    @Test fun noChangeWhenEverythingIsGood() {
        val acts = advisor.advise(AdviceFacts(Plan.rectangle(5.0, 4.0), Point2(2.5, 2.0), WallFit(-38.0, 3.0, true, emptyList(), 1.0)))
        assertEquals(listOf(ActionKind.NO_CHANGE), acts.map { it.kind })
        assertEquals(100, acts[0].effect!!.goodAfterPct)
    }

    @Test fun emptyPlanGivesNoAdvice() {
        assertTrue(advisor.advise(AdviceFacts(Plan(), Point2(1.0, 1.0), flatFit)).isEmpty())
    }

    @Test fun importantRoomWeightingChangesThePick() {
        // Big weak room on the left, small weak room on the right, router in the middle: an extender can serve only one side.
        val l = room(0.0, 8.0); val c = room(8.0, 14.0); val r = room(14.0, 17.0)
        val a = wallAt(8.0); val b = wallAt(14.0)
        val plan = Plan(listOf(l, c, r), listOf(a, b)); val fit = fitOf(a, b, loss = 14.0)
        val at = Point2(11.0, 2.0)
        val plain = advisor.advise(AdviceFacts(plan, at, fit, routerMovable = false)).of(ActionKind.ADD_EXTENDER)!!
        val weighted = advisor.advise(AdviceFacts(plan, at, fit, routerMovable = false, importantRooms = setOf(2), roomNames = mapOf(2 to "Office"))).of(ActionKind.ADD_EXTENDER)!!
        assertTrue("plain ${plain.at}", plain.at!!.x < 11.0)
        assertTrue("weighted ${weighted.at}", weighted.at!!.x > 11.0)
        assertTrue(weighted.title, weighted.title.endsWith("at the marked spot") && !weighted.title.contains("("))
        val office = weighted.effect!!.rooms.first { it.room == 2 }
        assertTrue(office.important); assertEquals("Office", office.name)
        assertEquals(RoomVerdict.WEAK, office.before); assertTrue(office.afterPct > office.beforePct)
    }

    @Test fun moveRouterIsSuppressedWhenItCannotMove() {
        val twoRooms = Plan(listOf(room(0.0, 6.0, 5.0), room(6.0, 12.0, 5.0)), listOf(wallAt(6.0, 5.0)))
        val fit = fitOf(wallAt(6.0, 5.0), loss = 10.0)
        val far = Point2(0.5, 0.5)
        assertNotNull(advisor.advise(AdviceFacts(twoRooms, far, fit, routerMovable = true)).of(ActionKind.MOVE_ROUTER))
        val unknown = advisor.advise(AdviceFacts(twoRooms, far, fit)).of(ActionKind.MOVE_ROUTER)!!
        assertTrue(unknown.note!!.contains("if you can move"))
        assertNull(advisor.advise(AdviceFacts(twoRooms, far, fit, routerMovable = false)).of(ActionKind.MOVE_ROUTER))
    }

    @Test fun ispLineWhenLinkIsGoodButInternetFails() {
        val good = DiagnoseFacts(rssi = -50, linkMbps = 300, routerAvgMs = 3.0, routerLossPct = 0.0, internetValidated = false)
        val acts = advisor.advise(AdviceFacts(Plan.rectangle(5.0, 4.0), Point2(2.5, 2.0), WallFit(-38.0, 3.0, true, emptyList(), 1.0), diagnose = good))
        assertEquals(ActionKind.ISP_LINE, acts.first().kind)
        assertTrue(acts.none { it.kind == ActionKind.NO_CHANGE })
        val weakLink = good.copy(rssi = -80)
        assertNull(advisor.advise(AdviceFacts(Plan.rectangle(5.0, 4.0), Point2(2.5, 2.0), WallFit(-38.0, 3.0, true, emptyList(), 1.0), diagnose = weakLink)).of(ActionKind.ISP_LINE))
    }

    @Test fun candidateSearchIsFastOnATenByTenPlan() {
        val ws = listOf(wallAt(3.5, 10.0), wallAt(7.0, 10.0), Wall(0.0, 5.0, 10.0, 5.0, WallMaterial.BRICK))
        val plan = Plan(listOf(room(0.0, 10.0, 10.0)), ws)
        val f = AdviceFacts(plan, Point2(1.0, 1.0), fitOf(*ws.toTypedArray()), cablePossible = true)
        advisor.advise(f)                                           // warm up the JIT
        val t0 = System.nanoTime(); repeat(5) { advisor.advise(f) }
        val ms = (System.nanoTime() - t0) / 5e6
        println("ADVISOR_MS=$ms")
        assertTrue("took $ms ms", ms < 500)
    }
}
