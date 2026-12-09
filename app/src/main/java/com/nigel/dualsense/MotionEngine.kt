package com.nigel.dualsense

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Reads the gyroscope and accelerometer (about 100 Hz, below the level that needs
 * extra permission). Only the sensors the chosen motion mode needs are switched on,
 * and everything is released on pause to save battery.
 */
class MotionEngine(context: Context) : SensorEventListener {

    fun interface Listener {
        fun onMotion(gx: Float, gy: Float, gz: Float, ax: Float, ay: Float, az: Float)
    }

    var listener: Listener? = null

    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accel: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val hasGyro: Boolean get() = gyro != null
    val hasAccel: Boolean get() = accel != null

    private var wantGyro = false
    private var wantAccel = false
    private var running = false

    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var ax = 0f
    private var ay = 0f
    private var az = 0f

    fun configure(useGyro: Boolean, useAccel: Boolean) {
        wantGyro = useGyro
        wantAccel = useAccel
        if (running) {
            sm.unregisterListener(this)
            register()
        }
    }

    fun start() {
        running = true
        register()
    }

    fun stop() {
        running = false
        sm.unregisterListener(this)
    }

    private fun register() {
        if (wantGyro && gyro != null) sm.registerListener(this, gyro, 10000)
        if (wantAccel && accel != null) sm.registerListener(this, accel, 10000)
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                gx = e.values[0]
                gy = e.values[1]
                gz = e.values[2]
            }
            Sensor.TYPE_ACCELEROMETER -> {
                ax = e.values[0]
                ay = e.values[1]
                az = e.values[2]
            }
            else -> return
        }
        listener?.onMotion(gx, gy, gz, ax, ay, az)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
