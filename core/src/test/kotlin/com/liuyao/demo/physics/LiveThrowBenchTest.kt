package com.liuyao.demo.physics

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory

/**
 * 在线路径基准：按真机 400 Hz 两路样本的到达顺序，逐样本喂入并推进，
 * 最后 release + settle。度量包含输入锁、运动插值、物理推进与结果摘要。
 */
@Tag("bench")
class LiveThrowBenchTest {

    @Test
    fun bench() {
        val trace = FixtureIo.realTraces(cutUs = 3_000_000).first()
        val params = Params()
        repeat(6) { runOnce(trace, params) }
        System.gc()
        Thread.sleep(100)

        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val allocBefore = bean.getThreadAllocatedBytes(Thread.currentThread().id)
        val runs = 12
        val started = System.nanoTime()
        repeat(runs) { runOnce(trace, params) }
        val elapsedMs = (System.nanoTime() - started) / 1e6
        val allocAfter = bean.getThreadAllocatedBytes(Thread.currentThread().id)

        println("=== BENCH live throw ===")
        println("每次耗时: ${"%.2f".format(elapsedMs / runs)} ms")
        println("每次分配: ${"%.0f".format((allocAfter - allocBefore) / 1024.0 / runs)} KB")
    }

    private fun runOnce(trace: com.liuyao.demo.trace.Trace, params: Params) {
        val live = LiveThrow(123456789L, params)
        var ai = 0
        var gi = 0
        while (ai < trace.accel.size || gi < trace.gyro.size) {
            val at = if (ai < trace.accel.size) trace.accel.tUs[ai] else Int.MAX_VALUE
            val gt = if (gi < trace.gyro.size) trace.gyro.tUs[gi] else Int.MAX_VALUE
            if (minOf(at, gt) > trace.shakeEndUs) break
            if (at <= gt) {
                live.onAccel(at, trace.accel.xyz[ai * 3], trace.accel.xyz[ai * 3 + 1], trace.accel.xyz[ai * 3 + 2])
                ai++
            } else {
                live.onGyro(gt, trace.gyro.xyz[gi * 3], trace.gyro.xyz[gi * 3 + 1], trace.gyro.xyz[gi * 3 + 2])
                gi++
            }
            live.advance()
        }
        live.release(trace.shakeEndUs)
        live.settle()
    }
}
