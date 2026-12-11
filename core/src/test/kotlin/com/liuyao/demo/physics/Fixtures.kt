package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import kotlin.math.sin

/** 测试共用的合成轨迹。 */
object Fixtures {

    /**
     * 一段摇晃轨迹：比力在 1 g 上下振荡、角速度也振荡，采样 2.5 ms。
     *
     * @param durationUs 总时长（微秒）
     * @param shakeEndUs 松手时刻；默认取时长的 60%
     */
    fun shakeTrace(durationUs: Int, shakeEndUs: Int = durationUs * 6 / 10): Trace {
        val n = durationUs / 2_500
        val t = IntArray(n) { it * 2_500 }
        val tSec = { i: Int -> t[i] / 1e6 }

        val accel = FloatArray(n * 3) { i ->
            val k = i / 3
            when (i % 3) {
                0 -> (8.0 * sin(2.0 * Math.PI * 3.0 * tSec(k))).toFloat()
                1 -> (6.0 * sin(2.0 * Math.PI * 2.0 * tSec(k) + 1.0)).toFloat()
                else -> (Engine.GRAVITY + 4.0 * sin(2.0 * Math.PI * 5.0 * tSec(k))).toFloat()
            }
        }
        val gyro = FloatArray(n * 3) { i ->
            val k = i / 3
            val base = sin(2.0 * Math.PI * 4.0 * tSec(k))
            (if (i % 3 == 0) 12.0 * base else 6.0 * base).toFloat()
        }
        return Trace(0L, shakeEndUs, 0, SensorStream(t, accel), SensorStream(t, gyro))
    }
    /**
     * 一段"静置"轨迹：比力恒为 [g]（默认 1g），角速度为零。
     *
     * @param n 样本数
     * @param shakeEndUs 松手时刻；默认 0（一开始就算摇动结束）
     */
    fun flatTrace(n: Int, g: Float = Engine.GRAVITY, shakeEndUs: Int = 0): Trace {
        val t = IntArray(n) { it * 2_500 }
        val accel = FloatArray(n * 3) { i -> if (i % 3 == 2) g else 0f }
        return Trace(0L, shakeEndUs, 0, SensorStream(t, accel), SensorStream(t, FloatArray(n * 3)))
    }
}