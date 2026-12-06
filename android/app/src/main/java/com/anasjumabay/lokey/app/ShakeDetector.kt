package com.anasjumabay.lokey.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/** Встряхивание телефона: два сильных рывка (> 2.6 g) за 0.8 с, не чаще раза в 1.5 с. */
class ShakeDetector(context: Context, private val onShake: () -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var firstAt = 0L
    private var lastShake = 0L

    fun start() { sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) } }
    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (g < 2.6f) return
        val now = System.currentTimeMillis()
        if (now - lastShake < 1500) return
        if (firstAt == 0L || now - firstAt > 800) { firstAt = now; return }
        firstAt = 0L; lastShake = now
        onShake()
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
