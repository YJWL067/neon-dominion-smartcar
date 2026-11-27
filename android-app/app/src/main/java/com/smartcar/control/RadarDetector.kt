package com.smartcar.control

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * One moving obstacle in the car frame (x to the right, y forward, metres),
 * measured at the newest of the three input frames.
 */
data class RadarTarget(
    val xM: Float,
    val yM: Float,
    val widthM: Float,
    val depthM: Float,
    val confidence: Float,
) {
    val distanceM: Float get() = hypot(xM, yM)

    /** Clockwise from the nose, 0..360. */
    val bearingDeg: Float
        get() = ((Math.toDegrees(atan2(xM.toDouble(), yM.toDouble())).toFloat() % 360f) + 360f) % 360f
}

/**
 * Decodes the YOLOv8 single-class head (1 x 5 x N: cx, cy, w, h, score) into
 * targets, with greedy non-maximum suppression so one obstacle is one target.
 */
object RadarDetector {
    const val DEFAULT_IOU = 0.45f
    const val MAX_TARGETS = 8
    private const val NORMALISED_LIMIT = 8f

    fun decode(
        output: Array<FloatArray>,
        minConfidence: Float,
        iouThreshold: Float = DEFAULT_IOU,
        maxTargets: Int = MAX_TARGETS,
    ): List<RadarTarget> {
        require(output.size >= 5) { "expected 5 output rows, got ${output.size}" }
        val scores = output[4]
        val candidates = scores.indices.filter { scores[it] >= minConfidence }.sortedByDescending { scores[it] }
        if (candidates.isEmpty()) return emptyList()
        // Ultralytics' TFLite export emits boxes normalised to the image (a box
        // hanging off an edge can exceed 1, seen up to ~2.5); other exports use
        // input pixels, where any in-range target has a centre well above 8.
        val normalised = candidates.all { output[0][it] <= NORMALISED_LIMIT && output[1][it] <= NORMALISED_LIMIT && output[2][it] <= NORMALISED_LIMIT && output[3][it] <= NORMALISED_LIMIT }
        val scale = if (normalised) RadarRaster.SIZE.toFloat() else 1f

        val kept = ArrayList<FloatArray>()
        for (index in candidates) {
            val box = floatArrayOf(
                output[0][index] * scale,
                output[1][index] * scale,
                output[2][index] * scale,
                output[3][index] * scale,
                scores[index],
            )
            if (kept.none { iou(it, box) > iouThreshold }) kept += box
            if (kept.size >= maxTargets) break
        }
        val pxPerM = RadarRaster.PX_PER_M.toFloat()
        val center = RadarRaster.CENTER_PX.toFloat()
        return kept.map { box ->
            RadarTarget(
                xM = (box[0] - center) / pxPerM,
                yM = (center - box[1]) / pxPerM,
                widthM = box[2] / pxPerM,
                depthM = box[3] / pxPerM,
                confidence = box[4],
            )
        }
    }

    /** Intersection over union of two centre-format boxes (cx, cy, w, h, ...). */
    fun iou(a: FloatArray, b: FloatArray): Float {
        val left = max(a[0] - a[2] / 2f, b[0] - b[2] / 2f)
        val right = min(a[0] + a[2] / 2f, b[0] + b[2] / 2f)
        val top = max(a[1] - a[3] / 2f, b[1] - b[3] / 2f)
        val bottom = min(a[1] + a[3] / 2f, b[1] + b[3] / 2f)
        val intersection = max(0f, right - left) * max(0f, bottom - top)
        val union = a[2] * a[3] + b[2] * b[3] - intersection
        return if (union <= 0f) 0f else intersection / union
    }
}
