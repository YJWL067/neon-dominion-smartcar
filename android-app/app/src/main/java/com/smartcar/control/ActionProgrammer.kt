package com.smartcar.control

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

private val ProgrammerSpace = Color(0xFF050914)
private val ProgrammerPanel = Color(0xFF0B1322)
private val ProgrammerCyan = Color(0xFF00E5FF)
private val ProgrammerPink = Color(0xFFFF2B91)
private val ProgrammerGreen = Color(0xFF00E676)
private val ProgrammerYellow = Color(0xFFFFEA00)
private val ProgrammerRed = Color(0xFFFF1744)

private enum class ActionBlockType(val title: String, val category: String) {
    FORWARD("前进", "运动"),
    REVERSE("后退", "运动"),
    TURN_LEFT("原地左转", "运动"),
    TURN_RIGHT("原地右转", "运动"),
    RAMP_FORWARD("渐进启动", "运动"),
    STOP("停车", "运动"),
    WAIT("等待", "流程"),
    LOOP_BEGIN("循环开始", "流程"),
    LOOP_END("循环结束", "流程"),
    WAIT_FRONT_CLEAR("等待前方清空", "LD14"),
    STOP_IF_FRONT_NEAR("前方过近停车", "LD14"),
    WAIT_BOARD_LINK("等待副板在线", "设备"),
    WAIT_GPS("等待GPS定位", "设备"),
    LOW_VOLTAGE_STOP("低电压停车", "设备"),
    HORN("鸣笛一次", "输出"),
    TRACK_START("开始轨迹记录", "输出"),
    TRACK_STOP("停止轨迹记录", "输出")
}

private data class ActionBlock(
    val id: Long,
    val type: ActionBlockType,
    val valueA: Float,
    val valueB: Float
)

private enum class ProgramRunState { IDLE, RUNNING, PAUSED, COMPLETE, FAILED }

private class ProgramAbort(message: String) : Exception(message)

private fun defaultActionBlock(type: ActionBlockType): ActionBlock {
    val now = System.nanoTime()
    return when (type) {
        ActionBlockType.FORWARD, ActionBlockType.REVERSE -> ActionBlock(now, type, 40f, 1000f)
        ActionBlockType.TURN_LEFT, ActionBlockType.TURN_RIGHT -> ActionBlock(now, type, 75f, 600f)
        ActionBlockType.RAMP_FORWARD -> ActionBlock(now, type, 40f, 1500f)
        ActionBlockType.WAIT -> ActionBlock(now, type, 500f, 0f)
        ActionBlockType.LOOP_BEGIN -> ActionBlock(now, type, 2f, 0f)
        ActionBlockType.WAIT_FRONT_CLEAR -> ActionBlock(now, type, 70f, 8000f)
        ActionBlockType.STOP_IF_FRONT_NEAR -> ActionBlock(now, type, 50f, 0f)
        ActionBlockType.WAIT_BOARD_LINK, ActionBlockType.WAIT_GPS -> ActionBlock(now, type, 8000f, 0f)
        ActionBlockType.LOW_VOLTAGE_STOP -> ActionBlock(now, type, 10.5f, 0f)
        else -> ActionBlock(now, type, 0f, 0f)
    }
}

private fun actionBlockSummary(block: ActionBlock): String = when (block.type) {
    ActionBlockType.FORWARD, ActionBlockType.REVERSE -> "动力 ${block.valueA.roundToInt()}% · ${block.valueB.roundToInt()} ms"
    ActionBlockType.TURN_LEFT, ActionBlockType.TURN_RIGHT -> "转向 ${block.valueA.roundToInt()}% · ${block.valueB.roundToInt()} ms"
    ActionBlockType.RAMP_FORWARD -> "目标 ${block.valueA.roundToInt()}% · 渐变 ${block.valueB.roundToInt()} ms"
    ActionBlockType.WAIT -> "${block.valueA.roundToInt()} ms"
    ActionBlockType.LOOP_BEGIN -> "重复 ${block.valueA.roundToInt()} 次"
    ActionBlockType.LOOP_END -> "返回循环起点"
    ActionBlockType.WAIT_FRONT_CLEAR -> "安全距离 ${block.valueA.roundToInt()} cm · 超时 ${block.valueB.roundToInt()} ms"
    ActionBlockType.STOP_IF_FRONT_NEAR -> "阈值 ${block.valueA.roundToInt()} cm"
    ActionBlockType.WAIT_BOARD_LINK, ActionBlockType.WAIT_GPS -> "超时 ${block.valueA.roundToInt()} ms"
    ActionBlockType.LOW_VOLTAGE_STOP -> "阈值 %.1f V".format(block.valueA)
    ActionBlockType.STOP -> "输出立即归零"
    ActionBlockType.HORN -> "单次300 ms脉冲"
    ActionBlockType.TRACK_START -> "开始保存车辆轨迹"
    ActionBlockType.TRACK_STOP -> "暂停并保存车辆轨迹"
}

