package com.liuyao.demo.trace

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * M0 编码层测试。编号与开发计划 §5 一致。
 * 这些测试全部在纯 JVM 上跑，不需要 Android 设备。
 */
class TraceCodecTest {

    @Test
    fun `1 空轨迹往返`() {
        val t = Trace.empty()
        val back = TraceCodec.decode(TraceCodec.encode(t))
        assertEquals(t, back)
    }

    @Test
    fun `2 多样本往返`() {
        val t = sampleTrace(n = 100)
        val back = TraceCodec.decode(TraceCodec.encode(t))
        assertEquals(t, back)
    }

    @Test
    fun `3 魔数错误抛 TraceFormatException`() {
        val bytes = TraceCodec.encode(Trace.empty())
        bytes[0] = 'X'.code.toByte()
        assertThrows(TraceFormatException::class.java) { TraceCodec.decode(bytes) }
    }

    @Test
    fun `4 截断文件抛异常`() {
        val bytes = TraceCodec.encode(sampleTrace(10))
        assertThrows(TraceFormatException::class.java) {
            TraceCodec.decode(bytes.copyOf(bytes.size - 5))
        }
        assertThrows(TraceFormatException::class.java) { TraceCodec.decode(ByteArray(0)) }
    }

    @Test
    fun `5 时间戳原样保留`() {
        val t = sampleTrace(50)
        val back = TraceCodec.decode(TraceCodec.encode(t))
        assertArrayEquals(t.accel.tUs, back.accel.tUs)
        assertArrayEquals(t.gyro.tUs, back.gyro.tUs)
    }

    @Test
    fun `7 版本不匹配抛异常`() {
        val bytes = TraceCodec.encode(Trace.empty())
        // version 位于偏移 4，u16 小端
        bytes[4] = 2
        bytes[5] = 0
        assertThrows(TraceFormatException::class.java) { TraceCodec.decode(bytes) }
    }

    private fun sampleTrace(n: Int): Trace {
        val aT = IntArray(n) { 2_500 * it }
        val aX = FloatArray(n * 3) { it * 0.5f }
        val gT = IntArray(n) { 5_000 * it }
        val gX = FloatArray(n * 3) { -it * 0.25f }
        return Trace(
            t0Ns = 1_700_000_000_000_000_000L,
            shakeEndUs = 3_000_000,
            flags = 0,
            accel = SensorStream(aT, aX),
            gyro = SensorStream(gT, gX),
        )
    }
}
