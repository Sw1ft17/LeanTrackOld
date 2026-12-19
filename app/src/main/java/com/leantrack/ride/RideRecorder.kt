package com.leantrack.ride

import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.BufferedWriter
import kotlin.math.abs

/**
 * Records a ride on top of the live sensor and GPS callbacks that MainActivity already receives.
 *
 * MainActivity calls [onLean] for every lean reading and [onFix] for every GPS fix.
 * About once per second a point is stored: position and speed from the fix, plus the biggest
 * smoothed lean seen since the previous point, so a short peak between two fixes is never missed.
 *
 * Filtering:
 *  - GPS fixes worse than [MAX_ACCURACY_M] are dropped.
 *  - A speed that jumps by more than [MAX_JUMP_KMH_PER_S] per second is treated as a GPS glitch and dropped.
 *  - Lean is smoothed over about [LEAN_SMOOTH_S] seconds, so a one-sample spike cannot become a "peak".
 */
object RideRecorder {

    // ---- Tuning ----
    private const val SAMPLE_MS = 1000L
    private const val MAX_ACCURACY_M = 25f
    private const val MAX_JUMP_KMH_PER_S = 40f
    private const val LEAN_SMOOTH_S = 0.15f
    private const val MIN_POINTS = 5

    var recording by mutableStateOf(false)
        private set

    /** Start time of the ride being recorded (also its id), or null when idle. */
    var activeId: Long? = null
        private set

    private val points = ArrayList<RidePoint>()
    private var startElapsed = 0L
    private var part: BufferedWriter? = null

    // Lean smoothing and the extremes seen inside the current one-second window.
    private var hasLean = false
    private var smooth = 0f
    private var lastLeanAt = 0L
    private var winHi = 0f
    private var winLo = 0f

    /** Elapsed ride time for the on-screen timer. */
    fun elapsedMs(now: Long): Long = if (recording) (now - startElapsed).coerceAtLeast(0L) else 0L

    fun start(ctx: Context) {
        if (recording) return
        points.clear()
        hasLean = false
        winHi = 0f
        winLo = 0f
        startElapsed = SystemClock.elapsedRealtime()
        val id = System.currentTimeMillis()
        activeId = id
        part = try {
            RideStore.partFile(ctx, id).bufferedWriter()
        } catch (e: Exception) {
            null
        }
        recording = true
        try {
            ctx.startForegroundService(Intent(ctx, RideService::class.java))
        } catch (e: Exception) {
            // Recording still works while the app is open if the service cannot start.
        }
    }

    fun onLean(deg: Float) {
        if (!recording) return
        val now = SystemClock.elapsedRealtime()
        if (!hasLean) {
            hasLean = true
            smooth = deg
            winHi = deg
            winLo = deg
            lastLeanAt = now
            return
        }
        val dt = ((now - lastLeanAt) / 1000f).coerceIn(0.001f, 0.25f)
        lastLeanAt = now
        smooth += (deg - smooth) * (dt / (LEAN_SMOOTH_S + dt))
        if (smooth > winHi) winHi = smooth
        if (smooth < winLo) winLo = smooth
    }

    fun onFix(loc: Location) {
        if (!recording) return
        if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) return
        val t = loc.elapsedRealtimeNanos / 1_000_000L - startElapsed
        if (t < 0L) return
        val last = points.lastOrNull()
        if (last != null && t - last.tMs < SAMPLE_MS) return
        val kmh = if (!loc.hasSpeed() || loc.speed < 0.8f) 0f else loc.speed * 3.6f
        if (last != null) {
            val dtS = (t - last.tMs) / 1000f
            if (dtS < 3f && abs(kmh - last.kmh) > MAX_JUMP_KMH_PER_S * dtS) return
        }
        val p = RidePoint(t, loc.latitude, loc.longitude, kmh, takeLean())
        points.add(p)
        part?.let { w ->
            try {
                w.write(RideStore.pointLine(p))
                w.newLine()
                if (points.size % 5 == 0) w.flush()
            } catch (e: Exception) {
                // A failed checkpoint must never stop the ride.
            }
        }
    }

    /** Biggest lean (signed) seen since the last point, then restart the window from the current value. */
    private fun takeLean(): Float {
        val v = if (winHi >= -winLo) winHi else winLo
        winHi = smooth
        winLo = smooth
        return v
    }

    /** Ends the ride and saves it. Returns null when the ride was too short to keep. */
    fun stop(ctx: Context): RideSummary? {
        if (!recording) return null
        recording = false
        val id = activeId ?: System.currentTimeMillis()
        activeId = null
        try {
            part?.close()
        } catch (e: Exception) {
            // Nothing to do.
        }
        part = null
        try {
            ctx.stopService(Intent(ctx, RideService::class.java))
        } catch (e: Exception) {
            // Nothing to do.
        }
        val done = points.toList()
        points.clear()
        if (done.size < MIN_POINTS) {
            RideStore.partFile(ctx, id).delete()
            return null
        }
        val summary = summarize(id, done)
        RideStore.save(ctx, summary, done)
        RideStore.partFile(ctx, id).delete()
        return summary
    }
}
