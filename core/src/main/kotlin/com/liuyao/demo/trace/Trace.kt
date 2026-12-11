package com.liuyao.demo.trace

/**
 * 轨迹格式错误。解码遇到任何不合法输入都必须抛这个异常，
 * 不允许静默修补或返回半条轨迹。
 */
class TraceFormatException(message: String) : Exception(message)

/**
 * 单条传感器流：时间戳（相对 t0 的微秒）+ 交错的三轴值。
 * [xyz] 的长度必须是 [tUs] 的 3 倍。
 */
class SensorStream(
    val tUs: IntArray,
    val xyz: FloatArray,
) {
    val size: Int get() = tUs.size

    init {
        require(xyz.size == tUs.size * 3) {
            "xyz 长度必须是 tUs 的 3 倍：tUs=${tUs.size}, xyz=${xyz.size}"
        }
    }

    companion object {
        val EMPTY = SensorStream(IntArray(0), FloatArray(0))
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SensorStream) return false
        return tUs.contentEquals(other.tUs) && xyz.contentEquals(other.xyz)
    }

    override fun hashCode(): Int = 31 * tUs.contentHashCode() + xyz.contentHashCode()

    override fun toString(): String = "SensorStream(n=$size)"
}

/**
 * 一次摇动的完整输入轨迹。
 *
 * @param t0Ns        首样本的墙钟时间（仅用于显示，不参与物理）
 * @param shakeEndUs  松手时刻，相对首样本的微秒偏移；尾段样本的 tUs 大于它
 * @param flags       位标记，bit0 = 有饱和
 */
class Trace(
    val t0Ns: Long,
    val shakeEndUs: Int,
    val flags: Int,
    val accel: SensorStream,
    val gyro: SensorStream,
) {
    companion object {
        fun empty(): Trace = Trace(0L, 0, 0, SensorStream.EMPTY, SensorStream.EMPTY)
    }

    /**
     * 返回一个 flags 多出 [extra] 位的新实例，原实例不变。
     *
     * 为什么需要：饱和要拿量程才能判定，而量程只有适配器知道，
     * 采集器在构造 [Trace] 时还判不了，只能先记 TRUNCATED，等摘要算完再补 bit0。
     */
    fun withFlags(extra: Int): Trace =
        Trace(t0Ns, shakeEndUs, flags or extra, accel, gyro)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Trace) return false
        return t0Ns == other.t0Ns &&
            shakeEndUs == other.shakeEndUs &&
            flags == other.flags &&
            accel == other.accel &&
            gyro == other.gyro
    }

    override fun hashCode(): Int {
        var result = t0Ns.hashCode()
        result = 31 * result + shakeEndUs
        result = 31 * result + flags
        result = 31 * result + accel.hashCode()
        result = 31 * result + gyro.hashCode()
        return result
    }

    override fun toString(): String =
        "Trace(accel=${accel.size}, gyro=${gyro.size}, shakeEndUs=$shakeEndUs, flags=$flags)"
}
