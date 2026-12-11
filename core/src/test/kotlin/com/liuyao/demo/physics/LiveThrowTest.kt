package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * **在线（边摇边算）与离线（先录后算）必须逐位一致**。
 *
 * 这是把架构从"先录后算"换成"边摇边算"的安全网：只要这条绿着，
 * 结果就不会因为换了计算时机而改变。
 */
class LiveThrowTest {

    /** 64 同一段轨迹、同一个种子，在线与离线结果完全相同 */
    @Test
    fun `64 在线与离线结果一致`() {
        val params = Params()
        val trace = FixtureIo.realTraces(cutUs = 3_000_000).first()
        val seed = 123456789L

        val offline = Engine.simulate(trace, RandomInitial.sample(seed, params), params, seed)
        val live = runLive(trace, seed, params)

        assertEquals(offline.outcome, live.outcome, "卦象必须一致")
        assertEquals(offline.faces, live.faces, "三枚面必须一致")
        assertEquals(offline.tauSteps, live.tauSteps, "停时步数必须一致")
        assertEquals(offline.traceDigest, live.traceDigest, "状态摘要必须逐位一致")
        assertEquals(offline.branches, live.branches, "分支标记必须一致")
    }

    /** 65 边收边推进：推进的步数随时间增长，不是一次性算完 */
    @Test
    fun `65 在线是逐步推进的`() {
        val params = Params()
        val trace = FixtureIo.realTraces(cutUs = 3_000_000).first()
        val live = LiveThrow(7L, params)

        // 只喂前 0.5 秒
        feed(live, trace, untilUs = 500_000)
        val first = live.advance()
        val stepsAfterFirst = live.steps
        assertEquals(true, first > 0, "有数据就该推进")
        // 0.5 秒 ≈ 1024 步（dt = 1/2048）
        val expected = (500_000 / (params.solver.dt * 1e6f)).toInt()
        assertEquals(true, stepsAfterFirst in (expected - 4)..(expected + 4), "0.5 秒应推进约 ${'$'}expected 步，实际 ${'$'}stepsAfterFirst")

        // 再喂到摇动结束
        feed(live, trace, fromUs = 500_000, untilUs = trace.shakeEndUs)
        val more = live.advance()
        assertEquals(true, more > 0)
        assertEquals(true, live.steps > stepsAfterFirst, "继续喂数据就继续推进")
    }

    // ---------------------------------------------------------------- 工具

    /** 按时间顺序喂样本，每喂一批就推进一次（模拟边摇边算）。 */
    private fun runLive(trace: com.liuyao.demo.trace.Trace, seed: Long, p: Params): ThrowResult {
        val live = LiveThrow(seed, p)
        feed(live, trace, untilUs = trace.shakeEndUs)
        live.advance()
        live.release(trace.shakeEndUs)
        return live.settle()
    }

    /** 把两条流按时间戳合并，喂到 [untilUs]（跳过 [fromUs] 之前的）。 */
    private fun feed(
        live: LiveThrow,
        trace: com.liuyao.demo.trace.Trace,
        fromUs: Int = 0,
        untilUs: Int,
    ) {
        var ai = 0
        var gi = 0
        while (ai < trace.accel.size || gi < trace.gyro.size) {
            val at = if (ai < trace.accel.size) trace.accel.tUs[ai] else Int.MAX_VALUE
            val gt = if (gi < trace.gyro.size) trace.gyro.tUs[gi] else Int.MAX_VALUE
            if (minOf(at, gt) > untilUs) break

            if (at <= gt) {
                if (at >= fromUs) {
                    live.onAccel(
                        at,
                        trace.accel.xyz[ai * 3],
                        trace.accel.xyz[ai * 3 + 1],
                        trace.accel.xyz[ai * 3 + 2],
                    )
                }
                ai++
            } else {
                if (gt >= fromUs) {
                    live.onGyro(
                        gt,
                        trace.gyro.xyz[gi * 3],
                        trace.gyro.xyz[gi * 3 + 1],
                        trace.gyro.xyz[gi * 3 + 2],
                    )
                }
                gi++
            }
        }
    }
}
