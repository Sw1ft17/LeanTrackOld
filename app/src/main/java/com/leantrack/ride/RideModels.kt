package com.leantrack.ride

/** One recorded sample, about once per second. */
data class RidePoint(
    /** Milliseconds since the ride started. */
    val tMs: Long,
    val lat: Double,
    val lon: Double,
    val kmh: Float,
    /** Signed degrees, right is positive. The biggest lean seen during this sample's one-second window. */
    val lean: Float
)

/** Everything the trip list needs, without loading the route. */
data class RideSummary(
    /** Ride start time in epoch milliseconds. Also used as the file name. */
    val id: Long,
    val durationMs: Long,
    val distanceM: Float,
    val topKmh: Float,
    /** Moving average: time spent under 5 km/h is ignored. */
    val avgKmh: Float,
    /** Both lean peaks are stored as positive numbers. */
    val maxLeftDeg: Float,
    val maxRightDeg: Float
)

class Ride(val summary: RideSummary, val points: List<RidePoint>)

/** Builds the summary from the recorded points. Distance comes from integrating speed, so GPS jitter at a standstill adds nothing. */
fun summarize(id: Long, points: List<RidePoint>): RideSummary {
    var distance = 0f
    var movingMs = 0L
    var top = 0f
    var hi = 0f
    var lo = 0f
    for (i in points.indices) {
        val p = points[i]
        if (p.kmh > top) top = p.kmh
        if (p.lean > hi) hi = p.lean
        if (p.lean < lo) lo = p.lean
        if (i > 0) {
            val q = points[i - 1]
            val dtMs = p.tMs - q.tMs
            val avgKmh = (p.kmh + q.kmh) / 2f
            distance += avgKmh / 3.6f * (dtMs / 1000f)
            if (avgKmh >= 5f) movingMs += dtMs
        }
    }
    val avg = if (movingMs > 0L) distance / (movingMs / 1000f) * 3.6f else 0f
    val duration = if (points.isEmpty()) 0L else points.last().tMs
    return RideSummary(id, duration, distance, top, avg, -lo, hi)
}

/** All-time bests across every saved ride. */
data class PersonalBests(
    val topKmh: Float,
    val maxLeft: Float,
    val maxRight: Float
) {
    fun holdsTop(r: RideSummary): Boolean = r.topKmh > 0f && r.topKmh >= topKmh
    fun holdsLeft(r: RideSummary): Boolean = r.maxLeftDeg > 0f && r.maxLeftDeg >= maxLeft
    fun holdsRight(r: RideSummary): Boolean = r.maxRightDeg > 0f && r.maxRightDeg >= maxRight

    companion object {
        fun of(rides: List<RideSummary>): PersonalBests = PersonalBests(
            topKmh = rides.maxOfOrNull { it.topKmh } ?: 0f,
            maxLeft = rides.maxOfOrNull { it.maxLeftDeg } ?: 0f,
            maxRight = rides.maxOfOrNull { it.maxRightDeg } ?: 0f
        )
    }
}
