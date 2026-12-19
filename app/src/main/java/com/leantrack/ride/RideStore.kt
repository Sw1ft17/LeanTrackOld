package com.leantrack.ride

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * Rides live in app storage, one small text file each (no database, no libraries).
 *
 *   LT1
 *   <id>,<durationMs>,<distanceM>,<topKmh>,<avgKmh>,<maxLeftDeg>,<maxRightDeg>
 *   <tMs>,<lat>,<lon>,<kmh>,<lean>
 *   ...
 *
 * The second line is the summary, so the trip list only reads two lines per file.
 * While a ride is being recorded its points are also appended to <id>.part, so a crash
 * or a killed app does not lose the ride. Leftover .part files are turned into rides on the next launch.
 */
object RideStore {
    private const val MAGIC = "LT1"
    private const val MIN_POINTS = 5

    private fun dir(ctx: Context): File = File(ctx.filesDir, "rides").also { it.mkdirs() }
    private fun rideFile(ctx: Context, id: Long): File = File(dir(ctx), "$id.ride")

    fun partFile(ctx: Context, id: Long): File = File(dir(ctx), "$id.part")

    private fun num(v: Double): String = String.format(Locale.US, "%.6f", v)
    private fun num(v: Float): String = String.format(Locale.US, "%.1f", v)

    fun pointLine(p: RidePoint): String =
        "${p.tMs},${num(p.lat)},${num(p.lon)},${num(p.kmh)},${num(p.lean)}"

    private fun summaryLine(s: RideSummary): String =
        "${s.id},${s.durationMs},${num(s.distanceM)},${num(s.topKmh)},${num(s.avgKmh)}," +
            "${num(s.maxLeftDeg)},${num(s.maxRightDeg)}"

    private fun parseSummary(line: String?): RideSummary? {
        val s = line?.split(',') ?: return null
        if (s.size < 7) return null
        return RideSummary(
            id = s[0].toLong(),
            durationMs = s[1].toLong(),
            distanceM = s[2].toFloat(),
            topKmh = s[3].toFloat(),
            avgKmh = s[4].toFloat(),
            maxLeftDeg = s[5].toFloat(),
            maxRightDeg = s[6].toFloat()
        )
    }

    fun parsePoint(line: String): RidePoint? {
        val s = line.split(',')
        if (s.size < 5) return null
        return try {
            RidePoint(s[0].toLong(), s[1].toDouble(), s[2].toDouble(), s[3].toFloat(), s[4].toFloat())
        } catch (e: NumberFormatException) {
            null
        }
    }

    fun save(ctx: Context, summary: RideSummary, points: List<RidePoint>) {
        val tmp = File(dir(ctx), "${summary.id}.tmp")
        tmp.bufferedWriter().use { w ->
            w.write(MAGIC)
            w.newLine()
            w.write(summaryLine(summary))
            w.newLine()
            for (p in points) {
                w.write(pointLine(p))
                w.newLine()
            }
        }
        tmp.renameTo(rideFile(ctx, summary.id))
    }

    /** Newest first. */
    fun list(ctx: Context): List<RideSummary> {
        val files = dir(ctx).listFiles { f -> f.extension == "ride" } ?: return emptyList()
        return files.mapNotNull { readSummary(it) }.sortedByDescending { it.id }
    }

    private fun readSummary(f: File): RideSummary? =
        try {
            f.bufferedReader().use { r ->
                if (r.readLine() == MAGIC) parseSummary(r.readLine()) else null
            }
        } catch (e: Exception) {
            null
        }

    fun load(ctx: Context, id: Long): Ride? =
        try {
            val lines = rideFile(ctx, id).readLines()
            val summary = if (lines.size >= 2 && lines[0] == MAGIC) parseSummary(lines[1]) else null
            if (summary == null) null else Ride(summary, lines.drop(2).mapNotNull { parsePoint(it) })
        } catch (e: Exception) {
            null
        }

    fun delete(ctx: Context, id: Long) {
        rideFile(ctx, id).delete()
    }

    /** Turns leftover in-progress files (app was killed mid-ride) into saved rides. */
    fun recoverParts(ctx: Context, activeId: Long?) {
        val parts = dir(ctx).listFiles { f -> f.extension == "part" } ?: return
        for (f in parts) {
            val id = f.nameWithoutExtension.toLongOrNull()
            if (id == null || id == activeId) continue
            try {
                val pts = f.readLines().mapNotNull { parsePoint(it) }
                if (pts.size >= MIN_POINTS) save(ctx, summarize(id, pts), pts)
            } catch (e: Exception) {
                // Unreadable leftovers are dropped.
            }
            f.delete()
        }
    }
}
