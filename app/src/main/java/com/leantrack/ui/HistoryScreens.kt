package com.leantrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leantrack.ride.PersonalBests
import com.leantrack.ride.RidePoint
import com.leantrack.ride.RideStore
import com.leantrack.ride.RideSummary
import com.leantrack.ui.theme.LeanPrimaryButton
import com.leantrack.ui.theme.LeanSecondaryButton
import com.leantrack.ui.theme.LeanTrackColors
import com.leantrack.ui.theme.leanColorFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Formatting
// ---------------------------------------------------------------------------------------------

/** mm:ss, or h:mm:ss for long rides. */
internal fun formatClock(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

private fun formatDate(ms: Long): String =
    SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(Date(ms))

private fun formatKm(meters: Float): String = String.format(Locale.US, "%.1f", meters / 1000f)

// ---------------------------------------------------------------------------------------------
// Small building blocks
// ---------------------------------------------------------------------------------------------

@Composable
private fun PbTag() {
    Text(
        "PB",
        color = LeanTrackColors.CarbonBlack,
        fontSize = 11.sp,
        fontWeight = FontWeight.Black,
        modifier = Modifier
            .background(LeanTrackColors.ApexOrangeRed, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier, pb: Boolean = false) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = LeanTrackColors.StatLabel, fontSize = 12.sp)
            if (pb) {
                Spacer(Modifier.width(6.dp))
                PbTag()
            }
        }
        Text(value, color = LeanTrackColors.StatValue, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LeanSecondaryButton(onClick = onBack, modifier = Modifier.height(44.dp)) { Text("Back") }
        Spacer(Modifier.width(16.dp))
        Text(title, color = LeanTrackColors.CrispWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------------------------------------
// Trip list
// ---------------------------------------------------------------------------------------------

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val rides = remember { RideStore.list(ctx) }
    val best = remember(rides) { PersonalBests.of(rides) }

    Column(
        Modifier
            .fillMaxSize()
            .background(LeanTrackColors.ScreenBackground)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp)
    ) {
        Header("RIDES", onBack)
        if (rides.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "No rides yet.\nHit Start ride on the dashboard.",
                    color = LeanTrackColors.UnitLabel,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                items(rides, key = { it.id }) { ride ->
                    RideRow(ride, best, rides.size >= 2) { onOpen(ride.id) }
                }
            }
        }
    }
}

