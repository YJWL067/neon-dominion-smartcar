package com.smartcar.control.ui.boot

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartcar.control.ui.theme.NdColors
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** The vehicle units the boot sequence self-tests, in grid order. */
enum class BootUnitKind { WLAN, MAIN, AUTH, DRIVE, POWER, ENV, NODE, GNSS, LIDAR }

enum class BootUnitStatus { PENDING, OK, WARN, FAIL }

/**
 * One self-test unit. [status] comes from live telemetry and stays [BootUnitStatus.PENDING]
 * until the answer is actually known; a unit still pending at the diagnostics deadline is
 * shown as [timeoutStatus] / [timeoutDetail].
 *
 * @param gauge 0..1 resting pose of the unit glyph (signal bars, charge, heading, temperature).
 */
data class BootUnit(
    val kind: BootUnitKind,
    val code: String,
    val label: String,
    val status: BootUnitStatus,
    val detail: String,
    val timeoutStatus: BootUnitStatus = BootUnitStatus.WARN,
    val timeoutDetail: String = "未验证",
    val gauge: Float = 1f,
)

private const val POWER_ON_MS = 560
private const val TRACE_DELAY_MS = 240L
private const val TRACE_MS = 1_100
private const val SPLIT_MS = 640
private const val TILE_STAGGER_MS = 85L
private const val TILE_ENTER_MS = 380
private const val MIN_SCAN_MS = 640L
private const val DIAG_DEADLINE_MS = 2_400L
private const val READY_HOLD_MS = 640L
private const val EXIT_MS = 760
private const val SKIP_EXIT_MS = 380

private class BootAnchors {
    var root: LayoutCoordinates? = null
    var emblem: LayoutCoordinates? = null
}

/**
 * Launch sequence, in four acts:
 *  1. power-on: a scan line opens the screen like a display warming up;
 *  2. the emblem traces itself inside a rotating HUD reticle, the wordmark settles;
 *  3. the brand glides left and a 3x3 diagnostics grid slides in: every unit runs its
 *     own test animation and resolves to the real telemetry result (OK / WARN / FAIL);
 *  4. a shockwave confirms the verdict and an iris opens from the emblem onto the cockpit.
 *
 * The cockpit behind is not composed until act 2 holds still ([onWarmUp]), so its heavy
 * first composition cannot stall a moving animation. Any tap skips straight to the iris;
 * the system "remove animations" setting skips the whole sequence.
 *
 * Per-frame values are read only in draw/graphicsLayer lambdas; composition happens only
 * when a phase changes or a unit resolves.
 */
