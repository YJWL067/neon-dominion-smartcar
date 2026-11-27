package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Test

class TelemetryFreshnessTest {
    @Test fun classifiesLiveDelayedAndExpiredSamples() {
        assertEquals(FreshnessState.LIVE, telemetryFreshness(500, 3_000, 8_000))
        assertEquals(FreshnessState.DELAYED, telemetryFreshness(4_000, 3_000, 8_000))
        assertEquals(FreshnessState.EXPIRED, telemetryFreshness(8_000, 3_000, 8_000))
    }
}
