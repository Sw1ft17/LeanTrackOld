package com.leantrack

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

/*
 * LeanTrack design tokens: high-contrast motorsport telemetry theme.
 * Built for quick glances on a handlebar mount and for OLED screens.
 */
object LeanTrackColors {

    /** false = Carbon Black (#0A0C10). true = pure OLED black (#000000). */
    const val USE_PURE_OLED_BLACK = false

    // ---- Palette ----
    val CarbonBlack = Color(0xFF0A0C10)
    val PureBlack = Color(0xFF000000)
    val AsphaltSlate = Color(0xFF1B212A)
    val CrispWhite = Color(0xFFF4F6F9)
    val MutedSteel = Color(0xFF8C96A6)
    val ApexOrangeRed = Color(0xFFFF4F1F)
    val TelemetryCyan = Color(0xFF00D1FF)
    val SignalAmber = Color(0xFFFFB020)

    // ---- Roles (use these in UI code, not the raw palette names) ----
    val ScreenBackground: Color = if (USE_PURE_OLED_BLACK) PureBlack else CarbonBlack
    val SpeedReadout = CrispWhite
    val UnitLabel = MutedSteel
    val GaugeTrack = AsphaltSlate
    val GaugeTicks = CrispWhite
    val LeanReadout = CrispWhite
    val StatLabel = MutedSteel
    val StatValue = CrispWhite
}

/** Lean-angle color thresholds. Tweak the numbers here and everything follows. */
object LeanThresholds {

    /** Absolute lean (degrees) where cyan hands over to amber. Below this stays cyan. */
    const val CAUTION_START_DEG = 30f

    /** Absolute lean (degrees) where amber hands over to orange-red. At or above this is peak. */
    const val PEAK_START_DEG = 45f

    /** How long the color takes to blend when a threshold is crossed. */
    const val COLOR_BLEND_MS = 200
}

/**
 * Instant color for a lean angle. Left or right does not matter, only the size of the lean.
 * Pass the same value you display so the color and the number always agree.
 */
fun leanColorFor(leanDeg: Float): Color {
    val angle = abs(leanDeg)
    return when {
        angle >= LeanThresholds.PEAK_START_DEG -> LeanTrackColors.ApexOrangeRed
        angle >= LeanThresholds.CAUTION_START_DEG -> LeanTrackColors.SignalAmber
        else -> LeanTrackColors.TelemetryCyan
    }
}

/** Same as [leanColorFor] but blends smoothly when a threshold is crossed. */
@Composable
fun animatedLeanColor(leanDeg: Float): State<Color> =
    animateColorAsState(
        targetValue = leanColorFor(leanDeg),
        animationSpec = tween(durationMillis = LeanThresholds.COLOR_BLEND_MS)
    )

object LeanTrackButtons {

    private const val PRESSED_DARKEN = 0.18f
    private const val DISABLED_FILL_ALPHA = 0.30f
    private const val DISABLED_TEXT_ALPHA = 0.45f
    private const val DISABLED_OUTLINE_ALPHA = 0.35f

    /** Primary ("Calibrate"): solid Apex Orange-Red fill, Carbon Black text. */
    @Composable
    fun primary(pressed: Boolean = false): ButtonColors {
        val fill = if (pressed) {
            lerp(LeanTrackColors.ApexOrangeRed, Color.Black, PRESSED_DARKEN)
        } else {
            LeanTrackColors.ApexOrangeRed
        }
        return ButtonDefaults.buttonColors(
            containerColor = fill,
            contentColor = LeanTrackColors.CarbonBlack,
            disabledContainerColor = LeanTrackColors.ApexOrangeRed.copy(alpha = DISABLED_FILL_ALPHA),
            disabledContentColor = LeanTrackColors.CrispWhite.copy(alpha = DISABLED_TEXT_ALPHA)
        )
    }

    /** Secondary ("Reset max"): transparent fill, Crisp White text. Use with [secondaryBorder]. */
    @Composable
    fun secondary(pressed: Boolean = false): ButtonColors {
        val fill = if (pressed) LeanTrackColors.AsphaltSlate else Color.Transparent
        return ButtonDefaults.outlinedButtonColors(
            containerColor = fill,
            contentColor = LeanTrackColors.CrispWhite,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = LeanTrackColors.MutedSteel.copy(alpha = DISABLED_TEXT_ALPHA)
        )
    }

    /** 1dp Muted Steel outline for the secondary button. */
    fun secondaryBorder(enabled: Boolean = true): BorderStroke {
        val line = if (enabled) {
            LeanTrackColors.MutedSteel
        } else {
            LeanTrackColors.MutedSteel.copy(alpha = DISABLED_OUTLINE_ALPHA)
        }
        return BorderStroke(width = 1.dp, color = line)
    }
}

val LeanTrackColorScheme: ColorScheme = darkColorScheme(
    primary = LeanTrackColors.ApexOrangeRed,
    onPrimary = LeanTrackColors.CarbonBlack,
    secondary = LeanTrackColors.TelemetryCyan,
    onSecondary = LeanTrackColors.CarbonBlack,
    tertiary = LeanTrackColors.SignalAmber,
    onTertiary = LeanTrackColors.CarbonBlack,
    background = LeanTrackColors.ScreenBackground,
    onBackground = LeanTrackColors.CrispWhite,
    surface = LeanTrackColors.ScreenBackground,
    onSurface = LeanTrackColors.CrispWhite,
    surfaceVariant = LeanTrackColors.AsphaltSlate,
    onSurfaceVariant = LeanTrackColors.MutedSteel,
    outline = LeanTrackColors.MutedSteel,
    outlineVariant = LeanTrackColors.AsphaltSlate
)

