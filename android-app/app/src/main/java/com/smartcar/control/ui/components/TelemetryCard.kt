package com.smartcar.control.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartcar.control.ui.theme.NdColors
import com.smartcar.control.ui.theme.NdType

@Composable
fun TelemetryCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    sparkline: List<Float>? = null,
    accent: androidx.compose.ui.graphics.Color = NdColors.Cyan,
) {
    NdCard(modifier = modifier, accent = accent.copy(alpha = 0.45f)) {
        Column {
            Text(title, color = NdColors.TextMuted, fontSize = NdType.Caption, maxLines = 1)
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                color = NdColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = NdType.Mono,
                maxLines = 1,
            )
            if (!sparkline.isNullOrEmpty()) {
                Spacer(Modifier.height(8.dp))
                Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                    val pts = sparkline
                    if (pts.size < 2) return@Canvas
                    val min = pts.minOrNull() ?: 0f
                    val max = pts.maxOrNull() ?: 1f
                    val range = (max - min).takeIf { it > 1e-3f } ?: 1f
                    val path = Path()
                    pts.forEachIndexed { i, v ->
                        val x = size.width * i / (pts.size - 1).coerceAtLeast(1)
                        val y = size.height * (1f - (v - min) / range)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        }
    }
}
