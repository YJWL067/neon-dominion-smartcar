package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImuCalibrationTest {
    private val calibrated = ImuCalibrationStatus(
        biasSource = "boot",
        levelValid = true,
        temperatureC = 31f,
        calibrationTemperatureC = 29f,
        calibrationCount = 2,
    )

    @Test
    fun runningShowsProgress() {
        val status = calibrated.copy(state = "running", progressPercent = 42)
        assertTrue(status.running)
        assertEquals("校准中 · 保持静止 42%", status.headline())
    }

    @Test
    fun failureExplainsWhatToDo() {
        val status = calibrated.copy(state = "failed", error = "tilted")
        assertEquals("校准失败 · 车身倾斜超过 20°，请放到平地", status.headline())
    }

    @Test
    fun freshCalibrationIsNotFlagged() {
        assertFalse(calibrated.recommended)
        assertEquals("已校准 · 开机静止自动刷新", calibrated.headline())
    }

    @Test
    fun missingLevelOrBiasIsRecommended() {
        assertTrue(ImuCalibrationStatus().recommended)
        assertEquals("未校准 · 陀螺零偏未建立", ImuCalibrationStatus().headline())
        assertEquals("仅零偏 · 未做水平校准", calibrated.copy(levelValid = false).headline())
    }

    @Test
    fun largeTemperatureDriftOnAStoredBiasIsRecommended() {
        val cold = calibrated.copy(biasSource = "flash", temperatureC = 12f, calibrationTemperatureC = 35f)
        assertTrue(cold.recommended)
        assertEquals("建议重新校准 · 温度变化 -23°C", cold.headline())
        // A bias re-measured this boot is current whatever the stored temperature.
        assertFalse(cold.copy(biasSource = "boot").recommended)
    }

    @Test
    fun equalityComparesBiasContents() {
        val a = calibrated.copy(gyroBiasDps = floatArrayOf(.1f, -.2f, .3f))
        val b = calibrated.copy(gyroBiasDps = floatArrayOf(.1f, -.2f, .3f))
        assertEquals(a, b)
        assertFalse(a == b.copy(gyroBiasDps = floatArrayOf(.1f, -.2f, .4f)))
    }
}
