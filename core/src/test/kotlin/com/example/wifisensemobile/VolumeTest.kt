package com.example.wifisensemobile

import com.example.wifisensemobile.heatmap.FittedVolume
import com.example.wifisensemobile.heatmap.Point2
import com.example.wifisensemobile.heatmap.SurveyPoint
import com.example.wifisensemobile.heatmap.Volume
import com.example.wifisensemobile.heatmap.WallMaterial
import com.example.wifisensemobile.heatmap.WallModel
import com.example.wifisensemobile.plan.Geometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.log10
import kotlin.math.max

class VolumeTest {
    // a 2 m long x 0.5 m deep cupboard
    private val cupboard = Volume(Geometry.rect(Point2(4.0, 3.0), Point2(6.0, 3.5)), WallMaterial.WOOD)
    private fun loss(v: Volume, a: Point2, b: Point2) = FittedVolume(v, v.material.obstacleDbPerM, false).loss(a, b)

    @Test fun chordIsLengthInsideAndEdgesAreCounted() {
        val through = cupboard.pass(Point2(5.0, 0.0), Point2(5.0, 8.0))            // across its depth
        assertEquals(0.5, through.chordM, 1e-9); assertEquals(2, through.edges)
        val along = cupboard.pass(Point2(0.0, 3.25), Point2(10.0, 3.25))           // lengthwise
        assertEquals(2.0, along.chordM, 1e-9); assertEquals(2, along.edges)
        assertEquals(0.0, cupboard.pass(Point2(0.0, 0.0), Point2(10.0, 1.0)).chordM, 0.0)
    }

    @Test fun cornerClipCostsLessThanLengthwisePass() {
        val clip = loss(cupboard, Point2(3.0, 3.4), Point2(4.4, 2.0))               // cuts the top-left corner by a few cm
        val lengthwise = loss(cupboard, Point2(0.0, 3.25), Point2(10.0, 3.25))
        val across = loss(cupboard, Point2(5.0, 0.0), Point2(5.0, 8.0))
        assertTrue("clip $clip < across $across", clip < across)
        assertTrue("across $across < lengthwise $lengthwise", across < lengthwise)
        assertTrue(clip < 2.0)                                                        // two surfaces + a few cm: about 1 dB
        assertEquals(0.0, loss(cupboard, Point2(0.0, 0.0), Point2(10.0, 1.0)), 0.0)  // missed entirely
    }

    private fun synthetic(dbPerM: Double, n: Int): List<SurveyPoint> {
        val hs = Point2(1.0, 4.0); val rnd = Random(3)
        return (0 until n).map { i ->
            val p = Point2(6.5 + (i % 4), 0.5 + (i * 7 % 15) * 0.5)
            val pass = Volume(Geometry.rect(Point2(3.0, 0.0), Point2(4.5, 8.0)), WallMaterial.WOOD).pass(hs, p)
            SurveyPoint(p.x, p.y, -35.0 - 30 * log10(max(hs.distanceTo(p), 0.5)) - 0.5 * pass.edges - dbPerM * pass.chordM + rnd.nextGaussian() * 0.5)
        } + (0 until n).map { i ->                                                      // plus readings that do not cross it
            val p = Point2(1.5 + (i % 4) * 0.5, 0.5 + (i * 5 % 15) * 0.5)
            SurveyPoint(p.x, p.y, -35.0 - 30 * log10(max(hs.distanceTo(p), 0.5)) + rnd.nextGaussian() * 0.5)
        }
    }
    private val slab = Volume(Geometry.rect(Point2(3.0, 0.0), Point2(4.5, 8.0)), WallMaterial.WOOD)   // 1.5 m thick, prior 8 dB/m

    @Test fun fitRecoversAKnownDbPerMetre() {
        val fit = WallModel.fit(Point2(1.0, 4.0), synthetic(30.0, 20), emptyList(), listOf(slab))
        assertTrue(fit.volumes[0].hasData)
        assertEquals(30.0, fit.volumes[0].dbPerM, 3.0)
        assertEquals(3.0, fit.exponent, 0.4)
    }

    @Test fun fewReadingsKeepThePrior() {
        val fit = WallModel.fit(Point2(1.0, 4.0), synthetic(30.0, 4), emptyList(), listOf(slab))   // 8 readings < 10
        assertFalse(fit.volumes[0].hasData)
        assertEquals(WallMaterial.WOOD.obstacleDbPerM, fit.volumes[0].dbPerM, 0.0)
    }
}
