package com.smartcar.control

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarRasterTest {
    private fun lit(frames: List<List<RadarPointSample>>, corrections: FloatArray): IntArray {
        val indices = ArrayList<Int>()
        RadarRaster.rasterize(frames, corrections) { px, py, channel ->
            indices += (py * RadarRaster.SIZE + px) * RadarRaster.CHANNELS + channel
        }
        return indices.sorted().toIntArray()
    }

    private fun p(angle: Float, distanceMm: Float) = RadarPointSample(angle, distanceMm, 200)

    /**
     * Golden pixels from tools/radar_ai/ld14_raster.py for the same frames:
     *   rasterize_polar([[(0,1000),(90,2000),(271.25,7000)],
     *                    [(30.5,1500),(359.5,8000)],
     *                    [(180,500),(45,8001),(10,0)]], [0, 2.5, -10])
     * If this fails, the app no longer draws what the model was trained on.
     */
    @Test
    fun matchesPythonTrainingRasterizer() {
        val frames = listOf(
            listOf(p(0f, 1000f), p(90f, 2000f), p(271.25f, 7000f)),
            listOf(p(30.5f, 1500f), p(359.5f, 8000f)),
            listOf(p(180f, 500f), p(45f, 8001f), p(10f, 0f)),
        )
        val expected = intArrayOf(
            8812, 8815, 8818, 9580, 9583, 9586, 10348, 10351, 10354, 83356, 83359, 83362,
            84124, 84127, 84130, 84892, 84895, 84898, 87165, 87168, 87171, 87933, 87936, 87939,
            88701, 88704, 88707, 96078, 96081, 96084, 96846, 96849, 96852, 97614, 97617, 97620,
            98004, 98007, 98010, 98772, 98775, 98778, 99540, 99543, 99546, 103292, 103295, 103298,
            104060, 104063, 104066, 104828, 104831, 104834,
        )
        assertArrayEquals(expected, lit(frames, floatArrayOf(0f, 2.5f, -10f)))
    }

    @Test
    fun pointStraightAheadLandsAboveTheSensor() {
        val indices = lit(listOf(listOf(p(0f, 2000f))), floatArrayOf(0f))
        // 2 m forward = 29 px up from (128, 128); 3x3 block centred on (128, 99).
        val centre = (99 * RadarRaster.SIZE + 128) * RadarRaster.CHANNELS
        assertTrue(centre in indices)
        assertEquals(9, indices.size)
    }

    @Test
    fun yawCorrectionUndoesTheCarTurning() {
        // The car turned 30 deg clockwise since the old frame: a wall seen at
        // 30 deg then is straight ahead now, exactly where the new frame sees it.
        val newest = lit(listOf(listOf(p(0f, 3000f))), floatArrayOf(0f))
        val older = lit(listOf(emptyList(), listOf(p(30f, 3000f))), floatArrayOf(0f, 30f))
        assertArrayEquals(newest.map { it + 1 }.toIntArray(), older)
    }

    @Test
    fun fillWritesOnesOnlyWherePixelsAreLit() {
        val buffer = RadarRaster.newInputBuffer()
        RadarRaster.fill(buffer, listOf(listOf(p(90f, 1000f))), floatArrayOf(0f))
        var ones = 0
        for (offset in 0 until RadarRaster.INPUT_BYTES step 4) {
            val value = buffer.getFloat(offset)
            if (value == 1f) ones++ else assertEquals(0f, value)
        }
        assertEquals(9, ones)
        // A second fill must not keep pixels from the first.
        RadarRaster.fill(buffer, listOf(listOf(p(270f, 1000f))), floatArrayOf(0f))
        ones = 0
        for (offset in 0 until RadarRaster.INPUT_BYTES step 4) if (buffer.getFloat(offset) == 1f) ones++
        assertEquals(9, ones)
    }
}
