package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ControlPolicyTest {
    @Test fun speedLimitAppliesAtCommonEntryPoint() {
        assertEquals(DriveCommand(-60, 100), shapeDriveCommand(-100, 100, 60, 8, 100, false))
    }

    @Test fun deadZoneNeutralizesSmallInputs() {
        assertEquals(DriveCommand(0, 0), shapeDriveCommand(6, -7, 60, 8, 100, false))
        assertEquals(DriveCommand(0, 0), shapeDriveCommand(6, -7, 60, 8, 100, false, rescaleDeadZone = true))
    }

    @Test fun precisionModeKeepsFullTravelAndSoftensMiddle() {
        assertEquals(-15, shapeDriveCommand(-30, 0, 60, 0, 100, true).speed)
        assertEquals(-60, shapeDriveCommand(-60, 0, 60, 0, 100, true).speed)
    }

    @Test fun programmedCommandsKeepThePlainDeadZoneCut() {
        // Waypoint guidance relies on a 10% correction staying 10%.
        assertEquals(DriveCommand(0, 10), shapeDriveCommand(0, 10, 60, 8, 100, false))
    }

    @Test fun manualDeadZoneIsRescaledWithoutAJump() {
        // Just past the dead zone the output starts near zero, not at 9.
        assertEquals(1, shapeDriveCommand(0, 9, 80, 8, 100, false, rescaleDeadZone = true).steering)
        assertEquals(1, shapeDriveCommand(9, 0, 80, 8, 100, false, rescaleDeadZone = true).speed)
        // Full travel is still full travel.
        assertEquals(DriveCommand(-80, 100), shapeDriveCommand(-80, 100, 80, 8, 100, false, rescaleDeadZone = true))
        // Monotonic, at most a couple of percent per percent of stick.
        var previous = 0
        for (input in 0..100) {
            val out = shapeDriveCommand(0, input, 80, 8, 100, false, rescaleDeadZone = true).steering
            assertTrue("steering $input -> $out", out >= previous && out - previous <= 2)
            previous = out
        }
    }

    @Test fun joystickCurveIsFineNearCentreAndFullAtTheEdge() {
        assertEquals(0, joystickSteeringCurve(0f))
        assertEquals(100, joystickSteeringCurve(1f))
        assertEquals(-100, joystickSteeringCurve(-1.4f))
        assertEquals(13, joystickSteeringCurve(.25f))
        assertEquals(-31, joystickSteeringCurve(-.5f))
        var previous = -101
        for (step in -100..100) {
            val out = joystickSteeringCurve(step / 100f)
            assertTrue(out >= previous)
            assertTrue(abs(out) <= abs(step))
            previous = out
        }
    }
}
