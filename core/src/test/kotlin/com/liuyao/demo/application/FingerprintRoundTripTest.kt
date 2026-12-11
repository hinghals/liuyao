package com.liuyao.demo.application

import com.liuyao.demo.capture.ShakeStats
import com.liuyao.demo.trace.TraceStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** 临时排查：落盘再读回后，轨迹指纹还是不是同一个（缓存能不能命中）。 */
class FingerprintRoundTripTest {

    @TempDir
    lateinit var tmp: File

    @Test
    fun roundTrip() {
        val store = TraceStore(tmp)
        val traces = FixtureIoLike.traces()
        for (t in traces) {
            val entry = store.save(t, ShakeStats.compute(t, 78.4f, 34.9f))
            val loaded = store.load(entry.id)
            val before = PhysicsApi.fingerprint(t)
            val after = PhysicsApi.fingerprint(loaded)
            println("id=${entry.id} before=${before.take(16)} after=${after.take(16)} same=${before == after}")
            assertEquals(before, after, "编解码往返后指纹变了：缓存永远命不中")
        }
    }
}

private object FixtureIoLike {
    fun traces(): List<com.liuyao.demo.trace.Trace> =
        listOf(
            com.liuyao.demo.trace.Trace(
                t0Ns = 1_796_904_535_665_000_000L,
                shakeEndUs = 2_500_000,
                flags = 0,
                accel = com.liuyao.demo.trace.SensorStream(
                    IntArray(100) { it * 2_500 },
                    FloatArray(300) { if (it % 3 == 2) 9.8f else 0.1f * it },
                ),
                gyro = com.liuyao.demo.trace.SensorStream(
                    IntArray(100) { it * 2_500 },
                    FloatArray(300) { 0.01f * it },
                ),
            ),
        )
}