class MainActivity : ComponentActivity(), SensorEventListener, LocationListener {
    private lateinit var engine: LeanEngine
    private lateinit var sensors: SensorManager
    private lateinit var locations: LocationManager
    private var lean by mutableFloatStateOf(0f)
    private var maxL by mutableFloatStateOf(0f)
    private var maxR by mutableFloatStateOf(0f)
    private var kmh by mutableStateOf<Int?>(null)
    private var calibrating by mutableStateOf(false)
    private var calibrated by mutableStateOf(false)
    private val askLocation =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { startGps() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        engine = LeanEngine(getSharedPreferences("lean", MODE_PRIVATE))
        calibrated = engine.calibrated
        sensors = getSystemService(SensorManager::class.java)
        locations = getSystemService(LocationManager::class.java)
        if (savedInstanceState == null) askLocation.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
        setContent { MaterialTheme(colorScheme = LeanTrackColorScheme) { Dashboard() } }
    }

    private fun startGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            LocationManager.GPS_PROVIDER in locations.allProviders
        ) locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this)
    }

    override fun onResume() {
        super.onResume()
        for (type in intArrayOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE)) {
            sensors.getDefaultSensor(type)?.let {
                sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        startGps()
    }

    override fun onPause() {
        sensors.unregisterListener(this)
        locations.removeUpdates(this)
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            engine.onAccel(event.values)
            return
        }
        val degrees = engine.onGyro(event.values, event.timestamp)
        calibrating = engine.calibrating
        calibrated = engine.calibrated
        if (SystemClock.elapsedRealtime() - engine.speedAt > 3000) kmh = null
        if (degrees != null) {
            lean = degrees
            maxR = max(maxR, degrees)
            maxL = max(maxL, -degrees)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onLocationChanged(location: Location) {
        if (!location.hasSpeed()) return
        engine.speed = location.speed
        engine.speedAt = SystemClock.elapsedRealtime()
        kmh = if (location.speed < 0.8f) 0 else (location.speed * 3.6f).roundToInt()
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    @Composable
    private fun Dashboard() {
        val displayLean = abs(lean).roundToInt()
        val leanColor by animatedLeanColor(displayLean.toFloat())
        val statusColor = if (calibrating || !calibrated) LeanTrackColors.SignalAmber else leanColor
        val calibrateInteraction = remember { MutableInteractionSource() }
        val calibratePressed by calibrateInteraction.collectIsPressedAsState()
        val resetInteraction = remember { MutableInteractionSource() }
        val resetPressed by resetInteraction.collectIsPressedAsState()

        Column(
            Modifier.fillMaxSize().background(LeanTrackColors.ScreenBackground).safeDrawingPadding().padding(20.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    kmh?.toString() ?: "--",
                    color = LeanTrackColors.SpeedReadout,
                    fontSize = 104.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (kmh == null) "km/h (waiting for GPS)" else "km/h",
                    color = LeanTrackColors.UnitLabel
                )
            }
            Box(Modifier.fillMaxWidth().aspectRatio(1.8f), contentAlignment = Alignment.BottomCenter) {
                Canvas(Modifier.matchParentSize()) {
                    val w = 18.dp.toPx()
                    val radius = min(size.width / 2, size.height) - w
                    val c = Offset(size.width / 2, size.height - w)
                    val topLeft = c - Offset(radius, radius)
                    val box = Size(radius * 2, radius * 2)
                    val style = Stroke(w, cap = StrokeCap.Round)
                    drawArc(LeanTrackColors.GaugeTrack, 180f, 180f, false, topLeft, box, style = style)
                    drawArc(leanColor, 270f, lean.coerceIn(-60f, 60f) * 1.5f, false, topLeft, box, style = style)
                    for (mark in floatArrayOf(-maxL, maxR)) {
                        val a = (270f + mark.coerceIn(-60f, 60f) * 1.5f) * PI.toFloat() / 180f
                        val dir = Offset(cos(a), sin(a))
                        drawLine(LeanTrackColors.GaugeTicks, c + dir * (radius - w), c + dir * (radius + w), 4.dp.toPx())
                    }
                }
                Text(
                    "$displayLean°",
                    color = LeanTrackColors.LeanReadout,
                    fontSize = 88.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Text(
                when {
                    calibrating -> "HOLD STILL…"
                    !calibrated -> "TAP CALIBRATE"
                    abs(lean) < 2f -> "UPRIGHT"
                    lean > 0f -> "RIGHT"
                    else -> "LEFT"
                },
                color = statusColor,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = LeanTrackColors.StatLabel)) { append("MAX L  ") }
                        append("${maxL.roundToInt()}°")
                    },
                    color = LeanTrackColors.StatValue,
                    fontSize = 22.sp
                )
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = LeanTrackColors.StatLabel)) { append("MAX R  ") }
                        append("${maxR.roundToInt()}°")
                    },
                    color = LeanTrackColors.StatValue,
                    fontSize = 22.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { maxL = 0f; maxR = 0f; engine.calibrate(); calibrating = true },
                    modifier = Modifier.weight(1f).height(60.dp),
                    interactionSource = calibrateInteraction,
                    colors = LeanTrackButtons.primary(calibratePressed)
                ) { Text("Calibrate") }
                OutlinedButton(
                    onClick = { maxL = 0f; maxR = 0f },
                    modifier = Modifier.weight(1f).height(60.dp),
                    interactionSource = resetInteraction,
                    colors = LeanTrackButtons.secondary(resetPressed),
                    border = LeanTrackButtons.secondaryBorder(enabled = true)
                ) { Text("Reset max") }
            }
        }
    }
}