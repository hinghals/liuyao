package com.liuyao.demo

import com.liuyao.demo.application.PhysicsApi
import com.liuyao.demo.capture.Sample
import com.liuyao.demo.capture.StreamKind
import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.ThrowResult
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

/** 在线装配层（样本队列 + 节流 + 收尾命令）与离线回放的集成不变量。 */
class LiveRunnerTest {

    private val params = Params()

    @Test
    fun `连续投掷的在线结果都与离线回放一致`() {
        val runner = LiveRunner(params)
        val first = shakeTrace(t0Ns = 1_700_000_000_000_000_000L, durationUs = 1_600_000, shakeEndUs = 900_000, phase = 0.0)
        val second = shakeTrace(t0Ns = 1_700_000_001_000_000_000L, durationUs = 1_600_000, shakeEndUs = 900_000, phase = 0.7)

        assertSameResult(PhysicsApi.evaluateThrow(first, params, 0), onlineOnce(runner, first, 0))
        // 第二投从 reset 之后的第一个（防抖期）样本起就必须完整进入在线模型。
        assertSameResult(PhysicsApi.evaluateThrow(second, params, 1), onlineOnce(runner, second, 1))
    }

    @Test
    fun `收尾命令按 FIFO 生效 快照之后的尾样本不改变已提交结果`() {
        val runner = LiveRunner(params)
        val t0 = 1_700_000_002_000_000_000L
        val snapshot = shakeTrace(t0, durationUs = 1_400_000, shakeEndUs = 900_000, phase = 0.25)
        val full = shakeTrace(t0, durationUs = 1_800_000, shakeEndUs = 900_000, phase = 0.25)
        val expected = PhysicsApi.evaluateThrow(snapshot, params, 0)

        runner.reset(t0, 0)
        offer(runner, full, fromUs = 0, toUs = 1_397_500)
        assertFalse(runner.settleChecker.settled(snapshot))
        // 命令入队之后才到达的尾样本：必须被 released 模型忽略，与快照回放一致。
        offer(runner, full, fromUs = 1_400_000, toUs = Int.MAX_VALUE)

        val actual = awaitResult(runner, snapshot)
        assertSameResult(expected, actual)
    }

    private fun onlineOnce(runner: LiveRunner, trace: Trace, index: Int): ThrowResult {
        runner.reset(trace.t0Ns, index)
        offer(runner, trace)
        return awaitResult(runner, trace)
    }

    private fun awaitResult(runner: LiveRunner, trace: Trace): ThrowResult {
        val deadline = System.nanoTime() + 30_000_000_000L
        while (!runner.settleChecker.settled(trace)) {
            assertTrue("在线投掷超时", System.nanoTime() < deadline)
            Thread.sleep(2)
        }
        val result = runner.takeResult()
        assertNotNull("在线路径应返回结果", result)
        return result!!
    }

    private fun assertSameResult(expected: ThrowResult, actual: ThrowResult) {
        assertEquals("卦象", expected.outcome, actual.outcome)
        assertEquals("三枚面", expected.faces, actual.faces)
        assertEquals("停时步数", expected.tauSteps, actual.tauSteps)
        assertEquals("分支", expected.branches, actual.branches)
        assertEquals("状态摘要", expected.traceDigest, actual.traceDigest)
        assertEquals("输入指纹", expected.inputSha256, actual.inputSha256)
    }

    private fun offer(runner: LiveRunner, trace: Trace, fromUs: Int = 0, toUs: Int = Int.MAX_VALUE) {
        val a = trace.accel
        val g = trace.gyro
        var ai = 0
        var gi = 0
        while (ai < a.size || gi < g.size) {
            val at = if (ai < a.size) a.tUs[ai] else Int.MAX_VALUE
            val gt = if (gi < g.size) g.tUs[gi] else Int.MAX_VALUE
            val next = minOf(at, gt)
            if (next > toUs) break
            if (at <= gt) {
                if (at >= fromUs) {
                    runner.offer(Sample(StreamKind.ACCEL, trace.t0Ns + at * 1_000L, a.xyz[ai * 3], a.xyz[ai * 3 + 1], a.xyz[ai * 3 + 2]))
                }
                ai++
            } else {
                if (gt >= fromUs) {
                    runner.offer(Sample(StreamKind.GYRO, trace.t0Ns + gt * 1_000L, g.xyz[gi * 3], g.xyz[gi * 3 + 1], g.xyz[gi * 3 + 2]))
                }
                gi++
            }
        }
    }

    private fun shakeTrace(t0Ns: Long, durationUs: Int, shakeEndUs: Int, phase: Double): Trace {
        val n = durationUs / 2_500
        val t = IntArray(n) { it * 2_500 }
        val accel = FloatArray(n * 3) { i ->
            val k = i / 3
            val sec = t[k] / 1e6
            when (i % 3) {
                0 -> (8.0 * sin(2.0 * Math.PI * 3.0 * sec + phase)).toFloat()
                1 -> (6.0 * sin(2.0 * Math.PI * 2.0 * sec + 1.0 + phase)).toFloat()
                else -> (9.80665 + 4.0 * sin(2.0 * Math.PI * 5.0 * sec + phase)).toFloat()
            }
        }
        val gyro = FloatArray(n * 3) { i ->
            val k = i / 3
            val base = sin(2.0 * Math.PI * 4.0 * t[k] / 1e6 + phase)
            (if (i % 3 == 0) 12.0 * base else 6.0 * base).toFloat()
        }
        return Trace(t0Ns, shakeEndUs, 0, SensorStream(t, accel), SensorStream(t, gyro))
    }
}
