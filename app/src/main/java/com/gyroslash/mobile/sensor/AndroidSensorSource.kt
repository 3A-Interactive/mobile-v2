package com.gyroslash.mobile.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Process

class AndroidSensorSource(context: Context) : SensorSource, SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val gameRotationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

    private val gyroSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private val linearAccelerationSensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)

    // Handler verilmezse Android okumaları ana thread'e yollar; ekran çizimi takılınca paketler birikip toplu giderdi.
    private var thread: HandlerThread? = null

    @Volatile
    private var onSampleCallback: ((Sample) -> Unit)? = null
    private var isRunning = false

    private val tempQuatWXYZ = FloatArray(4)
    private var lastQ: FloatArray? = null
    private var lastG: FloatArray? = null

    // PC ivmenin integralini alıyor; okuma atlamamak için iki paket arasındakilerin ortalaması yollanır.
    private val accelerationSum = FloatArray(3)
    private var accelerationCount = 0
    private var lastA: FloatArray? = null

    private val samplingPeriodUs = 10_000 // ~100 Hz
    private val accelerationPeriodUs = 5_000 // ~200 Hz, izin istemeyen en yüksek hız

    @Synchronized
    override fun start(onSample: (Sample) -> Unit) {
        if (isRunning) return

        onSampleCallback = onSample
        lastQ = null
        lastG = null
        lastA = null
        accelerationSum.fill(0f)
        accelerationCount = 0

        val sensorThread = HandlerThread("GyroslashSensor", Process.THREAD_PRIORITY_URGENT_DISPLAY)
        sensorThread.start()
        thread = sensorThread
        val handler = Handler(sensorThread.looper)

        gameRotationSensor?.let {
            sensorManager.registerListener(this, it, samplingPeriodUs, handler)
        }
        gyroSensor?.let {
            sensorManager.registerListener(this, it, samplingPeriodUs, handler)
        }
        linearAccelerationSensor?.let {
            sensorManager.registerListener(this, it, accelerationPeriodUs, handler)
        }
        isRunning = true
    }

    @Synchronized
    override fun stop() {
        if (!isRunning) return

        sensorManager.unregisterListener(this)
        thread?.quitSafely()
        thread = null
        onSampleCallback = null
        isRunning = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                // Android [w, x, y, z] verir -> biz [x, y, z, w] sırasına çeviriyoruz
                SensorManager.getQuaternionFromVector(tempQuatWXYZ, event.values)
                lastQ = floatArrayOf(
                    tempQuatWXYZ[1],
                    tempQuatWXYZ[2],
                    tempQuatWXYZ[3],
                    tempQuatWXYZ[0]
                )
            }
            Sensor.TYPE_GYROSCOPE -> {
                // rad/s cinsinden [gx, gy, gz]
                lastG = floatArrayOf(
                    event.values[0],
                    event.values[1],
                    event.values[2]
                )
                return
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                for (i in 0..2) accelerationSum[i] += event.values[i]
                accelerationCount++
                return
            }
            else -> return
        }

        val q = lastQ ?: return
        val g = lastG ?: return

        if (accelerationCount > 0) {
            lastA = FloatArray(3) { accelerationSum[it] / accelerationCount }
            accelerationSum.fill(0f)
            accelerationCount = 0
        }

        val sample = Sample(
            // Ölçümün kendi zamanı: callback gecikmesi integrale hata olarak girmesin.
            t = event.timestamp / 1_000_000L,
            q = q.copyOf(),
            g = g.copyOf(),
            a = lastA?.copyOf()
        )
        onSampleCallback?.invoke(sample)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}