@Composable
fun BootSequence(
    units: List<BootUnit>,
    versionName: String,
    onWarmUp: () -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val latestOnFinished by rememberUpdatedState(onFinished)
    val latestOnWarmUp by rememberUpdatedState(onWarmUp)
    val reducedMotion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    if (reducedMotion) {
        LaunchedEffect(Unit) {
            latestOnWarmUp()
            latestOnFinished()
        }
        return
    }

    // Milliseconds since the first frame; drives every looping detail.
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) withFrameMillis {
            if (start < 0L) start = it
            clock.longValue = it - start
        }
    }
    val now: () -> Long = { clock.longValue }

    val powerOn = remember { Animatable(0f) }
    val emblemDraw = remember { Animatable(0f) }
    val titleIn = remember { Animatable(0f) }
    val reticle = remember { Animatable(0f) }
    val split = remember { Animatable(0f) }
    val readyPulse = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    var warmed by remember { mutableStateOf(false) }
    var diagActive by remember { mutableStateOf(false) }
    var forceResolve by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var exiting by remember { mutableStateOf(false) }
    val verdicts = remember { mutableStateMapOf<Int, BootUnitStatus>() }
    val unitCount = units.size
    val scope = rememberCoroutineScope()
    val anchors = remember { BootAnchors() }
    var mainJob by remember { mutableStateOf<Job?>(null) }

    suspend fun warmUp() {
        if (warmed) return
        warmed = true
        latestOnWarmUp()
        // The cockpit's first composition lands in the next frame or two. Wait it out so
        // no time-based animation is running across that stall (it would jump ahead).
        repeat(3) { withFrameMillis { } }
    }

    suspend fun leave(durationMs: Int) {
        exiting = true
        warmUp()
        exit.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing))
        latestOnFinished()
    }

    fun skip() {
        if (exiting) return
        exiting = true
        mainJob?.cancel()
        scope.launch { leave(SKIP_EXIT_MS) }
    }

    LaunchedEffect(Unit) {
        mainJob = launch {
            launch { powerOn.animateTo(1f, tween(POWER_ON_MS, easing = FastOutSlowInEasing)) }
            delay(TRACE_DELAY_MS)
            launch { emblemDraw.animateTo(1f, tween(TRACE_MS, easing = FastOutSlowInEasing)) }
            launch {
                delay(480)
                titleIn.animateTo(1f, tween(620, easing = LinearOutSlowInEasing))
            }
            launch {
                delay(420)
                reticle.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
            }
            // Everything above has finished: the emblem only breathes now, which is the
            // one moment a hitch from composing the cockpit goes unnoticed.
            delay(TRACE_MS + 200L)
            warmUp()
            diagActive = true
            val deadline = launch {
                delay(DIAG_DEADLINE_MS)
                forceResolve = true
            }
            split.animateTo(1f, tween(SPLIT_MS, easing = FastOutSlowInEasing))
            snapshotFlow { verdicts.size }.first { it >= unitCount }
            deadline.cancel()
            ready = true
            launch { readyPulse.animateTo(1f, tween(1_100, easing = LinearOutSlowInEasing)) }
            delay(READY_HOLD_MS)
            leave(EXIT_MS)
        }
    }

    val verdictTint = when {
        verdicts.values.any { it == BootUnitStatus.FAIL } -> NdColors.Bad
        verdicts.values.any { it == BootUnitStatus.WARN } -> NdColors.Warn
        ready -> NdColors.Ok
        else -> NdColors.Cyan
    }
    val progressTarget = when {
        ready -> 1f
        diagActive -> .25f + .75f * verdicts.size / unitCount.coerceAtLeast(1)
        else -> .25f
    }
    val progress = animateFloatAsState(progressTarget, tween(520, easing = FastOutSlowInEasing), label = "boot-progress")

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { anchors.root = it }
            .graphicsLayer {
                // Offscreen only while the iris punches through; otherwise draw direct.
                compositingStrategy = if (exit.value > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                val p = powerOn.value
                if (p < 1f) {
                    val line = (p / .45f).coerceIn(0f, 1f)
                    val open = smoothStep(((p - .32f) / .68f).coerceIn(0f, 1f))
                    val cy = size.height / 2f
                    val half = size.height / 2f * open
                    if (half > 0f) clipRect(top = cy - half, bottom = cy + half) { this@drawWithContent.drawContent() }
                    val lineWidth = size.width * line
                    if (lineWidth > 0f) {
                        val startX = center.x - lineWidth / 2f
                        val endX = center.x + lineWidth / 2f
                        val alpha = 1f - .75f * open
                        val beam = Brush.horizontalGradient(
                            listOf(Color.Transparent, NdColors.Cyan.copy(alpha = alpha), Color.White.copy(alpha = alpha), NdColors.Cyan.copy(alpha = alpha), Color.Transparent),
                            startX = startX, endX = endX,
                        )
                        drawLine(beam, Offset(startX, cy - half), Offset(endX, cy - half), 2.dp.toPx())
                        if (half > 0f) drawLine(beam, Offset(startX, cy + half), Offset(endX, cy + half), 2.dp.toPx())
                    }
                } else {
                    drawContent()
                }
                val e = exit.value
                if (e > 0f) {
                    val root = anchors.root
                    val emblem = anchors.emblem
                    val c = if (root != null && emblem != null && root.isAttached && emblem.isAttached) {
                        root.localPositionOf(emblem, Offset(emblem.size.width / 2f, emblem.size.height / 2f))
                    } else center
                    val farthest = maxOf(
                        hypot(c.x, c.y), hypot(size.width - c.x, c.y),
                        hypot(c.x, size.height - c.y), hypot(size.width - c.x, size.height - c.y),
                    )
                    val radius = farthest * 1.2f * e
                    if (radius > 1f) {
                        drawCircle(
                            Brush.radialGradient(0f to Color.Black, .84f to Color.Black, 1f to Color.Transparent, center = c, radius = radius),
                            radius = radius, center = c, blendMode = BlendMode.DstOut,
                        )
                        drawCircle(NdColors.Cyan.copy(alpha = .75f * (1f - e)), radius * .9f, c, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { skip() },
    ) {
        BootBackdrop(Modifier.fillMaxSize())
        BootHudFrame(Modifier.fillMaxSize(), now = now, appear = { reticle.value })

        val panelWidth = minOf(maxWidth * .54f, 460.dp)
        val sidePad = 26.dp
        val brandCenterX = (maxWidth - panelWidth - sidePad) / 2f
        val brandShift = maxWidth / 2f - brandCenterX
        val emblemSize = minOf(maxHeight * .36f, 132.dp)

        Column(
            Modifier
                .align(Alignment.Center)
                .graphicsLayer { translationX = -brandShift.toPx() * split.value },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(emblemSize * 1.36f).onGloballyPositioned { anchors.emblem = it },
                contentAlignment = Alignment.Center,
            ) {
                EmblemReticle(Modifier.fillMaxSize(), now = now, appear = { reticle.value }, pulse = { readyPulse.value }, tint = verdictTint)
                BrandEmblem(
                    Modifier.size(emblemSize),
                    draw = { emblemDraw.value },
                    glow = {
                        val base = pingPong(now(), 1_600)
                        val pulse = readyPulse.value
                        if (pulse > 0f) max(base, 1f - pulse) else base
                    },
                    sheen = { if (emblemDraw.value >= 1f) (now() % 2_600L) / 2_600f else -1f },
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "NEON DOMINION",
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(Color.White, Color(0xFFBFF6FF), NdColors.Cyan)),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 5.sp,
                ),
                maxLines = 1,
                modifier = Modifier
                    .graphicsLayer {
                        alpha = titleIn.value
                        translationY = (1f - titleIn.value) * 10.dp.toPx()
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        // A light sweep across the letters once every 3.2 s.
                        val sweep = ((now() % 3_200L) / 3_200f) / .35f
                        if (sweep <= 1f && titleIn.value >= 1f) {
                            val band = size.height * 2.2f
                            val x = -band + (size.width + band * 2f) * sweep
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = .9f), Color.Transparent),
                                    start = Offset(x - band / 2f, 0f), end = Offset(x + band / 2f, size.height),
                                ),
                                blendMode = BlendMode.SrcAtop,
                            )
                        }
                    },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "TACTICAL  DRIVE  OS",
                color = NdColors.TextMuted,
                fontSize = 9.sp,
                letterSpacing = 4.sp,
                maxLines = 1,
                modifier = Modifier.graphicsLayer { alpha = titleIn.value },
            )
        }

        if (diagActive) {
            val rows = units.chunked(3)
            val tileHeight = ((maxHeight - 120.dp) / rows.size.coerceAtLeast(1)).coerceIn(48.dp, 66.dp)
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = sidePad)
                    .width(panelWidth)
                    .graphicsLayer {
                        alpha = split.value
                        translationX = (1f - split.value) * 56.dp.toPx()
                    },
            ) {
                DiagnosticsHeader(resolved = verdicts.size, total = unitCount, now = now)
                Spacer(Modifier.height(8.dp))
                rows.forEachIndexed { row, rowUnits ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowUnits.forEachIndexed { col, unit ->
                            val index = row * 3 + col
                            DiagnosticTile(
                                unit = unit,
                                index = index,
                                now = now,
                                forceResolve = forceResolve,
                                onResolved = { i, status -> verdicts[i] = status },
                                modifier = Modifier.weight(1f).height(tileHeight),
                            )
                        }
                        repeat(3 - rowUnits.size) { Spacer(Modifier.weight(1f)) }
                    }
                    if (row < rows.lastIndex) Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(10.dp))
                DiagnosticsSummary(ready = ready, verdicts = verdicts.values.toList())
            }
        }

        // Hairline progress along the bottom edge; drawn, never recomposed per frame.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind {
                    drawRect(NdColors.Cyan.copy(alpha = .10f))
                    drawRect(
                        Brush.horizontalGradient(listOf(NdColors.Cyan, NdColors.Magenta), endX = size.width),
                        size = size.copy(width = size.width * progress.value),
                    )
                },
        )
        Text(
            "轻触任意处跳过",
            color = NdColors.TextMuted.copy(alpha = .7f),
            fontSize = 9.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 10.dp)
                .graphicsLayer { alpha = titleIn.value },
        )
        Text(
            "v$versionName",
            color = NdColors.TextMuted.copy(alpha = .7f),
            fontSize = 9.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 10.dp)
                .graphicsLayer { alpha = titleIn.value },
        )
    }
}

