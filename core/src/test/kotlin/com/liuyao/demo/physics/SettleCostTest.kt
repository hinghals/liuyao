package com.liuyao.demo.physics

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * 临时诊断：停稳判定的耗时随"摇动时长"怎么涨。
 *
 * 这是"摇完很久才判停"的根因候选：每次判停都要把**整段摇动历史**重跑一遍。
 */
@Tag("bench")
class SettleCostTest {

    @Test
    fun scale() {
        val base = FixtureIo.realTraces(cutUs = Int.MAX_VALUE)[0]
        val p = Params()

        for (seconds in listOf(2, 4, 8, 16, 30)) {
            // 用同一段轨迹反复拼接，造出不同长度的"长摇"
            val samples = (base.accel.size * seconds / 30).coerceAtLeast(64)
            val trace = FixtureIo.realTraces(cutUs = Int.MAX_VALUE).first()
            val long = repeatTrace(trace, samples)
            val state = RandomInitial.sample(0L, p)

            repeat(3) { Engine.simulate(long, state, p) }
            val t0 = System.nanoTime()
            val runs = 5
            repeat(runs) { Engine.simulate(long, state, p) }
            val ms = (System.nanoTime() - t0) / 1e6 / runs
            println("摇动约 ${"%.1f".format(long.accel.size * 2.5 / 1000.0)} s → 判一次停稳 ${"%.1f".format(ms)} ms")
        }
    }

    /** 把 [src] 的样本重复/截断到 [n] 条，时间戳连续。 */
    private fun repeatTrace(src: com.liuyao.demo.trace.Trace, n: Int): com.liuyao.demo.trace.Trace {
        val t = IntArray(n) { it * 2_500 }
        val xyz = FloatArray(n * 3) { i ->
            val k = (i / 3) % src.accel.size
            src.accel.xyz[k * 3 + (i % 3)]
        }
        val g = FloatArray(n * 3) { i ->
            val k = (i / 3) % src.gyro.size
            src.gyro.xyz[k * 3 + (i % 3)]
        }
        return com.liuyao.demo.trace.Trace(
            t0Ns = 0L,
            shakeEndUs = (n - 1) * 2_500,
            flags = 0,
            accel = com.liuyao.demo.trace.SensorStream(t, xyz),
            gyro = com.liuyao.demo.trace.SensorStream(t, g),
        )
    }
}
