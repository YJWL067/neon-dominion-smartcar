package com.smartcar.control.ui.boot

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import com.smartcar.control.ui.theme.NdColors

/**
 * NEON DOMINION emblem: a command hexagon around a double forward chevron.
 * Same geometry (108-unit viewport) as res/drawable/ic_launcher_foreground.xml,
 * so the boot animation and the launcher icon are the same mark.
 */
internal object BrandEmblemGeometry {
    const val VIEWPORT = 108f
    // Content spans x 29.75..78.25, y 26..82 inside the viewport.
    const val CONTENT = 56f

    fun hexagon() = Path().apply {
        moveTo(54f, 26f)
        lineTo(78.25f, 40f)
        lineTo(78.25f, 68f)
        lineTo(54f, 82f)
        lineTo(29.75f, 68f)
        lineTo(29.75f, 40f)
        close()
    }

    fun leadChevron() = Path().apply {
        moveTo(37f, 60f)
        lineTo(54f, 41f)
        lineTo(71f, 60f)
    }

    fun trailChevron() = Path().apply {
        moveTo(43f, 70.5f)
        lineTo(54f, 58.5f)
        lineTo(65f, 70.5f)
    }
}

private val ChevronLight = Color(0xFF7CF3FF)

/**
 * Draws the emblem. Every animated input is a lambda read inside the draw
 * block, so animating it only redraws this canvas and never recomposes.
 *
 * @param draw 0..1 stroke reveal: the hexagon traces first, then the chevrons.
 * @param glow 0..1 intensity of the soft halo.
 * @param sheen 0..1 position of a light glint running around the frame; < 0 hides it.
 */
@Composable
fun BrandEmblem(
    modifier: Modifier = Modifier,
    draw: () -> Float = { 1f },
    glow: () -> Float = { .5f },
    sheen: () -> Float = { -1f },
) {
    val hexagon = remember { BrandEmblemGeometry.hexagon() }
    val lead = remember { BrandEmblemGeometry.leadChevron() }
    val trail = remember { BrandEmblemGeometry.trailChevron() }
    val measure = remember { PathMeasure() }
    val scratch = remember { Path() }

    Canvas(modifier) {
        val unit = size.minDimension * .92f / BrandEmblemGeometry.CONTENT
        val originX = size.width / 2f - 54f * unit
        val originY = size.height / 2f - 54f * unit
        val progress = draw().coerceIn(0f, 1f)
        val hexProgress = (progress / .62f).coerceIn(0f, 1f)
        val leadProgress = ((progress - .45f) / .35f).coerceIn(0f, 1f)
        val trailProgress = ((progress - .62f) / .38f).coerceIn(0f, 1f)
        val halo = glow().coerceIn(0f, 1f)

        translate(originX, originY) {
            scale(unit, unit, pivot = Offset.Zero) {
                val hexBrush = Brush.linearGradient(listOf(NdColors.Cyan, NdColors.Magenta), Offset(30f, 26f), Offset(78f, 82f))
                val leadBrush = Brush.linearGradient(listOf(ChevronLight, NdColors.Cyan), Offset(37f, 41f), Offset(71f, 60f))

                // Layered halo: wide, faint strokes read as glow without a blur pass.
                if (hexProgress > 0f) {
                    trimmed(measure, hexagon, hexProgress, scratch)
                    drawPath(scratch, NdColors.Cyan.copy(alpha = .05f + .07f * halo), style = Stroke(14f, join = StrokeJoin.Round))
                    drawPath(scratch, NdColors.Cyan.copy(alpha = .10f + .12f * halo), style = Stroke(7f, join = StrokeJoin.Round))
                    drawPath(scratch, hexBrush, style = Stroke(3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                if (leadProgress > 0f) {
                    trimmed(measure, lead, leadProgress, scratch)
                    drawPath(scratch, NdColors.Cyan.copy(alpha = .10f + .14f * halo), style = Stroke(10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(scratch, leadBrush, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                if (trailProgress > 0f) {
                    trimmed(measure, trail, trailProgress, scratch)
                    drawPath(scratch, NdColors.Magenta.copy(alpha = .85f), style = Stroke(3.6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }

                // A short bright glint travelling around the finished frame.
                val glint = sheen()
                if (glint >= 0f && hexProgress >= 1f) {
                    measure.setPath(hexagon, false)
                    val length = measure.length
                    val start = glint.coerceIn(0f, 1f) * length
                    val span = length * .12f
                    scratch.reset()
                    measure.getSegment(start, (start + span).coerceAtMost(length), scratch, true)
                    if (start + span > length) measure.getSegment(0f, start + span - length, scratch, true)
                    drawPath(scratch, Color.White.copy(alpha = .75f), style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

private fun DrawScope.trimmed(measure: PathMeasure, source: Path, fraction: Float, out: Path) {
    measure.setPath(source, false)
    out.reset()
    measure.getSegment(0f, measure.length * fraction, out, true)
}