private fun actionBlockHint(type: ActionBlockType): String = when (type) {
    ActionBlockType.FORWARD -> "按设定动力直行，结束后自动停车"
    ActionBlockType.REVERSE -> "反向行驶，结束后自动停车"
    ActionBlockType.TURN_LEFT, ActionBlockType.TURN_RIGHT -> "左右轮反向输出完成原地转向"
    ActionBlockType.RAMP_FORWARD -> "分段提升动力，降低起步冲击"
    ActionBlockType.STOP -> "立即将速度、转向和蜂鸣器归零"
    ActionBlockType.WAIT -> "保持停车并等待指定时间"
    ActionBlockType.LOOP_BEGIN -> "与循环结束配对，可嵌套三层"
    ActionBlockType.LOOP_END -> "返回最近的循环开始模块"
    ActionBlockType.WAIT_FRONT_CLEAR -> "持续读取 LD14，距离安全后继续"
    ActionBlockType.STOP_IF_FRONT_NEAR -> "前方距离触发阈值时终止任务"
    ActionBlockType.WAIT_BOARD_LINK -> "副板恢复在线后继续执行"
    ActionBlockType.WAIT_GPS -> "获得有效车辆 GPS 定位后继续"
    ActionBlockType.LOW_VOLTAGE_STOP -> "电池电压过低时安全终止任务"
    ActionBlockType.HORN -> "输出一次 300 ms 蜂鸣脉冲"
    ActionBlockType.TRACK_START -> "开始记录车辆定位轨迹"
    ActionBlockType.TRACK_STOP -> "停止记录并保留当前轨迹"
}

private fun actionBlockBaseDurationMs(block: ActionBlock): Long = when (block.type) {
    ActionBlockType.FORWARD, ActionBlockType.REVERSE,
    ActionBlockType.TURN_LEFT, ActionBlockType.TURN_RIGHT,
    ActionBlockType.RAMP_FORWARD -> block.valueB.toLong()
    ActionBlockType.WAIT -> block.valueA.toLong()
    ActionBlockType.HORN -> 350L
    else -> 0L
}

private fun formatProgramDuration(blocks: List<ActionBlock>): String {
    val totalMs = blocks.sumOf(::actionBlockBaseDurationMs)
    if (totalMs <= 0L) return "即时/条件"
    return if (totalMs < 60_000L) "%.1f 秒".format(totalMs / 1000f)
    else "%d分%02d秒".format(totalMs / 60_000L, totalMs / 1000L % 60L)
}

private fun validateActionProgram(blocks: List<ActionBlock>): String? {
    if (blocks.isEmpty()) return "请至少添加一个动作模块"
    if (blocks.size > 64) return "模块数量不能超过64个"
    val stack = ArrayDeque<Int>()
    blocks.forEachIndexed { index, block ->
        when (block.type) {
            ActionBlockType.LOOP_BEGIN -> {
                if (stack.size >= 3) return "循环最多嵌套3层"
                stack.addLast(index)
            }
            ActionBlockType.LOOP_END -> if (stack.isEmpty()) return "第${index + 1}步缺少循环开始" else stack.removeLast()
            else -> Unit
        }
    }
    if (stack.isNotEmpty()) return "第${stack.last() + 1}步缺少循环结束"
    return null
}

private fun persistActionProgram(context: Context, blocks: List<ActionBlock>) {
    val array = JSONArray()
    blocks.forEach { block ->
        array.put(JSONObject().apply {
            put("type", block.type.name)
            put("a", block.valueA.toDouble())
            put("b", block.valueB.toDouble())
        })
    }
    context.applicationContext.getSharedPreferences("action_programmer_v1", Context.MODE_PRIVATE).edit {
        putString("blocks", array.toString())
    }
}

private fun restoreActionProgram(context: Context): List<ActionBlock> = runCatching {
    val encoded = context.applicationContext.getSharedPreferences("action_programmer_v1", Context.MODE_PRIVATE)
        .getString("blocks", "[]") ?: "[]"
    val array = JSONArray(encoded)
    buildList {
        for (index in 0 until array.length().coerceAtMost(64)) {
            val item = array.getJSONObject(index)
            val type = runCatching { ActionBlockType.valueOf(item.getString("type")) }.getOrNull() ?: continue
            add(ActionBlock(System.nanoTime() + index, type, item.optDouble("a", 0.0).toFloat(), item.optDouble("b", 0.0).toFloat()))
        }
    }
}.getOrDefault(emptyList())

