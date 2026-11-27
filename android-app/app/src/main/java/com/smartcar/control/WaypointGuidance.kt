package com.smartcar.control

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class WaypointGuidance(
    val distanceM: Float,
    val targetBearingDeg: Float,
    val headingErrorDeg: Float,
    val speedCommand: Int,
    val steeringCommand: Int,
    val arrived: Boolean
)

enum class NavigationMissionMode(val label: String) {
    NONE("待机"),
    WAYPOINT_ROUTE("航点任务"),
    RETURN_HOME("返航"),
    TRACK_FOLLOW("轨迹跟随")
}

fun shortestHeadingError(targetDeg: Float, currentDeg: Float): Float =
    ((targetDeg - currentDeg + 540f) % 360f) - 180f

fun planWaypointGuidance(
    latitude: Double,
    longitude: Double,
    headingDeg: Float,
    targetLatitude: Double,
    targetLongitude: Double,
    speedLimit: Int,
    arrivalRadiusM: Float = 2f,
    steeringLimit: Int = 100
): WaypointGuidance {
    val earthRadiusM = 6_371_000.0
    val lat1 = Math.toRadians(latitude)
    val lat2 = Math.toRadians(targetLatitude)
    val deltaLat = lat2 - lat1
    val deltaLon = Math.toRadians(targetLongitude - longitude)
    val h = sin(deltaLat / 2.0) * sin(deltaLat / 2.0) +
        cos(lat1) * cos(lat2) * sin(deltaLon / 2.0) * sin(deltaLon / 2.0)
    val distance = (earthRadiusM * 2.0 * atan2(sqrt(h), sqrt(max(0.0, 1.0 - h)))).toFloat()
    val y = sin(deltaLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(deltaLon)
    val bearing = ((Math.toDegrees(atan2(y, x)).toFloat() % 360f) + 360f) % 360f
    val error = shortestHeadingError(bearing, headingDeg)
    val arrived = distance <= arrivalRadiusM
    if (arrived) return WaypointGuidance(distance, bearing, error, 0, 0, true)

    val maxSpeed = speedLimit.coerceIn(10, 100)
    val distanceScale = (distance / 8f).coerceIn(.28f, 1f)
    val turnScale = (1f - abs(error) / 120f).coerceIn(.20f, 1f)
    val forward = (maxSpeed * distanceScale * turnScale).roundToInt().coerceAtLeast(10)
    val maxSteering = steeringLimit.coerceIn(20, 100)
    val steering = (error * 1.15f).roundToInt().coerceIn(-maxSteering, maxSteering)
    // Vehicle protocol uses negative speed for forward travel.
    return WaypointGuidance(distance, bearing, error, -forward, steering, false)
}
