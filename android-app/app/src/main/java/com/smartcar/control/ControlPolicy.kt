package com.smartcar.control

import kotlin.math.abs
import kotlin.math.roundToInt

data class DriveCommand(val speed: Int, val steering: Int)

/**
 * Pure control shaping shared by every manual and programmed input surface.
 *
 * Manual inputs (stick, D-pad, phone tilt) set [rescaleDeadZone]: the dead zone
 * is removed and the rest of the travel re-expanded, so output grows from 0
 * just past the dead zone instead of jumping straight to the dead-zone value.
 * Programmed commands (waypoint guidance, calibration) keep the plain cut so
 * their small corrections are not scaled down.
 */
fun shapeDriveCommand(
    requestedSpeed: Int,
    requestedSteering: Int,
    speedLimit: Int,
    deadZonePercent: Int,
    steeringGainPercent: Int,
    precisionMode: Boolean,
    rescaleDeadZone: Boolean = false,
): DriveCommand {
    val limit = speedLimit.coerceIn(10, 100)
    val deadZone = deadZonePercent.coerceIn(0, 25)
    var speed: Int
    var steering: Int
    if (rescaleDeadZone) {
        speed = removeDeadZone(requestedSpeed.coerceIn(-limit, limit), deadZone, limit)
        steering = removeDeadZone(requestedSteering.coerceIn(-100, 100), deadZone, 100)
    } else {
        speed = if (abs(requestedSpeed) <= deadZone) 0 else requestedSpeed
        steering = if (abs(requestedSteering) <= deadZone) 0 else requestedSteering
    }
    speed = speed.coerceIn(-limit, limit)
    steering = (steering * steeringGainPercent.coerceIn(60, 140) / 100f)
        .roundToInt().coerceIn(-100, 100)
    if (precisionMode) {
        val sign = if (speed < 0) -1 else 1
        speed = sign * (abs(speed) * abs(speed) / limit)
        steering = (steering * .65f).roundToInt()
    }
    return DriveCommand(speed.coerceIn(-100, 100), steering.coerceIn(-100, 100))
}

/** Maps |value| in deadZone..fullScale onto 0..fullScale, keeping the sign. */
internal fun removeDeadZone(value: Int, deadZone: Int, fullScale: Int): Int {
    val magnitude = abs(value)
    if (magnitude <= deadZone || fullScale <= deadZone) return 0
    val expanded = ((magnitude - deadZone) * fullScale.toFloat() / (fullScale - deadZone))
        .roundToInt().coerceAtMost(fullScale)
    return if (value < 0) -expanded else expanded
}

/**
 * Joystick steering response: half linear, half cubic. Small deflections give
 * fine corrections (25% stick -> ~13%), full deflection still gives 100%.
 */
fun joystickSteeringCurve(deflection: Float): Int {
    val x = deflection.coerceIn(-1f, 1f)
    val shaped = STEERING_LINEAR_SHARE * x + (1f - STEERING_LINEAR_SHARE) * x * x * x
    return (shaped * 100f).roundToInt()
}

private const val STEERING_LINEAR_SHARE = .5f
