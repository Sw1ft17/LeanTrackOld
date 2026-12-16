package com.leantrack

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

data class Reading(val values: List<Float>, val hz: Float)

class MainActivity : ComponentActivity(), SensorEventListener {
    private val wanted = listOf(
        "Accelerometer (m/s²)" to Sensor.TYPE_ACCELEROMETER,
        "Gyroscope (rad/s)" to Sensor.TYPE_GYROSCOPE,
        "Gravity (m/s²)" to Sensor.TYPE_GRAVITY,
        "Game rotation vector" to Sensor.TYPE_GAME_ROTATION_VECTOR
    )
    private lateinit var manager: SensorManager
    private val readings = mutableStateMapOf<Int, Reading>()
    private val starts = mutableMapOf<Int, Long>()
    private val counts = mutableMapOf<Int, Int>()
    private val rates = mutableMapOf<Int, Float>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        manager = getSystemService(SensorManager::class.java)
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize()) {
                    LazyColumn(
                        modifier = Modifier.safeDrawingPadding().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item { Text("LeanTrack Sensor Lab", style = MaterialTheme.typography.headlineSmall) }
                        items(wanted) { (name, type) ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(name, style = MaterialTheme.typography.titleMedium)
                                    Text(describe(type), fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun describe(type: Int): String {
        if (manager.getDefaultSensor(type) == null) return "NOT AVAILABLE on this phone"
        val r = readings[type] ?: return "Waiting for data..."
        val lines = r.values.zip(listOf("x", "y", "z", "w"))
            .joinToString("\n") { (v, axis) -> "%s %9.3f".format(axis, v) }
        return lines + "\n%.0f Hz".format(r.hz)
    }

    override fun onResume() {
        super.onResume()
        for ((_, type) in wanted) {
            manager.getDefaultSensor(type)?.let {
                manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
    }

    override fun onPause() {
        manager.unregisterListener(this)
        starts.clear()
        counts.clear()
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val type = event.sensor.type
        val start = starts.getOrPut(type) { event.timestamp }
        val n = (counts[type] ?: 0) + 1
        counts[type] = n
        val elapsed = event.timestamp - start
        if (elapsed >= 1_000_000_000L) {
            rates[type] = (n - 1) * 1e9f / elapsed
            starts[type] = event.timestamp
            counts[type] = 1
        }
        readings[type] = Reading(event.values.take(4), rates[type] ?: 0f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
