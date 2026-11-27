package com.smartcar.control.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartcar.control.ui.theme.NdColors
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.smartcar.control.ui.anim.rememberAmbientPhase
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Shared E-Stop control. Engage is immediate; release requires hold 2s.
 * Callers must bind engage/release to existing latch APIs (do not restore stale control).
 */
@Composable
fun EStopButton(
    latched: Boolean,
    onEngage: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 88.dp,
    enabled: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    var holdingRelease by remember { mutableStateOf(false) }
    // 0..1 while the release is being held; drawn as a ring that fills in 2 s.
    val holdProgress = remember { Animatable(0f) }
    // Slow breathing halo while latched, so a locked car is obvious at a glance.
    val breathe = rememberAmbientPhase(1_800)
    val fill = when {
        !enabled -> NdColors.Bad.copy(alpha = 0.35f)
        latched -> NdColors.EStop
        else -> NdColors.EStop.copy(alpha = 0.92f)
    }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(diameter)
                .drawBehind {
                    if (!latched) return@drawBehind
                    val wave = 1f - abs(2f * breathe.value - 1f)
                    drawCircle(
                        NdColors.EStop.copy(alpha = .14f + .22f * wave),
                        radius = size.minDimension / 2f + (3f + 6f * wave).dp.toPx(),
                    )
                }
                .shadow(if (latched) 16.dp else 8.dp, CircleShape, ambientColor = NdColors.EStopGlow, spotColor = NdColors.EStopGlow)
                .clip(CircleShape)
                .background(fill)
                .border(3.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                .drawWithContent {
                    drawContent()
                    val progress = holdProgress.value
                    if (progress <= 0f) return@drawWithContent
                    val stroke = 4.dp.toPx()
                    val inset = 3.dp.toPx() + stroke / 2f
                    drawArc(
                        color = NdColors.Ok,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2f, size.height - inset * 2f),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                .semantics { contentDescription = "紧急停止" }
                .pointerInput(latched, enabled) {
                    detectTapGestures(
                        onPress = {
                            if (!enabled) return@detectTapGestures
                            if (!latched) {
                                onEngage()
                                return@detectTapGestures
                            }
                            holdingRelease = true
                            val job = scope.launch {
                                holdProgress.snapTo(0f)
                                holdProgress.animateTo(1f, tween(2_000, easing = LinearEasing))
                                onRelease()
                                holdingRelease = false
                            }
                            try {
                                tryAwaitRelease()
                            } finally {
                                job.cancel()
                                holdingRelease = false
                                scope.launch { holdProgress.animateTo(0f, tween(180)) }
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (latched) "LOCKED" else "急停",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                // Scale with the circle so "LOCKED" never touches the rim.
                fontSize = (diameter.value / 5f).sp,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                !latched -> "立即停止"
                holdingRelease -> "松开将取消…"
                else -> "长按 2s 解除"
            },
            color = if (latched) NdColors.Warn else NdColors.TextMuted,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
