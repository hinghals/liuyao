package com.liuyao.demo.physics

import com.liuyao.demo.trace.Trace

/**
 * 统计工具（规范 §11 的 T-CONVERGE / T-CORR 用的最小件）。
 *
 * 结果只可能是 6/7/8/9，所以分布就是一个长度 4 的计数数组，
 * 下标 `i` 对应结果 `6 + i`。
 */
internal object Stats {

    /** 结果到下标：6→0、7→1、8→2、9→3。 */
    fun bucket(outcome: Int): Int = outcome - 6

    /** 跑 [count] 次投掷，返回 6/7/8/9 各自的计数。 */
    fun distribution(trace: Trace, p: Params, count: Int): IntArray =
        distribution(listOf(trace), p, count)

    /**
     * 多段轨迹轮流喂：第 `i` 次用 `traces[i % traces.size]`。
     * 这样 2000 次投掷骑在真实手摇的多样性上，而不是一段合成正弦。
     */
    fun distribution(traces: List<Trace>, p: Params, count: Int): IntArray {
        require(traces.isNotEmpty()) { "至少要一段轨迹" }
        val counts = IntArray(4)
        for (i in 0 until count) {
            val r = Engine.simulateThrow(traces[i % traces.size], p, i)
            counts[bucket(r.outcome)]++
        }
        return counts
    }

    /** 把轨迹截到前 [durationUs] 微秒，用于压掉超长尾巴。 */
    fun truncate(trace: Trace, durationUs: Int): Trace {
        fun cut(s: com.liuyao.demo.trace.SensorStream): com.liuyao.demo.trace.SensorStream {
            val keep = s.tUs.count { it <= durationUs }
            val t = s.tUs.copyOf(keep)
            val xyz = s.xyz.copyOf(keep * 3)
            return com.liuyao.demo.trace.SensorStream(t, xyz)
        }
        return Trace(
            t0Ns = trace.t0Ns,
            shakeEndUs = minOf(trace.shakeEndUs, durationUs),
            flags = trace.flags,
            accel = cut(trace.accel),
            gyro = cut(trace.gyro),
        )
    }

    /**
     * 两样本卡方：`χ² = Σ (a_i − b_i)² / (a_i + b_i)`，自由度 = 组数 − 1。
     *
     * 两边样本量相同时这是标准写法；不同时按比例缩放较重的一边，够用即可。
     */
    fun chiSquare(a: IntArray, b: IntArray): Double {
        require(a.size == b.size) { "两组必须同样多" }
        val sumA = a.sum().toDouble()
        val sumB = b.sum().toDouble()
        if (sumA == 0.0 || sumB == 0.0) return 0.0
        val scale = sumA / sumB
        var chi = 0.0
        for (i in a.indices) {
            val expected = b[i] * scale
            val observed = a[i].toDouble()
            val denom = observed + expected
            if (denom > 0.0) chi += (observed - expected) * (observed - expected) / denom
        }
        return chi
    }

    /** 卡方检验的临界值（df=3, p=0.05）。 */
    const val CHI2_CRITICAL_DF3_P05 = 7.815
}
