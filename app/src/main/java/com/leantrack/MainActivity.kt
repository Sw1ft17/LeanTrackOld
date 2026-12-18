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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

private val Amber = Color(0xFFFFB000)
private val Dim = Color(0xFF8A8F98)
private val Track = Color(0xFF1E2228)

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
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Dashboard() } }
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
        Column(
            Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(20.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(kmh?.toString() ?: "--", color = Color.White, fontSize = 104.sp, fontWeight = FontWeight.Bold)
                Text(if (kmh == null) "km/h (waiting for GPS)" else "km/h", color = Dim)
            }
            Box(Modifier.fillMaxWidth().aspectRatio(1.8f), contentAlignment = Alignment.BottomCenter) {
                Canvas(Modifier.matchParentSize()) {
                    val w = 18.dp.toPx()
                    val radius = min(size.width / 2, size.height) - w
                    val c = Offset(size.width / 2, size.height - w)
                    val topLeft = c - Offset(radius, radius)
                    val box = Size(radius * 2, radius * 2)
                    val style = Stroke(w, cap = StrokeCap.Round)
                    drawArc(Track, 180f, 180f, false, topLeft, box, style = style)
                    drawArc(Amber, 270f, lean.coerceIn(-60f, 60f) * 1.5f, false, topLeft, box, style = style)
                    for (mark in floatArrayOf(-maxL, maxR)) {
                        val a = (270f + mark.coerceIn(-60f, 60f) * 1.5f) * PI.toFloat() / 180f
                        val dir = Offset(cos(a), sin(a))
                        drawLine(Color.White, c + dir * (radius - w), c + dir * (radius + w), 4.dp.toPx())
                    }
                }
                Text("${abs(lean).roundToInt()}°", color = Color.White, fontSize = 88.sp, fontWeight = FontWeight.Black)
            }
            Text(
                when {
                    calibrating -> "HOLD STILL…"
                    !calibrated -> "TAP CALIBRATE"
                    abs(lean) < 2f -> "UPRIGHT"
                    lean > 0f -> "RIGHT"
                    else -> "LEFT"
                },
                color = Amber, fontSize = 22.sp, fontWeight = FontWeight.Bold
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("MAX L  ${maxL.roundToInt()}°", color = Color.White, fontSize = 22.sp)
                Text("MAX R  ${maxR.roundToInt()}°", color = Color.White, fontSize = 22.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { maxL = 0f; maxR = 0f; engine.calibrate(); calibrating = true },
                    modifier = Modifier.weight(1f).height(60.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Color.Black)
                ) { Text("Calibrate") }
                OutlinedButton(onClick = { maxL = 0f; maxR = 0f }, modifier = Modifier.weight(1f).height(60.dp)) {
                    Text("Reset max")
                }
            }
        }
    }
}
