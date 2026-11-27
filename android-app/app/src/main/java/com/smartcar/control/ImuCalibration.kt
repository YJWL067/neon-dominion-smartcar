package com.smartcar.control

import kotlin.math.abs

/**
 * MPU6050 calibration status as reported by the sensor node (node 1.8.0+,
 * telemetry `imu.cal`). The node measures gyro bias and mounting tilt while
 * the car stands still on level ground and keeps both in its flash.
 */
data class ImuCalibrationStatus(
    /** "idle", "running", "ok" or "failed": the last user calibration since node boot. */
    val state: String = "idle",
    val progressPercent: Int = 0,
    /** "", "moving", "tilted", "bias_range" or "imu_offline". */
    val error: String = "",
    /** "none", "flash", "boot" or "user": where the gyro bias in use came from. */
    val biasSource: String = "none",
    val gyroBiasDps: FloatArray = FloatArray(3),
    val levelValid: Boolean = false,
    val levelRollDeg: Float = 0f,
    val levelPitchDeg: Float = 0f,
    val temperatureC: Float = 0f,
    val calibrationTemperatureC: Float = 0f,
    val calibrationCount: Int = 0,
) {
    val running get() = state == STATE_RUNNING

    /** Die temperature change since the stored calibration; bias drifts with it. */
    val temperatureDriftC get() = temperatureC - calibrationTemperatureC

    /**
     * True when a fresh calibration is worth suggesting: none is stored, or the
     * node is running on a flash bias taken at a very different temperature.
     */
    val recommended: Boolean
        get() = !levelValid || biasSource == SOURCE_NONE ||
            (biasSource == SOURCE_FLASH && abs(temperatureDriftC) >= DRIFT_WARN_C)

    fun headline(): String = when (state) {
        STATE_RUNNING -> "校准中 · 保持静止 $progressPercent%"
        STATE_OK -> "校准完成 · 已写入副板"
        STATE_FAILED -> "校准失败 · ${failureText(error)}"
        else -> when {
            biasSource == SOURCE_NONE -> "未校准 · 陀螺零偏未建立"
            !levelValid -> "仅零偏 · 未做水平校准"
            recommended -> "建议重新校准 · 温度变化 %+.0f°C".format(temperatureDriftC)
            else -> "已校准 · ${sourceText(biasSource)}"
        }
    }

    override fun equals(other: Any?): Boolean =
        other is ImuCalibrationStatus && state == other.state &&
            progressPercent == other.progressPercent && error == other.error &&
            biasSource == other.biasSource && gyroBiasDps.contentEquals(other.gyroBiasDps) &&
            levelValid == other.levelValid && levelRollDeg == other.levelRollDeg &&
            levelPitchDeg == other.levelPitchDeg && temperatureC == other.temperatureC &&
            calibrationTemperatureC == other.calibrationTemperatureC &&
            calibrationCount == other.calibrationCount

    override fun hashCode(): Int = 31 * state.hashCode() + gyroBiasDps.contentHashCode()

    companion object {
        const val STATE_RUNNING = "running"
        const val STATE_OK = "ok"
        const val STATE_FAILED = "failed"
        const val SOURCE_NONE = "none"
        const val SOURCE_FLASH = "flash"
        const val DRIFT_WARN_C = 15f

        fun failureText(error: String): String = when (error) {
            "moving" -> "车辆未保持静止，请停稳后重试"
            "tilted" -> "车身倾斜超过 20°，请放到平地"
            "bias_range" -> "陀螺零偏异常，请检查 MPU6050"
            "imu_offline" -> "MPU6050 无响应"
            "node_offline" -> "副板离线"
            "unauthorized" -> "控制认证失败，请检查控制密钥"
            else -> "未知原因"
        }

        fun sourceText(source: String): String = when (source) {
            "flash" -> "沿用已存零偏"
            "boot" -> "开机静止自动刷新"
            "user" -> "本次开机手动校准"
            else -> "无"
        }
    }
}
