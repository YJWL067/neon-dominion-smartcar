@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package com.smartcar.control

import android.Manifest
import android.app.Activity
import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Build
import android.os.SystemClock
import android.os.Environment
import android.graphics.Paint as AndroidPaint
import android.content.Context
import android.content.ContextWrapper
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.provider.Settings
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.Surface as AndroidSurface
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.MaterialTheme
import com.smartcar.control.ui.components.EStopButton
import com.smartcar.control.ui.theme.NdColors
import com.smartcar.control.ui.theme.NdTheme
import com.smartcar.control.ui.anim.rememberAmbientPhase
import com.smartcar.control.ui.boot.BootUnit
import com.smartcar.control.ui.boot.BootUnitKind
import com.smartcar.control.ui.boot.BootUnitStatus
import com.smartcar.control.ui.boot.BootSequence
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animate
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import okhttp3.OkHttpClient
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink
import com.obs.services.ObsClient
import com.obs.services.model.HttpMethodEnum
import com.obs.services.model.TemporarySignatureRequest
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.MapTileProviderBasic
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import org.tensorflow.lite.Interpreter
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.BufferedWriter
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt
import kotlin.math.sin
import kotlin.math.roundToInt

private val Space = NdColors.Bg
private val Panel = NdColors.Card
private val Cyan = NdColors.Cyan
private val Green = NdColors.Ok
private val Red = NdColors.Bad
private val Yellow = NdColors.Warn
private val Pink = NdColors.Magenta
private val APP_PROCESS_STARTED_AT_MS = SystemClock.elapsedRealtime()
// Straight-line roll allowed to obtain a GPS course before a mission pauses.
private const val HEADING_CALIBRATION_TIMEOUT_MS = 8_000L
// LD14 scans at ~6 Hz; a full second without one means the stream stalled.
private const val RADAR_STALE_TIMEOUT_MS = 1_000L

// Credential fields: without an explicit keyboard type Chinese IMEs compose the
// letters as pinyin, and the uncommitted composition is dropped when the
// keyboard closes, leaving the field empty (save stays disabled) or mangled.
private val SecretKeyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
private val AsciiKeyboardOptions = KeyboardOptions(
    keyboardType = KeyboardType.Ascii,
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false
)

private data class CachedFirmware(
    val target: String,
    val version: String,
    val bytes: ByteArray,
    val publishAfterFlash: Boolean
)

private class ProgressRequestBody(
    private val bytes: ByteArray,
    private val mediaType: okhttp3.MediaType,
    private val onProgress: (written: Long, total: Long) -> Unit
) : RequestBody() {
    override fun contentType() = mediaType
    override fun contentLength() = bytes.size.toLong()

    override fun writeTo(sink: BufferedSink) {
        var offset = 0
        val chunkSize = 16 * 1024
        while (offset < bytes.size) {
            val count = minOf(chunkSize, bytes.size - offset)
            sink.write(bytes, offset, count)
            offset += count
            onProgress(offset.toLong(), bytes.size.toLong())
        }
    }
}

data class RadarPointSample(
    val angleDeg: Float,
    val distanceMm: Float,
    val confidence: Int
)

/** One LD14 frame plus the integrated IMU yaw when it arrived. */
private class RadarFrameSample(val points: List<RadarPointSample>, val egoYawDeg: Float)

private const val RADAR_MODEL_ANCHORS = 1344
private const val BUNDLED_RADAR_MODEL = "radar_yolov8_moving_obstacle_synthetic_v2.tflite"
private const val LEGACY_BUNDLED_RADAR_MODEL = "radar_yolov8_moving_obstacle_synthetic_v1.tflite"

/** "右前 2.4 m": coarse direction plus distance, for status lines. */
internal fun describeRadarTarget(target: RadarTarget): String {
    val bearing = target.bearingDeg
    val direction = when {
        bearing < 22.5f || bearing >= 337.5f -> "正前"
        bearing < 67.5f -> "右前"
        bearing < 112.5f -> "右侧"
        bearing < 157.5f -> "右后"
        bearing < 202.5f -> "正后"
        bearing < 247.5f -> "左后"
        bearing < 292.5f -> "左侧"
        else -> "左前"
    }
    return String.format(Locale.US, "%s %.1f m", direction, target.distanceM)
}

data class NavigationPoint(
    val latitude: Double,
    val longitude: Double,
    val altitudeM: Float,
    val timestampMs: Long,
    val coordinateSystem: String = "WGS84"
)

data class VehicleWaypoint(
    val name: String,
    val point: NavigationPoint
)

data class JsonLinkFrame(
    val sequence: Long,
    val timestamp: String,
    val direction: String,
    val source: String,
    val payload: String
)

data class TelemetryLogSample(
    val timestampMs: Long,
    val batteryV: Float,
    val temperatureC: Float,
    val humidityPercent: Float,
    val leftPwm: Int,
    val rightPwm: Int,
    val latitude: Double,
    val longitude: Double,
    val headingDeg: Float,
    val mainFreeHeap: Int,
    val nodeFreeHeap: Int,
    val nodeLinkAgeMs: Long,
    val radarPoints: Int
)

data class PerformanceHistorySample(
    val timestampMs: Long,
    val mainHeapPercent: Float,
    val nodeHeapPercent: Float,
    val mainHeapValid: Boolean,
    val nodeHeapValid: Boolean,
    val linkAgeMs: Long,
    val rxKbps: Float,
    val txKbps: Float,
    val crcErrorDelta: Long,
    val crcErrorTotal: Long
)

data class DiagnosticLogEntry(
    val sequence: Long,
    val timestamp: String,
    val severity: String,
    val source: String,
    val message: String
)

private enum class NavigationSection { WAYPOINTS, TRACK }

enum class OtaPhase(val label: String) {
    READY("就绪"), PREFLIGHT("预检"), DOWNLOAD("下载"), VERIFY("校验"),
    CONNECT("连接"), TRANSFER("写入"), REBOOT("重启"), CONFIRM("确认"),
    COMPLETE("完成"), FAILED("失败")
}

class TelemetryViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    var connected by mutableStateOf(false); private set
    var status by mutableStateOf("未连接"); private set
    var vx by mutableIntStateOf(0); private set
    var vy by mutableIntStateOf(0); private set
    var speedLimit by mutableIntStateOf(60); private set
    var controlStyle by mutableIntStateOf(0); private set
    var mode by mutableIntStateOf(0); private set
    var buzzer by mutableStateOf(false); private set
    var emergencyStopActive by mutableStateOf(false); private set
    private val commandSessionId = (System.currentTimeMillis() and 0x7fffffffL).toInt()
    private var commandSequence = 0L
    private var requestedEmergencyStop: Boolean? = null
    var controlAuthSupported by mutableStateOf(false); private set
    var controlAuthRequired by mutableStateOf(false); private set
    var controlAuthConfigured by mutableStateOf(false); private set
    // CAR-NODE-OTA hotspot password: entered at runtime and kept encrypted by
    // AndroidKeyStore. It used to be compiled into BuildConfig, i.e. readable
    // by anyone holding the APK.
    var nodeOtaPasswordConfigured by mutableStateOf(false); private set
    private var controlAuthNonce = ""
    private var controlSharedKey: CharArray? = null
    private var lastControlFrameAtMs = 0L
    private var deferredControlSendPending = false
    var battery by mutableFloatStateOf(0f); private set
    // Main board's own low-battery verdict (system.battery_critical, 1 Hz), so
    // the OTA gate follows the firmware's pack thresholds instead of a guess.
    var batteryCritical by mutableStateOf(false); private set
    var temperature by mutableFloatStateOf(0f); private set
    var humidity by mutableFloatStateOf(0f); private set
    var dhtValid by mutableStateOf(false); private set
    var dhtErrors by mutableIntStateOf(0); private set
    var dhtConsecutiveErrors by mutableIntStateOf(0); private set
    var dhtAgeMs by mutableLongStateOf(0L); private set
    var dhtFreshness by mutableStateOf(FreshnessState.EXPIRED); private set
    var leftMotor by mutableIntStateOf(0); private set
    var rightMotor by mutableIntStateOf(0); private set
    var mainEchoSpeed by mutableIntStateOf(0); private set
    var mainEchoSteering by mutableIntStateOf(0); private set
    var mainControlProtocolVersion by mutableIntStateOf(0); private set
    var mainCommandValid by mutableStateOf(false); private set
    var mainCommandSequence by mutableLongStateOf(0L); private set
    var mainCommandAgeMs by mutableLongStateOf(0L); private set
    var mainCommandsAccepted by mutableLongStateOf(0L); private set
    var mainCommandsRejected by mutableLongStateOf(0L); private set
    var motorDriverReady by mutableStateOf(false); private set
    var motorPwmFrequencyHz by mutableIntStateOf(0); private set
    var mainLinkFailsafeEnabled by mutableStateOf(false); private set
    var latitude by mutableDoubleStateOf(0.0); private set
    var longitude by mutableDoubleStateOf(0.0); private set
    var gpsValid by mutableStateOf(false); private set
    var gpsCourseValid by mutableStateOf(false); private set
    var gpsDataFresh by mutableStateOf(false); private set
    var gpsAltitudeValid by mutableStateOf(false); private set
    var gpsAntennaOk by mutableStateOf(false); private set
    var gpsDataAgeMs by mutableLongStateOf(0L); private set
    var gpsQualityScore by mutableIntStateOf(0); private set
    var gpsQualityLabel by mutableStateOf("无信号"); private set
    var gpsRejectedJumps by mutableIntStateOf(0); private set
    var gpsErrors by mutableIntStateOf(0); private set
    var gpsLinkCrcErrors by mutableIntStateOf(0); private set
    var nodeOnline by mutableStateOf(false); private set
    var satellites by mutableIntStateOf(0); private set
    var gpsSpeed by mutableFloatStateOf(0f); private set
    var altitude by mutableFloatStateOf(0f); private set
    var roll by mutableFloatStateOf(0f); private set
    var pitch by mutableFloatStateOf(0f); private set
    var heading by mutableFloatStateOf(0f); private set
    var imuYaw by mutableFloatStateOf(0f); private set
    var yawRate by mutableFloatStateOf(0f); private set
    var headingSource by mutableStateOf("MPU6050"); private set
    // True only for a north-referenced heading: a fresh GPS course, or MPU6050
    // yaw that the node has anchored to a GPS course (protocol v10 flag).
    // Boot-relative IMU yaw is shown but never used to steer a mission.
    var headingReferenced by mutableStateOf(false); private set
    var firmware by mutableStateOf("--"); private set
    var nodeFirmware by mutableStateOf("--"); private set
    var nodeOtaApActive by mutableStateOf(false); private set
    // MPU6050 calibration (node 1.8.0+). Supported flips true once telemetry
    // carries imu.cal; older node firmware never sends it.
    var imuCalibration by mutableStateOf(ImuCalibrationStatus()); private set
    var imuCalibrationSupported by mutableStateOf(false); private set
    var imuCalibrationMessage by mutableStateOf(""); private set
    var otaStatus by mutableStateOf("OTA 就绪"); private set
    var otaPreflightStatus by mutableStateOf("等待升级前检查"); private set
    var otaPhase by mutableStateOf(OtaPhase.READY); private set
    var otaProgress by mutableFloatStateOf(0f); private set
    var otaTransferredBytes by mutableLongStateOf(0L); private set
    var otaTotalBytes by mutableLongStateOf(0L); private set
    var otaTransferSpeedKbps by mutableFloatStateOf(0f); private set
    var otaEtaSeconds by mutableLongStateOf(0L); private set
    var otaActive by mutableStateOf(false); private set
    var otaActiveTarget by mutableStateOf(""); private set
    var otaLastResult by mutableStateOf("尚无升级记录"); private set
    var otaNetworkTarget by mutableStateOf("main"); private set
    var nodeWifiStatus by mutableStateOf("副板 OTA 通道未连接"); private set
    var nodeWifiConnectRequest by mutableIntStateOf(0); private set
    var nodeWifiDisconnectRequest by mutableIntStateOf(0); private set
    var obsManifestUrl by mutableStateOf(ObsConfig.MANIFEST_SERVICE_URL); private set
    var obsCredentialConfigured by mutableStateOf(false); private set
    var obsDownloadTarget by mutableStateOf("main"); private set
    var obsTestStatus by mutableStateOf("OBS 未测试"); private set
    var obsTestRunning by mutableStateOf(false); private set
    var obsUploadRunning by mutableStateOf(false); private set
    var obsUploadStatus by mutableStateOf("OBS 发布需手动确认"); private set
    var cachedFirmwareTarget by mutableStateOf(""); private set
    var cachedFirmwareVersion by mutableStateOf(""); private set
    private var cachedFirmware: CachedFirmware? = null
    private val cachedFirmwares = mutableMapOf<String, CachedFirmware>()
    var mainCachedVersion by mutableStateOf(""); private set
    var nodeCachedVersion by mutableStateOf(""); private set
    private var pendingObsPublication: CachedFirmware? = null
    private var obsUploadInFlight = false
    private var nodeOtaNetwork: Network? = null
    private var pendingOtaTarget = ""
    private var pendingOtaVersion = ""
    private var otaTransferStartedAtMs = 0L
    var mainUptimeMs by mutableLongStateOf(0L); private set
    var mainHeapSize by mutableIntStateOf(0); private set
    var mainFreeHeap by mutableIntStateOf(0); private set
    var mainMinFreeHeap by mutableIntStateOf(0); private set
    var wifiClients by mutableIntStateOf(0); private set
    // Main board esp_reset_reason() as reported in system.reset_reason (1 Hz).
    var mainResetReason by mutableIntStateOf(-1); private set
    private var lastReportedMainUptimeMs = -1L
    var nodeUptimeMs by mutableLongStateOf(0L); private set
    var nodeHeapSize by mutableIntStateOf(0); private set
    var nodeFreeHeap by mutableIntStateOf(0); private set
    var nodeMinFreeHeap by mutableIntStateOf(0); private set
    var nodeLinkAgeMs by mutableLongStateOf(0L); private set
    var nodeFrames by mutableLongStateOf(0L); private set
    var nodeCrcErrors by mutableLongStateOf(0L); private set
    var nodeSequence by mutableLongStateOf(0L); private set
    var nodeProtocolVersion by mutableIntStateOf(0); private set
    var radarConnected by mutableStateOf(false); private set
    var radarPointCount by mutableIntStateOf(0); private set
    var radarFrameId by mutableLongStateOf(0L); private set
    var radarFrameAgeMs by mutableLongStateOf(0L); private set
    var radarFrequencyHz by mutableFloatStateOf(0f); private set
    var radarSpeedDps by mutableFloatStateOf(0f); private set
    var radarPacketErrors by mutableIntStateOf(0); private set
    var obstacleAvoidanceEnabled by mutableStateOf(false); private set
    var obstacleStopDistanceM by mutableFloatStateOf(0.45f); private set
    var obstacleWarningDistanceM by mutableFloatStateOf(0.80f); private set
    var rearObstacleProtectionEnabled by mutableStateOf(true); private set
    var sideObstacleProtectionEnabled by mutableStateOf(true); private set
    var obstacleActionMode by mutableIntStateOf(1); private set
    var rwrMotionThresholdPercent by mutableIntStateOf(30); private set
    var nearestFrontObstacleM by mutableStateOf<Float?>(null); private set
    var nearestRearObstacleM by mutableStateOf<Float?>(null); private set
    var nearestLeftObstacleM by mutableStateOf<Float?>(null); private set
    var nearestRightObstacleM by mutableStateOf<Float?>(null); private set
    var obstacleAvoidanceStatus by mutableStateOf("避障保护未启用"); private set
    var radarCaptureEnabled by mutableStateOf(false); private set
    var radarCaptureFrames by mutableLongStateOf(0L); private set
    var radarCapturePoints by mutableLongStateOf(0L); private set
    var radarCaptureBytes by mutableLongStateOf(0L); private set
    var radarCaptureStatus by mutableStateOf("等待开始采集"); private set
    var radarCaptureFile by mutableStateOf(""); private set
    var radarModelStatus by mutableStateOf("尚未部署"); private set
    var radarModelInstalled by mutableStateOf(false); private set
    var radarModelFileName by mutableStateOf(""); private set
    var radarModelFilePath by mutableStateOf(""); private set
    var radarModelBytes by mutableLongStateOf(0L); private set
    var radarModelSha256 by mutableStateOf(""); private set
    var radarModelRevision by mutableIntStateOf(0); private set
    var radarModelVersion by mutableStateOf("v1.0.0"); private set
    var radarInferenceEnabled by mutableStateOf(false); private set
    var radarAutoWarning by mutableStateOf(false); private set
    var radarInferenceLatencyMs by mutableLongStateOf(0L); private set
    var radarMovingObstacleConfidence by mutableFloatStateOf(0f); private set
    var radarInferenceCount by mutableLongStateOf(0L); private set
    var radarInferenceErrorCount by mutableIntStateOf(0); private set
    var radarInferenceAverageLatencyMs by mutableFloatStateOf(0f); private set
    var radarLastInferenceAtMs by mutableLongStateOf(0L); private set
    var radarLastDetection by mutableStateOf("等待推理"); private set
    // Moving obstacles from the latest inference, decoded and de-duplicated (car frame).
    var radarTargets by mutableStateOf<List<RadarTarget>>(emptyList()); private set
    var radarInferenceProgress by mutableFloatStateOf(0f); private set
    var radarInferencePhase by mutableStateOf("推理未启动"); private set
    var radarConfidenceThresholdPercent by mutableIntStateOf(45); private set
    var radarRequiredHitFrames by mutableIntStateOf(2); private set
    var radarAlertCooldownMs by mutableLongStateOf(2500L); private set
    var radarShadowMode by mutableStateOf(true); private set
    var radarConsecutiveDetections by mutableIntStateOf(0); private set
    var previousRadarModelFilePath by mutableStateOf(""); private set
    var previousRadarModelFileName by mutableStateOf(""); private set
    var previousRadarModelVersion by mutableStateOf(""); private set
    var previousRadarModelBytes by mutableLongStateOf(0L); private set
    var previousRadarModelSha256 by mutableStateOf(""); private set
    val radarPoints = mutableStateListOf<RadarPointSample>()
    val waypoints = mutableStateListOf<VehicleWaypoint>()
    val trackPoints = mutableStateListOf<NavigationPoint>()
    var trackRecording by mutableStateOf(false); private set
    var trackDistanceM by mutableFloatStateOf(0f); private set
    var activeWaypointIndex by mutableIntStateOf(-1); private set
    var navigationStatus by mutableStateOf("等待有效车辆 GPS"); private set
    var waypointNavigationActive by mutableStateOf(false); private set
    var waypointDistanceM by mutableFloatStateOf(0f); private set
    var waypointBearingDeg by mutableFloatStateOf(0f); private set
    var navigationMissionMode by mutableStateOf(NavigationMissionMode.NONE); private set
    var navigationPaused by mutableStateOf(false); private set
    var navigationPauseReason by mutableStateOf(""); private set
    var navigationArrivalRadiusM by mutableFloatStateOf(2f); private set
    var navigationMaxSpeedPercent by mutableIntStateOf(45); private set
    var navigationMaxSteeringPercent by mutableIntStateOf(70); private set
    var navigationRadarPriorityEnabled by mutableStateOf(true); private set
    var navigationTrackIndex by mutableIntStateOf(-1); private set
    var trackPlaybackActive by mutableStateOf(false); private set
    var trackPlaybackIndex by mutableIntStateOf(-1); private set
    var navigationHomePoint by mutableStateOf<NavigationPoint?>(null); private set
    var navigationTaskId by mutableLongStateOf(0L); private set
    var phoneLocationValid by mutableStateOf(false); private set
    var phoneLatitude by mutableDoubleStateOf(0.0); private set
    var phoneLongitude by mutableDoubleStateOf(0.0); private set
    var phoneLocationAccuracyM by mutableFloatStateOf(0f); private set
    var phoneLocationStatus by mutableStateOf("手机定位未启动"); private set
    var phoneLocationSource by mutableStateOf("无"); private set
    var phoneCoordinateSystem by mutableStateOf("WGS84"); private set
    val vehicleGpsNavigationReady: Boolean
        get() = gpsValid && gpsDataFresh && gpsDataAgeMs <= 2500L && gpsQualityScore >= 55 && latitude != 0.0 && longitude != 0.0
    val batteryHistory = mutableStateListOf<Float>()
    val temperatureHistory = mutableStateListOf<Float>()
    val humidityHistory = mutableStateListOf<Float>()
    val motor1History = mutableStateListOf<Int>()
    val motor2History = mutableStateListOf<Int>()
    val motor3History = mutableStateListOf<Int>()
    val motor4History = mutableStateListOf<Int>()
    val jsonLinkFrames = mutableStateListOf<JsonLinkFrame>()
    val telemetryLogSamples = mutableStateListOf<TelemetryLogSample>()
    val performanceHistory = mutableStateListOf<PerformanceHistorySample>()
    val diagnosticLogs = mutableStateListOf<DiagnosticLogEntry>()
    var telemetryRecording by mutableStateOf(false); private set
    var telemetryRecordingStatus by mutableStateOf("遥测录制未启动"); private set
    var telemetryRecordingStartedAtMs by mutableLongStateOf(0L); private set
    var lastTelemetryExportName by mutableStateOf(""); private set
    var jsonRxRateKbps by mutableFloatStateOf(0f); private set
    var jsonTxRateKbps by mutableFloatStateOf(0f); private set
    var jsonRxBytes by mutableLongStateOf(0L); private set
    var jsonTxBytes by mutableLongStateOf(0L); private set
    var jsonLastFrameAgeMs by mutableLongStateOf(Long.MAX_VALUE); private set
    private var jsonLinkSequence = 0L
    private var lastJsonRxAtMs = 0L
    private var lastJsonTxAtMs = 0L
    private var lastJsonFrameAtMs = 0L
    private var lastTelemetryMonitorSampleAtMs = 0L
    private var lastPerformanceCrcErrorTotal: Long? = null
    private var diagnosticSequence = 0L
    private val activeDiagnosticStates = mutableMapOf<String, Boolean>()
    private val jsonTimestampFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    var joystickDeadZonePercent by mutableIntStateOf(8); private set
    var steeringGainPercent by mutableIntStateOf(100); private set
    var precisionDriveMode by mutableStateOf(false); private set
    var phoneTiltDeadZoneDegrees by mutableIntStateOf(5); private set
    var phoneTiltFullScaleDegrees by mutableIntStateOf(25); private set
    @Volatile private var socket: WebSocket? = null
    private data class PendingTelemetry(
        val generation: Int,
        val webSocket: WebSocket,
        val text: String
    )
    private val latestTelemetry = AtomicReference<PendingTelemetry?>(null)
    private val latestLidarTelemetry = AtomicReference<PendingTelemetry?>(null)
    private val supplementalTelemetry = ConcurrentLinkedQueue<PendingTelemetry>()
    private val telemetryDispatchPending = AtomicBoolean(false)
    private var connecting = false
    private var connectionRequested = false
    private var connectionGeneration = 0
    private var retryAttempt = 0
    private var lastConnectionError = ""
    private var lastRecordedDhtAtMs = 0L
    private var lastDhtFrameAtElapsedMs = 0L
    private var dhtSensorReportedValid = false
    private var lastMotorHistoryAtMs = 0L
    private var obsConfigLoaded = false
    private val radarCaptureExecutor = Executors.newSingleThreadExecutor()
    private val telemetryIoExecutor = Executors.newSingleThreadExecutor()
    private var radarCaptureWriter: BufferedWriter? = null
    private var lastTrackSampleAtMs = 0L
    private var navigationAutoPaused = false
    private var headingCalibrationStartedAtMs = 0L
    var telemetryParseErrors by mutableIntStateOf(0); private set
    private var lastParseErrorLogAtMs = 0L
    private var lastLidarFrameAtElapsedMs = 0L
    private var nativeLocationManager: LocationManager? = null
    private var nativeLocationListener: LocationListener? = null
    private var lastNativeGpsAtMs = 0L
    private var lastGpsFreshAtElapsedMs = 0L
    private var lastVehiclePositionUpdateMs = 0L
    private var radarInterpreter: Interpreter? = null
    private val radarInferenceBusy = AtomicBoolean(false)
    private val radarFrameHistory = ArrayDeque<RadarFrameSample>(3)
    // Yaw the car has turned (clockwise, degrees), integrated from the IMU yaw
    // rate. Only differences matter: older LD14 frames are rotated by how far
    // the car turned since they were captured. The rate is integrated rather
    // than differencing the yaw angle because GPS anchoring nudges that angle.
    private var radarEgoYawDeg = 0f
    private var lastRadarEgoYawAtMs = 0L
    private val radarInputBuffer by lazy { RadarRaster.newInputBuffer() }
    private val radarOutput = Array(1) { Array(5) { FloatArray(RADAR_MODEL_ANCHORS) } }
    private var lastRadarAutoWarningAtMs = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val telemetryDispatch = object : Runnable {
        override fun run() {
            // Sparse GPS/environment/link packets must never be hidden by the
            // next 30 Hz fast packet. Drain a small bounded priority queue,
            // then consume only the newest LiDAR and fast snapshots.
            repeat(8) {
                val supplemental = supplementalTelemetry.poll() ?: return@repeat
                if (supplemental.generation == connectionGeneration &&
                    supplemental.webSocket === socket) parse(supplemental.text)
            }
            val lidar = latestLidarTelemetry.getAndSet(null)
            if (lidar != null && lidar.generation == connectionGeneration &&
                lidar.webSocket === socket) {
                parse(lidar.text)
            }
            val fast = latestTelemetry.getAndSet(null)
            if (fast != null && fast.generation == connectionGeneration &&
                fast.webSocket === socket) {
                parse(fast.text)
            }
            telemetryDispatchPending.set(false)
            // A frame may have arrived while parse() was applying the previous
            // snapshot. Queue one more pass, still keeping only the newest data.
            if ((supplementalTelemetry.isNotEmpty() || latestLidarTelemetry.get() != null ||
                    latestTelemetry.get() != null) &&
                telemetryDispatchPending.compareAndSet(false, true)) {
                mainHandler.post(this)
            }
        }
    }
    private val deferredControlSend = Runnable {
        deferredControlSendPending = false
        transmitControlFrame()
    }
    private val hornStopRunnable = Runnable {
        if (buzzer) {
            buzzer = false
            send(urgent = true)
        }
    }
    /**
     * The firmware only sends LD14 data on new scans or link changes, so a stalled
     * WebSocket or node left radarConnected and the last distances "live". Expire
     * them locally; missions with radar priority then pause instead of trusting
     * stale clearances.
     */
    private fun expireStaleRadar() {
        if (!radarConnected) return
        if (SystemClock.elapsedRealtime() - lastLidarFrameAtElapsedMs <= RADAR_STALE_TIMEOUT_MS) return
        radarConnected = false
        nearestFrontObstacleM = null
        nearestRearObstacleM = null
        nearestLeftObstacleM = null
        nearestRightObstacleM = null
        updateObstacleAvoidanceStatus()
        appendDiagnosticLog("WARN", "LD14", "雷达数据超过 ${RADAR_STALE_TIMEOUT_MS} ms 未更新，已标记离线")
    }
    private val commandHeartbeat = object : Runnable {
        override fun run() {
            if (connected) {
                send()
                expireStaleRadar()
                mainHandler.postDelayed(this, 100L)
            }
        }
    }
    private val trackPlaybackLoop = object : Runnable {
        override fun run() {
            if (!trackPlaybackActive || trackPoints.isEmpty()) return
            if (trackPlaybackIndex >= trackPoints.lastIndex) {
                trackPlaybackActive = false
                navigationStatus = "轨迹回放完成 · ${trackPoints.size} 点"
                return
            }
            trackPlaybackIndex = (trackPlaybackIndex + 1).coerceAtMost(trackPoints.lastIndex)
            navigationStatus = "正在回放轨迹 · ${trackPlaybackIndex + 1}/${trackPoints.size}"
            mainHandler.postDelayed(this, 350L)
        }
    }
    private val waypointNavigationLoop = object : Runnable {
        override fun run() {
            if (!waypointNavigationActive) return
            if (navigationPaused && !navigationAutoPaused) return
            val target = currentNavigationTarget()
            when {
                target == null -> stopWaypointNavigation("导航任务目标不存在")
                target.coordinateSystem != "WGS84" -> stopWaypointNavigation("自动导航仅支持车辆GPS/WGS84目标")
                !connected -> stopWaypointNavigation("车辆连接断开，导航已停止")
                emergencyStopActive -> stopWaypointNavigation("急停已锁定，导航已停止")
                otaActive -> stopWaypointNavigation("OTA进行中，导航已停止")
                !vehicleGpsNavigationReady -> {
                    pauseNavigationAutomatically("GPS丢失 · 导航安全暂停")
                    mainHandler.postDelayed(this, 500L)
                }
                navigationRadarPriorityEnabled && (!obstacleAvoidanceEnabled || !radarConnected) -> {
                    pauseNavigationAutomatically("雷达避障链路未就绪 · 导航暂停")
                    mainHandler.postDelayed(this, 500L)
                }
                !headingReferenced -> {
                    // GPS course needs motion and boot-relative IMU yaw is not a
                    // compass heading, so steering now would aim at a random
                    // direction. Roll straight ahead slowly until a GPS course
                    // anchors the heading; obstacle braking still applies.
                    val now = SystemClock.elapsedRealtime()
                    if (headingCalibrationStartedAtMs == 0L) {
                        headingCalibrationStartedAtMs = now
                        appendDiagnosticLog("INFO", "导航", "航向未校准 · 直行获取 GPS 航向")
                    }
                    val calibrationSpeed = minOf(speedLimit, navigationMaxSpeedPercent)
                    val obstacleReason = obstacleBlockReason(-calibrationSpeed, 0)
                    when {
                        now - headingCalibrationStartedAtMs > HEADING_CALIBRATION_TIMEOUT_MS ->
                            pauseNavigationAutomatically("航向校准超时 · 请手动直行几米后继续")
                        obstacleReason != null -> pauseNavigationAutomatically("$obstacleReason · 航向校准暂停")
                        else -> {
                            navigationStatus = "航向校准中 · 直行获取 GPS 航向"
                            setDrive(-calibrationSpeed, 0)
                        }
                    }
                    mainHandler.postDelayed(this, 250L)
                }
                else -> {
                    headingCalibrationStartedAtMs = 0L
                    val guidance = planWaypointGuidance(
                        latitude, longitude, heading,
                        target.latitude, target.longitude,
                        minOf(speedLimit, navigationMaxSpeedPercent),
                        navigationArrivalRadiusM,
                        navigationMaxSteeringPercent
                    )
                    waypointDistanceM = guidance.distanceM
                    waypointBearingDeg = guidance.targetBearingDeg
                    if (guidance.arrived) {
                        advanceNavigationMission(guidance.distanceM)
                    } else {
                        val obstacleReason = obstacleBlockReason(guidance.speedCommand, guidance.steeringCommand)
                        if (obstacleReason != null && obstacleActionMode == 1) {
                            pauseNavigationAutomatically("$obstacleReason · 雷达优先暂停")
                        } else {
                            if (navigationAutoPaused) {
                                navigationAutoPaused = false
                                navigationPaused = false
                                navigationPauseReason = ""
                                appendDiagnosticLog("INFO", "导航", "安全条件恢复，任务自动继续")
                            }
                            navigationStatus = "${navigationMissionMode.label} · ${navigationTargetLabel()} · ${"%.1f".format(guidance.distanceM)} m · ${guidance.targetBearingDeg.roundToInt()}°"
                            setDrive(guidance.speedCommand, guidance.steeringCommand)
                        }
                        mainHandler.postDelayed(this, 250L)
                    }
                }
            }
        }
    }
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(2, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .pingInterval(5, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
    private val otaClient = client.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun restoreNavigationState() {
        val prefs = appContext.getSharedPreferences("navigation_state", Context.MODE_PRIVATE)
        waypoints.clear()
        trackPoints.clear()
        runCatching {
            val savedWaypoints = JSONArray(prefs.getString("waypoints", "[]"))
            for (index in 0 until savedWaypoints.length()) {
                val item = savedWaypoints.getJSONObject(index)
                waypoints += VehicleWaypoint(
                    item.optString("name", "WP-${index + 1}"),
                    NavigationPoint(item.getDouble("lat"), item.getDouble("lon"), item.optDouble("alt", 0.0).toFloat(), item.optLong("time", 0L), item.optString("coord", "WGS84"))
                )
            }
            val savedTrack = JSONArray(prefs.getString("track", "[]"))
            for (index in 0 until savedTrack.length()) {
                val item = savedTrack.getJSONObject(index)
                trackPoints += NavigationPoint(item.getDouble("lat"), item.getDouble("lon"), item.optDouble("alt", 0.0).toFloat(), item.optLong("time", 0L), item.optString("coord", "WGS84"))
            }
        }
        trackRecording = prefs.getBoolean("track_recording", false)
        activeWaypointIndex = prefs.getInt("active_waypoint", -1).takeIf { it in waypoints.indices } ?: -1
        navigationArrivalRadiusM = prefs.getFloat("arrival_radius_m", 2f).coerceIn(.5f, 8f)
        navigationMaxSpeedPercent = prefs.getInt("navigation_max_speed", 45).coerceIn(10, 100)
        navigationMaxSteeringPercent = prefs.getInt("navigation_max_steering", 70).coerceIn(20, 100)
        navigationRadarPriorityEnabled = prefs.getBoolean("navigation_radar_priority", true)
        // A return point is session-scoped. Reusing a stale location after the
        // vehicle has been transported would be unsafe.
        navigationHomePoint = null
        waypointNavigationActive = false
        navigationMissionMode = NavigationMissionMode.NONE
        navigationPaused = false
        trackPlaybackActive = false
        trackPlaybackIndex = -1
        recalculateTrackDistance()
        navigationStatus = when {
            trackPoints.isNotEmpty() -> "已恢复 ${trackPoints.size} 个轨迹点"
            waypoints.isNotEmpty() -> "已恢复 ${waypoints.size} 个航点"
            else -> "等待有效车辆 GPS"
        }
    }

    fun loadObstacleAvoidanceSettings() {
        controlSharedKey?.fill('\u0000')
        controlSharedKey = SecureSecretStore(appContext).get(SmartCarSecret.CONTROL_SHARED_KEY)
        controlAuthConfigured = controlSharedKey?.isNotEmpty() == true
        nodeOtaPasswordConfigured = SecureSecretStore(appContext).contains(SmartCarSecret.NODE_OTA_WIFI_PASSWORD)
        val drivePrefs = appContext.getSharedPreferences("drive_control_v1", Context.MODE_PRIVATE)
        speedLimit = drivePrefs.getInt("speed_limit_percent", 60).coerceIn(10, 100)
        controlStyle = drivePrefs.getInt("control_style", 0).coerceIn(0, 2)
        phoneTiltDeadZoneDegrees = drivePrefs.getInt("phone_tilt_dead_zone_degrees", 5).coerceIn(2, 12)
        phoneTiltFullScaleDegrees = drivePrefs.getInt("phone_tilt_full_scale_degrees", 25)
            .coerceIn(phoneTiltDeadZoneDegrees + 8, 40)
        val prefs = appContext.getSharedPreferences("obstacle_avoidance_v1", Context.MODE_PRIVATE)
        obstacleAvoidanceEnabled = prefs.getBoolean("enabled", false)
        obstacleStopDistanceM = prefs.getFloat("stop_distance_m", 0.45f).coerceIn(0.20f, 2.0f)
        obstacleWarningDistanceM = prefs.getFloat("warning_distance_m", 0.80f)
            .coerceIn(obstacleStopDistanceM + 0.10f, 3.0f)
        rearObstacleProtectionEnabled = prefs.getBoolean("rear_enabled", true)
        sideObstacleProtectionEnabled = prefs.getBoolean("side_enabled", true)
        obstacleActionMode = prefs.getInt("action_mode", 1).coerceIn(0, 1)
        rwrMotionThresholdPercent = prefs.getInt("rwr_threshold_percent", 30).coerceIn(10, 60)
        joystickDeadZonePercent = prefs.getInt("joystick_dead_zone_percent", 8).coerceIn(0, 25)
        steeringGainPercent = prefs.getInt("steering_gain_percent", 100).coerceIn(60, 140)
        precisionDriveMode = prefs.getBoolean("precision_drive_mode", false)
        updateObstacleAvoidanceStatus()
    }

    fun saveControlSharedKey(context: Context, value: String) {
        val key = value.trim().toCharArray()
        if (key.size < 16) {
            status = "控制认证密钥至少16个字符"
            key.fill('\u0000')
            return
        }
        val runtimeKey = key.copyOf()
        try {
            // SecureSecretStore deliberately zeroes the input array after encryption.
            SecureSecretStore(context.applicationContext).put(SmartCarSecret.CONTROL_SHARED_KEY, key)
            controlSharedKey?.fill('\u0000')
            controlSharedKey = runtimeKey
            controlAuthConfigured = true
            status = if (controlAuthSupported) "控制认证已配置" else "控制密钥已保存，等待车端支持"
        } catch (error: Exception) {
            runtimeKey.fill('\u0000')
            controlAuthConfigured = false
            status = "控制密钥保存失败：${error.message ?: error.javaClass.simpleName}"
        } finally {
            key.fill('\u0000')
        }
    }

    fun saveNodeOtaPassword(context: Context, value: String) {
        val password = value.trim().toCharArray()
        if (password.size !in 8..63) {
            password.fill('\u0000')
            otaStatus = "副板热点密码需为 8–63 个字符（WPA2）"
            return
        }
        try {
            SecureSecretStore(context.applicationContext).put(SmartCarSecret.NODE_OTA_WIFI_PASSWORD, password)
            nodeOtaPasswordConfigured = true
            otaStatus = "副板热点密码已加密保存"
        } catch (error: Exception) {
            otaStatus = "副板热点密码保存失败：${error.message ?: error.javaClass.simpleName}"
        } finally {
            password.fill('\u0000')
        }
    }

    fun clearNodeOtaPassword(context: Context) {
        SecureSecretStore(context.applicationContext).remove(SmartCarSecret.NODE_OTA_WIFI_PASSWORD)
        nodeOtaPasswordConfigured = false
        otaStatus = "副板热点密码已清除"
    }

    /** Decrypted only at the moment the Wi-Fi request needs it. */
    fun nodeOtaPassword(): String? =
        SecureSecretStore(appContext).get(SmartCarSecret.NODE_OTA_WIFI_PASSWORD)?.let { chars ->
            try { String(chars) } finally { chars.fill('\u0000') }
        }

    fun clearControlSharedKey(context: Context) {
        stop()
        SecureSecretStore(context.applicationContext).remove(SmartCarSecret.CONTROL_SHARED_KEY)
        controlSharedKey?.fill('\u0000')
        controlSharedKey = null
        controlAuthConfigured = false
        status = "控制认证密钥已清除"
    }

    fun setObstacleAvoidanceEnabled(context: Context, enabled: Boolean) {
        stop()
        obstacleAvoidanceEnabled = enabled
        updateObstacleAvoidanceStatus()
        persistObstacleAvoidanceSettings(context)
    }

    fun setObstacleStopDistance(context: Context, distanceM: Float) {
        stop()
        obstacleStopDistanceM = distanceM.coerceIn(0.20f, 2.0f)
        obstacleWarningDistanceM = obstacleWarningDistanceM
            .coerceAtLeast(obstacleStopDistanceM + 0.10f).coerceAtMost(3.0f)
        updateObstacleAvoidanceStatus()
        persistObstacleAvoidanceSettings(context)
    }

    fun setObstacleWarningDistance(context: Context, distanceM: Float) {
        obstacleWarningDistanceM = distanceM
            .coerceIn(obstacleStopDistanceM + 0.10f, 3.0f)
        updateObstacleAvoidanceStatus()
        persistObstacleAvoidanceSettings(context)
    }

    fun setRearObstacleProtectionEnabled(context: Context, enabled: Boolean) {
        stop()
        rearObstacleProtectionEnabled = enabled
        updateObstacleAvoidanceStatus()
        persistObstacleAvoidanceSettings(context)
    }

    fun setSideObstacleProtectionEnabled(context: Context, enabled: Boolean) {
        stop()
        sideObstacleProtectionEnabled = enabled
        updateObstacleAvoidanceStatus()
        persistObstacleAvoidanceSettings(context)
    }

    fun setObstacleActionMode(context: Context, mode: Int) {
        stop()
        obstacleActionMode = mode.coerceIn(0, 1)
        updateObstacleAvoidanceStatus()
        persistObstacleAvoidanceSettings(context)
    }

    fun setJoystickDeadZone(context: Context, percent: Int) {
        stop()
        joystickDeadZonePercent = percent.coerceIn(0, 25)
        persistObstacleAvoidanceSettings(context)
    }

    fun setSteeringGain(context: Context, percent: Int) {
        stop()
        steeringGainPercent = percent.coerceIn(60, 140)
        persistObstacleAvoidanceSettings(context)
    }

    fun setPrecisionDriveMode(context: Context, enabled: Boolean) {
        stop()
        precisionDriveMode = enabled
        persistObstacleAvoidanceSettings(context)
    }

    fun setPhoneTiltDeadZone(degrees: Int) {
        stop()
        phoneTiltDeadZoneDegrees = degrees.coerceIn(2, 12)
        phoneTiltFullScaleDegrees = phoneTiltFullScaleDegrees
            .coerceAtLeast(phoneTiltDeadZoneDegrees + 8)
        persistDriveControlSettings()
    }

    fun setPhoneTiltFullScale(degrees: Int) {
        stop()
        phoneTiltFullScaleDegrees = degrees.coerceIn(phoneTiltDeadZoneDegrees + 8, 40)
        persistDriveControlSettings()
    }

    fun setRwrMotionThreshold(context: Context, percent: Int) {
        rwrMotionThresholdPercent = percent.coerceIn(10, 60)
        persistObstacleAvoidanceSettings(context)
    }

    private fun persistObstacleAvoidanceSettings(context: Context) {
        context.applicationContext.getSharedPreferences("obstacle_avoidance_v1", Context.MODE_PRIVATE).edit {
            putBoolean("enabled", obstacleAvoidanceEnabled)
            putFloat("stop_distance_m", obstacleStopDistanceM)
            putFloat("warning_distance_m", obstacleWarningDistanceM)
            putBoolean("rear_enabled", rearObstacleProtectionEnabled)
            putBoolean("side_enabled", sideObstacleProtectionEnabled)
            putInt("action_mode", obstacleActionMode)
            putInt("rwr_threshold_percent", rwrMotionThresholdPercent)
            putInt("joystick_dead_zone_percent", joystickDeadZonePercent)
            putInt("steering_gain_percent", steeringGainPercent)
            putBoolean("precision_drive_mode", precisionDriveMode)
        }
    }

    fun startPhoneLocation(context: Context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            phoneLocationStatus = "需要位置权限"
            return
        }
        // Free, key-less and offline-capable: the Android system location
        // service (satellite GPS first, network location as a coarse fallback).
        // All fixes are WGS-84, the same datum as the vehicle GPS and Tianditu.
        startNativeSatelliteLocation(context.applicationContext)
    }

    @Suppress("MissingPermission")
    private fun startNativeSatelliteLocation(context: Context) {
        if (nativeLocationListener != null) return
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (!location.latitude.isFinite() || !location.longitude.isFinite() || location.latitude == 0.0 || location.longitude == 0.0) return
                val now = System.currentTimeMillis()
                val satelliteFix = location.provider == LocationManager.GPS_PROVIDER
                if (!satelliteFix && now - lastNativeGpsAtMs < 10_000L) return
                if (satelliteFix) lastNativeGpsAtMs = now
                phoneLatitude = location.latitude
                phoneLongitude = location.longitude
                phoneLocationAccuracyM = location.accuracy.coerceAtLeast(0f)
                phoneCoordinateSystem = "WGS84"
                phoneLocationSource = if (satelliteFix) "手机卫星 GPS" else "手机系统定位"
                phoneLocationValid = true
                phoneLocationStatus = if (satelliteFix) {
                    "手机卫星 GPS · ±${location.accuracy.roundToInt()} m · 可离线"
                } else {
                    "手机系统定位 · ±${location.accuracy.roundToInt()} m"
                }
                recordTrackSample()
            }

            override fun onProviderEnabled(provider: String) {
                if (provider == LocationManager.GPS_PROVIDER && !phoneLocationValid) phoneLocationStatus = "手机卫星 GPS 搜星中"
            }

            override fun onProviderDisabled(provider: String) {
                if (provider == LocationManager.GPS_PROVIDER && phoneLocationSource == "手机卫星 GPS") {
                    phoneLocationValid = false
                    phoneLocationSource = "无"
                    phoneLocationStatus = "手机系统定位已关闭"
                }
            }

            @Deprecated("Legacy callback")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        nativeLocationManager = manager
        nativeLocationListener = listener
        try {
            manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?.takeIf { System.currentTimeMillis() - it.time <= 120_000L }
                ?.let(listener::onLocationChanged)
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0.5f, listener, Looper.getMainLooper())
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                runCatching {
                    manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                        ?.takeIf { System.currentTimeMillis() - it.time <= 120_000L }
                        ?.let(listener::onLocationChanged)
                    manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 1f, listener, Looper.getMainLooper())
                }
            }
            if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER) && !phoneLocationValid) {
                phoneLocationStatus = "请开启手机系统定位（GPS）"
            } else if (!phoneLocationValid) {
                phoneLocationStatus = "手机卫星 GPS 搜星中 · 小车 AP 下可离线定位"
            }
        } catch (e: Exception) {
            nativeLocationListener = null
            nativeLocationManager = null
            if (!phoneLocationValid) phoneLocationStatus = "手机 GPS 启动失败：${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun stopPhoneLocation() {
        try { nativeLocationListener?.let { nativeLocationManager?.removeUpdates(it) } } catch (_: Exception) { }
        nativeLocationListener = null
        nativeLocationManager = null
    }

    fun addCurrentVehicleWaypoint() {
        val fromVehicle = vehicleGpsNavigationReady && latitude.isFinite() && longitude.isFinite()
        val point = when {
            fromVehicle -> NavigationPoint(latitude, longitude, altitude, System.currentTimeMillis(), "WGS84")
            phoneLocationValid -> NavigationPoint(phoneLatitude, phoneLongitude, 0f, System.currentTimeMillis(), phoneCoordinateSystem)
            else -> null
        }
        if (point == null) {
            navigationStatus = "车载GPS和手机定位均不可用"
            return
        }
        val name = "WP-${(waypoints.size + 1).toString().padStart(2, '0')}"
        waypoints += VehicleWaypoint(name, point)
        navigationStatus = "已添加 $name · ${if (fromVehicle) "车辆GPS" else "手机GPS ±${phoneLocationAccuracyM.roundToInt()} m"}"
        persistNavigationState()
    }

    fun removeWaypoint(index: Int) {
        if (index !in waypoints.indices) return
        if (waypointNavigationActive && index == activeWaypointIndex) {
            stopWaypointNavigation("目标航点已删除，导航已停止")
        }
        val name = waypoints[index].name
        waypoints.removeAt(index)
        activeWaypointIndex = when {
            activeWaypointIndex == index -> -1
            activeWaypointIndex > index -> activeWaypointIndex - 1
            else -> activeWaypointIndex
        }
        navigationStatus = "已删除 $name"
        persistNavigationState()
    }

    fun moveWaypoint(index: Int, delta: Int) {
        val target = index + delta
        if (index !in waypoints.indices || target !in waypoints.indices) return
        val selected = activeWaypointIndex
        val item = waypoints.removeAt(index)
        waypoints.add(target, item)
        activeWaypointIndex = when (selected) {
            index -> target
            target -> index
            else -> selected
        }
        navigationStatus = "航点 ${item.name} 已移动至第 ${target + 1} 位"
        persistNavigationState()
    }

    fun clearWaypoints() {
        stopWaypointNavigation("航点已清空")
        waypoints.clear()
        activeWaypointIndex = -1
        navigationStatus = "航点已清空"
        persistNavigationState()
    }

    fun toggleTrackRecording() {
        trackRecording = !trackRecording
        lastTrackSampleAtMs = 0L
        navigationStatus = if (trackRecording) "轨迹记录已启动" else "轨迹记录已暂停"
        persistNavigationState()
    }

    fun selectWaypoint(index: Int) {
        if (index !in waypoints.indices) return
        if (waypointNavigationActive) stopWaypointNavigation("目标已切换，请重新开始导航")
        activeWaypointIndex = index
        navigationStatus = "当前目标 · ${waypoints[index].name}"
        persistNavigationState()
    }

    fun toggleWaypointNavigation() {
        if (waypointNavigationActive) {
            stopWaypointNavigation("导航任务已由用户结束")
            return
        }
        val startIndex = activeWaypointIndex.takeIf { it in waypoints.indices } ?: 0
        val target = waypoints.getOrNull(startIndex)
        when {
            target == null -> navigationStatus = "请先选择目标航点"
            target.point.coordinateSystem != "WGS84" -> navigationStatus = "旧版(GCJ02)航点仅供地图显示，自动导航请使用 GPS 航点"
            !connected -> navigationStatus = "小车尚未连接"
            emergencyStopActive -> navigationStatus = "请先解除急停"
            otaActive -> navigationStatus = "OTA期间禁止自动导航"
            !vehicleGpsNavigationReady -> navigationStatus = "等待有效车辆GPS"
            else -> {
                activeWaypointIndex = startIndex
                captureNavigationHomeIfNeeded()
                navigationMissionMode = NavigationMissionMode.WAYPOINT_ROUTE
                navigationPaused = false
                navigationAutoPaused = false
                navigationPauseReason = ""
                navigationTaskId = System.currentTimeMillis()
                waypointNavigationActive = true
                headingCalibrationStartedAtMs = 0L
                navigationStatus = "航点任务 #${navigationTaskId % 10000} 已下发 · ${target.name}"
                appendDiagnosticLog("INFO", "导航", "航点任务已下发，共 ${waypoints.size - startIndex} 个目标")
                persistNavigationState()
                mainHandler.removeCallbacks(waypointNavigationLoop)
                mainHandler.post(waypointNavigationLoop)
            }
        }
    }

    fun toggleNavigationPause() {
        if (!waypointNavigationActive) return
        if (navigationPaused) {
            navigationPaused = false
            navigationAutoPaused = false
            navigationPauseReason = ""
            navigationStatus = "${navigationMissionMode.label}继续执行"
            appendDiagnosticLog("INFO", "导航", "任务由用户继续")
            mainHandler.removeCallbacks(waypointNavigationLoop)
            mainHandler.post(waypointNavigationLoop)
        } else {
            navigationPaused = true
            navigationAutoPaused = false
            navigationPauseReason = "用户暂停"
            navigationStatus = "${navigationMissionMode.label}已暂停"
            vx = 0; vy = 0
            send(urgent = true)
            mainHandler.removeCallbacks(waypointNavigationLoop)
            appendDiagnosticLog("WARN", "导航", "任务由用户暂停")
        }
    }

    fun startReturnHome() {
        val home = navigationHomePoint
        when {
            home == null -> navigationStatus = "尚未记录返航点，请先启动一次导航任务"
            !connected -> navigationStatus = "小车尚未连接"
            !vehicleGpsNavigationReady -> navigationStatus = "GPS无效，不能启动返航"
            emergencyStopActive || otaActive -> navigationStatus = "安全状态不允许返航"
            else -> {
                if (waypointNavigationActive) stopWaypointNavigation("切换返航任务")
                navigationMissionMode = NavigationMissionMode.RETURN_HOME
                navigationPaused = false
                navigationAutoPaused = false
                navigationPauseReason = ""
                navigationTaskId = System.currentTimeMillis()
                waypointNavigationActive = true
                headingCalibrationStartedAtMs = 0L
                navigationStatus = "返航任务 #${navigationTaskId % 10000} 已下发"
                appendDiagnosticLog("INFO", "导航", "返航任务已下发")
                mainHandler.post(waypointNavigationLoop)
            }
        }
    }

    fun startTrackFollowing() {
        when {
            trackPoints.size < 2 -> navigationStatus = "至少需要2个轨迹点才能跟随"
            trackPoints.any { it.coordinateSystem != "WGS84" } -> navigationStatus = "轨迹跟随仅支持车辆GPS/WGS84轨迹"
            !connected -> navigationStatus = "小车尚未连接"
            !vehicleGpsNavigationReady -> navigationStatus = "等待有效车辆GPS"
            emergencyStopActive || otaActive -> navigationStatus = "安全状态不允许轨迹跟随"
            else -> {
                if (waypointNavigationActive) stopWaypointNavigation("切换轨迹跟随任务")
                captureNavigationHomeIfNeeded()
                navigationTrackIndex = trackPoints.indices.minByOrNull { index ->
                    navigationDistanceMeters(
                        NavigationPoint(latitude, longitude, altitude, System.currentTimeMillis()),
                        trackPoints[index]
                    )
                }?.plus(1)?.coerceAtMost(trackPoints.lastIndex) ?: 0
                navigationMissionMode = NavigationMissionMode.TRACK_FOLLOW
                navigationPaused = false
                navigationAutoPaused = false
                navigationPauseReason = ""
                navigationTaskId = System.currentTimeMillis()
                waypointNavigationActive = true
                headingCalibrationStartedAtMs = 0L
                navigationStatus = "轨迹跟随任务已下发 · ${navigationTrackIndex + 1}/${trackPoints.size}"
                appendDiagnosticLog("INFO", "导航", "轨迹跟随任务已下发，共 ${trackPoints.size} 点")
                mainHandler.post(waypointNavigationLoop)
            }
        }
    }

    fun toggleTrackPlayback() {
        if (trackPoints.isEmpty()) return
        if (trackPlaybackActive) {
            trackPlaybackActive = false
            mainHandler.removeCallbacks(trackPlaybackLoop)
            navigationStatus = "轨迹回放已暂停 · ${trackPlaybackIndex + 1}/${trackPoints.size}"
        } else {
            if (trackPlaybackIndex !in trackPoints.indices || trackPlaybackIndex >= trackPoints.lastIndex) trackPlaybackIndex = 0
            trackPlaybackActive = true
            navigationStatus = "正在回放轨迹 · ${trackPlaybackIndex + 1}/${trackPoints.size}"
            mainHandler.removeCallbacks(trackPlaybackLoop)
            mainHandler.post(trackPlaybackLoop)
        }
    }

    fun cycleNavigationArrivalRadius() {
        val values = floatArrayOf(0.8f, 1.2f, 2f, 3f, 5f)
        navigationArrivalRadiusM = values[(values.indexOfFirst { it > navigationArrivalRadiusM + .01f }).takeIf { it >= 0 } ?: 0]
        persistNavigationState()
    }

    fun cycleNavigationMaxSpeed() {
        val values = intArrayOf(20, 30, 40, 50, 60, 75)
        navigationMaxSpeedPercent = values[(values.indexOfFirst { it > navigationMaxSpeedPercent }).takeIf { it >= 0 } ?: 0]
        persistNavigationState()
    }

    fun cycleNavigationMaxSteering() {
        val values = intArrayOf(35, 50, 65, 80, 100)
        navigationMaxSteeringPercent = values[(values.indexOfFirst { it > navigationMaxSteeringPercent }).takeIf { it >= 0 } ?: 0]
        persistNavigationState()
    }

    fun toggleNavigationRadarPriority() {
        navigationRadarPriorityEnabled = !navigationRadarPriorityEnabled
        navigationStatus = if (navigationRadarPriorityEnabled) "自动导航已启用雷达最高优先级" else "雷达优先级已关闭 · 请谨慎测试"
        persistNavigationState()
    }

    private fun captureNavigationHomeIfNeeded() {
        if (navigationHomePoint == null && vehicleGpsNavigationReady) {
            navigationHomePoint = NavigationPoint(latitude, longitude, altitude, System.currentTimeMillis(), "WGS84")
            persistNavigationState()
        }
    }

    private fun currentNavigationTarget(): NavigationPoint? = when (navigationMissionMode) {
        NavigationMissionMode.WAYPOINT_ROUTE -> waypoints.getOrNull(activeWaypointIndex)?.point
        NavigationMissionMode.RETURN_HOME -> navigationHomePoint
        NavigationMissionMode.TRACK_FOLLOW -> trackPoints.getOrNull(navigationTrackIndex)
        NavigationMissionMode.NONE -> null
    }

    private fun navigationTargetLabel(): String = when (navigationMissionMode) {
        NavigationMissionMode.WAYPOINT_ROUTE -> waypoints.getOrNull(activeWaypointIndex)?.name ?: "--"
        NavigationMissionMode.RETURN_HOME -> "HOME"
        NavigationMissionMode.TRACK_FOLLOW -> "${navigationTrackIndex + 1}/${trackPoints.size}"
        NavigationMissionMode.NONE -> "--"
    }

    private fun pauseNavigationAutomatically(reason: String) {
        if (!navigationAutoPaused || navigationPauseReason != reason) {
            vx = 0; vy = 0
            send(urgent = true)
            appendDiagnosticLog("WARN", "导航", reason)
        }
        navigationPaused = true
        navigationAutoPaused = true
        navigationPauseReason = reason
        navigationStatus = reason
    }

    private fun advanceNavigationMission(distanceM: Float) {
        when (navigationMissionMode) {
            NavigationMissionMode.WAYPOINT_ROUTE -> {
                val reachedName = waypoints.getOrNull(activeWaypointIndex)?.name ?: "航点"
                if (activeWaypointIndex < waypoints.lastIndex) {
                    activeWaypointIndex++
                    navigationStatus = "已到达 $reachedName · 转向 ${navigationTargetLabel()}"
                    persistNavigationState()
                    mainHandler.post(waypointNavigationLoop)
                } else stopWaypointNavigation("航点任务完成 · 已到达 $reachedName")
            }
            NavigationMissionMode.TRACK_FOLLOW -> {
                if (navigationTrackIndex < trackPoints.lastIndex) {
                    navigationTrackIndex++
                    navigationStatus = "轨迹跟随 · ${navigationTrackIndex + 1}/${trackPoints.size}"
                    mainHandler.post(waypointNavigationLoop)
                } else stopWaypointNavigation("轨迹跟随完成 · ${trackPoints.size} 点")
            }
            NavigationMissionMode.RETURN_HOME -> stopWaypointNavigation("返航完成 · 距离 ${"%.1f".format(distanceM)} m")
            NavigationMissionMode.NONE -> stopWaypointNavigation("导航任务完成")
        }
    }

    private fun stopWaypointNavigation(reason: String) {
        headingCalibrationStartedAtMs = 0L
        waypointNavigationActive = false
        navigationPaused = false
        navigationAutoPaused = false
        navigationPauseReason = ""
        navigationMissionMode = NavigationMissionMode.NONE
        navigationTrackIndex = -1
        mainHandler.removeCallbacks(waypointNavigationLoop)
        vx = 0
        vy = 0
        send(urgent = true)
        navigationStatus = reason
    }

    fun handleAppBackground() {
        waypointNavigationActive = false
        navigationPaused = false
        navigationMissionMode = NavigationMissionMode.NONE
        navigationTrackIndex = -1
        trackPlaybackActive = false
        mainHandler.removeCallbacks(waypointNavigationLoop)
        mainHandler.removeCallbacks(trackPlaybackLoop)
        mainHandler.removeCallbacks(hornStopRunnable)
        mainHandler.removeCallbacks(deferredControlSend)
        deferredControlSendPending = false
        vx = 0
        vy = 0
        buzzer = false
        send(urgent = true)
        appendDiagnosticLog("WARN", "安全", "APP进入后台，控制输出已归零")
    }

    fun finishTrackRecording() {
        trackRecording = false
        lastTrackSampleAtMs = 0L
        navigationStatus = if (trackPoints.isEmpty()) "暂无轨迹可保存" else "轨迹已保存 · ${trackPoints.size} 点"
        persistNavigationState()
    }

    fun clearTrack() {
        if (navigationMissionMode == NavigationMissionMode.TRACK_FOLLOW) stopWaypointNavigation("轨迹已清空，跟随任务停止")
        trackPlaybackActive = false
        trackPlaybackIndex = -1
        mainHandler.removeCallbacks(trackPlaybackLoop)
        trackRecording = false
        trackPoints.clear()
        trackDistanceM = 0f
        lastTrackSampleAtMs = 0L
        navigationStatus = "轨迹已清空"
        persistNavigationState()
    }

    private fun recordTrackSample() {
        if (!trackRecording) return
        val now = System.currentTimeMillis()
        if (now - lastTrackSampleAtMs < 1000L) return
        val next = when {
            vehicleGpsNavigationReady -> NavigationPoint(latitude, longitude, altitude, now, "WGS84")
            phoneLocationValid -> NavigationPoint(phoneLatitude, phoneLongitude, 0f, now, phoneCoordinateSystem)
            else -> return
        }
        val previous = trackPoints.lastOrNull()
        if (previous != null) {
            val distance = navigationDistanceMeters(previous, next)
            if (distance < .35f && now - lastTrackSampleAtMs < 5000L) return
            trackDistanceM += distance
        }
        trackPoints += next
        if (trackPoints.size > 5000) trackPoints.removeAt(0)
        lastTrackSampleAtMs = now
        navigationStatus = "正在记录 · ${trackPoints.size} 点"
        if (trackPoints.size % 5 == 0) persistNavigationState()
    }

    private fun recalculateTrackDistance() {
        var total = 0f
        for (index in 1 until trackPoints.size) total += navigationDistanceMeters(trackPoints[index - 1], trackPoints[index])
        trackDistanceM = total
    }

    private fun persistNavigationState() {
        val waypointArray = JSONArray()
        waypoints.forEach { waypoint ->
            waypointArray.put(JSONObject().apply {
                put("name", waypoint.name); put("lat", waypoint.point.latitude); put("lon", waypoint.point.longitude)
                put("alt", waypoint.point.altitudeM); put("time", waypoint.point.timestampMs); put("coord", waypoint.point.coordinateSystem)
            })
        }
        val trackArray = JSONArray()
        trackPoints.forEach { point ->
            trackArray.put(JSONObject().apply {
                put("lat", point.latitude); put("lon", point.longitude); put("alt", point.altitudeM); put("time", point.timestampMs); put("coord", point.coordinateSystem)
            })
        }
        appContext.getSharedPreferences("navigation_state", Context.MODE_PRIVATE).edit {
            putString("waypoints", waypointArray.toString())
            putString("track", trackArray.toString())
            putBoolean("track_recording", trackRecording)
            putInt("active_waypoint", activeWaypointIndex)
            putFloat("arrival_radius_m", navigationArrivalRadiusM)
            putInt("navigation_max_speed", navigationMaxSpeedPercent)
            putInt("navigation_max_steering", navigationMaxSteeringPercent)
            putBoolean("navigation_radar_priority", navigationRadarPriorityEnabled)
            remove("home_lat"); remove("home_lon"); remove("home_alt"); remove("home_time")
        }
    }

    fun connect() {
        if (connected || connecting) {
            if (connected) {
                vx = 0
                vy = 0
                buzzer = false
                transmitControlFrame()
            }
            connectionRequested = false
            connectionGeneration++
            waypointNavigationActive = false
            navigationPaused = false
            navigationMissionMode = NavigationMissionMode.NONE
            mainHandler.removeCallbacks(waypointNavigationLoop)
            mainHandler.removeCallbacks(commandHeartbeat)
            mainHandler.removeCallbacks(deferredControlSend)
            deferredControlSendPending = false
            latestTelemetry.set(null)
            socket?.close(1000, "user disconnected")
            socket = null
            connecting = false
            connected = false
            status = "已断开"
            return
        }
        connectionRequested = true
        connecting = true
        val generation = ++connectionGeneration
        retryAttempt = 0
        status = "连接中"
        openSocket(generation)
    }

    fun ensureConnected() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { ensureConnected() }
            return
        }
        if (!connected && !connecting) {
            connectionRequested = true
            connecting = true
            val generation = ++connectionGeneration
            retryAttempt = 0
            status = "连接中"
            openSocket(generation)
        }
    }

    private fun openSocket(generation: Int) {
        // The vehicle firmware exposes a single WebSocket endpoint on port 80.
        // Alternating with port 81 created deterministic failures and overlapping
        // reconnect callbacks that could overwrite a healthy connection.
        val port = 80
        status = "连接中 :$port"
        latestTelemetry.set(null)
        latestLidarTelemetry.set(null)
        supplementalTelemetry.clear()
        // Every connection gets a new challenge; never sign with the old one.
        controlAuthNonce = ""
        socket?.cancel()
        socket = null
        val request = Request.Builder()
            .url("ws://192.168.4.1:$port/")
            .header("Cache-Control", "no-cache")
            .build()
        val replacement = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) {
                mainHandler.post {
                    if (generation != connectionGeneration || webSocket !== socket) {
                        webSocket.close(1000, "stale")
                        return@post
                    }
                    connecting = false
                    retryAttempt = 0
                    lastConnectionError = ""
                    connected = true
                    status = "已连接"
                    appendDiagnosticLog("INFO", "网络", "主板 WebSocket 链路已连接")
                    if (otaNetworkTarget != "node") {
                        otaNetworkTarget = "main"
                        nodeWifiStatus = "当前连接主板 CAR-WIFI"
                    }
                    // Keep exactly one heartbeat runnable for the active socket.
                    mainHandler.removeCallbacks(commandHeartbeat)
                    send(urgent = true)
                    mainHandler.postDelayed(commandHeartbeat, 100L)
                }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val pending = PendingTelemetry(generation, webSocket, text)
                val carriesStickyState = text.contains("\"ota_ack\"") ||
                    text.contains("\"imu_cal_ack\"") ||
                    text.contains("\"control_auth\"") ||
                    text.contains("\"gps\"") || text.contains("\"environment\"") ||
                    text.contains("\"link\"") || text.contains("\"system\"") ||
                    text.contains("\"status_led\"")
                when {
                    carriesStickyState -> {
                        while (supplementalTelemetry.size >= 8) supplementalTelemetry.poll()
                        supplementalTelemetry.offer(pending)
                    }
                    text.contains("\"lidar\"") -> latestLidarTelemetry.set(pending)
                    else -> latestTelemetry.set(pending)
                }
                if (telemetryDispatchPending.compareAndSet(false, true)) {
                    mainHandler.post(telemetryDispatch)
                }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                mainHandler.post {
                    if (generation != connectionGeneration || webSocket !== socket) return@post
                    socket = null
                    connecting = false; connected = false
                    waypointNavigationActive = false
                    navigationPaused = false
                    navigationMissionMode = NavigationMissionMode.NONE
                    mainHandler.removeCallbacks(waypointNavigationLoop)
                    vx = 0; vy = 0; buzzer = false
                    radarConnected = false
                    lastConnectionError = "连接关闭 $code ${reason.take(24)}".trim()
                    status = lastConnectionError
                    appendDiagnosticLog("ERROR", "网络", lastConnectionError)
                    mainHandler.removeCallbacks(commandHeartbeat)
                    latestTelemetry.set(null)
                    latestLidarTelemetry.set(null)
                    supplementalTelemetry.clear()
                    scheduleReconnect(generation)
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
                mainHandler.post {
                    if (generation != connectionGeneration || webSocket !== socket) return@post
                    socket = null
                    connected = false
                    waypointNavigationActive = false
                    navigationPaused = false
                    navigationMissionMode = NavigationMissionMode.NONE
                    mainHandler.removeCallbacks(waypointNavigationLoop)
                    vx = 0; vy = 0; buzzer = false
                    radarConnected = false
                    mainHandler.removeCallbacks(commandHeartbeat)
                    latestTelemetry.set(null)
                    latestLidarTelemetry.set(null)
                    supplementalTelemetry.clear()
                    connecting = false
                    lastConnectionError = t.message?.take(36) ?: t.javaClass.simpleName
                    status = "连接失败: $lastConnectionError"
                    appendDiagnosticLog("ERROR", "网络", "连接失败：$lastConnectionError")
                    scheduleReconnect(generation)
                }
            }
        })
        socket = replacement
    }

    private fun scheduleReconnect(generation: Int) {
        if (!connectionRequested || generation != connectionGeneration) return
        val delayMs = (250L shl retryAttempt.coerceAtMost(3)).coerceAtMost(2000L)
        retryAttempt++
        status = if (lastConnectionError.isEmpty()) "正在重连" else "重连: $lastConnectionError"
        mainHandler.postDelayed({
            if (connectionRequested && generation == connectionGeneration &&
                !connected && !connecting) {
                connecting = true
                openSocket(generation)
            }
        }, delayMs)
    }

    /** [manual]: stick, D-pad or phone tilt; re-expands the dead zone instead of cutting it. */
    fun setDrive(newVx: Int, newVy: Int, manual: Boolean = false) {
        if (emergencyStopActive || otaActive) {
            vx = 0
            vy = 0
            return
        }
        if (controlAuthRequired && !controlAuthConfigured) {
            vx = 0
            vy = 0
            status = "车端要求控制认证，请先在设置中配置密钥"
            send(urgent = true)
            return
        }
        val shaped = shapeDriveCommand(
            newVx, newVy, speedLimit, joystickDeadZonePercent,
            steeringGainPercent, precisionDriveMode, rescaleDeadZone = manual
        )
        val targetVx = shaped.speed
        val targetVy = shaped.steering
        val obstacleReason = obstacleBlockReason(targetVx, targetVy)
        if (obstacleReason != null && obstacleActionMode == 1) {
            vx = 0
            vy = 0
            obstacleAvoidanceStatus = "$obstacleReason · 已辅助制动"
            send(urgent = true)
            return
        }
        vx = targetVx.coerceIn(-100, 100); vy = targetVy.coerceIn(-100, 100)
        if (obstacleReason != null) obstacleAvoidanceStatus = "$obstacleReason · 仅预警" else updateObstacleAvoidanceStatus()
        send()
    }
    fun stop() { vx = 0; vy = 0; send(urgent = true) }
    fun toggleEmergencyStop() {
        val desiredState = !emergencyStopActive
        requestedEmergencyStop = desiredState
        emergencyStopActive = desiredState
        // Both engaging and releasing the latch transmit a neutral command.
        // Releasing never restores stale joystick/D-pad values.
        mainHandler.removeCallbacks(hornStopRunnable)
        vx = 0
        vy = 0
        buzzer = false
        send(urgent = true)
    }
    fun changeSpeedLimit(value: Int) {
        stop()
        speedLimit = value.coerceIn(10, 100)
        persistDriveControlSettings()
    }
    fun changeControlStyle(value: Int) {
        stop()
        controlStyle = value.coerceIn(0, 2)
        persistDriveControlSettings()
    }
    private fun persistDriveControlSettings() {
        appContext.getSharedPreferences("drive_control_v1", Context.MODE_PRIVATE).edit {
            putInt("speed_limit_percent", speedLimit)
            putInt("control_style", controlStyle)
            putInt("phone_tilt_dead_zone_degrees", phoneTiltDeadZoneDegrees)
            putInt("phone_tilt_full_scale_degrees", phoneTiltFullScaleDegrees)
        }
    }
    fun soundHorn() {
        if (emergencyStopActive || otaActive) return
        mainHandler.removeCallbacks(hornStopRunnable)
        buzzer = true
        send(urgent = true)
        mainHandler.postDelayed(hornStopRunnable, 300L)
    }
    fun changeMode(value: Int) { mode = value; send() }

    private fun obstacleBlockReason(requestedVx: Int, requestedVy: Int): String? {
        if (!obstacleAvoidanceEnabled || !radarConnected || (requestedVx == 0 && requestedVy == 0)) return null
        // The current vehicle protocol uses negative VX for the forward arrow
        // and positive VX for reverse after the requested direction inversion.
        if (requestedVx < 0 && nearestFrontObstacleM?.let { it <= obstacleStopDistanceM } == true) {
            return "前方过近"
        }
        if (requestedVx > 0 && rearObstacleProtectionEnabled &&
            nearestRearObstacleM?.let { it <= obstacleStopDistanceM } == true) {
            return "后方过近"
        }
        if (requestedVy < 0 && sideObstacleProtectionEnabled &&
            nearestLeftObstacleM?.let { it <= obstacleStopDistanceM } == true) {
            return "左侧过近"
        }
        if (requestedVy > 0 && sideObstacleProtectionEnabled &&
            nearestRightObstacleM?.let { it <= obstacleStopDistanceM } == true) {
            return "右侧过近"
        }
        return null
    }

    private fun updateObstacleAvoidanceFromRadar(points: List<RadarPointSample>) {
        val sectors = radarSectorDistances(points)
        nearestFrontObstacleM = sectors.getOrNull(0)?.second
        nearestRearObstacleM = sectors.getOrNull(2)?.second
        nearestRightObstacleM = sectors.getOrNull(1)?.second
        nearestLeftObstacleM = sectors.getOrNull(3)?.second

        val reason = obstacleBlockReason(vx, vy)
        if (reason != null && obstacleActionMode == 1) {
            vx = 0
            vy = 0
            obstacleAvoidanceStatus = "$reason · 已辅助制动"
            send(urgent = true)
        } else {
            updateObstacleAvoidanceStatus()
        }
    }

    private fun updateObstacleAvoidanceStatus() {
        obstacleAvoidanceStatus = when {
            !obstacleAvoidanceEnabled -> "避障保护未启用"
            !radarConnected -> "避障已启用 · 等待 LD14 数据"
            nearestFrontObstacleM?.let { it <= obstacleStopDistanceM } == true -> "前方停车区有障碍"
            rearObstacleProtectionEnabled && nearestRearObstacleM?.let { it <= obstacleStopDistanceM } == true -> "后方停车区有障碍"
            sideObstacleProtectionEnabled && nearestLeftObstacleM?.let { it <= obstacleStopDistanceM } == true -> "左侧停车区有障碍"
            sideObstacleProtectionEnabled && nearestRightObstacleM?.let { it <= obstacleStopDistanceM } == true -> "右侧停车区有障碍"
            nearestFrontObstacleM?.let { it <= obstacleWarningDistanceM } == true -> "前方障碍接近预警区"
            rearObstacleProtectionEnabled && nearestRearObstacleM?.let { it <= obstacleWarningDistanceM } == true -> "后方障碍接近预警区"
            sideObstacleProtectionEnabled && nearestLeftObstacleM?.let { it <= obstacleWarningDistanceM } == true -> "左侧障碍接近预警区"
            sideObstacleProtectionEnabled && nearestRightObstacleM?.let { it <= obstacleWarningDistanceM } == true -> "右侧障碍接近预警区"
            else -> "避障监测正常"
        }
    }
    fun toggleRadarCapture(context: Context) {
        if (radarCaptureEnabled) {
            stopRadarCapture()
            return
        }
        try {
            val directory = File(context.getExternalFilesDir(null) ?: context.filesDir, "radar-dataset")
            if (!directory.exists() && !directory.mkdirs()) {
                radarCaptureStatus = "无法创建数据目录"
                return
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val output = File(directory, "ld14_$stamp.jsonl")
            radarCaptureWriter = output.bufferedWriter(Charsets.UTF_8)
            radarCaptureFile = output.absolutePath
            radarCaptureEnabled = true
            radarCaptureStatus = if (radarConnected) "正在采集真实点云" else "采集已启动，等待雷达数据"
            persistRadarAiState()
        } catch (e: Exception) {
            radarCaptureStatus = "启动失败：${e.message ?: e.javaClass.simpleName}"
            radarCaptureEnabled = false
        }
    }

    private fun stopRadarCapture() {
        radarCaptureEnabled = false
        radarCaptureStatus = if (radarCaptureFrames > 0) "采集完成：$radarCaptureFrames 帧" else "已停止，未收到点云"
        persistRadarAiState()
        radarCaptureExecutor.execute {
            try { radarCaptureWriter?.flush(); radarCaptureWriter?.close() } catch (_: Exception) { }
            radarCaptureWriter = null
        }
    }

    fun requestRadarInference() {
        if (!radarModelInstalled || radarInterpreter == null) {
            radarInferenceEnabled = false
            radarInferenceProgress = 0f
            radarInferencePhase = "模型未就绪"
            radarModelStatus = "模型尚未通过 LiteRT 张量校验"
        } else {
            radarInferenceEnabled = !radarInferenceEnabled
            if (!radarInferenceEnabled) {
                radarAutoWarning = false
                radarTargets = emptyList()
            }
            radarInferenceProgress = 0f
            radarInferencePhase = if (radarInferenceEnabled) "等待三帧点云" else "推理已停止"
            radarModelStatus = if (radarInferenceEnabled) "LiteRT 推理运行中" else "模型就绪，推理已停止"
        }
        persistRadarAiState()
    }

    fun cycleRadarConfidenceThreshold() {
        radarConfidenceThresholdPercent = if (radarConfidenceThresholdPercent >= 70) 35 else radarConfidenceThresholdPercent + 5
        radarConsecutiveDetections = 0
        persistRadarAiState()
    }

    fun cycleRadarRequiredHits() {
        radarRequiredHitFrames = if (radarRequiredHitFrames >= 4) 1 else radarRequiredHitFrames + 1
        radarConsecutiveDetections = 0
        persistRadarAiState()
    }

    fun cycleRadarAlertCooldown() {
        radarAlertCooldownMs = when (radarAlertCooldownMs) {
            1500L -> 2500L
            2500L -> 4000L
            else -> 1500L
        }
        persistRadarAiState()
    }

    fun toggleRadarShadowMode() {
        radarShadowMode = !radarShadowMode
        persistRadarAiState()
    }

    private fun activateRadarModel(file: File, readyStatus: String) {
        val candidate = Interpreter(file, Interpreter.Options().setNumThreads(2))
        val inputShape = candidate.getInputTensor(0).shape()
        val outputShape = candidate.getOutputTensor(0).shape()
        if (!inputShape.contentEquals(intArrayOf(1, 256, 256, 3))) {
            candidate.close()
            throw IOException("输入张量应为 1×256×256×3")
        }
        if (!outputShape.contentEquals(intArrayOf(1, 5, 1344))) {
            candidate.close()
            throw IOException("输出张量应为 1×5×1344")
        }
        radarInterpreter?.close()
        radarInterpreter = candidate
        mainHandler.post {
            radarModelInstalled = true
            radarInferenceEnabled = false
            radarModelStatus = readyStatus
            persistRadarAiState()
        }
    }

    private fun installBundledRadarModel(context: Context) {
        radarCaptureExecutor.execute {
            try {
                val directory = File(context.filesDir, "radar-models")
                if (!directory.exists() && !directory.mkdirs()) throw IOException("无法创建模型目录")
                val fileName = BUNDLED_RADAR_MODEL
                val modelFile = File(directory, fileName)
                if (!modelFile.isFile) {
                    context.assets.open("models/$fileName").use { input ->
                        modelFile.outputStream().buffered().use { output -> input.copyTo(output) }
                    }
                }
                val digest = MessageDigest.getInstance("SHA-256")
                modelFile.inputStream().buffered().use { input ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                radarModelFileName = fileName
                radarModelFilePath = modelFile.absolutePath
                radarModelBytes = modelFile.length()
                radarModelSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                activateRadarModel(modelFile, "合成 v2 模型已内置 · 待真实数据微调")
            } catch (e: Exception) {
                mainHandler.post {
                    radarModelInstalled = false
                    radarInferenceEnabled = false
                    radarModelStatus = "内置模型加载失败：${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
    }

    private fun integrateRadarEgoYaw(rateDps: Float, valid: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val last = lastRadarEgoYawAtMs
        lastRadarEgoYawAtMs = now
        if (!valid || last == 0L || !rateDps.isFinite()) return
        radarEgoYawDeg += rateDps * ((now - last) / 1000f).coerceIn(0f, .25f)
    }

    private fun acceptRadarFrameForInference(frame: List<RadarPointSample>) {
        radarFrameHistory.addLast(RadarFrameSample(frame, radarEgoYawDeg))
        while (radarFrameHistory.size > 3) radarFrameHistory.removeFirst()
        if (!radarInferenceEnabled || radarInterpreter == null) {
            if (radarTargets.isNotEmpty()) radarTargets = emptyList()
            return
        }
        if (radarFrameHistory.size < 3) {
            radarInferenceProgress = radarFrameHistory.size / 3f * .12f
            radarInferencePhase = "缓存点云 ${radarFrameHistory.size}/3"
            return
        }
        if (!radarInferenceBusy.compareAndSet(false, true)) return
        val history = radarFrameHistory.toList()
        val framesNewestFirst = history.asReversed().map { it.points }
        // How far the car has turned since each frame (newest first): those
        // frames are rotated back into the newest frame's heading.
        val newestYaw = history.last().egoYawDeg
        val yawCorrections = FloatArray(history.size) { k -> newestYaw - history[history.lastIndex - k].egoYawDeg }
        val minConfidence = radarConfidenceThresholdPercent / 100f
        radarCaptureExecutor.execute {
            try {
                mainHandler.post {
                    radarInferenceProgress = .15f
                    radarInferencePhase = "点云栅格化"
                }
                val input = radarInputBuffer
                RadarRaster.fill(input, framesNewestFirst, yawCorrections)
                mainHandler.post {
                    radarInferenceProgress = .48f
                    radarInferencePhase = "输入张量就绪"
                }
                val output = radarOutput
                val startedAt = System.nanoTime()
                mainHandler.post {
                    radarInferenceProgress = .58f
                    radarInferencePhase = "LiteRT 推理中"
                }
                radarInterpreter?.run(input, output)
                val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
                var bestConfidence = 0f
                for (score in output[0][4]) bestConfidence = maxOf(bestConfidence, score)
                val targets = RadarDetector.decode(output[0], minConfidence)
                mainHandler.post {
                    radarInferenceLatencyMs = elapsedMs
                    radarMovingObstacleConfidence = bestConfidence
                    radarTargets = targets
                    radarInferenceCount++
                    radarInferenceAverageLatencyMs += (elapsedMs - radarInferenceAverageLatencyMs) / radarInferenceCount.toFloat()
                    radarLastInferenceAtMs = System.currentTimeMillis()
                    val detected = targets.isNotEmpty()
                    val nearest = targets.minByOrNull { it.distanceM }
                    radarConsecutiveDetections = if (detected) radarConsecutiveDetections + 1 else 0
                    radarLastDetection = when {
                        nearest == null -> "未发现目标"
                        radarConsecutiveDetections < radarRequiredHitFrames -> "候选目标 ${radarConsecutiveDetections}/$radarRequiredHitFrames"
                        else -> "移动障碍物 · ${describeRadarTarget(nearest)}"
                    }
                    radarInferenceProgress = 1f
                    radarInferencePhase = "推理完成"
                    radarModelStatus = if (nearest != null) {
                        "检测到 ${targets.size} 个移动目标 · 最近 ${describeRadarTarget(nearest)} · ${(nearest.confidence * 100).roundToInt()}%"
                    } else {
                        "LiteRT 推理运行中 · 未检测到移动障碍物"
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (radarAutoWarning && !radarShadowMode && detected &&
                        radarConsecutiveDetections >= radarRequiredHitFrames &&
                        now - lastRadarAutoWarningAtMs >= radarAlertCooldownMs) {
                        lastRadarAutoWarningAtMs = now
                        soundHorn()
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    radarInferenceErrorCount++
                    radarLastDetection = "推理故障"
                    radarTargets = emptyList()
                    radarInferenceProgress = 0f
                    radarInferencePhase = "推理失败"
                    radarInferenceEnabled = false
                    radarModelStatus = "推理失败：${e.message ?: e.javaClass.simpleName}"
                }
            } finally {
                radarInferenceBusy.set(false)
                mainHandler.postDelayed({
                    if (radarInferenceEnabled && !radarInferenceBusy.get()) {
                        radarInferenceProgress = 0f
                        radarInferencePhase = "等待下一帧"
                    }
                }, 220L)
            }
        }
    }

    fun importRadarYoloModel(context: Context, uri: Uri) {
        radarModelStatus = "正在校验并导入模型…"
        radarCaptureExecutor.execute {
            var tempFile: File? = null
            try {
                val displayName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "radar_yolov8.tflite"
                if (!displayName.lowercase(Locale.US).endsWith(".tflite")) throw IOException("请选择 .tflite 模型文件")
                val modelDirectory = File(context.filesDir, "radar-models")
                if (!modelDirectory.exists() && !modelDirectory.mkdirs()) throw IOException("无法创建模型目录")
                val importingFile = File(modelDirectory, ".import_${System.currentTimeMillis()}.tmp")
                tempFile = importingFile
                val digest = MessageDigest.getInstance("SHA-256")
                var totalBytes = 0L
                context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
                    importingFile.outputStream().buffered().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            totalBytes += read
                            if (totalBytes > 256L * 1024L * 1024L) throw IOException("模型超过 256 MB 限制")
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                    }
                } ?: throw IOException("无法读取所选文件")
                if (totalBytes < 1024L) throw IOException("模型文件过小")
                val header = importingFile.inputStream().use { stream -> ByteArray(8).also { if (stream.read(it) != 8) throw IOException("模型头不完整") } }
                if (header[4] != 'T'.code.toByte() || header[5] != 'F'.code.toByte() || header[6] != 'L'.code.toByte() || header[7] != '3'.code.toByte()) {
                    throw IOException("不是有效的 TFLite FlatBuffer")
                }
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
                val finalFile = File(modelDirectory, "${System.currentTimeMillis()}_$safeName")
                if (!importingFile.renameTo(finalFile)) throw IOException("模型文件保存失败")
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                tempFile = null
                val oldPath = radarModelFilePath
                val oldName = radarModelFileName
                val oldVersion = radarModelVersion
                val oldBytes = radarModelBytes
                val oldSha = radarModelSha256
                radarModelFileName = displayName
                radarModelFilePath = finalFile.absolutePath
                radarModelBytes = totalBytes
                radarModelSha256 = sha
                activateRadarModel(finalFile, "YOLOv8 模型已导入并通过张量校验")
                // Import proves model compatibility, not that this device trained it.
                // Keep captured samples until the user explicitly exports or clears them.
                try { radarCaptureWriter?.flush(); radarCaptureWriter?.close() } catch (_: Exception) { }
                radarCaptureWriter = null
                val datasetDirectory = File(context.getExternalFilesDir(null) ?: context.filesDir, "radar-dataset")
                val retainedFiles = datasetDirectory.listFiles()
                    ?.filter { it.isFile && it.extension.equals("jsonl", ignoreCase = true) }
                    ?.size ?: 0
                mainHandler.post {
                    if (oldPath.isNotBlank() && File(oldPath).isFile && oldPath != finalFile.absolutePath) {
                        previousRadarModelFilePath = oldPath
                        previousRadarModelFileName = oldName
                        previousRadarModelVersion = oldVersion
                        previousRadarModelBytes = oldBytes
                        previousRadarModelSha256 = oldSha
                    }
                    radarModelFileName = displayName
                    radarModelFilePath = finalFile.absolutePath
                    radarModelBytes = totalBytes
                    radarModelSha256 = sha
                    radarModelRevision = (radarModelRevision + 1).coerceAtLeast(1)
                    radarModelVersion = "v1.0.$radarModelRevision"
                    radarCaptureEnabled = false
                    radarCaptureFrames = 0L
                    radarCapturePoints = 0L
                    radarCaptureBytes = 0L
                    radarCaptureFile = ""
                    radarCaptureStatus = "模型导入完成 · 已保留 $retainedFiles 个采集文件"
                    persistRadarAiState()
                }
            } catch (e: Exception) {
                try { tempFile?.delete() } catch (_: Exception) { }
                mainHandler.post {
                    radarModelInstalled = false
                    radarInferenceEnabled = false
                    radarModelStatus = "导入失败：${e.message ?: e.javaClass.simpleName}"
                    persistRadarAiState()
                }
            }
        }
    }

    fun rollbackRadarModel() {
        val rollbackFile = previousRadarModelFilePath.takeIf { it.isNotBlank() }?.let(::File)
        if (rollbackFile == null || !rollbackFile.isFile) {
            radarModelStatus = "没有可回滚的模型版本"
            return
        }
        radarInferenceEnabled = false
        radarAutoWarning = false
        radarModelStatus = "正在回滚 ${previousRadarModelVersion.ifBlank { "上一版本" }}…"
        val currentPath = radarModelFilePath
        val currentName = radarModelFileName
        val currentVersion = radarModelVersion
        val currentBytes = radarModelBytes
        val currentSha = radarModelSha256
        radarCaptureExecutor.execute {
            try {
                activateRadarModel(rollbackFile, "模型已回滚并通过张量校验")
                mainHandler.post {
                    radarModelFilePath = rollbackFile.absolutePath
                    radarModelFileName = previousRadarModelFileName
                    radarModelVersion = previousRadarModelVersion.ifBlank { "v1.0.0" }
                    radarModelBytes = previousRadarModelBytes.takeIf { it > 0L } ?: rollbackFile.length()
                    radarModelSha256 = previousRadarModelSha256
                    previousRadarModelFilePath = currentPath
                    previousRadarModelFileName = currentName
                    previousRadarModelVersion = currentVersion
                    previousRadarModelBytes = currentBytes
                    previousRadarModelSha256 = currentSha
                    radarModelStatus = "模型已回滚至 $radarModelVersion"
                    persistRadarAiState()
                }
            } catch (e: Exception) {
                mainHandler.post { radarModelStatus = "模型回滚失败：${e.message ?: e.javaClass.simpleName}" }
            }
        }
    }

    fun toggleRadarAutoWarning() {
        if (!radarInferenceEnabled) {
            radarAutoWarning = false
            radarModelStatus = "模型未就绪，无法开启自动预警"
        } else {
            radarAutoWarning = !radarAutoWarning
        }
        persistRadarAiState()
    }

    fun restoreRadarAiState(context: Context) {
        val prefs = context.getSharedPreferences("radar_ai_state", Context.MODE_PRIVATE)
        radarCaptureFrames = prefs.getLong("capture_frames", 0L)
        radarCapturePoints = prefs.getLong("capture_points", 0L)
        radarCaptureBytes = prefs.getLong("capture_bytes", 0L)
        radarCaptureFile = prefs.getString("capture_file", "").orEmpty()
        radarModelStatus = prefs.getString("model_status", "尚未部署") ?: "尚未部署"
        radarModelFileName = prefs.getString("model_file_name", "").orEmpty()
        radarModelFilePath = prefs.getString("model_file_path", "").orEmpty()
        radarModelBytes = prefs.getLong("model_bytes", 0L)
        radarModelSha256 = prefs.getString("model_sha256", "").orEmpty()
        radarModelRevision = prefs.getInt("model_revision", 0).coerceAtLeast(0)
        radarModelVersion = prefs.getString("model_version", "v1.0.$radarModelRevision") ?: "v1.0.$radarModelRevision"
        previousRadarModelFilePath = prefs.getString("previous_model_file_path", "").orEmpty()
        previousRadarModelFileName = prefs.getString("previous_model_file_name", "").orEmpty()
        previousRadarModelVersion = prefs.getString("previous_model_version", "").orEmpty()
        previousRadarModelBytes = prefs.getLong("previous_model_bytes", 0L)
        previousRadarModelSha256 = prefs.getString("previous_model_sha256", "").orEmpty()
        radarConfidenceThresholdPercent = prefs.getInt("confidence_threshold_percent", 45).coerceIn(35, 70)
        radarRequiredHitFrames = prefs.getInt("required_hit_frames", 2).coerceIn(1, 4)
        radarAlertCooldownMs = prefs.getLong("alert_cooldown_ms", 2500L).let { if (it in listOf(1500L, 2500L, 4000L)) it else 2500L }
        radarShadowMode = prefs.getBoolean("shadow_mode", true)
        radarModelInstalled = radarModelFilePath.isNotEmpty() && File(radarModelFilePath).isFile
        if (!radarModelInstalled && radarModelFilePath.isNotEmpty()) radarModelStatus = "模型文件已丢失，请重新导入"
        radarAutoWarning = prefs.getBoolean("auto_warning", false) && radarInferenceEnabled
        radarCaptureEnabled = false
        radarCaptureStatus = if (radarCaptureFrames > 0) "已恢复历史采集统计" else "等待开始采集"
        // v1 was trained on brightness-coded points the app never draws; replace
        // the old bundled model with v2. User-imported models are left alone.
        if (radarModelFileName == LEGACY_BUNDLED_RADAR_MODEL) {
            radarModelFilePath.takeIf { it.isNotEmpty() }?.let { File(it).delete() }
            radarModelFilePath = ""
        }
        val existingModel = radarModelFilePath.takeIf { it.isNotEmpty() }?.let(::File)?.takeIf(File::isFile)
        if (existingModel != null) {
            radarCaptureExecutor.execute {
                try {
                    activateRadarModel(existingModel, "模型已恢复并通过张量校验")
                } catch (e: Exception) {
                    mainHandler.post { radarModelStatus = "模型校验失败：${e.message ?: e.javaClass.simpleName}" }
                }
            }
        } else {
            installBundledRadarModel(context.applicationContext)
        }
    }

    private fun persistRadarAiState() {
        appContext.getSharedPreferences("radar_ai_state", Context.MODE_PRIVATE).edit {
            putLong("capture_frames", radarCaptureFrames)
            putLong("capture_points", radarCapturePoints)
            putLong("capture_bytes", radarCaptureBytes)
            putString("capture_file", radarCaptureFile)
            putString("model_status", radarModelStatus)
            putString("model_file_name", radarModelFileName)
            putString("model_file_path", radarModelFilePath)
            putLong("model_bytes", radarModelBytes)
            putString("model_sha256", radarModelSha256)
            putInt("model_revision", radarModelRevision)
            putString("model_version", radarModelVersion)
            putString("previous_model_file_path", previousRadarModelFilePath)
            putString("previous_model_file_name", previousRadarModelFileName)
            putString("previous_model_version", previousRadarModelVersion)
            putLong("previous_model_bytes", previousRadarModelBytes)
            putString("previous_model_sha256", previousRadarModelSha256)
            putInt("confidence_threshold_percent", radarConfidenceThresholdPercent)
            putInt("required_hit_frames", radarRequiredHitFrames)
            putLong("alert_cooldown_ms", radarAlertCooldownMs)
            putBoolean("shadow_mode", radarShadowMode)
            putBoolean("auto_warning", radarAutoWarning)
        }
    }
    fun requestImuCalibration() {
        val blocked = when {
            !connected -> "请先连接主板 CAR-WIFI"
            !nodeOnline -> "副板离线，无法校准"
            !imuCalibrationSupported -> "副板固件 $nodeFirmware 不支持校准，请先升级到 1.8.0 以上"
            controlAuthRequired && !controlAuthConfigured -> "车端要求控制认证，请先配置控制密钥"
            imuCalibration.running -> "正在校准，请保持车辆静止"
            else -> null
        }
        if (blocked != null) {
            imuCalibrationMessage = blocked
            return
        }
        stop()
        imuCalibrationMessage = if (transmitActionFrame("imu_calibrate")) {
            "已停车，正在请求副板校准…请勿触碰车辆"
        } else {
            "校准命令发送失败"
        }
    }

    private fun updateImuCalibration(cal: JSONObject) {
        val bias = cal.optJSONArray("gyro_bias_dps")
        val next = ImuCalibrationStatus(
            state = cal.optString("state", "idle"),
            progressPercent = cal.optInt("progress", 0).coerceIn(0, 100),
            error = cal.optString("error", ""),
            biasSource = cal.optString("bias_source", ImuCalibrationStatus.SOURCE_NONE),
            gyroBiasDps = FloatArray(3) { (bias?.optDouble(it, 0.0) ?: 0.0).toFloat() },
            levelValid = cal.optBoolean("level_valid", false),
            levelRollDeg = cal.optDouble("level_roll", 0.0).toFloat(),
            levelPitchDeg = cal.optDouble("level_pitch", 0.0).toFloat(),
            temperatureC = cal.optDouble("temp_c", 0.0).toFloat(),
            calibrationTemperatureC = cal.optDouble("cal_temp_c", 0.0).toFloat(),
            calibrationCount = cal.optInt("count", 0),
        )
        val previous = imuCalibration
        imuCalibrationSupported = true
        if (next != previous) imuCalibration = next
        if (previous.running && !next.running) {
            imuCalibrationMessage = when (next.state) {
                ImuCalibrationStatus.STATE_OK -> "校准完成：水平偏置 横滚 %+.2f° / 俯仰 %+.2f°，已写入副板 flash"
                    .format(next.levelRollDeg, next.levelPitchDeg)
                ImuCalibrationStatus.STATE_FAILED -> next.headline()
                else -> imuCalibrationMessage
            }
        } else if (!previous.running && next.running) {
            imuCalibrationMessage = "副板正在采样：保持车辆静止 3 秒"
        }
    }

    fun requestNodeOtaAp() {
        if (!connected) {
            otaStatus = "请先连接主板 CAR-WIFI"
            return
        }
        if (!nodeOtaPasswordConfigured) {
            otaStatus = "请先在设置中保存副板热点密码"
            return
        }
        if (controlAuthRequired && !controlAuthConfigured) {
            otaStatus = "车端要求控制认证，请先配置控制密钥"
            return
        }
        stop()
        val sent = transmitActionFrame("node_ota_ap")
        otaStatus = if (sent) "正在命令副板开启 OTA 热点…" else "命令发送失败"
        nodeWifiStatus = if (sent) "正在启动副板 CAR-NODE-OTA…" else "副板 AP 启动命令发送失败"
    }

    fun requestNodeOtaApStop() {
        if (otaActive) {
            otaStatus = "固件正在写入，暂时不能关闭副板 OTA AP"
            return
        }
        stop()
        val network = nodeOtaNetwork
        if (otaNetworkTarget == "node" && network != null) {
            nodeWifiStatus = "正在关闭副板 OTA AP…"
            val directClient = otaClient.newBuilder().socketFactory(network.socketFactory).build()
            directClient.newCall(
                Request.Builder().url("http://192.168.5.1:8080/stop")
                    .post(ByteArray(0).toRequestBody(null)).build()
            ).enqueue(object : Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    mainHandler.post { reportNodeWifiFailure("关闭副板 AP 失败：${e.message}") }
                }

                override fun onResponse(call: okhttp3.Call, response: Response) {
                    response.use {
                        mainHandler.post {
                            if (it.isSuccessful) {
                                nodeOtaApActive = false
                                nodeWifiStatus = "副板 OTA AP 已关闭，正在恢复主板连接"
                                otaStatus = "副板 OTA AP 已关闭"
                                nodeWifiDisconnectRequest++
                            } else {
                                reportNodeWifiFailure("副板拒绝关闭 AP · HTTP ${it.code}")
                            }
                        }
                    }
                }
            })
            return
        }
        if (!connected) {
            reportNodeWifiFailure("请先连接主板或副板 OTA AP")
            return
        }
        val sent = transmitActionFrame("node_ota_ap_stop")
        otaStatus = if (sent) "正在通过主板关闭副板 OTA AP…" else "关闭命令发送失败"
        nodeWifiStatus = otaStatus
    }

    fun leaveNodeOtaNetwork() {
        if (otaActive) {
            otaStatus = "固件正在写入，暂时不能离开副板 OTA 通道"
            return
        }
        nodeWifiStatus = "正在断开副板 OTA 通道并恢复主板连接…"
        nodeWifiDisconnectRequest++
    }

    fun updateOtaNetwork(target: String, message: String, network: Network? = null) {
        mainHandler.post {
            otaNetworkTarget = if (target == "node") "node" else "main"
            nodeOtaNetwork = if (target == "node") network else null
            nodeWifiStatus = message
        }
    }

    fun suspendMainConnectionForNodeOta() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { suspendMainConnectionForNodeOta() }
            return
        }
        // Leave the vehicle with an explicit neutral command before closing.
        vx = 0
        vy = 0
        buzzer = false
        mainHandler.removeCallbacks(hornStopRunnable)
        transmitControlFrame()
        connectionRequested = false
        connectionGeneration++
        mainHandler.removeCallbacks(commandHeartbeat)
        mainHandler.removeCallbacks(deferredControlSend)
        deferredControlSendPending = false
        latestTelemetry.set(null)
        socket?.close(1000, "switching to node ota ap")
        socket = null
        connecting = false
                    connected = false
                    waypointNavigationActive = false
                    navigationPaused = false
                    navigationMissionMode = NavigationMissionMode.NONE
                    mainHandler.removeCallbacks(waypointNavigationLoop)
        status = "副板 OTA 模式"
    }

    fun reportNodeWifiFailure(message: String) {
        mainHandler.post {
            nodeWifiStatus = message
            otaStatus = message
            failOta(message)
        }
    }

    private fun updateOtaStage(
        phase: OtaPhase,
        progress: Float,
        message: String,
        active: Boolean = otaActive
    ) {
        otaPhase = phase
        otaProgress = progress.coerceIn(0f, 1f)
        otaStatus = message
        otaActive = active
        appContext.getSharedPreferences("ota_task_v2", Context.MODE_PRIVATE).edit {
            putBoolean("active", active)
            putString("phase", phase.name)
            putString("target", otaActiveTarget)
            putString("version", pendingOtaVersion)
            putString("status", message)
        }
    }

    private fun updateTransferProgress(written: Long, total: Long, base: Float, span: Float) {
        val now = SystemClock.elapsedRealtime()
        val elapsedMs = (now - otaTransferStartedAtMs).coerceAtLeast(1L)
        val speedBytesPerSecond = written * 1000.0 / elapsedMs
        otaTransferredBytes = written
        otaTotalBytes = total
        otaTransferSpeedKbps = (speedBytesPerSecond / 1024.0).toFloat()
        otaEtaSeconds = if (speedBytesPerSecond > 1.0 && total > written)
            ((total - written) / speedBytesPerSecond).toLong() else 0L
        otaProgress = (base + (if (total > 0) written.toFloat() / total else 0f) * span).coerceIn(0f, 1f)
    }

    private fun failOta(message: String) {
        otaActive = false
        otaLastResult = "失败：$message"
        updateOtaStage(OtaPhase.FAILED, otaProgress, message, active = false)
    }

    private fun finishOta(message: String) {
        otaActive = false
        otaLastResult = message
        pendingOtaTarget = ""
        pendingOtaVersion = ""
        updateOtaStage(OtaPhase.COMPLETE, 1f, message, active = false)
    }

    fun loadObsPersistentConfig() {
        if (obsConfigLoaded) return
        obsConfigLoaded = true
        // Direct mode deliberately ignores legacy signer URLs saved by older builds.
        appContext.getSharedPreferences("obs_persistent_config_v1", Context.MODE_PRIVATE).edit {
            remove("manifest_service_url")
        }
        obsManifestUrl = ObsConfig.MANIFEST_SERVICE_URL
        obsCredentialConfigured = ObsCredentialStore(appContext).isConfigured()
        val otaPrefs = appContext.getSharedPreferences("ota_task_v2", Context.MODE_PRIVATE)
        if (otaPrefs.getBoolean("active", false)) {
            otaActiveTarget = otaPrefs.getString("target", "").orEmpty()
            pendingOtaVersion = otaPrefs.getString("version", "").orEmpty()
            otaLastResult = "检测到上次 OTA 未正常结束"
            updateOtaStage(
                OtaPhase.FAILED,
                0f,
                "上次升级被中断，请确认开发板版本后重新执行",
                active = false
            )
        }
    }

    /**
     * Permanent IAM AK/SK, entered once and kept encrypted by AndroidKeyStore
     * (never in source, BuildConfig or the APK). Saving without a token also
     * removes any Security Token left from the earlier temporary-credential flow,
     * which would otherwise be sent with the permanent keys and be rejected.
     */
    fun saveObsCredentials(accessKeyId: String, secretAccessKey: String) {
        // AK/SK never contain whitespace; pasted values often carry a trailing
        // newline or a space inserted by the keyboard.
        val ak = accessKeyId.filterNot(Char::isWhitespace).toCharArray()
        val sk = secretAccessKey.filterNot(Char::isWhitespace).toCharArray()
        val token: CharArray? = null
        try {
            ObsCredentialStore(appContext).save(ak, sk, token)
            // Read back what was written so "saved" is only reported when it is.
            obsCredentialConfigured = ObsCredentialStore(appContext).isConfigured()
            obsTestStatus = if (obsCredentialConfigured) "OBS凭证已由AndroidKeyStore加密保存"
                else "凭证保存失败：加密存储读回校验未通过"
        } catch (e: Exception) {
            obsTestStatus = "凭证保存失败：${e.message ?: e.javaClass.simpleName}"
        } finally {
            ak.fill('\u0000'); sk.fill('\u0000'); token?.fill('\u0000')
        }
    }

    fun clearObsCredentials() {
        ObsCredentialStore(appContext).clear()
        obsCredentialConfigured = false
        obsTestStatus = "OBS凭证已清除"
    }

    fun selectObsDownloadTarget(target: String) {
        if (target == "main" || target == "node") obsDownloadTarget = target
    }

    fun testObsConnectivity() {
        if (obsTestRunning) return
        if (!obsCredentialConfigured && obsManifestUrl.isBlank()) {
            obsTestStatus = "请先在APP内配置OBS凭证"
            return
        }
        obsTestRunning = true
        obsTestStatus = "正在验证签名并读取 OBS 清单…"
        Thread {
            try {
                val objectKey = manifestObjectFor(obsDownloadTarget)
                val testUrl = obsManifestUrl.ifBlank { createObsSignedUrl(objectKey) }
                val startedAtNs = System.nanoTime()
                val request = Request.Builder().url(testUrl).get()
                    .header("Range", "bytes=0-0")
                    .header("Cache-Control", "no-cache")
                    .build()
                otaClient.newCall(request).enqueue(object : Callback {
                    override fun onFailure(call: okhttp3.Call, e: IOException) {
                        mainHandler.post {
                            obsTestRunning = false
                            obsTestStatus = "OBS 连通失败：${e.message ?: e.javaClass.simpleName}"
                        }
                    }

                    override fun onResponse(call: okhttp3.Call, response: Response) {
                        val elapsedMs = (System.nanoTime() - startedAtNs) / 1_000_000L
                        response.use {
                            val message = when (it.code) {
                                200, 206 -> "OBS 签名与网络正常 · HTTP ${it.code} · ${elapsedMs}ms"
                                401, 403 -> "OBS 签名被拒绝 · HTTP ${it.code} · 请检查权限/密钥/手机时间"
                                404 -> "OBS 已连接，但 $objectKey 不存在"
                                else -> "OBS 已响应 · HTTP ${it.code} · ${elapsedMs}ms"
                            }
                            mainHandler.post {
                                obsTestRunning = false
                                obsTestStatus = message
                            }
                        }
                    }
                })
            } catch (e: Exception) {
                mainHandler.post {
                    obsTestRunning = false
                    obsTestStatus = "OBS 签名失败：${e.message ?: e.javaClass.simpleName}"
                }
            }
        }.start()
    }

    private fun manifestObjectFor(target: String): String =
        if (target == "node") ObsConfig.NODE_MANIFEST_OBJECT else ObsConfig.MAIN_MANIFEST_OBJECT

    private fun createObsSignedUrl(objectKey: String): String {
        require(objectKey.isNotBlank() && !objectKey.contains("..")) { "OBS 对象路径无效" }
        check(obsCredentialConfigured) { "APP内未配置OBS凭证" }
        val obsClient = createObsClient()
        return try {
            val signatureRequest = TemporarySignatureRequest(
                HttpMethodEnum.GET,
                ObsConfig.SIGNED_URL_EXPIRES_SECONDS.toLong()
            ).apply {
                bucketName = ObsConfig.BUCKET_NAME
                this.objectKey = objectKey
            }
            obsClient.createTemporarySignature(signatureRequest).signedUrl
        } finally {
            obsClient.close()
        }
    }

    private fun createObsClient(): ObsClient {
        val credentials = ObsCredentialStore(appContext).load()
        return try {
            val ak = String(credentials.accessKeyId)
            val sk = String(credentials.secretAccessKey)
            val token = credentials.securityToken?.let(::String).orEmpty()
            if (token.isBlank()) ObsClient(ak, sk, "https://${ObsConfig.ENDPOINT}")
            else ObsClient(ak, sk, token, "https://${ObsConfig.ENDPOINT}")
        } finally {
            credentials.clear()
        }
    }

    fun cacheLocalFirmware(context: Context, uri: Uri, target: String) {
        otaActiveTarget = target
        updateOtaStage(OtaPhase.VERIFY, .32f, "正在读取并校验本地固件…")
        Thread {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IOException("无法读取文件")
                require(bytes.size >= 4 && bytes[0] == 0xE9.toByte()) { "不是有效的ESP32固件" }
                firmwareTargetMismatch(bytes, target)?.let { reason -> throw IllegalArgumentException(reason) }
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "local.bin"
                val version = Regex("\\d+\\.\\d+\\.\\d+").find(name)?.value
                    ?: "local-${System.currentTimeMillis()}"
                // Never publish automatically: a successful local test flash used to
                // overwrite the cloud manifest every other device downloads from.
                val firmware = CachedFirmware(target, version, bytes, publishAfterFlash = false)
                cachedFirmware = firmware
                cachedFirmwares[target] = firmware
                mainHandler.post {
                    obsDownloadTarget = target
                    cachedFirmwareTarget = target
                    cachedFirmwareVersion = version
                    if (target == "node") nodeCachedVersion = version else mainCachedVersion = version
                    otaTotalBytes = bytes.size.toLong()
                    otaTransferredBytes = bytes.size.toLong()
                    updateOtaStage(OtaPhase.READY, .45f, "已缓存并校验 $name（${bytes.size / 1024} KB）")
                }
            } catch (e: Exception) {
                mainHandler.post { failOta("读取失败：${e.message ?: "未知错误"}") }
            }
        }.start()
    }

    fun downloadObsFirmware() {
        if (!obsCredentialConfigured && obsManifestUrl.isBlank()) {
            otaStatus = "请先在APP内配置OBS凭证"
            return
        }
        otaActiveTarget = obsDownloadTarget
        updateOtaStage(OtaPhase.DOWNLOAD, .08f, "正在读取 OBS 固件清单…")
        Thread {
            try {
                val target = obsDownloadTarget
                val manifestUrl = obsManifestUrl.ifBlank { createObsSignedUrl(manifestObjectFor(target)) }
                downloadObsManifest(manifestUrl, target)
            } catch (e: Exception) {
                mainHandler.post { failOta("OBS签名失败：${e.message ?: e.javaClass.simpleName}") }
            }
        }.start()
    }

    private fun downloadObsManifest(manifestUrl: String, selectedTarget: String) {
        otaClient.newCall(Request.Builder().url(manifestUrl).get().build()).enqueue(object : Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                mainHandler.post { failOta("清单下载失败：${e.message}") }
            }
            override fun onResponse(call: okhttp3.Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val manifest = JSONObject(it.body?.string() ?: throw IOException("清单为空"))
                        val target = manifest.optString("target").lowercase()
                        val version = manifest.optString("version")
                        val suppliedUrl = manifest.optString("url")
                        val objectKey = manifest.optString("object_key")
                        val expectedSha = manifest.optString("sha256").lowercase()
                        require(target == "main" || target == "node") { "target必须为main或node" }
                        require(target == selectedTarget) { "清单target与所选开发板不一致" }
                        require(version.isNotBlank()) { "缺少version" }
                        val firmwareUrl = when {
                            // Only the project bucket: an arbitrary https host in the manifest
                            // would let whoever can edit it point devices anywhere.
                            suppliedUrl.startsWith("https://${ObsConfig.BUCKET_HOST}/") -> suppliedUrl
                            suppliedUrl.isNotBlank() -> error("清单 url 必须位于 ${ObsConfig.BUCKET_HOST}")
                            objectKey.isNotBlank() -> {
                                val requiredPrefix = ObsConfig.firmwarePrefix(target)
                                require(objectKey.startsWith(requiredPrefix) && !objectKey.contains("..")) {
                                    "object_key必须位于$requiredPrefix 目录"
                                }
                                createObsSignedUrl(objectKey)
                            }
                            else -> error("缺少url或object_key")
                        }
                        require(expectedSha.matches(Regex("[0-9a-f]{64}"))) { "缺少有效SHA-256" }
                        mainHandler.post {
                            otaActiveTarget = target
                            pendingOtaVersion = version
                            otaTransferStartedAtMs = SystemClock.elapsedRealtime()
                            updateOtaStage(OtaPhase.DOWNLOAD, .14f, "正在从 OBS 下载 $target v$version…")
                        }
                        downloadFirmwareObject(target, version, firmwareUrl, expectedSha)
                    }
                } catch (e: Exception) {
                    mainHandler.post { failOta("清单无效：${e.message}") }
                }
            }
        })
    }

    private fun downloadFirmwareObject(target: String, version: String, url: String, expectedSha: String) {
        otaClient.newCall(Request.Builder().url(url).get().build()).enqueue(object : Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                mainHandler.post { failOta("固件下载失败：${e.message}") }
            }
            override fun onResponse(call: okhttp3.Call, response: Response) {
                try {
                    response.use {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val body = it.body ?: throw IOException("固件为空")
                        val total = body.contentLength().coerceAtLeast(0L)
                        val output = ByteArrayOutputStream(if (total in 1..Int.MAX_VALUE.toLong()) total.toInt() else 1024 * 1024)
                        body.byteStream().use { input ->
                            val buffer = ByteArray(32 * 1024)
                            var downloaded = 0L
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                downloaded += count
                                mainHandler.post { updateTransferProgress(downloaded, total, .14f, .24f) }
                            }
                        }
                        val bytes = output.toByteArray()
                        require(bytes.size >= 4 && bytes[0] == 0xE9.toByte()) { "不是ESP32固件" }
                        mainHandler.post { updateOtaStage(OtaPhase.VERIFY, .40f, "下载完成，正在执行 SHA-256 校验…") }
                        val actualSha = MessageDigest.getInstance("SHA-256")
                            .digest(bytes).joinToString("") { b -> "%02x".format(b) }
                        require(actualSha == expectedSha) { "SHA-256校验失败" }
                        val firmware = CachedFirmware(target, version, bytes, publishAfterFlash = false)
                        cachedFirmware = firmware
                        cachedFirmwares[target] = firmware
                        mainHandler.post {
                            cachedFirmwareTarget = target
                            cachedFirmwareVersion = version
                            if (target == "node") nodeCachedVersion = version else mainCachedVersion = version
                            updateOtaStage(OtaPhase.READY, .45f, "OBS 固件已校验：$target v$version")
                        }
                    }
                } catch (e: Exception) {
                    mainHandler.post { failOta("固件校验失败：${e.message}") }
                }
            }
        })
    }

    fun uploadCachedFirmwareToObs() {
        val firmwareToPublish = pendingObsPublication ?: cachedFirmware
        if (firmwareToPublish == null) {
            obsUploadStatus = "请先选择一个本地固件"
            return
        }
        publishFirmwareToObs(firmwareToPublish)
    }

    fun retryPendingObsUpload() {
        val pending = pendingObsPublication ?: return
        mainHandler.postDelayed({ publishFirmwareToObs(pending) }, 1500L)
    }

    @Synchronized
    private fun publishFirmwareToObs(firmwareToPublish: CachedFirmware) {
        // Publishing rewrites the manifest every device reads; refuse images that
        // are for another board or whose version could not be identified.
        val rejection = firmwareTargetMismatch(firmwareToPublish.bytes, firmwareToPublish.target)
            ?: if (firmwareToPublish.version.startsWith("local-"))
                "无法从文件名识别版本号（应形如 SmartCarMain-1.7.0.bin），已拒绝发布" else null
        if (rejection != null) {
            pendingObsPublication = null
            mainHandler.post { obsUploadStatus = "OBS 发布已拒绝：$rejection" }
            return
        }
        pendingObsPublication = firmwareToPublish
        if (obsUploadInFlight) return
        if (!obsCredentialConfigured) {
            mainHandler.post { obsUploadStatus = "发布待处理：请配置OBS凭证" }
            return
        }
        obsUploadInFlight = true
        mainHandler.post {
            obsUploadRunning = true
            obsUploadStatus = "正在上传固件到 OBS…"
        }
        Thread {
            var obsClient: ObsClient? = null
            try {
                val safeVersion = firmwareToPublish.version.replace(Regex("[^A-Za-z0-9._-]"), "-")
                val boardName = if (firmwareToPublish.target == "node") "GpsImuNode" else "SmartCarMain"
                val objectKey = "${ObsConfig.firmwarePrefix(firmwareToPublish.target)}$boardName-$safeVersion.bin"
                val sha256 = MessageDigest.getInstance("SHA-256")
                    .digest(firmwareToPublish.bytes)
                    .joinToString("") { b -> "%02x".format(b) }
                val manifestBytes = JSONObject().apply {
                    put("target", firmwareToPublish.target)
                    put("version", firmwareToPublish.version)
                    put("object_key", objectKey)
                    put("sha256", sha256)
                }.toString(2).toByteArray(Charsets.UTF_8)

                val activeClient = createObsClient()
                obsClient = activeClient
                ByteArrayInputStream(firmwareToPublish.bytes).use {
                    activeClient.putObject(ObsConfig.BUCKET_NAME, objectKey, it)
                }
                mainHandler.post { obsUploadStatus = "固件已上传，正在发布清单…" }
                ByteArrayInputStream(manifestBytes).use {
                    activeClient.putObject(
                        ObsConfig.BUCKET_NAME,
                        manifestObjectFor(firmwareToPublish.target),
                        it
                    )
                }
                pendingObsPublication = null
                mainHandler.post {
                    obsUploadRunning = false
                    obsUploadStatus = "OBS 发布成功：$objectKey"
                }
            } catch (e: Exception) {
                mainHandler.post {
                    obsUploadRunning = false
                    obsUploadStatus = "OBS 发布失败，可重试：${e.message ?: e.javaClass.simpleName}"
                }
            } finally {
                try { obsClient?.close() } catch (_: Exception) { }
                obsUploadInFlight = false
            }
        }.start()
    }

    fun flashCachedFirmware() {
        val cached = cachedFirmwares[obsDownloadTarget] ?: cachedFirmware
        if (cached == null) {
            failOta("请先选择本地固件或下载 OBS 固件")
            return
        }
        cachedFirmware = cached
        otaActiveTarget = cached.target
        pendingOtaTarget = cached.target
        pendingOtaVersion = cached.version
        updateOtaStage(OtaPhase.PREFLIGHT, .48f, "正在执行升级前安全检查…")
        if (cached.target != otaNetworkTarget) {
            failOta(if (cached.target == "node")
                "当前为主板通道，请先开启并连接副板 OTA AP" else
                "当前为副板 OTA 通道，请先返回主板 CAR-WIFI")
            return
        }
        if (cached.target == "main" && !connected) {
            otaPreflightStatus = "失败：主板控制链路未连接"
            failOta("升级已阻止，请先连接主板")
            return
        }
        firmwareTargetMismatch(cached.bytes, cached.target)?.let { reason ->
            otaPreflightStatus = "失败：$reason"
            failOta(reason)
            return
        }
        // The firmware flags battery_critical below its pack threshold (9.8 V for
        // the 3S pack); the old fixed 6.5 V gate let a 9 V pack start a flash.
        if (batteryCritical || battery in .1f..6.49f) {
            otaPreflightStatus = "失败：供电电压过低 ${"%.1f".format(battery)} V"
            failOta("升级已阻止，避免写入过程中掉电")
            return
        }
        otaActive = true
        stop()
        otaPreflightStatus = buildString {
            append("通过：控制输出已归零 · ESP32 镜像头有效 · ${firmwareBoardLabel(cached.target)}标记匹配")
            if (battery > 0f) append(" · ${"%.1f".format(battery)} V")
            if (nodeProtocolVersion > 0) append(" · 协议 v$nodeProtocolVersion")
        }
        val baseUrl = if (cached.target == "node") "http://192.168.5.1:8080" else "http://192.168.4.1:8080"
        otaTransferStartedAtMs = SystemClock.elapsedRealtime()
        otaTransferredBytes = 0L
        otaTotalBytes = cached.bytes.size.toLong()
        updateOtaStage(OtaPhase.TRANSFER, .52f, "正在写入 ${cached.target} ${cached.version}，请勿断电…", active = true)
        val firmwareBody = ProgressRequestBody(cached.bytes, "application/octet-stream".toMediaType()) { written, total ->
            mainHandler.post { updateTransferProgress(written, total, .52f, .32f) }
        }
        val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("update", "${cached.target}-${cached.version}.bin", firmwareBody)
            .build()
        val transferClient = if (cached.target == "node") {
            val network = nodeOtaNetwork
            if (network == null) {
                failOta("副板 OTA 网络尚未就绪")
                return
            }
            otaClient.newBuilder().socketFactory(network.socketFactory).build()
        } else otaClient
        fun startUpload(otaAuth: String?) {
        val uploadRequest = Request.Builder().url("$baseUrl/update").post(multipart)
            .apply { if (otaAuth != null) header("X-OTA-Auth", otaAuth) }
            .build()
        transferClient.newCall(uploadRequest)
            .enqueue(object : Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    mainHandler.post { failOta("OTA 上传失败：${e.message}") }
                }
                override fun onResponse(call: okhttp3.Call, response: Response) {
                    response.use {
                        val body = it.body?.string().orEmpty()
                        val successful = it.isSuccessful
                        mainHandler.post {
                            if (successful) {
                                updateOtaStage(OtaPhase.REBOOT, .88f, "写入成功，开发板正在重启…", active = true)
                                mainHandler.postDelayed({
                                    if (otaPhase == OtaPhase.REBOOT) {
                                        updateOtaStage(
                                            OtaPhase.CONFIRM,
                                            .94f,
                                            if (cached.target == "node") "等待返回主板网络并确认副板版本 ${cached.version}" else "等待主板重连并确认版本 ${cached.version}",
                                            active = false
                                        )
                                        ensureConnected()
                                    }
                                }, 6500L)
                            } else {
                                failOta(when {
                                    body.contains("wrong_target") -> "开发板拒绝：这不是${firmwareBoardLabel(cached.target)}固件"
                                    body.contains("unauthorized") -> "主板拒绝：OTA 认证失败，请检查控制密钥"
                                    else -> "升级失败 HTTP ${it.code}: ${body.take(60)}"
                                })
                            }
                        }
                        if (successful && cached.publishAfterFlash) publishFirmwareToObs(cached)
                    }
                }
            })
        }
        if (cached.target != "main") {
            startUpload(null)
            return
        }
        // Main board 1.7.0+ requires a signed single-use challenge when control
        // authentication is enabled; older firmware answers 404 and needs none.
        transferClient.newCall(Request.Builder().url("$baseUrl/ota/challenge").get().build())
            .enqueue(object : Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    mainHandler.post { failOta("OTA 认证握手失败：${e.message}") }
                }
                override fun onResponse(call: okhttp3.Call, response: Response) {
                    val challenge = response.use {
                        if (it.isSuccessful) runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull() else null
                    }
                    mainHandler.post {
                        val nonce = challenge?.optString("nonce").orEmpty()
                        val key = controlSharedKey
                        when {
                            challenge?.optBoolean("required", false) != true -> startUpload(null)
                            key == null || key.isEmpty() || nonce.isBlank() ->
                                failOta("主板要求 OTA 认证，请先在设置中配置控制密钥")
                            else -> startUpload(signControlFrame(OTA_AUTH_CANONICAL, key, nonce))
                        }
                    }
                }
            })
    }
    /**
     * Coalesce high-rate pointer updates so only the newest drive state reaches
     * the vehicle. Without this gate, drag events can build a WebSocket backlog
     * and the firmware appears to replay old steering values as output jitter.
     */
    private fun send(urgent: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { send(urgent) }
            return
        }
        if (urgent) {
            mainHandler.removeCallbacks(deferredControlSend)
            deferredControlSendPending = false
            transmitControlFrame()
            return
        }
        val elapsed = SystemClock.elapsedRealtime() - lastControlFrameAtMs
        val remaining = (50L - elapsed).coerceAtLeast(0L)
        if (remaining == 0L) {
            mainHandler.removeCallbacks(deferredControlSend)
            deferredControlSendPending = false
            transmitControlFrame()
        } else if (!deferredControlSendPending) {
            deferredControlSendPending = true
            mainHandler.postDelayed(deferredControlSend, remaining)
        }
    }

    /**
     * Vehicle-reconfiguring actions share the control frames' session/sequence
     * replay guard and, when the vehicle requires it, the same HMAC signature.
     */
    private fun transmitActionFrame(action: String): Boolean {
        val activeSocket = socket ?: return false
        if (!connected) return false
        val sequence = commandSequence
        val payload = JSONObject().apply {
            put("action", action)
            put("session_id", commandSessionId)
            put("command_seq", sequence)
            val key = controlSharedKey
            if (controlAuthSupported && key != null && key.isNotEmpty() && controlAuthNonce.isNotBlank()) {
                put("auth_alg", "HMAC-SHA256")
                put("auth_hmac", signControlFrame(actionFrameCanonical(action, commandSessionId, sequence), key, controlAuthNonce))
            }
        }.toString()
        val sent = activeSocket.send(payload)
        if (sent) {
            commandSequence = sequence + 1L
            lastControlFrameAtMs = SystemClock.elapsedRealtime()
            recordJsonLinkFrame("TX", "APP", payload)
        }
        return sent
    }

    private fun transmitControlFrame() {
        val activeSocket = socket ?: return
        if (!connected) return
        val sequence = commandSequence
        // Calibration needs the car still: hold drive at zero while the node samples.
        val driveHeld = emergencyStopActive || otaActive || imuCalibration.running ||
            (controlAuthRequired && !controlAuthConfigured)
        val safeVx = if (driveHeld) 0 else vx
        val safeVy = if (driveHeld) 0 else vy
        val safeBuzzer = if (!emergencyStopActive && !otaActive && !(controlAuthRequired && !controlAuthConfigured) && buzzer) 1 else 0
        // The vehicle latches E-STOP itself. A plain emergency_stop=false never
        // releases it; the operator's release is sent explicitly and repeated
        // until telemetry confirms the vehicle latch is clear.
        val estopRelease = !emergencyStopActive && requestedEmergencyStop == false
        val payload = JSONObject().apply {
            put("vx", safeVx)
            put("vy", safeVy)
            put("buzzer", safeBuzzer)
            put("mode", mode)
            put("emergency_stop", emergencyStopActive)
            if (estopRelease) put("estop_release", true)
            put("session_id", commandSessionId)
            put("command_seq", sequence)
            val key = controlSharedKey
            if (controlAuthSupported && key != null && key.isNotEmpty() && controlAuthNonce.isNotBlank()) {
                val canonical = controlFrameCanonical(
                    commandSessionId, sequence, safeVx, safeVy, safeBuzzer, mode,
                    emergencyStopActive, estopRelease
                )
                put("auth_alg", "HMAC-SHA256")
                put("auth_hmac", signControlFrame(canonical, key, controlAuthNonce))
            }
        }.toString()
        if (activeSocket.send(payload)) {
            commandSequence = sequence + 1L
            lastControlFrameAtMs = SystemClock.elapsedRealtime()
            recordJsonLinkFrame("TX", "APP", payload)
        }
    }
    private fun parse(text: String) {
        try {
            val root = JSONObject(text)
            val source = when {
                root.has("lidar") || root.optString("source").contains("node", ignoreCase = true) -> "副板"
                else -> "主板"
            }
            recordJsonLinkFrame("RX", source, text)
            if (root.optString("type") == "imu_cal_ack") {
                imuCalibrationMessage = if (root.optBoolean("accepted", false)) {
                    "副板已接受校准命令：保持车辆静止 3 秒"
                } else {
                    "校准被拒绝：" + ImuCalibrationStatus.failureText(root.optString("error"))
                }
                return
            }
            if (root.optString("type") == "ota_ack") {
                val accepted = root.optBoolean("accepted", false)
                val active = root.optBoolean("active", true)
                otaStatus = when {
                    !accepted && root.optString("error") == "unauthorized" -> "车端拒绝：控制认证失败，请检查控制密钥"
                    !accepted -> "副板拒绝 OTA 命令"
                    active -> "副板 OTA 热点正在启动：${root.optString("ssid", "CAR-NODE-OTA")}"
                    else -> "副板 OTA 热点关闭命令已接收"
                }
                if (accepted && active) {
                    nodeOtaApActive = true
                    nodeWifiStatus = "副板 AP 已开启，正在请求系统连接…"
                    nodeWifiConnectRequest++
                } else if (accepted) {
                    nodeOtaApActive = false
                    nodeWifiStatus = "副板 OTA AP 已关闭"
                }
                return
            }
            root.optJSONObject("control_auth")?.let { auth ->
                controlAuthSupported = auth.optBoolean("supported", controlAuthSupported)
                controlAuthRequired = auth.optBoolean("required", controlAuthRequired)
                controlAuthNonce = auth.optString("nonce", controlAuthNonce).take(128)
                // The per-connection challenge arrives right after onOpen; push a
                // freshly signed neutral frame instead of waiting for the heartbeat.
                if (root.optString("type") == "control_auth") {
                    send(urgent = true)
                    return
                }
            }
            firmware = root.optString("fw", firmware)
            val env = root.optJSONObject("environment")
            val environmentNow = SystemClock.elapsedRealtime()
            if (env != null) lastDhtFrameAtElapsedMs = environmentNow
            battery = env?.optDouble("battery_voltage", battery.toDouble())?.toFloat() ?: battery
            temperature = env?.optDouble("temperature_c", temperature.toDouble())?.toFloat() ?: temperature
            humidity = env?.optDouble("humidity_percent", humidity.toDouble())?.toFloat() ?: humidity
            dhtSensorReportedValid = env?.optBoolean("dht_valid", dhtSensorReportedValid) ?: dhtSensorReportedValid
            dhtErrors = env?.optInt("dht_errors", dhtErrors) ?: dhtErrors
            dhtConsecutiveErrors = env?.optInt("dht_consecutive_errors", dhtConsecutiveErrors) ?: dhtConsecutiveErrors
            val transportAgeMs = if (lastDhtFrameAtElapsedMs > 0L) environmentNow - lastDhtFrameAtElapsedMs else Long.MAX_VALUE
            dhtAgeMs = maxOf(env?.optLong("dht_age_ms", 0L) ?: 0L, transportAgeMs)
            // The main board keeps the last good DHT11 sample valid for 12 s
            // (DHT_STALE_TIMEOUT_MS) and reports dht_valid itself; expire on the
            // same horizon so a short run of failed reads never shows "--" early.
            dhtFreshness = telemetryFreshness(dhtAgeMs, 3_000L, 12_500L)
            dhtValid = dhtSensorReportedValid && dhtFreshness != FreshnessState.EXPIRED
            if (env?.optBoolean("voltage_valid", false) == true) recordSample(batteryHistory, battery)
            val lastValidAtMs = env?.optLong("dht_last_valid_at_ms", 0L) ?: 0L
            if (dhtValid && lastValidAtMs > 0L && lastValidAtMs != lastRecordedDhtAtMs) {
                lastRecordedDhtAtMs = lastValidAtMs
                recordSample(temperatureHistory, temperature)
                recordSample(humidityHistory, humidity)
            }
            val vehicle = root.optJSONObject("vehicle")
            mainEchoSpeed = vehicle?.optInt("speed", mainEchoSpeed) ?: mainEchoSpeed
            mainEchoSteering = vehicle?.optInt("steering", mainEchoSteering) ?: mainEchoSteering
            leftMotor = vehicle?.optInt("vl", leftMotor) ?: leftMotor
            rightMotor = vehicle?.optInt("vr", rightMotor) ?: rightMotor
            mainControlProtocolVersion = vehicle?.optInt(
                "control_protocol_version", mainControlProtocolVersion
            ) ?: mainControlProtocolVersion
            mainCommandValid = vehicle?.optBoolean("command_valid", mainCommandValid) ?: mainCommandValid
            mainCommandSequence = vehicle?.optLong("command_seq", mainCommandSequence) ?: mainCommandSequence
            mainCommandAgeMs = vehicle?.optLong("command_age_ms", mainCommandAgeMs) ?: mainCommandAgeMs
            mainCommandsAccepted = vehicle?.optLong("commands_accepted", mainCommandsAccepted) ?: mainCommandsAccepted
            mainCommandsRejected = vehicle?.optLong("commands_rejected", mainCommandsRejected) ?: mainCommandsRejected
            motorDriverReady = vehicle?.optBoolean("motor_driver_ready", motorDriverReady) ?: motorDriverReady
            motorPwmFrequencyHz = vehicle?.optInt("pwm_frequency_hz", motorPwmFrequencyHz) ?: motorPwmFrequencyHz
            mainLinkFailsafeEnabled = vehicle?.optBoolean(
                "link_failsafe_enabled", mainLinkFailsafeEnabled
            ) ?: mainLinkFailsafeEnabled
            if (vehicle?.has("emergency_stop_latched") == true) {
                val reportedState = vehicle.optBoolean("emergency_stop_latched", emergencyStopActive)
                val requestedState = requestedEmergencyStop
                if (requestedState == null || requestedState == reportedState) {
                    emergencyStopActive = reportedState
                    if (requestedState == reportedState) requestedEmergencyStop = null
                }
            }
            // Numeric PWM follows every fast telemetry frame. Keep chart
            // history at 20 Hz so a 30 Hz stream does not trigger excessive
            // Compose list mutations or shrink the visible time window.
            val motorHistoryNow = SystemClock.elapsedRealtime()
            if (vehicle != null && motorHistoryNow - lastMotorHistoryAtMs >= 50L) {
                lastMotorHistoryAtMs = motorHistoryNow
                recordMotorSample(motor1History, leftMotor)
                recordMotorSample(motor2History, rightMotor)
                recordMotorSample(motor3History, leftMotor)
                recordMotorSample(motor4History, rightMotor)
            }
            val gps = root.optJSONObject("gps")
            val gpsNow = SystemClock.elapsedRealtime()
            if (gps != null) {
                val incomingGpsValid = gps.optBoolean("valid", false)
                val incomingLatitude = gps.optDouble("latitude", Double.NaN)
                val incomingLongitude = gps.optDouble("longitude", Double.NaN)
                gpsValid = incomingGpsValid
                gpsCourseValid = gps.optBoolean("course_valid", false)
                gpsDataFresh = gps.optBoolean("data_fresh", false)
                gpsAltitudeValid = gps.optBoolean("altitude_valid", false)
                gpsAntennaOk = gps.optBoolean("antenna_ok", false)
                gpsErrors = gps.optInt("gps_errors", gpsErrors)
                gpsLinkCrcErrors = gps.optInt("link_crc_errors", gpsLinkCrcErrors)
                if (gpsDataFresh) lastGpsFreshAtElapsedMs = gpsNow
                nodeOnline = gps.optBoolean("node_online", nodeOnline)
                satellites = gps.optInt("satellites", satellites)
                gpsSpeed = gps.optDouble("speed_mps", gpsSpeed.toDouble()).toFloat()
                altitude = gps.optDouble("altitude_m", altitude.toDouble()).toFloat()
                if (incomingGpsValid && incomingLatitude.isFinite() && incomingLongitude.isFinite() &&
                    incomingLatitude != 0.0 && incomingLongitude != 0.0) {
                    val sampleTime = System.currentTimeMillis()
                    val acceptSample = if (latitude == 0.0 || longitude == 0.0 || lastVehiclePositionUpdateMs == 0L) {
                        true
                    } else {
                        val elapsedSeconds = ((sampleTime - lastVehiclePositionUpdateMs).coerceAtLeast(1L) / 1000.0).coerceAtLeast(.05)
                        val jumpMeters = navigationDistanceMeters(
                            NavigationPoint(latitude, longitude, altitude, 0L),
                            NavigationPoint(incomingLatitude, incomingLongitude, altitude, 0L)
                        )
                        val allowedJump = maxOf(25f, gpsSpeed * elapsedSeconds.toFloat() * 3f + 10f)
                        jumpMeters <= allowedJump || elapsedSeconds >= 10.0
                    }
                    if (acceptSample) {
                        val alpha = if (gpsSpeed < 1f) .18 else .55
                        latitude = if (latitude == 0.0) incomingLatitude else latitude + (incomingLatitude - latitude) * alpha
                        longitude = if (longitude == 0.0) incomingLongitude else longitude + (incomingLongitude - longitude) * alpha
                        lastVehiclePositionUpdateMs = sampleTime
                    } else {
                        gpsRejectedJumps++
                    }
                }
            }
            gpsDataAgeMs = if (lastGpsFreshAtElapsedMs > 0L) gpsNow - lastGpsFreshAtElapsedMs else Long.MAX_VALUE
            gpsQualityScore = if (!gpsValid) 0 else (
                35 + (if (gpsDataFresh) 20 else 0) +
                    when { satellites >= 10 -> 25; satellites >= 6 -> 18; satellites >= 4 -> 10; else -> 3 } +
                    (if (gpsAntennaOk) 10 else 0) + (if (gpsCourseValid) 10 else 0)
                ).coerceIn(0, 100)
            gpsQualityLabel = when {
                !gpsValid -> "无定位"
                !gpsDataFresh || gpsDataAgeMs > 2500L -> "数据超时"
                gpsQualityScore >= 85 -> "优秀"
                gpsQualityScore >= 65 -> "可用"
                else -> "较差"
            }
            recordTrackSample()
            val imu = root.optJSONObject("imu")
            roll = imu?.optDouble("roll", roll.toDouble())?.toFloat() ?: roll
            pitch = imu?.optDouble("pitch", pitch.toDouble())?.toFloat() ?: pitch
            imuYaw = imu?.optDouble("yaw", imuYaw.toDouble())?.toFloat() ?: imuYaw
            yawRate = imu?.optDouble("yaw_rate", yawRate.toDouble())?.toFloat() ?: yawRate
            val imuValid = imu?.optBoolean("valid", false) ?: (headingSource == "MPU6050")
            if (imu != null) integrateRadarEgoYaw(yawRate, imuValid)
            val yawReferenced = imuValid && imu?.optBoolean("yaw_referenced", false) == true
            imu?.optJSONObject("cal")?.let { updateImuCalibration(it) }
            val navigation = root.optJSONObject("navigation")
            when {
                gpsCourseValid && gpsDataFresh && gpsDataAgeMs <= 2500L -> {
                    heading = gps?.optDouble("course_deg", heading.toDouble())?.toFloat() ?: heading
                    headingSource = "GPS"
                    headingReferenced = true
                }
                yawReferenced -> {
                    heading = imuYaw
                    headingSource = "MPU6050"
                    headingReferenced = true
                }
                imuValid -> {
                    // Boot-relative yaw: fine for the attitude display, not for steering.
                    heading = imuYaw
                    headingSource = "IMU相对"
                    headingReferenced = false
                }
                navigation?.optBoolean("heading_valid", false) == true -> {
                    heading = navigation.optDouble("heading_deg", heading.toDouble()).toFloat()
                    headingSource = navigation.optString("heading_source", headingSource)
                    headingReferenced = headingSource == "GPS"
                }
                imu != null -> headingReferenced = false
            }
            val system = root.optJSONObject("system")
            mainUptimeMs = system?.optLong("uptime_ms", mainUptimeMs) ?: mainUptimeMs
            mainHeapSize = system?.optInt("heap_size_bytes", mainHeapSize) ?: mainHeapSize
            mainFreeHeap = system?.optInt("free_heap_bytes", mainFreeHeap) ?: mainFreeHeap
            mainMinFreeHeap = system?.optInt("min_free_heap_bytes", mainMinFreeHeap) ?: mainMinFreeHeap
            wifiClients = system?.optInt("wifi_clients", wifiClients) ?: wifiClients
            system?.let { trackMainBoardReset(it.optInt("reset_reason", -1), it.optLong("uptime_ms", -1L)) }
            batteryCritical = system?.optBoolean("battery_critical", batteryCritical) ?: batteryCritical
            val link = root.optJSONObject("link")
            nodeProtocolVersion = link?.optInt("protocol_version", nodeProtocolVersion) ?: nodeProtocolVersion
            nodeFirmware = link?.optString("node_fw", nodeFirmware) ?: nodeFirmware
            nodeOtaApActive = link?.optBoolean("node_ota_ap", nodeOtaApActive) ?: nodeOtaApActive
            nodeOnline = link?.optBoolean("node_online", nodeOnline) ?: nodeOnline
            nodeLinkAgeMs = link?.optLong("age_ms", nodeLinkAgeMs) ?: nodeLinkAgeMs
            nodeFrames = link?.optLong("frames_ok", nodeFrames) ?: nodeFrames
            nodeCrcErrors = link?.optLong("crc_errors", nodeCrcErrors) ?: nodeCrcErrors
            nodeSequence = link?.optLong("sequence", nodeSequence) ?: nodeSequence
            nodeUptimeMs = link?.optLong("node_uptime_ms", nodeUptimeMs) ?: nodeUptimeMs
            nodeHeapSize = link?.optInt("node_heap_size_bytes", nodeHeapSize) ?: nodeHeapSize
            nodeFreeHeap = link?.optInt("node_free_heap_bytes", nodeFreeHeap) ?: nodeFreeHeap
            nodeMinFreeHeap = link?.optInt("node_min_free_heap_bytes", nodeMinFreeHeap) ?: nodeMinFreeHeap
            if (otaPhase == OtaPhase.CONFIRM && pendingOtaVersion.isNotBlank() &&
                !pendingOtaVersion.startsWith("local-")) {
                val reportedVersion = if (pendingOtaTarget == "node") nodeFirmware else firmware
                if (reportedVersion == pendingOtaVersion) {
                    finishOta("${if (pendingOtaTarget == "node") "副板" else "主板"}版本 $reportedVersion 已确认，升级完成")
                }
            }
            parseLd14Payload(root)
            captureTelemetryMonitoring()
        } catch (error: Exception) {
            // A malformed or unexpected frame used to vanish silently, leaving
            // vehicle state stale with no trace. Count it and log (rate limited).
            telemetryParseErrors++
            val now = SystemClock.elapsedRealtime()
            if (now - lastParseErrorLogAtMs >= 5_000L) {
                lastParseErrorLogAtMs = now
                appendDiagnosticLog("WARN", "协议", "遥测解析失败 ×$telemetryParseErrors：${error.javaClass.simpleName} ${error.message.orEmpty().take(48)}")
            }
        }
    }

    /**
     * The main board restarting is otherwise invisible: telemetry just resumes.
     * Detect it from uptime going backwards (or a first frame after a fresh boot)
     * and log why it reset, so brownouts and watchdog/crash loops show up on the phone.
     */
    private fun trackMainBoardReset(reason: Int, uptimeMs: Long) {
        if (reason >= 0) mainResetReason = reason
        if (uptimeMs < 0) return
        val rebooted = (lastReportedMainUptimeMs >= 0 && uptimeMs + 2_000L < lastReportedMainUptimeMs) ||
            (lastReportedMainUptimeMs < 0 && uptimeMs < 15_000L && reason !in setOf(-1, 1))
        lastReportedMainUptimeMs = uptimeMs
        if (!rebooted) return
        val severity = if (reason in setOf(1, 3)) "WARN" else "ERROR"
        appendDiagnosticLog(severity, "主板", "主板发生重启 · 原因：${espResetReasonLabel(reason)}")
    }

    private fun captureTelemetryMonitoring() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTelemetryMonitorSampleAtMs < 500L) return
        lastTelemetryMonitorSampleAtMs = now
        val mainHeapPercent = if (mainHeapSize > 0) mainFreeHeap * 100f / mainHeapSize else 0f
        val nodeHeapPercent = if (nodeHeapSize > 0) nodeFreeHeap * 100f / nodeHeapSize else 0f
        val previousCrcTotal = lastPerformanceCrcErrorTotal
        val crcErrorDelta = if (previousCrcTotal != null && nodeCrcErrors >= previousCrcTotal) {
            nodeCrcErrors - previousCrcTotal
        } else {
            0L
        }
        lastPerformanceCrcErrorTotal = nodeCrcErrors
        performanceHistory.add(
            PerformanceHistorySample(
                timestampMs = System.currentTimeMillis(),
                mainHeapPercent = mainHeapPercent.coerceIn(0f, 100f),
                nodeHeapPercent = nodeHeapPercent.coerceIn(0f, 100f),
                mainHeapValid = mainHeapSize > 0,
                nodeHeapValid = nodeHeapSize > 0,
                linkAgeMs = nodeLinkAgeMs,
                rxKbps = jsonRxRateKbps,
                txKbps = jsonTxRateKbps,
                crcErrorDelta = crcErrorDelta,
                crcErrorTotal = nodeCrcErrors
            )
        )
        while (performanceHistory.size > 120) performanceHistory.removeAt(0)

        if (telemetryRecording) {
            telemetryLogSamples.add(
                TelemetryLogSample(
                    timestampMs = System.currentTimeMillis(),
                    batteryV = battery,
                    temperatureC = temperature,
                    humidityPercent = humidity,
                    leftPwm = leftMotor,
                    rightPwm = rightMotor,
                    latitude = latitude,
                    longitude = longitude,
                    headingDeg = heading,
                    mainFreeHeap = mainFreeHeap,
                    nodeFreeHeap = nodeFreeHeap,
                    nodeLinkAgeMs = nodeLinkAgeMs,
                    radarPoints = radarPointCount
                )
            )
            if (telemetryLogSamples.size > 20_000) telemetryLogSamples.removeAt(0)
            telemetryRecordingStatus = "正在录制 · ${telemetryLogSamples.size} 条"
        }

        updateDiagnosticCondition("node_offline", connected && !nodeOnline, "WARN", "副板", "板间链路离线或遥测超时")
        updateDiagnosticCondition("motor_driver", connected && mainControlProtocolVersion >= 2 && !motorDriverReady, "ERROR", "主板", "PWM 驱动初始化状态异常")
        updateDiagnosticCondition("dht", dhtConsecutiveErrors >= 3, "WARN", "DHT11", "连续读取失败 $dhtConsecutiveErrors 次")
        updateDiagnosticCondition("main_heap", mainHeapSize > 0 && mainHeapPercent < 15f, "ERROR", "主板", "剩余堆内存低于 15%")
        updateDiagnosticCondition("node_heap", nodeHeapSize > 0 && nodeHeapPercent < 15f, "ERROR", "副板", "剩余堆内存低于 15%")
        updateDiagnosticCondition("link_latency", nodeOnline && nodeLinkAgeMs > 500L, "WARN", "板间链路", "链路延迟超过 500 ms")
        updateDiagnosticCondition("radar_crc", radarPacketErrors > 0, "WARN", "LD14", "雷达数据包错误累计 $radarPacketErrors")
    }

    private fun updateDiagnosticCondition(key: String, active: Boolean, severity: String, source: String, message: String) {
        val wasActive = activeDiagnosticStates[key] == true
        if (active && !wasActive) appendDiagnosticLog(severity, source, message)
        if (!active && wasActive) appendDiagnosticLog("INFO", source, "状态已恢复")
        activeDiagnosticStates[key] = active
    }

    private fun appendDiagnosticLog(severity: String, source: String, message: String) {
        diagnosticLogs.add(
            0,
            DiagnosticLogEntry(
                sequence = ++diagnosticSequence,
                timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date()),
                severity = severity,
                source = source,
                message = message
            )
        )
        while (diagnosticLogs.size > 100) diagnosticLogs.removeAt(diagnosticLogs.lastIndex)
    }

    fun clearDiagnosticLogs() {
        diagnosticLogs.clear()
        appendDiagnosticLog("INFO", "APP", "诊断日志已清空")
    }

    fun toggleTelemetryRecording(context: Context) {
        if (telemetryRecording) {
            telemetryRecording = false
            telemetryRecordingStatus = "录制完成 · ${telemetryLogSamples.size} 条"
            appendDiagnosticLog("INFO", "记录器", "遥测录制结束，共 ${telemetryLogSamples.size} 条")
            exportTelemetry(context)
        } else {
            telemetryLogSamples.clear()
            telemetryRecordingStartedAtMs = System.currentTimeMillis()
            telemetryRecording = true
            telemetryRecordingStatus = "正在录制 · 0 条"
            appendDiagnosticLog("INFO", "记录器", "遥测录制已启动")
        }
    }

    fun exportTelemetry(context: Context) {
        val snapshot = telemetryLogSamples.toList()
        if (snapshot.isEmpty()) {
            telemetryRecordingStatus = "暂无遥测数据可导出"
            return
        }
        telemetryRecordingStatus = "正在导出 CSV / JSON…"
        telemetryIoExecutor.execute {
            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val baseName = "neon_telemetry_$stamp"
                val csv = buildString {
                    appendLine("timestamp_ms,battery_v,temperature_c,humidity_percent,left_pwm,right_pwm,latitude,longitude,heading_deg,main_free_heap,node_free_heap,node_link_age_ms,radar_points")
                    snapshot.forEach { sample ->
                        appendLine(listOf(sample.timestampMs, sample.batteryV, sample.temperatureC, sample.humidityPercent, sample.leftPwm, sample.rightPwm, sample.latitude, sample.longitude, sample.headingDeg, sample.mainFreeHeap, sample.nodeFreeHeap, sample.nodeLinkAgeMs, sample.radarPoints).joinToString(","))
                    }
                }
                val json = JSONArray().apply {
                    snapshot.forEach { sample ->
                        put(JSONObject().apply {
                            put("timestamp_ms", sample.timestampMs)
                            put("battery_v", sample.batteryV)
                            put("temperature_c", sample.temperatureC)
                            put("humidity_percent", sample.humidityPercent)
                            put("left_pwm", sample.leftPwm)
                            put("right_pwm", sample.rightPwm)
                            put("latitude", sample.latitude)
                            put("longitude", sample.longitude)
                            put("heading_deg", sample.headingDeg)
                            put("main_free_heap", sample.mainFreeHeap)
                            put("node_free_heap", sample.nodeFreeHeap)
                            put("node_link_age_ms", sample.nodeLinkAgeMs)
                            put("radar_points", sample.radarPoints)
                        })
                    }
                }.toString(2)
                writeTelemetryDownload(context, "$baseName.csv", "text/csv", csv)
                writeTelemetryDownload(context, "$baseName.json", "application/json", json)
                mainHandler.post {
                    lastTelemetryExportName = baseName
                    telemetryRecordingStatus = "已导出 Downloads/NeonDominion · ${snapshot.size} 条"
                    appendDiagnosticLog("INFO", "记录器", "CSV/JSON 导出完成：$baseName")
                }
            } catch (e: Exception) {
                mainHandler.post {
                    telemetryRecordingStatus = "导出失败：${e.message ?: e.javaClass.simpleName}"
                    appendDiagnosticLog("ERROR", "记录器", telemetryRecordingStatus)
                }
            }
        }
    }

    private fun writeTelemetryDownload(context: Context, fileName: String, mimeType: String, content: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NeonDominion")
            }
            val uri = requireNotNull(context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
            context.contentResolver.openOutputStream(uri, "w")!!.bufferedWriter().use { it.write(content) }
        } else {
            val directory = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "NeonDominion").apply { mkdirs() }
            File(directory, fileName).writeText(content)
        }
    }

    private fun recordJsonLinkFrame(direction: String, source: String, rawPayload: String) {
        val now = SystemClock.elapsedRealtime()
        val byteCount = rawPayload.toByteArray(Charsets.UTF_8).size
        if (direction == "RX") {
            jsonRxBytes += byteCount
            if (lastJsonRxAtMs > 0L) {
                val instant = byteCount * 1000f / (now - lastJsonRxAtMs).coerceAtLeast(1L) / 1024f
                jsonRxRateKbps = if (jsonRxRateKbps <= 0f) instant else jsonRxRateKbps * .72f + instant * .28f
            }
            lastJsonRxAtMs = now
        } else {
            jsonTxBytes += byteCount
            if (lastJsonTxAtMs > 0L) {
                val instant = byteCount * 1000f / (now - lastJsonTxAtMs).coerceAtLeast(1L) / 1024f
                jsonTxRateKbps = if (jsonTxRateKbps <= 0f) instant else jsonTxRateKbps * .72f + instant * .28f
            }
            lastJsonTxAtMs = now
        }
        jsonLastFrameAgeMs = 0L
        // Keep the visible terminal responsive without making high-rate telemetry
        // recompose the whole right column for every incoming LiDAR packet.
        if (direction == "RX" && now - lastJsonFrameAtMs < 90L) return
        lastJsonFrameAtMs = now
        val compactPayload = rawPayload.replace(Regex("\\s+"), " ").let {
            if (it.length > 150) it.take(147) + "…" else it
        }
        jsonLinkSequence++
        jsonLinkFrames.add(
            0,
            JsonLinkFrame(
                jsonLinkSequence,
                jsonTimestampFormat.format(Date()),
                direction,
                source,
                compactPayload
            )
        )
        while (jsonLinkFrames.size > 12) jsonLinkFrames.removeAt(jsonLinkFrames.lastIndex)
    }

    fun currentJsonLinkAgeMs(): Long =
        if (lastJsonFrameAtMs <= 0L) Long.MAX_VALUE else (SystemClock.elapsedRealtime() - lastJsonFrameAtMs).coerceAtLeast(0L)

    private fun parseLd14Payload(root: JSONObject) {
        val lidar = root.optJSONObject("lidar") ?: return
        val points = lidar.optJSONArray("points")
        radarPointCount = points?.length() ?: 0
        radarFrameId = lidar.optLong("frame_id", radarFrameId)
        radarFrameAgeMs = lidar.optLong("age_ms", 0L)
        radarFrequencyHz = lidar.optDouble("frequency_hz", radarFrequencyHz.toDouble()).toFloat()
        radarSpeedDps = lidar.optDouble("speed_dps", radarSpeedDps.toDouble()).toFloat()
        radarPacketErrors = lidar.optInt("packet_errors", radarPacketErrors)
        radarConnected = lidar.optBoolean("connected", radarPointCount > 0)
        lastLidarFrameAtElapsedMs = SystemClock.elapsedRealtime()
        if (points != null) {
            val decoded = ArrayList<RadarPointSample>(points.length().coerceAtMost(1440))
            for (index in 0 until points.length().coerceAtMost(1440)) {
                val tuple = points.optJSONArray(index)
                val item = points.optJSONObject(index)
                val angle = tuple?.optDouble(0, Double.NaN)
                    ?: item?.optDouble("angle_deg", Double.NaN) ?: Double.NaN
                val distance = tuple?.optDouble(1, Double.NaN)
                    ?: item?.optDouble("distance_mm", Double.NaN) ?: Double.NaN
                val confidence = tuple?.optInt(2, 0)
                    ?: item?.optInt("confidence", 0) ?: 0
                if (angle.isFinite() && distance.isFinite() && distance > 0.0) {
                    decoded += RadarPointSample(angle.toFloat(), distance.toFloat(), confidence.coerceIn(0, 255))
                }
            }
            radarPoints.clear()
            radarPoints.addAll(decoded)
            updateObstacleAvoidanceFromRadar(decoded)
            acceptRadarFrameForInference(decoded)
        }
        if (!radarCaptureEnabled || points == null || points.length() == 0) return

        // Persist only LD14 data. No GPS, MPU6050, motor, or vehicle-state fields are copied.
        val captureLine = JSONObject().apply {
            put("schema", "ld14.pointcloud.v2")
            // Cumulative IMU yaw (deg, clockwise) at this frame, so offline
            // training can apply the same rotation compensation as inference.
            put("ego_yaw_deg", radarEgoYawDeg.toDouble())
            put("captured_at_ms", System.currentTimeMillis())
            put("frame_id", lidar.optLong("frame_id", radarFrameId))
            put("timestamp_ms", lidar.optLong("timestamp_ms", 0L))
            put("speed_dps", lidar.optDouble("speed_dps", 0.0))
            put("frequency_hz", lidar.optDouble("frequency_hz", 0.0))
            put("points", points)
        }.toString() + "\n"
        val pointTotal = points.length().toLong()
        val byteTotal = captureLine.toByteArray(Charsets.UTF_8).size.toLong()
        radarCaptureExecutor.execute {
            try {
                radarCaptureWriter?.apply {
                    write(captureLine)
                    flush()
                } ?: return@execute
                mainHandler.post {
                    radarCaptureFrames++
                    radarCapturePoints += pointTotal
                    radarCaptureBytes += byteTotal
                    radarCaptureStatus = "正在采集真实 LD14 点云"
                    if (radarCaptureFrames % 25L == 0L) persistRadarAiState()
                }
            } catch (e: Exception) {
                mainHandler.post {
                    radarCaptureEnabled = false
                    radarCaptureStatus = "写入失败：${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
    }
    private fun recordSample(history: MutableList<Float>, value: Float) {
        if (!value.isFinite()) return
        history.add(value)
        if (history.size > 80) history.removeAt(0)
    }
    private fun recordMotorSample(history: MutableList<Int>, value: Int) {
        history.add(value.coerceIn(-100, 100))
        if (history.size > 100) history.removeAt(0)
    }
    override fun onCleared() {
        connectionRequested = false
        stopPhoneLocation()
        connectionGeneration++
        waypointNavigationActive = false
        navigationPaused = false
        navigationMissionMode = NavigationMissionMode.NONE
        trackPlaybackActive = false
        mainHandler.removeCallbacksAndMessages(null)
        deferredControlSendPending = false
        latestTelemetry.set(null)
        socket?.close(1000, "closed")
        try { radarCaptureWriter?.flush(); radarCaptureWriter?.close() } catch (_: Exception) { }
        radarCaptureExecutor.shutdown()
        telemetryIoExecutor.shutdown()
        controlSharedKey?.fill('\u0000')
        controlSharedKey = null
        client.dispatcher.executorService.shutdown()
    }
}

private fun navigationDistanceMeters(a: NavigationPoint, b: NavigationPoint): Float {
    val earthRadiusM = 6_371_000.0
    val lat1 = Math.toRadians(a.latitude)
    val lat2 = Math.toRadians(b.latitude)
    val deltaLat = lat2 - lat1
    val deltaLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(deltaLat / 2.0) * sin(deltaLat / 2.0) +
        cos(lat1) * cos(lat2) * sin(deltaLon / 2.0) * sin(deltaLon / 2.0)
    return (earthRadiusM * 2.0 * atan2(sqrt(h), sqrt(1.0 - h))).toFloat()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SmartCarApp() }
    }
}

@Composable
fun SmartCarApp(vm: TelemetryViewModel = viewModel()) {
    var showSettings by remember { mutableStateOf(false) }
    var showRadarAi by remember { mutableStateOf(false) }
    var showActionProgrammer by remember { mutableStateOf(false) }
    var showOta by remember { mutableStateOf(false) }
    var showVoltage by remember { mutableStateOf(false) }
    var showClimate by remember { mutableStateOf(false) }
    var navigationSection by remember { mutableStateOf<NavigationSection?>(null) }
    var showBootSequence by remember { mutableStateOf(true) }
    // The cockpit is composed only once the boot sequence holds still (onWarmUp),
    // so its large first composition never stalls a moving boot animation.
    var cockpitComposed by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val wifiRssi = rememberWifiRssi()
    LaunchedEffect(Unit) {
        SecureSecretStore(context.applicationContext).purgeRetiredAppUpdateCredential()
        context.applicationContext.getSharedPreferences("app_update_v1", Context.MODE_PRIVATE).edit { clear() }
        vm.restoreRadarAiState(context)
        vm.restoreNavigationState()
        vm.loadObstacleAvoidanceSettings()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            vm.startPhoneLocation(context)
        }
        vm.ensureConnected()
        // BootSequence decides when it ends (unit self-tests on live telemetry, tap to skip).
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                vm.handleAppBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // The cockpit is a fixed-geometry landscape HUD: every panel, row and tile
    // has a dp height. An enlarged system font size (often 1.2–1.3x on phones)
    // grows the text but not those boxes, which clips and overlaps labels. Cap
    // the font scale at 1.0 for this screen; the smallest literal sizes were
    // raised instead so text stays readable without depending on system zoom.
    val systemDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(systemDensity.density, systemDensity.fontScale.coerceAtMost(1f))
    ) {
    NdTheme { Surface(Modifier.fillMaxSize(), color = NdColors.Bg) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (cockpitComposed) BoxWithConstraints(Modifier.fillMaxSize()) {
            val compactLayout = maxWidth < 900.dp || maxHeight < 430.dp
            val outerPadding = if (compactLayout) 4.dp else 6.dp
            val panelGap = if (compactLayout) 4.dp else 6.dp
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF02040A), Color(0xFF08111E), Color(0xFF03050A))))) {
                CockpitGridBackdrop(Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().padding(outerPadding)) {
                VehicleStatusBar(vm, wifiRssi, compactLayout, onSettings = { showSettings = true }, onAi = { showRadarAi = true }, onProgrammer = { showActionProgrammer = true }, onWaypoints = { navigationSection = NavigationSection.WAYPOINTS }, onTrack = { navigationSection = NavigationSection.TRACK }, onVoltage = { showVoltage = true }, onClimate = { showClimate = true })
                Row(Modifier.fillMaxSize().padding(top = panelGap), horizontalArrangement = Arrangement.spacedBy(panelGap)) {
                    val controlWeight = if (compactLayout) .30f else .285f
                    val missionWeight = if (compactLayout) .41f else .43f
                    val telemetryWeight = 1f - controlWeight - missionWeight
                    ControlPanel(vm, Modifier.weight(controlWeight).fillMaxHeight())
                    InstrumentPanel(vm, Modifier.weight(missionWeight).fillMaxHeight())
                    TelemetryPanel(vm, Modifier.weight(telemetryWeight).fillMaxHeight())
                }
            }
            }
        }
        if (showSettings) SettingsDialog(vm, onOpenOta = {
            showSettings = false
            showOta = true
        }) { showSettings = false }
        if (showOta) OtaDialog(vm) { showOta = false }
        if (showVoltage) VoltageDialog(vm) { showVoltage = false }
        if (showClimate) ClimateDialog(vm) { showClimate = false }
        if (showRadarAi) RadarAiDialog(vm) { showRadarAi = false }
        if (showActionProgrammer) ActionProgrammerDialog(vm) { showActionProgrammer = false }
        navigationSection?.let { section ->
            NavigationWorkspaceDialog(vm, section) { navigationSection = null }
        }
        if (showBootSequence) {
            BootSequenceHost(
                vm = vm,
                wifiRssi = wifiRssi,
                onWarmUp = { cockpitComposed = true },
            ) {
                cockpitComposed = true
                showBootSequence = false
            }
        }
        }
    } }
    }
}

/**
 * Reads the live telemetry the boot self-test needs in its own scope, so telemetry
 * ticks during boot recompose only this host, not the whole app.
 */
@Composable
private fun BootSequenceHost(vm: TelemetryViewModel, wifiRssi: Int, onWarmUp: () -> Unit, onFinished: () -> Unit) {
    BootSequence(
        units = bootUnits(vm, wifiRssi),
        versionName = BuildConfig.VERSION_NAME,
        onWarmUp = onWarmUp,
        onFinished = onFinished,
    )
}

/**
 * Maps telemetry to the nine boot self-test units. A unit stays PENDING until its
 * answer is really known: everything on the main board waits for the first status
 * frame (firmware version present), so a slow connect never shows a false FAIL.
 */
private fun bootUnits(vm: TelemetryViewModel, wifiRssi: Int): List<BootUnit> {
    val pending = BootUnitStatus.PENDING to ""
    val statusSeen = vm.connected && vm.firmware != "--"
    fun volts(v: Float) = String.format(Locale.US, "%.1f V", v)
    val wlan = when {
        wifiRssi <= -100 -> pending
        wifiRssi < -78 -> BootUnitStatus.WARN to "信号弱 $wifiRssi dBm"
        else -> BootUnitStatus.OK to "$wifiRssi dBm"
    }
    val main = if (statusSeen) BootUnitStatus.OK to "FW ${vm.firmware}" else pending
    val auth = when {
        !statusSeen -> pending
        vm.controlAuthRequired && !vm.controlAuthConfigured -> BootUnitStatus.FAIL to "缺少控制密钥"
        vm.controlAuthSupported && vm.controlAuthConfigured -> BootUnitStatus.OK to "HMAC 已就绪"
        else -> BootUnitStatus.WARN to "未启用鉴权"
    }
    val drive = when {
        !statusSeen -> pending
        !vm.motorDriverReady -> BootUnitStatus.FAIL to "驱动未就绪"
        vm.motorPwmFrequencyHz > 0 -> BootUnitStatus.OK to String.format(Locale.US, "PWM %.1f kHz", vm.motorPwmFrequencyHz / 1000f)
        else -> BootUnitStatus.OK to "驱动就绪"
    }
    val power = when {
        !statusSeen -> pending
        vm.battery <= .1f -> BootUnitStatus.WARN to "无电压读数"
        vm.batteryCritical -> BootUnitStatus.FAIL to "${volts(vm.battery)} 低电"
        else -> BootUnitStatus.OK to volts(vm.battery)
    }
    val env = when {
        !statusSeen -> pending
        vm.dhtValid -> BootUnitStatus.OK to String.format(Locale.US, "%.0f°C · %.0f%%", vm.temperature, vm.humidity)
        else -> BootUnitStatus.WARN to "无读数"
    }
    val node = when {
        !statusSeen -> pending
        vm.nodeOnline -> BootUnitStatus.OK to (if (vm.nodeFirmware != "--") "FW ${vm.nodeFirmware}" else "在线")
        else -> BootUnitStatus.FAIL to "副板离线"
    }
    val gnss = when {
        !statusSeen -> pending
        !vm.nodeOnline -> BootUnitStatus.WARN to "随副板离线"
        vm.gpsValid -> BootUnitStatus.OK to "${vm.satellites} 颗 · 已定位"
        else -> BootUnitStatus.WARN to "搜星中 ${vm.satellites} 颗"
    }
    val lidar = when {
        vm.radarConnected && vm.radarFrequencyHz > 0f -> BootUnitStatus.OK to String.format(Locale.US, "%.1f Hz", vm.radarFrequencyHz)
        vm.radarConnected -> BootUnitStatus.OK to "在线"
        else -> pending
    }
    // Quantised so a drifting heading/temperature does not recompose the boot screen every tick.
    val headingGauge = ((vm.heading / 15f).roundToInt() * 15f % 360f) / 360f
    return listOf(
        BootUnit(BootUnitKind.WLAN, "U01 WLAN", "无线链路", wlan.first, wlan.second,
            BootUnitStatus.FAIL, "未连接车载 Wi-Fi", ((wifiRssi + 100) / 60f).coerceIn(0f, 1f)),
        BootUnit(BootUnitKind.MAIN, "U02 MCU", "主控板", main.first, main.second, BootUnitStatus.FAIL, "未响应"),
        BootUnit(BootUnitKind.AUTH, "U03 AUTH", "控制鉴权", auth.first, auth.second),
        BootUnit(BootUnitKind.DRIVE, "U04 DRIVE", "电机驱动", drive.first, drive.second),
        BootUnit(BootUnitKind.POWER, "U05 POWER", "电源", power.first, power.second,
            gauge = (((vm.battery - 9.9f) / 2.7f) * 4f).roundToInt().coerceIn(1, 4) / 4f),
        BootUnit(BootUnitKind.ENV, "U06 ENV", "温湿度", env.first, env.second,
            gauge = (((vm.temperature + 10f) / 50f) * 10f).roundToInt().coerceIn(1, 10) / 10f),
        BootUnit(BootUnitKind.NODE, "U07 NODE", "副板", node.first, node.second, gauge = headingGauge),
        BootUnit(BootUnitKind.GNSS, "U08 GNSS", "卫星定位", gnss.first, gnss.second),
        BootUnit(BootUnitKind.LIDAR, "U09 LIDAR", "激光雷达", lidar.first, lidar.second, timeoutDetail = "无雷达数据"),
    )
}

@Composable
private fun CockpitGridBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val minor = 24.dp.toPx()
        val major = minor * 4f
        var x = 0f
        while (x <= size.width) {
            val isMajor = kotlin.math.abs((x / major).roundToInt() * major - x) < 1f
            drawLine(Cyan.copy(alpha = if (isMajor) .035f else .014f), Offset(x, 0f), Offset(x, size.height), 1f)
            x += minor
        }
        var y = 0f
        while (y <= size.height) {
            val isMajor = kotlin.math.abs((y / major).roundToInt() * major - y) < 1f
            drawLine(Cyan.copy(alpha = if (isMajor) .035f else .014f), Offset(0f, y), Offset(size.width, y), 1f)
            y += minor
        }
        drawCircle(Pink.copy(alpha = .025f), size.minDimension * .48f, Offset(size.width * .18f, size.height * .72f))
        drawCircle(Cyan.copy(alpha = .025f), size.minDimension * .62f, Offset(size.width * .58f, size.height * .52f))
    }
}

@Composable
private fun CyberPanelChrome(accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val inset = 5.dp.toPx()
        val arm = minOf(22.dp.toPx(), size.minDimension * .10f)
        val stroke = 1.15.dp.toPx()
        val faint = accent.copy(alpha = .12f)
        val bright = accent.copy(alpha = .72f)
        drawLine(faint, Offset(inset, size.height * .20f), Offset(inset, size.height * .88f), stroke)
        drawLine(faint, Offset(size.width - inset, size.height * .20f), Offset(size.width - inset, size.height * .88f), stroke)
        listOf(
            Triple(Offset(inset, size.height - inset), Offset(inset + arm, size.height - inset), Offset(inset, size.height - inset - arm)),
            Triple(Offset(size.width - inset, size.height - inset), Offset(size.width - inset - arm, size.height - inset), Offset(size.width - inset, size.height - inset - arm))
        ).forEach { (corner, horizontal, vertical) ->
            drawLine(bright, corner, horizontal, stroke, StrokeCap.Round)
            drawLine(bright, corner, vertical, stroke, StrokeCap.Round)
        }
    }
}


@Composable
private fun rememberWifiRssi(): Int {
    val context = LocalContext.current.applicationContext
    var rssi by remember { mutableIntStateOf(-127) }
    LaunchedEffect(context) {
        val manager = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
        while (true) {
            rssi = try {
                @Suppress("DEPRECATION")
                manager.connectionInfo?.rssi ?: -127
            } catch (_: SecurityException) {
                -127
            } catch (_: Exception) {
                -127
            }
            delay(2000)
        }
    }
    return rssi
}

private enum class StatusIconKind {
    VOLTAGE, TEMPERATURE, HUMIDITY, AI, PROGRAM, WAYPOINT, TRACK,
    WIFI, PROTOCOL, FIRMWARE, UPTIME, PHONE, SATELLITE, COMPASS, ALTITUDE, SETTINGS
}

private fun wifiLevel(rssi: Int): Int = when {
    rssi >= -55 -> 4
    rssi >= -65 -> 3
    rssi >= -75 -> 2
    rssi > -100 -> 1
    else -> 0
}

@Composable
private fun VehicleStatusBar(vm: TelemetryViewModel, wifiRssi: Int, compact: Boolean, onSettings: () -> Unit, onAi: () -> Unit, onProgrammer: () -> Unit, onWaypoints: () -> Unit, onTrack: () -> Unit, onVoltage: () -> Unit, onClimate: () -> Unit) {
    var appUptimeMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            appUptimeMs = SystemClock.elapsedRealtime() - APP_PROCESS_STARTED_AT_MS
            delay(1000L)
        }
    }
    val barHeight = if (compact) 72.dp else 82.dp
    val itemSpacing = if (compact) 3.dp else 5.dp
    Column(
        Modifier.fillMaxWidth().height(barHeight)
            .background(Brush.horizontalGradient(listOf(Color(0xF2090D16), Color(0xF20C1525), Color(0xF2080B13))), RoundedCornerShape(11.dp))
            .border(1.dp, Cyan.copy(alpha = .58f), RoundedCornerShape(11.dp))
            .padding(horizontal = if (compact) 5.dp else 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(itemSpacing)
        ) {
            Column(Modifier.width(if (compact) 70.dp else 86.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text("NEON", color = Cyan, fontSize = if (compact) 14.sp else 18.sp, lineHeight = if (compact) 14.sp else 18.sp, fontWeight = FontWeight.Black, maxLines = 1)
                Text("DOMINION", color = Pink, fontSize = if (compact) 9.sp else 12.sp, lineHeight = if (compact) 10.sp else 13.sp, fontWeight = FontWeight.Black, maxLines = 1)
                Text("TACTICAL DRIVE OS", color = Color.Gray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = 7.sp, maxLines = 1)
            }
            Column(
                Modifier.weight(1.20f).fillMaxHeight()
                    .background(if (vm.connected) Green.copy(alpha = .07f) else Yellow.copy(alpha = .07f), RoundedCornerShape(7.dp))
                    .border(1.dp, if (vm.connected) Green.copy(alpha = .34f) else Yellow.copy(alpha = .34f), RoundedCornerShape(7.dp))
                    .padding(horizontal = if (compact) 6.dp else 9.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(if (compact) 10.dp else 12.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxSize().background((if (vm.connected) Green else Yellow).copy(alpha = .14f), CircleShape))
                        Box(Modifier.size(if (compact) 5.dp else 6.dp).background(if (vm.connected) Green else Yellow, CircleShape))
                    }
                    Spacer(Modifier.width(3.dp))
                    Text(if (vm.connected) "车辆链路在线" else vm.status, color = if (vm.connected) Green else Yellow, fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("192.168.4.1", color = Color.LightGray, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
                    Spacer(Modifier.width(4.dp))
                    LinkActivitySparkline(vm.connected, vm.nodeLinkAgeMs, Modifier.weight(1f).height(if (compact) 8.dp else 10.dp))
                }
            }
            StatusConnectButton(vm.connected, compact, vm::connect)
            StatusCluster(Cyan, Modifier.weight(1.10f).fillMaxHeight()) {
                GroupedStatusCell(StatusIconKind.VOLTAGE, if (vm.battery > 0f) "%.1f V".format(vm.battery) else "-- V", Pink, Modifier.weight(1f), onVoltage)
                val climateAccent = when (vm.dhtFreshness) {
                    FreshnessState.LIVE -> Green
                    FreshnessState.DELAYED -> Yellow
                    FreshnessState.EXPIRED -> Red
                }
                GroupedStatusCell(StatusIconKind.TEMPERATURE, if (vm.dhtValid) "%.1f°C".format(vm.temperature) else "--°C", if (vm.dhtFreshness == FreshnessState.LIVE) Cyan else climateAccent, Modifier.weight(1f), onClimate)
                GroupedStatusCell(StatusIconKind.HUMIDITY, if (vm.dhtValid) "%.0f%%".format(vm.humidity) else "--%", climateAccent, Modifier.weight(1f), onClimate)
            }
            StatusCluster(Pink, Modifier.weight(1.55f).fillMaxHeight()) {
                GroupedStatusCell(
                    StatusIconKind.AI,
                    when {
                        vm.radarInferenceEnabled -> "推理中"
                        vm.radarModelInstalled -> "就绪"
                        else -> "未部署"
                    },
                    if (vm.radarModelInstalled) Cyan else Yellow,
                    Modifier.weight(1f),
                    onAi
                )
                GroupedStatusCell(StatusIconKind.PROGRAM, "编程", Pink, Modifier.weight(1f), onProgrammer)
                GroupedStatusCell(StatusIconKind.WAYPOINT, "${vm.waypoints.size} 个", Cyan, Modifier.weight(1f), onWaypoints)
                GroupedStatusCell(StatusIconKind.TRACK, if (vm.trackRecording) "记录中" else "${vm.trackPoints.size} 点", Pink, Modifier.weight(1f), onTrack)
            }
            SystemStatusCluster(vm, wifiRssi, appUptimeMs, compact, onSettings, Modifier.weight(1.65f).fillMaxHeight())
        }
        BoardLinkRibbon(vm, Modifier.fillMaxWidth().height(if (compact) 9.dp else 11.dp))
    }
}

@Composable
private fun LinkActivitySparkline(online: Boolean, latencyMs: Long, modifier: Modifier = Modifier) {
    val phase by rememberAmbientPhase(1_500)
    Canvas(modifier) {
        val color = if (online) Green else Yellow
        drawLine(color.copy(alpha = .12f), Offset(0f, size.height * .65f), Offset(size.width, size.height * .65f), 1f)
        val latencyFactor = latencyMs.coerceIn(0L, 500L) / 500f
        var previous = Offset.Zero
        for (sample in 0..18) {
            val t = sample / 18f
            val point = Offset(
                size.width * t,
                size.height * (.58f - sin((t * 5f - phase * 2f) * Math.PI).toFloat() * (if (online) .18f + latencyFactor * .12f else .04f))
            )
            if (sample > 0) drawLine(color.copy(alpha = if (online) .72f else .24f), previous, point, 1.dp.toPx(), StrokeCap.Round)
            previous = point
        }
    }
}

@Composable
private fun StatusCluster(accent: Color, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.background(accent.copy(alpha = .035f), RoundedCornerShape(7.dp)).border(1.dp, accent.copy(alpha = .24f), RoundedCornerShape(7.dp)).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun GroupedStatusCell(icon: StatusIconKind, value: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxHeight().pointerInput(value) { detectTapGestures(onTap = { onClick() }) }.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StatusActionIcon(icon, accent, Modifier.size(14.dp))
        Text(statusIconLabel(icon), color = Color.Gray, fontSize = 6.sp, lineHeight = 7.sp, maxLines = 1)
        Text(value, color = accent, fontSize = 6.5.sp, lineHeight = 7.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
    }
}

private fun statusIconLabel(icon: StatusIconKind): String = when (icon) {
    StatusIconKind.VOLTAGE -> "电压"
    StatusIconKind.TEMPERATURE -> "温度"
    StatusIconKind.HUMIDITY -> "湿度"
    StatusIconKind.AI -> "AI状态"
    StatusIconKind.PROGRAM -> "动作"
    StatusIconKind.WAYPOINT -> "航点"
    StatusIconKind.TRACK -> "轨迹"
    else -> "状态"
}

@Composable
private fun SystemStatusCluster(vm: TelemetryViewModel, wifiRssi: Int, appUptimeMs: Long, compact: Boolean, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val level = wifiLevel(wifiRssi)
    val wifiColor = if (level >= 3) Green else if (level >= 1) Yellow else Red
    Row(
        modifier.background(Color(0x660A111D), RoundedCornerShape(7.dp)).border(1.dp, Cyan.copy(alpha = .22f), RoundedCornerShape(7.dp)).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompactSystemCell(StatusIconKind.WIFI, "WiFi", if (wifiRssi > -100) "$wifiRssi dBm" else "断开", wifiColor, compact, Modifier.weight(1.22f))
        val wsColor = if (vm.connected) Green else Red
        CompactSystemCell(StatusIconKind.PROTOCOL, "WS", if (vm.connected) "在线" else "离线", wsColor, compact, Modifier.weight(1.18f))
        CompactSystemCell(StatusIconKind.FIRMWARE, "固件", vm.firmware, Cyan, compact, Modifier.weight(1.12f))
        CompactSystemCell(StatusIconKind.UPTIME, "运行", formatUptime(if (vm.mainUptimeMs > 0L) vm.mainUptimeMs else appUptimeMs), Green, compact, Modifier.weight(1.24f))
        Box(
            Modifier.width(if (compact) 28.dp else 34.dp).fillMaxHeight().pointerInput(Unit) { detectTapGestures { onSettings() } },
            contentAlignment = Alignment.Center
        ) { StatusActionIcon(StatusIconKind.SETTINGS, Pink, Modifier.size(if (compact) 15.dp else 18.dp)) }
    }
}

@Composable
private fun CompactSystemCell(icon: StatusIconKind, label: String, value: String, accent: Color, compact: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxHeight().padding(horizontal = 1.dp, vertical = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (compact) {
            StatusActionIcon(icon, accent, Modifier.size(9.dp))
            Text(label, color = Color.Gray, fontSize = 6.sp, lineHeight = 7.sp, maxLines = 1)
            Text(value, color = accent, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                StatusActionIcon(icon, accent, Modifier.size(10.dp))
                Spacer(Modifier.width(2.dp))
                Text(label, color = Color.LightGray, fontSize = 6.sp, lineHeight = 7.sp, maxLines = 1)
            }
            Text(value, color = accent, fontSize = 6.5.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun BoardLinkRibbon(vm: TelemetryViewModel, modifier: Modifier = Modifier) {
    val mainColor = if (vm.connected) Green else Red
    val nodeColor = if (vm.nodeOnline) Green else Yellow
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Box(Modifier.size(4.dp).background(mainColor, CircleShape))
        Spacer(Modifier.width(4.dp))
        Text("主板", color = mainColor, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        BoardLinkPulseTrack(vm.connected, Modifier.width(34.dp).height(7.dp))
        Text("副板", color = nodeColor, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        BoardLinkPulseTrack(vm.nodeOnline, Modifier.width(34.dp).height(7.dp))
        Text("APP", color = Cyan, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Box(Modifier.size(4.dp).background(nodeColor, CircleShape))
        Text("  ${if (vm.nodeOnline) "LINK ${vm.nodeLinkAgeMs}ms" else "等待板间链路"}", color = if (vm.nodeOnline) Green else Yellow, fontSize = 6.sp, lineHeight = 7.sp, maxLines = 1)
    }
}

@Composable
private fun BoardLinkPulseTrack(active: Boolean, modifier: Modifier = Modifier) {
    val phase by rememberAmbientPhase(1_150)
    Canvas(modifier.padding(horizontal = 3.dp)) {
        val color = if (active) Cyan else Color.Gray
        drawLine(color.copy(alpha = if (active) .45f else .14f), Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
        repeat(3) { index ->
            val local = (phase + index / 3f) % 1f
            drawCircle(color.copy(alpha = if (active) .85f else .18f), if (active) 1.4.dp.toPx() else .8.dp.toPx(), Offset(size.width * local, center.y))
        }
    }
}

@Composable
private fun StatusMetricButton(icon: StatusIconKind, label: String, value: String, compact: Boolean, accent: Color, onClick: () -> Unit) {
    Column(
        Modifier.width(if (compact) 48.dp else 62.dp).fillMaxHeight()
            .background(Color(0xFF0D1523), RoundedCornerShape(8.dp))
            .border(1.dp, accent.copy(alpha = .34f), RoundedCornerShape(8.dp))
            .pointerInput(label) { detectTapGestures(onTap = { onClick() }) }
            .padding(horizontal = 3.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            StatusActionIcon(icon, accent, Modifier.size(if (compact) 12.dp else 15.dp))
            Text(value, color = Color.White, fontSize = if (compact) 7.sp else 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(label, color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
    }
}

@Composable
private fun StatusConnectButton(connected: Boolean, compact: Boolean, onClick: () -> Unit) {
    val color = if (connected) Green else Pink
    Box(
        Modifier.width(if (compact) 48.dp else 58.dp).fillMaxHeight()
            .background(color.copy(alpha = .10f), RoundedCornerShape(8.dp))
            .border(1.dp, color.copy(alpha = .65f), RoundedCornerShape(8.dp))
            .pointerInput(connected) { detectTapGestures(onTap = { onClick() }) },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(if (connected) "断开" else "连接", color = color, fontSize = if (compact) 9.sp else 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(if (connected) "DISCONNECT" else "CONNECT", color = color.copy(alpha = .62f), fontSize = if (compact) 6.sp else 6.sp, lineHeight = 7.sp, maxLines = 1)
        }
    }
}

private fun statusIconResource(kind: StatusIconKind): Int? = when (kind) {
    StatusIconKind.VOLTAGE -> R.drawable.ic_status_bolt
    StatusIconKind.TEMPERATURE -> R.drawable.ic_status_temperature
    StatusIconKind.HUMIDITY -> R.drawable.ic_status_droplet
    StatusIconKind.AI -> R.drawable.ic_status_brain
    StatusIconKind.PROGRAM -> R.drawable.ic_status_code
    StatusIconKind.WAYPOINT -> R.drawable.ic_status_pin
    StatusIconKind.TRACK -> R.drawable.ic_status_route
    StatusIconKind.WIFI -> R.drawable.ic_status_wifi
    StatusIconKind.PROTOCOL -> R.drawable.ic_status_protocol
    StatusIconKind.FIRMWARE -> R.drawable.ic_status_cpu
    StatusIconKind.UPTIME -> R.drawable.ic_status_clock
    StatusIconKind.SETTINGS -> R.drawable.ic_status_settings
    else -> null
}

@Composable
private fun ToolbarButton(icon: StatusIconKind, label: String, compact: Boolean, accent: Color, onClick: () -> Unit) {
    Column(
        Modifier.width(if (compact) 42.dp else 54.dp).fillMaxHeight().background(Color(0xFF111827), RoundedCornerShape(7.dp))
            .border(1.dp, accent.copy(alpha = .38f), RoundedCornerShape(7.dp))
            .pointerInput(label) { detectTapGestures(onTap = { onClick() }) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        StatusActionIcon(icon, accent, Modifier.size(if (compact) 15.dp else 18.dp))
        Spacer(Modifier.height(1.dp))
        Text(label, color = Color.LightGray, fontSize = if (compact) 7.sp else 8.sp, maxLines = 1)
    }
}

@Composable
private fun NavigationToolbarButton(icon: StatusIconKind, label: String, value: String, compact: Boolean, accent: Color, onClick: () -> Unit) {
    Column(
        Modifier.width(if (compact) 48.dp else 62.dp).fillMaxHeight()
            .background(accent.copy(alpha = .08f), RoundedCornerShape(7.dp))
            .border(1.dp, accent.copy(alpha = .58f), RoundedCornerShape(7.dp))
            .pointerInput(label, value) { detectTapGestures(onTap = { onClick() }) }
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            StatusActionIcon(icon, accent, Modifier.size(if (compact) 12.dp else 15.dp))
            Text(label, color = Color.LightGray, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
        }
        Text(value, color = accent, fontSize = if (compact) 8.sp else 10.sp, lineHeight = if (compact) 9.sp else 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StatusActionIcon(kind: StatusIconKind, color: Color, modifier: Modifier) {
    val vectorResource = statusIconResource(kind)
    if (vectorResource != null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(color.copy(alpha = .055f), size.minDimension * .57f, center)
                drawCircle(color.copy(alpha = .10f), size.minDimension * .45f, center)
            }
            Icon(
                painter = painterResource(vectorResource),
                contentDescription = statusIconLabel(kind),
                tint = color,
                modifier = Modifier.fillMaxSize().padding(1.dp)
            )
        }
        return
    }
    Canvas(modifier) {
        val stroke = if (size.minDimension < 17.dp.toPx()) 1.4.dp.toPx() else 1.7.dp.toPx()
        drawCircle(color.copy(alpha = .055f), size.minDimension * .57f, center)
        drawCircle(color.copy(alpha = .10f), size.minDimension * .45f, center)
        when (kind) {
            StatusIconKind.VOLTAGE -> {
                val points = listOf(
                    Offset(size.width * .58f, size.height * .05f),
                    Offset(size.width * .28f, size.height * .52f),
                    Offset(size.width * .49f, size.height * .52f),
                    Offset(size.width * .39f, size.height * .95f),
                    Offset(size.width * .76f, size.height * .40f),
                    Offset(size.width * .54f, size.height * .40f)
                )
                for (i in 1 until points.size) drawLine(color, points[i - 1], points[i], stroke, StrokeCap.Round)
            }
            StatusIconKind.TEMPERATURE -> {
                drawLine(color, Offset(size.width * .50f, size.height * .13f), Offset(size.width * .50f, size.height * .70f), stroke * 2f, StrokeCap.Round)
                drawCircle(color.copy(alpha = .22f), size.minDimension * .24f, Offset(size.width * .50f, size.height * .75f))
                drawCircle(color, size.minDimension * .14f, Offset(size.width * .50f, size.height * .75f))
                drawRoundRect(color, Offset(size.width * .37f, size.height * .05f), androidx.compose.ui.geometry.Size(size.width * .26f, size.height * .70f), CornerRadius(size.width * .13f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            }
            StatusIconKind.HUMIDITY -> {
                val top = Offset(size.width * .50f, size.height * .05f)
                val left = Offset(size.width * .24f, size.height * .61f)
                val bottom = Offset(size.width * .50f, size.height * .76f)
                val right = Offset(size.width * .76f, size.height * .61f)
                drawLine(color, top, left, stroke, StrokeCap.Round)
                drawLine(color, top, right, stroke, StrokeCap.Round)
                drawArc(
                    color = color,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(size.width * .24f, size.height * .43f),
                    size = androidx.compose.ui.geometry.Size(size.width * .52f, size.height * .41f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round)
                )
                drawCircle(color.copy(alpha = .18f), size.minDimension * .13f, bottom)
            }
            StatusIconKind.AI -> {
                val left = size.width * .20f
                val top = size.height * .20f
                val chipWidth = size.width * .60f
                val chipHeight = size.height * .60f
                drawRoundRect(
                    color.copy(alpha = .16f),
                    Offset(left, top),
                    androidx.compose.ui.geometry.Size(chipWidth, chipHeight),
                    CornerRadius(size.minDimension * .10f)
                )
                drawRoundRect(
                    color,
                    Offset(left, top),
                    androidx.compose.ui.geometry.Size(chipWidth, chipHeight),
                    CornerRadius(size.minDimension * .10f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
                )
                repeat(3) { index ->
                    val fraction = (index + 1) / 4f
                    drawLine(color, Offset(left - size.width * .12f, top + chipHeight * fraction), Offset(left, top + chipHeight * fraction), stroke, StrokeCap.Round)
                    drawLine(color, Offset(left + chipWidth, top + chipHeight * fraction), Offset(left + chipWidth + size.width * .12f, top + chipHeight * fraction), stroke, StrokeCap.Round)
                    drawLine(color, Offset(left + chipWidth * fraction, top - size.height * .12f), Offset(left + chipWidth * fraction, top), stroke, StrokeCap.Round)
                    drawLine(color, Offset(left + chipWidth * fraction, top + chipHeight), Offset(left + chipWidth * fraction, top + chipHeight + size.height * .12f), stroke, StrokeCap.Round)
                }
                drawCircle(color, size.minDimension * .08f, center)
                drawLine(color, Offset(center.x - chipWidth * .22f, center.y), Offset(center.x + chipWidth * .22f, center.y), stroke * .75f, StrokeCap.Round)
            }
            StatusIconKind.PROGRAM -> {
                val nodeRadius = size.minDimension * .09f
                val nodes = listOf(
                    Offset(size.width * .25f, size.height * .24f),
                    Offset(size.width * .72f, size.height * .24f),
                    Offset(size.width * .25f, size.height * .72f),
                    Offset(size.width * .72f, size.height * .72f)
                )
                drawLine(color, nodes[0], nodes[1], stroke, StrokeCap.Round)
                drawLine(color, nodes[1], nodes[3], stroke, StrokeCap.Round)
                drawLine(color, nodes[3], nodes[2], stroke, StrokeCap.Round)
                nodes.forEach { drawCircle(color, nodeRadius, it) }
            }
            StatusIconKind.WAYPOINT -> {
                drawCircle(color.copy(alpha = .16f), size.minDimension * .34f, Offset(center.x, size.height * .40f))
                drawCircle(color, size.minDimension * .22f, Offset(center.x, size.height * .38f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                drawCircle(color, size.minDimension * .07f, Offset(center.x, size.height * .38f))
                drawLine(color, Offset(center.x - size.width * .12f, size.height * .58f), Offset(center.x, size.height * .90f), stroke, StrokeCap.Round)
                drawLine(color, Offset(center.x + size.width * .12f, size.height * .58f), Offset(center.x, size.height * .90f), stroke, StrokeCap.Round)
            }
            StatusIconKind.TRACK -> {
                val points = listOf(
                    Offset(size.width * .12f, size.height * .72f),
                    Offset(size.width * .34f, size.height * .38f),
                    Offset(size.width * .56f, size.height * .64f),
                    Offset(size.width * .84f, size.height * .20f)
                )
                for (index in 1 until points.size) drawLine(color, points[index - 1], points[index], stroke, StrokeCap.Round)
                points.forEachIndexed { index, point -> drawCircle(if (index == points.lastIndex) Pink else color, size.minDimension * .08f, point) }
            }
            StatusIconKind.WIFI -> {
                repeat(3) { index ->
                    val inset = size.minDimension * (.08f + index * .15f)
                    drawArc(
                        color.copy(alpha = 1f - index * .16f), 220f, 100f, false,
                        Offset(inset, inset * .72f),
                        androidx.compose.ui.geometry.Size(size.width - inset * 2f, size.height - inset * 1.45f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round)
                    )
                }
                drawCircle(color, size.minDimension * .08f, Offset(center.x, size.height * .82f))
            }
            StatusIconKind.PROTOCOL -> {
                drawRoundRect(color, Offset(size.width * .18f, size.height * .18f), androidx.compose.ui.geometry.Size(size.width * .64f, size.height * .64f), CornerRadius(size.minDimension * .10f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                val nodes = listOf(
                    Offset(size.width * .34f, size.height * .35f), Offset(size.width * .66f, size.height * .35f),
                    Offset(size.width * .34f, size.height * .65f), Offset(size.width * .66f, size.height * .65f)
                )
                nodes.forEach { drawCircle(color, size.minDimension * .07f, it) }
                drawLine(color.copy(alpha = .7f), nodes[0], nodes[3], stroke * .65f)
                drawLine(color.copy(alpha = .7f), nodes[1], nodes[2], stroke * .65f)
            }
            StatusIconKind.FIRMWARE -> {
                val l = size.width * .23f; val t = size.height * .23f; val w = size.width * .54f
                drawRoundRect(color.copy(alpha = .12f), Offset(l, t), androidx.compose.ui.geometry.Size(w, w), CornerRadius(size.minDimension * .06f))
                drawRoundRect(color, Offset(l, t), androidx.compose.ui.geometry.Size(w, w), CornerRadius(size.minDimension * .06f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                repeat(3) { i ->
                    val p = (i + 1) / 4f
                    drawLine(color, Offset(l - size.width * .12f, t + w * p), Offset(l, t + w * p), stroke * .8f)
                    drawLine(color, Offset(l + w, t + w * p), Offset(l + w + size.width * .12f, t + w * p), stroke * .8f)
                    drawLine(color, Offset(l + w * p, t - size.height * .12f), Offset(l + w * p, t), stroke * .8f)
                    drawLine(color, Offset(l + w * p, t + w), Offset(l + w * p, t + w + size.height * .12f), stroke * .8f)
                }
                drawLine(color, Offset(center.x, t + w * .22f), Offset(center.x, t + w * .78f), stroke, StrokeCap.Round)
                drawLine(color, Offset(l + w * .22f, center.y), Offset(l + w * .78f, center.y), stroke, StrokeCap.Round)
            }
            StatusIconKind.UPTIME -> {
                drawCircle(color, size.minDimension * .36f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                drawLine(color, center, Offset(center.x, size.height * .27f), stroke, StrokeCap.Round)
                drawLine(color, center, Offset(size.width * .70f, size.height * .58f), stroke, StrokeCap.Round)
                drawCircle(color, size.minDimension * .055f, center)
            }
            StatusIconKind.PHONE -> {
                drawRoundRect(color, Offset(size.width * .28f, size.height * .08f), androidx.compose.ui.geometry.Size(size.width * .44f, size.height * .84f), CornerRadius(size.minDimension * .09f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                drawLine(color, Offset(size.width * .40f, size.height * .20f), Offset(size.width * .60f, size.height * .20f), stroke * .7f, StrokeCap.Round)
                drawCircle(color, size.minDimension * .035f, Offset(center.x, size.height * .81f))
            }
            StatusIconKind.SATELLITE -> {
                drawCircle(color, size.minDimension * .10f, center)
                drawLine(color, Offset(size.width * .13f, size.height * .18f), Offset(size.width * .87f, size.height * .82f), stroke, StrokeCap.Round)
                drawRoundRect(color.copy(alpha = .16f), Offset(size.width * .07f, size.height * .08f), androidx.compose.ui.geometry.Size(size.width * .28f, size.height * .30f), CornerRadius(size.minDimension * .03f))
                drawRoundRect(color.copy(alpha = .16f), Offset(size.width * .65f, size.height * .62f), androidx.compose.ui.geometry.Size(size.width * .28f, size.height * .30f), CornerRadius(size.minDimension * .03f))
                drawLine(color, Offset(size.width * .19f, size.height * .75f), Offset(size.width * .75f, size.height * .19f), stroke * .75f)
            }
            StatusIconKind.COMPASS -> {
                drawCircle(color, size.minDimension * .36f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                val needle = Path().apply {
                    moveTo(center.x, size.height * .18f); lineTo(size.width * .59f, center.y)
                    lineTo(center.x, size.height * .82f); lineTo(size.width * .41f, center.y); close()
                }
                drawPath(needle, color.copy(alpha = .22f)); drawPath(needle, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke * .75f))
            }
            StatusIconKind.ALTITUDE -> {
                val mountain = Path().apply {
                    moveTo(size.width * .06f, size.height * .78f); lineTo(size.width * .37f, size.height * .32f)
                    lineTo(size.width * .52f, size.height * .54f); lineTo(size.width * .68f, size.height * .22f)
                    lineTo(size.width * .94f, size.height * .78f); close()
                }
                drawPath(mountain, color.copy(alpha = .18f)); drawPath(mountain, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round))
            }
            StatusIconKind.SETTINGS -> {
                val radius = size.minDimension * .27f
                drawCircle(color, radius, center, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                drawCircle(color, radius * .28f, center)
                for (index in 0 until 8) {
                    val angle = Math.toRadians(index * 45.0)
                    val start = Offset(center.x + cos(angle).toFloat() * radius, center.y + sin(angle).toFloat() * radius)
                    val end = Offset(center.x + cos(angle).toFloat() * radius * 1.42f, center.y + sin(angle).toFloat() * radius * 1.42f)
                    drawLine(color, start, end, stroke, StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun WifiStatusItem(rssi: Int, compact: Boolean) {
    val level = wifiLevel(rssi)
    val color = when {
        level >= 3 -> Green
        level >= 1 -> Yellow
        else -> Red
    }
    Column(
        Modifier.width(if (compact) 54.dp else 66.dp).fillMaxHeight()
            .background(Color(0xAA101827), RoundedCornerShape(8.dp))
            .border(1.dp, color.copy(alpha = .28f), RoundedCornerShape(8.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(Modifier.width(if (compact) 22.dp else 26.dp).height(14.dp)) {
            val gap = 2.dp.toPx()
            val barWidth = (size.width - gap * 3f) / 4f
            for (index in 0 until 4) {
                val barHeight = size.height * (.28f + index * .20f)
                drawRoundRect(
                    if (index < level) color else Color.White.copy(alpha = .13f),
                    Offset(index * (barWidth + gap), size.height - barHeight),
                    androidx.compose.ui.geometry.Size(barWidth, barHeight),
                    CornerRadius(barWidth * .45f)
                )
            }
        }
        Text(if (rssi > -100) "$rssi dBm" else "无信号", color = Color.LightGray, fontSize = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NavigationWorkspaceDialog(vm: TelemetryViewModel, initialSection: NavigationSection, onDismiss: () -> Unit) {
    var activeSection by remember(initialSection) { mutableStateOf(initialSection) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .80f)).padding(horizontal = 5.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
            BoxWithConstraints(
                Modifier.fillMaxWidth(.97f).fillMaxHeight(.97f)
                    .background(Brush.verticalGradient(listOf(Color(0xFF09101D), Color(0xFF030711))), RoundedCornerShape(14.dp))
                    .border(1.dp, Cyan.copy(alpha = .72f), RoundedCornerShape(14.dp)).padding(5.dp)
            ) {
                val compact = maxHeight < 420.dp
                val gap = if (compact) 3.dp else 8.dp
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    NavigationDialogHeader("NAVIGATION // 航点与轨迹", Cyan, compact, onDismiss)
                    Row(Modifier.fillMaxWidth().height(if (compact) 21.dp else 32.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        NavigationSectionTab("WAYPOINT // 航点管理", activeSection == NavigationSection.WAYPOINTS, Cyan, Modifier.weight(.42f)) { activeSection = NavigationSection.WAYPOINTS }
                        NavigationSectionTab("TRACK // 车辆轨迹", activeSection == NavigationSection.TRACK, Pink, Modifier.weight(.58f)) { activeSection = NavigationSection.TRACK }
                    }
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        WaypointWorkspace(vm, activeSection == NavigationSection.WAYPOINTS, compact, Modifier.weight(.42f).fillMaxHeight())
                        TrackWorkspace(vm, activeSection == NavigationSection.TRACK, compact, Modifier.weight(.58f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun NavigationSectionTab(label: String, selected: Boolean, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.fillMaxHeight().background(accent.copy(alpha = if (selected) .17f else .04f), RoundedCornerShape(7.dp))
            .border(1.dp, accent.copy(alpha = if (selected) .88f else .25f), RoundedCornerShape(7.dp))
            .pointerInput(label) { detectTapGestures(onTap = { onClick() }) },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) accent else Color.Gray, fontSize = 8.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun WaypointWorkspace(vm: TelemetryViewModel, focused: Boolean, compact: Boolean, modifier: Modifier = Modifier) {
    val accent = if (focused) Cyan else Cyan.copy(alpha = .62f)
    val origin = when {
        vm.vehicleGpsNavigationReady -> NavigationPoint(vm.latitude, vm.longitude, vm.altitude, System.currentTimeMillis(), "WGS84")
        vm.phoneLocationValid -> NavigationPoint(vm.phoneLatitude, vm.phoneLongitude, 0f, System.currentTimeMillis(), vm.phoneCoordinateSystem)
        else -> null
    }
    Column(
        modifier.background(Color(0xB8050A13), RoundedCornerShape(10.dp)).border(1.dp, accent.copy(alpha = .42f), RoundedCornerShape(10.dp)).padding(if (compact) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 7.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(if (compact) 21.dp else 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("WAYPOINT // 航点管理", color = Cyan, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(Modifier.background(Green.copy(alpha = .08f), RoundedCornerShape(5.dp)).border(1.dp, Green.copy(alpha = .32f), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = if (compact) 2.dp else 4.dp)) {
                Text(if (vm.vehicleGpsNavigationReady) "定位来源：车辆 GPS" else if (vm.phoneLocationValid) "定位来源：${vm.phoneLocationSource}" else "定位来源：等待可靠定位", color = if (origin != null) Green else Yellow, fontSize = if (compact) 7.sp else 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(
            Modifier.fillMaxWidth().weight(1f).background(Color(0xC908101D), RoundedCornerShape(8.dp)).border(1.dp, Cyan.copy(alpha = .24f), RoundedCornerShape(8.dp)).padding(5.dp)
        ) {
            if (vm.waypoints.isEmpty()) {
                Text("暂无航点\n定位成功后可保存车辆当前位置", color = Color.Gray, fontSize = 9.sp, lineHeight = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center))
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    vm.waypoints.forEachIndexed { index, waypoint ->
                        val selected = index == vm.activeWaypointIndex
                        val distance = origin?.let { navigationDistanceMeters(it, waypoint.point) }
                        val bearing = origin?.let { navigationBearingDegrees(it, waypoint.point) }
                        Row(
                            Modifier.fillMaxWidth().height(if (compact) 34.dp else 40.dp)
                                .background(if (selected) Cyan.copy(alpha = .13f) else Color(0xFF0C1625), RoundedCornerShape(6.dp))
                                .border(1.dp, (if (selected) Cyan else Color.White).copy(alpha = if (selected) .70f else .10f), RoundedCornerShape(6.dp))
                                .pointerInput(index) { detectTapGestures(onTap = { vm.selectWaypoint(index) }) }.padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(Modifier.size(if (compact) 23.dp else 27.dp).border(1.dp, Cyan, CircleShape), contentAlignment = Alignment.Center) {
                                Text("${index + 1}", color = if (selected) Color.White else Cyan, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Text(waypoint.name, color = if (selected) Cyan else Color.White, fontSize = if (compact) 9.sp else 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(if (compact) 43.dp else 50.dp), maxLines = 1)
                            Text(distance?.let(::formatNavigationDistance) ?: "--", color = Color.LightGray, fontSize = if (compact) 7.sp else 8.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(bearing?.let { "%03d°".format(it.roundToInt()) } ?: "---°", color = Cyan, fontSize = if (compact) 7.sp else 8.sp, textAlign = TextAlign.Center, modifier = Modifier.width(if (compact) 36.dp else 42.dp), maxLines = 1)
                            RadarAiButton("↑", Cyan, Modifier.width(if (compact) 22.dp else 26.dp).height(if (compact) 23.dp else 27.dp), enabled = index > 0) { vm.moveWaypoint(index, -1) }
                            RadarAiButton("↓", Cyan, Modifier.width(if (compact) 22.dp else 26.dp).height(if (compact) 23.dp else 27.dp), enabled = index < vm.waypoints.lastIndex) { vm.moveWaypoint(index, 1) }
                            RadarAiButton("删除", Red, Modifier.width(if (compact) 38.dp else 44.dp).height(if (compact) 23.dp else 27.dp)) { vm.removeWaypoint(index) }
                        }
                    }
                }
            }
        }
        Text(
            if (vm.waypointNavigationActive) "${vm.navigationMissionMode.label}${if (vm.navigationPaused) " · 暂停" else " · 执行中"} · ${vm.navigationStatus}" else "当前目标：${vm.waypoints.getOrNull(vm.activeWaypointIndex)?.name ?: "未选择"} · ${vm.navigationStatus}",
            color = if (vm.navigationPaused) Yellow else if (vm.waypointNavigationActive) Green else if (vm.activeWaypointIndex >= 0) Cyan else Color.Gray,
            fontSize = if (compact) 7.sp else 8.sp,
            lineHeight = 8.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(Modifier.fillMaxWidth().height(if (compact) 25.dp else 36.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            RadarAiButton("＋ 添加当前位置", Cyan, Modifier.weight(1f).fillMaxHeight(), enabled = origin != null, onClick = vm::addCurrentVehicleWaypoint)
            RadarAiButton(
                if (vm.waypointNavigationActive) "结束任务" else "下发航点任务",
                if (vm.waypointNavigationActive) Red else Green,
                Modifier.weight(1f).fillMaxHeight(),
                enabled = vm.waypointNavigationActive || vm.activeWaypointIndex in vm.waypoints.indices,
                onClick = vm::toggleWaypointNavigation
            )
            RadarAiButton(if (vm.navigationPaused) "继续" else "暂停", Yellow, Modifier.width(if (compact) 42.dp else 50.dp).fillMaxHeight(), enabled = vm.waypointNavigationActive, onClick = vm::toggleNavigationPause)
        }
        Row(Modifier.fillMaxWidth().height(if (compact) 23.dp else 32.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RadarAiButton("到点 %.1fm".format(vm.navigationArrivalRadiusM), Cyan, Modifier.weight(1f).fillMaxHeight(), onClick = vm::cycleNavigationArrivalRadius)
            RadarAiButton("速度 ${vm.navigationMaxSpeedPercent}%", Cyan, Modifier.weight(1f).fillMaxHeight(), onClick = vm::cycleNavigationMaxSpeed)
            RadarAiButton("转向 ${vm.navigationMaxSteeringPercent}%", Cyan, Modifier.weight(1f).fillMaxHeight(), onClick = vm::cycleNavigationMaxSteering)
            RadarAiButton(if (vm.navigationRadarPriorityEnabled) "雷达优先" else "雷达旁路", if (vm.navigationRadarPriorityEnabled) Green else Yellow, Modifier.weight(.9f).fillMaxHeight(), onClick = vm::toggleNavigationRadarPriority)
            RadarAiButton("返航", Pink, Modifier.weight(.72f).fillMaxHeight(), enabled = vm.navigationHomePoint != null, onClick = vm::startReturnHome)
            RadarAiButton("清空", Red, Modifier.weight(.62f).fillMaxHeight(), enabled = vm.waypoints.isNotEmpty(), onClick = vm::clearWaypoints)
        }
    }
}

@Composable
private fun TrackWorkspace(vm: TelemetryViewModel, focused: Boolean, compact: Boolean, modifier: Modifier = Modifier) {
    val accent = if (focused) Pink else Cyan.copy(alpha = .62f)
    val elapsedMs = (vm.trackPoints.lastOrNull()?.timestampMs ?: 0L) - (vm.trackPoints.firstOrNull()?.timestampMs ?: 0L)
    val averageSpeedKmh = if (elapsedMs > 0L) vm.trackDistanceM / (elapsedMs / 1000f) * 3.6f else 0f
    Column(
        modifier.background(Color(0xB8050A13), RoundedCornerShape(10.dp)).border(1.dp, accent.copy(alpha = .42f), RoundedCornerShape(10.dp)).padding(if (compact) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 7.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(if (compact) 21.dp else 34.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("TRACK // 车辆轨迹", color = Pink, fontSize = if (compact) 9.sp else 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Text(if (vm.trackRecording) "● 记录中" else "○ 已暂停", color = if (vm.trackRecording) Yellow else Color.Gray, fontSize = if (compact) 8.sp else 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        NavigationMap(vm, showWaypoints = true, showTrack = true, Modifier.fillMaxWidth().weight(1f))
        Row(Modifier.fillMaxWidth().height(if (compact) 31.dp else 52.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            NavigationMetric("轨迹点", vm.trackPoints.size.toString(), Pink, Modifier.weight(1f))
            NavigationMetric("累计距离", formatNavigationDistance(vm.trackDistanceM), Cyan, Modifier.weight(1f))
            NavigationMetric("记录时长", formatNavigationDuration(elapsedMs), Cyan, Modifier.weight(1f))
            NavigationMetric("平均速度", "%.1f km/h".format(averageSpeedKmh), if (averageSpeedKmh > 0f) Green else Color.Gray, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().height(if (compact) 25.dp else 36.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            RadarAiButton(if (vm.trackRecording) "暂停记录" else "开始记录", if (vm.trackRecording) Yellow else Cyan, Modifier.weight(1f).fillMaxHeight(), enabled = vm.vehicleGpsNavigationReady || vm.phoneLocationValid || vm.trackRecording, onClick = vm::toggleTrackRecording)
            RadarAiButton("保存", Pink, Modifier.weight(.72f).fillMaxHeight(), enabled = vm.trackPoints.isNotEmpty(), onClick = vm::finishTrackRecording)
            RadarAiButton(if (vm.trackPlaybackActive) "暂停回放" else "轨迹回放", Cyan, Modifier.weight(.9f).fillMaxHeight(), enabled = vm.trackPoints.isNotEmpty(), onClick = vm::toggleTrackPlayback)
            RadarAiButton("跟随", Green, Modifier.weight(.70f).fillMaxHeight(), enabled = vm.trackPoints.size >= 2 && !vm.waypointNavigationActive, onClick = vm::startTrackFollowing)
            RadarAiButton("清空", Red, Modifier.weight(.62f).fillMaxHeight(), enabled = vm.trackPoints.isNotEmpty(), onClick = vm::clearTrack)
        }
        Text(vm.navigationStatus, color = if (vm.trackRecording) Green else Color.LightGray, fontSize = if (compact) 7.sp else 8.sp, lineHeight = 8.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
    }
}

private fun formatNavigationDistance(distanceM: Float): String = if (distanceM >= 1000f) "%.2f km".format(distanceM / 1000f) else "%.0f m".format(distanceM)

private fun formatNavigationDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    return "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

private fun navigationBearingDegrees(from: NavigationPoint, to: NavigationPoint): Float {
    val lat1 = Math.toRadians(from.latitude)
    val lat2 = Math.toRadians(to.latitude)
    val deltaLon = Math.toRadians(to.longitude - from.longitude)
    val y = sin(deltaLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(deltaLon)
    return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
}

@Composable
private fun NavigationDialogHeader(title: String, accent: Color, compact: Boolean, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(if (compact) 24.dp else 30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = accent, fontSize = if (compact) 12.sp else 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        RadarAiButton("关闭 ×", Pink, Modifier.width(if (compact) 52.dp else 62.dp).fillMaxHeight(), onClick = onDismiss)
    }
}

@Composable
private fun NavigationMetric(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxHeight().background(Color(0xFF0B1422), RoundedCornerShape(7.dp))
            .border(1.dp, accent.copy(alpha = .30f), RoundedCornerShape(7.dp)).padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = Color.Gray, fontSize = 7.sp, lineHeight = 8.sp, textAlign = TextAlign.Center, maxLines = 1)
        Text(value, color = accent, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NavigationMap(vm: TelemetryViewModel, showWaypoints: Boolean, showTrack: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var locationPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        locationPermissionGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationPermissionGranted) vm.startPhoneLocation(context)
    }
    LaunchedEffect(locationPermissionGranted) {
        if (locationPermissionGranted) vm.startPhoneLocation(context)
        else locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    Box(
        modifier.background(Color(0xE0030912), RoundedCornerShape(8.dp))
            .border(1.dp, Cyan.copy(alpha = .30f), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        TiandituMapView(vm, showWaypoints, showTrack, Modifier.fillMaxSize())
        Text(
            if (vm.vehicleGpsNavigationReady) "车辆 GPS · ${vm.gpsQualityLabel}" else vm.phoneLocationStatus,
            color = if (vm.vehicleGpsNavigationReady || vm.phoneLocationValid) Green else Yellow,
            fontSize = 7.sp,
            modifier = Modifier.align(Alignment.TopEnd).background(Color(0xC0050A13), RoundedCornerShape(bottomStart = 6.dp)).padding(horizontal = 7.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (BuildConfig.TIANDITU_KEY.isBlank()) {
            Text(
                "未配置天地图 Key · 仅显示航点与轨迹（tianditu-secrets.properties）",
                color = Yellow,
                fontSize = 7.sp,
                modifier = Modifier.align(Alignment.BottomCenter).background(Color(0xC0050A13), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Tianditu (天地图) WMTS tiles in Web Mercator ("_w" layers). Tianditu uses
 * CGCS2000, which matches WGS-84 to within centimetres, so vehicle and phone
 * GPS fixes are drawn directly with no GCJ-02 offset.
 */
private class TiandituTileSource(private val layerName: String, private val key: String) : OnlineTileSourceBase(
    "Tianditu-$layerName", 1, 18, 256, "",
    Array(8) { "https://t$it.tianditu.gov.cn/" },
    "© 天地图"
) {
    override fun getTileURLString(pMapTileIndex: Long): String =
        "$baseUrl${layerName}_w/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0" +
            "&LAYER=$layerName&STYLE=default&TILEMATRIXSET=w&FORMAT=tiles" +
            "&TILEMATRIX=${MapTileIndex.getZoom(pMapTileIndex)}" +
            "&TILEROW=${MapTileIndex.getY(pMapTileIndex)}" +
            "&TILECOL=${MapTileIndex.getX(pMapTileIndex)}&tk=$key"
}

private fun createTiandituMapView(context: Context): MapView {
    val appContext = context.applicationContext
    Configuration.getInstance().apply {
        load(appContext, appContext.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        // Identify the app instead of the generic osmdroid agent; keep the
        // tile cache in private app storage so no storage permission is needed.
        userAgentValue = BuildConfig.APPLICATION_ID
        osmdroidBasePath = File(appContext.cacheDir, "osmdroid")
        osmdroidTileCache = File(osmdroidBasePath, "tiles")
    }
    return MapView(context).apply {
        setMultiTouchControls(true)
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        setTilesScaledToDpi(true)
        setMinZoomLevel(3.0)
        setMaxZoomLevel(18.0)
        val key = BuildConfig.TIANDITU_KEY
        if (key.isNotBlank()) {
            setTileSource(TiandituTileSource("vec", key))
            // Place-name annotation layer drawn over the vector base map.
            overlays.add(
                TilesOverlay(MapTileProviderBasic(appContext, TiandituTileSource("cva", key)), appContext).apply {
                    setLoadingBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setLoadingLineColor(android.graphics.Color.TRANSPARENT)
                }
            )
            overlays.add(CopyrightOverlay(appContext).apply { setTextSize(9) })
        } else {
            // Without a key never fall back to a third-party default tile server.
            setUseDataConnection(false)
        }
        controller.setZoom(4.0)
        controller.setCenter(GeoPoint(35.0, 105.0))
    }
}

@Composable
private fun TiandituMapView(vm: TelemetryViewModel, showWaypoints: Boolean, showTrack: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember { createTiandituMapView(context) }
    val dynamicOverlays = remember { mutableListOf<Overlay>() }
    var lastRenderedSignature by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var lastFittedSignature by remember { mutableIntStateOf(Int.MIN_VALUE) }
    val waypointSnapshot = vm.waypoints.toList()
    val trackSnapshot = vm.trackPoints.toList()
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onDetach()
        }
    }
    AndroidView(
        // osmdroid draws tiles and overlays through canvas transforms without
        // clipping to its own bounds. Inside Compose that paints over the rest
        // of the dialog, so host it in a FrameLayout, which clips its children.
        factory = { ctx ->
            FrameLayout(ctx).apply {
                clipChildren = true
                clipToPadding = true
                (mapView.parent as? ViewGroup)?.removeView(mapView)
                addView(mapView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
        },
        modifier = modifier.fillMaxSize().clipToBounds(),
        update = { _ ->
            val view = mapView
            fun geo(point: NavigationPoint): GeoPoint {
                val (latitude, longitude) = point.toWgs84ForDisplay()
                return GeoPoint(latitude, longitude)
            }
            fun marker(position: GeoPoint, title: String, snippet: String? = null) = Marker(view).apply {
                this.position = position
                this.title = title
                this.snippet = snippet
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }

            val focus = when {
                vm.vehicleGpsNavigationReady -> GeoPoint(vm.latitude, vm.longitude)
                vm.phoneLocationValid -> geo(NavigationPoint(vm.phoneLatitude, vm.phoneLongitude, 0f, 0L, vm.phoneCoordinateSystem))
                waypointSnapshot.isNotEmpty() -> geo(waypointSnapshot.last().point)
                trackSnapshot.isNotEmpty() -> geo(trackSnapshot.last())
                else -> null
            }
            // Re-fit the camera only when the mission content changes, so the
            // operator's own pan/zoom is not reset on every metre of movement.
            val contentSignature = listOf(
                showWaypoints, showTrack, waypointSnapshot.hashCode(), trackSnapshot.size,
                vm.navigationMissionMode, vm.vehicleGpsNavigationReady, vm.phoneLocationValid
            ).hashCode()
            val renderSignature = listOf(
                contentSignature, trackSnapshot.hashCode(), vm.trackPlaybackIndex, vm.navigationTrackIndex,
                vm.activeWaypointIndex,
                (focus?.latitude?.times(100000.0))?.roundToInt(), (focus?.longitude?.times(100000.0))?.roundToInt()
            ).hashCode()
            if (renderSignature == lastRenderedSignature) return@AndroidView
            lastRenderedSignature = renderSignature

            view.overlays.removeAll(dynamicOverlays)
            dynamicOverlays.clear()
            val visiblePoints = mutableListOf<GeoPoint>()
            if (showTrack && trackSnapshot.isNotEmpty()) {
                val line = trackSnapshot.map(::geo)
                visiblePoints += line
                dynamicOverlays += Polyline(view).apply {
                    setPoints(line)
                    outlinePaint.color = android.graphics.Color.rgb(0, 229, 255)
                    outlinePaint.strokeWidth = 7f
                }
                trackSnapshot.getOrNull(vm.trackPlaybackIndex)?.let { playbackPoint ->
                    dynamicOverlays += marker(geo(playbackPoint), "轨迹回放 ${vm.trackPlaybackIndex + 1}/${trackSnapshot.size}")
                }
                if (vm.navigationMissionMode == NavigationMissionMode.TRACK_FOLLOW) {
                    trackSnapshot.getOrNull(vm.navigationTrackIndex)?.let { targetPoint ->
                        dynamicOverlays += marker(geo(targetPoint), "当前跟随目标 ${vm.navigationTrackIndex + 1}/${trackSnapshot.size}")
                    }
                }
            }
            if (showWaypoints) {
                waypointSnapshot.forEachIndexed { index, waypoint ->
                    val position = geo(waypoint.point)
                    visiblePoints += position
                    dynamicOverlays += marker(position, waypoint.name, if (index == vm.activeWaypointIndex) "当前目标" else "车辆航点")
                }
            }
            if (vm.navigationMissionMode == NavigationMissionMode.RETURN_HOME) {
                vm.navigationHomePoint?.let { home ->
                    val homePosition = geo(home)
                    visiblePoints += homePosition
                    dynamicOverlays += marker(homePosition, "HOME · 返航目标")
                }
            }
            if (focus != null) {
                visiblePoints += focus
                dynamicOverlays += marker(focus, if (vm.vehicleGpsNavigationReady) "车辆当前位置" else "手机当前位置")
            }
            view.overlays.addAll(dynamicOverlays)
            view.invalidate()

            if (contentSignature != lastFittedSignature && visiblePoints.isNotEmpty()) {
                lastFittedSignature = contentSignature
                fun fitAllContent() {
                    runCatching {
                        val latitudeSpan = visiblePoints.maxOf { it.latitude } - visiblePoints.minOf { it.latitude }
                        val longitudeSpan = visiblePoints.maxOf { it.longitude } - visiblePoints.minOf { it.longitude }
                        if (visiblePoints.size == 1 || (latitudeSpan < .00001 && longitudeSpan < .00001)) {
                            view.controller.setZoom(17.0)
                            view.controller.setCenter(visiblePoints.last())
                        } else {
                            val paddingPx = (minOf(view.width, view.height) * .12f).roundToInt().coerceAtLeast(32)
                            view.zoomToBoundingBox(BoundingBox.fromGeoPointsSafe(visiblePoints), false, paddingPx)
                        }
                    }
                }
                if (view.width > 0 && view.height > 0) fitAllContent()
                else view.addOnFirstLayoutListener { _, _, _, _, _ -> fitAllContent() }
            }
        }
    )
}

@Composable
private fun TrackPreview(points: List<NavigationPoint>, modifier: Modifier = Modifier) {
    Canvas(modifier.background(Color(0xE0030912), RoundedCornerShape(8.dp)).border(1.dp, Cyan.copy(alpha = .25f), RoundedCornerShape(8.dp))) {
        val step = (size.minDimension / 10f).coerceAtLeast(14.dp.toPx())
        var x = 0f
        while (x <= size.width) { drawLine(Cyan.copy(alpha = .06f), Offset(x, 0f), Offset(x, size.height), 1f); x += step }
        var y = 0f
        while (y <= size.height) { drawLine(Cyan.copy(alpha = .06f), Offset(0f, y), Offset(size.width, y), 1f); y += step }
        if (points.isNotEmpty()) {
            val minLat = points.minOf { it.latitude }; val maxLat = points.maxOf { it.latitude }
            val minLon = points.minOf { it.longitude }; val maxLon = points.maxOf { it.longitude }
            val latSpan = (maxLat - minLat).coerceAtLeast(.000001)
            val lonSpan = (maxLon - minLon).coerceAtLeast(.000001)
            val padding = 18.dp.toPx()
            val plotted = points.map { point ->
                Offset(
                    padding + ((point.longitude - minLon) / lonSpan).toFloat() * (size.width - padding * 2f),
                    size.height - padding - ((point.latitude - minLat) / latSpan).toFloat() * (size.height - padding * 2f)
                )
            }
            for (index in 1 until plotted.size) drawLine(Green, plotted[index - 1], plotted[index], 2.dp.toPx(), StrokeCap.Round)
            drawCircle(Cyan, 4.dp.toPx(), plotted.first())
            drawCircle(Pink, 5.dp.toPx(), plotted.last())
        } else {
            drawContext.canvas.nativeCanvas.drawText("等待轨迹数据", center.x, center.y, AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                textAlign = AndroidPaint.Align.CENTER; color = android.graphics.Color.GRAY; textSize = 10.sp.toPx()
            })
        }
    }
}

@Composable
private fun SettingsDialog(vm: TelemetryViewModel, onOpenOta: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var sliderSpeed by remember(vm.speedLimit) { mutableFloatStateOf(vm.speedLimit.toFloat()) }
    var stopDistance by remember(vm.obstacleStopDistanceM) { mutableFloatStateOf(vm.obstacleStopDistanceM) }
    var warningDistance by remember(vm.obstacleWarningDistanceM) { mutableFloatStateOf(vm.obstacleWarningDistanceM) }
    var rwrThreshold by remember(vm.rwrMotionThresholdPercent) { mutableFloatStateOf(vm.rwrMotionThresholdPercent.toFloat()) }
    var deadZone by remember(vm.joystickDeadZonePercent) { mutableFloatStateOf(vm.joystickDeadZonePercent.toFloat()) }
    var steeringGain by remember(vm.steeringGainPercent) { mutableFloatStateOf(vm.steeringGainPercent.toFloat()) }
    var tiltDeadZone by remember(vm.phoneTiltDeadZoneDegrees) { mutableFloatStateOf(vm.phoneTiltDeadZoneDegrees.toFloat()) }
    var tiltFullScale by remember(vm.phoneTiltFullScaleDegrees) { mutableFloatStateOf(vm.phoneTiltFullScaleDegrees.toFloat()) }
    var controlKeyInput by remember { mutableStateOf("") }
    var nodeOtaPasswordInput by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(.84f).fillMaxHeight(.92f)
                .background(Brush.linearGradient(listOf(Color(0xFF11172A), Color(0xFF070A12))), RoundedCornerShape(16.dp))
                .border(1.dp, Pink.copy(alpha = .75f), RoundedCornerShape(16.dp))
                .padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("⚙ CONTROL SETTINGS", color = Pink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                Text("CAR-WIFI", color = Cyan, fontSize = 10.sp, maxLines = 1)
            }
            Text("控制方式", color = Color.LightGray, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SelectorTab("方向键", vm.controlStyle == 0, Modifier.weight(1f)) { vm.changeControlStyle(0) }
                SelectorTab("圆形摇杆", vm.controlStyle == 1, Modifier.weight(1f)) { vm.changeControlStyle(1) }
                SelectorTab("手机姿态", vm.controlStyle == 2, Modifier.weight(1f)) { vm.changeControlStyle(2) }
            }
            Text("速度上限", color = Color.LightGray, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${sliderSpeed.roundToInt()}%", color = Pink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(72.dp), maxLines = 1)
                Slider(
                    value = sliderSpeed,
                    onValueChange = { sliderSpeed = it },
                    onValueChangeFinished = { vm.changeSpeedLimit(sliderSpeed.roundToInt()) },
                    valueRange = 10f..100f,
                    steps = 8,
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Pink,
                        activeTrackColor = Pink,
                        activeTickColor = Color.White,
                        inactiveTrackColor = Color(0xFF263449),
                        inactiveTickColor = Cyan.copy(alpha = .45f)
                    )
                )
            }
            Row(Modifier.fillMaxWidth().padding(start = 72.dp, end = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("10%", color = Color.Gray, fontSize = 10.sp)
                Text("50%", color = Color.Gray, fontSize = 10.sp)
                Text("100%", color = Color.Gray, fontSize = 10.sp)
            }
            Text("松开滑块后保存；前进/后退最大输出为 ±${sliderSpeed.roundToInt()}%，转向动力独立。", color = Color.Gray, fontSize = 10.sp, modifier = Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Column(
                Modifier.fillMaxWidth().background(Color(0x66050912), RoundedCornerShape(12.dp))
                    .border(1.dp, Pink.copy(alpha = .30f), RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("驾驶响应", color = Pink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectorTab("常规模式", !vm.precisionDriveMode, Modifier.weight(1f)) { vm.setPrecisionDriveMode(context, false) }
                    SelectorTab("低速精准", vm.precisionDriveMode, Modifier.weight(1f)) { vm.setPrecisionDriveMode(context, true) }
                }
                Text(
                    "模式说明：常规模式保留完整动力；低速精准将行进输出缩放至 45%、转向缩放至 65%，适合狭窄区域微调。",
                    color = Color.Gray,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("摇杆死区  ${deadZone.roundToInt()}%", color = Color.LightGray, fontSize = 11.sp)
                Text(
                    "忽略摇杆中心 ±${deadZone.roundToInt()}% 的轻微偏移；数值越大越不易漂移，但起步响应会稍慢。",
                    color = Color.Gray,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Slider(
                    value = deadZone,
                    onValueChange = { deadZone = it },
                    onValueChangeFinished = { vm.setJoystickDeadZone(context, deadZone.roundToInt()) },
                    valueRange = 0f..25f,
                    steps = 4,
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Color(0xFF263449))
                )
                Text("转向增益  ${steeringGain.roundToInt()}%", color = Color.LightGray, fontSize = 11.sp)
                Text(
                    "仅调整左右转向力度：100% 为标准，低于 100% 更柔和，高于 100% 转向更有力。",
                    color = Color.Gray,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Slider(
                    value = steeringGain,
                    onValueChange = { steeringGain = it },
                    onValueChangeFinished = { vm.setSteeringGain(context, steeringGain.roundToInt()) },
                    valueRange = 60f..140f,
                    steps = 7,
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    colors = SliderDefaults.colors(thumbColor = Pink, activeTrackColor = Pink, inactiveTrackColor = Color(0xFF263449))
                )
                Text("姿态死区  ${tiltDeadZone.roundToInt()}°", color = Color.LightGray, fontSize = 11.sp)
                Text(
                    "手机倾角小于死区时输出归零，避免手持抖动造成车辆缓慢移动。",
                    color = Color.Gray,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Slider(
                    value = tiltDeadZone,
                    onValueChange = { tiltDeadZone = it },
                    onValueChangeFinished = {
                        vm.setPhoneTiltDeadZone(tiltDeadZone.roundToInt())
                        tiltFullScale = tiltFullScale.coerceAtLeast(vm.phoneTiltDeadZoneDegrees + 8f)
                    },
                    valueRange = 2f..12f,
                    steps = 9,
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Color(0xFF263449))
                )
                Text("姿态满量程  ${tiltFullScale.roundToInt()}°", color = Color.LightGray, fontSize = 11.sp)
                Text(
                    "达到该倾角时输出到当前速度上限；角度越小，姿态控制越灵敏。",
                    color = Color.Gray,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Slider(
                    value = tiltFullScale,
                    onValueChange = { tiltFullScale = it.coerceAtLeast(tiltDeadZone + 8f) },
                    onValueChangeFinished = { vm.setPhoneTiltFullScale(tiltFullScale.roundToInt()) },
                    valueRange = 14f..40f,
                    steps = 25,
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                    colors = SliderDefaults.colors(thumbColor = Pink, activeTrackColor = Pink, inactiveTrackColor = Color(0xFF263449))
                )
                Text("参数会自动保存；每次切换模式或调整完成时，APP 会先发送停车指令。", color = Cyan.copy(alpha = .72f), fontSize = 8.sp, lineHeight = 10.sp)
            }
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x88050912), RoundedCornerShape(12.dp))
                    .border(1.dp, Cyan.copy(alpha = .38f), RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("LD14 避障保护", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(vm.obstacleAvoidanceStatus, color = if (vm.obstacleAvoidanceEnabled) Green else Color.Gray, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectorTab("关闭", !vm.obstacleAvoidanceEnabled, Modifier.weight(1f)) { vm.setObstacleAvoidanceEnabled(context, false) }
                    SelectorTab("启用", vm.obstacleAvoidanceEnabled, Modifier.weight(1f)) { vm.setObstacleAvoidanceEnabled(context, true) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectorTab("仅预警", vm.obstacleActionMode == 0, Modifier.weight(1f)) { vm.setObstacleActionMode(context, 0) }
                    SelectorTab("辅助制动", vm.obstacleActionMode == 1, Modifier.weight(1f)) { vm.setObstacleActionMode(context, 1) }
                }
                Text("停车距离  ${"%.2f".format(stopDistance)} m", color = Color.LightGray, fontSize = 11.sp)
                Slider(
                    value = stopDistance,
                    onValueChange = {
                        stopDistance = it
                        if (warningDistance < it + .10f) warningDistance = (it + .10f).coerceAtMost(3f)
                    },
                    onValueChangeFinished = {
                        vm.setObstacleStopDistance(context, stopDistance)
                        vm.setObstacleWarningDistance(context, warningDistance)
                    },
                    valueRange = .20f..2.00f,
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                    colors = SliderDefaults.colors(thumbColor = Pink, activeTrackColor = Pink, inactiveTrackColor = Color(0xFF263449))
                )
                Text("预警距离  ${"%.2f".format(warningDistance)} m", color = Color.LightGray, fontSize = 11.sp)
                Slider(
                    value = warningDistance.coerceAtLeast(stopDistance + .10f),
                    onValueChange = { warningDistance = it },
                    onValueChangeFinished = { vm.setObstacleWarningDistance(context, warningDistance) },
                    valueRange = (stopDistance + .10f).coerceAtMost(2.10f)..3.00f,
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                    colors = SliderDefaults.colors(thumbColor = Yellow, activeTrackColor = Yellow, inactiveTrackColor = Color(0xFF263449))
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectorTab("后向保护关闭", !vm.rearObstacleProtectionEnabled, Modifier.weight(1f)) { vm.setRearObstacleProtectionEnabled(context, false) }
                    SelectorTab("后向保护启用", vm.rearObstacleProtectionEnabled, Modifier.weight(1f)) { vm.setRearObstacleProtectionEnabled(context, true) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectorTab("侧向保护关闭", !vm.sideObstacleProtectionEnabled, Modifier.weight(1f)) { vm.setSideObstacleProtectionEnabled(context, false) }
                    SelectorTab("侧向保护启用", vm.sideObstacleProtectionEnabled, Modifier.weight(1f)) { vm.setSideObstacleProtectionEnabled(context, true) }
                }
                Text("RWR 运动预警阈值  ${rwrThreshold.roundToInt()}%", color = Color.LightGray, fontSize = 11.sp)
                Slider(
                    value = rwrThreshold,
                    onValueChange = { rwrThreshold = it },
                    onValueChangeFinished = { vm.setRwrMotionThreshold(context, rwrThreshold.roundToInt()) },
                    valueRange = 10f..60f,
                    steps = 9,
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                    colors = SliderDefaults.colors(thumbColor = Cyan, activeTrackColor = Cyan, inactiveTrackColor = Color(0xFF263449))
                )
                val frontText = vm.nearestFrontObstacleM?.let { "%.2f m".format(it) } ?: "--"
                val rearText = vm.nearestRearObstacleM?.let { "%.2f m".format(it) } ?: "--"
                val leftText = vm.nearestLeftObstacleM?.let { "%.2f m".format(it) } ?: "--"
                val rightText = vm.nearestRightObstacleM?.let { "%.2f m".format(it) } ?: "--"
                Text("实时距离  前 $frontText · 后 $rearText · 左 $leftText · 右 $rightText", color = Green, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("辅助制动只拦截驶向危险物体的方向，不会自行转向；仅预警模式不会修改控制输出。", color = Color.Gray, fontSize = 9.sp, lineHeight = 12.sp)
            }
            ImuCalibrationCard(vm)
            Column(
                Modifier.fillMaxWidth().background(Color(0x88050912), RoundedCornerShape(10.dp))
                    .border(1.dp, Cyan.copy(alpha = .35f), RoundedCornerShape(10.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("CONTROL AUTH // 控制认证", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        vm.controlAuthSupported && vm.controlAuthConfigured -> "HMAC-SHA256 已启用"
                        vm.controlAuthRequired -> "车端要求认证，但密钥尚未配置"
                        vm.controlAuthConfigured -> "密钥已保存，当前车端仍使用兼容模式"
                        else -> "当前控制协议 v${vm.mainControlProtocolVersion.takeIf { it > 0 } ?: "--"} 未声明认证能力"
                    },
                    color = if (vm.controlAuthSupported && vm.controlAuthConfigured) Green else Yellow,
                    fontSize = 9.sp
                )
                OutlinedTextField(
                    value = controlKeyInput,
                    onValueChange = { controlKeyInput = it },
                    label = { Text("主板共享控制密钥（至少16字符）", fontSize = 8.sp) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = SecretKeyboardOptions,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.saveControlSharedKey(context, controlKeyInput); controlKeyInput = "" },
                        enabled = controlKeyInput.trim().length >= 16,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan)
                    ) { Text("加密保存", color = Color.Black, fontSize = 9.sp) }
                    Button(
                        onClick = { vm.clearControlSharedKey(context) },
                        enabled = vm.controlAuthConfigured,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A1730))
                    ) { Text("清除密钥", fontSize = 9.sp) }
                }
                Spacer(Modifier.height(4.dp))
                Text("NODE OTA // 副板热点密码", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (vm.nodeOtaPasswordConfigured) "已由 AndroidKeyStore 加密保存" else "未配置：与 GpsImuNode/node_secrets.h 中的密码一致",
                    color = if (vm.nodeOtaPasswordConfigured) Green else Yellow,
                    fontSize = 9.sp
                )
                OutlinedTextField(
                    value = nodeOtaPasswordInput,
                    onValueChange = { nodeOtaPasswordInput = it },
                    label = { Text("CAR-NODE-OTA 热点密码（8–63字符）", fontSize = 8.sp) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    keyboardOptions = SecretKeyboardOptions,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { vm.saveNodeOtaPassword(context, nodeOtaPasswordInput); nodeOtaPasswordInput = "" },
                        enabled = nodeOtaPasswordInput.trim().length in 8..63,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan)
                    ) { Text("加密保存", color = Color.Black, fontSize = 9.sp) }
                    Button(
                        onClick = { vm.clearNodeOtaPassword(context) },
                        enabled = vm.nodeOtaPasswordConfigured,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A1730))
                    ) { Text("清除密码", fontSize = 9.sp) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onOpenOta, colors = ButtonDefaults.buttonColors(containerColor = Cyan)) { Text("OTA升级", color = Color.Black, maxLines = 1) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onDismiss, colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("完成", color = Color.White, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun OtaDialog(vm: TelemetryViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var obsAccessKey by remember { mutableStateOf("") }
    var obsSecretKey by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadObsPersistentConfig() }
    val connectivityManager = remember(context) {
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }
    var nodeNetworkCallback by remember { mutableStateOf<ConnectivityManager.NetworkCallback?>(null) }
    val wifiPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION
    val wifiPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            nodeNetworkCallback?.let { callback ->
                try { connectivityManager.unregisterNetworkCallback(callback) } catch (_: Exception) { }
            }
            nodeNetworkCallback = vm.nodeOtaPassword()?.let { password -> connectToVehicleAp(context, "CAR-NODE-OTA", password, "node", vm) } ?: run { vm.reportNodeWifiFailure("请先在设置中保存副板热点密码"); null }
        } else {
            vm.reportNodeWifiFailure("未获得附近 Wi-Fi 权限，无法自动连接副板")
        }
    }
    fun beginNodeWifiConnection() {
        val granted = ContextCompat.checkSelfPermission(context, wifiPermission) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            nodeNetworkCallback?.let { callback ->
                try { connectivityManager.unregisterNetworkCallback(callback) } catch (_: Exception) { }
            }
            nodeNetworkCallback = vm.nodeOtaPassword()?.let { password -> connectToVehicleAp(context, "CAR-NODE-OTA", password, "node", vm) } ?: run { vm.reportNodeWifiFailure("请先在设置中保存副板热点密码"); null }
        } else {
            wifiPermissionLauncher.launch(wifiPermission)
        }
    }
    LaunchedEffect(vm.nodeWifiConnectRequest) {
        if (vm.nodeWifiConnectRequest > 0) {
            // Give the sensor node enough time to finish switching into AP mode.
            delay(1400)
            beginNodeWifiConnection()
        }
    }
    LaunchedEffect(vm.nodeWifiDisconnectRequest) {
        if (vm.nodeWifiDisconnectRequest > 0) {
            delay(450)
            nodeNetworkCallback?.let { callback ->
                try { connectivityManager.unregisterNetworkCallback(callback) } catch (_: Exception) { }
            }
            nodeNetworkCallback = null
            vm.updateOtaNetwork("main", "副板 OTA AP 已关闭，正在恢复主板连接")
            vm.ensureConnected()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            nodeNetworkCallback?.let { callback ->
                try { connectivityManager.unregisterNetworkCallback(callback) } catch (_: Exception) { }
            }
            vm.updateOtaNetwork("main", "副板 OTA 通道已释放")
            vm.updateOtaNetwork("main", "已退出副板通道，正在恢复主板连接")
            vm.ensureConnected()
            vm.retryPendingObsUpload()
        }
    }
    val mainPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.cacheLocalFirmware(context.applicationContext, uri, "main")
    }
    val nodePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.cacheLocalFirmware(context.applicationContext, uri, "node")
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(.84f).fillMaxHeight(.92f)
                .background(Brush.linearGradient(listOf(Color(0xFF10172A), Color(0xFF050811))), RoundedCornerShape(16.dp))
                .border(1.dp, Cyan.copy(alpha = .75f), RoundedCornerShape(16.dp))
                .padding(18.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("⇧ OTA // 固件升级中心", color = Cyan, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(8.dp))
                Text("协议 v${if (vm.nodeProtocolVersion > 0) vm.nodeProtocolVersion else "--"}", color = Green, fontSize = 11.sp, maxLines = 1)
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OtaRouteBadge("主板通道", "CAR-WIFI · 192.168.4.1", vm.otaNetworkTarget == "main", Cyan, Modifier.weight(1f))
                OtaRouteBadge("副板 OTA 通道", "CAR-NODE-OTA · 192.168.5.1", vm.otaNetworkTarget == "node", Green, Modifier.weight(1f))
            }

            OtaProgressPanel(vm)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).background(Panel, RoundedCornerShape(10.dp)).border(1.dp, Cyan.copy(alpha = .35f), RoundedCornerShape(10.dp)).padding(10.dp)) {
                    Text("主板 SmartCarMain", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text("当前版本  ${vm.firmware}", color = Color.White, fontSize = 11.sp)
                    Text("缓存版本  ${vm.mainCachedVersion.ifBlank { "--" }}", color = if (vm.mainCachedVersion.isBlank()) Color.Gray else Green, fontSize = 9.sp, maxLines = 1)
                    Text("地址  192.168.4.1:8080", color = Color.Gray, fontSize = 9.sp)
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { mainPicker.launch(arrayOf("application/octet-stream", "*/*")) }, enabled = !vm.otaActive, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF263449))) {
                        Text("选择主板 .bin", fontSize = 10.sp)
                    }
                }
                Column(Modifier.weight(1f).background(Panel, RoundedCornerShape(10.dp)).border(1.dp, Green.copy(alpha = .35f), RoundedCornerShape(10.dp)).padding(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("副板 GpsImuNode", color = Green, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("OTA AP", color = if (vm.nodeOtaApActive) Green else Color.Gray, fontSize = 8.sp, maxLines = 1)
                        Spacer(Modifier.width(5.dp))
                        Switch(
                            checked = vm.nodeOtaApActive,
                            onCheckedChange = { enabled ->
                                if (enabled) vm.requestNodeOtaAp() else vm.requestNodeOtaApStop()
                            },
                            enabled = !vm.otaActive && (vm.nodeOtaApActive || (vm.connected && vm.nodeOnline)),
                            modifier = Modifier.size(width = 40.dp, height = 24.dp),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = Green,
                                uncheckedThumbColor = Color.LightGray,
                                uncheckedTrackColor = Color(0xFF263449),
                                disabledCheckedTrackColor = Green.copy(alpha = .45f)
                            )
                        )
                    }
                    Text("当前版本  ${vm.nodeFirmware}", color = Color.White, fontSize = 11.sp)
                    Text("缓存版本  ${vm.nodeCachedVersion.ifBlank { "--" }}", color = if (vm.nodeCachedVersion.isBlank()) Color.Gray else Green, fontSize = 9.sp, maxLines = 1)
                    Text(
                        "热点 ${if (vm.nodeOtaApActive) "已开启" else "已关闭"} · ${if (vm.otaNetworkTarget == "node") "手机已连接" else "手机未连接"}",
                        color = if (vm.nodeOtaApActive) Green else Color.Gray,
                        fontSize = 9.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = {
                                if (vm.otaNetworkTarget == "node") vm.leaveNodeOtaNetwork()
                                else beginNodeWifiConnection()
                            },
                            enabled = !vm.otaActive && (vm.nodeOtaApActive || vm.otaNetworkTarget == "node"),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Pink)
                        ) {
                            Text(
                                when {
                                    vm.otaNetworkTarget == "node" -> "返回主板"
                                    else -> "连接副板AP"
                                },
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(onClick = { nodePicker.launch(arrayOf("application/octet-stream", "*/*")) }, enabled = !vm.otaActive, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF263449))) {
                            Text("选择.bin", fontSize = 9.sp, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(vm.nodeWifiStatus, color = if (vm.otaNetworkTarget == "node") Green else Yellow, fontSize = 8.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }

            Text("华为云 OBS · AndroidKeyStore安全凭证", color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(
                "${ObsConfig.BUCKET_NAME} · ${ObsConfig.REGION} · ${if (vm.obsCredentialConfigured) "运行时凭证已加密保存" else "未配置运行时凭证"}",
                color = if (vm.obsCredentialConfigured) Green else Yellow,
                fontSize = 9.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!vm.obsCredentialConfigured) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = obsAccessKey,
                        onValueChange = { obsAccessKey = it },
                        label = { Text("Access Key ID", fontSize = 8.sp) },
                        singleLine = true,
                        keyboardOptions = AsciiKeyboardOptions,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = obsSecretKey,
                        onValueChange = { obsSecretKey = it },
                        label = { Text("Secret Access Key", fontSize = 8.sp) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = SecretKeyboardOptions,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        vm.saveObsCredentials(obsAccessKey, obsSecretKey)
                        obsAccessKey = ""; obsSecretKey = ""
                    },
                    enabled = !vm.obsCredentialConfigured && obsAccessKey.isNotBlank() && obsSecretKey.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Green, disabledContainerColor = Color(0xFF263449))
                ) { Text("加密保存 OBS 凭证", color = Color.Black, fontSize = 9.sp, maxLines = 1) }
                Button(
                    onClick = vm::clearObsCredentials,
                    enabled = vm.obsCredentialConfigured && !vm.otaActive,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3A1730))
                ) { Text("清除OBS凭证", fontSize = 9.sp, maxLines = 1) }
            }
            // Save/clear result right under the buttons; it used to appear only far
            // below the connectivity test, so a failed save looked like nothing happened.
            if (vm.obsTestStatus.contains("凭证")) {
                Text(vm.obsTestStatus, color = if (vm.obsTestStatus.contains("失败")) Red else Green, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorTab("主板固件", vm.obsDownloadTarget == "main", Modifier.weight(1f)) {
                    if (!vm.otaActive) vm.selectObsDownloadTarget("main")
                }
                SelectorTab("副板固件", vm.obsDownloadTarget == "node", Modifier.weight(1f)) {
                    if (!vm.otaActive) vm.selectObsDownloadTarget("node")
                }
            }
            Button(
                onClick = vm::testObsConnectivity,
                enabled = !vm.obsTestRunning && !vm.otaActive,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, disabledContainerColor = Color(0xFF263449))
            ) {
                Text(if (vm.obsTestRunning) "正在测试 OBS…" else "测试 OBS 连通性", color = if (vm.obsTestRunning) Color.LightGray else Color.Black, fontSize = 10.sp, maxLines = 1)
            }
            Text(
                vm.obsTestStatus,
                color = when {
                    vm.obsTestRunning -> Cyan
                    vm.obsTestStatus.contains("正常") -> Green
                    vm.obsTestStatus.contains("已响应") -> Yellow
                    vm.obsTestStatus.contains("失败") -> Red
                    else -> Color.Gray
                },
                fontSize = 9.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::downloadObsFirmware, enabled = !vm.otaActive, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF263449))) {
                    Text("下载并校验${if (vm.obsDownloadTarget == "main") "主板" else "副板"}固件", fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(onClick = vm::flashCachedFirmware, enabled = !vm.otaActive, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Green, disabledContainerColor = Color(0xFF263449))) {
                    Text("刷入已缓存固件", color = Color.Black, fontSize = 10.sp)
                }
            }
            if (vm.cachedFirmwareTarget.isNotBlank()) {
                Text("缓存：${vm.cachedFirmwareTarget} · ${vm.cachedFirmwareVersion}", color = Cyan, fontSize = 10.sp)
            }
            Button(
                onClick = vm::uploadCachedFirmwareToObs,
                enabled = !vm.obsUploadRunning && vm.cachedFirmwareTarget.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Pink, disabledContainerColor = Color(0xFF263449))
            ) {
                Text(if (vm.obsUploadRunning) "正在发布到 OBS…" else "发布缓存固件到 OBS（覆盖云端清单）", fontSize = 10.sp, maxLines = 1)
            }
            Text(vm.obsUploadStatus, color = if (vm.obsUploadStatus.contains("成功")) Green else Yellow, fontSize = 9.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "升级前检查：${vm.otaPreflightStatus}",
                color = when {
                    vm.otaPreflightStatus.startsWith("通过") -> Green
                    vm.otaPreflightStatus.startsWith("失败") -> Red
                    else -> Color.Gray
                },
                fontSize = 9.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(vm.otaStatus, color = Yellow, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("副板升级：点击“开启并连接AP”后，APP会命令副板启动热点并自动请求连接。Android 10及以上首次切换时需确认系统Wi-Fi弹窗；连接成功后通道会自动标记为“副板 OTA 通道”。", color = Color.Gray, fontSize = 9.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("打开WiFi设置", color = Cyan) }
                TextButton(onClick = onDismiss) { Text("关闭", color = Pink) }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun connectToVehicleAp(
    context: Context,
    ssid: String,
    password: String,
    target: String,
    vm: TelemetryViewModel
): ConnectivityManager.NetworkCallback? {
    val appContext = context.applicationContext
    val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    vm.suspendMainConnectionForNodeOta()
    vm.updateOtaNetwork("main", "正在请求连接 $ssid…")

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        return try {
            val configuration = WifiConfiguration().apply {
                SSID = "\"$ssid\""
                preSharedKey = "\"$password\""
                allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK)
            }
            val networkId = wifiManager.addNetwork(configuration)
            require(networkId >= 0) { "系统拒绝添加 Wi-Fi 网络" }
            wifiManager.disconnect()
            wifiManager.enableNetwork(networkId, true)
            wifiManager.reconnect()
            vm.updateOtaNetwork(target, "已请求连接 $ssid")
            null
        } catch (e: Exception) {
            vm.reportNodeWifiFailure("副板 Wi-Fi 连接失败：${e.message ?: e.javaClass.simpleName}")
            vm.ensureConnected()
            null
        }
    }

    return try {
        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(ssid)
            .setWpa2Passphrase(password)
            .build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                vm.updateOtaNetwork(target, "已连接 $ssid · 副板 OTA 通道就绪", network)
            }

            override fun onUnavailable() {
                vm.reportNodeWifiFailure("未找到 $ssid，请确认副板 AP 已启动")
                vm.ensureConnected()
            }

            override fun onLost(network: Network) {
                vm.updateOtaNetwork("main", "副板 OTA 通道已断开，正在恢复主板连接")
                vm.ensureConnected()
            }
        }
        connectivityManager.requestNetwork(request, callback)
        callback
    } catch (e: Exception) {
        vm.reportNodeWifiFailure("副板 Wi-Fi 请求失败：${e.message ?: e.javaClass.simpleName}")
        vm.ensureConnected()
        null
    }
}

@Composable
private fun OtaProgressPanel(vm: TelemetryViewModel) {
    val stages = listOf(
        OtaPhase.PREFLIGHT, OtaPhase.DOWNLOAD, OtaPhase.VERIFY, OtaPhase.CONNECT,
        OtaPhase.TRANSFER, OtaPhase.REBOOT, OtaPhase.CONFIRM, OtaPhase.COMPLETE
    )
    val currentIndex = stages.indexOf(vm.otaPhase)
    Column(
        Modifier.fillMaxWidth()
            .background(Color(0xB3060B16), RoundedCornerShape(10.dp))
            .border(1.dp, (if (vm.otaPhase == OtaPhase.FAILED) Red else Cyan).copy(alpha = .38f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("OTA MISSION // 升级任务", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Text(
                if (vm.otaActiveTarget.isBlank()) vm.otaPhase.label else "${vm.otaActiveTarget.uppercase()} · ${vm.otaPhase.label}",
                color = when (vm.otaPhase) { OtaPhase.COMPLETE -> Green; OtaPhase.FAILED -> Red; else -> Yellow },
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            stages.forEachIndexed { index, stage ->
                val reached = currentIndex >= index && vm.otaPhase != OtaPhase.FAILED
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(9.dp).background(
                            when {
                                vm.otaPhase == OtaPhase.FAILED && index == 0 -> Red
                                reached -> Green
                                else -> Color(0xFF344056)
                            }, CircleShape
                        )
                    )
                    Text(stage.label, color = if (reached) Color.White else Color.Gray, fontSize = 7.sp, maxLines = 1)
                }
            }
        }
        LinearProgressIndicator(
            progress = { vm.otaProgress },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = when (vm.otaPhase) { OtaPhase.FAILED -> Red; OtaPhase.COMPLETE -> Green; else -> Cyan },
            trackColor = Color(0xFF172235)
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(vm.otaStatus, color = Color.LightGray, fontSize = 8.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (vm.otaTotalBytes > 0L) {
                val transferredKb = vm.otaTransferredBytes / 1024L
                val totalKb = vm.otaTotalBytes / 1024L
                Text(
                    "$transferredKb/$totalKb KB · ${"%.1f".format(vm.otaTransferSpeedKbps)} KB/s" +
                        if (vm.otaEtaSeconds > 0) " · ${vm.otaEtaSeconds}s" else "",
                    color = Cyan,
                    fontSize = 8.sp,
                    maxLines = 1
                )
            }
        }
        Text("最近结果：${vm.otaLastResult}", color = Color.Gray, fontSize = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun OtaRouteBadge(title: String, address: String, active: Boolean, accent: Color, modifier: Modifier) {
    Row(
        modifier.height(42.dp)
            .background(if (active) accent.copy(alpha = .13f) else Color(0x99101829), RoundedCornerShape(8.dp))
            .border(1.dp, if (active) accent else Color.White.copy(alpha = .12f), RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(Modifier.size(8.dp).background(if (active) accent else Color.DarkGray, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (active) accent else Color.LightGray, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(address, color = Color.Gray, fontSize = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (active) "当前" else "待机", color = if (active) Green else Color.Gray, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ImuCalibrationCard(vm: TelemetryViewModel) {
    val cal = vm.imuCalibration
    val accent = when {
        cal.state == ImuCalibrationStatus.STATE_FAILED -> Pink
        cal.running -> Yellow
        cal.recommended -> Yellow
        else -> Green
    }
    Column(
        Modifier.fillMaxWidth().background(Color(0x88050912), RoundedCornerShape(10.dp))
            .border(1.dp, accent.copy(alpha = .45f), RoundedCornerShape(10.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("IMU CALIBRATION // 姿态校准", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
            Text("MPU6050 · 副板 ${vm.nodeFirmware}", color = Color.Gray, fontSize = 9.sp, maxLines = 1)
        }
        Text(
            if (vm.imuCalibrationSupported) cal.headline() else "副板固件不支持校准（需 1.8.0 以上）",
            color = if (vm.imuCalibrationSupported) accent else Color.Gray,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        if (cal.running) {
            LinearProgressIndicator(
                progress = { cal.progressPercent / 100f },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = Yellow,
                trackColor = Color(0xFF263449)
            )
        }
        if (vm.imuCalibrationSupported) {
            val bias = cal.gyroBiasDps
            Text(
                "陀螺零偏  X %+.2f · Y %+.2f · Z %+.2f °/s · ${ImuCalibrationStatus.sourceText(cal.biasSource)}"
                    .format(bias[0], bias[1], bias[2]),
                color = Color.LightGray, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                (if (cal.levelValid) "水平偏置  横滚 %+.2f° · 俯仰 %+.2f°".format(cal.levelRollDeg, cal.levelPitchDeg)
                else "水平偏置  未校准") +
                    "  ·  芯片 %.1f°C（校准时 %.1f°C）· 已校准 ${cal.calibrationCount} 次"
                        .format(cal.temperatureC, cal.calibrationTemperatureC),
                color = Color.LightGray, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            "把车停在平地上，按下后 3 秒内不要碰车。会同时测陀螺零偏（消除航向漂移）和安装倾角（横滚/俯仰归零），结果保存在副板，重启后仍有效。",
            color = Color.Gray, fontSize = 9.sp, lineHeight = 12.sp
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                vm.imuCalibrationMessage,
                color = if (cal.state == ImuCalibrationStatus.STATE_FAILED) Pink else Green,
                fontSize = 9.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { vm.requestImuCalibration() },
                enabled = vm.connected && vm.nodeOnline && vm.imuCalibrationSupported && !cal.running,
                colors = ButtonDefaults.buttonColors(containerColor = Cyan)
            ) { Text(if (cal.running) "校准中…" else "开始校准", color = Color.Black, fontSize = 9.sp, maxLines = 1) }
        }
    }
}

@Composable
private fun VoltageDialog(vm: TelemetryViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0B1020),
        title = { Text("⚡ VOLTAGE // 电压", color = Pink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Text("当前电压  %.2f V".format(vm.battery), color = Pink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                TrendChart(vm.batteryHistory, Pink, "电压趋势", "V")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = Cyan) } }
    )
}

@Composable
private fun ClimateDialog(vm: TelemetryViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0B1020),
        title = { Text("♨ CLIMATE // 温湿度", color = Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            // Side by side: stacked, the two charts exceed a landscape phone's dialog height.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { TrendChart(vm.temperatureHistory, Cyan, "温度  %.1f°C".format(vm.temperature), "°C") }
                Column(Modifier.weight(1f)) { TrendChart(vm.humidityHistory, Green, "湿度  %.0f%%".format(vm.humidity), "%") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = Cyan) } }
    )
}

@Composable
private fun StatusBarGraph(label: String, value: Int, color: Color, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.Gray, fontSize = 10.sp)
            Text("${if (value > 0) "FWD" else if (value < 0) "REV" else "STOP"}  $value%", color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(14.dp)) {
            val radius = CornerRadius(4.dp.toPx())
            drawRoundRect(Color(0xFF172033), cornerRadius = radius)
            val centerX = size.width / 2f
            val span = centerX * (kotlin.math.abs(value).coerceIn(0, 100) / 100f)
            if (span > 0f) {
                val start = if (value >= 0) centerX else centerX - span
                drawRoundRect(color.copy(alpha = .85f), topLeft = Offset(start, 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(span, size.height - 2.dp.toPx()), cornerRadius = radius)
            }
            for (i in 0..4) {
                val x = size.width * i / 4f
                drawLine(Color.White.copy(alpha = if (i == 2) .8f else .22f), Offset(x, 2.dp.toPx()), Offset(x, size.height - 2.dp.toPx()), if (i == 2) 1.5.dp.toPx() else 1.dp.toPx())
            }
        }
    }
}

@Composable
private fun StatusBarItem(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 2.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Text(label, color = Color.Gray, fontSize = 8.sp, lineHeight = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = color, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ControlPanel(vm: TelemetryViewModel, modifier: Modifier) {
    BoxWithConstraints(modifier.background(Brush.linearGradient(listOf(Color(0xF0101220), Color(0xF0060911))), RoundedCornerShape(14.dp)).border(1.dp, Pink.copy(alpha = .68f), RoundedCornerShape(14.dp)).padding(8.dp)) {
        val compact = maxHeight < 410.dp
        CyberPanelChrome(Pink, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Title and control-style switch share one row so the control
            // surface keeps enough height for all three D-pad rows.
            Row(Modifier.fillMaxWidth().height(if (compact) 24.dp else 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(4.dp).height(if (compact) 15.dp else 18.dp).background(Pink, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(6.dp))
                Text(
                    "DRIVE // 驾驶",
                    color = Pink,
                    fontSize = if (compact) 8.5.sp else 10.5.sp,
                    lineHeight = if (compact) 10.sp else 12.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(Modifier.height(if (compact) 22.dp else 26.dp)) { DriveStyleSwitch(vm, compact) }
            }
            Spacer(Modifier.height(if (compact) 3.dp else 5.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                // Size the controls from the space actually left, not a guess.
                val dPadButtonSize = minOf((maxHeight - 8.dp) / 3f, (maxWidth - 8.dp) / 3f)
                    .coerceIn(28.dp, if (compact) 46.dp else 54.dp)
                val joystickSize = minOf(maxHeight, maxWidth).coerceAtMost(if (compact) 150.dp else 180.dp)
                when (vm.controlStyle) {
                    0 -> DirectionPad(vm, dPadButtonSize)
                    1 -> CircularJoystick(vm, joystickSize)
                    else -> PhoneAttitudeControl(vm, Modifier.fillMaxSize())
                }
            }
            Text(
                if (vm.emergencyStopActive) "E-STOP LOCKED  ·  控制输出已锁定" else "VX ${vm.vx}   VY ${vm.vy}   LIMIT ${vm.speedLimit}%",
                color = if (vm.emergencyStopActive) Red else Cyan,
                fontSize = if (compact) 9.sp else 11.sp,
                lineHeight = if (compact) 11.sp else 13.sp,
                fontWeight = if (vm.emergencyStopActive) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
            Row(
                Modifier.fillMaxWidth().height(if (compact) 70.dp else 92.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EStopButton(
                    latched = vm.emergencyStopActive,
                    onEngage = { if (!vm.emergencyStopActive) vm.toggleEmergencyStop() },
                    onRelease = { if (vm.emergencyStopActive) vm.toggleEmergencyStop() },
                    // Circle + 6dp gap + one 12sp caption line must fit the 70/92dp row.
                    diameter = if (compact) 50.dp else 68.dp,
                    modifier = Modifier.weight(1f),
                )
                CyberDriveAction(
                    "HORN",
                    "鸣笛",
                    if (vm.buzzer) "PULSE" else "HORN",
                    if (vm.buzzer) Yellow else Cyan,
                    Modifier.weight(1f).fillMaxHeight(),
                    vm::soundHorn,
                )
            }
        }
    }
}

@Composable
private fun DriveStyleSwitch(vm: TelemetryViewModel, compact: Boolean) {
    Row(
        Modifier.width(if (compact) 126.dp else 150.dp).fillMaxHeight().background(Color(0xFF090F1A), RoundedCornerShape(6.dp)).border(1.dp, Pink.copy(alpha = .28f), RoundedCornerShape(6.dp)).padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf("方向键", "摇杆", "姿态").forEachIndexed { index, label ->
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (vm.controlStyle == index) Pink.copy(alpha = .22f) else Color.Transparent, RoundedCornerShape(4.dp))
                    .pointerInput(index) { detectTapGestures { vm.changeControlStyle(index) } },
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (vm.controlStyle == index) Pink else Color.Gray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CyberDriveAction(
    icon: String,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier.background(Brush.horizontalGradient(listOf(accent.copy(alpha = .28f), Color(0xFF111827))), RoundedCornerShape(9.dp))
            .border(1.dp, accent.copy(alpha = .75f), RoundedCornerShape(9.dp))
            .pointerInput(title) { detectTapGestures(onTap = { onClick() }) }
            .padding(horizontal = if (title.length > 3) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        CyberDriveActionIcon(icon, accent, Modifier.size(19.dp))
        Spacer(Modifier.width(5.dp))
        Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.Center) {
            Text(title, color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = accent.copy(alpha = .76f), fontSize = 6.sp, lineHeight = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CyberDriveActionIcon(kind: String, accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (kind == "EMERGENCY") {
            val warning = Path().apply {
                moveTo(size.width * .50f, size.height * .08f)
                lineTo(size.width * .92f, size.height * .86f)
                lineTo(size.width * .08f, size.height * .86f)
                close()
            }
            drawPath(warning, accent.copy(alpha = .18f))
            drawPath(warning, accent, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            drawLine(accent, Offset(size.width * .50f, size.height * .34f), Offset(size.width * .50f, size.height * .62f), 1.8.dp.toPx(), StrokeCap.Round)
            drawCircle(accent, 1.4.dp.toPx(), Offset(size.width * .50f, size.height * .74f))
        } else {
            val horn = Path().apply {
                moveTo(size.width * .10f, size.height * .42f)
                lineTo(size.width * .32f, size.height * .42f)
                lineTo(size.width * .60f, size.height * .22f)
                lineTo(size.width * .60f, size.height * .78f)
                lineTo(size.width * .32f, size.height * .58f)
                lineTo(size.width * .10f, size.height * .58f)
                close()
            }
            drawPath(horn, accent.copy(alpha = .28f))
            drawPath(horn, accent, style = androidx.compose.ui.graphics.drawscope.Stroke(1.3.dp.toPx()))
            drawArc(accent, -48f, 96f, false, topLeft = Offset(size.width * .50f, size.height * .25f), size = androidx.compose.ui.geometry.Size(size.width * .30f, size.height * .50f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
            drawArc(accent.copy(alpha = .55f), -48f, 96f, false, topLeft = Offset(size.width * .53f, size.height * .13f), size = androidx.compose.ui.geometry.Size(size.width * .43f, size.height * .74f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun SelectorTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(32.dp).background(if (selected) Pink.copy(alpha = .22f) else Color(0xFF111827), RoundedCornerShape(7.dp))
            .border(1.dp, if (selected) Pink else Color(0xFF263449), RoundedCornerShape(7.dp))
            .pointerInput(selected) { detectTapGestures(onTap = { onClick() }) },
        contentAlignment = Alignment.Center
    ) { Text(label, color = if (selected) Pink else Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun SpeedPreset(limit: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(42.dp).background(if (selected) Pink else Color(0xFF151A28), RoundedCornerShape(8.dp))
            .border(1.dp, Pink.copy(alpha = if (selected) 1f else .3f), RoundedCornerShape(7.dp))
            .pointerInput(selected) { detectTapGestures(onTap = { onClick() }) },
        contentAlignment = Alignment.Center
    ) { Text("速度 $limit%", color = if (selected) Color.White else Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun wrappedAngleDegrees(value: Float, zero: Float): Float {
    var result = value - zero
    while (result > 180f) result -= 360f
    while (result < -180f) result += 360f
    return result
}

private fun attitudeAxisCommand(angleDegrees: Float, deadZoneDegrees: Float, fullScaleDegrees: Float, maximum: Int): Int {
    val magnitude = kotlin.math.abs(angleDegrees)
    if (magnitude <= deadZoneDegrees) return 0
    val usableRange = (fullScaleDegrees - deadZoneDegrees).coerceAtLeast(1f)
    val normalized = ((magnitude - deadZoneDegrees) / usableRange).coerceIn(0f, 1f)
    return (normalized * maximum * if (angleDegrees < 0f) -1f else 1f).roundToInt()
}

@Composable
private fun PhoneAttitudeControl(vm: TelemetryViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sensorManager = remember(context) { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val attitudeSensor = remember(sensorManager) {
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }
    var sensorReady by remember { mutableStateOf(false) }
    var sampleReady by remember { mutableStateOf(false) }
    var engaged by remember { mutableStateOf(false) }
    var filteredPitch by remember { mutableFloatStateOf(0f) }
    var filteredRoll by remember { mutableFloatStateOf(0f) }
    var zeroPitch by remember { mutableFloatStateOf(0f) }
    var zeroRoll by remember { mutableFloatStateOf(0f) }
    var lastSampleAtMs by remember { mutableLongStateOf(0L) }
    val rotationMatrix = remember { FloatArray(9) }
    val displayMatrix = remember { FloatArray(9) }
    val orientation = remember { FloatArray(3) }
    val displayRotation = context.findActivity()?.let { activity ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display?.rotation
        else @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.rotation
    } ?: AndroidSurface.ROTATION_0

    val listener = remember(attitudeSensor, displayRotation) {
        object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                val remapped = when (displayRotation) {
                    AndroidSurface.ROTATION_90 -> SensorManager.remapCoordinateSystem(
                        rotationMatrix, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, displayMatrix
                    )
                    AndroidSurface.ROTATION_180 -> SensorManager.remapCoordinateSystem(
                        rotationMatrix, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, displayMatrix
                    )
                    AndroidSurface.ROTATION_270 -> SensorManager.remapCoordinateSystem(
                        rotationMatrix, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, displayMatrix
                    )
                    else -> {
                        rotationMatrix.copyInto(displayMatrix)
                        true
                    }
                }
                if (!remapped) return
                SensorManager.getOrientation(displayMatrix, orientation)
                val pitch = Math.toDegrees(orientation[1].toDouble()).toFloat()
                val roll = Math.toDegrees(orientation[2].toDouble()).toFloat()
                if (!pitch.isFinite() || !roll.isFinite()) return
                if (!sampleReady) {
                    filteredPitch = pitch
                    filteredRoll = roll
                    zeroPitch = pitch
                    zeroRoll = roll
                    sampleReady = true
                } else {
                    val alpha = .18f
                    filteredPitch += wrappedAngleDegrees(pitch, filteredPitch) * alpha
                    filteredRoll += wrappedAngleDegrees(roll, filteredRoll) * alpha
                }
                lastSampleAtMs = SystemClock.elapsedRealtime()
            }
        }
    }

    DisposableEffect(sensorManager, attitudeSensor, listener) {
        sensorReady = attitudeSensor != null && sensorManager.registerListener(
            listener,
            attitudeSensor,
            SensorManager.SENSOR_DELAY_GAME
        )
        onDispose {
            engaged = false
            sensorManager.unregisterListener(listener)
            vm.stop()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                engaged = false
                vm.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pitchDelta = wrappedAngleDegrees(filteredPitch, zeroPitch)
    val rollDelta = wrappedAngleDegrees(filteredRoll, zeroRoll)
    LaunchedEffect(
        engaged,
        pitchDelta,
        rollDelta,
        vm.speedLimit,
        vm.phoneTiltDeadZoneDegrees,
        vm.phoneTiltFullScaleDegrees,
        vm.emergencyStopActive
    ) {
        if (engaged && sensorReady && sampleReady && !vm.emergencyStopActive) {
            val speed = -attitudeAxisCommand(
                pitchDelta,
                vm.phoneTiltDeadZoneDegrees.toFloat(),
                vm.phoneTiltFullScaleDegrees.toFloat(),
                vm.speedLimit
            )
            val steering = attitudeAxisCommand(
                rollDelta,
                vm.phoneTiltDeadZoneDegrees.toFloat(),
                vm.phoneTiltFullScaleDegrees.toFloat(),
                100
            )
            vm.setDrive(speed, steering, manual = true)
        } else if (engaged) {
            vm.stop()
        }
    }
    LaunchedEffect(engaged) {
        while (engaged) {
            if (SystemClock.elapsedRealtime() - lastSampleAtMs > 350L) vm.stop()
            delay(100L)
        }
    }

    BoxWithConstraints(modifier) {
        val compact = maxHeight < 125.dp
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().height(if (compact) 22.dp else 27.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    when {
                        !sensorReady -> "姿态传感器不可用"
                        !sampleReady -> "正在初始化手机姿态"
                        engaged -> "姿态控制已使能"
                        else -> "姿态就绪 · 等待按住"
                    },
                    color = when {
                        !sensorReady -> Red
                        engaged -> Green
                        else -> Cyan
                    },
                    fontSize = if (compact) 7.sp else 8.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    Modifier.width(if (compact) 52.dp else 62.dp).fillMaxHeight()
                        .background(Color(0xFF111827), RoundedCornerShape(6.dp))
                        .border(1.dp, Cyan.copy(alpha = .55f), RoundedCornerShape(6.dp))
                        .pointerInput(sampleReady) {
                            detectTapGestures {
                                engaged = false
                                vm.stop()
                                if (sampleReady) {
                                    zeroPitch = filteredPitch
                                    zeroRoll = filteredRoll
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("水平校准", color = Cyan, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 2.dp)) {
                    val radius = size.minDimension * .38f
                    val origin = center
                    drawCircle(Cyan.copy(alpha = .10f), radius, origin)
                    drawCircle(Cyan.copy(alpha = .36f), radius, origin, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    drawCircle(Pink.copy(alpha = .18f), radius * .55f, origin, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    drawLine(Cyan.copy(alpha = .28f), Offset(origin.x - radius, origin.y), Offset(origin.x + radius, origin.y), 1.dp.toPx())
                    drawLine(Cyan.copy(alpha = .28f), Offset(origin.x, origin.y - radius), Offset(origin.x, origin.y + radius), 1.dp.toPx())
                    val scale = vm.phoneTiltFullScaleDegrees.toFloat().coerceAtLeast(1f)
                    val marker = Offset(
                        origin.x + (rollDelta / scale).coerceIn(-1f, 1f) * radius,
                        origin.y + (pitchDelta / scale).coerceIn(-1f, 1f) * radius
                    )
                    drawLine(if (engaged) Green else Cyan, origin, marker, 1.5.dp.toPx(), StrokeCap.Round)
                    drawCircle(if (engaged) Green else Pink, if (compact) 4.dp.toPx() else 5.dp.toPx(), marker)
                }
                Text(
                    "P ${"%+.1f".format(pitchDelta)}°   R ${"%+.1f".format(rollDelta)}°",
                    color = Color.White,
                    fontSize = if (compact) 7.sp else 8.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    maxLines = 1
                )
            }
            Box(
                Modifier.fillMaxWidth().height(if (compact) 28.dp else 34.dp)
                    .background(if (engaged) Green.copy(alpha = .20f) else Pink.copy(alpha = .18f), RoundedCornerShape(8.dp))
                    .border(1.dp, if (engaged) Green else Pink, RoundedCornerShape(8.dp))
                    .pointerInput(sensorReady, sampleReady, vm.emergencyStopActive) {
                        detectTapGestures(onPress = press@{
                            if (!sensorReady || !sampleReady || vm.emergencyStopActive) {
                                vm.stop()
                                return@press
                            }
                            zeroPitch = filteredPitch
                            zeroRoll = filteredRoll
                            engaged = true
                            tryAwaitRelease()
                            engaged = false
                            vm.stop()
                        })
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (engaged) "保持按住 · 倾斜驾驶 · 松手停车" else "按住使能姿态控制",
                    color = if (engaged) Green else Pink,
                    fontSize = if (compact) 7.sp else 8.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CircularJoystick(vm: TelemetryViewModel, diameter: Dp) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var knobReturn by remember { mutableStateOf<Job?>(null) }
    // Release: the stop command goes out immediately; only the knob graphic
    // springs back to centre so the control feels physical.
    fun releaseKnob() {
        vm.stop()
        val fromX = knobX
        val fromY = knobY
        knobReturn?.cancel()
        knobReturn = scope.launch {
            animate(1f, 0f, animationSpec = spring(dampingRatio = .55f, stiffness = Spring.StiffnessMediumLow)) { fraction, _ ->
                knobX = fromX * fraction
                knobY = fromY * fraction
            }
        }
    }
    // detectDragGestures does not call onDragCancel when its coroutine is
    // cancelled by disposal, so stop explicitly when the joystick leaves.
    DisposableEffect(Unit) { onDispose { vm.stop() } }
    Box(
        Modifier.size(diameter).background(Brush.radialGradient(listOf(Color(0xFF111B31), Color(0xFF05070D))), CircleShape)
            .border(1.dp, Cyan.copy(alpha = .22f), CircleShape)
            .pointerInput(vm.speedLimit) {
                fun update(position: Offset) {
                    val radius = size.width / 2f
                    var x = (position.x - radius) / radius
                    var y = (position.y - radius) / radius
                    val length = sqrt(x * x + y * y)
                    if (length > 1f) { x /= length; y /= length }
                    knobX = x
                    knobY = y
                    vm.setDrive((knobY * vm.speedLimit).toInt(), joystickSteeringCurve(knobX), manual = true)
                }
                detectDragGestures(
                    onDragStart = { knobReturn?.cancel(); update(it) },
                    onDragEnd = { releaseKnob() },
                    onDragCancel = { releaseKnob() }
                ) { change, _ -> change.consume(); update(change.position) }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val outerRadius = size.minDimension * .45f
            val magnitude = sqrt(knobX * knobX + knobY * knobY).coerceIn(0f, 1f)
            drawCircle(Cyan.copy(alpha = .13f), size.minDimension * .30f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawCircle(Pink.copy(alpha = .20f), size.minDimension * .38f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawCircle(Cyan.copy(alpha = .30f), outerRadius, center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawArc(Pink.copy(alpha = .82f), -90f, 360f * magnitude, false, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            for (index in 0 until 36) {
                val angle = Math.toRadians((index * 10 - 90).toDouble())
                val tickOuter = outerRadius + 1.dp.toPx()
                val tickInner = outerRadius - if (index % 3 == 0) 8.dp.toPx() else 4.dp.toPx()
                val tickColor = if (cos(angle) < 0.0) Pink else Cyan
                drawLine(
                    tickColor.copy(alpha = if (index % 3 == 0) .82f else .35f),
                    Offset(center.x + cos(angle).toFloat() * tickInner, center.y + sin(angle).toFloat() * tickInner),
                    Offset(center.x + cos(angle).toFloat() * tickOuter, center.y + sin(angle).toFloat() * tickOuter),
                    if (index % 3 == 0) 1.4.dp.toPx() else .8.dp.toPx()
                )
            }
            drawLine(Pink.copy(alpha = .25f), Offset(center.x, 8.dp.toPx()), Offset(center.x, size.height - 8.dp.toPx()))
            drawLine(Pink.copy(alpha = .25f), Offset(8.dp.toPx(), center.y), Offset(size.width - 8.dp.toPx(), center.y))
            if (magnitude > .02f) {
                val vectorEnd = Offset(center.x + knobX * outerRadius * .76f, center.y + knobY * outerRadius * .76f)
                drawLine(Cyan.copy(alpha = .34f), center, vectorEnd, 5.dp.toPx(), StrokeCap.Round)
                drawLine(Cyan, center, vectorEnd, 1.2.dp.toPx(), StrokeCap.Round)
                drawCircle(Cyan, 2.6.dp.toPx(), vectorEnd)
            }
        }
        Box(
            Modifier.size(if (diameter < 160.dp) 48.dp else 54.dp)
                .graphicsLayer { translationX = knobX * (diameter.value * .34f).dp.toPx(); translationY = knobY * (diameter.value * .34f).dp.toPx() }
                .background(Brush.radialGradient(listOf(Color.White, Pink, Color(0xFF8A0E66))), CircleShape)
                .border(2.dp, Color.White.copy(alpha = .55f), CircleShape)
        )
    }
}

@Composable
private fun DirectionPad(vm: TelemetryViewModel, buttonSize: Dp) {
    DisposableEffect(Unit) { onDispose { vm.stop() } }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DPadButton("↑", 0, -vm.speedLimit, vm, buttonSize = buttonSize)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DPadButton("←", -100, 0, vm, buttonSize = buttonSize)
            DPadButton("■", 0, 0, vm, stopButton = true, buttonSize = buttonSize)
            DPadButton("→", 100, 0, vm, buttonSize = buttonSize)
        }
        DPadButton("↓", 0, vm.speedLimit, vm, buttonSize = buttonSize)
    }
}

@Composable
private fun DPadButton(label: String, steering: Int, speed: Int, vm: TelemetryViewModel, stopButton: Boolean = false, buttonSize: Dp = 54.dp) {
    Box(
        Modifier.size(buttonSize).background(Brush.linearGradient(if (stopButton) listOf(Pink, Color(0xFF9C1459)) else listOf(Color(0xFFFF2B91), Color(0xFFB414F5))), RoundedCornerShape(13.dp))
            .pointerInput(speed, steering) {
                detectTapGestures(onPress = {
                    if (stopButton) vm.stop() else vm.setDrive(speed, steering, manual = true)
                    // finally: the gesture coroutine is cancelled (not released) if the
                    // button leaves composition while pressed; the heartbeat would then
                    // keep resending the last command.
                    try { tryAwaitRelease() } finally { vm.stop() }
                })
            },
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontSize = if (buttonSize < 50.dp) 25.sp else 30.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun InstrumentPanel(vm: TelemetryViewModel, modifier: Modifier) {
    var page by remember { mutableIntStateOf(2) }
    var accumulatedDrag by remember { mutableFloatStateOf(0f) }
    var focusMode by remember { mutableStateOf(false) }
    val pageLabels = listOf("HUD", "PWM", "雷达", "RWR")
    BoxWithConstraints(modifier.background(Brush.verticalGradient(listOf(Color(0xF00D1422), Color(0xF0040810))), RoundedCornerShape(14.dp)).border(1.dp, Cyan.copy(alpha = .52f), RoundedCornerShape(14.dp)).padding(8.dp)) {
        val compact = maxHeight < 410.dp
        CyberPanelChrome(Cyan, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(if (compact) 22.dp else 25.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Text("MISSION DISPLAY // 战术主视窗", color = Cyan, fontSize = if (compact) 9.5.sp else 11.sp, lineHeight = if (compact) 10.5.sp else 12.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("REAL-TIME VEHICLE TELEMETRY", color = Color.Gray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = 7.sp, maxLines = 1)
                }
                FocusModeButton { focusMode = true }
            }
            Spacer(Modifier.height(if (compact) 3.dp else 4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                pageLabels.forEachIndexed { index, label ->
                    Box(
                        Modifier.weight(1f).height(if (compact) 24.dp else 27.dp)
                            .background(if (page == index) Cyan.copy(alpha = .18f) else Color(0x88070B12), RoundedCornerShape(5.dp))
                            .border(1.dp, if (page == index) Cyan else Color.White.copy(alpha = .12f), RoundedCornerShape(5.dp))
                            .pointerInput(index) { detectTapGestures { page = index } },
                        contentAlignment = Alignment.Center
                    ) { Text(label, color = if (page == index) Cyan else Color.Gray, fontSize = if (compact) 7.sp else 8.sp, lineHeight = if (compact) 8.sp else 9.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                }
            }
            Spacer(Modifier.height(if (compact) 4.dp else 5.dp))
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .pointerInput(page) {
                        detectHorizontalDragGestures(
                            onDragStart = { accumulatedDrag = 0f },
                            onDragCancel = { accumulatedDrag = 0f },
                            onDragEnd = {
                                if (accumulatedDrag < -45f) page = (page + 1).coerceAtMost(pageLabels.lastIndex)
                                if (accumulatedDrag > 45f) page = (page - 1).coerceAtLeast(0)
                                accumulatedDrag = 0f
                            }
                        ) { change, dragAmount ->
                            change.consume()
                            accumulatedDrag += dragAmount
                        }
                    }
            ) {
                Crossfade(targetState = page, animationSpec = tween(160), label = "mission-page") { shownPage ->
                    MissionPageContent(vm, shownPage, Modifier.fillMaxSize())
                }
            }
            if (page != 1) {
                Spacer(Modifier.height(if (compact) 3.dp else 4.dp))
                CompactMotorOutputStrip(vm, Modifier.fillMaxWidth().height(if (compact) 34.dp else 37.dp))
            }
        }
    }
    if (focusMode) MissionFocusDialog(vm, page) { focusMode = false }
}

@Composable
private fun MissionPageContent(vm: TelemetryViewModel, page: Int, modifier: Modifier = Modifier) {
    when (page) {
        0 -> ProfessionalAttitudeHud(vm.roll, vm.pitch, vm.heading, vm.altitude, vm.gpsSpeed * 3.6f, vm.headingSource, modifier)
        1 -> PwmMissionPanel(vm, modifier)
        2 -> Ld14RadarPanel(vm, modifier)
        else -> RwrWarningPanel(vm, modifier)
    }
}

@Composable
private fun PwmMissionPanel(vm: TelemetryViewModel, modifier: Modifier = Modifier) {
    var motorPage by remember { mutableIntStateOf(0) }
    val labels = listOf("四路", "M1", "M2", "M3", "M4")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth().height(21.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            labels.forEachIndexed { index, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().background(if (motorPage == index) Cyan.copy(alpha = .16f) else Color(0x88070B12), RoundedCornerShape(5.dp))
                        .border(1.dp, if (motorPage == index) Cyan else Color.White.copy(alpha = .10f), RoundedCornerShape(5.dp))
                        .pointerInput(index) { detectTapGestures { motorPage = index } },
                    contentAlignment = Alignment.Center
                ) { Text(label, color = if (motorPage == index) Cyan else Color.Gray, fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (motorPage) {
                0 -> FourMotorPwmMonitor(vm, Modifier.fillMaxSize())
                1 -> MotorPwmMonitor("M1", "左前电机", vm.leftMotor, vm.motor1History, Cyan, Modifier.fillMaxSize())
                2 -> MotorPwmMonitor("M2", "右前电机", vm.rightMotor, vm.motor2History, Cyan, Modifier.fillMaxSize())
                3 -> MotorPwmMonitor("M3", "左后电机", vm.leftMotor, vm.motor3History, Pink, Modifier.fillMaxSize())
                else -> MotorPwmMonitor("M4", "右后电机", vm.rightMotor, vm.motor4History, Pink, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun CompactMotorOutputStrip(vm: TelemetryViewModel, modifier: Modifier = Modifier) {
    val motors = listOf(
        Triple("M1", vm.leftMotor, Cyan), Triple("M2", vm.rightMotor, Cyan),
        Triple("M3", vm.leftMotor, Pink), Triple("M4", vm.rightMotor, Pink)
    )
    Row(modifier.background(Color(0xA9050A13), RoundedCornerShape(7.dp)).border(1.dp, Cyan.copy(alpha = .18f), RoundedCornerShape(7.dp)), verticalAlignment = Alignment.CenterVertically) {
        motors.forEachIndexed { index, motor ->
            Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 5.dp, vertical = 3.dp), verticalArrangement = Arrangement.Center) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(motor.first, color = Color.LightGray, fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("${motor.second}%", color = motor.third, fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Spacer(Modifier.height(2.dp))
                PwmBipolarBar(motor.second, motor.third, Modifier.fillMaxWidth().height(7.dp))
            }
            if (index < motors.lastIndex) Box(Modifier.width(1.dp).fillMaxHeight(.62f).background(Color.White.copy(alpha = .10f)))
        }
    }
}

@Composable
private fun FocusModeButton(onClick: () -> Unit) {
    Row(
        Modifier.width(55.dp).fillMaxHeight().background(Color(0x9907111D), RoundedCornerShape(5.dp)).border(1.dp, Cyan.copy(alpha = .24f), RoundedCornerShape(5.dp)).pointerInput(Unit) { detectTapGestures { onClick() } },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text("FOCUS", color = Color.LightGray, fontSize = 6.sp, maxLines = 1)
        Spacer(Modifier.width(3.dp))
        Canvas(Modifier.size(11.dp)) {
            val stroke = 1.1.dp.toPx()
            drawLine(Cyan, Offset(0f, size.height * .35f), Offset(0f, 0f), stroke)
            drawLine(Cyan, Offset(0f, 0f), Offset(size.width * .35f, 0f), stroke)
            drawLine(Cyan, Offset(size.width, size.height * .65f), Offset(size.width, size.height), stroke)
            drawLine(Cyan, Offset(size.width, size.height), Offset(size.width * .65f, size.height), stroke)
        }
    }
}

@Composable
private fun MissionFocusDialog(vm: TelemetryViewModel, initialPage: Int, onDismiss: () -> Unit) {
    var page by remember(initialPage) { mutableIntStateOf(initialPage) }
    val labels = listOf("HUD", "PWM", "雷达", "RWR")
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(.94f).fillMaxHeight(.92f).background(Color(0xF5050912), RoundedCornerShape(14.dp)).border(1.dp, Cyan.copy(alpha = .72f), RoundedCornerShape(14.dp)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("MISSION DISPLAY // 专注模式", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                RadarAiButton("关闭 ×", Pink, Modifier.width(58.dp).fillMaxHeight(), onClick = onDismiss)
            }
            Row(Modifier.fillMaxWidth().height(26.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                labels.forEachIndexed { index, label ->
                    NavigationSectionTab(label, page == index, if (index == 3) Pink else Cyan, Modifier.weight(1f)) { page = index }
                }
            }
            MissionPageContent(vm, page, Modifier.fillMaxWidth().weight(1f))
            if (page != 1) CompactMotorOutputStrip(vm, Modifier.fillMaxWidth().height(42.dp))
        }
    }
}

@Composable
private fun RadarAiDialog(vm: TelemetryViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importRadarYoloModel(context, uri)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = .76f)).padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            val compact = maxWidth < 900.dp || maxHeight < 480.dp
            Column(
                Modifier.fillMaxWidth(if (compact) .98f else .90f).fillMaxHeight(if (compact) .94f else .88f)
                    .background(Brush.verticalGradient(listOf(Color(0xFF090E19), Color(0xFF030711))), RoundedCornerShape(14.dp))
                    .border(1.dp, Cyan.copy(alpha = .72f), RoundedCornerShape(14.dp)).padding(if (compact) 6.dp else 10.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
            ) {
                Row(Modifier.fillMaxWidth().height(if (compact) 25.dp else 32.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("RADAR AI // 智能感知", color = Cyan, fontSize = if (compact) 12.sp else 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                    Box(
                        Modifier.width(if (compact) 50.dp else 64.dp).fillMaxHeight()
                            .background(Pink.copy(alpha = .10f), RoundedCornerShape(6.dp))
                            .border(1.dp, Pink.copy(alpha = .60f), RoundedCornerShape(6.dp))
                            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
                        contentAlignment = Alignment.Center
                    ) { Text("关闭 ×", color = Pink, fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                }
                RadarAiLearningPanel(
                    vm,
                    onImportModel = { modelPicker.launch(arrayOf("application/octet-stream", "application/x-tflite", "*/*")) },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
        }
    }
}

@Composable
private fun RadarAiLearningPanel(vm: TelemetryViewModel, onImportModel: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sweepTransition = rememberInfiniteTransition(label = "ai-radar-sweep")
    val sweepDegrees = sweepTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "ai-radar-angle"
    )
    BoxWithConstraints(
        modifier.background(Color(0xCC050912), RoundedCornerShape(8.dp))
            .border(1.dp, Cyan.copy(alpha = .38f), RoundedCornerShape(8.dp))
            .padding(5.dp)
    ) {
        val compact = maxHeight < 310.dp || maxWidth < 440.dp
        val targetFrames = 5000f
        val progress = (vm.radarCaptureFrames / targetFrames).coerceIn(0f, 1f)
        val modelSummary = when {
            vm.radarInferenceEnabled -> "${vm.radarModelVersion} · 运行中"
            vm.radarModelInstalled -> "${vm.radarModelVersion} · ${formatDatasetBytes(vm.radarModelBytes)}"
            vm.radarModelStatus.contains("导入") -> "尚未导入"
            vm.radarModelStatus.contains("部署") -> "尚未部署"
            else -> vm.radarModelStatus
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
            RadarAiStageFlow(vm, compact)
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp)
            ) {
                Column(
                    Modifier.weight(.66f).fillMaxHeight()
                        .background(Color(0xB2030811), RoundedCornerShape(7.dp))
                        .border(1.dp, Cyan.copy(alpha = .20f), RoundedCornerShape(7.dp))
                        .padding(if (compact) 4.dp else 6.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("LD14 DATASET // 真实点云", color = Cyan, fontSize = if (compact) 7.sp else 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(if (vm.radarConnected) "ONLINE" else "WAITING", color = if (vm.radarConnected) Green else Yellow, fontSize = if (compact) 6.sp else 7.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
                        Column(
                            Modifier.weight(.24f).fillMaxHeight().background(Color(0xB908101D), RoundedCornerShape(5.dp))
                                .border(1.dp, Cyan.copy(alpha = .18f), RoundedCornerShape(5.dp)).padding(if (compact) 3.dp else 5.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            RadarDatasetValue("FRAME", vm.radarFrameId.toString(), compact, Modifier.weight(1f).fillMaxWidth())
                            RadarDatasetValue("POINTS", vm.radarCapturePoints.toString(), compact, Modifier.weight(1f).fillMaxWidth())
                            RadarDatasetValue("SIZE", formatDatasetBytes(vm.radarCaptureBytes), compact, Modifier.weight(1f).fillMaxWidth())
                        }
                        RadarDatasetPlot(
                            points = vm.radarPoints,
                            targets = vm.radarTargets,
                            sweepDegrees = { sweepDegrees.value },
                            connected = vm.radarConnected,
                            compact = compact,
                            modifier = Modifier.weight(.76f).fillMaxHeight()
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(if (compact) 3.dp else 5.dp),
                        color = if (vm.radarCaptureEnabled) Green else Cyan,
                        trackColor = Color(0xFF172235)
                    )
                    Row(Modifier.fillMaxWidth().height(if (compact) 23.dp else 29.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RadarAiButton("▶  开始采集", Cyan, Modifier.weight(1f).fillMaxHeight(), enabled = !vm.radarCaptureEnabled) { vm.toggleRadarCapture(context) }
                        RadarAiButton("■  停止采集", Pink, Modifier.weight(1f).fillMaxHeight(), enabled = vm.radarCaptureEnabled) { vm.toggleRadarCapture(context) }
                    }
                }
                Column(
                    Modifier.weight(.34f).fillMaxHeight()
                        .background(Color(0xA8060B13), RoundedCornerShape(7.dp))
                        .border(1.dp, Cyan.copy(alpha = .17f), RoundedCornerShape(7.dp)).padding(if (compact) 3.dp else 5.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
                ) {
                    Ld14MetricTile("模型状态", modelSummary, Yellow, compact, Modifier.weight(1f))
                    Ld14MetricTile("数据通道", if (vm.radarConnected) "LD14 ONLINE" else "LD14 OFFLINE", if (vm.radarConnected) Green else Yellow, compact, Modifier.weight(1f))
                    Ld14MetricTile("推理引擎", if (vm.radarInferenceEnabled) "LiteRT · 运行中" else if (vm.radarModelInstalled) "LiteRT · 就绪" else "LiteRT · 未就绪", Cyan, compact, Modifier.weight(1f))
                    Ld14MetricTile(
                        "最近结果",
                        if (vm.radarInferenceCount > 0) "${vm.radarLastDetection} · ${(vm.radarMovingObstacleConfidence * 100f).roundToInt()}%" else "等待首次推理",
                        if (vm.radarMovingObstacleConfidence >= vm.radarConfidenceThresholdPercent / 100f) Pink else Green,
                        compact,
                        Modifier.weight(1f)
                    )
                    Ld14MetricTile("推理统计", "${vm.radarInferenceCount} 次 · 错误 ${vm.radarInferenceErrorCount}", if (vm.radarInferenceErrorCount == 0) Cyan else Yellow, compact, Modifier.weight(1f))
                    Ld14MetricTile(
                        "性能",
                        if (vm.radarInferenceCount > 0) "当前 ${vm.radarInferenceLatencyMs} ms · 均值 %.1f ms".format(vm.radarInferenceAverageLatencyMs) else "帧率 %.1f Hz · 256²".format(vm.radarFrequencyHz),
                        Color.LightGray,
                        compact,
                        Modifier.weight(1f)
                    )
                    Column(
                        Modifier.fillMaxWidth().height(if (compact) 15.dp else 20.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                vm.radarInferencePhase,
                                color = if (vm.radarInferenceProgress > 0f) Cyan else Color.Gray,
                                fontSize = if (compact) 6.sp else 6.sp,
                                lineHeight = if (compact) 7.sp else 7.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text("${(vm.radarInferenceProgress * 100f).roundToInt()}%", color = Cyan, fontSize = if (compact) 6.sp else 6.sp, maxLines = 1)
                        }
                        LinearProgressIndicator(
                            progress = { vm.radarInferenceProgress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(if (compact) 2.dp else 3.dp),
                            color = if (vm.radarInferenceProgress >= 1f) Green else Cyan,
                            trackColor = Color(0xFF172235)
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(if (compact) 8.dp else 11.dp), contentAlignment = Alignment.Center) {
                        Text("模型控制", color = Color.LightGray, fontSize = if (compact) 6.sp else 7.sp, lineHeight = if (compact) 7.sp else 8.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
                    }
                    Row(Modifier.fillMaxWidth().height(if (compact) 22.dp else 28.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        RadarAiButton("导入", Pink, Modifier.weight(1f).fillMaxHeight(), onClick = onImportModel)
                        RadarAiButton(if (vm.radarAutoWarning) "预警开" else "预警关", if (vm.radarAutoWarning) Green else Pink, Modifier.weight(1f).fillMaxHeight(), onClick = vm::toggleRadarAutoWarning)
                        RadarAiButton(if (vm.radarInferenceEnabled) "停止" else "推理", if (vm.radarModelInstalled) Cyan else Color.Gray, Modifier.weight(1f).fillMaxHeight(), enabled = vm.radarModelInstalled, onClick = vm::requestRadarInference)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().height(if (compact) 21.dp else 27.dp),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
            ) {
                RadarAiButton(if (vm.radarShadowMode) "影子模式" else "联动模式", if (vm.radarShadowMode) Yellow else Green, Modifier.weight(1f).fillMaxHeight(), onClick = vm::toggleRadarShadowMode)
                RadarAiButton("置信 ${vm.radarConfidenceThresholdPercent}%", Cyan, Modifier.weight(1f).fillMaxHeight(), onClick = vm::cycleRadarConfidenceThreshold)
                RadarAiButton("连续 ${vm.radarRequiredHitFrames} 帧", Cyan, Modifier.weight(1f).fillMaxHeight(), onClick = vm::cycleRadarRequiredHits)
                RadarAiButton("冷却 %.1fs".format(vm.radarAlertCooldownMs / 1000f), Pink, Modifier.weight(1f).fillMaxHeight(), onClick = vm::cycleRadarAlertCooldown)
                RadarAiButton("模型回滚", if (vm.previousRadarModelFilePath.isNotBlank()) Yellow else Color.Gray, Modifier.weight(1f).fillMaxHeight(), enabled = vm.previousRadarModelFilePath.isNotBlank(), onClick = vm::rollbackRadarModel)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ⓘ LD14 专用 · ${if (vm.radarShadowMode) "影子测试：只记录不联动车辆" else if (vm.radarAutoWarning) "自动预警联动已启用" else "自动预警未启用"}",
                    color = if (vm.radarAutoWarning) Green else Color.Gray,
                    fontSize = if (compact) 6.sp else 7.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    when {
                        vm.radarModelInstalled -> "模型 ${vm.radarModelVersion}：${vm.radarModelFileName} · SHA ${vm.radarModelSha256.take(8)}"
                        vm.radarModelStatus != "尚未部署" -> vm.radarModelStatus
                        else -> vm.radarCaptureStatus
                    },
                    color = if (vm.radarCaptureEnabled) Green else Color.Gray,
                    fontSize = if (compact) 6.sp else 7.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun RadarAiStageFlow(vm: TelemetryViewModel, compact: Boolean) {
    val stages = listOf("采集", "导出", "外训", "部署")
    val activeStage = when {
        vm.radarModelInstalled -> 3
        vm.radarCaptureFrames > 0L && !vm.radarCaptureEnabled -> 1
        else -> 0
    }
    Row(
        Modifier.fillMaxWidth().height(if (compact) 19.dp else 23.dp)
            .background(Color(0xB908101D), RoundedCornerShape(12.dp))
            .border(1.dp, Cyan.copy(alpha = .18f), RoundedCornerShape(12.dp))
            .padding(horizontal = if (compact) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        stages.forEachIndexed { index, stage ->
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(if (compact) 9.dp else 12.dp)
                        .background(if (index <= activeStage) Cyan else Color(0xFF35465C), CircleShape)
                        .border(1.dp, if (index <= activeStage) Cyan else Color.Gray, CircleShape)
                )
                Spacer(Modifier.width(3.dp))
                Text(stage, color = if (index <= activeStage) Cyan else Color.Gray, fontSize = if (compact) 6.sp else 8.sp, lineHeight = if (compact) 7.sp else 9.sp, fontWeight = if (index == activeStage) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
                if (index < stages.lastIndex) {
                    Spacer(Modifier.width(3.dp))
                    Box(Modifier.weight(1f).height(1.dp).background(Cyan.copy(alpha = .25f)))
                    Text("›", color = Cyan.copy(alpha = .55f), fontSize = if (compact) 6.sp else 8.sp)
                }
            }
        }
    }
}

/**
 * Moving-obstacle boxes from the radar AI. Target x/w run to the right and
 * y/depth forward, matching the plots' screen axes (nose up).
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRadarTargets(
    targets: List<RadarTarget>,
    center: Offset,
    radius: Float,
    rangeM: Float,
    labelPaint: AndroidPaint,
) {
    if (targets.isEmpty() || rangeM <= 0f) return
    val pxPerM = radius / rangeM
    val previousColor = labelPaint.color
    val previousAlign = labelPaint.textAlign
    labelPaint.color = Pink.toArgb()
    labelPaint.textAlign = AndroidPaint.Align.LEFT
    targets.forEach { target ->
        if (target.distanceM > rangeM) return@forEach
        val at = Offset(center.x + target.xM * pxPerM, center.y - target.yM * pxPerM)
        val halfW = (target.widthM * pxPerM / 2f).coerceIn(4.dp.toPx(), radius * .3f)
        val halfH = (target.depthM * pxPerM / 2f).coerceIn(4.dp.toPx(), radius * .3f)
        val topLeft = Offset(at.x - halfW, at.y - halfH)
        val boxSize = androidx.compose.ui.geometry.Size(halfW * 2f, halfH * 2f)
        drawRect(Pink.copy(alpha = .16f), topLeft, boxSize)
        drawRect(Pink, topLeft, boxSize, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
        drawLine(Pink.copy(alpha = .35f), center, at, .7.dp.toPx())
        drawContext.canvas.nativeCanvas.drawText(
            String.format(Locale.US, "%.1fm %d%%", target.distanceM, (target.confidence * 100f).roundToInt()),
            at.x + halfW + 2.dp.toPx(),
            at.y - halfH + labelPaint.textSize,
            labelPaint,
        )
    }
    labelPaint.color = previousColor
    labelPaint.textAlign = previousAlign
}

@Composable
private fun RadarDatasetPlot(
    points: List<RadarPointSample>,
    sweepDegrees: () -> Float,
    connected: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    targets: List<RadarTarget> = emptyList(),
) {
    val targetPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    val maxMeters = remember(points) {
        val measured = points.asSequence().map { it.distanceMm / 1000f }.filter { it in .15f..8f }.maxOrNull() ?: 1f
        selectLd14DisplayRange(measured)
    }
    Canvas(modifier.background(Color(0xE0020710), RoundedCornerShape(5.dp)).border(1.dp, Cyan.copy(alpha = .22f), RoundedCornerShape(5.dp))) {
        val c = center
        val radius = size.minDimension * .43f
        val gridStep = (size.minDimension / 10f).coerceAtLeast(8.dp.toPx())
        var x = c.x % gridStep
        while (x < size.width) { drawLine(Cyan.copy(alpha = .055f), Offset(x, 0f), Offset(x, size.height), .6.dp.toPx()); x += gridStep }
        var y = c.y % gridStep
        while (y < size.height) { drawLine(Cyan.copy(alpha = .055f), Offset(0f, y), Offset(size.width, y), .6.dp.toPx()); y += gridStep }
        repeat(4) { index ->
            drawCircle(Cyan.copy(alpha = .14f), radius * (index + 1) / 4f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(.7.dp.toPx()))
        }
        drawLine(Cyan.copy(alpha = .18f), Offset(c.x - radius, c.y), Offset(c.x + radius, c.y), .7.dp.toPx())
        drawLine(Cyan.copy(alpha = .18f), Offset(c.x, c.y - radius), Offset(c.x, c.y + radius), .7.dp.toPx())

        points.forEach { sample ->
            val distanceMeters = sample.distanceMm / 1000f
            if (distanceMeters !in .15f..maxMeters) return@forEach
            val angle = Math.toRadians(sample.angleDeg.toDouble())
            val pointRadius = radius * distanceMeters / maxMeters
            val point = Offset(c.x + sin(angle).toFloat() * pointRadius, c.y - cos(angle).toFloat() * pointRadius)
            val alpha = (.30f + sample.confidence.coerceIn(0, 255) / 365f).coerceIn(.30f, 1f)
            drawCircle(Green.copy(alpha = alpha), if (sample.confidence > 160) 1.15.dp.toPx() else .8.dp.toPx(), point)
        }
        targetPaint.textSize = (if (compact) 6.sp else 7.sp).toPx()
        drawRadarTargets(targets, c, radius, maxMeters, targetPaint)

        if (connected) {
            val beamAngle = Math.toRadians(sweepDegrees().toDouble())
            val beamEnd = Offset(c.x + sin(beamAngle).toFloat() * radius, c.y - cos(beamAngle).toFloat() * radius)
            drawLine(Cyan.copy(alpha = .16f), c, beamEnd, 8.dp.toPx(), StrokeCap.Round)
            drawLine(Cyan.copy(alpha = .85f), c, beamEnd, 1.dp.toPx(), StrokeCap.Round)
        }
        drawCircle(Color(0xFF05131D), 5.dp.toPx(), c)
        drawCircle(Cyan, 5.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))

    }
}

@Composable
private fun RadarDatasetValue(label: String, value: String, compact: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 1.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().weight(.44f), contentAlignment = Alignment.Center) {
            Text(
                label,
                color = Color.Gray,
                fontSize = if (compact) 6.sp else 6.sp,
                lineHeight = if (compact) 7.sp else 7.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(Modifier.fillMaxWidth().weight(.56f), contentAlignment = Alignment.Center) {
            Text(
                value,
                color = Cyan,
                fontSize = if (compact) 7.sp else 9.sp,
                lineHeight = if (compact) 8.sp else 10.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RadarAiButton(label: String, accent: Color, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val effectiveAccent = if (enabled) accent else Color.Gray.copy(alpha = .55f)
    Box(
        modifier.background(effectiveAccent.copy(alpha = .14f), RoundedCornerShape(6.dp))
            .border(1.dp, effectiveAccent.copy(alpha = .75f), RoundedCornerShape(6.dp))
            .pointerInput(label, enabled) { if (enabled) detectTapGestures { onClick() } }
            .padding(horizontal = 5.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = effectiveAccent,
            fontSize = 8.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatDatasetBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024f)
    else -> "$bytes B"
}

@Composable
private fun RwrWarningPanel(vm: TelemetryViewModel, modifier: Modifier = Modifier) {
    val pulse = rememberAmbientPhase(1_500)
    var previousFrame by remember { mutableStateOf<List<RadarPointSample>>(emptyList()) }
    var quadrantLevels by remember { mutableStateOf(listOf(0f, 0f, 0f, 0f)) }
    LaunchedEffect(vm.radarFrameId, vm.radarConnected) {
        val currentFrame = vm.radarPoints.toList()
        quadrantLevels = if (vm.radarConnected && previousFrame.isNotEmpty() && currentFrame.isNotEmpty()) {
            calculateRwrMotionLevels(previousFrame, currentFrame)
        } else {
            listOf(0f, 0f, 0f, 0f)
        }
        previousFrame = if (vm.radarConnected) currentFrame else emptyList()
    }
    val peakLevel = quadrantLevels.maxOrNull() ?: 0f
    val warningThreshold = vm.rwrMotionThresholdPercent / 100f
    val attentionThreshold = warningThreshold * 2f / 3f
    val warningActive = vm.radarConnected && peakLevel >= warningThreshold
    val statusColor = when {
        !vm.radarConnected -> Yellow
        warningActive -> Pink
        else -> Green
    }
    val statusText = when {
        !vm.radarConnected -> "RWR 待命 · 等待 LD14 数据"
        warningActive -> "RWR 预警 · 检测到运动变化"
        else -> "RWR 在线 · 真实点云监测"
    }
    BoxWithConstraints(
        modifier.background(Color(0xCC050912), RoundedCornerShape(8.dp))
            .border(1.dp, Cyan.copy(alpha = .38f), RoundedCornerShape(8.dp))
            .padding(5.dp)
    ) {
        val compact = maxHeight < 300.dp || maxWidth < 420.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(if (compact) 5.dp else 6.dp).background(statusColor, CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        statusText,
                        color = statusColor,
                        fontSize = if (compact) 7.sp else 8.sp,
                        lineHeight = if (compact) 8.sp else 9.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text("阈值 ${vm.rwrMotionThresholdPercent}%", color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
            }
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp)
            ) {
                RwrScope(quadrantLevels, warningThreshold, { pulse.value }, compact, Modifier.weight(.70f).fillMaxHeight())
                Column(
                    Modifier.weight(.30f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
                ) {
                    val labels = listOf("NE 前右", "SE 后右", "SW 后左", "NW 前左")
                    labels.forEachIndexed { index, label ->
                        val level = quadrantLevels[index]
                        val accent = when {
                            !vm.radarConnected -> Color.Gray
                            level >= warningThreshold -> Pink
                            level >= attentionThreshold -> Yellow
                            else -> Green
                        }
                        Ld14MetricTile(
                            label,
                            if (vm.radarConnected) "%.0f%%".format(level * 100f) else "--",
                            accent,
                            compact,
                            Modifier.weight(1f)
                        )
                    }
                    Ld14MetricTile(
                        "蜂鸣器",
                        when {
                            !vm.radarConnected -> "待命"
                            warningActive -> "预警"
                            else -> "监测中"
                        },
                        if (warningActive) Pink else if (vm.radarConnected) Green else Color.Gray,
                        compact,
                        Modifier.weight(1f)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val attentionPercent = (attentionThreshold * 100f).roundToInt()
                Text("● 安全 <$attentionPercent%", color = Green, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
                Text("● 注意 $attentionPercent–${vm.rwrMotionThresholdPercent}%", color = Yellow, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
                Text("● 预警 ≥${vm.rwrMotionThresholdPercent}%", color = Pink, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
            }
        }
    }
}

private fun calculateRwrMotionLevels(
    previous: List<RadarPointSample>,
    current: List<RadarPointSample>
): List<Float> {
    // LD14 frames are reduced to 180 angular bins by the sensor node. Match the
    // same 2-degree bin across adjacent frames, then count meaningful range changes.
    val previousDistance = IntArray(180) { -1 }
    previous.forEach { sample ->
        if (!sample.distanceMm.isFinite() || sample.distanceMm !in 50f..8000f) return@forEach
        val angle = ((sample.angleDeg % 360f) + 360f) % 360f
        val bin = ((angle / 2f).roundToInt() % 180).coerceIn(0, 179)
        previousDistance[bin] = sample.distanceMm.roundToInt()
    }

    val comparable = IntArray(4)
    val moving = IntArray(4)
    current.forEach { sample ->
        if (!sample.distanceMm.isFinite() || sample.distanceMm !in 50f..8000f || sample.confidence <= 0) return@forEach
        val angle = ((sample.angleDeg % 360f) + 360f) % 360f
        val bin = ((angle / 2f).roundToInt() % 180).coerceIn(0, 179)
        val oldDistance = previousDistance[bin]
        if (oldDistance < 0) return@forEach
        val quadrant = (angle / 90f).toInt().coerceIn(0, 3)
        comparable[quadrant]++
        if (kotlin.math.abs(sample.distanceMm - oldDistance) >= 120f) moving[quadrant]++
    }
    return List(4) { index ->
        if (comparable[index] == 0) 0f else moving[index].toFloat() / comparable[index]
    }
}

@Composable
private fun RwrScope(levels: List<Float>, warningThreshold: Float, pulseProvider: () -> Float, compact: Boolean, modifier: Modifier = Modifier) {
    Canvas(
        modifier.background(Color(0xB2030811), RoundedCornerShape(6.dp))
            .border(1.dp, Cyan.copy(alpha = .15f), RoundedCornerShape(6.dp))
    ) {
        val pulse = pulseProvider()
        val c = center
        val radius = size.minDimension * .39f
        val outerSize = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
        val outerTopLeft = Offset(c.x - radius, c.y - radius)
        val phosphor = Color(0xFF31FF68)
        val dimPhosphor = phosphor.copy(alpha = .28f)
        val warningStroke = radius * .34f

        // The original RWR look: one thin phosphor ring with illuminated quadrant bands.
        drawCircle(phosphor.copy(alpha = .10f), radius + 2.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
        drawCircle(phosphor.copy(alpha = .88f), radius, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.15.dp.toPx()))
        repeat(4) { index ->
            if (levels[index] >= warningThreshold) {
                val start = -90f + index * 90f
                drawArc(
                    phosphor.copy(alpha = .13f + (1f - pulse) * .13f),
                    start,
                    90f,
                    false,
                    outerTopLeft,
                    outerSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(warningStroke + 5.dp.toPx(), cap = StrokeCap.Butt)
                )
                drawArc(
                    phosphor.copy(alpha = .83f + (1f - pulse) * .17f),
                    start,
                    90f,
                    false,
                    outerTopLeft,
                    outerSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(warningStroke, cap = StrokeCap.Butt)
                )
            }
        }

        // Four direction dividers and perimeter ticks remain visible below the alert band.
        drawLine(dimPhosphor, Offset(c.x, c.y - radius), Offset(c.x, c.y - radius * .54f), 1.dp.toPx())
        drawLine(dimPhosphor, Offset(c.x + radius * .54f, c.y), Offset(c.x + radius, c.y), 1.dp.toPx())
        drawLine(dimPhosphor, Offset(c.x, c.y + radius * .54f), Offset(c.x, c.y + radius), 1.dp.toPx())
        drawLine(dimPhosphor, Offset(c.x - radius, c.y), Offset(c.x - radius * .54f, c.y), 1.dp.toPx())
        repeat(24) { index ->
            val angle = Math.toRadians((index * 15f - 90f).toDouble())
            val outer = radius + 1.dp.toPx()
            val inner = radius - if (index % 6 == 0) 8.dp.toPx() else 4.dp.toPx()
            drawLine(
                phosphor.copy(alpha = if (index % 6 == 0) .95f else .50f),
                Offset(c.x + cos(angle).toFloat() * inner, c.y + sin(angle).toFloat() * inner),
                Offset(c.x + cos(angle).toFloat() * outer, c.y + sin(angle).toFloat() * outer),
                if (index % 6 == 0) 1.2.dp.toPx() else .7.dp.toPx()
            )
        }

        // Compact center crosshair, matching the reference instead of a large vehicle icon.
        val reticleRadius = radius * .105f
        drawCircle(Color(0xFF020806), reticleRadius * 1.35f, c)
        drawCircle(phosphor.copy(alpha = .92f), reticleRadius, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawCircle(phosphor.copy(alpha = .72f), 1.4.dp.toPx(), c)
        drawLine(phosphor, Offset(c.x - reticleRadius * .72f, c.y), Offset(c.x + reticleRadius * .72f, c.y), 1.dp.toPx())
        drawLine(phosphor, Offset(c.x, c.y - reticleRadius * .72f), Offset(c.x, c.y + reticleRadius * .72f), 1.dp.toPx())
        drawCircle(phosphor.copy(alpha = (1f - pulse) * .30f), reticleRadius * (1.2f + pulse * 1.8f), c, style = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx()))

        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = (if (compact) 6.sp else 8.sp).toPx()
            color = android.graphics.Color.rgb(49, 255, 104)
        }
        drawContext.canvas.nativeCanvas.drawText("前", c.x, c.y - radius - 5.dp.toPx(), paint)
        drawContext.canvas.nativeCanvas.drawText("后", c.x, c.y + radius + paint.textSize + 3.dp.toPx(), paint)
        drawContext.canvas.nativeCanvas.drawText("左", c.x - radius - paint.textSize, c.y + paint.textSize * .32f, paint)
        drawContext.canvas.nativeCanvas.drawText("右", c.x + radius + paint.textSize, c.y + paint.textSize * .32f, paint)
        if (!compact) {
            paint.color = android.graphics.Color.argb(210, 190, 205, 215)
            paint.textSize = 7.sp.toPx()
            drawContext.canvas.nativeCanvas.drawText("四象限目标运动占比", c.x, size.height - 6.dp.toPx(), paint)
        }
    }
}

@Composable
private fun Ld14RadarPanel(vm: TelemetryViewModel, modifier: Modifier = Modifier) {
    val points = vm.radarPoints.toList()
    val measuredMax = remember(vm.radarFrameId, points.size) {
        points.asSequence().map { it.distanceMm / 1000f }
            .filter { it.isFinite() && it in .05f..8f }.maxOrNull() ?: .5f
    }
    var displayRange by remember { mutableFloatStateOf(selectLd14DisplayRange(measuredMax)) }
    LaunchedEffect(measuredMax) {
        val targetRange = selectLd14DisplayRange(measuredMax)
        when {
            targetRange > displayRange -> displayRange = targetRange
            targetRange < displayRange && measuredMax < displayRange * .58f -> {
                delay(1200L)
                if (selectLd14DisplayRange(measuredMax) == targetRange) displayRange = targetRange
            }
        }
    }
    val sectors = remember(vm.radarFrameId, points.size) { radarSectorDistances(points) }
    val statusColor = if (vm.radarConnected) Green else Yellow
    val radarAnimation = rememberInfiniteTransition(label = "ld14-live-scan")
    // Kept as State and read only inside RadarPolarPlot's draw block: reading
    // it here recomposed the whole radar panel (and copied the point list)
    // on every frame of the sweep.
    val sweepDegrees = radarAnimation.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ld14-sweep"
    )
    val pulseFraction = radarAnimation.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ld14-range-pulse"
    )
    BoxWithConstraints(
        modifier.background(Color(0xCC050912), RoundedCornerShape(8.dp))
            .border(1.dp, Cyan.copy(alpha = .38f), RoundedCornerShape(8.dp))
            .padding(5.dp)
    ) {
        val compact = maxHeight < 300.dp || maxWidth < 420.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 7.dp)) {
                RadarPolarPlot(
                    points = points,
                    displayRange = displayRange,
                    sweepProvider = { sweepDegrees.value },
                    pulseProvider = { pulseFraction.value },
                    compact = compact,
                    stopDistanceM = vm.obstacleStopDistanceM,
                    warningDistanceM = vm.obstacleWarningDistanceM,
                    modifier = Modifier.weight(.72f).fillMaxHeight(),
                    targets = vm.radarTargets,
                )
                Column(Modifier.weight(.28f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp)) {
                    RadarDiagnosticPair(
                        "LD14", if (vm.radarConnected) "在线" else "离线", statusColor,
                        "自动量程", formatLd14Meters(displayRange), Cyan,
                        compact, Modifier.weight(.9f)
                    )
                    RadarDiagnosticPair(
                        "转速", if (vm.radarFrequencyHz > 0f) "%.1f Hz".format(vm.radarFrequencyHz) else "-- Hz", Cyan,
                        "角速度", if (vm.radarSpeedDps > 0f) "%.0f°/s".format(vm.radarSpeedDps) else "--°/s", Cyan,
                        compact, Modifier.weight(.9f)
                    )
                    RadarDiagnosticPair(
                        "点数", vm.radarPointCount.toString(), Cyan,
                        "帧延迟", if (vm.radarConnected) "${vm.radarFrameAgeMs} ms" else "-- ms", if (vm.radarFrameAgeMs > 150) Yellow else Green,
                        compact, Modifier.weight(.9f)
                    )
                    RadarDiagnosticPair(
                        "CRC", vm.radarPacketErrors.toString(), if (vm.radarPacketErrors == 0) Green else Red,
                        "点率", if (vm.radarConnected) "%.0f/s".format(vm.radarPointCount * vm.radarFrequencyHz) else "--/s", Cyan,
                        compact, Modifier.weight(.9f)
                    )
                }
            }
            Row(Modifier.fillMaxWidth().height(if (compact) 24.dp else 31.dp), horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
                sectors.forEach { sector -> RadarRiskTile(sector.first, sector.second, compact, Modifier.weight(1f).fillMaxHeight()) }
            }
            RadarDistanceLegend(vm.obstacleStopDistanceM, vm.obstacleWarningDistanceM, compact, Modifier.fillMaxWidth().height(if (compact) 10.dp else 13.dp))
        }
    }
}

@Composable
private fun RadarDistanceLegend(stopDistanceM: Float, warningDistanceM: Float, compact: Boolean, modifier: Modifier = Modifier) {
    val items = listOf(
        Triple("停车", "≤${"%.2f".format(stopDistanceM)}m", Red),
        Triple("预警", "≤${"%.2f".format(warningDistanceM)}m", Yellow),
        Triple("中距", "TRACK", Cyan),
        Triple("远距", "CLEAR", Green)
    )
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
        items.forEach { item ->
            Row(
                Modifier.weight(1f).fillMaxHeight()
                    .background(item.third.copy(alpha = .055f), RoundedCornerShape(3.dp)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(Modifier.width(if (compact) 5.dp else 7.dp).height(2.dp).background(item.third, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(2.dp))
                Text(item.first, color = item.third, fontSize = if (compact) 6.sp else 6.sp, lineHeight = if (compact) 7.sp else 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Spacer(Modifier.width(2.dp))
                Text(item.second, color = Color.LightGray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = if (compact) 7.sp else 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RadarPolarPlot(
    points: List<RadarPointSample>,
    displayRange: Float,
    sweepProvider: () -> Float,
    pulseProvider: () -> Float,
    compact: Boolean,
    stopDistanceM: Float,
    warningDistanceM: Float,
    modifier: Modifier = Modifier,
    targets: List<RadarTarget> = emptyList(),
) {
    val ringDivisions = remember(displayRange) { ld14RingDivisions(displayRange) }
    val closestPoint = remember(points) {
        points.filter { it.distanceMm.isFinite() && it.distanceMm in 50f..8000f }
            .minByOrNull { it.distanceMm }
    }
    // One Paint for the lifetime of the plot instead of a new one per frame.
    val labelPaint = remember { AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.background(Color(0xB2030811), RoundedCornerShape(6.dp)).border(1.dp, Cyan.copy(alpha = .15f), RoundedCornerShape(6.dp))) {
        val sweepDegrees = sweepProvider()
        val pulseFraction = pulseProvider()
        // Reserve a dedicated right gutter for all range text so labels never cover returns.
        val scaleGutter = (if (compact) 46.dp else 62.dp).toPx().coerceAtMost(size.width * .24f)
        val plotWidth = (size.width - scaleGutter).coerceAtLeast(size.width * .70f)
        val c = Offset(plotWidth * .50f, size.height * .50f)
        val radius = minOf(size.height * .43f, plotWidth * .455f)
        val plotTopLeft = Offset(c.x - radius, c.y - radius)
        val plotSize = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
        labelPaint.apply {
            color = android.graphics.Color.argb(210, 130, 220, 235)
            textAlign = AndroidPaint.Align.LEFT
            textSize = (if (compact) 6.sp else 7.sp).toPx()
        }

        fun distanceColor(distanceM: Float): Color = when {
            distanceM <= stopDistanceM -> Red
            distanceM <= warningDistanceM -> Yellow
            distanceM <= displayRange * .55f -> Cyan
            else -> Green
        }

        ringDivisions.forEach { meters ->
            val ringRadius = radius * meters / displayRange
            val ringColor = distanceColor(meters)
            drawCircle(ringColor.copy(alpha = if (meters == displayRange) .34f else .18f), ringRadius, c, style = androidx.compose.ui.graphics.drawscope.Stroke(if (meters == displayRange) 1.2.dp.toPx() else .7.dp.toPx()))
        }
        if (stopDistanceM < displayRange) {
            drawCircle(Red.copy(alpha = .54f), radius * stopDistanceM / displayRange, c, style = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx()))
        }
        if (warningDistanceM < displayRange) {
            drawCircle(Yellow.copy(alpha = .40f), radius * warningDistanceM / displayRange, c, style = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx()))
        }
        drawLine(Cyan.copy(alpha = .18f), Offset(c.x, c.y - radius), Offset(c.x, c.y + radius), .8.dp.toPx())
        drawLine(Cyan.copy(alpha = .18f), Offset(c.x - radius, c.y), Offset(c.x + radius, c.y), .8.dp.toPx())
        repeat(36) { index ->
            val angle = Math.toRadians((index * 10f - 90f).toDouble())
            val major = index % 3 == 0
            val inner = radius - (if (major) 5.dp else 2.5.dp).toPx()
            val outer = radius + (if (major) 1.5.dp else .5.dp).toPx()
            drawLine(
                (if (major) Cyan else Color.White).copy(alpha = if (major) .48f else .18f),
                Offset(c.x + cos(angle).toFloat() * inner, c.y + sin(angle).toFloat() * inner),
                Offset(c.x + cos(angle).toFloat() * outer, c.y + sin(angle).toFloat() * outer),
                if (major) 1.dp.toPx() else .55.dp.toPx(),
                StrokeCap.Round
            )
        }
        drawArc(Yellow.copy(alpha = .07f), -108f, 36f, true, plotTopLeft, plotSize)
        drawArc(Yellow.copy(alpha = .42f), -108f, 36f, false, plotTopLeft, plotSize,
            style = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx()))

        points.forEach { sample ->
            val rawDistance = sample.distanceMm / 1000f
            if (!rawDistance.isFinite() || rawDistance < .05f) return@forEach
            val angleDegrees = ((sample.angleDeg % 360f) + 360f) % 360f
            val distance = rawDistance.coerceIn(.05f, displayRange)
            val pointRadius = radius * distance / displayRange
            val radians = Math.toRadians((angleDegrees - 90f).toDouble())
            val point = Offset(c.x + cos(radians).toFloat() * pointRadius, c.y + sin(radians).toFloat() * pointRadius)
            val confidence = sample.confidence.coerceIn(0, 255)
            val pointColor = distanceColor(distance)
            // Circular age remains continuous when the beam wraps from 359° to 0°.
            // Old returns stay dimly visible until refreshed, so the cloud is never globally cleared.
            val scanAge = (sweepDegrees - angleDegrees + 360f) % 360f
            if (scanAge > 318f) return@forEach
            val freshness = (1f - scanAge / 360f).coerceIn(0f, 1f)
            val persistence = .10f + .90f * freshness * freshness
            val alpha = ((.32f + confidence / 420f) * persistence).coerceIn(.12f, 1f)
            drawCircle(pointColor.copy(alpha = alpha), (.85f + confidence / 420f).dp.toPx(), point)
            if (scanAge < 12f) {
                drawCircle(Cyan.copy(alpha = .18f * (1f - scanAge / 12f)), 3.5.dp.toPx(), point)
                drawLine(Cyan.copy(alpha = .14f), c, point, .45.dp.toPx())
            }
        }

        drawRadarTargets(targets, c, radius, displayRange, labelPaint)

        repeat(3) { pulseIndex ->
            val fraction = (pulseFraction + pulseIndex / 3f) % 1f
            drawCircle(Cyan.copy(alpha = (1f - fraction) * .22f), radius * fraction, c, style = androidx.compose.ui.graphics.drawscope.Stroke((1.8f - fraction).coerceAtLeast(.5f).dp.toPx()))
        }
        val canvasAngle = sweepDegrees - 90f
        drawArc(Cyan.copy(alpha = .025f), canvasAngle - 34f, 34f, true, plotTopLeft, plotSize)
        drawArc(Cyan.copy(alpha = .055f), canvasAngle - 19f, 19f, true, plotTopLeft, plotSize)
        repeat(9) { trailIndex ->
            val trailAngle = canvasAngle - (trailIndex + 1) * 2.4f
            val trailRadians = Math.toRadians(trailAngle.toDouble())
            val trailEnd = Offset(c.x + cos(trailRadians).toFloat() * radius, c.y + sin(trailRadians).toFloat() * radius)
            val trailAlpha = .16f * (1f - trailIndex / 9f)
            drawLine(Cyan.copy(alpha = trailAlpha), c, trailEnd, (.9f + (8 - trailIndex) * .10f).dp.toPx(), StrokeCap.Round)
        }
        val sweepRadians = Math.toRadians(canvasAngle.toDouble())
        val beamEnd = Offset(c.x + cos(sweepRadians).toFloat() * radius, c.y + sin(sweepRadians).toFloat() * radius)
        drawLine(Cyan.copy(alpha = .10f), c, beamEnd, 12.dp.toPx(), StrokeCap.Round)
        drawLine(Cyan.copy(alpha = .38f), c, beamEnd, 4.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White.copy(alpha = .92f), c, beamEnd, 1.dp.toPx(), StrokeCap.Round)

        val carWidth = radius * .16f
        val carHeight = radius * .27f
        drawRoundRect(Color(0xFF071A27), Offset(c.x - carWidth / 2f, c.y - carHeight / 2f), androidx.compose.ui.geometry.Size(carWidth, carHeight), CornerRadius(carWidth * .32f))
        drawRoundRect(Cyan.copy(alpha = .82f), Offset(c.x - carWidth / 2f, c.y - carHeight / 2f), androidx.compose.ui.geometry.Size(carWidth, carHeight), CornerRadius(carWidth * .32f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawLine(Pink, Offset(c.x - carWidth * .28f, c.y + carHeight * .22f), Offset(c.x + carWidth * .28f, c.y + carHeight * .22f), 1.2.dp.toPx(), StrokeCap.Round)

        closestPoint?.let { sample ->
            val distance = (sample.distanceMm / 1000f).coerceIn(.05f, displayRange)
            val radians = Math.toRadians((sample.angleDeg - 90f).toDouble())
            val marker = Offset(c.x + cos(radians).toFloat() * radius * distance / displayRange, c.y + sin(radians).toFloat() * radius * distance / displayRange)
            drawCircle(Red.copy(alpha = .92f), 2.6.dp.toPx(), marker)
            drawCircle(Red.copy(alpha = .48f), 5.dp.toPx(), marker, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }

        // Only cardinal angles stay around the perimeter; distance labels live in the gutter.
        labelPaint.textAlign = AndroidPaint.Align.CENTER
        labelPaint.color = android.graphics.Color.WHITE
        drawContext.canvas.nativeCanvas.drawText("0°", c.x, c.y - radius - 3.dp.toPx(), labelPaint)
        drawContext.canvas.nativeCanvas.drawText("180°", c.x, c.y + radius + labelPaint.textSize + 2.dp.toPx(), labelPaint)
        labelPaint.textAlign = AndroidPaint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText("270°", c.x - radius - 3.dp.toPx(), c.y + labelPaint.textSize * .35f, labelPaint)
        labelPaint.textAlign = AndroidPaint.Align.LEFT
        drawContext.canvas.nativeCanvas.drawText("90°", c.x + radius + 3.dp.toPx(), c.y + labelPaint.textSize * .35f, labelPaint)

        // Auto-ranging vertical scale. Each tick and segment uses the same distance color as points.
        val scaleX = plotWidth + scaleGutter * .40f
        val scaleTop = c.y - radius
        val scaleBottom = c.y + radius
        val scaleLabelX = scaleX + (if (compact) 7.dp else 9.dp).toPx()
        labelPaint.textAlign = AndroidPaint.Align.LEFT
        labelPaint.textSize = (if (compact) 6.sp else 6.sp).toPx()
        labelPaint.color = android.graphics.Color.argb(220, 190, 205, 215)
        drawContext.canvas.nativeCanvas.drawText("m", scaleX - 4.dp.toPx(), (scaleTop - 5.dp.toPx()).coerceAtLeast(labelPaint.textSize), labelPaint)
        val scaleMarks = (listOf(0f) + ringDivisions).distinct()
        scaleMarks.zipWithNext().forEach { (lower, upper) ->
            val y0 = scaleBottom - radius * 2f * lower / displayRange
            val y1 = scaleBottom - radius * 2f * upper / displayRange
            drawLine(distanceColor((lower + upper) / 2f), Offset(scaleX, y0), Offset(scaleX, y1), 2.2.dp.toPx(), StrokeCap.Butt)
        }
        scaleMarks.forEach { meters ->
            val y = scaleBottom - radius * 2f * meters / displayRange
            val tickColor = distanceColor(meters.coerceAtLeast(.01f))
            drawLine(tickColor, Offset(scaleX - 3.dp.toPx(), y), Offset(scaleX + 4.dp.toPx(), y), .9.dp.toPx())
            labelPaint.color = tickColor.toArgb()
            drawContext.canvas.nativeCanvas.drawText(if (meters == 0f) "0" else formatLd14Meters(meters).removeSuffix("m"), scaleLabelX, y + labelPaint.textSize * .34f, labelPaint)
        }
        closestPoint?.let { sample ->
            labelPaint.color = android.graphics.Color.rgb(255, 23, 68)
            labelPaint.textAlign = AndroidPaint.Align.LEFT
            val nearestY = (scaleBottom + labelPaint.textSize + 5.dp.toPx()).coerceAtMost(size.height - 3.dp.toPx())
            drawContext.canvas.nativeCanvas.drawText("最近 %.2fm".format(sample.distanceMm / 1000f), scaleX - 4.dp.toPx(), nearestY, labelPaint)
        }

    }
}

@Composable
private fun RadarDiagnosticPair(
    leftLabel: String,
    leftValue: String,
    leftAccent: Color,
    rightLabel: String,
    rightValue: String,
    rightAccent: Color,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp)) {
        RadarDiagnosticTile(leftLabel, leftValue, leftAccent, compact, Modifier.weight(1f).fillMaxHeight())
        RadarDiagnosticTile(rightLabel, rightValue, rightAccent, compact, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun RadarDiagnosticTile(label: String, value: String, accent: Color, compact: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Color(0xB908101D), RoundedCornerShape(4.dp))
            .border(1.dp, accent.copy(alpha = .32f), RoundedCornerShape(4.dp))
            .padding(horizontal = if (compact) 3.dp else 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            label,
            modifier = Modifier.fillMaxWidth(),
            color = Color.LightGray,
            fontSize = if (compact) 6.sp else 6.sp,
            lineHeight = if (compact) 7.sp else 7.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            modifier = Modifier.fillMaxWidth(),
            color = accent,
            fontSize = if (compact) 6.sp else 6.8.sp,
            lineHeight = if (compact) 7.sp else 8.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RadarLinkIndicator(ready: Boolean, compact: Boolean, modifier: Modifier = Modifier) {
    val accent = if (ready) Green else Yellow
    Box(
        modifier.background(accent.copy(alpha = .08f), RoundedCornerShape(4.dp))
            .border(1.dp, accent.copy(alpha = .35f), RoundedCornerShape(4.dp))
            .padding(horizontal = if (compact) 3.dp else 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "副板  →  主板  →  APP",
            modifier = Modifier.fillMaxWidth(),
            color = accent,
            fontSize = if (compact) 6.sp else 7.sp,
            lineHeight = if (compact) 7.sp else 8.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RadarRiskTile(label: String, distanceM: Float?, compact: Boolean, modifier: Modifier = Modifier) {
    val accent = when {
        distanceM == null -> Color.Gray
        distanceM < .5f -> Red
        distanceM < 1f -> Yellow
        else -> Green
    }
    Box(
        modifier.background(accent.copy(alpha = .08f), RoundedCornerShape(5.dp))
            .border(1.dp, accent.copy(alpha = .48f), RoundedCornerShape(5.dp))
            .padding(horizontal = if (compact) 2.dp else 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "$label  ${distanceM?.let { "%.2f m".format(it) } ?: "--"}",
            color = accent,
            fontSize = if (compact) 6.sp else 7.sp,
            lineHeight = if (compact) 7.sp else 8.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun radarSectorDistances(points: List<RadarPointSample>): List<Pair<String, Float?>> {
    fun minimumInSector(start: Float, end: Float): Float? = points.asSequence()
        .filter { it.distanceMm.isFinite() && it.distanceMm in 50f..8000f }
        .filter {
            val angle = ((it.angleDeg % 360f) + 360f) % 360f
            if (start <= end) angle in start..<end else angle >= start || angle < end
        }
        .map { it.distanceMm / 1000f }
        .minOrNull()
    return listOf(
        "前" to minimumInSector(315f, 45f),
        "右" to minimumInSector(45f, 135f),
        "后" to minimumInSector(135f, 225f),
        "左" to minimumInSector(225f, 315f)
    )
}

private fun selectLd14DisplayRange(maxDistance: Float): Float {
    val paddedDistance = (maxDistance * 1.12f).coerceIn(.5f, 8f)
    return when {
        paddedDistance <= 1f -> 1f
        paddedDistance <= 2f -> 2f
        paddedDistance <= 4f -> 4f
        paddedDistance <= 6f -> 6f
        else -> 8f
    }
}

private fun ld14RingDivisions(displayRange: Float): List<Float> = when (displayRange) {
    1f -> listOf(.25f, .5f, .75f, 1f)
    2f -> listOf(.5f, 1f, 1.5f, 2f)
    4f -> listOf(1f, 2f, 3f, 4f)
    6f -> listOf(1.5f, 3f, 4.5f, 6f)
    else -> listOf(2f, 4f, 6f, 8f)
}

private fun formatLd14Meters(value: Float): String =
    if (value % 1f == 0f) "${value.toInt()}m" else "%.2f".format(value).trimEnd('0').trimEnd('.') + "m"

@Composable
private fun Ld14MetricTile(label: String, value: String, accent: Color, compact: Boolean, modifier: Modifier = Modifier) {
    val tileModifier = modifier.fillMaxWidth().background(Color(0xB908101D), RoundedCornerShape(6.dp))
        .border(1.dp, accent.copy(alpha = .28f), RoundedCornerShape(6.dp))
        .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = if (compact) 1.dp else 2.dp)
    if (compact) {
        Row(tileModifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(.58f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text(label, color = Color.LightGray, fontSize = 6.sp, lineHeight = 7.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.weight(.42f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text(value, color = accent, fontSize = 7.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        Column(tileModifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().weight(.42f), contentAlignment = Alignment.Center) {
                Text(label, color = Color.LightGray, fontSize = 7.sp, lineHeight = 8.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.fillMaxWidth().weight(.58f), contentAlignment = Alignment.Center) {
                Text(value, color = accent, fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FourMotorPwmMonitor(vm: TelemetryViewModel, modifier: Modifier) {
    BoxWithConstraints(
        modifier.background(Color(0xCC050912), RoundedCornerShape(8.dp))
            .border(1.dp, Cyan.copy(alpha = .35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        val compact = maxHeight < 280.dp || maxWidth < 390.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(if (compact) 5.dp else 6.dp).background(if (vm.connected) Green else Red, CircleShape))
                    Spacer(Modifier.width(5.dp))
                    Text(if (vm.connected) "LIVE OUTPUT · 20 Hz" else "OUTPUT LINK OFFLINE", color = if (vm.connected) Green else Red, fontSize = if (compact) 7.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("双向 PWM · -100 ～ +100", color = Color.Gray, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
            }
            MotorPwmOverviewRow("M1", "左前", vm.leftMotor, vm.motor1History, compact, Modifier.weight(1f))
            MotorPwmOverviewRow("M2", "右前", vm.rightMotor, vm.motor2History, compact, Modifier.weight(1f))
            MotorPwmOverviewRow("M3", "左后", vm.leftMotor, vm.motor3History, compact, Modifier.weight(1f))
            MotorPwmOverviewRow("M4", "右后", vm.rightMotor, vm.motor4History, compact, Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("━ 正转 / FORWARD", color = Cyan, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
                Spacer(Modifier.width(if (compact) 10.dp else 16.dp))
                Text("━ 反转 / REVERSE", color = Pink, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
                Spacer(Modifier.width(if (compact) 10.dp else 16.dp))
                Text("● 数据正常", color = if (vm.connected) Green else Red, fontSize = if (compact) 6.sp else 7.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MotorPwmOverviewRow(id: String, position: String, value: Int, history: List<Int>, compact: Boolean, modifier: Modifier = Modifier) {
    val directionColor = when {
        value > 0 -> Cyan
        value < 0 -> Pink
        else -> Color.Gray
    }
    Row(
        modifier.fillMaxWidth()
            .background(Color(0xAA07101B), RoundedCornerShape(6.dp))
            .border(1.dp, directionColor.copy(alpha = if (value == 0) .18f else .42f), RoundedCornerShape(6.dp))
            .padding(horizontal = if (compact) 5.dp else 8.dp, vertical = if (compact) 1.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
    ) {
        Row(
            Modifier.weight(.22f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 5.dp)
        ) {
            Text(id, color = directionColor, fontSize = if (compact) 9.sp else 13.sp, lineHeight = if (compact) 10.sp else 14.sp, fontWeight = FontWeight.Black, maxLines = 1)
            Text(position, color = Color.LightGray, fontSize = if (compact) 6.sp else 7.sp, lineHeight = if (compact) 7.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.weight(.46f), verticalArrangement = Arrangement.Center) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("-100", color = Color.Gray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = if (compact) 7.sp else 7.sp)
                Text("0", color = Color.LightGray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = if (compact) 7.sp else 7.sp)
                Text("+100", color = Color.Gray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = if (compact) 7.sp else 7.sp)
            }
            PwmBipolarBar(value, directionColor, Modifier.fillMaxWidth().height(if (compact) 7.dp else 12.dp))
            if (!compact) Text(
                    when { value > 0 -> "正转 / FORWARD"; value < 0 -> "反转 / REVERSE"; else -> "停止 / STOP" },
                    color = directionColor,
                    fontSize = 7.sp,
                    lineHeight = 8.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    maxLines = 1
                )
        }
        MotorHistorySparkline(history, value, directionColor, compact, Modifier.weight(.32f).fillMaxHeight())
    }
}

@Composable
private fun PwmBipolarBar(value: Int, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val radius = CornerRadius(size.height * .24f)
        drawRoundRect(Color(0xFF111C2E), cornerRadius = radius)
        val centerX = size.width / 2f
        for (tick in 0..4) {
            val x = size.width * tick / 4f
            drawLine(Color.White.copy(alpha = if (tick == 2) .72f else .15f), Offset(x, 1.dp.toPx()), Offset(x, size.height - 1.dp.toPx()), if (tick == 2) 1.2.dp.toPx() else .7.dp.toPx())
        }
        val clamped = value.coerceIn(-100, 100)
        val span = centerX * kotlin.math.abs(clamped) / 100f
        if (span > 0f) {
            val startX = if (clamped > 0) centerX else centerX - span
            drawRoundRect(color.copy(alpha = .20f), Offset(startX, 1.dp.toPx()), androidx.compose.ui.geometry.Size(span, size.height - 2.dp.toPx()), radius)
            val segmentWidth = 3.dp.toPx().coerceAtMost(size.width / 24f)
            var segmentX = startX
            while (segmentX < startX + span) {
                drawRoundRect(color.copy(alpha = .82f), Offset(segmentX, 2.dp.toPx()), androidx.compose.ui.geometry.Size((segmentWidth * .72f).coerceAtMost(startX + span - segmentX), size.height - 4.dp.toPx()), CornerRadius(1.dp.toPx()))
                segmentX += segmentWidth
            }
        }
    }
}

@Composable
private fun MotorHistorySparkline(history: List<Int>, value: Int, color: Color, compact: Boolean, modifier: Modifier = Modifier) {
    val samples = history.takeLast(48)
    Box(modifier.background(Color(0x77020810), RoundedCornerShape(4.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            drawLine(Color.White.copy(alpha = .10f), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1f)
            for (grid in 1..3) {
                val x = size.width * grid / 4f
                drawLine(Color.White.copy(alpha = .045f), Offset(x, 0f), Offset(x, size.height), 1f)
            }
            if (samples.size > 1) {
                fun point(index: Int) = Offset(
                    size.width * index / (samples.size - 1f),
                    size.height * (1f - (samples[index].coerceIn(-100, 100) + 100f) / 200f)
                )
                for (index in 1 until samples.size) {
                    drawLine(color.copy(alpha = .16f), point(index - 1), point(index), 4.dp.toPx(), StrokeCap.Round)
                    drawLine(color, point(index - 1), point(index), 1.2.dp.toPx(), StrokeCap.Round)
                }
                drawCircle(color, 2.dp.toPx(), point(samples.lastIndex))
            } else {
                drawCircle(color.copy(alpha = .65f), 1.8.dp.toPx(), Offset(size.width * .08f, size.height / 2f))
            }
        }
        Text(
            "${if (value > 0) "+" else ""}$value%",
            color = color,
            fontSize = if (compact) 8.sp else 10.sp,
            lineHeight = if (compact) 9.sp else 11.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
            modifier = Modifier.align(Alignment.CenterEnd)
                .background(Color(0xCC050912), RoundedCornerShape(bottomStart = 4.dp))
                .padding(horizontal = 3.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun MotorPwmMonitor(id: String, position: String, value: Int, history: List<Int>, color: Color, modifier: Modifier) {
    val samples = history.takeLast(100)
    val minValue = samples.minOrNull() ?: 0
    val maxValue = samples.maxOrNull() ?: 0
    Column(modifier.background(Color(0xCC050912), RoundedCornerShape(8.dp)).border(1.dp, color.copy(alpha = .35f), RoundedCornerShape(8.dp)).padding(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(id, color = color, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(position, color = Color.LightGray, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(when { value > 0 -> "正转 / FORWARD"; value < 0 -> "反转 / REVERSE"; else -> "停止 / STOP" }, color = if (value == 0) Color.Gray else Green, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("${if (value > 0) "+" else ""}$value%", color = color, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("-100", color = Color.Gray, fontSize = 7.sp)
            Text("-50", color = Color.Gray, fontSize = 7.sp)
            Text("0", color = Color.LightGray, fontSize = 7.sp)
            Text("+50", color = Color.Gray, fontSize = 7.sp)
            Text("+100", color = Color.Gray, fontSize = 7.sp)
        }
        PwmBipolarBar(value, if (value < 0) Pink else if (value > 0) Cyan else Color.Gray, Modifier.fillMaxWidth().height(16.dp))
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF03070D), RoundedCornerShape(6.dp))) {
            for (i in 0..4) {
                val y = size.height * i / 4f
                drawLine(Color.White.copy(alpha = if (i == 2) .28f else .08f), Offset(0f, y), Offset(size.width, y), if (i == 2) 1.5.dp.toPx() else 1.dp.toPx())
            }
            for (i in 1..5) {
                val x = size.width * i / 6f
                drawLine(Color.White.copy(alpha = .06f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
            if (samples.size > 1) {
                fun point(index: Int): Offset = Offset(
                    size.width * index / (samples.size - 1f),
                    size.height * (1f - (samples[index] + 100f) / 200f)
                )
                for (i in 1 until samples.size) {
                    drawLine(color.copy(alpha = .18f), point(i - 1), point(i), 6.dp.toPx(), StrokeCap.Round)
                    drawLine(color, point(i - 1), point(i), 2.dp.toPx(), StrokeCap.Round)
                }
                drawCircle(Color.White, 3.dp.toPx(), point(samples.lastIndex))
            }
        }
        Spacer(Modifier.height(6.dp))
        MetricRow(listOf("最小" to "$minValue%", "当前" to "$value%", "最大" to "$maxValue%"))
    }
}

@Composable
private fun CompactMotorPwm(id: String, value: Int, color: Color, modifier: Modifier) {
    Column(modifier.fillMaxWidth().background(Color(0xAA080D16), RoundedCornerShape(5.dp)).border(1.dp, color.copy(alpha = .25f), RoundedCornerShape(5.dp)).padding(horizontal = 5.dp, vertical = 3.dp), verticalArrangement = Arrangement.Center) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(id, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("${if (value > 0) "+" else ""}$value%", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(2.dp))
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            drawRoundRect(Color(0xFF172033), cornerRadius = CornerRadius(size.height / 2f))
            val centerX = size.width / 2f
            val span = centerX * (kotlin.math.abs(value).coerceIn(0, 100) / 100f)
            if (span > 0f) {
                val startX = if (value >= 0) centerX else centerX - span
                drawRoundRect(color, Offset(startX, 1.dp.toPx()), androidx.compose.ui.geometry.Size(span, size.height - 2.dp.toPx()), CornerRadius(size.height / 2f))
            }
            drawLine(Color.White.copy(alpha = .7f), Offset(centerX, 0f), Offset(centerX, size.height), 1.dp.toPx())
        }
    }
}

@Composable
private fun MotorPwmChart(id: String, position: String, value: Int, color: Color, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.Center) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(id, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp))
            Text(position, color = Color.Gray, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text("${if (value > 0) "+" else ""}$value%", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(5.dp))
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val radius = CornerRadius(6.dp.toPx())
            drawRoundRect(Color(0xFF131C2D), cornerRadius = radius)
            val centerX = size.width / 2f
            val span = centerX * (kotlin.math.abs(value).coerceIn(0, 100) / 100f)
            if (span > 0f) {
                val startX = if (value >= 0) centerX else centerX - span
                drawRoundRect(color.copy(alpha = .25f), topLeft = Offset(startX, 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(span, size.height - 2.dp.toPx()), cornerRadius = radius)
                drawLine(color, Offset(startX, size.height / 2f), Offset(startX + span, size.height / 2f), 5.dp.toPx(), StrokeCap.Round)
            }
            for (i in 0..4) {
                val x = size.width * i / 4f
                drawLine(Color.White.copy(alpha = if (i == 2) .75f else .18f), Offset(x, 3.dp.toPx()), Offset(x, size.height - 3.dp.toPx()), if (i == 2) 1.5.dp.toPx() else 1.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("-100", color = Color.Gray, fontSize = 8.sp)
            Text("0", color = Color.Gray, fontSize = 8.sp)
            Text("+100", color = Color.Gray, fontSize = 8.sp)
        }
    }
}

@Composable
private fun Gauge(label: String, value: Float, minValue: Float, maxValue: Float, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) { Canvas(Modifier.size(118.dp)) {
        val startAngle = 140f
        val sweepAngle = 260f
        val fraction = (value.coerceIn(minValue, maxValue) - minValue) / (maxValue - minValue)
        val centerPoint = center
        val outerRadius = size.minDimension * .43f
        drawCircle(Color(0xFF070B13), outerRadius + 7.dp.toPx(), centerPoint)
        drawCircle(color.copy(alpha = .12f), outerRadius + 5.dp.toPx(), centerPoint, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawArc(Color(0xFF1A2538), startAngle, sweepAngle, false, style = androidx.compose.ui.graphics.drawscope.Stroke(9.dp.toPx(), cap = StrokeCap.Round))
        drawArc(color.copy(alpha = .85f), startAngle, sweepAngle * fraction, false, style = androidx.compose.ui.graphics.drawscope.Stroke(9.dp.toPx(), cap = StrokeCap.Round))
        for (i in 0..20) {
            val angle = Math.toRadians((startAngle + sweepAngle * i / 20f).toDouble())
            val major = i % 5 == 0
            val inner = outerRadius - (if (major) 10.dp.toPx() else 6.dp.toPx())
            val outer = outerRadius + 2.dp.toPx()
            drawLine(
                if (major) Color.White.copy(alpha = .8f) else color.copy(alpha = .4f),
                Offset(centerPoint.x + cos(angle).toFloat() * inner, centerPoint.y + sin(angle).toFloat() * inner),
                Offset(centerPoint.x + cos(angle).toFloat() * outer, centerPoint.y + sin(angle).toFloat() * outer),
                if (major) 1.5.dp.toPx() else .8.dp.toPx()
            )
        }
        val angle = Math.toRadians((startAngle + fraction * sweepAngle).toDouble())
        drawLine(color.copy(alpha = .22f), centerPoint, Offset(centerPoint.x + cos(angle).toFloat() * (outerRadius - 7.dp.toPx()), centerPoint.y + sin(angle).toFloat() * (outerRadius - 7.dp.toPx())), 7.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White, centerPoint, Offset(centerPoint.x + cos(angle).toFloat() * (outerRadius - 7.dp.toPx()), centerPoint.y + sin(angle).toFloat() * (outerRadius - 7.dp.toPx())), 2.dp.toPx(), StrokeCap.Round)
        drawCircle(color, 6.dp.toPx(), centerPoint)
        drawCircle(Color.White, 2.dp.toPx(), centerPoint)
    }
        Text(label, color = Color.LightGray, fontSize = 10.sp, maxLines = 1)
        Text("%.0f".format(value), color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Row(Modifier.width(116.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${minValue.toInt()}", color = Color.Gray, fontSize = 8.sp)
            Text("${((minValue + maxValue) / 2f).toInt()}", color = Color.Gray, fontSize = 8.sp)
            Text("${maxValue.toInt()}", color = Color.Gray, fontSize = 8.sp)
        }
    }
}

@Composable
private fun TelemetryPanel(vm: TelemetryViewModel, modifier: Modifier) {
    var gpsPage by remember { mutableIntStateOf(0) }
    var telemetryPage by remember { mutableIntStateOf(0) }
    var gpsPageDrag by remember { mutableFloatStateOf(0f) }
    var telemetryDragStartedInGps by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.background(Brush.verticalGradient(listOf(Color(0xF00A0F1B), Color(0xF004070D))), RoundedCornerShape(14.dp)).border(1.dp, Cyan.copy(alpha = .48f), RoundedCornerShape(14.dp)).padding(8.dp)
    ) {
        val compact = maxHeight < 410.dp
        CyberPanelChrome(Cyan, Modifier.fillMaxSize())
        Column(
            Modifier.fillMaxSize().pointerInput(telemetryPage) {
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        gpsPageDrag = 0f
                        telemetryDragStartedInGps = telemetryPage == 0 && start.y <= size.height * .34f
                    },
                    onDragCancel = { gpsPageDrag = 0f },
                    onDragEnd = {
                        val dragDistance = kotlin.math.abs(gpsPageDrag)
                        val direction = if (gpsPageDrag < 0f) 1 else -1
                        when {
                            dragDistance >= 64.dp.toPx() -> telemetryPage = (telemetryPage + direction).floorMod(4)
                            telemetryPage == 0 && telemetryDragStartedInGps && dragDistance >= 24.dp.toPx() ->
                                gpsPage = (gpsPage + direction).floorMod(3)
                        }
                        gpsPageDrag = 0f
                    }
                ) { change, dragAmount ->
                    change.consume()
                    gpsPageDrag += dragAmount
                }
            },
            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp)
        ) {
            if (telemetryPage == 0) {
            TacticalTelemetryCard(
                "GPS // 定位导航  ${gpsPage + 1}/3   ·   整栏 1/4  ↔",
                Pink,
                Modifier.fillMaxWidth().weight(if (compact) .30f else .31f)
            ) {
                if (gpsPage == 0) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TelemetryMetricCell("状态", if (vm.gpsValid || vm.phoneLocationValid) "已定位" else "未定位", if (vm.gpsValid || vm.phoneLocationValid) Green else Yellow, Modifier.weight(1f), StatusIconKind.WAYPOINT)
                        TelemetryMetricCell("卫星", "${vm.satellites} 颗", Cyan, Modifier.weight(1f), StatusIconKind.SATELLITE)
                        TelemetryMetricCell("速度", "%.1f km/h".format(vm.gpsSpeed * 3.6f), Cyan, Modifier.weight(1.25f), StatusIconKind.TRACK)
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TelemetryMetricCell("航向角", "%03d°".format(vm.heading.roundToInt().floorMod(360)), Color.White, Modifier.weight(1f), StatusIconKind.COMPASS)
                        TelemetryMetricCell("海拔", if (vm.gpsAltitudeValid) "%.1f m".format(vm.altitude) else "--", Color.White, Modifier.weight(1f), StatusIconKind.ALTITUDE)
                        TelemetryMetricCell("航向来源", vm.headingSource, if (vm.headingSource == "GPS") Green else if (vm.headingSource == "MPU6050") Yellow else Red, Modifier.weight(1.25f), StatusIconKind.COMPASS)
                    }
                } else if (gpsPage == 1) {
                    val positionValid = vm.vehicleGpsNavigationReady || vm.phoneLocationValid
                    val activeLatitude = if (vm.vehicleGpsNavigationReady) vm.latitude else vm.phoneLatitude
                    val activeLongitude = if (vm.vehicleGpsNavigationReady) vm.longitude else vm.phoneLongitude
                    val coordinateSystem = if (vm.vehicleGpsNavigationReady) "WGS84" else vm.phoneCoordinateSystem
                    val source = if (vm.vehicleGpsNavigationReady) "车辆 GPS" else vm.phoneLocationSource
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TelemetryMetricCell("纬度 LAT", if (positionValid) "%.6f°".format(activeLatitude) else "--", Cyan, Modifier.weight(1f), StatusIconKind.WAYPOINT)
                        TelemetryMetricCell("经度 LON", if (positionValid) "%.6f°".format(activeLongitude) else "--", Pink, Modifier.weight(1f), StatusIconKind.COMPASS)
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TelemetryMetricCell("坐标系", coordinateSystem, Green, Modifier.weight(1f))
                        TelemetryMetricCell("来源", source, Color.White, Modifier.weight(1f), StatusIconKind.PHONE)
                        TelemetryMetricCell("精度", if (!vm.vehicleGpsNavigationReady && vm.phoneLocationValid) "±%.0f m".format(vm.phoneLocationAccuracyM) else "质量 ${vm.gpsQualityScore}", Yellow, Modifier.weight(1f))
                    }
                } else {
                    val ageText = if (vm.gpsDataAgeMs == Long.MAX_VALUE) "--" else if (vm.gpsDataAgeMs < 1000L) "${vm.gpsDataAgeMs} ms" else "%.1f s".format(vm.gpsDataAgeMs / 1000f)
                    val qualityColor = when {
                        vm.gpsQualityScore >= 85 -> Green
                        vm.gpsQualityScore >= 65 -> Cyan
                        vm.gpsQualityScore > 0 -> Yellow
                        else -> Red
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TelemetryMetricCell("定位质量", "${vm.gpsQualityLabel} ${vm.gpsQualityScore}", qualityColor, Modifier.weight(1.2f), StatusIconKind.WAYPOINT)
                        TelemetryMetricCell("数据年龄", ageText, if (vm.gpsDataFresh) Green else Yellow, Modifier.weight(1f))
                        TelemetryMetricCell("动态航向", if (vm.gpsCourseValid) "GPS 有效" else "MPU 回退", if (vm.gpsCourseValid) Green else Yellow, Modifier.weight(1.2f), StatusIconKind.COMPASS)
                    }
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TelemetryMetricCell("GPS 天线", if (vm.gpsAntennaOk) "正常" else "待检查", if (vm.gpsAntennaOk) Green else Yellow, Modifier.weight(1f), StatusIconKind.SATELLITE)
                        TelemetryMetricCell("高度数据", if (vm.gpsAltitudeValid) "有效" else "无效", if (vm.gpsAltitudeValid) Green else Color.Gray, Modifier.weight(1f), StatusIconKind.ALTITUDE)
                        TelemetryMetricCell("异常过滤", "${vm.gpsRejectedJumps} 点", if (vm.gpsRejectedJumps == 0) Green else Yellow, Modifier.weight(1f))
                    }
                }
            }
            TacticalTelemetryCard("BOARD LINK // 板间协同", Pink, Modifier.fillMaxWidth().weight(if (compact) .33f else .34f)) {
                BoardLinkChain(vm, Modifier.fillMaxWidth().weight(.54f))
                val health = if (vm.nodeFrames > 0L) ((vm.nodeFrames - vm.nodeCrcErrors).coerceAtLeast(0L) * 100f / vm.nodeFrames).coerceIn(0f, 100f) else 0f
                Row(Modifier.fillMaxWidth().weight(.46f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TelemetryMetricCell("延迟", if (vm.nodeOnline) "${vm.nodeLinkAgeMs} ms" else "--", if (vm.nodeOnline) Cyan else Red, Modifier.weight(1f))
                    TelemetryMetricCell("数据健康", if (vm.nodeFrames > 0L) "%.1f%%".format(health) else "--", if (health >= 98f) Green else Yellow, Modifier.weight(1f))
                    val controlState = when {
                        !vm.connected -> "未连接"
                        vm.mainControlProtocolVersion < 2 -> "待升级"
                        !vm.motorDriverReady -> "PWM 故障"
                        !vm.mainCommandValid -> "等待指令"
                        else -> "ACK ${vm.mainCommandsAccepted}"
                    }
                    val controlColor = when {
                        !vm.connected || !vm.motorDriverReady -> Red
                        vm.mainControlProtocolVersion < 2 || !vm.mainCommandValid -> Yellow
                        else -> Green
                    }
                    TelemetryMetricCell("控制链路", controlState, controlColor, Modifier.weight(1f))
                }
            }
            TacticalTelemetryCard("SYSTEM ALERTS // 系统事件", Pink, Modifier.fillMaxWidth().weight(if (compact) .37f else .35f)) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp)) {
                    SystemEventRow(
                        when {
                            vm.gpsValid -> "GPS ${vm.gpsQualityLabel} · ${vm.gpsQualityScore}分"
                            vm.phoneLocationValid -> "手机定位兜底 · ±${vm.phoneLocationAccuracyM.roundToInt()}m"
                            else -> "等待定位信号"
                        },
                        when {
                            vm.gpsQualityScore >= 85 -> Green
                            vm.gpsValid || vm.phoneLocationValid -> Yellow
                            else -> Red
                        },
                        Modifier.weight(1f)
                    )
                    SystemEventRow(if (vm.dhtValid) "DHT11 数据正常" else "DHT11 暂无数据", if (vm.dhtValid) Green else Yellow, Modifier.weight(1f))
                    SystemEventRow(if (vm.trackRecording) "轨迹记录中" else if (vm.nodeOnline) "板间链路正常" else "板间链路等待连接", if (vm.trackRecording || vm.nodeOnline) Green else Yellow, Modifier.weight(1f))
                    SystemEventRow(
                        when {
                            vm.emergencyStopActive -> "急停锁定 · 控制输出为零"
                            vm.connected && vm.mainControlProtocolVersion >= 2 && !vm.motorDriverReady ->
                                "主板 PWM 初始化失败"
                            vm.obstacleAvoidanceEnabled -> vm.obstacleAvoidanceStatus
                            vm.radarInferenceEnabled -> "AI 推理运行 · ${vm.radarInferenceCount} 次"
                            vm.mainCommandValid ->
                                "控制 #${vm.mainCommandSequence} · VX ${vm.mainEchoSpeed} / VY ${vm.mainEchoSteering} · ${vm.mainCommandAgeMs}ms"
                            else -> "等待主板控制回执"
                        },
                        when {
                            vm.emergencyStopActive -> Red
                            vm.connected && vm.mainControlProtocolVersion >= 2 && !vm.motorDriverReady -> Red
                            vm.obstacleAvoidanceStatus.contains("过近") -> Yellow
                            vm.obstacleAvoidanceEnabled || vm.radarInferenceEnabled -> Green
                            vm.mainCommandValid -> Green
                            else -> Color.Gray
                        },
                        Modifier.weight(1f)
                    )
                }
            }
            } else if (telemetryPage == 1) {
                RealtimeJsonDataLinkPage(vm, compact, Modifier.fillMaxSize())
            } else if (telemetryPage == 2) {
                EspPerformancePage(vm, compact, Modifier.fillMaxSize())
            } else {
                DiagnosticsLogPage(vm, compact, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun RealtimeJsonDataLinkPage(vm: TelemetryViewModel, compact: Boolean, modifier: Modifier = Modifier) {
    val phase = rememberAmbientPhase(1_100)
    var ageTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            ageTick++
        }
    }
    val ageMs = vm.currentJsonLinkAgeMs().also { ageTick.hashCode() }
    val linkHealthy = vm.connected && ageMs < 1500L
    Column(
        modifier
            .background(Brush.verticalGradient(listOf(Color(0xD9081322), Color(0xF003080F))), RoundedCornerShape(10.dp))
            .border(1.dp, Cyan.copy(alpha = .68f), RoundedCornerShape(10.dp))
            .padding(if (compact) 6.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(13.dp).background(Cyan, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(5.dp))
            Text("JSON LINK // 实时数据链", color = Cyan, fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(4.dp))
            Row(
                Modifier.background((if (linkHealthy) Green else Yellow).copy(alpha = .08f), RoundedCornerShape(5.dp)).border(1.dp, (if (linkHealthy) Green else Yellow).copy(alpha = .35f), RoundedCornerShape(5.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(4.dp).graphicsLayer { alpha = .35f + .65f * phase.value }.background(if (linkHealthy) Green else Yellow, CircleShape))
                Spacer(Modifier.width(3.dp))
                Text(if (linkHealthy) "LIVE" else "IDLE", color = if (linkHealthy) Green else Yellow, fontSize = 6.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(4.dp))
            Text("2/4 ↔", color = Pink, fontSize = if (compact) 6.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().height(if (compact) 31.dp else 38.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            JsonMetricChip("RX", formatJsonLinkRate(vm.jsonRxRateKbps), Cyan, Modifier.weight(1f))
            JsonMetricChip("TX", formatJsonLinkRate(vm.jsonTxRateKbps), Pink, Modifier.weight(1f))
            JsonMetricChip("LATENCY", if (ageMs == Long.MAX_VALUE) "--" else "${ageMs.coerceAtMost(9999)} ms", Yellow, Modifier.weight(1f))
            JsonMetricChip("CRC", if (vm.nodeCrcErrors == 0L) "OK" else "ERR ${vm.nodeCrcErrors}", if (vm.nodeCrcErrors == 0L) Green else Red, Modifier.weight(1f))
        }
        JsonLinkActivityPanel(
            vm.jsonRxRateKbps,
            vm.jsonTxRateKbps,
            vm.connected,
            vm.nodeOnline,
            { phase.value },
            compact,
            Modifier.fillMaxWidth().height(if (compact) 48.dp else 58.dp)
        )
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .background(Color(0xE6030911), RoundedCornerShape(7.dp))
                .border(1.dp, Cyan.copy(alpha = .22f), RoundedCornerShape(7.dp))
                .padding(horizontal = 5.dp, vertical = 3.dp)
        ) {
            JsonTerminalBackdrop({ phase.value }, linkHealthy, Modifier.fillMaxSize())
            if (vm.jsonLinkFrames.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("{  …  }", color = Cyan, modifier = Modifier.graphicsLayer { alpha = .35f + .35f * phase.value }, fontSize = if (compact) 15.sp else 20.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black)
                        Text("等待真实车辆 JSON 数据流", color = Yellow, fontSize = if (compact) 7.sp else 9.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(end = 5.dp)) {
                    JsonTerminalHeader(compact)
                    Spacer(Modifier.height(2.dp))
                    Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    vm.jsonLinkFrames.take(if (compact) 7 else 9).forEachIndexed { index, frame ->
                        JsonTerminalLine(frame, index, compact, Modifier.weight(1f))
                    }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(if (compact) 22.dp else 27.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            JsonSourceLegend("主", Red, Modifier.weight(.55f))
            JsonSourceLegend("副", Yellow, Modifier.weight(.55f))
            JsonSourceLegend("APP", Cyan, Modifier.weight(.70f))
            JsonTrafficTotal("RX", vm.jsonRxBytes, Cyan, Modifier.weight(1.1f))
            JsonTrafficTotal("TX", vm.jsonTxBytes, Pink, Modifier.weight(1.1f))
            Row(
                Modifier.weight(1.25f).fillMaxHeight().background((if (linkHealthy) Green else Yellow).copy(alpha = .09f), RoundedCornerShape(6.dp)).border(1.dp, (if (linkHealthy) Green else Yellow).copy(alpha = .55f), RoundedCornerShape(6.dp)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(Modifier.size(5.dp).graphicsLayer { alpha = .45f + .55f * phase.value }.background(if (linkHealthy) Green else Yellow, CircleShape))
                Spacer(Modifier.width(4.dp))
                Text(if (linkHealthy) "传输中" else "等待", color = if (linkHealthy) Green else Yellow, fontSize = if (compact) 6.sp else 7.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun EspPerformancePage(vm: TelemetryViewModel, compact: Boolean, modifier: Modifier = Modifier) {
    // Ping-pong .25..1 derived from the 30 fps ambient clock.
    val pulsePhase = rememberAmbientPhase(2_200)
    val pulse = remember { derivedStateOf { .25f + .75f * (1f - kotlin.math.abs(2f * pulsePhase.value - 1f)) } }
    val boardHealth = vm.connected && vm.nodeOnline
    Column(
        modifier
            .background(Brush.verticalGradient(listOf(Color(0xE6091020), Color(0xF0030710))), RoundedCornerShape(10.dp))
            .border(1.dp, Cyan.copy(alpha = .58f), RoundedCornerShape(10.dp))
            .padding(if (compact) 6.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(if (compact) 20.dp else 25.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(if (compact) 12.dp else 15.dp).background(Cyan, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(5.dp))
            Text(
                "ESP PERF // 双板性能",
                color = Cyan,
                fontSize = if (compact) 8.sp else 10.sp,
                lineHeight = if (compact) 9.sp else 11.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                Modifier.background((if (boardHealth) Green else Yellow).copy(alpha = .08f), RoundedCornerShape(5.dp))
                    .border(1.dp, (if (boardHealth) Green else Yellow).copy(alpha = .38f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(4.dp).graphicsLayer { alpha = pulse.value }.background(if (boardHealth) Green else Yellow, CircleShape))
                Spacer(Modifier.width(3.dp))
                Text(if (boardHealth) "双板在线" else "性能降级", color = if (boardHealth) Green else Yellow, fontSize = if (compact) 6.sp else 6.sp, fontWeight = FontWeight.Black, maxLines = 1)
            }
            Spacer(Modifier.width(5.dp))
            Text("3/4 ↔", color = Pink, fontSize = if (compact) 6.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }

        EspBoardPerformanceCard(
            title = "ESP32-S3 MAIN // 主板",
            online = vm.connected,
            firmware = vm.firmware,
            protocol = "CTRL v${if (vm.mainControlProtocolVersion > 0) vm.mainControlProtocolVersion else "--"}",
            uptimeMs = vm.mainUptimeMs,
            heapSize = vm.mainHeapSize,
            freeHeap = vm.mainFreeHeap,
            minimumHeap = vm.mainMinFreeHeap,
            primaryMetric = "客户端 ${vm.wifiClients}",
            secondaryMetric = if (vm.mainCommandValid) "ACK ${vm.mainCommandsAccepted}" else "等待控制回执",
            accent = Cyan,
            compact = compact,
            pulse = { pulse.value },
            modifier = Modifier.fillMaxWidth().weight(.72f)
        )
        EspBoardPerformanceCard(
            title = "ESP32-S3 NODE // 副板",
            online = vm.nodeOnline,
            firmware = vm.nodeFirmware,
            protocol = "LINK v${if (vm.nodeProtocolVersion > 0) vm.nodeProtocolVersion else "--"}",
            uptimeMs = vm.nodeUptimeMs,
            heapSize = vm.nodeHeapSize,
            freeHeap = vm.nodeFreeHeap,
            minimumHeap = vm.nodeMinFreeHeap,
            primaryMetric = if (vm.nodeOnline) "延迟 ${vm.nodeLinkAgeMs}ms" else "链路离线",
            secondaryMetric = "SEQ ${vm.nodeSequence}",
            accent = Pink,
            compact = compact,
            pulse = { pulse.value },
            modifier = Modifier.fillMaxWidth().weight(.72f)
        )

        PerformanceTrendDashboard(
            samples = vm.performanceHistory,
            compact = compact,
            modifier = Modifier.fillMaxWidth().weight(1.26f)
        )
    }
}

private enum class PerformanceTrendKind { MEMORY, LATENCY, CRC, JSON_RATE }

@Composable
private fun PerformanceTrendDashboard(
    samples: List<PerformanceHistorySample>,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val visible = samples.takeLast(120)
    Column(
        modifier
            .background(Color(0xB8030811), RoundedCornerShape(7.dp))
            .border(1.dp, Cyan.copy(alpha = .28f), RoundedCornerShape(7.dp))
            .padding(if (compact) 3.dp else 4.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "HISTORY // 性能趋势与峰值",
                color = Cyan,
                fontSize = if (compact) 6.sp else 6.5.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${(visible.size / 2f).roundToInt()}s · ${visible.size}/120",
                color = Color.Gray,
                fontSize = if (compact) 6.sp else 6.sp,
                maxLines = 1
            )
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp)) {
            PerformanceTrendTile(PerformanceTrendKind.MEMORY, visible, compact, Modifier.weight(1f).fillMaxHeight())
            PerformanceTrendTile(PerformanceTrendKind.LATENCY, visible, compact, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp)) {
            PerformanceTrendTile(PerformanceTrendKind.CRC, visible, compact, Modifier.weight(1f).fillMaxHeight())
            PerformanceTrendTile(PerformanceTrendKind.JSON_RATE, visible, compact, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun PerformanceTrendTile(
    kind: PerformanceTrendKind,
    samples: List<PerformanceHistorySample>,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val latest = samples.lastOrNull()
    val title: String
    val accent: Color
    val summary: String
    when (kind) {
        PerformanceTrendKind.MEMORY -> {
            title = "MEMORY // 占用"
            accent = Cyan
            val mainCurrent = latest?.takeIf { it.mainHeapValid }?.let { 100f - it.mainHeapPercent }
            val nodeCurrent = latest?.takeIf { it.nodeHeapValid }?.let { 100f - it.nodeHeapPercent }
            val mainPeak = samples.filter { it.mainHeapValid }.maxOfOrNull { 100f - it.mainHeapPercent }
            val nodePeak = samples.filter { it.nodeHeapValid }.maxOfOrNull { 100f - it.nodeHeapPercent }
            summary = "主 ${formatTrendPercent(mainCurrent)}/${formatTrendPercent(mainPeak)}  副 ${formatTrendPercent(nodeCurrent)}/${formatTrendPercent(nodePeak)}"
        }
        PerformanceTrendKind.LATENCY -> {
            title = "LINK // 延迟"
            accent = Yellow
            val current = latest?.linkAgeMs ?: 0L
            val peak = samples.maxOfOrNull { it.linkAgeMs } ?: 0L
            summary = "当前 ${current}ms  峰值 ${peak}ms"
        }
        PerformanceTrendKind.CRC -> {
            title = "CRC // 错误增量"
            accent = if ((latest?.crcErrorTotal ?: 0L) == 0L) Green else Red
            val current = latest?.crcErrorDelta ?: 0L
            val peak = samples.maxOfOrNull { it.crcErrorDelta } ?: 0L
            val total = latest?.crcErrorTotal ?: 0L
            summary = "当前 +$current  峰值 +$peak  总 $total"
        }
        PerformanceTrendKind.JSON_RATE -> {
            title = "JSON // 速率"
            accent = Pink
            val rxPeak = samples.maxOfOrNull { it.rxKbps } ?: 0f
            val txPeak = samples.maxOfOrNull { it.txKbps } ?: 0f
            summary = "R ${formatTrendRate(latest?.rxKbps ?: 0f)}/${formatTrendRate(rxPeak)}  T ${formatTrendRate(latest?.txKbps ?: 0f)}/${formatTrendRate(txPeak)}"
        }
    }
    Column(
        modifier
            .background(accent.copy(alpha = .045f), RoundedCornerShape(5.dp))
            .border(1.dp, accent.copy(alpha = .22f), RoundedCornerShape(5.dp))
            .padding(horizontal = if (compact) 3.dp else 4.dp, vertical = 2.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                color = accent,
                fontSize = if (compact) 6.sp else 6.sp,
                lineHeight = if (compact) 7.sp else 7.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (samples.size >= 2) "LIVE" else "WAIT",
                color = if (samples.size >= 2) Green else Yellow,
                fontSize = if (compact) 6.sp else 6.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1
            )
        }
        MiniPerformanceTrendChart(kind, samples, Modifier.fillMaxWidth().weight(1f))
        Text(
            summary,
            color = Color.LightGray,
            fontSize = if (compact) 6.sp else 6.sp,
            lineHeight = if (compact) 7.sp else 7.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MiniPerformanceTrendChart(
    kind: PerformanceTrendKind,
    samples: List<PerformanceHistorySample>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.background(Color(0x9901060C), RoundedCornerShape(3.dp))) {
        repeat(3) { index ->
            val y = size.height * index / 2f
            drawLine(Cyan.copy(alpha = .045f), Offset(0f, y), Offset(size.width, y), .5.dp.toPx())
        }
        repeat(5) { index ->
            val x = size.width * index / 4f
            drawLine(Cyan.copy(alpha = .035f), Offset(x, 0f), Offset(x, size.height), .5.dp.toPx())
        }
        if (samples.size < 2) return@Canvas

        val upperBound = when (kind) {
            PerformanceTrendKind.MEMORY -> 100f
            PerformanceTrendKind.LATENCY -> maxOf(100f, (samples.maxOfOrNull { it.linkAgeMs } ?: 0L) * 1.12f)
            PerformanceTrendKind.CRC -> maxOf(1f, (samples.maxOfOrNull { it.crcErrorDelta } ?: 0L) * 1.12f)
            PerformanceTrendKind.JSON_RATE -> maxOf(
                1f,
                (samples.maxOfOrNull { maxOf(it.rxKbps, it.txKbps) } ?: 0f) * 1.12f
            )
        }

        fun drawSeries(color: Color, width: Float = 1f, value: (PerformanceHistorySample) -> Float?) {
            var previous: Offset? = null
            samples.forEachIndexed { index, sample ->
                val x = size.width * index / (samples.size - 1).coerceAtLeast(1)
                val rawValue = value(sample)
                if (rawValue == null || !rawValue.isFinite()) {
                    previous = null
                    return@forEachIndexed
                }
                val normalized = (rawValue / upperBound).coerceIn(0f, 1f)
                val current = Offset(x, size.height * (1f - normalized))
                previous?.let { drawLine(color.copy(alpha = .92f), it, current, width.dp.toPx(), StrokeCap.Round) }
                previous = current
            }
            previous?.let { drawCircle(color, 1.25.dp.toPx(), it) }
        }

        when (kind) {
            PerformanceTrendKind.MEMORY -> {
                drawSeries(Cyan) { if (it.mainHeapValid) 100f - it.mainHeapPercent else null }
                drawSeries(Pink) { if (it.nodeHeapValid) 100f - it.nodeHeapPercent else null }
            }
            PerformanceTrendKind.LATENCY -> drawSeries(Yellow, 1.15f) { it.linkAgeMs.toFloat() }
            PerformanceTrendKind.CRC -> drawSeries(Red, 1.15f) { it.crcErrorDelta.toFloat() }
            PerformanceTrendKind.JSON_RATE -> {
                drawSeries(Cyan) { it.rxKbps }
                drawSeries(Pink) { it.txKbps }
            }
        }
    }
}

private fun formatTrendRate(value: Float): String = when {
    value >= 100f -> "%.0fK".format(value)
    value >= 10f -> "%.1fK".format(value)
    else -> "%.2fK".format(value)
}

private fun formatTrendPercent(value: Float?): String = value?.let { "${it.roundToInt()}%" } ?: "--"

@Composable
private fun DiagnosticsLogPage(vm: TelemetryViewModel, compact: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val errorCount = vm.diagnosticLogs.count { it.severity == "ERROR" }
    val warningCount = vm.diagnosticLogs.count { it.severity == "WARN" }
    Column(
        modifier
            .background(Brush.verticalGradient(listOf(Color(0xE60A0F1C), Color(0xF0030710))), RoundedCornerShape(10.dp))
            .border(1.dp, Pink.copy(alpha = .58f), RoundedCornerShape(10.dp))
            .padding(if (compact) 6.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(if (compact) 20.dp else 25.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(if (compact) 12.dp else 15.dp).background(Pink, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(5.dp))
            Text("DIAGNOSTICS // 诊断与记录", color = Pink, fontSize = if (compact) 8.sp else 10.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("E$errorCount", color = if (errorCount > 0) Red else Green, fontSize = if (compact) 6.sp else 6.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(5.dp))
            Text("W$warningCount", color = if (warningCount > 0) Yellow else Green, fontSize = if (compact) 6.sp else 6.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text("4/4 ↔", color = Cyan, fontSize = if (compact) 6.sp else 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }

        Row(Modifier.fillMaxWidth().height(if (compact) 30.dp else 36.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DiagnosticControlButton(
                if (vm.telemetryRecording) "停止录制" else "开始录制",
                if (vm.telemetryRecording) "${vm.telemetryLogSamples.size} 条" else "REC",
                if (vm.telemetryRecording) Red else Green,
                Modifier.weight(1f)
            ) { vm.toggleTelemetryRecording(context) }
            DiagnosticControlButton("导出数据", "CSV + JSON", Cyan, Modifier.weight(1f)) { vm.exportTelemetry(context) }
            DiagnosticControlButton("清空日志", "LOG ${vm.diagnosticLogs.size}", Pink, Modifier.weight(1f)) { vm.clearDiagnosticLogs() }
        }

        Column(
            Modifier.fillMaxWidth().weight(.43f).background(Color(0xA9050A13), RoundedCornerShape(7.dp)).border(1.dp, Cyan.copy(alpha = .24f), RoundedCornerShape(7.dp)).padding(4.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("PERFORMANCE TREND // 60秒趋势", color = Cyan, fontSize = if (compact) 6.sp else 7.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                Text("主堆", color = Cyan, fontSize = 6.sp)
                Spacer(Modifier.width(4.dp))
                Text("副堆", color = Pink, fontSize = 6.sp)
                Spacer(Modifier.width(4.dp))
                Text("延迟", color = Yellow, fontSize = 6.sp)
            }
            PerformanceTrendChart(vm.performanceHistory, Modifier.fillMaxWidth().weight(1f))
        }

        Column(
            Modifier.fillMaxWidth().weight(.57f).background(Color(0xC0040811), RoundedCornerShape(7.dp)).border(1.dp, Pink.copy(alpha = .24f), RoundedCornerShape(7.dp)).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("FAULT LOG // 统一事件", color = Pink, fontSize = if (compact) 6.sp else 7.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                Text(vm.telemetryRecordingStatus, color = if (vm.telemetryRecording) Green else Color.Gray, fontSize = 6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f))
            }
            if (vm.diagnosticLogs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无诊断事件 · 系统持续监测中", color = Green, fontSize = if (compact) 6.sp else 8.sp, maxLines = 1)
                }
            } else {
                vm.diagnosticLogs.take(if (compact) 5 else 7).forEach { entry ->
                    DiagnosticLogRow(entry, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DiagnosticControlButton(title: String, subtitle: String, accent: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.fillMaxHeight().background(accent.copy(alpha = .075f), RoundedCornerShape(6.dp)).border(1.dp, accent.copy(alpha = .42f), RoundedCornerShape(6.dp))
            .pointerInput(title, subtitle) { detectTapGestures { onClick() } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = accent, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = Color.Gray, fontSize = 6.sp, lineHeight = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PerformanceTrendChart(samples: List<PerformanceHistorySample>, modifier: Modifier = Modifier) {
    Canvas(modifier.background(Color(0x9002070D), RoundedCornerShape(4.dp))) {
        repeat(5) { index ->
            val y = size.height * index / 4f
            drawLine(Cyan.copy(alpha = .055f), Offset(0f, y), Offset(size.width, y), .5.dp.toPx())
        }
        repeat(7) { index ->
            val x = size.width * index / 6f
            drawLine(Cyan.copy(alpha = .035f), Offset(x, 0f), Offset(x, size.height), .5.dp.toPx())
        }
        val visible = samples.takeLast(120)
        if (visible.size < 2) return@Canvas
        fun drawSeries(color: Color, value: (PerformanceHistorySample) -> Float) {
            var previous: Offset? = null
            visible.forEachIndexed { index, sample ->
                val fractionX = index.toFloat() / (visible.size - 1).coerceAtLeast(1)
                val normalized = value(sample).coerceIn(0f, 100f) / 100f
                val current = Offset(size.width * fractionX, size.height * (1f - normalized))
                previous?.let { drawLine(color.copy(alpha = .88f), it, current, 1.dp.toPx(), StrokeCap.Round) }
                previous = current
            }
        }
        drawSeries(Cyan) { it.mainHeapPercent }
        drawSeries(Pink) { it.nodeHeapPercent }
        drawSeries(Yellow) { (it.linkAgeMs.coerceAtMost(1000L) / 10f) }
    }
}

@Composable
private fun DiagnosticLogRow(entry: DiagnosticLogEntry, modifier: Modifier = Modifier) {
    val accent = when (entry.severity) {
        "ERROR" -> Red
        "WARN" -> Yellow
        else -> Green
    }
    Row(
        modifier.fillMaxWidth().background(accent.copy(alpha = .045f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(5.dp).background(accent, CircleShape))
        Spacer(Modifier.width(3.dp))
        Text(entry.severity.take(1), color = accent, fontSize = 6.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(8.dp), maxLines = 1)
        Text(entry.source, color = accent, fontSize = 6.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(34.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(entry.message, color = Color.LightGray, fontSize = 6.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(3.dp))
        Text(entry.timestamp, color = Color.Gray, fontSize = 6.sp, maxLines = 1)
    }
}

@Composable
private fun EspBoardPerformanceCard(
    title: String,
    online: Boolean,
    firmware: String,
    protocol: String,
    uptimeMs: Long,
    heapSize: Int,
    freeHeap: Int,
    minimumHeap: Int,
    primaryMetric: String,
    secondaryMetric: String,
    accent: Color,
    compact: Boolean,
    pulse: () -> Float,
    modifier: Modifier = Modifier
) {
    val stateColor = if (online) Green else Red
    val freeFraction = if (heapSize > 0) (freeHeap.toFloat() / heapSize).coerceIn(0f, 1f) else 0f
    val minimumFraction = if (heapSize > 0) (minimumHeap.toFloat() / heapSize).coerceIn(0f, 1f) else 0f
    Column(
        modifier
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = .075f), Color(0xD9050A14))), RoundedCornerShape(8.dp))
            .border(1.dp, accent.copy(alpha = .42f), RoundedCornerShape(8.dp))
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 3.dp else 5.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (compact) 16.dp else 20.dp).background(accent.copy(alpha = .10f), CircleShape), contentAlignment = Alignment.Center) {
                StatusActionIcon(StatusIconKind.FIRMWARE, accent, Modifier.size(if (compact) 10.dp else 12.dp))
            }
            Spacer(Modifier.width(5.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = accent, fontSize = if (compact) 6.5.sp else 8.sp, lineHeight = if (compact) 7.sp else 9.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("FW ${firmware.ifBlank { "--" }}  ·  $protocol", color = Color.LightGray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = if (compact) 7.sp else 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(5.dp).graphicsLayer { alpha = if (online) pulse() else .75f }.background(stateColor, CircleShape))
            Spacer(Modifier.width(3.dp))
            Text(if (online) "ONLINE" else "OFFLINE", color = stateColor, fontSize = if (compact) 6.sp else 6.5.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        PerformanceMemoryBar("FREE HEAP", freeHeap, heapSize, freeFraction, accent, compact)
        PerformanceMemoryBar("MIN HEAP", minimumHeap, heapSize, minimumFraction, if (minimumFraction in 0f..<.18f) Yellow else Green, compact)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("运行 ${formatUptime(uptimeMs)}", color = Green, fontSize = if (compact) 6.sp else 6.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(primaryMetric, color = Color.LightGray, fontSize = if (compact) 6.sp else 6.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(secondaryMetric, color = accent, fontSize = if (compact) 6.sp else 6.sp, modifier = Modifier.weight(1.15f), textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PerformanceMemoryBar(label: String, bytes: Int, totalBytes: Int, fraction: Float, accent: Color, compact: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.Gray, fontSize = if (compact) 6.sp else 6.sp, modifier = Modifier.width(if (compact) 37.dp else 48.dp), maxLines = 1)
        Canvas(Modifier.weight(1f).height(if (compact) 5.dp else 7.dp).background(Color(0xFF050912), RoundedCornerShape(4.dp))) {
            repeat(10) { index ->
                val segmentStart = index / 10f
                val segmentWidth = size.width / 10f - 1.dp.toPx()
                if (segmentStart < fraction) {
                    drawRoundRect(accent.copy(alpha = .50f + index * .04f), Offset(index * size.width / 10f, 0f), androidx.compose.ui.geometry.Size(segmentWidth.coerceAtLeast(0f), size.height), CornerRadius(size.height * .24f))
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(
            if (totalBytes > 0) "${bytes / 1024}K · ${(fraction * 100).roundToInt()}%" else "--",
            color = accent,
            fontSize = if (compact) 6.sp else 6.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
            modifier = Modifier.width(if (compact) 42.dp else 54.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun PerformanceMetricChip(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxHeight().background(accent.copy(alpha = .06f), RoundedCornerShape(6.dp)).border(1.dp, accent.copy(alpha = .28f), RoundedCornerShape(6.dp)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = Color.Gray, fontSize = 6.sp, lineHeight = 7.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = accent, fontSize = 6.5.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun JsonMetricChip(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxHeight().background(color.copy(alpha = .055f), RoundedCornerShape(6.dp)).border(1.dp, color.copy(alpha = .30f), RoundedCornerShape(6.dp)).padding(horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = color, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(value, color = Color.White, fontSize = 6.5.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun JsonLinkActivityPanel(
    rx: Float,
    tx: Float,
    mainOnline: Boolean,
    nodeOnline: Boolean,
    phaseProvider: () -> Float,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier.background(Color(0xB0040B14), RoundedCornerShape(7.dp)).border(1.dp, Cyan.copy(alpha = .24f), RoundedCornerShape(7.dp)).padding(horizontal = 4.dp, vertical = 2.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val phase = phaseProvider()
            repeat(4) { line ->
                val y = size.height * (line + 1) / 5f
                drawLine(Cyan.copy(alpha = .045f), Offset(0f, y), Offset(size.width, y), 1f)
            }
            val nodeXs = floatArrayOf(size.width * .12f, size.width * .50f, size.width * .88f)
            val laneUp = size.height * .24f
            val laneDown = size.height * .76f
            drawLine(Cyan.copy(alpha = if (mainOnline) .68f else .20f), Offset(nodeXs[0], laneUp), Offset(nodeXs[2], laneUp), 1.dp.toPx(), StrokeCap.Round)
            drawLine(Pink.copy(alpha = if (mainOnline) .62f else .18f), Offset(nodeXs[2], laneDown), Offset(nodeXs[0], laneDown), 1.dp.toPx(), StrokeCap.Round)
            repeat(5) { packet ->
                val packetPhase = (phase + packet * .21f) % 1f
                val upX = nodeXs[0] + (nodeXs[2] - nodeXs[0]) * packetPhase
                val downX = nodeXs[2] - (nodeXs[2] - nodeXs[0]) * packetPhase
                val upAlpha = if (mainOnline) .45f + (tx / 60f).coerceIn(0f, .45f) else .15f
                val downAlpha = if (mainOnline) .45f + (rx / 120f).coerceIn(0f, .45f) else .15f
                drawCircle(Cyan.copy(alpha = .12f), 4.dp.toPx(), Offset(upX, laneUp))
                drawCircle(Cyan.copy(alpha = upAlpha), 1.4.dp.toPx(), Offset(upX, laneUp))
                drawCircle(Pink.copy(alpha = .10f), 4.dp.toPx(), Offset(downX, laneDown))
                drawCircle(Pink.copy(alpha = downAlpha), 1.4.dp.toPx(), Offset(downX, laneDown))
            }
            nodeXs.forEachIndexed { index, x ->
                val online = when (index) { 0 -> true; 1 -> mainOnline; else -> nodeOnline }
                val color = when (index) { 0 -> Cyan; 1 -> Red; else -> Yellow }
                drawCircle(color.copy(alpha = if (online) .12f + phase * .06f else .035f), if (compact) 8.dp.toPx() else 10.dp.toPx(), Offset(x, size.height * .51f))
                drawCircle(color.copy(alpha = if (online) .92f else .30f), if (compact) 2.4.dp.toPx() else 3.dp.toPx(), Offset(x, size.height * .51f))
            }
        }
        Text("TX  OUTBOUND  →", color = Cyan, fontSize = if (compact) 6.sp else 6.sp, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.TopStart).padding(start = 2.dp))
        Text("RX  INBOUND   ←", color = Pink, fontSize = if (compact) 6.sp else 6.sp, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.BottomStart).padding(start = 2.dp))
        Row(Modifier.fillMaxWidth().align(Alignment.Center), horizontalArrangement = Arrangement.SpaceAround) {
            JsonTopologyNode("APP", "控制", Cyan, true, compact)
            JsonTopologyNode("MAIN", if (mainOnline) "在线" else "离线", Red, mainOnline, compact)
            JsonTopologyNode("NODE", if (nodeOnline) "同步" else "等待", Yellow, nodeOnline, compact)
        }
    }
}

@Composable
private fun JsonTopologyNode(label: String, status: String, color: Color, online: Boolean, compact: Boolean) {
    Row(
        Modifier.width(if (compact) 47.dp else 60.dp).height(if (compact) 15.dp else 19.dp)
            .background(Color(0xEE07101B), RoundedCornerShape(5.dp))
            .border(.7.dp, color.copy(alpha = if (online) .70f else .28f), RoundedCornerShape(5.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(if (compact) 3.dp else 4.dp).background(if (online) Green else Color.Gray, CircleShape))
        Spacer(Modifier.width(3.dp))
        Text(label, color = color.copy(alpha = if (online) 1f else .48f), fontSize = if (compact) 6.sp else 6.5.sp, lineHeight = if (compact) 7.sp else 7.5.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Spacer(Modifier.width(2.dp))
        Text(status.take(4), color = if (online) Green else Color.Gray, fontSize = if (compact) 6.sp else 6.sp, lineHeight = if (compact) 7.sp else 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun JsonTerminalBackdrop(phaseProvider: () -> Float, healthy: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val phase = phaseProvider()
        val grid = 14.dp.toPx()
        var y = 0f
        while (y < size.height) {
            drawLine(Cyan.copy(alpha = .025f), Offset(0f, y), Offset(size.width, y), 1f)
            y += grid
        }
        val scanY = size.height * phase
        drawLine(Cyan.copy(alpha = .025f), Offset(0f, scanY), Offset(size.width, scanY), 7.dp.toPx())
        drawLine(Cyan.copy(alpha = .20f), Offset(0f, scanY), Offset(size.width, scanY), .7.dp.toPx())
        val railX = size.width - 2.dp.toPx()
        drawLine(Cyan.copy(alpha = .16f), Offset(railX, 0f), Offset(railX, size.height), 1.dp.toPx())
        repeat(5) { packet ->
            val packetPhase = (phase + packet * .19f) % 1f
            val packetY = size.height * packetPhase
            val color = if (packet % 3 == 0) Pink else if (packet % 3 == 1) Cyan else if (healthy) Green else Yellow
            drawCircle(color.copy(alpha = .12f), 4.dp.toPx(), Offset(railX, packetY))
            drawCircle(color.copy(alpha = .85f), 1.3.dp.toPx(), Offset(railX, packetY))
        }
    }
}

@Composable
private fun JsonTerminalHeader(compact: Boolean) {
    val seqWidth = if (compact) 25.dp else 32.dp
    val timeWidth = if (compact) 38.dp else 48.dp
    val dirWidth = if (compact) 21.dp else 27.dp
    val srcWidth = if (compact) 20.dp else 26.dp
    val lenWidth = if (compact) 28.dp else 36.dp
    Row(
        Modifier.fillMaxWidth().height(if (compact) 12.dp else 15.dp).background(Cyan.copy(alpha = .07f), RoundedCornerShape(3.dp)).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        JsonTerminalHeaderCell("SEQ", seqWidth, compact)
        JsonTerminalHeaderCell("TIME", timeWidth, compact)
        JsonTerminalHeaderCell("DIR", dirWidth, compact)
        JsonTerminalHeaderCell("SRC", srcWidth, compact)
        JsonTerminalHeaderCell("LEN", lenWidth, compact)
        Text("PAYLOAD", color = Cyan.copy(alpha = .72f), fontSize = if (compact) 6.sp else 6.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun JsonTerminalHeaderCell(label: String, width: Dp, compact: Boolean) {
    Text(label, color = Cyan.copy(alpha = .72f), fontSize = if (compact) 6.sp else 6.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.width(width), maxLines = 1)
}

@Composable
private fun JsonTerminalLine(frame: JsonLinkFrame, index: Int, compact: Boolean, modifier: Modifier = Modifier) {
    val sourceColor = when (frame.source) {
        "主板" -> Red
        "副板" -> Yellow
        else -> Cyan
    }
    val directionColor = if (frame.direction == "RX") Cyan else Pink
    val seqWidth = if (compact) 25.dp else 32.dp
    val timeWidth = if (compact) 38.dp else 48.dp
    val dirWidth = if (compact) 21.dp else 27.dp
    val srcWidth = if (compact) 20.dp else 26.dp
    val lenWidth = if (compact) 28.dp else 36.dp
    val textSize = if (compact) 6.sp else 6.5.sp
    Row(
        modifier.fillMaxWidth()
            .background(if (index == 0) directionColor.copy(alpha = .075f) else if (index % 2 == 0) Cyan.copy(alpha = .025f) else Color.Transparent, RoundedCornerShape(3.dp))
            .border(if (index == 0) .6.dp else 0.dp, if (index == 0) directionColor.copy(alpha = .24f) else Color.Transparent, RoundedCornerShape(3.dp))
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("%04d".format(frame.sequence % 10_000), color = Color(0xFF8394AA), fontSize = textSize, fontFamily = FontFamily.Monospace, modifier = Modifier.width(seqWidth), maxLines = 1)
        Text(frame.timestamp.substringBeforeLast('.'), color = Color(0xFFAAB7C9), fontSize = textSize, fontFamily = FontFamily.Monospace, modifier = Modifier.width(timeWidth), maxLines = 1)
        Box(Modifier.width(dirWidth), contentAlignment = Alignment.CenterStart) {
            Text(if (frame.direction == "RX") "↓RX" else "↑TX", color = directionColor, fontSize = textSize, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, maxLines = 1)
        }
        Text(when (frame.source) { "主板" -> "M"; "副板" -> "N"; else -> "A" }, color = sourceColor, fontSize = textSize, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, modifier = Modifier.width(srcWidth), maxLines = 1)
        Text(formatJsonByteCount(frame.payload.toByteArray(Charsets.UTF_8).size.toLong()), color = Color(0xFF8FA2B8), fontSize = textSize, fontFamily = FontFamily.Monospace, modifier = Modifier.width(lenWidth), maxLines = 1)
        Text(highlightJson(frame.payload), fontSize = if (compact) 6.sp else 7.sp, lineHeight = if (compact) 7.sp else 8.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

private fun formatJsonLinkRate(rateKbps: Float): String = when {
    rateKbps >= 1024f -> "%.1fM/s".format(rateKbps / 1024f)
    rateKbps >= 100f -> "%.0fK/s".format(rateKbps)
    else -> "%.1fK/s".format(rateKbps)
}

private fun formatJsonByteCount(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1fM".format(bytes / (1024f * 1024f))
    bytes >= 1024L -> "%.1fK".format(bytes / 1024f)
    else -> "${bytes}B"
}

private fun highlightJson(payload: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < payload.length) {
        val char = payload[index]
        when {
            char == '"' -> {
                val end = payload.indexOf('"', index + 1).let { if (it < 0) payload.lastIndex else it }
                val isKey = payload.drop(end + 1).firstOrNull { !it.isWhitespace() } == ':'
                pushStyle(SpanStyle(color = if (isKey) Pink else Cyan))
                append(payload.substring(index, end + 1))
                pop()
                index = end + 1
            }
            char.isDigit() || (char == '-' && payload.getOrNull(index + 1)?.isDigit() == true) -> {
                var end = index + 1
                while (end < payload.length && (payload[end].isDigit() || payload[end] in ".eE+-")) end++
                pushStyle(SpanStyle(color = Green))
                append(payload.substring(index, end))
                pop()
                index = end
            }
            payload.startsWith("true", index) || payload.startsWith("false", index) || payload.startsWith("null", index) -> {
                val token = when {
                    payload.startsWith("true", index) -> "true"
                    payload.startsWith("false", index) -> "false"
                    else -> "null"
                }
                pushStyle(SpanStyle(color = Yellow))
                append(token)
                pop()
                index += token.length
            }
            else -> {
                pushStyle(SpanStyle(color = if (char in "{}[],:" ) Color(0xFF8796AA) else Color(0xFFB7D8E8)))
                append(char)
                pop()
                index++
            }
        }
    }
}

@Composable
private fun JsonSourceLegend(label: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Box(Modifier.size(4.dp).background(color, CircleShape))
        Spacer(Modifier.width(3.dp))
        Text(label, color = color, fontSize = 6.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun JsonTrafficTotal(label: String, bytes: Long, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxHeight().background(color.copy(alpha = .045f), RoundedCornerShape(5.dp)).border(.6.dp, color.copy(alpha = .22f), RoundedCornerShape(5.dp)).padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(label, color = color, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Spacer(Modifier.width(2.dp))
        Text(formatJsonByteCount(bytes), color = Color.White, fontSize = 6.sp, lineHeight = 7.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun Int.floorMod(modulus: Int): Int = ((this % modulus) + modulus) % modulus

@Composable
private fun TacticalTelemetryCard(title: String, accent: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.background(Brush.horizontalGradient(listOf(accent.copy(alpha = .075f), Color(0xE6050A13))), RoundedCornerShape(10.dp)).border(1.dp, accent.copy(alpha = .52f), RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(11.dp).background(accent, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(5.dp))
            Text(title, color = accent, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        content()
    }
}

@Composable
private fun TelemetryMetricCell(label: String, value: String, accent: Color, modifier: Modifier = Modifier, icon: StatusIconKind? = null) {
    Column(
        modifier.fillMaxHeight().background(Color(0x800A1220), RoundedCornerShape(6.dp)).border(1.dp, accent.copy(alpha = .10f), RoundedCornerShape(6.dp)).padding(horizontal = 3.dp, vertical = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                StatusActionIcon(icon, accent, Modifier.size(8.dp))
                Spacer(Modifier.width(2.dp))
            }
            Text(label, color = Color.Gray, fontSize = 6.sp, lineHeight = 7.sp, textAlign = TextAlign.Center, maxLines = 1)
        }
        Text(value, color = accent, fontSize = 7.5.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BoardLinkChain(vm: TelemetryViewModel, modifier: Modifier = Modifier) {
    val mainColor = if (vm.connected) Green else Red
    val nodeColor = if (vm.nodeOnline) Green else Yellow
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        BoardLinkNode("主板", mainColor)
        BoardLinkSegment(vm.connected, Modifier.weight(1f))
        BoardLinkNode("副板", nodeColor)
        BoardLinkSegment(vm.nodeOnline, Modifier.weight(1f))
        BoardLinkNode("APP", if (vm.connected) Cyan else Color.Gray)
    }
}

@Composable
private fun BoardLinkNode(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.size(18.dp).background(color.copy(alpha = .11f), CircleShape).border(1.dp, color.copy(alpha = .72f), CircleShape), contentAlignment = Alignment.Center) {
            StatusActionIcon(if (label == "APP") StatusIconKind.PHONE else StatusIconKind.FIRMWARE, color, Modifier.size(10.dp))
        }
        Text(label, color = Color.LightGray, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun BoardLinkSegment(active: Boolean, modifier: Modifier = Modifier) {
    val color = if (active) Green else Color.Gray
    val phase by rememberAmbientPhase(1_350)
    Canvas(modifier.height(15.dp).padding(horizontal = 3.dp)) {
        drawLine(color.copy(alpha = if (active) .62f else .16f), Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
        repeat(4) { index ->
            val local = (phase + index * .25f) % 1f
            val radius = if (active) 1.7.dp.toPx() else .9.dp.toPx()
            drawCircle(color.copy(alpha = if (active) .88f else .20f), radius, Offset(size.width * local, center.y))
            if (active) drawCircle(color.copy(alpha = .11f), radius * 2.8f, Offset(size.width * local, center.y))
        }
    }
}

@Composable
private fun SystemEventRow(message: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().background(Color(0x800A1220), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.size(9.dp).border(1.dp, color, CircleShape), contentAlignment = Alignment.Center) { Box(Modifier.size(3.dp).background(color, CircleShape)) }
        Text(message, color = color, fontSize = 6.sp, lineHeight = 7.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()), color = Color.Gray, fontSize = 6.sp, lineHeight = 7.sp, maxLines = 1)
    }
}

@Composable
private fun BoardStatusPanel(
    title: String,
    online: Boolean,
    freeBytes: Int,
    totalBytes: Int,
    accent: Color,
    linkText: String,
    detailText: String
) {
    val fraction = if (totalBytes > 0) (freeBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    val stateColor = if (online) accent else Red
    Column(
        Modifier.fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = .08f), Color(0xE6070B13))), RoundedCornerShape(11.dp))
            .border(1.dp, stateColor.copy(alpha = .58f), RoundedCornerShape(11.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (online) "● 在线" else "● 离线", color = stateColor, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("内存", color = Color.Gray, fontSize = 8.sp, maxLines = 1)
            Canvas(Modifier.weight(1f).height(7.dp).background(Color(0xFF050810), RoundedCornerShape(4.dp))) {
                drawRoundRect(stateColor.copy(alpha = if (online) .9f else .25f), size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height), cornerRadius = CornerRadius(size.height / 2f))
            }
            Text(if (totalBytes > 0) "${(fraction * 100).roundToInt()}%" else "--", color = stateColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(linkText, color = Color.LightGray, fontSize = 7.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detailText, color = Color.Gray, fontSize = 7.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun formatUptime(ms: Long): String {
    if (ms <= 0L) return "--"
    val seconds = ms / 1000L
    val hours = seconds / 3600L
    val minutes = (seconds % 3600L) / 60L
    return "%02d:%02d".format(hours, minutes)
}

@Composable
private fun BoardMemoryRow(
    name: String,
    online: Boolean,
    freeBytes: Int,
    totalBytes: Int,
    minimumBytes: Int,
    color: Color
) {
    val fraction = if (totalBytes > 0) (freeBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    val stateColor = if (online) color else Red
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (online) "● ONLINE" else "● OFFLINE", color = stateColor, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(9.dp).background(Color(0xFF050810), RoundedCornerShape(5.dp))) {
            drawRoundRect(
                color = stateColor.copy(alpha = if (online) .85f else .25f),
                size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height),
                cornerRadius = CornerRadius(size.height / 2f)
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("可用 ${freeBytes / 1024} KB / ${totalBytes / 1024} KB", color = Color.Gray, fontSize = 8.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("历史最低 ${minimumBytes / 1024} KB", color = Color.Gray, fontSize = 8.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ProfessionalAttitudeHud(
    roll: Float,
    pitch: Float,
    heading: Float,
    altitude: Float,
    speedKmh: Float,
    headingSource: String,
    modifier: Modifier = Modifier
) {
    val animatedHeading = rememberAnimatedHeading(heading)
    Canvas(modifier.background(Brush.verticalGradient(listOf(Color(0xCC0A1015), Color(0xE603070B), Color(0xCC0A1116))), RoundedCornerShape(8.dp))) {
        val c = center
        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(80, 255, 145)
            textAlign = AndroidPaint.Align.CENTER
            textSize = 9.sp.toPx()
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
        }

        val headingTapeTop = size.height - minOf(48.dp.toPx(), size.height * .24f)
        val sphereCenter = Offset(c.x, (headingTapeTop + 24.dp.toPx()) * .52f)
        val sphereRadius = minOf(size.width * .235f, headingTapeTop * .34f, 92.dp.toPx())
        val horizonOffset = pitch.coerceIn(-35f, 35f) / 35f * sphereRadius * .72f
        val sphereHorizonY = sphereCenter.y + horizonOffset
        val spherePath = Path().apply {
            addOval(
                androidx.compose.ui.geometry.Rect(
                    sphereCenter.x - sphereRadius,
                    sphereCenter.y - sphereRadius,
                    sphereCenter.x + sphereRadius,
                    sphereCenter.y + sphereRadius
                )
            )
        }

        // Circular artificial horizon: blue sky, magenta ground and moving pitch ladder.
        clipPath(spherePath) {
            rotate(-roll.coerceIn(-85f, 85f), pivot = sphereCenter) {
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFF123C72), Color(0xFF061B38))),
                    Offset(sphereCenter.x - sphereRadius * 2f, sphereHorizonY - sphereRadius * 3f),
                    androidx.compose.ui.geometry.Size(sphereRadius * 4f, sphereRadius * 3f)
                )
                drawRect(
                    Brush.verticalGradient(listOf(Color(0xFF40102F), Color(0xFF160718))),
                    Offset(sphereCenter.x - sphereRadius * 2f, sphereHorizonY),
                    androidx.compose.ui.geometry.Size(sphereRadius * 4f, sphereRadius * 3f)
                )
                drawLine(Color.White.copy(alpha = .82f), Offset(sphereCenter.x - sphereRadius * 1.3f, sphereHorizonY), Offset(sphereCenter.x + sphereRadius * 1.3f, sphereHorizonY), 1.5.dp.toPx())
                for (mark in -30..30 step 5) {
                    if (mark == 0) continue
                    val y = sphereHorizonY - mark / 5f * 9.dp.toPx()
                    val major = mark % 10 == 0
                    val halfWidth = if (major) sphereRadius * .48f else sphereRadius * .28f
                    drawLine(Color.White.copy(alpha = if (major) .9f else .55f), Offset(sphereCenter.x - halfWidth, y), Offset(sphereCenter.x + halfWidth, y), if (major) 1.5.dp.toPx() else 1.dp.toPx())
                }
            }
        }
        drawCircle(Color(0xFF020711), sphereRadius + 5.dp.toPx(), sphereCenter, style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
        drawCircle(Cyan.copy(alpha = .42f), sphereRadius + 2.dp.toPx(), sphereCenter, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))

        // Roll scale and moving bank pointer above the horizon sphere.
        val rollCenter = sphereCenter
        val rollRadius = sphereRadius + minOf(19.dp.toPx(), sphereRadius * .24f)
        for (bank in -60..60 step 10) {
            val a = Math.toRadians((bank - 90).toDouble())
            val outer = Offset(rollCenter.x + cos(a).toFloat() * rollRadius, rollCenter.y + sin(a).toFloat() * rollRadius)
            val innerR = rollRadius - (if (bank % 30 == 0) 8.dp.toPx() else 5.dp.toPx())
            val inner = Offset(rollCenter.x + cos(a).toFloat() * innerR, rollCenter.y + sin(a).toFloat() * innerR)
            drawLine(Color.White.copy(alpha = .7f), inner, outer, if (bank % 30 == 0) 2.dp.toPx() else 1.dp.toPx())
        }
        val bankAngle = Math.toRadians((roll.coerceIn(-60f, 60f) - 90f).toDouble())
        val pointer = Offset(rollCenter.x + cos(bankAngle).toFloat() * (rollRadius - 11.dp.toPx()), rollCenter.y + sin(bankAngle).toFloat() * (rollRadius - 11.dp.toPx()))
        drawCircle(Cyan, 4.dp.toPx(), pointer)

        // Full-height speed and altitude tapes with centered live-value windows.
        val tapeMargin = 6.dp.toPx()
        val tapeWidth = minOf(55.dp.toPx(), size.width * .17f)
        val tapeTop = minOf(48.dp.toPx(), headingTapeTop * .22f)
        val tapeBottom = headingTapeTop - 7.dp.toPx()
        val tapeHeight = (tapeBottom - tapeTop).coerceAtLeast(1.dp.toPx())
        val leftTapeCenter = tapeMargin + tapeWidth / 2f
        val rightTapeCenter = size.width - tapeMargin - tapeWidth / 2f
        val tapeCenterY = tapeTop + tapeHeight / 2f
        drawRoundRect(Color(0xE6050A12), Offset(tapeMargin, tapeTop), androidx.compose.ui.geometry.Size(tapeWidth, tapeHeight), CornerRadius(5.dp.toPx()))
        drawRoundRect(Color(0xE6050A12), Offset(size.width - tapeMargin - tapeWidth, tapeTop), androidx.compose.ui.geometry.Size(tapeWidth, tapeHeight), CornerRadius(5.dp.toPx()))
        drawRoundRect(Cyan.copy(alpha = .34f), Offset(tapeMargin, tapeTop), androidx.compose.ui.geometry.Size(tapeWidth, tapeHeight), CornerRadius(5.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawRoundRect(Green.copy(alpha = .34f), Offset(size.width - tapeMargin - tapeWidth, tapeTop), androidx.compose.ui.geometry.Size(tapeWidth, tapeHeight), CornerRadius(5.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        textPaint.color = android.graphics.Color.rgb(80, 255, 145)
        textPaint.textSize = 7.sp.toPx()
        drawContext.canvas.nativeCanvas.drawText("SPD", leftTapeCenter, tapeTop + 10.dp.toPx(), textPaint)
        drawContext.canvas.nativeCanvas.drawText("ALT", rightTapeCenter, tapeTop + 10.dp.toPx(), textPaint)
        for (tick in -3..3) {
            val y = tapeCenterY - tick * (tapeHeight - 28.dp.toPx()) / 6f
            val major = tick % 2 == 0
            drawLine(Color.White.copy(alpha = if (major) .55f else .25f), Offset(tapeMargin + tapeWidth - if (major) 11.dp.toPx() else 7.dp.toPx(), y), Offset(tapeMargin + tapeWidth - 2.dp.toPx(), y), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = if (major) .55f else .25f), Offset(size.width - tapeMargin - tapeWidth + 2.dp.toPx(), y), Offset(size.width - tapeMargin - tapeWidth + if (major) 11.dp.toPx() else 7.dp.toPx(), y), 1.dp.toPx())
            textPaint.color = android.graphics.Color.LTGRAY
            textPaint.textSize = 7.sp.toPx()
            drawContext.canvas.nativeCanvas.drawText("%.0f".format(speedKmh + tick * 10f), leftTapeCenter - 5.dp.toPx(), y + 3.dp.toPx(), textPaint)
            drawContext.canvas.nativeCanvas.drawText("%.0f".format(altitude + tick * 10f), rightTapeCenter + 5.dp.toPx(), y + 3.dp.toPx(), textPaint)
        }
        val valueWindowHeight = 21.dp.toPx()
        drawRoundRect(Color(0xFF07131E), Offset(tapeMargin, tapeCenterY - valueWindowHeight / 2f), androidx.compose.ui.geometry.Size(tapeWidth, valueWindowHeight), CornerRadius(4.dp.toPx()))
        drawRoundRect(Cyan, Offset(tapeMargin, tapeCenterY - valueWindowHeight / 2f), androidx.compose.ui.geometry.Size(tapeWidth, valueWindowHeight), CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawRoundRect(Color(0xFF07130E), Offset(size.width - tapeMargin - tapeWidth, tapeCenterY - valueWindowHeight / 2f), androidx.compose.ui.geometry.Size(tapeWidth, valueWindowHeight), CornerRadius(4.dp.toPx()))
        drawRoundRect(Green, Offset(size.width - tapeMargin - tapeWidth, tapeCenterY - valueWindowHeight / 2f), androidx.compose.ui.geometry.Size(tapeWidth, valueWindowHeight), CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        textPaint.textSize = 11.sp.toPx()
        textPaint.color = android.graphics.Color.CYAN
        drawContext.canvas.nativeCanvas.drawText("%.1f".format(speedKmh), leftTapeCenter, tapeCenterY + 4.dp.toPx(), textPaint)
        textPaint.color = android.graphics.Color.rgb(80, 255, 145)
        drawContext.canvas.nativeCanvas.drawText("%.1f".format(altitude), rightTapeCenter, tapeCenterY + 4.dp.toPx(), textPaint)

        // Fixed aircraft reference symbol drawn above all moving layers.
        val wingSpan = minOf(52.dp.toPx(), sphereRadius * .72f)
        val wingGap = minOf(11.dp.toPx(), wingSpan * .28f)
        drawLine(Cyan.copy(alpha = .24f), Offset(sphereCenter.x - wingSpan, sphereCenter.y), Offset(sphereCenter.x - wingGap, sphereCenter.y), 7.dp.toPx(), StrokeCap.Round)
        drawLine(Cyan.copy(alpha = .24f), Offset(sphereCenter.x + wingGap, sphereCenter.y), Offset(sphereCenter.x + wingSpan, sphereCenter.y), 7.dp.toPx(), StrokeCap.Round)
        drawLine(Cyan, Offset(sphereCenter.x - wingSpan, sphereCenter.y), Offset(sphereCenter.x - wingGap, sphereCenter.y), 2.dp.toPx())
        drawLine(Cyan, Offset(sphereCenter.x + wingGap, sphereCenter.y), Offset(sphereCenter.x + wingSpan, sphereCenter.y), 2.dp.toPx())
        drawLine(Cyan, Offset(sphereCenter.x - 10.dp.toPx(), sphereCenter.y), Offset(sphereCenter.x, sphereCenter.y + 8.dp.toPx()), 2.dp.toPx())
        drawLine(Cyan, Offset(sphereCenter.x + 10.dp.toPx(), sphereCenter.y), Offset(sphereCenter.x, sphereCenter.y + 8.dp.toPx()), 2.dp.toPx())
        drawCircle(Cyan, 3.dp.toPx(), sphereCenter)

        // Heading tape.
        drawRect(Color(0xE6050A12), Offset(0f, headingTapeTop), androidx.compose.ui.geometry.Size(size.width, size.height - headingTapeTop))
        val visibleHeading = normalizeHeading(animatedHeading)
        val baseBearing = (visibleHeading / 10f).toInt() * 10
        for (tickIndex in -7..7) {
            val rawBearing = baseBearing + tickIndex * 10
            val bearing = ((rawBearing % 360) + 360) % 360
            val offsetDeg = rawBearing - visibleHeading
            val x = c.x + offsetDeg / 120f * size.width * .8f
            val major = bearing % 30 == 0
            drawLine(Cyan.copy(alpha = .75f), Offset(x, headingTapeTop + 2.dp.toPx()), Offset(x, headingTapeTop + if (major) 11.dp.toPx() else 7.dp.toPx()), 1.dp.toPx())
            if (major) {
                textPaint.color = android.graphics.Color.rgb(80, 255, 145)
                textPaint.textSize = 8.sp.toPx()
                val headingLabel = when (bearing) {
                    0 -> "N"
                    90 -> "E"
                    180 -> "S"
                    270 -> "W"
                    else -> "%03d".format(bearing)
                }
                drawContext.canvas.nativeCanvas.drawText(headingLabel, x, headingTapeTop + 23.dp.toPx(), textPaint)
            }
        }
        // Short lubber notch only; a full-height line ran straight through the readout.
        drawLine(Cyan, Offset(c.x, headingTapeTop), Offset(c.x, headingTapeTop + 13.dp.toPx()), 2.dp.toPx())
        textPaint.color = android.graphics.Color.rgb(90, 255, 140)
        textPaint.textSize = 10.sp.toPx()
        val headingReadout = "%03.0f°  $headingSource".format(visibleHeading)
        val readoutWidth = textPaint.measureText(headingReadout)
        val readoutBaseline = size.height - 3.dp.toPx()
        val readoutTopLeft = Offset(c.x - readoutWidth / 2f - 6.dp.toPx(), readoutBaseline - textPaint.textSize - 1.dp.toPx())
        val readoutSize = androidx.compose.ui.geometry.Size(readoutWidth + 12.dp.toPx(), textPaint.textSize + 4.dp.toPx())
        val readoutCorner = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
        // Opaque plate so tape labels passing underneath never collide with the readout.
        drawRoundRect(Color(0xF2050A12), readoutTopLeft, readoutSize, readoutCorner)
        drawRoundRect(Cyan.copy(alpha = .55f), readoutTopLeft, readoutSize, readoutCorner, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        drawContext.canvas.nativeCanvas.drawText(headingReadout, c.x, readoutBaseline, textPaint)
    }
}

private fun normalizeHeading(value: Float): Float {
    if (!value.isFinite()) return 0f
    return ((value % 360f) + 360f) % 360f
}

@Composable
private fun rememberAnimatedHeading(heading: Float): Float {
    val normalizedTarget = normalizeHeading(heading)
    var unwrappedTarget by remember { mutableFloatStateOf(normalizedTarget) }
    LaunchedEffect(normalizedTarget) {
        val currentNormalized = normalizeHeading(unwrappedTarget)
        var shortestDelta = normalizedTarget - currentNormalized
        if (shortestDelta > 180f) shortestDelta -= 360f
        if (shortestDelta < -180f) shortestDelta += 360f
        unwrappedTarget += shortestDelta
    }
    val animated by animateFloatAsState(
        targetValue = unwrappedTarget,
        animationSpec = tween(durationMillis = 260),
        label = "heading_tape"
    )
    return animated
}

@Composable
private fun HeadingCompass(heading: Float, source: String) {
    val animatedHeading = rememberAnimatedHeading(heading)
    val visibleHeading = normalizeHeading(animatedHeading)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Canvas(Modifier.size(154.dp)) {
            val radius = size.minDimension * .45f
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                textAlign = AndroidPaint.Align.CENTER
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            }
            drawCircle(Color(0xFF03070D), radius + 6.dp.toPx(), center)
            drawCircle(Cyan.copy(alpha = .35f), radius + 5.dp.toPx(), center, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            for (bearing in 0 until 360 step 10) {
                val relative = Math.toRadians((bearing - visibleHeading - 90f).toDouble())
                val major = bearing % 30 == 0
                val outer = Offset(center.x + cos(relative).toFloat() * radius, center.y + sin(relative).toFloat() * radius)
                val innerRadius = radius - (if (major) 10.dp.toPx() else 5.dp.toPx())
                val inner = Offset(center.x + cos(relative).toFloat() * innerRadius, center.y + sin(relative).toFloat() * innerRadius)
                drawLine(if (major) Color.White else Cyan.copy(alpha = .5f), inner, outer, if (major) 1.5.dp.toPx() else 1.dp.toPx())
                if (bearing % 90 == 0) {
                    val labelRadius = radius - 20.dp.toPx()
                    val labelPos = Offset(center.x + cos(relative).toFloat() * labelRadius, center.y + sin(relative).toFloat() * labelRadius)
                    paint.color = when (bearing) { 0 -> android.graphics.Color.RED; else -> android.graphics.Color.WHITE }
                    paint.textSize = 13.sp.toPx()
                    val label = when (bearing) { 0 -> "N"; 90 -> "E"; 180 -> "S"; else -> "W" }
                    drawContext.canvas.nativeCanvas.drawText(label, labelPos.x, labelPos.y + 4.dp.toPx(), paint)
                }
            }
            drawLine(Pink.copy(alpha = .4f), center, Offset(center.x, center.y - radius + 13.dp.toPx()), 8.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, center, Offset(center.x, center.y - radius + 13.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
            drawCircle(Pink, 6.dp.toPx(), center)
            drawCircle(Color.White, 2.dp.toPx(), center)
            paint.color = android.graphics.Color.CYAN
            paint.textSize = 17.sp.toPx()
            drawContext.canvas.nativeCanvas.drawText("%03.0f°".format(visibleHeading), center.x, center.y + 29.dp.toPx(), paint)
        }
        Text("航向来源：$source", color = if (source == "GPS") Green else Yellow, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TrendChart(samples: List<Float>, color: Color, title: String, unit: String, compact: Boolean = false) {
    val points = samples.takeLast(80).filter { it.isFinite() }
    val rawMin = points.minOrNull() ?: 0f
    val rawMax = points.maxOrNull() ?: 1f
    val padding = ((rawMax - rawMin) * .15f).coerceAtLeast(if (unit == "V") .1f else 1f)
    val minValue = rawMin - padding
    val maxValue = rawMax + padding
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (points.isEmpty()) "等待数据" else "${points.size} samples", color = Color.Gray, fontSize = 8.sp, maxLines = 1)
        }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(if (compact) 48.dp else 72.dp).background(Color(0xFF050810), RoundedCornerShape(7.dp))) {
            for (i in 1..3) {
                val y = size.height * i / 4f
                drawLine(Cyan.copy(alpha = .10f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            for (i in 1..5) {
                val x = size.width * i / 6f
                drawLine(Cyan.copy(alpha = .07f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
            if (points.size == 1) {
                drawCircle(color, 3.dp.toPx(), center)
            } else if (points.size > 1) {
                fun point(index: Int): Offset {
                    val x = size.width * index / (points.size - 1f)
                    val normalized = (points[index] - minValue) / (maxValue - minValue)
                    return Offset(x, size.height - normalized * size.height)
                }
                for (i in 1 until points.size) {
                    drawLine(color.copy(alpha = .18f), point(i - 1), point(i), 6.dp.toPx(), StrokeCap.Round)
                    drawLine(color, point(i - 1), point(i), 2.dp.toPx(), StrokeCap.Round)
                }
                drawCircle(Color.White, 2.5.dp.toPx(), point(points.lastIndex))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("MIN %.1f%s".format(rawMin, unit), color = Color.Gray, fontSize = 8.sp)
            Text("MAX %.1f%s".format(rawMax, unit), color = Color.Gray, fontSize = 8.sp)
        }
    }
}

@Composable
private fun TelemetryCard(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().border(1.dp, Cyan.copy(alpha = .55f), RoundedCornerShape(12.dp)).background(Brush.horizontalGradient(listOf(Color(0xE60D1423), Color(0xE6080B13))), RoundedCornerShape(12.dp)).padding(10.dp)) {
        Text("// $title", color = Pink, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun MetricRow(items: List<Pair<String, String>>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (label, value) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = Color.Gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable private fun Group(title: String, content: @Composable () -> Unit) { Text(title, color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold); content(); Spacer(Modifier.height(8.dp)) }
@Composable private fun Item(name: String, value: String) { Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(name, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.weight(.42f), maxLines = 1, overflow = TextOverflow.Ellipsis); Spacer(Modifier.width(6.dp)); Text(value, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(.58f), maxLines = 1, overflow = TextOverflow.Ellipsis) } }

/** esp_reset_reason_t values (ESP-IDF) in plain words for the diagnostics log. */
internal fun espResetReasonLabel(code: Int): String = when (code) {
    1 -> "上电"
    2 -> "外部复位引脚"
    3 -> "软件重启（含 OTA）"
    4 -> "程序崩溃 PANIC"
    5 -> "中断看门狗"
    6 -> "任务看门狗（主循环卡住）"
    7 -> "看门狗"
    8 -> "深度睡眠唤醒"
    9 -> "供电欠压 BROWNOUT（电池电量低或电机启动压降）"
    10 -> "SDIO"
    11 -> "USB"
    12 -> "JTAG"
    13 -> "eFuse"
    14 -> "电源毛刺"
    15 -> "CPU 锁死"
    else -> "未知（$code）"
}