private suspend fun waitProgramDuration(
    durationMs: Long,
    vm: TelemetryViewModel,
    paused: () -> Boolean,
    allowMissingNode: Boolean = false
) {
    var remaining = durationMs.coerceAtLeast(0L)
    while (remaining > 0L) {
        if (vm.emergencyStopActive) throw ProgramAbort("急停已锁定，任务终止")
        if (vm.otaActive) throw ProgramAbort("OTA进行中，任务终止")
        if (!vm.connected) throw ProgramAbort("车辆连接断开，任务终止")
        if (!allowMissingNode && !vm.nodeOnline) {
            // Pure drive steps can still be executed by the main board; sensor
            // modules perform their own node checks before entering this wait.
        }
        if (paused()) {
            vm.stop()
            delay(50L)
            continue
        }
        val slice = minOf(remaining, 50L)
        delay(slice)
        remaining -= slice
    }
}

private suspend fun executeActionProgram(
    vm: TelemetryViewModel,
    blocks: List<ActionBlock>,
    paused: () -> Boolean,
    onStep: (Int, String) -> Unit,
    singleIndex: Int? = null
) {
    if (vm.emergencyStopActive) throw ProgramAbort("请先解除急停")
    if (vm.otaActive) throw ProgramAbort("OTA升级期间禁止执行动作")
    if (!vm.connected) throw ProgramAbort("小车尚未连接")
    val endForBegin = mutableMapOf<Int, Int>()
    val beginForEnd = mutableMapOf<Int, Int>()
    val validationStack = ArrayDeque<Int>()
    blocks.forEachIndexed { index, block ->
        if (block.type == ActionBlockType.LOOP_BEGIN) validationStack.addLast(index)
        if (block.type == ActionBlockType.LOOP_END) {
            val begin = validationStack.removeLast()
            endForBegin[begin] = index
            beginForEnd[index] = begin
        }
    }
    data class LoopFrame(val begin: Int, var remaining: Int)
    val runtimeLoops = ArrayDeque<LoopFrame>()
    var pc = singleIndex ?: 0
    val finalPc = singleIndex?.plus(1) ?: blocks.size
    while (pc < finalPc) {
        while (paused()) {
            vm.stop()
            delay(50L)
        }
        val block = blocks[pc]
        onStep(pc, "执行 ${block.type.title}")
        when (block.type) {
            ActionBlockType.FORWARD -> {
                vm.setDrive(-block.valueA.roundToInt(), 0)
                waitProgramDuration(block.valueB.toLong(), vm, paused)
                vm.stop()
            }
            ActionBlockType.REVERSE -> {
                vm.setDrive(block.valueA.roundToInt(), 0)
                waitProgramDuration(block.valueB.toLong(), vm, paused)
                vm.stop()
            }
            ActionBlockType.TURN_LEFT -> {
                vm.setDrive(0, -block.valueA.roundToInt())
                waitProgramDuration(block.valueB.toLong(), vm, paused)
                vm.stop()
            }
            ActionBlockType.TURN_RIGHT -> {
                vm.setDrive(0, block.valueA.roundToInt())
                waitProgramDuration(block.valueB.toLong(), vm, paused)
                vm.stop()
            }
            ActionBlockType.RAMP_FORWARD -> {
                val steps = 12
                repeat(steps) { step ->
                    vm.setDrive(-(block.valueA * (step + 1) / steps).roundToInt(), 0)
                    waitProgramDuration((block.valueB / steps).toLong(), vm, paused)
                }
                vm.stop()
            }
            ActionBlockType.STOP -> vm.stop()
            ActionBlockType.WAIT -> {
                vm.stop()
                waitProgramDuration(block.valueA.toLong(), vm, paused)
            }
            ActionBlockType.LOOP_BEGIN -> {
                if (singleIndex != null) throw ProgramAbort("单步模式不能执行循环边界")
                runtimeLoops.addLast(LoopFrame(pc, block.valueA.roundToInt().coerceIn(2, 20)))
            }
            ActionBlockType.LOOP_END -> {
                if (singleIndex != null) throw ProgramAbort("单步模式不能执行循环边界")
                val begin = beginForEnd[pc] ?: throw ProgramAbort("循环结构无效")
                val frame = runtimeLoops.lastOrNull()?.takeIf { it.begin == begin }
                    ?: throw ProgramAbort("循环运行栈异常")
                if (frame.remaining > 1) {
                    frame.remaining--
                    pc = begin + 1
                    continue
                }
                runtimeLoops.removeLast()
            }
            ActionBlockType.WAIT_FRONT_CLEAR -> {
                vm.stop()
                val deadline = SystemClock.elapsedRealtime() + block.valueB.toLong()
                while (true) {
                    if (!vm.radarConnected) throw ProgramAbort("LD14离线，无法判断前方距离")
                    val front = vm.nearestFrontObstacleM
                    if (front != null && front > block.valueA / 100f) break
                    if (SystemClock.elapsedRealtime() >= deadline) throw ProgramAbort("等待前方清空超时")
                    waitProgramDuration(100L, vm, paused)
                }
            }
            ActionBlockType.STOP_IF_FRONT_NEAR -> {
                if (!vm.radarConnected) throw ProgramAbort("LD14离线，安全检查终止任务")
                if (vm.nearestFrontObstacleM?.let { it <= block.valueA / 100f } != false) {
                    vm.stop()
                    throw ProgramAbort("前方障碍触发停车")
                }
            }
            ActionBlockType.WAIT_BOARD_LINK -> {
                vm.stop()
                val deadline = SystemClock.elapsedRealtime() + block.valueA.toLong()
                while (!vm.nodeOnline) {
                    if (SystemClock.elapsedRealtime() >= deadline) throw ProgramAbort("等待副板在线超时")
                    waitProgramDuration(100L, vm, paused, allowMissingNode = true)
                }
            }
            ActionBlockType.WAIT_GPS -> {
                vm.stop()
                val deadline = SystemClock.elapsedRealtime() + block.valueA.toLong()
                while (!vm.vehicleGpsNavigationReady) {
                    if (SystemClock.elapsedRealtime() >= deadline) throw ProgramAbort("等待有效GPS定位超时")
                    waitProgramDuration(100L, vm, paused)
                }
            }
            ActionBlockType.LOW_VOLTAGE_STOP -> {
                if (vm.battery > 0f && vm.battery <= block.valueA) {
                    vm.stop()
                    throw ProgramAbort("电压 %.2fV 低于阈值".format(vm.battery))
                }
            }
            ActionBlockType.HORN -> {
                vm.soundHorn()
                waitProgramDuration(350L, vm, paused)
            }
            ActionBlockType.TRACK_START -> if (!vm.trackRecording) vm.toggleTrackRecording()
            ActionBlockType.TRACK_STOP -> if (vm.trackRecording) vm.toggleTrackRecording()
        }
        pc++
    }
}

