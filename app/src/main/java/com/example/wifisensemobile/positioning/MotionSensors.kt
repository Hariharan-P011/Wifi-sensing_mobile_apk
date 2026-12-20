package com.example.wifisensemobile.positioning

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2
import kotlin.math.abs
import kotlin.math.sqrt

/** What Steps mode needs from the phone. Times are in the `SystemClock.elapsedRealtime` scale, in ms. */
sealed interface MotionEvent {
    val timeMs: Long
    /** One step; [headingRad] is the walking direction in the plan frame (see [StepSample]), arbitrary zero. */
    data class Step(override val timeMs: Long, val headingRad: Double) : MotionEvent
    /** The phone has stood still long enough to take a reading. */
    data class Still(override val timeMs: Long) : MotionEvent
}

/** Small seam so a fake can drive Steps mode in tests and screenshots. Callbacks arrive on the main thread. */
interface MotionSensors {
    val available: Boolean
    fun start(listener: (MotionEvent) -> Unit)
    fun stop()
}

object NoMotionSensors : MotionSensors {
    override val available = false
    override fun start(listener: (MotionEvent) -> Unit) {}
    override fun stop() {}
}

/**
 * TYPE_STEP_DETECTOR for steps (accelerometer peak detection when the phone has none),
 * TYPE_GAME_ROTATION_VECTOR for heading (no magnetometer: it does not jump near metal; yaw drifts, which the
 * waypoint correction removes), accelerometer variance for stillness.
 */
class AndroidMotionSensors(context: Context) : MotionSensors {
    private val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val stepSensor = sm.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    private val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val rotation = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    override val available get() = accel != null && rotation != null

    private var listener: ((MotionEvent) -> Unit)? = null
    private var heading = 0.0
    private val stillness = StillnessTracker()
    private val peaks = PeakStepDetector()
    private val matrix = FloatArray(9)

    private val sensorListener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        override fun onSensorChanged(e: SensorEvent) {
            val t = e.timestamp / 1_000_000
            when (e.sensor.type) {
                Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> heading = headingOf(e.values)
                Sensor.TYPE_STEP_DETECTOR -> step(t)
                Sensor.TYPE_ACCELEROMETER -> {
                    val m = sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble())
                    if (stepSensor == null && peaks.onAccel(t, m)) step(t)
                    if (stillness.onAccel(t, m)) listener?.invoke(MotionEvent.Still(t))
                }
            }
        }
    }

    private fun step(t: Long) {
        stillness.onStep(t)
        listener?.invoke(MotionEvent.Step(t, heading))
    }

    /**
     * Walking direction from the rotation matrix (device -> world, world x east, y north, z up): the screen's
     * top edge when the phone is flat, straight ahead through the back camera when it is upright.
     * Converted to the plan frame (y down) by negating, which keeps the sense of rotation.
     */
    private fun headingOf(values: FloatArray): Double {
        SensorManager.getRotationMatrixFromVector(matrix, values)
        val flat = abs(matrix[8]) > 0.7f
        val dx = if (flat) matrix[1] else -matrix[2]
        val dy = if (flat) matrix[4] else -matrix[5]
        return -atan2(dy.toDouble(), dx.toDouble())
    }

    override fun start(listener: (MotionEvent) -> Unit) {
        stop()
        this.listener = listener
        stillness.reset()
        listOfNotNull(stepSensor, accel, rotation).forEach { sm.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun stop() {
        sm.unregisterListener(sensorListener)
        listener = null
    }
}
