package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * T-CONVERGE / T-CORR（规范 §11）。
 *
 * 输入是**7 条真机轨迹**（各截到前 3 s，骑在真实手摇的多样性上），不是合成正弦。
 *
 * 很慢，打 `slow` tag，默认不跑：
 * ```
 * gradle :core:slowTest                 # N=200，约 2 分钟
 * gradle :core:slowTest -Dstats.n=2000  # 规范要求的规模
 * ```
 */
@Tag("slow")
class SlowStatsTest {

    private val n: Int = System.getProperty("stats.n")?.toIntOrNull() ?: 200
    private val traces = FixtureIo.realTraces(cutUs = 3_000_000)

    @Test
    fun `T-CONVERGE dt 减半后分布不显著变化`() {
        val coarse = Params()
        val fine = coarse.copy(solver = coarse.solver.copy(dt = coarse.solver.dt / 2f), limits = coarse.limits.copy(maxSteps = coarse.limits.maxSteps * 2))

        val a = Stats.distribution(traces, coarse, n)
        val b = Stats.distribution(traces, fine, n)

        println("n=$n  真机轨迹 ${traces.size} 条  dt=1/2048: ${a.toList()}  dt=1/4096: ${b.toList()}")

        assertEquals(2 * n, a.sum() + b.sum(), "计数必须等于总投掷次数")
        val chi = Stats.chiSquare(a, b)
        println("chi2 = $chi（df=3, p=0.05 临界 ${Stats.CHI2_CRITICAL_DF3_P05}）")
        assertTrue(
            chi < Stats.CHI2_CRITICAL_DF3_P05,
            "dt 减半后分布显著变了：chi2=$chi",
        )
    }

    @Test
    fun `T-CORR 报告四类结果的实测频率`() {
        val counts = Stats.distribution(traces, Params(), n)

        println("n=$n  真机轨迹 ${traces.size} 条  6/7/8/9 = ${counts.toList()}")
        println("频率 = " + counts.map { "%.3f".format(it.toDouble() / n) })
        println("理论 = [0.125, 0.375, 0.375, 0.125]（三枚公平铜钱）")

        assertEquals(n, counts.sum())
        assertTrue(counts.all { it >= 0 })
    }
}
