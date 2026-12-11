package com.liuyao.demo.capture

import com.liuyao.demo.trace.TraceFlags
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * M3 采集器：测试 #20–#24b。
 *
 * 时间全部由样本自己的时间戳给出，所以这些测试不睡、不读时钟、跑得很快。
 * 样本经 `ScriptedSensorSource` → `SensorRecorder` 的真实回调路径进入，
 * 顺带证明 `SensorSource` 这个注入点是可用的。
 */
class SensorRecorderTest {

    /** 20 样本数 */
    @Test
    fun `20 样本数：喂 100 条，轨迹 100 条`() {
        val rec = SensorRecorder()
        rec.start(T0)

        val script = (0 until 100).map { accel(it * 2_500) }
        val source = ScriptedSensorSource(script)
        source.start(rec::onSample)
        assertTrue(source.isStarted, "适配器应被真正启动")
        source.stop()
        assertFalse(source.isStarted)

        rec.stop()
        assertEquals(RecorderState.TAIL, rec.state)
        assertEquals(99 * 2_500, rec.shakeEndUs, "松手时刻取最后一条摇动样本")
        finish(rec, lastShakeUs = 99 * 2_500)

        val trace = rec.trace()
        assertEquals(100, trace.accel.size)
        assertEquals(0, trace.gyro.size, "没有陀螺样本就是 0，不补不猜")
        assertEquals(T0, trace.t0Ns)
        assertEquals(0, trace.accel.tUs.first(), "t_us 相对首样本")
        assertEquals(99 * 2_500, trace.accel.tUs.last())
        assertEquals(0, trace.flags and TraceFlags.TRUNCATED)
    }

    /** 21 双流独立 */
    @Test
    fun `21 双流独立：加速度 100 陀螺 80，各自计数正确`() {
        val rec = SensorRecorder()
        rec.start(T0)

        val script = (
            (0 until 100).map { accel(it * 2_500) } +
                (0 until 80).map { gyro(it * 5_000) }
            ).sortedBy { it.timestampNs }
        ScriptedSensorSource(script).start(rec::onSample)

        rec.stop()
        finish(rec, lastShakeUs = 79 * 5_000)

        val trace = rec.trace()
        assertEquals(100, trace.accel.size)
        assertEquals(80, trace.gyro.size)
        assertEquals(99 * 2_500, trace.accel.tUs.last())
        assertEquals(79 * 5_000, trace.gyro.tUs.last(), "两流各用各的时间戳，不重采样对齐")
        assertTrue(trace.accel.tUs.toList().zipWithNext().all { (a, b) -> b > a })
        assertTrue(trace.gyro.tUs.toList().zipWithNext().all { (a, b) -> b > a })
    }

    /** 22 缓冲上限 */
    @Test
    fun `22 缓冲上限：满了置 TRUNCATED，不覆盖不越界`() {
        val rec = SensorRecorder(capacity = 3)
        rec.start(T0)
        repeat(5) { rec.onSample(accel(it * 2_500)) }

        assertEquals(2, rec.droppedByCapacity, "第 4、5 条被丢弃")
        rec.stop()
        finish(rec, lastShakeUs = 2 * 2_500)

        val trace = rec.trace()
        assertEquals(3, trace.accel.size)
        assertNotEquals(0, trace.flags and TraceFlags.TRUNCATED, "截断要在 flags 里留痕")
        assertArrayEquals(intArrayOf(0, 2_500, 5_000), trace.accel.tUs, "保留最早 3 条，不覆盖")
    }

    /** 23 幂等 */
    @Test
    fun `23 幂等：重复 start-stop 不重置也不崩`() {
        val rec = SensorRecorder()
        assertThrows(IllegalStateException::class.java) { rec.trace() }

        rec.start(T0)
        rec.start(T0 + 1_000_000_000L) // 重复 start 忽略，不重置
        rec.onSample(accel(0))
        rec.onSample(accel(2_500))
        rec.stop()
        rec.stop() // 重复 stop 忽略
        assertEquals(RecorderState.TAIL, rec.state)

        rec.start(T0) // TAIL 里 start 也忽略
        assertEquals(RecorderState.TAIL, rec.state)

        finish(rec, lastShakeUs = 2_500)
        assertEquals(2, rec.trace().accel.size, "多余的 start 不该清空缓冲")

        // DONE 之后可以开始下一次摇动
        rec.start(T0 + 5_000_000_000L)
        assertEquals(RecorderState.RECORDING, rec.state)
        rec.onSample(accel(0))
        rec.stop()
        finish(rec, lastShakeUs = 0)
        assertEquals(1, rec.trace().accel.size, "新一次摇动从空缓冲开始")
        assertEquals(1, rec.trace().accel.tUs.size)
    }

    /** 24 回退丢弃 */
    @Test
    fun `24 回退丢弃：重复或倒退的时间戳丢弃并计数`() {
        val rec = SensorRecorder()
        rec.start(T0)
        rec.onSample(accel(0))
        rec.onSample(accel(2_500))
        rec.onSample(accel(2_500)) // 与前一条相同
        rec.onSample(accel(1_000)) // 倒退
        rec.onSample(accel(5_000))
        rec.stop()

        assertEquals(2, rec.droppedBackward)
        finish(rec, lastShakeUs = 5_000)

        val trace = rec.trace()
        assertEquals(3, trace.accel.size)
        assertArrayEquals(intArrayOf(0, 2_500, 5_000), trace.accel.tUs, "被丢的样本不进轨迹")
    }

