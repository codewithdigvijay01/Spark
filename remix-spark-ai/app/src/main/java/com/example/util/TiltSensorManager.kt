package com.example.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Low-pass filtered tilt sensor manager operating at max 30Hz.
 * Calculates device roll and pitch to subtly shift specular glass highlights and the Orb light.
 * Automatically halts when screen is off, battery saver is active, or Reduce Motion is toggled.
 */
object TiltSensorManager {

    private val _tiltFlow = MutableStateFlow(Offset.Zero)
    val tiltFlow: StateFlow<Offset> = _tiltFlow.asStateFlow()

    private var sensorManager: SensorManager? = null
    private var rotationSensor: Sensor? = null
    private var activeListeners = 0
    private var lastUpdateTimestamp = 0L

    // Low-pass filter state
    private var filteredX = 0f
    private var filteredY = 0f
    private const val LOW_PASS_ALPHA = 0.15f
    private const val MAX_TILT_DP = 6.0f // max ±6dp shift

    private val sensorEventListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null) return
            val currentTime = System.currentTimeMillis()
            // Throttle to max 30Hz (~33ms)
            if (currentTime - lastUpdateTimestamp < 33L) return
            lastUpdateTimestamp = currentTime

            val (rawX, rawY) = when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR -> {
                    val rotationMatrix = FloatArray(9)
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    val orientation = FloatArray(3)
                    SensorManager.getOrientation(rotationMatrix, orientation)
                    // orientation[2] is roll (-pi to pi), orientation[1] is pitch (-pi/2 to pi/2)
                    val roll = orientation[2]
                    val pitch = orientation[1]
                    Pair(roll * 4.5f, pitch * 4.5f)
                }
                Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                    // X axis: roll, Y axis: pitch
                    Pair(-event.values[0] * 0.7f, event.values[1] * 0.7f)
                }
                else -> Pair(0f, 0f)
            }

            // Apply low-pass filter
            filteredX = filteredX * (1f - LOW_PASS_ALPHA) + rawX * LOW_PASS_ALPHA
            filteredY = filteredY * (1f - LOW_PASS_ALPHA) + rawY * LOW_PASS_ALPHA

            val clampedX = filteredX.coerceIn(-MAX_TILT_DP, MAX_TILT_DP)
            val clampedY = filteredY.coerceIn(-MAX_TILT_DP, MAX_TILT_DP)

            _tiltFlow.value = Offset(clampedX, clampedY)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    fun startListening(context: Context) {
        if (LiquidGlassSettings.isReduceMotionEnabled(context) || LiquidGlassSettings.isSystemBatterySaver(context)) {
            _tiltFlow.value = Offset.Zero
            return
        }

        if (activeListeners == 0) {
            val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            sensorManager = sm
            rotationSensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
                ?: sm?.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

            rotationSensor?.let { sensor ->
                // SENSOR_DELAY_GAME (~20-30ms) or SENSOR_DELAY_UI (~60ms); throttled in listener to 30Hz
                sm?.registerListener(sensorEventListener, sensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        activeListeners++
    }

    fun stopListening() {
        activeListeners = (activeListeners - 1).coerceAtLeast(0)
        if (activeListeners == 0) {
            sensorManager?.unregisterListener(sensorEventListener)
            sensorManager = null
            rotationSensor = null
            _tiltFlow.value = Offset.Zero
        }
    }
}

/**
 * Remembers current device tilt offset in dp, automatically binding to screen lifecycle.
 */
@Composable
fun rememberTiltOffset(): State<Offset> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isReduceMotion = rememberIsReduceMotion()
    val isLiteGlass = rememberIsLiteGlass()

    DisposableEffect(lifecycleOwner, isReduceMotion, isLiteGlass) {
        if (isReduceMotion || isLiteGlass) {
            return@DisposableEffect onDispose {}
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> TiltSensorManager.startListening(context)
                Lifecycle.Event.ON_PAUSE -> TiltSensorManager.stopListening()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        TiltSensorManager.startListening(context)

        onDispose {
            TiltSensorManager.stopListening()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return TiltSensorManager.tiltFlow.collectAsState()
}