/** Static backdrop in its own layer: re-recorded only on resize, never per frame. */
@Composable
private fun BootBackdrop(modifier: Modifier) {
    Box(
        modifier
            .graphicsLayer()
            .drawWithCache {
                val background = Brush.radialGradient(
                    listOf(Color(0xFF13284A), Color(0xFF0A1528), Color(0xFF04070E)),
                    center = Offset(size.width / 2f, size.height * .45f),
                    radius = size.maxDimension * .62f,
                )
                val vignette = Brush.radialGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = .55f)),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = size.maxDimension * .72f,
                )
                val gridColor = NdColors.Cyan.copy(alpha = .035f)
                val cell = 38.dp.toPx()
                onDrawBehind {
                    drawRect(background)
                    val rowHeight = cell * sqrt(3f) / 2f
                    var row = 0
                    var y = 0f
                    while (y <= size.height + rowHeight) {
                        var x = if (row % 2 == 0) 0f else cell / 2f
                        while (x <= size.width + cell) {
                            drawHexOutline(Offset(x, y), cell * .5f, gridColor)
                            x += cell
                        }
                        y += rowHeight
                        row++
                    }
                    drawRect(vignette)
                }
            },
    )
}

/** Corner brackets, sequence title and a live T+ timer, all drawn (no recomposition). */
@Composable
private fun BootHudFrame(modifier: Modifier, now: () -> Long, appear: () -> Float) {
    val measurer = rememberTextMeasurer()
    val labelStyle = remember {
        TextStyle(color = NdColors.Cyan.copy(alpha = .6f), fontSize = 9.sp, fontFamily = FontFamily.Monospace, letterSpacing = 1.5.sp)
    }
    val title = remember(measurer) { measurer.measure("NDX-OS // BOOT SEQUENCE", labelStyle) }
    Canvas(modifier) {
        val a = appear()
        if (a <= 0f) return@Canvas
        val inset = 12.dp.toPx()
        val length = 22.dp.toPx() * a
        val stroke = 1.5.dp.toPx()
        val color = NdColors.Cyan.copy(alpha = .55f * a)
        val w = size.width
        val h = size.height
        fun bracket(corner: Offset, dx: Float, dy: Float) {
            drawLine(color, corner, Offset(corner.x + dx * length, corner.y), stroke, StrokeCap.Square)
            drawLine(color, corner, Offset(corner.x, corner.y + dy * length), stroke, StrokeCap.Square)
        }
        bracket(Offset(inset, inset), 1f, 1f)
        bracket(Offset(w - inset, inset), -1f, 1f)
        bracket(Offset(inset, h - inset), 1f, -1f)
        bracket(Offset(w - inset, h - inset), -1f, -1f)
        val textY = inset + 5.dp.toPx()
        drawText(title, topLeft = Offset(inset + 10.dp.toPx(), textY), alpha = a)
        val timer = measurer.measure(String.format(Locale.US, "T+ %05.2f s", now() / 1000f), labelStyle)
        drawText(timer, topLeft = Offset(w - inset - 10.dp.toPx() - timer.size.width, textY), alpha = a)
    }
}

