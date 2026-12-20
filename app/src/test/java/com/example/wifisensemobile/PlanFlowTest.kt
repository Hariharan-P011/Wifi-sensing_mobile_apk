package com.example.wifisensemobile

import android.os.Looper
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.plan.Geometry
import com.example.wifisensemobile.plan.Plan
import com.example.wifisensemobile.plan.PlanRoom
import com.example.wifisensemobile.plan.PlanTool
import com.example.wifisensemobile.viewmodel.SurveyStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The plan step of the survey, through the real ViewModel: draw, confirm, edit again without losing readings, reuse. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlanFlowTest {
    private val helper = StepsModeTest()

    @Test fun confirmNeedsARoom() {
        val vm = helper.viewModel()
        vm.confirmPlan()
        assertEquals(SurveyStage.PLAN, vm.survey.value.stage)
        assertNotNull(vm.survey.value.fieldError)
    }

    @Test fun twoRoomsAreDrawnThroughTheEditorAndSurveyed() {
        val vm = helper.viewModel()
        vm.editPlan { it.withTool(PlanTool.RECTANGLE).tap(Point2(0.0, 0.0), 0.2).tap(Point2(5.0, 4.0), 0.2) }
        vm.editPlan { it.tap(Point2(5.0, 0.0), 0.2).tap(Point2(8.0, 4.0), 0.2) }
        vm.confirmPlan()
        val s = vm.survey.value
        assertEquals(SurveyStage.HOTSPOT, s.stage)
        assertEquals(2, s.plan.rooms.size)
        assertEquals(8.0, s.room!!.widthM, 0.0)
        assertEquals(7, s.walls.size)                                    // shared wall counted once
    }

    @Test fun editingFromMeasureKeepsReadingsAndUpdatesBounds() {
        val vm = helper.viewModel()
        vm.setPlan(Plan.rectangle(6.0, 4.0)); vm.confirmPlan(); vm.placeHotspot(Point2(1.0, 1.0))
        vm.chooseHotspotNetwork(WifiNetwork("Hot", "aa:bb:cc:dd:ee:ff", -50, 2437, 6, "[ESS]"))
        vm.confirmHotspot()
        vm.editPlanFromMeasure()
        assertTrue(vm.survey.value.planReturn)
        vm.editPlan { it.withTool(PlanTool.RECTANGLE).tap(Point2(6.0, 0.0), 0.2).tap(Point2(9.0, 4.0), 0.2) }
        vm.confirmPlan()
        shadowOf(Looper.getMainLooper()).idle()
        val s = vm.survey.value
        assertEquals(SurveyStage.MEASURE, s.stage)
        assertEquals(9.0, s.room!!.widthM, 0.0)
        assertEquals(Point2(1.0, 1.0), s.hotspotPos)
    }

    @Test fun planSurvivesSaveAndLoad() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(ctx, com.example.wifisensemobile.database.WifiDatabase::class.java).allowMainThreadQueries().build()
        val repo = com.example.wifisensemobile.data.SurveyRepository(db)
        val plan = Plan(
            rooms = listOf(PlanRoom(Geometry.rect(Point2(0.0, 0.0), Point2(4.0, 3.0)), com.example.wifisensemobile.heatmap.WallMaterial.BRICK),
                PlanRoom(listOf(Point2(4.0, 0.0), Point2(7.0, 0.0), Point2(7.0, 3.0)))),
            walls = listOf(com.example.wifisensemobile.heatmap.Wall(2.0, 0.0, 2.0, 2.0, com.example.wifisensemobile.heatmap.WallMaterial.GLASS)),
            obstacles = listOf(com.example.wifisensemobile.plan.Obstacle(Geometry.rect(Point2(0.5, 0.5), Point2(1.0, 1.0)), com.example.wifisensemobile.heatmap.WallMaterial.METAL)),
            openings = listOf(com.example.wifisensemobile.plan.Opening(Point2(4.0, 1.0), Point2(4.0, 2.0)))
        )
        val id = kotlinx.coroutines.runBlocking { repo.save(null, plan, Point2(1.0, 1.0), "Net", "aa:bb", listOf(SurveyPoint(1.0, 2.0, -50.0))) }
        val loaded = kotlinx.coroutines.runBlocking { repo.load(id) }!!
        assertEquals(plan, loaded.plan)
        assertEquals(7.0, loaded.room.widthM, 0.0)
        // editing the plan and saving again replaces the shapes, not appends
        val smaller = Plan.rectangle(5.0, 5.0)
        kotlinx.coroutines.runBlocking { repo.save(id, smaller, Point2(1.0, 1.0), "Net", "aa:bb", emptyList()) }
        assertEquals(smaller, kotlinx.coroutines.runBlocking { repo.load(id) }!!.plan)
    }
}
