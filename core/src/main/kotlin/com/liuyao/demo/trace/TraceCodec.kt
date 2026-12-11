package com.liuyao.demo.trace

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 二进制编解码。格式见可编程规范 §10.1：
 *
 * ```
 * magic "LYTR" 4B | version u16 | flags u16 | t0_ns i64
 * accel_n u32 | gyro_n u32 | shake_end_us u32
 * accel: n × { t_us u32, x f32, y f32, z f32 }
 * gyro : n × { t_us u32, x f32, y f32, z f32 }
 * ```
 *
 * 全部小端。解码是严格的：长度、魔数、版本任何一项不符都抛异常，
 * 不静默修补，不返回半条轨迹。
 */
object TraceCodec {

    const val MAGIC = "LYTR"
    const val VERSION = 1

    private const val HEADER_BYTES = 4 + 2 + 2 + 8 + 4 + 4 + 4
    private const val SAMPLE_BYTES = 16

    fun encode(trace: Trace): ByteArray {
        val size = HEADER_BYTES + (trace.accel.size + trace.gyro.size) * SAMPLE_BYTES
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(MAGIC.toByteArray(Charsets.US_ASCII))
        buf.putShort(VERSION.toShort())
        buf.putShort(trace.flags.toShort())
        buf.putLong(trace.t0Ns)
        buf.putInt(trace.accel.size)
        buf.putInt(trace.gyro.size)
        buf.putInt(trace.shakeEndUs)
        putStream(buf, trace.accel)
        putStream(buf, trace.gyro)
        return buf.array()
    }

    fun decode(bytes: ByteArray): Trace {
        if (bytes.size < HEADER_BYTES) {
            throw TraceFormatException("长度不足头部：${bytes.size} < $HEADER_BYTES")
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val magic = ByteArray(4).also { buf.get(it) }
        if (String(magic, Charsets.US_ASCII) != MAGIC) {
            throw TraceFormatException("魔数错误：应为 $MAGIC")
        }
        val version = buf.short.toInt() and 0xFFFF
        if (version != VERSION) {
            throw TraceFormatException("版本不支持：$version，本实现只读 $VERSION")
        }
        val flags = buf.short.toInt() and 0xFFFF
        val t0Ns = buf.long
        val accelN = buf.int
        val gyroN = buf.int
        val shakeEndUs = buf.int

        if (accelN < 0 || gyroN < 0) {
            throw TraceFormatException("样本数非法：accel=$accelN, gyro=$gyroN")
        }
        val expected = HEADER_BYTES.toLong() +
            (accelN.toLong() + gyroN.toLong()) * SAMPLE_BYTES
        if (bytes.size.toLong() != expected) {
            throw TraceFormatException("长度不匹配：期望 $expected 字节，实际 ${bytes.size} 字节")
        }

        val accel = readStream(buf, accelN)
        val gyro = readStream(buf, gyroN)
        return Trace(t0Ns, shakeEndUs, flags, accel, gyro)
    }

    private fun putStream(buf: ByteBuffer, s: SensorStream) {
        for (i in 0 until s.size) {
            buf.putInt(s.tUs[i])
            val base = i * 3
            buf.putFloat(s.xyz[base])
            buf.putFloat(s.xyz[base + 1])
            buf.putFloat(s.xyz[base + 2])
        }
    }

    private fun readStream(buf: ByteBuffer, n: Int): SensorStream {
        val t = IntArray(n)
        val xyz = FloatArray(n * 3)
        for (i in 0 until n) {
            t[i] = buf.int
            val base = i * 3
            xyz[base] = buf.float
            xyz[base + 1] = buf.float
            xyz[base + 2] = buf.float
        }
        return SensorStream(t, xyz)
    }
}
