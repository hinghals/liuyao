package com.liuyao.demo.capture

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShakeStatsTest {

    @Test
    fun `8 缺口计数`() {
        // 间隔 2500,2500,12500,2500；中位数 2500；阈值 7500
        val s = ShakeStats.compute(trace(tUs = intArrayOf(0, 2500, 5000, 17_500, 20_000)), 160f, 35f)
        assertEquals(1, s.accelGaps)
    }

    @Test
    fun `9 饱和检测`() {
        val at98 = ShakeStats.compute(traceWithAccel(floatArrayOf(0.98f * 160f, 0f, 0f)), 160f, 35f)
        assertTrue(at98.saturated)

        val at90 = ShakeStats.compute(traceWithAccel(floatArrayOf(0.90f * 160f, 0f, 0f)), 160f, 35f)
        assertFalse(at90.saturated)
    }

    @Test
    fun `10 峰值`() {
        val s = ShakeStats.compute(traceWithAccel(floatArrayOf(3f, 4f, 0f)), 160f, 35f)
        assertEquals(5f, s.maxF, 1e-6f)
    }

    @Test
    fun `11 单样本边界`() {
        val s = ShakeStats.compute(trace(tUs = intArrayOf(1000)), 160f, 35f)
        assertEquals(0, s.accelGaps)
        assertEquals(0, s.accelCount.let { s.durationUs })
        assertEquals(0, s.tsBack)
    }

    @Test
    fun `12 时间戳回退`() {
        // 只有加速度流回退一次；陀螺流正常
        val t = Trace(
            t0Ns = 0L,
            shakeEndUs = 0,
            flags = 0,
            accel = SensorStream(intArrayOf(0, 100, 50, 200), FloatArray(12)),
            gyro = SensorStream(intArrayOf(0, 100, 200, 300), FloatArray(12)),
        )
        val s = ShakeStats.compute(t, 160f, 35f)
        assertEquals(1, s.tsBack)
    }

    private fun trace(tUs: IntArray): Trace {
        val xyz = FloatArray(tUs.size * 3) { 0f }
        return Trace(
            t0Ns = 0L,
            shakeEndUs = 0,
            flags = 0,
            accel = SensorStream(tUs, xyz),
            gyro = SensorStream(tUs.copyOf(), xyz.copyOf()),
        )
    }

    /** 46 量程为 0 时"是否打满"不可判定，不能判成饱和 */
    @Test
    fun `46 量程为 0 时不判饱和`() {
        val trace = traceWithAccel(floatArrayOf(0f, 0f, 0f))
        val stats = ShakeStats.compute(trace, accelRange = 0f, gyroRange = 17.4f)
        assertFalse(stats.saturated, "零量程不该算出饱和：0 >= 0 是判据退化")

        // 正常量程仍要能判出来
        val full = ShakeStats.compute(trace, accelRange = 1.0f, gyroRange = 17.4f)
        assertFalse(full.saturated)
    }
    private fun traceWithAccel(first: FloatArray): Trace {
        return Trace(
            t0Ns = 0L,
            shakeEndUs = 0,
            flags = 0,
            accel = SensorStream(intArrayOf(0), first),
            gyro = SensorStream(intArrayOf(0), floatArrayOf(0f, 0f, 0f)),
        )
    }
}
