package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 在线运动源与离线运动源必须对同一批样本给出同一份 Motion（包括 Ω 限幅与饱和位）。 */
class LiveMotionTest {

    @Test
    fun `超量程陀螺仪在在线与离线路径按相同上限截断`() {
        val params = Params()
        val n = 250
        val t = IntArray(n) { it * 2_500 }
        val accel = FloatArray(n * 3) { i ->
            when (i % 3) {
                0 -> 0.2f * (i / 3 % 5)
                1 -> -0.1f
                else -> 9.80665f
            }
        }
        val gyro = FloatArray(n * 3) { i ->
            when (i % 3) {
                0 -> 30f
                1 -> 30f
                else -> 3f
            }
        }
        val trace = Trace(0L, 0, 0, SensorStream(t, accel), SensorStream(t, gyro))
        val offline = CapturedMotion(trace, params)
        val live = LiveMotion(params)
        for (i in 0 until n) {
            live.addAccel(t[i], accel[i * 3], accel[i * 3 + 1], accel[i * 3 + 2])
            live.addGyro(t[i], gyro[i * 3], gyro[i * 3 + 1], gyro[i * 3 + 2])
        }

        for (step in 0..120) {
            val a = offline.at(step)
            val b = live.at(step)
            assertEquals(a.fx, b.fx)
            assertEquals(a.fy, b.fy)
            assertEquals(a.fz, b.fz)
            assertEquals(a.omegaX, b.omegaX)
            assertEquals(a.omegaY, b.omegaY)
            assertEquals(a.omegaZ, b.omegaZ)
            assertEquals(a.dOmegaX, b.dOmegaX)
            assertEquals(a.dOmegaY, b.dOmegaY)
            assertEquals(a.dOmegaZ, b.dOmegaZ)
            if (b.omegaX > 0f) {
                val magnitude = kotlin.math.sqrt(b.omegaX * b.omegaX + b.omegaY * b.omegaY + b.omegaZ * b.omegaZ)
                assertTrue(magnitude <= params.limits.omegaMax + 1e-4f)
            }
        }
        assertEquals(offline.saturated, live.saturated)
        assertTrue(live.saturated)
    }
}
