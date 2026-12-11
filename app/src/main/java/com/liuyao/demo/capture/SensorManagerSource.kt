package com.liuyao.demo.capture

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper

/**
 * 生产适配器：包 `SensorManager`。
 *
 * 两件事值得说明：
 * 1. **只在主线程回调。** 传感器事件在传感器线程上到，但 `CaptureController` 和 Compose
 *    都只在主线程碰状态，所以这里统一 `handler.post` 过去，省掉一整套锁。
 * 2. **时间戳原样用 `event.timestamp`。** 它是 `elapsedRealtimeNanos` 时基，单调、
 *    不受 NTP 影响；墙钟只在按下那一刻取一次，写进 `t0_ns` 供显示。
 */
class SensorManagerSource(
    private val sensorManager: SensorManager,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : SensorSource {

    private var callback: ((Sample) -> Unit)? = null
    private var firstSampleNs = -1L
    private var registerNs = 0L

    private companion object {
        /** 注册后丢弃样本的时长：给传感器 hub 一点时间稳下来。 */
        const val SETTLE_NS = 400_000_000L
    }

    override val accelRange: Float
        get() = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.maximumRange ?: 0f

    override val gyroRange: Float
        get() = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.maximumRange ?: 0f

    /** `SENSOR_DELAY_FASTEST` 是 0，表示"尽可能快"，不是固定周期。 */
    override val requestedPeriodUs: Long = SensorManager.SENSOR_DELAY_FASTEST.toLong()

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            // 传感器刚注册/刚唤醒会吐一串瞬态尖峰（实测 az 从 9.8 跳到 17.4 m/s²），
            // 足以骗过"开始摇"的防抖判定，所以开局 [SETTLE_NS] 内的样本直接丢。
            if (event.timestamp - registerNs < SETTLE_NS) return
            val kind = when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> StreamKind.ACCEL
                Sensor.TYPE_GYROSCOPE -> StreamKind.GYRO
                else -> return
            }
            val v = event.values
            val sample = Sample(kind, event.timestamp, v[0], v[1], v[2])
            if (firstSampleNs < 0) {
                firstSampleNs = event.timestamp
                android.util.Log.d("LiuYaoSensor", "first sample after " + ((firstSampleNs - registerNs) / 1_000_000) + " ms (kind=" + kind + ")")
            }
            handler.post { callback?.invoke(sample) }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private var running = false

    /** 已经注册过监听器（预热过一次就不用再注册）。 */
    val isRunning: Boolean get() = running

    override fun start(onSample: (Sample) -> Unit) {
        callback = onSample
        if (running) return
        running = true
        val t0 = android.os.SystemClock.elapsedRealtimeNanos()
        registerNs = t0
        firstSampleNs = -1L
        android.util.Log.d("LiuYaoSensor", "register at ${t0 / 1_000_000} ms")
        // 实测：FASTEST 与 NORMAL 的冷启动唤醒耗时一样（都约 6 秒），
        // 所以不搞两段注册——省掉在回调里注销/重注册的风险。
        registerAt(SensorManager.SENSOR_DELAY_FASTEST)
    }

    private fun registerAt(rate: Int) {
        sensorManager.unregisterListener(listener)
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?.let { sensorManager.registerListener(listener, it, rate) }
        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
            ?.let { sensorManager.registerListener(listener, it, rate) }
    }

    override fun stop() {
        sensorManager.unregisterListener(listener)
        callback = null
        running = false
    }

}
