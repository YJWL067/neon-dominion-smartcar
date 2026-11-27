package com.smartcar.control

enum class FreshnessState { LIVE, DELAYED, EXPIRED }

fun telemetryFreshness(ageMs: Long, delayedAfterMs: Long, expiredAfterMs: Long): FreshnessState = when {
    ageMs < 0L || ageMs >= expiredAfterMs -> FreshnessState.EXPIRED
    ageMs >= delayedAfterMs -> FreshnessState.DELAYED
    else -> FreshnessState.LIVE
}
