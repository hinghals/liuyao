package com.liuyao.demo.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 撞击触感的标尺：端点来自实测分位，中间必须**严格线性**。
 */
class ImpactCurveTest {

    /** 87 端点对齐实测分位：p10 → AMP_MIN，p95 → AMP_MAX */
    @Test
    fun `87 端点对齐实测分位`() {
        assertEquals(ImpactCurve.AMP_MIN, ImpactCurve.amplitude(ImpactCurve.P10))
        assertEquals(ImpactCurve.AMP_MAX, ImpactCurve.amplitude(ImpactCurve.P95))
        assertEquals(ImpactCurve.AMP_MAX, ImpactCurve.amplitude(5f))
    }

    /** 88 低于门限不振；线性区内等距取点必须等步长 */
    @Test
    fun `88 线性区内等步长`() {
        assertEquals(0, ImpactCurve.amplitude(0.04f))

        val span = ImpactCurve.P95 - ImpactCurve.P10
        fun at(f: Float) = ImpactCurve.amplitude(ImpactCurve.P10 + span * f)
        val a = at(0.25f)
        val b = at(0.50f)
        val c = at(0.75f)
        assertTrue(a < b && b < c, "应当单调：$a $b $c")
        assertEquals((b - a).toFloat(), (c - b).toFloat(), 2f, "线性区步长应当一致：$a $b $c")
    }

    /** 89 实测分位铺开：轻的确实轻、重的确实重 */
    @Test
    fun `89 实测分位铺开`() {
        val p25 = ImpactCurve.amplitude(0.256f)
        val p50 = ImpactCurve.amplitude(0.593f)
        val p90 = ImpactCurve.amplitude(1.665f)

        assertTrue(p25 < 85, "p25 应当是轻的：$p25")
        assertTrue(p50 in 95..135, "p50 应当在中段：$p50")
        assertTrue(p90 > 210, "p90 应当是重的：$p90")
        assertTrue(p90 - p25 > 150, "轻重对比不够：${p90 - p25}")
    }
}
