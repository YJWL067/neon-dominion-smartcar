package com.smartcar.control

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * WGS-84 <-> GCJ-02 conversion using the widely published public algorithm.
 *
 * Since the switch to the system GPS + Tianditu (CGCS2000, practically WGS-84)
 * every new point is already WGS-84. This exists only so waypoints and tracks
 * saved by older builds from the previous phone-location SDK ("GCJ02") still render in
 * the right place. Accuracy of the inverse is about 1 m, adequate for display.
 */
object CoordinateTransform {
    private const val A = 6378245.0
    private const val EE = 0.00669342162296594323

    fun outsideChina(latitude: Double, longitude: Double): Boolean =
        longitude < 72.004 || longitude > 137.8347 || latitude < 0.8293 || latitude > 55.8271

    fun wgs84ToGcj02(latitude: Double, longitude: Double): Pair<Double, Double> {
        if (outsideChina(latitude, longitude)) return latitude to longitude
        val (dLat, dLon) = offset(latitude, longitude)
        return (latitude + dLat) to (longitude + dLon)
    }

    /** Iterative inverse of [wgs84ToGcj02]. */
    fun gcj02ToWgs84(latitude: Double, longitude: Double): Pair<Double, Double> {
        if (outsideChina(latitude, longitude)) return latitude to longitude
        var wgsLat = latitude
        var wgsLon = longitude
        repeat(8) {
            val (gcjLat, gcjLon) = wgs84ToGcj02(wgsLat, wgsLon)
            val errLat = gcjLat - latitude
            val errLon = gcjLon - longitude
            wgsLat -= errLat
            wgsLon -= errLon
            if (abs(errLat) < 1e-9 && abs(errLon) < 1e-9) return wgsLat to wgsLon
        }
        return wgsLat to wgsLon
    }

    private fun offset(latitude: Double, longitude: Double): Pair<Double, Double> {
        val x = longitude - 105.0
        val y = latitude - 35.0
        var dLat = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        dLat += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        dLat += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        dLat += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        var dLon = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        dLon += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        dLon += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        dLon += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        val radLat = latitude / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLon = (dLon * 180.0) / (A / sqrtMagic * cos(radLat) * PI)
        return dLat to dLon
    }
}

/** WGS-84 view of a stored point, converting legacy GCJ-02 points for display. */
fun NavigationPoint.toWgs84ForDisplay(): Pair<Double, Double> =
    if (coordinateSystem == "GCJ02") CoordinateTransform.gcj02ToWgs84(latitude, longitude)
    else latitude to longitude