/** Rotating tick ring and counter-rotating arcs around the emblem, plus the verdict shockwave. */
@Composable
private fun EmblemReticle(modifier: Modifier, now: () -> Long, appear: () -> Float, pulse: () -> Float, tint: Color) {
    Canvas(modifier) {
        val a = appear()
        if (a <= 0f) return@Canvas
        val r = size.minDimension / 2f
        val ms = now()
        val tickCount = 72
        val shown = (tickCount * a).toInt()
        val hairline = 1.dp.toPx()
        rotate(ms * .006f, center) {
            for (i in 0 until shown) {
                val angle = Math.toRadians(i * 5.0 - 90.0)
                val major = i % 6 == 0
                val inner = r * (if (major) .86f else .91f)
                val outer = r * .96f
                val cs = cos(angle).toFloat()
                val sn = sin(angle).toFloat()
                drawLine(
                    tint.copy(alpha = (if (major) .55f else .22f) * a),
                    Offset(center.x + inner * cs, center.y + inner * sn),
                    Offset(center.x + outer * cs, center.y + outer * sn),
                    hairline,
                )
            }
        }
        val arcR = r * .79f
        val topLeft = Offset(center.x - arcR, center.y - arcR)
        val arcSize = Size(arcR * 2f, arcR * 2f)
        val arcStroke = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round)
        drawArc(NdColors.Cyan.copy(alpha = .75f * a), ms * .04f, 64f * a, false, topLeft, arcSize, style = arcStroke)
        drawArc(NdColors.Magenta.copy(alpha = .65f * a), 180f - ms * .028f, 38f * a, false, topLeft, arcSize, style = arcStroke)
        val p = pulse()
        if (p > 0f && p < 1f) {
            for (k in 0..1) {
                val q = ((p - k * .18f) / (1f - k * .18f)).coerceIn(0f, 1f)
                if (q <= 0f || q >= 1f) continue
                drawCircle(tint.copy(alpha = (1f - q) * .75f), r * (.55f + .95f * q), center, style = Stroke((2.5f * (1f - q) + .5f).dp.toPx()))
            }
        }
    }
}

