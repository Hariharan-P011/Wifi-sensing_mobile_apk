package com.example.wifisensemobile

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.wifisensemobile.data.SurveyRepository
import com.example.wifisensemobile.database.WifiDatabase
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.model.WifiNetwork
import com.example.wifisensemobile.survey.Accuracy
import com.example.wifisensemobile.survey.SurveyPreset
import com.example.wifisensemobile.viewmodel.SurveyStage
import com.example.wifisensemobile.viewmodel.reachable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Quick rooms, presets, step navigation and room names/stars through the real ViewModel; and the cloud bundle round trip. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickMapFlowTest {
    private val helper = StepsModeTest()
    private val hot = WifiNetwork("Hot", "aa:bb:cc:dd:ee:ff", -50, 2437, 6, "[ESS]")

    @Test fun wholeHomeIsTheDefaultAndTypedRoomsBecomeARealPlan() {
        val vm = helper.viewModel()
        assertEquals(SurveyPreset.WHOLE_HOME, vm.survey.value.preset); assertTrue(vm.survey.value.quickMode)
        assertFalse(vm.survey.value.reachable(SurveyStage.HOTSPOT))             // nothing typed yet
        assertTrue(vm.addQuickRoom("Living room", 5.0, 4.0)); assertTrue(vm.addQuickRoom("Office", 3.0, 3.0)); assertTrue(vm.addQuickRoom("Bedroom", 4.0, 4.0))
        vm.setQuickRoomImportant(1, true)
        vm.confirmPlan()
        val s = vm.survey.value
        assertEquals(SurveyStage.HOTSPOT, s.stage)
        assertEquals(listOf("Living room", "Office", "Bedroom"), s.plan.rooms.map { it.name })
        assertTrue(s.plan.rooms[1].important)
        assertEquals(12.0, s.room!!.widthM, 1e-9)
        assertEquals(4.0, s.plan.derivedWalls().filter { it.a.x == 5.0 && it.b.x == 5.0 }.sumOf { it.a.distanceTo(it.b) }, 1e-9)      // the wall between Living room and Office is counted once
        assertEquals(12, s.targetReadings)                                      // 41 m2 / 4, rounded up
        assertNull(vm.survey.value.fieldError)
    }

    @Test fun quickCheckHoldsOneRoomAndBadSizesAreRefused() {
        val vm = helper.viewModel()
        vm.setPreset(SurveyPreset.QUICK_CHECK)
        assertFalse(vm.addQuickRoom("Tiny", 0.4, 3.0)); assertNotNull(vm.survey.value.fieldError)
        assertTrue(vm.addQuickRoom("Study", 4.0, 3.0))
        assertFalse(vm.addQuickRoom("Second", 4.0, 3.0)); assertEquals(1, vm.survey.value.quickRooms!!.size)
        assertEquals(5, vm.survey.value.targetReadings)
        vm.setAccuracy(Accuracy.THOROUGH); assertEquals(8, vm.survey.value.targetReadings)
    }

    @Test fun proPresetDrawsAndQuickRoomsRefuseAnLShape() {
        val vm = helper.viewModel()
        vm.setPreset(SurveyPreset.PRO)
        assertFalse(vm.survey.value.quickMode)
        vm.setPlan(com.example.wifisensemobile.plan.Plan(rooms = listOf(com.example.wifisensemobile.plan.PlanRoom(listOf(Point2(0.0, 0.0), Point2(4.0, 0.0), Point2(4.0, 2.0), Point2(2.0, 2.0), Point2(2.0, 4.0), Point2(0.0, 4.0))))))
        vm.setPreset(SurveyPreset.WHOLE_HOME)                                     // cannot show an L as typed rooms: stays drawn, with a message
        assertEquals(SurveyPreset.PRO, vm.survey.value.preset); assertNotNull(vm.survey.value.fieldError)
    }

    @Test fun backAndNextWalkTheStepsAndKeepReadings() {
        val vm = P5Fixture.viewModel(results = true)
        val n = vm.survey.value.points.size
        assertEquals(SurveyStage.RESULTS, vm.survey.value.stage)
        vm.goBack(); assertEquals(SurveyStage.MEASURE, vm.survey.value.stage)
        vm.goBack(); assertEquals(SurveyStage.HOTSPOT, vm.survey.value.stage)
        vm.goBack(); assertEquals(SurveyStage.PLAN, vm.survey.value.stage)
        vm.goBack(); assertEquals(SurveyStage.PLAN, vm.survey.value.stage)       // first step: nothing (the system Back then leaves the tab)
        vm.goTo(SurveyStage.RESULTS)                                             // the stepper jumps forward, confirming each step
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(SurveyStage.RESULTS, vm.survey.value.stage)
        assertEquals(n, vm.survey.value.points.size)                             // router unchanged: readings kept
        vm.goBack(); vm.goBack()
        vm.placeHotspot(Point2(3.0, 1.0)); vm.goNext()                           // router moved: the readings of the old spot are cleared
        assertEquals(SurveyStage.MEASURE, vm.survey.value.stage); assertEquals(0, vm.survey.value.points.size)
    }

    @Test fun roomNameAndStarSurviveGoingBackToThePlan() {
        val vm = P5Fixture.viewModel(results = true)
        vm.renameRoom(0, "Hall"); vm.setRoomImportant(0, true)
        vm.goTo(SurveyStage.PLAN)
        assertEquals("Hall", vm.survey.value.editor.plan.rooms[0].name); assertTrue(vm.survey.value.editor.plan.rooms[0].important)
        vm.confirmPlan(); assertEquals("Hall", vm.survey.value.plan.rooms[0].name)
    }

    @Test fun cloudBundleKeepsRoomNamesStarsAndAnswers() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db1 = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        val db2 = Room.inMemoryDatabaseBuilder(ctx, WifiDatabase::class.java).allowMainThreadQueries().build()
        val a = SurveyRepository(db1); val b = SurveyRepository(db2)
        val plan = com.example.wifisensemobile.plan.QuickRooms.toPlan(listOf(
            com.example.wifisensemobile.plan.QuickRoom("Kitchen", 4.0, 3.0), com.example.wifisensemobile.plan.QuickRoom("Office", 3.0, 3.0, 4.0, 0.0, important = true)))
        val id = a.save(null, plan, Point2(1.0, 1.0), "Hot", hot.bssid, emptyList(), routerMovable = true, cablePossible = false)
        val syncId = a.syncIdOf(id)!!
        val (bundle, _) = a.exportBundle(syncId)!!
        val decoded = com.example.wifisensemobile.cloud.SurveyBundle.decode(com.example.wifisensemobile.cloud.SurveyBundle.encode(bundle))
        b.importBundle(decoded, null)
        val other = b.load(b.saved.first().single().id)!!
        assertEquals(listOf("Kitchen", "Office"), other.plan.rooms.map { it.name })
        assertEquals(listOf(false, true), other.plan.rooms.map { it.important })
        assertEquals(true, other.routerMovable); assertEquals(false, other.cablePossible)
    }
}
