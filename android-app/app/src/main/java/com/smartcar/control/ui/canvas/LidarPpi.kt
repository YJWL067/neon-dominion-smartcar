package com.smartcar.control.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import com.smartcar.control.ui.theme.NdColors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Decorative PPI rings + sweep — UI only, does not alter radar protocol. */
@Composable
fun LidarPpiCanvas(
    modifier: Modifier = Modifier,
    threatLevel: Float = 0f,
) {
    val transition = rememberInfiniteTransition(label = "ppi")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2500, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )
    Canvas(modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(cx, cy) * 0.92f
        val ringColor = NdColors.Cyan.copy(alpha = 0.35f)
        for (i in 1..4) {
            drawCircle(ringColor, radius = r * i / 4f, center = Offset(cx, cy), style = Stroke(1.dp.toPx()))
        }
        drawCircle(NdColors.Cyan.copy(alpha = 0.15f), radius = r, center = Offset(cx, cy))
        val rad = Math.toRadians(sweep.toDouble())
        val ex = cx + (r * cos(rad)).toFloat()
        val ey = cy + (r * sin(rad)).toFloat()
        drawLine(NdColors.Cyan.copy(alpha = 0.7f), Offset(cx, cy), Offset(ex, ey), strokeWidth = 2.dp.toPx())
        if (threatLevel > 0.3f) {
            val threatColor = when {
                threatLevel > 0.7f -> NdColors.Bad
                threatLevel > 0.45f -> NdColors.Warn
                else -> NdColors.Cyan
            }
            drawCircle(threatColor.copy(alpha = 0.25f), radius = r * (1f - threatLevel * 0.4f), center = Offset(cx, cy))
        }
    }
}
