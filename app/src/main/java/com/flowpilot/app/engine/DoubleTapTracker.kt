package com.flowpilot.app.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.util.Log

/**
 * Feeds accelerometer and gyroscope into [DoubleTapDetector] on its own thread, where [onDoubleTap]
 * is also called. Holds no wake lock; the owner stops it when the screen is off.
 */
class DoubleTapTracker(context: Context, private val onDoubleTap: (DoubleTap) -> Unit) {
    private val sensorManager = context.applicationContext.getSystemService(SensorManager::class.java)
    private var thread: HandlerThread? = null
    private var listener: SensorEventListener? = null
    private var detector: DoubleTapDetector? = null

    private var threshold = com.flowpilot.app.data.model.Automation.DEFAULT_TAP_STRENGTH

    fun updateThreshold(value: Float) {
        threshold = DoubleTapDetector.clampThreshold(value)
        detector?.threshold = threshold
    }

    fun updateListeningPolicy(hasActiveRules: Boolean, isScreenOn: Boolean) {
        if (hasActiveRules && isScreenOn) start() else stop()
    }

    fun start() {
        if (listener != null || sensorManager == null) return
        val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) ?: return
        val detector = DoubleTapDetector(threshold, onDoubleTap)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size < 3) return
                val (x, y, z) = event.values
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> detector.accelerometer(event.timestamp, x, y, z)
                    Sensor.TYPE_GYROSCOPE -> detector.gyroscope(event.timestamp, x, y, z)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val thread = HandlerThread("double-tap").apply { start() }
        val handler = Handler(thread.looper)
        val registered = listOf(accelerometer, gyroscope).all {
            sensorManager.registerListener(listener, it, SAMPLING_PERIOD_US, MAX_LATENCY_US, handler)
        }
        if (!registered) {
            Log.w(TAG, "Failed to register sensors for double tap detection")
            sensorManager.unregisterListener(listener)
            thread.quitSafely()
            return
        }
        this.detector = detector
        this.listener = listener
        this.thread = thread
        Log.i(TAG, "Registered sensors for double tap detection")
    }

    fun stop() {
        val current = listener ?: return
        sensorManager?.unregisterListener(current)
        thread?.quitSafely()
        listener = null
        thread = null
        detector = null
        Log.i(TAG, "Unregistered double tap sensors")
    }

    companion object {
        private const val TAG = "DoubleTapTracker"
        /** 200 Hz, the fastest rate allowed without HIGH_SAMPLING_RATE_SENSORS. */
        private const val SAMPLING_PERIOD_US = 5_000
        /** Lets the sensor hub deliver in batches, which saves power. */
        private const val MAX_LATENCY_US = 100_000

        fun isAvailable(context: Context): Boolean {
            val manager = context.getSystemService(SensorManager::class.java) ?: return false
            return manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null &&
                manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
        }
    }
}
