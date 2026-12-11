package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * 线程安全：推进与收尾会同时碰同一个物理核（内部有接触池）。
 *
 * 真机上没加锁时这里会抛 NPE 并把进程带走；这条测试就是那个 bug 的看门人。
 */
class LiveThrowConcurrencyTest {

    /** 66 边推进边收尾并发跑，不许崩、结果必须能拿出来 */
    @Test
    fun `66 并发推进与收尾不崩溃`() {
        val params = Params()
        val live = LiveThrow(42L, params)

        // 先喂一段样本，让 advance 有活可干
        for (i in 0 until 200) {
            val us = i * 2_500
            live.onAccel(us, 0f, 0f, 9.8f + (i % 7))
            live.onGyro(us, 0.5f, 0f, 0f)
        }

        val error = AtomicReference<Throwable?>(null)
        val start = CountDownLatch(1)

        val advancing = Thread {
            try {
                start.await()
                repeat(500) { live.advance() }
            } catch (t: Throwable) {
                error.compareAndSet(null, t)
            }
        }

        val settling = Thread {
            try {
                start.await()
                live.release(200 * 2_500)
                live.settle()
            } catch (t: Throwable) {
                error.compareAndSet(null, t)
            }
        }

        advancing.start()
        settling.start()
        start.countDown()
        advancing.join(TimeUnit.SECONDS.toMillis(10))
        settling.join(TimeUnit.SECONDS.toMillis(10))

        assertTrue(error.get() == null, "并发访问崩了：${error.get()}")
        val result = live.settle()
        assertNotNull(result)
        assertTrue(result.outcome in 6..9)
    }
}
