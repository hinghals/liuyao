package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * 物理结果的**黄金测试**：性能优化前先钉住"算出来的东西不能变"。
 *
 * 用第一条真机夹具（截前 3 s）跑一次完整投掷，断言 outcome / faces / tau / traceDigest
 * 与优化前逐位一致。任何优化只要动了数值路径，这条会立刻红。
 */
class PhysicsGoldenTest {

    @Test
    fun `G1 真机夹具的投掷结果与优化前一致`() {
        val trace = FixtureIo.realTraces(cutUs = 3_000_000).first()
        val p = Params()
        val r = Engine.simulate(trace, SessionState.threeCoinsAtRest(p), p)

        println("GOLDEN outcome=${r.outcome} faces=${r.faces} tau=${r.tauSteps} digest=${r.traceDigest}")

        assertEquals(9, r.outcome)
        assertEquals(listOf(1, 1, 1), r.faces)
        assertEquals(6207, r.tauSteps)
        assertEquals(-2753197434386934686, r.traceDigest)
    }
}
