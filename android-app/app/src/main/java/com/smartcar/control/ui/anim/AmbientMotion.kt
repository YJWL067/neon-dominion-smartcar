package com.smartcar.control.ui.anim

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/** True when the system "remove animations" (animator duration scale 0) setting is on. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Looping 0..1 phase for purely decorative motion (link waves, data pulses).
 *
 * An infinite transition advances on every display frame, i.e. 120 times a
 * second on this phone, for effects that read just as well at 30 fps. This
 * clock ticks at [framesPerSecond], waits for a real frame before each tick
 * (so it stops while the app is in the background), and stays frozen at 0
 * when the system asks for reduced motion.
 *
 * Read the value only in draw/graphicsLayer lambdas so a tick redraws without
 * recomposing.
 */
@Composable
fun rememberAmbientPhase(periodMillis: Int, framesPerSecond: Int = 30): State<Float> {
    val reducedMotion = rememberReducedMotion()
    return produceState(0f, periodMillis, framesPerSecond, reducedMotion) {
        if (reducedMotion) return@produceState
        val tick = (1_000L / framesPerSecond).coerceAtLeast(8L)
        while (true) {
            withFrameMillis { }
            val now = SystemClock.uptimeMillis()
            value = (now % periodMillis) / periodMillis.toFloat()
            delay(tick - now % tick)
        }
    }
}
