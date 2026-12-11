package com.liuyao.demo.physics

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.lang.management.ManagementFactory

/**
 * 临时基准：测 `Engine.simulate` 的单次耗时与分配量。
 *
 * 用 `gradle :core:test --tests "*Bench*" -i` 跑，看输出。
 */
@Tag("bench")
class BenchTest {

    @Test
    fun bench() {
        val trace = FixtureIo.realTraces(cutUs = 3_000_000).first()
        val p = Params()
        val state = SessionState.threeCoinsAtRest(p)

        // 预热
        repeat(10) { Engine.simulate(trace, state, p) }
        System.gc()
        Thread.sleep(100)

        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val allocBefore = bean.getThreadAllocatedBytes(Thread.currentThread().id)

        val runs = 30
        val t0 = System.nanoTime()
        repeat(runs) { Engine.simulate(trace, state, p) }
        val elapsedMs = (System.nanoTime() - t0) / 1e6

        val allocAfter = bean.getThreadAllocatedBytes(Thread.currentThread().id)
        val perThrowKb = (allocAfter - allocBefore) / 1024.0 / runs

        println("=== BENCH simulate ===")
        println("每次耗时: ${"%.2f".format(elapsedMs / runs)} ms")
        println("每次分配: ${"%.0f".format(perThrowKb)} KB")
        println("总耗时  : ${"%.0f".format(elapsedMs)} ms / $runs 次")
    }
}