@Composable
private fun DiagnosticsHeader(resolved: Int, total: Int, now: () -> Long) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SYSTEM DIAGNOSTICS", color = NdColors.Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, maxLines = 1)
            Text("  //  单元自检", color = NdColors.TextMuted, fontSize = 10.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(
                "$resolved / $total",
                color = if (resolved >= total) NdColors.Ok else NdColors.Cyan,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .drawBehind {
                    drawRect(NdColors.Cyan.copy(alpha = .18f))
                    val t = (now() % 1_400L) / 1_400f
                    val span = size.width * .22f
                    val x = -span + (size.width + span) * t
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, NdColors.Cyan, Color.Transparent), startX = x, endX = x + span),
                        topLeft = Offset(x, 0f),
                        size = Size(span, size.height),
                    )
                },
        )
    }
}

@Composable
private fun DiagnosticsSummary(ready: Boolean, verdicts: List<BootUnitStatus>) {
    val fails = verdicts.count { it == BootUnitStatus.FAIL }
    val warns = verdicts.count { it == BootUnitStatus.WARN }
    val (text, color) = when {
        !ready -> "正在逐项检测 · 结果取自实时遥测" to NdColors.TextMuted
        fails > 0 -> "$fails 项异常 · 请检查后再驾驶" to NdColors.Bad
        warns > 0 -> "$warns 项提示 · 可以驾驶" to NdColors.Warn
        else -> "ALL SYSTEMS NOMINAL · 全部单元正常" to NdColors.Ok
    }
    Text(text, color = color, fontSize = 10.sp, fontWeight = if (ready) FontWeight.Bold else FontWeight.Normal, letterSpacing = 1.sp, maxLines = 1)
}

private fun statusColor(status: BootUnitStatus?): Color = when (status) {
    BootUnitStatus.OK -> NdColors.Ok
    BootUnitStatus.WARN -> NdColors.Warn
    BootUnitStatus.FAIL -> NdColors.Bad
    else -> NdColors.Cyan
}

private fun statusTag(status: BootUnitStatus): String = when (status) {
    BootUnitStatus.OK -> "OK"
    BootUnitStatus.WARN -> "WARN"
    BootUnitStatus.FAIL -> "FAIL"
    BootUnitStatus.PENDING -> "…"
}

/**
 * One unit: slides in, runs its own test animation for at least [MIN_SCAN_MS], then
 * resolves to the live result (or the timeout verdict) with a colour flash. The result
 * is frozen at that moment so a flapping value cannot make the tile flicker.
 */
