package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarDetectorTest {
    /** Builds a 5 x N head output from (cx, cy, w, h, score) rows. */
    private fun head(vararg boxes: FloatArray): Array<FloatArray> =
        Array(5) { row -> FloatArray(boxes.size) { boxes[it][row] } }

    @Test
    fun normalisedBoxIsConvertedToCarFrameMetres() {
        // Centre 29 px right of and 29 px above the sensor = 2 m right, 2 m ahead.
        val output = head(floatArrayOf(157f / 256f, 99f / 256f, 14.5f / 256f, 29f / 256f, .9f))
        val target = RadarDetector.decode(output, minConfidence = .5f).single()
        assertEquals(2f, target.xM, 1e-3f)
        assertEquals(2f, target.yM, 1e-3f)
        assertEquals(1f, target.widthM, 1e-3f)
        assertEquals(2f, target.depthM, 1e-3f)
        assertEquals(45f, target.bearingDeg, 1e-2f)
        assertEquals(2.828f, target.distanceM, 1e-3f)
    }

    @Test
    fun pixelBoxesAreAcceptedToo() {
        val output = head(floatArrayOf(128f, 157f, 10f, 10f, .8f))
        val target = RadarDetector.decode(output, minConfidence = .5f).single()
        assertEquals(0f, target.xM, 1e-3f)
        assertEquals(-2f, target.yM, 1e-3f)
        assertEquals(180f, target.bearingDeg, 1e-2f)
    }

    @Test
    fun overlappingCandidatesCollapseToTheStrongest() {
        val output = head(
            floatArrayOf(.50f, .30f, .06f, .06f, .70f),
            floatArrayOf(.505f, .302f, .06f, .06f, .92f),
            floatArrayOf(.80f, .80f, .05f, .05f, .60f),
            floatArrayOf(.20f, .20f, .05f, .05f, .30f), // below threshold
        )
        val targets = RadarDetector.decode(output, minConfidence = .45f)
        assertEquals(2, targets.size)
        assertEquals(.92f, targets[0].confidence, 1e-6f)
        assertEquals(.60f, targets[1].confidence, 1e-6f)
    }

    @Test
    fun nothingAboveThresholdMeansNoTargets() {
        val output = head(floatArrayOf(.5f, .5f, .1f, .1f, .2f))
        assertTrue(RadarDetector.decode(output, minConfidence = .45f).isEmpty())
    }

    @Test
    fun iouOfIdenticalAndDisjointBoxes() {
        val a = floatArrayOf(10f, 10f, 4f, 4f)
        assertEquals(1f, RadarDetector.iou(a, a), 1e-6f)
        assertEquals(0f, RadarDetector.iou(a, floatArrayOf(30f, 30f, 4f, 4f)), 1e-6f)
    }
}
