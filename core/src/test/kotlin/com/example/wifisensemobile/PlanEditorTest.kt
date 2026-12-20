package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.plan.EditorState
import com.example.wifisensemobile.plan.PlanTool
import com.example.wifisensemobile.plan.Selection
import com.example.wifisensemobile.plan.ShapeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanEditorTest {
    private val tol = 0.2
    private fun p(x: Double, y: Double) = Point2(x, y)
    private fun EditorState.taps(tool: PlanTool, vararg pts: Point2) = pts.fold(withTool(tool)) { s, q -> s.tap(q, tol) }
    private fun room(w: Double = 4.0, l: Double = 3.0) = EditorState().taps(PlanTool.RECTANGLE, p(0.0, 0.0), p(w, l))

    @Test fun snapsToTenthOfAMetreAndNeverGoesNegative() {
        val s = EditorState()
        assertEquals(p(1.3, 2.0), s.snap(p(1.31, 1.96), 0.01))
        assertEquals(p(0.0, 0.0), s.snap(p(-0.4, -2.0), 0.01))
    }

    @Test fun snapsToExistingVertexBeforeGrid() {
        val s = EditorState().taps(PlanTool.POLYGON, p(0.0, 0.0), p(2.04, 0.0))     // second corner snaps to 2.0
        assertEquals(p(2.0, 0.0), s.draft[1])
        val t = room().withTool(PlanTool.WALL).tap(p(3.95, 0.07), 0.15)             // within 0.15 of corner (4, 0): takes it
        assertEquals(p(4.0, 0.0), t.draft[0])
    }

    @Test fun rectangleByTwoTaps() {
        val s = room()
        assertEquals(1, s.plan.rooms.size)
        assertEquals(12.0, com.example.wifisensemobile.plan.Geometry.polygonArea(s.plan.rooms[0].vertices), 1e-9)
        assertTrue(s.draft.isEmpty())
    }

    @Test fun rectangleByDragAndTooSmallDragIsIgnored() {
        var s = EditorState().withTool(PlanTool.RECTANGLE).dragBegin(p(1.0, 1.0), tol)
        assertTrue(s.dragging)
        s = s.dragMove(p(3.0, 2.5), tol)
        assertEquals(p(3.0, 2.5), s.dragTo)
        s = s.dragEnd()
        assertEquals(1, s.plan.rooms.size)
        assertFalse(s.dragging)
        val tiny = EditorState().withTool(PlanTool.RECTANGLE).dragBegin(p(1.0, 1.0), tol).dragMove(p(1.05, 1.05), tol).dragEnd()
        assertTrue(tiny.plan.rooms.isEmpty())
    }

    @Test fun polygonClosesByTappingTheFirstVertexOrClose() {
        val a = EditorState().taps(PlanTool.POLYGON, p(0.0, 0.0), p(4.0, 0.0), p(4.0, 2.0), p(2.0, 2.0), p(2.0, 4.0), p(0.0, 4.0), p(0.05, 0.05))
        assertEquals(1, a.plan.rooms.size)
        assertEquals(6, a.plan.rooms[0].vertices.size)
        val b = EditorState().taps(PlanTool.POLYGON, p(0.0, 0.0), p(4.0, 0.0), p(4.0, 2.0))
        assertTrue(b.canClose)
        assertEquals(1, b.close().plan.rooms.size)
        assertTrue(EditorState().taps(PlanTool.POLYGON, p(0.0, 0.0), p(4.0, 0.0)).close().plan.rooms.isEmpty())    // two corners are not a room
    }

    @Test fun freeWallAndObstacleUseTheCurrentMaterial() {
        val s = room().withMaterial(WallMaterial.BRICK).taps(PlanTool.WALL, p(2.0, 0.0), p(2.0, 3.0))
        assertEquals(WallMaterial.BRICK, s.plan.walls.single().material)
        val o = s.withMaterial(WallMaterial.METAL).taps(PlanTool.OBSTACLE, p(0.5, 0.5), p(1.0, 0.5), p(1.0, 1.0), p(0.5, 1.0)).close()
        assertEquals(WallMaterial.METAL, o.plan.obstacles.single().material)
    }

    @Test fun doorMustSitOnAWallAndCutsAGap() {
        val s = room().taps(PlanTool.OPENING, p(1.0, 0.03), p(2.0, -0.02))
        assertEquals(1, s.plan.openings.size)
        assertEquals(p(1.0, 0.0), s.plan.openings[0].a)
        assertEquals(5, s.plan.derivedWalls().size)                                  // top edge split in two
        val inMiddle = room().taps(PlanTool.OPENING, p(2.0, 1.5), p(3.0, 1.5))        // nowhere near a wall
        assertTrue(inMiddle.plan.openings.isEmpty())
    }

    @Test fun undoRedoWalkThroughHistory() {
        var s = room().taps(PlanTool.WALL, p(2.0, 0.0), p(2.0, 3.0))
        assertEquals(1, s.plan.walls.size)
        s = s.undo()
        assertEquals(0, s.plan.walls.size); assertEquals(1, s.plan.rooms.size)
        s = s.undo()
        assertTrue(s.plan.isEmpty); assertFalse(s.canUndo)
        s = s.redo().redo()
        assertEquals(1, s.plan.walls.size); assertFalse(s.canRedo)
        assertTrue(s.undo().redo().plan == s.plan)
        assertTrue(s.undo().taps(PlanTool.WALL, p(1.0, 0.0), p(1.0, 3.0)).future.isEmpty())   // a new edit drops the redo branch
    }

    @Test fun selectAndDragVertexMovesItAndUndoesInOneStep() {
        val base = room()
        var s = base.withTool(PlanTool.SELECT).dragBegin(p(4.02, 3.01), tol)                // grabs the corner (4, 3)
        assertEquals(Selection(ShapeKind.ROOM, 0, 2), s.selection)
        assertTrue(s.dragging)
        s = s.dragMove(p(5.0, 3.5), tol).dragMove(p(6.0, 4.0), tol).dragEnd()
        assertEquals(p(6.0, 4.0), s.plan.rooms[0].vertices[2])
        s = s.undo()
        assertEquals(p(4.0, 3.0), s.plan.rooms[0].vertices[2])
        assertEquals(base.plan, s.plan)
    }

    @Test fun dragOnEmptySpaceIsNotClaimedSoTheCallerPans() {
        val s = room().withTool(PlanTool.SELECT).dragBegin(p(9.0, 9.0), tol)
        assertFalse(s.dragging)
    }

    @Test fun tapSelectsVertexThenShapeThenNothing() {
        val s = room().taps(PlanTool.WALL, p(2.0, 0.0), p(2.0, 3.0)).withTool(PlanTool.SELECT)
        assertEquals(Selection(ShapeKind.ROOM, 0, 1), s.tap(p(4.0, 0.05), tol).selection)
        assertEquals(Selection(ShapeKind.WALL, 0), s.tap(p(2.05, 1.5), tol).selection)
        assertEquals(Selection(ShapeKind.ROOM, 0), s.tap(p(3.0, 2.0), tol).selection)
        assertNull(s.tap(p(8.0, 8.0), tol).selection)
    }

    @Test fun deleteRemovesSelectedShapeAndIsUndoable() {
        val s = room().withTool(PlanTool.SELECT).tap(p(2.0, 1.5), tol)
        val d = s.deleteSelected()
        assertTrue(d.plan.isEmpty); assertNull(d.selection)
        assertEquals(1, d.undo().plan.rooms.size)
    }

    @Test fun materialPickerChangesTheSelectedShape() {
        val s = room().withTool(PlanTool.SELECT).tap(p(2.0, 1.5), tol).withMaterial(WallMaterial.CONCRETE)
        assertEquals(WallMaterial.CONCRETE, s.plan.rooms[0].material)
        assertTrue(s.canUndo)
    }

    @Test fun twoRoomsInOnePlan() {
        val s = room().taps(PlanTool.RECTANGLE, p(4.0, 0.0), p(7.0, 3.0))
        assertEquals(2, s.plan.rooms.size)
        assertEquals(7, s.plan.derivedWalls().size)                                   // shared wall counted once
        assertEquals(7.0, s.plan.bounds()!!.widthM, 0.0)
    }
}