@Composable
private fun DiagnosticTile(
    unit: BootUnit,
    index: Int,
    now: () -> Long,
    forceResolve: Boolean,
    onResolved: (Int, BootUnitStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestUnit by rememberUpdatedState(unit)
    val latestForce by rememberUpdatedState(forceResolve)
    val latestOnResolved by rememberUpdatedState(onResolved)
    val enter = remember { Animatable(0f) }
    val settle = remember { Animatable(0f) }
    var scanning by remember { mutableStateOf(false) }
    var verdict by remember { mutableStateOf<BootUnitStatus?>(null) }
    var shownDetail by remember { mutableStateOf("") }
    var shownGauge by remember { mutableFloatStateOf(1f) }
    var scanStartedAt by remember { mutableLongStateOf(0L) }
    var frozenSeconds by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        delay(index * TILE_STAGGER_MS)
        launch { enter.animateTo(1f, tween(TILE_ENTER_MS, easing = FastOutSlowInEasing)) }
        delay(120)
        scanStartedAt = now()
        scanning = true
        delay(MIN_SCAN_MS)
        snapshotFlow { latestUnit.status != BootUnitStatus.PENDING || latestForce }.first { it }
        val current = latestUnit
        val known = current.status != BootUnitStatus.PENDING
        frozenSeconds = (now() - scanStartedAt) / 1000f
        shownDetail = if (known) current.detail else current.timeoutDetail
        shownGauge = current.gauge
        val result = if (known) current.status else current.timeoutStatus
        verdict = result
        scanning = false
        latestOnResolved(index, result)
        settle.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }

    val accent = statusColor(verdict)
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 10.dp.toPx()
            }
            .clip(shape)
            .drawBehind {
                drawRect(Color(0xFF0A1424).copy(alpha = .88f))
                val resolved = verdict
                if (resolved == null && scanning) {
                    val t = ((now() - scanStartedAt) % 950L) / 950f
                    val band = size.width * .45f
                    val x = -band + (size.width + band) * t
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, NdColors.Cyan.copy(alpha = .16f), Color.Transparent), startX = x, endX = x + band),
                        topLeft = Offset(x, 0f),
                        size = Size(band, size.height),
                    )
                }
                val s = settle.value
                if (resolved != null && s < 1f) drawRect(accent.copy(alpha = .24f * (1f - s)))
                val stroke = 1.dp.toPx()
                drawRoundRect(
                    accent.copy(alpha = if (resolved == null) .30f else .42f + .5f * (1f - s)),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(7.dp.toPx()),
                    style = Stroke(stroke),
                )
                drawRect(
                    accent.copy(alpha = if (resolved == null) .5f else .95f),
                    topLeft = Offset(0f, size.height * .22f),
                    size = Size(2.dp.toPx(), size.height * .56f),
                )
            }
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(28.dp)) {
                val resolved = verdict
                val active = scanning || resolved != null
                val seconds = when {
                    resolved != null -> frozenSeconds
                    scanning -> (now() - scanStartedAt) / 1000f
                    else -> 0f
                }
                drawUnitGlyph(
                    kind = unit.kind,
                    color = if (active) accent else NdColors.TextMuted.copy(alpha = .5f),
                    t = seconds,
                    settle = settle.value,
                    verdict = resolved,
                    gauge = shownGauge,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(unit.code, color = NdColors.TextMuted, fontSize = 7.5.sp, lineHeight = 9.sp, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp, maxLines = 1)
                Text(unit.label, color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (verdict == null) {
                    Text(
                        if (scanning) "检测中" else "排队",
                        color = NdColors.Cyan,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer { alpha = if (scanning) .45f + .55f * pingPong(now(), 700) else .4f },
                    )
                } else {
                    Text(shownDetail, color = accent, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        verdict?.let { result ->
            Text(
                statusTag(result),
                color = accent,
                fontSize = 7.5.sp,
                lineHeight = 9.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .graphicsLayer {
                        alpha = settle.value
                        val pop = 1f + .35f * (1f - settle.value)
                        scaleX = pop
                        scaleY = pop
                    },
            )
        }
    }
}

/**
 * Per-unit glyph. While testing ([verdict] null) it loops on [t] seconds; on resolve it
 * eases from the frozen test pose to its resting pose by [settle].
 */
private fun DrawScope.drawUnitGlyph(
    kind: BootUnitKind,
    color: Color,
    t: Float,
    settle: Float,
    verdict: BootUnitStatus?,
    gauge: Float,
) {
    val s = size.minDimension
    val c = center
    val sw = 1.6.dp.toPx()
    val dim = color.copy(alpha = .26f)
    val resolved = verdict != null
    val ok = verdict == BootUnitStatus.OK
    val fail = verdict == BootUnitStatus.FAIL
    when (kind) {
        BootUnitKind.WLAN -> {
            val origin = Offset(c.x, s * .80f)
            drawCircle(color, s * .06f, origin)
            val lit = when {
                !resolved -> (t * 3.2f).toInt() % 4
                fail -> 0
                else -> ceil(gauge * 3f).toInt().coerceIn(1, 3)
            }
            for (k in 0..2) {
                val r = s * (.22f + .17f * k)
                drawArc(
                    if (k < lit) color else dim, -135f, 90f, false,
                    topLeft = Offset(origin.x - r, origin.y - r), size = Size(r * 2f, r * 2f),
                    style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
        }
        BootUnitKind.MAIN -> {
            val half = s * .24f
            val body = Rect(c.x - half, c.y - half, c.x + half, c.y + half)
            val corner = CornerRadius(2.dp.toPx())
            if (resolved) drawRoundRect(color.copy(alpha = .22f * settle), body.topLeft, body.size, corner)
            drawRoundRect(color, body.topLeft, body.size, corner, style = Stroke(sw))
            val pinLength = s * .12f
            val chase = (t * 10f).toInt() % 12
            for (j in 0 until 12) {
                val off = -half * .55f + half * .55f * (j % 3)
                val pinColor = if (!resolved && j != chase) dim else color
                val (from, to) = when (j / 3) {
                    0 -> Offset(c.x + off, body.top) to Offset(c.x + off, body.top - pinLength)
                    1 -> Offset(body.right, c.y + off) to Offset(body.right + pinLength, c.y + off)
                    2 -> Offset(c.x - off, body.bottom) to Offset(c.x - off, body.bottom + pinLength)
                    else -> Offset(body.left, c.y - off) to Offset(body.left - pinLength, c.y - off)
                }
                drawLine(pinColor, from, to, sw, StrokeCap.Round)
            }
            if (!resolved) {
                val y = body.top + body.height * ((t * 1.3f) % 1f)
                drawLine(color.copy(alpha = .85f), Offset(body.left + sw, y), Offset(body.right - sw, y), sw)
            } else {
                val core = half * .7f
                drawRect(color.copy(alpha = .4f + .6f * settle), Offset(c.x - core / 2f, c.y - core / 2f), Size(core, core))
            }
        }
        BootUnitKind.AUTH -> {
            val bw = s * .50f
            val bh = s * .36f
            val bodyTop = c.y - s * .02f
            val body = Rect(c.x - bw / 2f, bodyTop, c.x + bw / 2f, bodyTop + bh)
            val testLift = (.5f + .5f * sin(t * 7f)) * s * .10f
            val lift = if (!resolved) testLift else lerpF(testLift, if (ok) 0f else s * .12f, settle)
            val sr = s * .16f
            val arcCy = bodyTop - s * .12f - lift
            val legEnd = bodyTop + s * .02f - lift
            val shackle = Stroke(sw * 1.2f, cap = StrokeCap.Round)
            drawArc(color, 180f, 180f, false, Offset(c.x - sr, arcCy - sr), Size(sr * 2f, sr * 2f), style = shackle)
            drawLine(color, Offset(c.x - sr, arcCy), Offset(c.x - sr, legEnd), sw * 1.2f, StrokeCap.Round)
            drawLine(color, Offset(c.x + sr, arcCy), Offset(c.x + sr, legEnd), sw * 1.2f, StrokeCap.Round)
            val corner = CornerRadius(2.5.dp.toPx())
            drawRoundRect(color.copy(alpha = if (ok) .2f + .3f * settle else .12f), body.topLeft, body.size, corner)
            drawRoundRect(color, body.topLeft, body.size, corner, style = Stroke(sw))
            drawCircle(color, s * .045f, Offset(c.x, body.top + bh * .45f))
        }
        BootUnitKind.DRIVE -> {
            val barW = s * .11f
            val gap = s * .07f
            val total = barW * 4f + gap * 3f
            val base = s * .84f
            val maxH = s * .62f
            for (i in 0..3) {
                val testH = .2f + .8f * abs(sin(t * 4.6f + i * .9f))
                val h = if (!resolved) testH else lerpF(testH, if (ok) .58f else .14f, settle)
                val x = c.x - total / 2f + i * (barW + gap)
                drawRect(dim, Offset(x, base - maxH), Size(barW, maxH))
                drawRect(color, Offset(x, base - maxH * h), Size(barW, maxH * h))
            }
            drawLine(color, Offset(c.x - total / 2f - s * .04f, base + sw), Offset(c.x + total / 2f + s * .04f, base + sw), sw)
        }
        BootUnitKind.POWER -> {
            val bw = s * .66f
            val bh = s * .38f
            val left = c.x - bw / 2f - s * .03f
            val top = c.y - bh / 2f
            drawRoundRect(color, Offset(left, top), Size(bw, bh), CornerRadius(2.dp.toPx()), style = Stroke(sw))
            drawRoundRect(color, Offset(left + bw + sw * .5f, c.y - bh * .18f), Size(s * .06f, bh * .36f), CornerRadius(1.dp.toPx()))
            val cycling = (t * 4.5f).toInt() % 5
            val cells = when {
                !resolved || settle < .25f -> cycling
                fail -> 1
                else -> ceil(gauge * 4f).toInt().coerceIn(1, 4)
            }
            val pad = s * .05f
            val cellGap = s * .03f
            val cellW = (bw - pad * 2f - cellGap * 3f) / 4f
            for (k in 0..3) {
                drawRect(if (k < cells) color else dim, Offset(left + pad + k * (cellW + cellGap), top + pad), Size(cellW, bh - pad * 2f))
            }
        }
        BootUnitKind.ENV -> {
            val stemW = s * .16f
            val stemTop = s * .12f
            val bulb = Offset(s * .40f, s * .74f)
            val bulbR = s * .13f
            val stemBottom = bulb.y - bulbR * .6f
            drawRoundRect(color, Offset(bulb.x - stemW / 2f, stemTop), Size(stemW, stemBottom - stemTop), CornerRadius(stemW / 2f), style = Stroke(sw))
            drawCircle(color, bulbR, bulb, style = Stroke(sw))
            val testLevel = .25f + .7f * (.5f + .5f * sin(t * 3.4f))
            val level = if (!resolved) testLevel else lerpF(testLevel, gauge.coerceIn(.1f, .95f), settle)
            val inner = stemW * .45f
            val fillTop = stemBottom - (stemBottom - stemTop - inner) * level
            drawRoundRect(color, Offset(bulb.x - inner / 2f, fillTop), Size(inner, bulb.y - fillTop), CornerRadius(inner / 2f))
            drawCircle(color, bulbR * .62f, bulb)
            val drop = Offset(s * .75f, s * .58f)
            val dr = s * .09f
            val dropColor = if (resolved && !ok) dim else color
            drawCircle(dropColor, dr, drop)
            drawPath(
                Path().apply {
                    moveTo(drop.x - dr * .92f, drop.y - dr * .35f)
                    lineTo(drop.x, drop.y - dr * 2.1f)
                    lineTo(drop.x + dr * .92f, drop.y - dr * .35f)
                    close()
                },
                dropColor,
            )
        }
        BootUnitKind.NODE -> {
            val r = s * .38f
            drawCircle(dim, r, c, style = Stroke(sw))
            for (k in 0 until 8) {
                val angle = Math.toRadians(k * 45.0 - 90.0)
                val inner = r * (if (k % 2 == 0) .72f else .82f)
                val cs = cos(angle).toFloat()
                val sn = sin(angle).toFloat()
                drawLine(if (k == 0) color else dim, Offset(c.x + inner * cs, c.y + inner * sn), Offset(c.x + r * cs, c.y + r * sn), sw * .8f)
            }
            val testAngle = (t * 520f) % 360f
            val angle = if (!resolved) testAngle else lerpAngle(testAngle, gauge * 360f, settle)
            rotate(angle, c) {
                drawPath(
                    Path().apply {
                        moveTo(c.x, c.y - r * .78f)
                        lineTo(c.x - r * .17f, c.y)
                        lineTo(c.x + r * .17f, c.y)
                        close()
                    },
                    color,
                )
                drawPath(
                    Path().apply {
                        moveTo(c.x, c.y + r * .62f)
                        lineTo(c.x - r * .17f, c.y)
                        lineTo(c.x + r * .17f, c.y)
                        close()
                    },
                    dim,
                )
            }
            drawCircle(color, s * .04f, c)
        }
        BootUnitKind.GNSS -> {
            val planet = s * .12f
            drawCircle(color.copy(alpha = .3f), planet, c)
            drawCircle(color, planet, c, style = Stroke(sw))
            if (ok) drawCircle(color.copy(alpha = .55f * settle), s * .2f, c, style = Stroke(sw * .8f))
            rotate(-22f, c) {
                val ow = s * .84f
                val oh = s * .34f
                drawOval(dim, Offset(c.x - ow / 2f, c.y - oh / 2f), Size(ow, oh), style = Stroke(sw * .8f))
                val a = t * 3.4f
                val sat = Offset(c.x + ow / 2f * cos(a), c.y + oh / 2f * sin(a))
                drawCircle(color, s * .07f, sat)
            }
        }
        BootUnitKind.LIDAR -> {
            val r = s * .40f
            drawCircle(dim, r, c, style = Stroke(sw * .8f))
            drawCircle(dim, r * .55f, c, style = Stroke(sw * .7f))
            val sweep = (t * 400f) % 360f
            val fade = if (resolved) 1f - settle else 1f
            if (fade > 0f) {
                drawArc(color.copy(alpha = .22f * fade), sweep - 50f, 50f, true, Offset(c.x - r, c.y - r), Size(r * 2f, r * 2f))
                val rad = Math.toRadians(sweep.toDouble())
                drawLine(color.copy(alpha = fade), c, Offset(c.x + r * cos(rad).toFloat(), c.y + r * sin(rad).toFloat()), sw, StrokeCap.Round)
            }
            if (resolved) {
                val pointAlpha = settle * (if (ok) 1f else .4f)
                for ((deg, dist) in LIDAR_ECHOES) {
                    val rad = Math.toRadians(deg)
                    drawCircle(color.copy(alpha = pointAlpha), s * .035f, Offset(c.x + r * dist * cos(rad).toFloat(), c.y + r * dist * sin(rad).toFloat()))
                }
            }
            drawCircle(color, s * .04f, c)
        }
    }
}

private val LIDAR_ECHOES = listOf(20.0 to .8f, 65.0 to .6f, 140.0 to .9f, 200.0 to .5f, 250.0 to .75f, 310.0 to .85f)

private fun lerpF(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction

/** Shortest-way interpolation between two compass angles in degrees. */
private fun lerpAngle(from: Float, to: Float, fraction: Float): Float {
    val delta = ((to - from) % 360f + 540f) % 360f - 180f
    return from + delta * fraction
}

private fun smoothStep(x: Float) = x * x * (3f - 2f * x)

/** 0 → 1 → 0 over [periodMillis], eased at the ends. */
private fun pingPong(nowMillis: Long, periodMillis: Int): Float {
    val phase = (nowMillis % periodMillis) / periodMillis.toFloat()
    return smoothStep(1f - abs(2f * phase - 1f))
}

private fun DrawScope.drawHexOutline(center: Offset, radius: Float, color: Color) {
    var previous: Offset? = null
    for (corner in 0..6) {
        val angle = Math.toRadians((60.0 * corner) - 30.0)
        val point = Offset(center.x + (radius * cos(angle)).toFloat(), center.y + (radius * sin(angle)).toFloat())
        previous?.let { drawLine(color, it, point, 1f, cap = StrokeCap.Round) }
        previous = point
    }
}
