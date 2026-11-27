package com.smartcar.control

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Turns the last three LD14 frames into the 256x256x3 float model input.
 *
 * Mirrors tools/radar_ai/ld14_raster.py (spec v2), which draws the training
 * data. RadarRasterTest pins both to the same pixels: change them together.
 *
 * - Sensor at pixel (128, 128); 8 m maps to 116 px (14.5 px per metre).
 * - Bearing is clockwise from the nose: x = r*sin(b) to the right, y = r*cos(b) forward.
 * - Every return lights a 3x3 block at 1.0. All points share one value, so the
 *   model can only learn motion from how the three time channels differ.
 * - Channel 0 = newest frame, 1 = previous, 2 = oldest.
 * - Older frames are rotated by the yaw the car has turned since they were
 *   captured, so turning on the spot does not make walls look like they move.
 */
object RadarRaster {
    const val SIZE = 256
    const val CHANNELS = 3
    const val PX_PER_M = 116.0 / 8.0
    const val CENTER_PX = 128.0
    const val INPUT_BYTES = SIZE * SIZE * CHANNELS * 4
    private const val MAX_RANGE_M = 8.0
    private const val SPLAT = 1

    fun interface PixelSink {
        fun light(px: Int, py: Int, channel: Int)
    }

    /**
     * @param framesNewestFirst framesNewestFirst[k] is drawn into channel k.
     * @param yawCorrectionDeg degrees (clockwise) the car has turned since frame k;
     *   subtracted from that frame's bearings.
     */
    fun rasterize(
        framesNewestFirst: List<List<RadarPointSample>>,
        yawCorrectionDeg: FloatArray,
        sink: PixelSink,
    ) {
        for (channel in 0 until minOf(CHANNELS, framesNewestFirst.size)) {
            val correction = yawCorrectionDeg.getOrElse(channel) { 0f }.toDouble()
            for (point in framesNewestFirst[channel]) {
                val distanceM = point.distanceMm.toDouble() / 1000.0
                if (distanceM <= 0.0 || distanceM > MAX_RANGE_M) continue
                val radians = Math.toRadians(point.angleDeg.toDouble() - correction)
                val x = distanceM * sin(radians)
                val y = distanceM * cos(radians)
                if (hypot(x, y) > MAX_RANGE_M) continue
                val px = floor(CENTER_PX + x * PX_PER_M + 0.5).toInt()
                val py = floor(CENTER_PX - y * PX_PER_M + 0.5).toInt()
                for (dy in -SPLAT..SPLAT) {
                    for (dx in -SPLAT..SPLAT) {
                        val qx = px + dx
                        val qy = py + dy
                        if (qx in 0 until SIZE && qy in 0 until SIZE) sink.light(qx, qy, channel)
                    }
                }
            }
        }
    }

    /** Allocates a reusable input tensor buffer. */
    fun newInputBuffer(): ByteBuffer = ByteBuffer.allocateDirect(INPUT_BYTES).order(ByteOrder.nativeOrder())

    private val zeroes by lazy { ByteArray(INPUT_BYTES) }

    /** Clears [buffer] and writes the float32 HWC tensor for the given frames. */
    fun fill(buffer: ByteBuffer, framesNewestFirst: List<List<RadarPointSample>>, yawCorrectionDeg: FloatArray) {
        buffer.clear()
        buffer.put(zeroes)
        rasterize(framesNewestFirst, yawCorrectionDeg) { px, py, channel ->
            buffer.putFloat(((py * SIZE + px) * CHANNELS + channel) * 4, 1f)
        }
        buffer.rewind()
    }
}
