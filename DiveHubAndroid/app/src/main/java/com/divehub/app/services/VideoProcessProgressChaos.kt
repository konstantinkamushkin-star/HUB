package com.divehub.app.services

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Fake-but-moving progress while UVM has no byte stream (server silence after upload). */
object VideoProcessProgressChaos {
    fun fraction01(elapsedSec: Double, sourceDurationSec: Double): Float {
        var tau = max(28.0, sourceDurationSec * 2.4)
        if (elapsedSec > tau * 0.85) {
            tau = max(tau, elapsedSec * 0.92)
        }
        val asym = 1.0 - exp(-elapsedSec / max(1.0, tau))
        val wobble =
            0.018 * sin(elapsedSec * 1.37) +
                0.011 * sin(elapsedSec * 0.43 + 1.7) +
                0.006 * sin(elapsedSec * 2.9 + 0.4)
        val damp = max(0.15, 1.0 - asym)
        val p = 0.14 + min(0.76, asym * 0.76 + wobble * damp)
        return min(0.90, max(0.14, p)).toFloat()
    }

    fun etaSec(elapsedSec: Double, sourceDurationSec: Double): Int {
        var processEst = max(35.0, sourceDurationSec * 2.6)
        if (elapsedSec > processEst * 0.7) {
            processEst = max(processEst, elapsedSec / 0.72)
        }
        val remainFrac = max(0.08, 1.0 - elapsedSec / processEst)
        return max(12, (processEst * remainFrac).toInt())
    }

    /**
     * Runs [block] while emitting chaos progress roughly every 280ms.
     * Progress stops at ~0.90 until [block] returns, then caller should send 1f.
     */
    suspend fun <T> whileRunning(
        sourceDurationSec: Double,
        onProgress: (Float, Int) -> Unit,
        block: suspend () -> T,
    ): T = coroutineScope {
        val started = System.nanoTime()
        var highWater = 0.14f
        val ticker = launch {
            while (isActive) {
                val elapsed = (System.nanoTime() - started) / 1_000_000_000.0
                var p = fraction01(elapsed, sourceDurationSec)
                p = max(highWater - 0.018f, p)
                highWater = max(highWater, p)
                highWater = min(0.90f, highWater + 0.0015f)
                p = max(p, highWater)
                onProgress(p, etaSec(elapsed, sourceDurationSec))
                delay(280)
            }
        }
        try {
            block()
        } finally {
            ticker.cancel()
        }
    }
}