@Composable
fun ActionProgrammerDialog(vm: TelemetryViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var blocks by remember { mutableStateOf(restoreActionProgram(context)) }
    var selectedIndex by remember { mutableIntStateOf(if (blocks.isEmpty()) -1 else 0) }
    var runState by remember { mutableStateOf(ProgramRunState.IDLE) }
    var paused by remember { mutableStateOf(false) }
    var activeIndex by remember { mutableIntStateOf(-1) }
    var status by remember { mutableStateOf("编辑模块后执行；所有动作均受急停与避障限制") }
    var runJob by remember { mutableStateOf<Job?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var categoryFilter by remember { mutableStateOf("全部") }
    val validationError = remember(blocks) { validateActionProgram(blocks) }

    fun stopProgram(message: String) {
        runJob?.cancel()
        runJob = null
        paused = false
        activeIndex = -1
        runState = ProgramRunState.IDLE
        vm.stop()
        status = message
    }

    fun launchProgram(singleIndex: Int? = null) {
        if (runJob?.isActive == true) return
        val error = if (singleIndex == null) validationError else if (singleIndex !in blocks.indices) "请选择需要单步执行的模块" else null
        if (error != null) {
            status = error
            runState = ProgramRunState.FAILED
            return
        }
        paused = false
        runState = ProgramRunState.RUNNING
        status = if (singleIndex == null) "任务开始执行" else "开始单步执行"
        val snapshot = blocks.toList()
        runJob = scope.launch {
            try {
                executeActionProgram(vm, snapshot, { paused }, { index, text ->
                    activeIndex = index
                    status = text
                }, singleIndex)
                vm.stop()
                runState = ProgramRunState.COMPLETE
                status = if (singleIndex == null) "任务执行完成 · 控制输出已归零" else "单步执行完成"
            } catch (cancelled: CancellationException) {
                vm.stop()
                throw cancelled
            } catch (error: ProgramAbort) {
                vm.stop()
                runState = ProgramRunState.FAILED
                status = error.message ?: "任务已安全终止"
            } finally {
                activeIndex = -1
                runJob = null
            }
        }
    }

    LaunchedEffect(blocks) { persistActionProgram(context, blocks) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) stopProgram("APP进入后台，任务已停止")
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopProgram("动作编程器已关闭")
        }
    }

    Dialog(
        onDismissRequest = {
            stopProgram("动作编程器已关闭")
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val compact = maxWidth < 860.dp || maxHeight < 390.dp
        Column(
            Modifier.fillMaxWidth(if (compact) .985f else .96f).fillMaxHeight(if (compact) .97f else .94f)
                .background(Brush.verticalGradient(listOf(Color(0xFF10182A), ProgrammerSpace)), RoundedCornerShape(16.dp))
                .border(1.dp, ProgrammerCyan.copy(alpha = .72f), RoundedCornerShape(16.dp))
                .padding(if (compact) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
        ) {
            Row(Modifier.fillMaxWidth().height(if (compact) 36.dp else 42.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ACTION PROGRAMMER // 动作编程器", color = ProgrammerCyan, fontSize = if (compact) 14.sp else 17.sp, lineHeight = if (compact) 16.sp else 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("模块化任务编排 · 本机持久化 · 最多 64 步", color = Color.Gray, fontSize = if (compact) 7.sp else 8.sp, lineHeight = 9.sp, maxLines = 1)
                }
                ProgrammerStateBadge(
                    when (runState) {
                        ProgramRunState.RUNNING -> "运行中"
                        ProgramRunState.PAUSED -> "已暂停"
                        ProgramRunState.COMPLETE -> "已完成"
                        ProgramRunState.FAILED -> "已终止"
                        else -> "就绪"
                    },
                    when (runState) {
                        ProgramRunState.RUNNING -> ProgrammerGreen
                        ProgramRunState.PAUSED -> ProgrammerYellow
                        ProgramRunState.COMPLETE -> ProgrammerGreen
                        ProgramRunState.FAILED -> ProgrammerRed
                        else -> ProgrammerCyan
                    },
                    compact
                )
                Spacer(Modifier.width(if (compact) 6.dp else 12.dp))
                ProgrammerButton("关闭 ×", ProgrammerPink, Modifier.width(if (compact) 60.dp else 72.dp), compact = compact) {
                    stopProgram("动作编程器已关闭")
                    onDismiss()
                }
            }
            val progress = if (blocks.isEmpty() || activeIndex < 0) 0f else (activeIndex + 1f) / blocks.size
            Row(Modifier.fillMaxWidth().height(if (compact) 12.dp else 15.dp), verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.weight(1f).height(3.dp),
                    color = if (runState == ProgramRunState.FAILED) ProgrammerRed else ProgrammerCyan,
                    trackColor = Color(0xFF1A2334)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (activeIndex >= 0) "STEP ${activeIndex + 1}/${blocks.size}" else "${blocks.size} STEPS · ${formatProgramDuration(blocks)}", color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)) {
                ProgrammerSection("模块库", "筛选并加入", ProgrammerCyan, Modifier.weight(.27f).fillMaxHeight(), compact) {
                    val categories = listOf("全部", "运动", "流程", "LD14", "设备", "输出")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        categories.forEach { category ->
                            ProgrammerFilterChip(category, categoryFilter == category, compact) { categoryFilter = category }
                        }
                    }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
                        ActionBlockType.entries.filter { categoryFilter == "全部" || it.category == categoryFilter }.forEach { type ->
                            ModuleLibraryButton(type, compact, enabled = runJob?.isActive != true) {
                                if (blocks.size >= 64) {
                                    status = "模块数量已达到 64 个上限"
                                } else {
                                    blocks = blocks + defaultActionBlock(type)
                                    selectedIndex = blocks.lastIndex
                                    status = "已添加：${type.title}"
                                }
                            }
                        }
                    }
                }
                ProgrammerSection("任务流程", "${blocks.size} / 64 步", ProgrammerPink, Modifier.weight(.43f).fillMaxHeight(), compact) {
                    if (blocks.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("＋", color = ProgrammerPink.copy(alpha = .55f), fontSize = 28.sp, lineHeight = 28.sp)
                                Text("从左侧添加动作模块", color = Color.LightGray, fontSize = if (compact) 9.sp else 11.sp)
                                Text("选中模块后可在右侧调整参数", color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp)
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
                            blocks.forEachIndexed { index, block ->
                                ProgramFlowBlock(
                                    index = index,
                                    block = block,
                                    selected = selectedIndex == index,
                                    active = activeIndex == index,
                                    enabled = runJob?.isActive != true,
                                    compact = compact,
                                    canMoveUp = index > 0,
                                    canMoveDown = index < blocks.lastIndex,
                                    onSelect = { selectedIndex = index },
                                    onUp = {
                                        if (index > 0) {
                                            blocks = blocks.toMutableList().apply { add(index - 1, removeAt(index)) }
                                            selectedIndex = index - 1
                                        }
                                    },
                                    onDown = {
                                        if (index < blocks.lastIndex) {
                                            blocks = blocks.toMutableList().apply { add(index + 1, removeAt(index)) }
                                            selectedIndex = index + 1
                                        }
                                    },
                                    onDelete = {
                                        blocks = blocks.toMutableList().apply { removeAt(index) }
                                        selectedIndex = selectedIndex.coerceAtMost(blocks.lastIndex)
                                    }
                                )
                            }
                        }
                    }
                }
                ProgrammerSection("参数与监控", "实时校验", ProgrammerGreen, Modifier.weight(.30f).fillMaxHeight(), compact) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)) {
                        val selected = blocks.getOrNull(selectedIndex)
                        if (selected == null) {
                            Text("请选择任务流程中的模块", color = Color.Gray, fontSize = if (compact) 8.sp else 10.sp)
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("${(selectedIndex + 1).toString().padStart(2, '0')}  ${selected.type.title}", color = ProgrammerPink, fontSize = if (compact) 10.sp else 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                ProgrammerCategoryBadge(selected.type.category, compact)
                            }
                            Text(actionBlockHint(selected.type), color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, lineHeight = if (compact) 8.sp else 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            ActionBlockEditor(selected) { updated ->
                                blocks = blocks.toMutableList().apply { this[selectedIndex] = updated }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                ProgrammerButton("复制", ProgrammerCyan, Modifier.weight(1f), enabled = runJob?.isActive != true && blocks.size < 64, compact = true) {
                                    val insertAt = selectedIndex + 1
                                    blocks = blocks.toMutableList().apply { add(insertAt, selected.copy(id = System.nanoTime())) }
                                    selectedIndex = insertAt
                                    status = "已复制：${selected.type.title}"
                                }
                                ProgrammerButton("删除", ProgrammerRed, Modifier.weight(1f), enabled = runJob?.isActive != true, compact = true) {
                                    blocks = blocks.toMutableList().apply { removeAt(selectedIndex) }
                                    selectedIndex = selectedIndex.coerceAtMost(blocks.lastIndex)
                                    status = "已删除模块"
                                }
                            }
                        }
                        Text("执行前状态", color = ProgrammerCyan, fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Bold)
                        RuntimeLine("车辆链路", if (vm.connected) "在线" else "离线", if (vm.connected) ProgrammerGreen else ProgrammerRed, compact)
                        RuntimeLine("急停", if (vm.emergencyStopActive) "锁定" else "解除", if (vm.emergencyStopActive) ProgrammerRed else ProgrammerGreen, compact)
                        RuntimeLine("LD14 / 前距", if (vm.radarConnected) vm.nearestFrontObstacleM?.let { "%.2f m".format(it) } ?: "在线 / --" else "离线", if (vm.radarConnected) ProgrammerGreen else ProgrammerYellow, compact)
                        RuntimeLine("GPS", if (vm.vehicleGpsNavigationReady) "可用" else "不可用", if (vm.vehicleGpsNavigationReady) ProgrammerGreen else ProgrammerYellow, compact)
                        RuntimeLine("电池电压", if (vm.battery > 0f) "%.2f V".format(vm.battery) else "--", ProgrammerPink, compact)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(if (compact) 36.dp else 40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp)) {
                Column(Modifier.weight(1f).background(Color(0xB5080D18), RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(status, color = if (runState == ProgramRunState.FAILED) ProgrammerRed else Color.LightGray, fontSize = if (compact) 7.sp else 9.sp, lineHeight = if (compact) 8.sp else 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(validationError ?: "✓ 结构校验通过 · 完成后自动停车", color = if (validationError == null) ProgrammerGreen else ProgrammerYellow, fontSize = if (compact) 6.sp else 7.sp, lineHeight = if (compact) 7.sp else 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ProgrammerButton("单步", ProgrammerCyan, Modifier.width(if (compact) 54.dp else 64.dp), enabled = runJob?.isActive != true, compact = compact) { launchProgram(selectedIndex) }
                ProgrammerButton(if (paused) "继续" else "暂停", ProgrammerYellow, Modifier.width(if (compact) 54.dp else 64.dp), enabled = runJob?.isActive == true, compact = compact) {
                    paused = !paused
                    runState = if (paused) ProgramRunState.PAUSED else ProgramRunState.RUNNING
                    if (paused) vm.stop()
                    status = if (paused) "任务已暂停 · 控制输出已归零" else "任务继续执行"
                }
                ProgrammerButton("运行", ProgrammerGreen, Modifier.width(if (compact) 54.dp else 64.dp), enabled = runJob?.isActive != true && validationError == null, compact = compact) { launchProgram() }
                ProgrammerButton("停止", ProgrammerRed, Modifier.width(if (compact) 54.dp else 64.dp), enabled = runJob?.isActive == true, compact = compact) { stopProgram("用户停止任务") }
                ProgrammerButton("清空", ProgrammerPink, Modifier.width(if (compact) 54.dp else 64.dp), enabled = runJob?.isActive != true && blocks.isNotEmpty(), compact = compact) { confirmClear = true }
            }
        }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = ProgrammerPanel,
            title = { Text("清空动作程序？", color = ProgrammerPink) },
            text = { Text("当前模块流程将从本机持久化配置中删除。", color = Color.LightGray) },
            confirmButton = {
                TextButton(onClick = {
                    blocks = emptyList()
                    selectedIndex = -1
                    status = "动作程序已清空"
                    confirmClear = false
                }) { Text("确认清空", color = ProgrammerRed) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消", color = ProgrammerCyan) } }
        )
    }
}

@Composable
private fun ProgrammerStateBadge(label: String, accent: Color, compact: Boolean) {
    Row(
        Modifier.height(if (compact) 22.dp else 25.dp)
            .background(accent.copy(alpha = .12f), RoundedCornerShape(20.dp))
            .border(1.dp, accent.copy(alpha = .58f), RoundedCornerShape(20.dp))
            .padding(horizontal = if (compact) 7.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.size(if (compact) 5.dp else 6.dp).background(accent, RoundedCornerShape(50)))
        Text(label, color = accent, fontSize = if (compact) 7.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ProgrammerFilterChip(label: String, selected: Boolean, compact: Boolean, onClick: () -> Unit) {
    val accent = if (selected) ProgrammerCyan else Color.Gray
    Box(
        Modifier.height(if (compact) 19.dp else 22.dp)
            .background(accent.copy(alpha = if (selected) .18f else .06f), RoundedCornerShape(5.dp))
            .border(1.dp, accent.copy(alpha = if (selected) .72f else .25f), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 6.dp else 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = accent, fontSize = if (compact) 6.sp else 7.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
private fun ProgrammerCategoryBadge(category: String, compact: Boolean) {
    val accent = when (category) {
        "运动" -> ProgrammerPink
        "LD14" -> ProgrammerYellow
        "设备" -> ProgrammerGreen
        else -> ProgrammerCyan
    }
    Box(
        Modifier.background(accent.copy(alpha = .13f), RoundedCornerShape(4.dp))
            .border(1.dp, accent.copy(alpha = .42f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(category, color = accent, fontSize = if (compact) 6.sp else 6.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ModuleLibraryButton(type: ActionBlockType, compact: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val accent = when (type.category) {
        "运动" -> ProgrammerPink
        "LD14" -> ProgrammerYellow
        "设备" -> ProgrammerGreen
        else -> ProgrammerCyan
    }
    Row(
        Modifier.fillMaxWidth().height(if (compact) 28.dp else 32.dp)
            .background(if (enabled) accent.copy(alpha = .08f) else Color(0xFF111722), RoundedCornerShape(6.dp))
            .border(1.dp, accent.copy(alpha = if (enabled) .32f else .12f), RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(if (compact) 4.dp else 5.dp).background(if (enabled) accent else Color.Gray, RoundedCornerShape(50)))
        Spacer(Modifier.width(5.dp))
        Text(type.title, color = if (enabled) Color.White else Color.Gray, fontSize = if (compact) 7.sp else 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("＋", color = if (enabled) accent else Color.Gray, fontSize = if (compact) 10.sp else 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ProgrammerSection(title: String, subtitle: String, accent: Color, modifier: Modifier, compact: Boolean, content: @Composable () -> Unit) {
    Column(
        modifier.background(Color(0xB5080D18), RoundedCornerShape(11.dp))
            .border(1.dp, accent.copy(alpha = .38f), RoundedCornerShape(11.dp)).padding(if (compact) 5.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(if (compact) 16.dp else 19.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).fillMaxHeight(.72f).background(accent, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(5.dp))
            Text(title, color = accent, fontSize = if (compact) 9.sp else 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        content()
    }
}

@Composable
private fun ProgrammerButton(label: String, accent: Color, modifier: Modifier, enabled: Boolean = true, compact: Boolean = false, onClick: () -> Unit) {
    val effectiveColor = if (enabled) accent else Color.Gray
    Box(
        modifier.height(if (compact) 25.dp else 30.dp)
            .background(if (enabled) accent.copy(alpha = .16f) else Color(0xFF151B27), RoundedCornerShape(7.dp))
            .border(1.dp, effectiveColor.copy(alpha = if (enabled) .62f else .20f), RoundedCornerShape(7.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = effectiveColor, fontSize = if (compact) 7.sp else 8.sp, lineHeight = if (compact) 8.sp else 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ProgramFlowBlock(
    index: Int,
    block: ActionBlock,
    selected: Boolean,
    active: Boolean,
    enabled: Boolean,
    compact: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = when {
        active -> ProgrammerGreen
        block.type.category == "LD14" -> ProgrammerYellow
        block.type.category == "运动" -> ProgrammerPink
        else -> ProgrammerCyan
    }
    Row(
        Modifier.fillMaxWidth().height(if (compact) 42.dp else 48.dp)
            .background(accent.copy(alpha = if (selected || active) .16f else .06f), RoundedCornerShape(7.dp))
            .border(1.dp, accent.copy(alpha = if (selected || active) .85f else .26f), RoundedCornerShape(7.dp))
            .clickable(enabled = enabled, onClick = onSelect)
            .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text((index + 1).toString().padStart(2, '0'), color = accent, fontSize = if (compact) 7.sp else 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(if (compact) 20.dp else 24.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(block.type.title, color = Color.White, fontSize = if (compact) 7.sp else 9.sp, lineHeight = if (compact) 9.sp else 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (active) Text("执行中", color = ProgrammerGreen, fontSize = if (compact) 6.sp else 6.sp, fontWeight = FontWeight.Bold)
            }
            Text(actionBlockSummary(block), color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, lineHeight = if (compact) 7.sp else 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (enabled) {
            CompactFlowAction("↑", ProgrammerCyan, compact, canMoveUp, onUp)
            CompactFlowAction("↓", ProgrammerCyan, compact, canMoveDown, onDown)
            CompactFlowAction("×", ProgrammerRed, compact, true, onDelete)
        }
    }
}

@Composable
private fun CompactFlowAction(label: String, accent: Color, compact: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(if (compact) 20.dp else 24.dp)
            .background(accent.copy(alpha = if (enabled) .10f else .03f), RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = accent.copy(alpha = if (enabled) 1f else .22f), fontSize = if (compact) 9.sp else 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ActionBlockEditor(block: ActionBlock, onUpdate: (ActionBlock) -> Unit) {
    when (block.type) {
        ActionBlockType.FORWARD, ActionBlockType.REVERSE, ActionBlockType.TURN_LEFT, ActionBlockType.TURN_RIGHT, ActionBlockType.RAMP_FORWARD -> {
            ParameterSlider("输出动力", block.valueA, 10f..100f, "%", 8) { onUpdate(block.copy(valueA = it)) }
            ParameterSlider("持续时间", block.valueB, 100f..5000f, "ms", 48) { onUpdate(block.copy(valueB = it)) }
        }
        ActionBlockType.WAIT -> ParameterSlider("等待时间", block.valueA, 100f..10000f, "ms", 98) { onUpdate(block.copy(valueA = it)) }
        ActionBlockType.LOOP_BEGIN -> ParameterSlider("重复次数", block.valueA, 2f..20f, "次", 17) { onUpdate(block.copy(valueA = it)) }
        ActionBlockType.WAIT_FRONT_CLEAR -> {
            ParameterSlider("安全距离", block.valueA, 20f..300f, "cm", 27) { onUpdate(block.copy(valueA = it)) }
            ParameterSlider("最长等待", block.valueB, 1000f..20000f, "ms", 18) { onUpdate(block.copy(valueB = it)) }
        }
        ActionBlockType.STOP_IF_FRONT_NEAR -> ParameterSlider("停车距离", block.valueA, 20f..300f, "cm", 27) { onUpdate(block.copy(valueA = it)) }
        ActionBlockType.WAIT_BOARD_LINK, ActionBlockType.WAIT_GPS -> ParameterSlider("超时时间", block.valueA, 1000f..20000f, "ms", 18) { onUpdate(block.copy(valueA = it)) }
        ActionBlockType.LOW_VOLTAGE_STOP -> ParameterSlider("电压阈值", block.valueA, 6f..25f, "V", 37) { onUpdate(block.copy(valueA = it)) }
        else -> Text("此模块无需配置参数。", color = Color.Gray, fontSize = 9.sp)
    }
}

@Composable
private fun ParameterSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, steps: Int, onValueChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.LightGray, fontSize = 8.sp)
            Text(if (unit == "V") "%.1f %s".format(value, unit) else "${value.roundToInt()} $unit", color = ProgrammerCyan, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier.fillMaxWidth().height(30.dp),
            colors = SliderDefaults.colors(thumbColor = ProgrammerPink, activeTrackColor = ProgrammerCyan, inactiveTrackColor = Color(0xFF273247))
        )
    }
}

@Composable
private fun RuntimeLine(label: String, value: String, accent: Color, compact: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(if (compact) 21.dp else 25.dp).background(Color(0xFF101827), RoundedCornerShape(5.dp)).padding(horizontal = if (compact) 5.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(if (compact) 4.dp else 5.dp).background(accent, RoundedCornerShape(50)))
        Spacer(Modifier.width(5.dp))
        Text(label, color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = accent, fontSize = if (compact) 7.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
    }
}