@Composable
private fun RideRow(r: RideSummary, best: PersonalBests, showPb: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LeanTrackColors.AsphaltSlate)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(formatDate(r.id), color = LeanTrackColors.StatLabel, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth()) {
            Stat("TOP", "${r.topKmh.roundToInt()} km/h", Modifier.weight(1.3f), showPb && best.holdsTop(r))
            Stat("DIST", "${formatKm(r.distanceM)} km", Modifier.weight(1f))
            Stat("TIME", formatClock(r.durationMs), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("MAX L", "${r.maxLeftDeg.roundToInt()}°", Modifier.weight(1.3f), showPb && best.holdsLeft(r))
            Stat("MAX R", "${r.maxRightDeg.roundToInt()}°", Modifier.weight(1f), showPb && best.holdsRight(r))
            Stat("AVG", "${r.avgKmh.roundToInt()} km/h", Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Ride detail: route, heat coloring, peak markers
// ---------------------------------------------------------------------------------------------

private enum class HeatMode { LEAN, SPEED }

private enum class Peak { SPEED, LEFT, RIGHT }

private class Marker(val kind: Peak, val index: Int)

/** Finds the points where top speed, max left lean and max right lean happened. */
private fun peakMarkers(points: List<RidePoint>): List<Marker> {
    if (points.isEmpty()) return emptyList()
    var s = 0
    var l = -1
    var r = -1
    for (i in points.indices) {
        val p = points[i]
        if (p.kmh > points[s].kmh) s = i
        if (p.lean < 0f && (l < 0 || p.lean < points[l].lean)) l = i
        if (p.lean > 0f && (r < 0 || p.lean > points[r].lean)) r = i
    }
    return buildList {
        if (points[s].kmh >= 5f) add(Marker(Peak.SPEED, s))
        if (l >= 0 && -points[l].lean >= 10f) add(Marker(Peak.LEFT, l))
        if (r >= 0 && points[r].lean >= 10f) add(Marker(Peak.RIGHT, r))
    }
}

private fun markerInfo(m: Marker, points: List<RidePoint>): String {
    val p = points[m.index]
    val title = when (m.kind) {
        Peak.SPEED -> "TOP SPEED"
        Peak.LEFT -> "MAX LEFT"
        Peak.RIGHT -> "MAX RIGHT"
    }
    return "$title  ${p.kmh.roundToInt()} km/h  ·  ${abs(p.lean).roundToInt()}°  ·  at ${formatClock(p.tMs)}"
}

/** Cyan when slow, amber in the middle, orange-red near the ride's top speed. */
private fun speedColor(kmh: Float, top: Float): Color {
    val t = if (top > 0f) (kmh / top).coerceIn(0f, 1f) else 0f
    return if (t < 0.5f) {
        lerp(LeanTrackColors.TelemetryCyan, LeanTrackColors.SignalAmber, t * 2f)
    } else {
        lerp(LeanTrackColors.SignalAmber, LeanTrackColors.ApexOrangeRed, (t - 0.5f) * 2f)
    }
}

/** Turns lat/lon into screen positions, fitted to the canvas with the route's true proportions. */
private class RouteProjection(points: List<RidePoint>, width: Float, height: Float, pad: Float) {
    private val xs = FloatArray(points.size)
    private val ys = FloatArray(points.size)

    init {
        val n = points.size
        if (n > 0 && width > 2f * pad && height > 2f * pad) {
            var latSum = 0.0
            for (p in points) latSum += p.lat
            val lat0 = latSum / n
            val lon0 = points[0].lon
            val kx = cos(Math.toRadians(lat0)) * 111_320.0
            val ky = 110_540.0
            val mx = DoubleArray(n) { (points[it].lon - lon0) * kx }
            val my = DoubleArray(n) { -(points[it].lat - lat0) * ky }
            var minX = mx[0]
            var maxX = mx[0]
            var minY = my[0]
            var maxY = my[0]
            for (i in 1 until n) {
                if (mx[i] < minX) minX = mx[i]
                if (mx[i] > maxX) maxX = mx[i]
                if (my[i] < minY) minY = my[i]
                if (my[i] > maxY) maxY = my[i]
            }
            val spanX = max(maxX - minX, MIN_SPAN_M)
            val spanY = max(maxY - minY, MIN_SPAN_M)
            val scale = min((width - 2f * pad) / spanX, (height - 2f * pad) / spanY)
            val offX = (width - spanX * scale) / 2.0 - minX * scale
            val offY = (height - spanY * scale) / 2.0 - minY * scale
            for (i in 0 until n) {
                xs[i] = (mx[i] * scale + offX).toFloat()
                ys[i] = (my[i] * scale + offY).toFloat()
            }
        }
    }

    fun at(i: Int): Offset = Offset(xs[i], ys[i])

    private companion object {
        const val MIN_SPAN_M = 30.0
    }
}

/** Triangle marker: up for top speed, pointing left or right for the lean peaks. */
private fun DrawScope.drawPeak(kind: Peak, at: Offset, selected: Boolean) {
    val r = (if (selected) 14.dp else 10.dp).toPx()
    val shape = Path().apply {
        when (kind) {
            Peak.SPEED -> {
                moveTo(at.x, at.y - r)
                lineTo(at.x + r, at.y + r)
                lineTo(at.x - r, at.y + r)
            }
            Peak.LEFT -> {
                moveTo(at.x - r, at.y)
                lineTo(at.x + r, at.y - r)
                lineTo(at.x + r, at.y + r)
            }
            Peak.RIGHT -> {
                moveTo(at.x + r, at.y)
                lineTo(at.x - r, at.y - r)
                lineTo(at.x - r, at.y + r)
            }
        }
        close()
    }
    drawPath(shape, LeanTrackColors.ScreenBackground, style = Stroke(width = 6.dp.toPx(), join = StrokeJoin.Round))
    drawPath(shape, if (kind == Peak.SPEED) LeanTrackColors.CrispWhite else LeanTrackColors.ApexOrangeRed)
    if (selected) {
        drawPath(shape, LeanTrackColors.CrispWhite, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
    }
}

@Composable
private fun RouteView(
    points: List<RidePoint>,
    mode: HeatMode,
    markers: List<Marker>,
    selected: Marker?,
    onSelect: (Marker?) -> Unit,
    modifier: Modifier = Modifier
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val pad = with(LocalDensity.current) { 28.dp.toPx() }
    val topKmh = remember(points) { points.maxOfOrNull { it.kmh } ?: 0f }
    val proj = remember(points, boxSize, pad) {
        RouteProjection(points, boxSize.width.toFloat(), boxSize.height.toFloat(), pad)
    }
    Canvas(
        modifier
            .onSizeChanged { boxSize = it }
            .pointerInput(proj, markers) {
                detectTapGestures { tap ->
                    val reach = 32.dp.toPx()
                    var nearest: Marker? = null
                    var nearestDist = Float.MAX_VALUE
                    for (m in markers) {
                        val d = (proj.at(m.index) - tap).getDistance()
                        if (d < nearestDist) {
                            nearestDist = d
                            nearest = m
                        }
                    }
                    onSelect(if (nearestDist <= reach) nearest else null)
                }
            }
    ) {
        if (points.size < 2) return@Canvas
        val stroke = 5.dp.toPx()
        for (i in 0 until points.size - 1) {
            val color = when (mode) {
                HeatMode.LEAN -> leanColorFor(points[i + 1].lean)
                HeatMode.SPEED -> speedColor(points[i + 1].kmh, topKmh)
            }
            drawLine(color, proj.at(i), proj.at(i + 1), strokeWidth = stroke, cap = StrokeCap.Round)
        }
        for (m in markers) {
            drawPeak(m.kind, proj.at(m.index), m === selected)
        }
    }
}

@Composable
private fun HeatChip(label: String, active: Boolean, onClick: () -> Unit) {
    val chip = Modifier.height(40.dp)
    if (active) {
        LeanPrimaryButton(onClick = onClick, modifier = chip) { Text(label) }
    } else {
        LeanSecondaryButton(onClick = onClick, modifier = chip) { Text(label) }
    }
}

@Composable
fun RideDetailScreen(id: Long, onBack: () -> Unit, onDeleted: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val ride = remember(id) { RideStore.load(ctx, id) }
    val rides = remember(id) { RideStore.list(ctx) }
    val best = remember(rides) { PersonalBests.of(rides) }
    var heat by remember { mutableStateOf(HeatMode.LEAN) }
    var selected by remember(id) { mutableStateOf<Marker?>(null) }
    var confirmDelete by remember(id) { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(LeanTrackColors.ScreenBackground)
            .safeDrawingPadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Header(if (ride == null) "RIDE" else formatDate(ride.summary.id), onBack)
        if (ride == null) {
            Text("Couldn't open this ride.", color = LeanTrackColors.UnitLabel)
        } else {
            val s = ride.summary
            val showPb = rides.size >= 2
            val markers = remember(ride) { peakMarkers(ride.points) }
            Row(Modifier.fillMaxWidth()) {
                Stat("TOP SPEED", "${s.topKmh.roundToInt()} km/h", Modifier.weight(1.3f), showPb && best.holdsTop(s))
                Stat("DISTANCE", "${formatKm(s.distanceM)} km", Modifier.weight(1f))
                Stat("TIME", formatClock(s.durationMs), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth()) {
                Stat("MAX LEFT", "${s.maxLeftDeg.roundToInt()}°", Modifier.weight(1.3f), showPb && best.holdsLeft(s))
                Stat("MAX RIGHT", "${s.maxRightDeg.roundToInt()}°", Modifier.weight(1f), showPb && best.holdsRight(s))
                Stat("AVG", "${s.avgKmh.roundToInt()} km/h", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeatChip("LEAN", heat == HeatMode.LEAN) { heat = HeatMode.LEAN }
                HeatChip("SPEED", heat == HeatMode.SPEED) { heat = HeatMode.SPEED }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(LeanTrackColors.GaugeTrack)
            ) {
                RouteView(
                    points = ride.points,
                    mode = heat,
                    markers = markers,
                    selected = selected,
                    onSelect = { selected = it },
                    modifier = Modifier.fillMaxSize()
                )
            }
            val sel = selected
            Text(
                if (sel == null) "Tap a marker for details" else markerInfo(sel, ride.points),
                color = if (sel == null) LeanTrackColors.UnitLabel else LeanTrackColors.CrispWhite,
                fontSize = 15.sp
            )
            LeanSecondaryButton(
                onClick = {
                    if (confirmDelete) {
                        RideStore.delete(ctx, id)
                        onDeleted()
                    } else {
                        confirmDelete = true
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) { Text(if (confirmDelete) "Tap again to delete" else "Delete ride") }
            Spacer(Modifier.height(8.dp))
        }
    }
}
