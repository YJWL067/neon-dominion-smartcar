package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinateTransformTest {
    @Test fun roundTripIsWithinOneMetre() {
        val wgsLat = 22.6066835
        val wgsLon = 113.8289120
        val (gcjLat, gcjLon) = CoordinateTransform.wgs84ToGcj02(wgsLat, wgsLon)
        // GCJ-02 offset in Shenzhen is several hundred metres.
        val offset = navigationDistance(wgsLat, wgsLon, gcjLat, gcjLon)
        assertTrue("offset=$offset", offset in 200.0..900.0)
        val (backLat, backLon) = CoordinateTransform.gcj02ToWgs84(gcjLat, gcjLon)
        assertTrue(navigationDistance(wgsLat, wgsLon, backLat, backLon) < 1.0)
    }

    @Test fun outsideChinaIsUnchanged() {
        assertEquals(51.5 to -0.12, CoordinateTransform.gcj02ToWgs84(51.5, -0.12))
    }

    @Test fun legacyPointsAreConvertedOnlyWhenTaggedGcj() {
        val wgs = NavigationPoint(22.6, 113.8, 0f, 0L, "WGS84")
        assertEquals(22.6 to 113.8, wgs.toWgs84ForDisplay())
        val gcj = NavigationPoint(22.6, 113.8, 0f, 0L, "GCJ02")
        assertTrue(gcj.toWgs84ForDisplay() != (22.6 to 113.8))
    }

    private fun navigationDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        planWaypointGuidance(lat1, lon1, 0f, lat2, lon2, 50).distanceM.toDouble()
}
