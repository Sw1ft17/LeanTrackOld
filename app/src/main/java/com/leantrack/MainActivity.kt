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
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leantrack.ride.RideRecorder
import com.leantrack.ride.RideStore
import com.leantrack.ui.HistoryScreen
import com.leantrack.ui.RideDetailScreen
import com.leantrack.ui.formatClock
import com.leantrack.ui.theme.LeanPrimaryButton
import com.leantrack.ui.theme.LeanSecondaryButton
import com.leantrack.ui.theme.LeanTrackColorScheme
import com.leantrack.ui.theme.LeanTrackColors
import com.leantrack.ui.theme.animatedLeanColor
import kotlinx.coroutines.delay
import kotlin.math.*

private sealed interface Screen {
    data object Dashboard : Screen
    data object History : Screen
    data class Detail(val id: Long) : Screen
}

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
    private var screen by mutableStateOf<Screen>(Screen.Dashboard)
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
        // A ride that was cut off by a crash or a killed app becomes a saved ride.
        RideStore.recoverParts(applicationContext, RideRecorder.activeId)
        if (savedInstanceState == null) askLocation.launch(permissionsToAsk())
        setContent {
            MaterialTheme(colorScheme = LeanTrackColorScheme) {
                Surface(color = LeanTrackColors.ScreenBackground, contentColor = LeanTrackColors.CrispWhite) {
                    when (val s = screen) {
                        Screen.Dashboard -> Dashboard()
                        Screen.History -> HistoryScreen(
                            onBack = { screen = Screen.Dashboard },
                            onOpen = { screen = Screen.Detail(it) }
                        )
                        is Screen.Detail -> RideDetailScreen(
                            id = s.id,
                            onBack = { screen = Screen.History },
                            onDeleted = { screen = Screen.History }
                        )
                    }
                }
            }
        }
    }

    private fun permissionsToAsk(): Array<String> {
        val list = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) list.add(Manifest.permission.POST_NOTIFICATIONS)
        return list.toTypedArray()
    }

    private fun startGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            LocationManager.GPS_PROVIDER in locations.allProviders
        ) locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, this)
    }

    private fun toggleRide() {
        if (RideRecorder.recording) {
            val saved = RideRecorder.stop(applicationContext)
            if (saved != null) {
                screen = Screen.Detail(saved.id)
            } else {
                Toast.makeText(this, "Ride too short to save", Toast.LENGTH_SHORT).show()
            }
        } else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            askLocation.launch(permissionsToAsk())
        } else {
            RideRecorder.start(applicationContext)
        }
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
        // While recording, keep listening in the background so a ride survives the screen turning off.
        if (!RideRecorder.recording) {
            sensors.unregisterListener(this)
            locations.removeUpdates(this)
        }
        super.onPause()
    }

    override fun onDestroy() {
        sensors.unregisterListener(this)
        locations.removeUpdates(this)
        // Leaving for good (swiped away or reclaimed by the system) ends the ride and saves it.
        if (!isChangingConfigurations && RideRecorder.recording) RideRecorder.stop(applicationContext)
        super.onDestroy()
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
            RideRecorder.onLean(degrees)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onLocationChanged(location: Location) {
        if (!location.hasSpeed()) return
        engine.speed = location.speed
        engine.speedAt = SystemClock.elapsedRealtime()
        kmh = if (location.speed < 0.8f) 0 else (location.speed * 3.6f).roundToInt()
        RideRecorder.onFix(location)
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    @Composable
    private fun Dashboard() {
        val recording = RideRecorder.recording
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(recording) {
            while (recording) {
                now = SystemClock.elapsedRealtime()
                delay(500)
            }
        }
        // Indicator color follows the size of the lean. Stays cyan until calibrated.
        val leanColor by animatedLeanColor(if (calibrated && !calibrating) lean else 0f)

        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(LeanTrackColors.ScreenBackground)
                    .safeDrawingPadding()
                    .padding(20.dp),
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
                        "${abs(lean).roundToInt()}°",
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
                    color = leanColor, fontSize = 22.sp, fontWeight = FontWeight.Bold
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatReadout("MAX L", maxL.roundToInt())
                    StatReadout("MAX R", maxR.roundToInt())
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LeanPrimaryButton(
                        onClick = { maxL = 0f; maxR = 0f; engine.calibrate(); calibrating = true },
                        modifier = Modifier.weight(1f).height(60.dp)
                    ) { Text("Calibrate") }
                    LeanSecondaryButton(
                        onClick = { maxL = 0f; maxR = 0f },
                        modifier = Modifier.weight(1f).height(60.dp)
                    ) { Text("Reset max") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (recording) {
                        LeanPrimaryButton(
                            onClick = { toggleRide() },
                            modifier = Modifier.weight(1f).height(60.dp)
                        ) { Text("Stop ride") }
                    } else {
                        LeanSecondaryButton(
                            onClick = { toggleRide() },
                            modifier = Modifier.weight(1f).height(60.dp)
                        ) { Text("Start ride") }
                    }
                    LeanSecondaryButton(
                        onClick = { screen = Screen.History },
                        modifier = Modifier.weight(1f).height(60.dp)
                    ) { Text("History") }
                }
            }
            if (recording) {
                Text(
                    "●  REC  ${formatClock(RideRecorder.elapsedMs(now))}",
                    color = LeanTrackColors.ApexOrangeRed,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(20.dp)
                )
            }
        }
    }
}

/** "MAX L  12°": label in Muted Steel, number in Crisp White. */
@Composable
private fun StatReadout(label: String, degrees: Int) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = LeanTrackColors.StatLabel)) { append("$label  ") }
            withStyle(SpanStyle(color = LeanTrackColors.StatValue)) { append("$degrees°") }
        },
        fontSize = 22.sp
    )
}
