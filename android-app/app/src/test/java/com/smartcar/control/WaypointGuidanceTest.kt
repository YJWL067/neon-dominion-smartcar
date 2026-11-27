package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaypointGuidanceTest {
    @Test fun headingErrorWrapsAcrossNorth() {
        assertEquals(20f, shortestHeadingError(10f, 350f), .001f)
        assertEquals(-20f, shortestHeadingError(350f, 10f), .001f)
    }

    @Test fun closeTargetIsMarkedArrived() {
        val result = planWaypointGuidance(23.0, 113.0, 0f, 23.0, 113.0, 60)
        assertTrue(result.arrived)
        assertEquals(0, result.speedCommand)
    }

    @Test fun northTargetGeneratesForwardCommand() {
        val result = planWaypointGuidance(23.0, 113.0, 0f, 23.001, 113.0, 60)
        assertTrue(result.speedCommand < 0)
        assertTrue(kotlin.math.abs(result.steeringCommand) <= 2)
    }

    @Test fun missionLimitsSpeedAndSteering() {
        val result = planWaypointGuidance(
            23.0, 113.0, 180f,
            23.001, 113.0,
            speedLimit = 35,
            arrivalRadiusM = 1f,
            steeringLimit = 42
        )
        assertTrue(kotlin.math.abs(result.speedCommand) <= 35)
        assertTrue(kotlin.math.abs(result.steeringCommand) <= 42)
    }

    @Test fun configurableArrivalRadiusStopsVehicle() {
        val result = planWaypointGuidance(
            23.0, 113.0, 0f,
            23.00001, 113.0,
            speedLimit = 50,
            arrivalRadiusM = 2f
        )
        assertTrue(result.arrived)
        assertEquals(0, result.steeringCommand)
    }
}
