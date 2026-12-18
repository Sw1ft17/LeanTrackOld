package com.leantrack

import android.content.SharedPreferences
import android.os.SystemClock
import kotlin.math.*

private const val G = 9.81f
private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
private fun unit(a: FloatArray): FloatArray {
    val n = sqrt(dot(a, a))
    return FloatArray(3) { a[it] / n }
}

/** Lean angle from gyro, corrected by accelerometer when stopped and GPS speed when moving. Right is positive. */
class LeanEngine(private val prefs: SharedPreferences) {
    private var up = load("up")
    private var fwd = load("fwd")
    private var bias = load("bias") ?: FloatArray(3)
    private val accel = FloatArray(3)
    private val sumA = FloatArray(3)
    private val sumW = FloatArray(3)
    private var countW = 0
    private var calStart = -1L
    private var lastNs = 0L
    private var lean = 0f
    var speed = 0f
    var speedAt = 0L
    val calibrating get() = calStart >= 0
    val calibrated get() = up != null && fwd != null

    private fun load(key: String): FloatArray? =
        prefs.getString(key, null)?.split(",")?.map { it.toFloat() }?.toFloatArray()

    fun calibrate() {
        sumA.fill(0f); sumW.fill(0f); countW = 0; calStart = 0L
    }

    fun onAccel(v: FloatArray) {
        v.copyInto(accel, 0, 0, 3)
        if (calibrating) for (i in 0..2) sumA[i] += v[i]
    }

    fun onGyro(v: FloatArray, ns: Long): Float? {
        val dt = if (lastNs == 0L) 0f else ((ns - lastNs) * 1e-9f).coerceAtMost(0.1f)
        lastNs = ns
        if (calibrating) {
            if (calStart == 0L) calStart = ns
            for (i in 0..2) sumW[i] += v[i]
            countW++
            if (ns - calStart > 2_000_000_000L && dot(sumA, sumA) > 0f) finish()
            return null
        }
        val u = up ?: return null
        val f = fwd ?: return null
        val r = floatArrayOf(f[1] * u[2] - f[2] * u[1], f[2] * u[0] - f[0] * u[2], f[0] * u[1] - f[1] * u[0])
        val w = FloatArray(3) { v[it] - bias[it] }
        lean += dot(w, f) * dt
        if (speed < 1.5f) {
            if (dot(w, w) < 0.04f && abs(sqrt(dot(accel, accel)) - G) < 1f)
                lean += (atan2(-dot(accel, r), dot(accel, u)) - lean) * (dt / 0.5f)
        } else if (SystemClock.elapsedRealtime() - speedAt < 3000) {
            val yaw = cos(lean) * dot(w, u) - sin(lean) * dot(w, r)
            lean += (atan(-speed * yaw / G) - lean) * (dt / 5f)
        }
        return lean * (180f / PI.toFloat())
    }

    private fun finish() {
        val u = unit(sumA)
        // Screen faces the rider, so the back of the phone is forward. Lying flat: the top is forward.
        val raw = if (abs(u[2]) < 0.9f) floatArrayOf(0f, 0f, -1f) else floatArrayOf(0f, 1f, 0f)
        val d = dot(raw, u)
        val f = unit(FloatArray(3) { raw[it] - d * u[it] })
        val b = FloatArray(3) { sumW[it] / countW }
        up = u; fwd = f; bias = b
        lean = 0f
        calStart = -1L
        prefs.edit().putString("up", u.joinToString(",")).putString("fwd", f.joinToString(","))
            .putString("bias", b.joinToString(",")).apply()
    }
}
