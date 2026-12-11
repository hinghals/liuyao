package com.liuyao.demo.fixtures

import com.liuyao.demo.trace.Manifest
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.StoredTrace
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceCodec
import com.liuyao.demo.trace.TraceFlags
import com.liuyao.demo.util.Hash
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * #29 真机夹具自洽。这批 .lytr 是 PMX110 上用 v0.1 真录的（见 fixtures/README.md）。
 *
 * 它不测生产逻辑，只钉住一件事：**夹具本身是真的、没被改坏**。
 * 之后 v0.2 的物理核测试全都要拿它们当输入基线，基线错了后面的结论全废。
 */
class RealDeviceTraceTest {

    private val entries: List<StoredTrace> by lazy {
        Manifest.decode(resource("/fixtures/manifest.json")).sortedBy { it.id }
    }

    /** 29 夹具自洽 */
    @Test
    fun `29 每条夹具都能解码，哈希、条数、时长、单调性、饱和位全部自洽`() {
        assertTrue(entries.size >= 5, "夹具不该只剩几条：${entries.size}")

        entries.forEach { entry ->
            val bytes = resource("/fixtures/${entry.file}")
            assertEquals(entry.sha256, Hash.sha256Hex(bytes), "${entry.id} 的哈希与清单不符")

            val trace = TraceCodec.decode(bytes)
            val stats = requireNotNull(entry.stats) { "${entry.id} 缺摘要" }

            assertEquals(stats.accelCount, trace.accel.size, "${entry.id} 加速度条数")
            assertEquals(stats.gyroCount, trace.gyro.size, "${entry.id} 陀螺条数")
            assertEquals(stats.durationUs, durationUs(trace), "${entry.id} 时长")

            assertTrue(strictlyIncreasing(trace.accel), "${entry.id} 加速度时间戳不严格递增")
            assertTrue(strictlyIncreasing(trace.gyro), "${entry.id} 陀螺时间戳不严格递增")
            assertFalse(hasNaN(trace.accel) || hasNaN(trace.gyro), "${entry.id} 含 NaN")

            // D2 的不变量：文件 flags bit0 必须和摘要一致，不能一处说饱和、一处说没有
            assertEquals(
                stats.saturated,
                trace.flags and TraceFlags.SATURATED != 0,
                "${entry.id} 文件 flags 与 manifest 饱和位不一致",
            )

            val tail = trace.accel.tUs.count { it > trace.shakeEndUs }
            assertTrue(tail > 0, "${entry.id} 没有静置尾巴")
        }
    }

    /** 29b 夹具覆盖 */
    @Test
    fun `29b 夹具覆盖了饱和、长录与最高速率`() {
        assertTrue(entries.any { it.stats?.saturated == true }, "缺饱和样本（A7 的回归基线）")
        assertTrue(
            entries.any { (it.stats?.durationUs ?: 0) > 25_000_000 },
            "缺 30 s 长录样本（A5/容量回归基线）",
        )

        // A2 的速率门槛：≥ 0.85 × 400 Hz
        entries.forEach { entry ->
            val s = requireNotNull(entry.stats)
            val hz = s.accelCount / (s.durationUs / 1e6)
            assertTrue(hz >= 340.0, "${entry.id} 只有 ${"%.1f".format(hz)} Hz，低于 340 Hz 门槛")
        }
    }

    // ---------------------------------------------------------------- 工具

    private fun resource(path: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream(path)) { "缺夹具：$path" }.use { it.readBytes() }

    private fun durationUs(trace: Trace): Int {
        val firsts = listOfNotNull(trace.accel.tUs.firstOrNull(), trace.gyro.tUs.firstOrNull())
        val lasts = listOfNotNull(trace.accel.tUs.lastOrNull(), trace.gyro.tUs.lastOrNull())
        if (firsts.isEmpty()) return 0
        return (lasts.max() - firsts.min()).coerceAtLeast(0)
    }

    private fun strictlyIncreasing(s: SensorStream): Boolean =
        (1 until s.size).all { s.tUs[it] > s.tUs[it - 1] }

    private fun hasNaN(s: SensorStream): Boolean =
        s.xyz.any { it.isNaN() }
}
