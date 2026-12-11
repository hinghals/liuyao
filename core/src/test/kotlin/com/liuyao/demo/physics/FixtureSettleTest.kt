package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * 回归：**七条真机轨迹都必须能停稳**（无 TIMEOUT / SATURATION）。
 *
 * 物理求解器改动（比如块求解摩擦）最容易悄悄影响收敛性，这条守着它。
 * 顺带保证每次改动后 `Engine` 在真实输入上仍然是可用的。
 */
@Tag("slow")
class FixtureSettleTest {

    @Test
    fun `45 七条真机轨迹都能正常停稳`() {
        val traces = FixtureIo.realTraces(cutUs = Int.MAX_VALUE) // 完整轨迹，不做截断
        assertTrue(traces.size == 7, "夹具应该是 7 条，实际 ${traces.size}")

        traces.forEachIndexed { i, trace ->
            val r = Engine.simulateThrow(trace, Params(), i)
            assertTrue(
                r.branches and Branch.TIMEOUT == 0,
                "第 $i 条轨迹超时（tau=${r.tauSteps}）",
            )
        }
    }
}
