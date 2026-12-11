package com.liuyao.demo.capture

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import kotlin.math.sqrt

/**
 * 一条轨迹的摘要。只读取，不修改，不做任何修补。
 *
 * @param durationUs 两条流合起来的时间跨度（末样本 − 首样本）
 * @param accelGaps  间隔 > 3 × 中位数的次数
 * @param tsBack     时间戳非递增（回退或重复）的次数
 * @param saturated  任一分量达到 0.98 × 量程
 */
data class ShakeStats(
    val accelCount: Int,
    val gyroCount: Int,
    val durationUs: Int,
    val accelGaps: Int,
    val gyroGaps: Int,
    val tsBack: Int,
    val maxF: Float,
    val maxW: Float,
    val saturated: Boolean,
) {
    companion object {
        private const val GAP_FACTOR = 3
        private const val SATURATION_RATIO = 0.98f

        fun compute(trace: Trace, accelRange: Float, gyroRange: Float): ShakeStats {
            val a = analyze(trace.accel)
            val g = analyze(trace.gyro)
            val maxF = maxNorm(trace.accel.xyz)
            val maxW = maxNorm(trace.gyro.xyz)

            val firsts = listOfNotNull(
                trace.accel.tUs.firstOrNull(),
                trace.gyro.tUs.firstOrNull(),
            )
            val lasts = listOfNotNull(
                trace.accel.tUs.lastOrNull(),
                trace.gyro.tUs.lastOrNull(),
            )
            val duration = if (firsts.isEmpty()) 0 else (lasts.max() - firsts.min())

            return ShakeStats(
                accelCount = trace.accel.size,
                gyroCount = trace.gyro.size,
                durationUs = duration.coerceAtLeast(0),
                accelGaps = a.gaps,
                gyroGaps = g.gaps,
                tsBack = a.tsBack + g.tsBack,
                maxF = maxF,
                maxW = maxW,
                // 量程为 0（传感器缺失 / HAL 故障）时"是否打满"不可判定，按未饱和处理。
                // 否则判据退化成 0 >= 0，每条轨迹都会被标成饱和。
                saturated = (accelRange > 0f && maxF >= SATURATION_RATIO * accelRange) ||
                    (gyroRange > 0f && maxW >= SATURATION_RATIO * gyroRange),
            )
        }

        private class StreamAnalysis(val gaps: Int, val tsBack: Int)

        private fun analyze(s: SensorStream): StreamAnalysis {
            if (s.size < 2) return StreamAnalysis(0, 0)

            val intervals = IntArray(s.size - 1)
            var k = 0
            var tsBack = 0
            for (i in 1 until s.size) {
                val dt = s.tUs[i] - s.tUs[i - 1]
                if (dt <= 0) {
                    tsBack++
                } else {
                    intervals[k++] = dt
                }
            }
            if (k == 0) return StreamAnalysis(0, tsBack)

            val sorted = intervals.copyOf(k).also { it.sort() }
            val median = sorted[k / 2]
            var gaps = 0
            for (i in 0 until k) {
                if (intervals[i] > GAP_FACTOR * median) gaps++
            }
            return StreamAnalysis(gaps, tsBack)
        }

        private fun maxNorm(xyz: FloatArray): Float {
            var m = 0f
            var i = 0
            while (i + 2 < xyz.size) {
                val n = sqrt(xyz[i] * xyz[i] + xyz[i + 1] * xyz[i + 1] + xyz[i + 2] * xyz[i + 2])
                if (n > m) m = n
                i += 3
            }
            return m
        }
    }
}
