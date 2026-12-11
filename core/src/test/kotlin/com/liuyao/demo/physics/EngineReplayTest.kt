package com.liuyao.demo.physics

import com.liuyao.demo.capture.StreamKind
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/**
 * T-REPLAY（规范 §11 / §8）：同一输入两次，`traceDigest` 必须相同。
 *
 * M0 只有空 step，物理还没进；这里先把"回放逐位一致"这条地基钉死，
 * 等 M1 加上重力与接触后，同一条断言就是真正的回归闸门。
 */
class EngineReplayTest {

    private val p = Params()

    /** 31 同输入两次 */
    @Test
    fun `31 同一输入两次回放，摘要与步数都相同`() {
        val trace = traceOf(100)

        val a = Engine.simulate(trace, SessionState.threeCoinsAtRest(p), p)
        val b = Engine.simulate(trace, SessionState.threeCoinsAtRest(p), p)

        assertEquals(a.traceDigest, b.traceDigest, "回放必须逐位一致")
        assertEquals(a.tauSteps, b.tauSteps)
        assertEquals(a.outcome, b.outcome)
        assertEquals(a.faces, b.faces)
    }

    /** 31b 初态不同 → 摘要不同 */
    @Test
    fun `31b 初态不同则摘要不同`() {
        val trace = traceOf(100)
        val rest = SessionState.threeCoinsAtRest(p)
        val shifted = rest.copy().also { s ->
            s.coins[0].p = s.coins[0].p + Vec3(0f, 0.001f, 0f)
        }

        assertNotEquals(
            Engine.simulate(trace, rest, p).traceDigest,
            Engine.simulate(trace, shifted, p).traceDigest,
        )
    }

    /** 31c 输入不同 → 输入哈希不同（M0 物理还没读输入，摘要相同是预期的） */
    @Test
    fun `31c 输入不同则输入哈希与状态摘要都不同`() {
        // 两段输入的**动力学**必须不同：只改样本条数不算（收尾段步数由 maxSteps 决定）
        val a = Engine.simulate(traceOf(100, g = 9.8f), SessionState.threeCoinsAtRest(p), p)
        val b = Engine.simulate(traceOf(120, g = 12.0f), SessionState.threeCoinsAtRest(p), p)

        assertNotEquals(a.inputSha256, b.inputSha256)
        assertNotEquals(a.traceDigest, b.traceDigest, "接上输入管线后，输入必须影响状态")
    }

    // ---------------------------------------------------------------- 夹具

    private fun traceOf(n: Int, g: Float = 9.8f): Trace {
        val t = IntArray(n) { it * 2_500 }
        val xyz = FloatArray(n * 3) { i -> if (i % 3 == 2) g else 0f }
        return Trace(
            t0Ns = 1_700_000_000_000_000_000L,
            shakeEndUs = 0,
            flags = 0,
            accel = SensorStream(t, xyz),
            gyro = SensorStream(t, FloatArray(n * 3) { 0.01f * (it % 5) }),
        )
    }
}
