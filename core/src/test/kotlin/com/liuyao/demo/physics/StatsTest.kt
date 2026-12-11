package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 统计工具本身的单测（不跑物理，快）。
 * 真正跑几千次投掷的那条在 `slowTest` 任务里（tag = slow）。
 */
class StatsTest {

    /** 40 卡方：相同分布为 0，明显不同则很大 */
    @Test
    fun `40 两样本卡方的基本性质`() {
        val a = intArrayOf(10, 30, 30, 10)
        assertEquals(0.0, Stats.chiSquare(a, a.copyOf()), 1e-9)

        val shifted = intArrayOf(40, 20, 10, 10)
        val chi = Stats.chiSquare(a, shifted)
        assertTrue(chi > Stats.CHI2_CRITICAL_DF3_P05, "分布明显不同时应超过临界值：$chi")

        val mild = intArrayOf(12, 28, 31, 11)
        assertTrue(Stats.chiSquare(a, mild) < Stats.CHI2_CRITICAL_DF3_P05, "小幅波动不该显著")
    }

    /** 40b 结果到桶的映射 */
    @Test
    fun `40b 结果 6 7 8 9 各自落到唯一桶`() {
        assertEquals(0, Stats.bucket(6))
        assertEquals(1, Stats.bucket(7))
        assertEquals(2, Stats.bucket(8))
        assertEquals(3, Stats.bucket(9))
    }

    /** 40c 小规模分布：计数自洽、四类都可能出现 */
    @Test
    fun `40c 少量投掷的分布自洽`() {
        val trace = Fixtures.shakeTrace(durationUs = 600_000)
        val counts = Stats.distribution(trace, Params(limits = LimitsConfig(maxSteps = 1024)), count = 12)

        assertEquals(12, counts.sum(), "计数必须等于投掷次数")
        assertTrue(counts.all { it >= 0 })
    }
}