    /** 24b 松手后尾巴 */
    @Test
    fun `24b 松手后尾巴：继续录 2 s，尾段样本晚于 shake_end`() {
        val rec = SensorRecorder()
        rec.start(T0)
        (0 until 100).forEach { rec.onSample(accel(it * 2_500)) }

        val shakeEnd = 99 * 2_500
        rec.stop()
        assertEquals(shakeEnd, rec.shakeEndUs)

        // 松手瞬间还在途中的样本：时间戳不晚于松手时刻，丢弃并计数
        rec.onSample(accel(shakeEnd - 2_500))
        assertEquals(1, rec.droppedLate)
        assertEquals(RecorderState.TAIL, rec.state)

        // 2 s 静置尾巴，边界含端点
        val tailEnd = shakeEnd + SensorRecorder.TAIL_US
        var us = shakeEnd + 2_500
        while (us <= tailEnd) {
            rec.onSample(accel(us))
            us += 2_500
        }
        assertEquals(RecorderState.TAIL, rec.state, "还没越过边界，不算结束")

        rec.onSample(accel(tailEnd + 2_500))
        assertEquals(RecorderState.DONE, rec.state)

        val trace = rec.trace()
        assertEquals(shakeEnd, trace.shakeEndUs)
        val tail = trace.accel.tUs.filter { it > shakeEnd }
        assertEquals(800, tail.size, "(2 000 000 / 2 500) 条尾巴样本")
        assertEquals(shakeEnd + 2_500, tail.first())
        assertTrue(tail.all { it <= tailEnd }, "尾巴不超过 2 s")
        assertEquals(900, trace.accel.size)

        // DONE 之后不再收
        rec.onSample(accel(tailEnd + 5_000))
        assertEquals(900, rec.trace().accel.size)
        assertEquals(1, rec.droppedLate)
    }

    /** 24c 断流兜底 */
    @Test
    fun `24c 断流兜底：样本断了也能到点收尾`() {
        val rec = SensorRecorder()
        assertFalse(rec.forceFinish(T0), "还没开始就不能收尾")

        rec.start(T0)
        (0 until 100).forEach { rec.onSample(accel(it * 2_500)) }
        val shakeEnd = 99 * 2_500
        rec.stop()

        // 尾巴只来了 1 s 传感器就断流（息屏）
        var us = shakeEnd + 2_500
        while (us <= shakeEnd + 1_000_000) {
            rec.onSample(accel(us))
            us += 2_500
        }
        val lastArrivedUs = us - 2_500

        assertEquals(RecorderState.TAIL, rec.state)
        assertFalse(
            rec.forceFinish(T0 + (shakeEnd + 500_000) * 1_000L),
            "尾巴没到点，定时器提前响了也不许收",
        )
        assertEquals(RecorderState.TAIL, rec.state)

        assertTrue(rec.forceFinish(T0 + (shakeEnd + SensorRecorder.TAIL_US) * 1_000L))
        assertEquals(RecorderState.DONE, rec.state)

        val trace = rec.trace()
        assertEquals(lastArrivedUs, trace.accel.tUs.last(), "断流前收到的样本一条都不能丢")
        assertTrue(
            trace.accel.tUs.last() < shakeEnd + SensorRecorder.TAIL_US,
            "尾巴确实短了；下游从最后一个 t_us 就能看出来，不需要额外标记",
        )

        // DONE 之后再来样本也不收
        rec.onSample(accel(shakeEnd + 3_000_000))
        assertEquals(lastArrivedUs, rec.trace().accel.tUs.last())
    }

    /** 47 一条样本都没有时 forceFinish 也必须能收尾（否则 TAIL 是死状态） */
    @Test
    fun `47 没有样本时到点也能收尾`() {
        val rec = SensorRecorder()
        rec.start(0L)
        rec.stop()
        assertTrue(rec.forceFinish(60_000_000_000L), "空录音到点应直接结束")
        assertEquals(RecorderState.DONE, rec.state)
        assertEquals(0, rec.sampleCount, "空轨迹样本数为 0，收尾时应当丢弃")
    }
    // ---------------------------------------------------------------- 夹具
    private fun accel(us: Int): Sample =
        Sample(StreamKind.ACCEL, T0 + us * 1_000L, 0f, 0f, 9.8f)

    private fun gyro(us: Int): Sample =
        Sample(StreamKind.GYRO, T0 + us * 1_000L, 0.01f, 0.02f, 0.03f)

    /** 喂一条越过尾巴边界的样本，把状态机推到 DONE。 */
    private fun finish(rec: SensorRecorder, lastShakeUs: Int) {
        rec.onSample(accel(lastShakeUs + SensorRecorder.TAIL_US + 2_500))
        assertEquals(RecorderState.DONE, rec.state, "越过 2 s 边界后应结束")
    }

    private companion object {
        const val T0 = 1_700_000_000_000_000_000L
    }
}
