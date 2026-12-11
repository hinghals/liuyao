package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace

/**
 * 一步的输入：比力、容器角速度、容器角加速度（规范 §4）。
 *
 * **可变**：热循环里每步复用同一个实例，避免每步 new 一个对象 +
 * 几个 [Vec3]（一次投掷 6000 步，这部分是纯垃圾）。取值方只在本步内使用。
 *
 * @param f 比力，容器系，m/s²（加速度计读数原样，不扣重力）
 * @param omega 容器角速度，rad/s
 * @param dOmega 容器角加速度，rad/s²（由角速度差分得到）
 */
internal class Motion(
    var f: Vec3,
    var omega: Vec3 = Vec3.ZERO,
    var dOmega: Vec3 = Vec3.ZERO,
)

/** 第 [step] 步的输入。必须是确定性的：同 step 同输出。 */
internal fun interface MotionSource {
    fun at(step: Int): Motion

    /** 任一步发生限幅就置位（对应 BR_SATURATION）。 */
    val saturated: Boolean get() = false
}

/**
 * 从真机轨迹喂动力学（规范 §4.3）：
 *
 * - `f`、`Ω` 线性插值；
 * - `Ω̇` 由相邻两帧差分（分段常值）；
 * - `f` 超过 `fMax` 就按比例缩到量程，并置 [saturated]（§4.2：记录但不重摇）。
 *
 * 性能：`Engine` 每步会调两次 `at(step)`（先取 `up`，再推进），所以这里
 * **按 step 缓存**；采样区间的查找用单调游标而不是每步二分。
 */
internal class CapturedMotion(
    private val trace: Trace,
    private val params: Params,
) : MotionSource {

    private companion object {
        /** 微秒 / 秒。 */
        const val MICROS_PER_SECOND = 1e6f
    }

    /** 任一步发生限幅就置位（对应 BR_SATURATION）。 */
    override var saturated: Boolean = false
        private set

    private val motion = Motion(Vec3.ZERO)
    private var lastStep = Int.MIN_VALUE
    private var accelCursor = 0
    private var gyroCursor = 0

    override fun at(step: Int): Motion {
        if (step == lastStep) return motion
        lastStep = step

        val tUs = step * params.solver.dt * MICROS_PER_SECOND
        val f = lerpStream(trace.accel, tUs, accelCursorFor(tUs))
        val omega = lerpStream(trace.gyro, tUs, gyroCursorFor(tUs))
        val dOmega = gyroDelta(tUs)

        val n = f.length()
        motion.f = if (n > params.limits.fMax) {
            saturated = true
            f * (params.limits.fMax / n)
        } else {
            f
        }
        // 角速度同样要限幅：§4.2 只规定了对 f 的处理，但 omegaMax 一直在 Θ 里
        // 却从未生效（"写进参数表不等于用上"）。超限按比例截断，并置饱和。
        val omegaMag = omega.length()
        motion.omega = if (omegaMag > params.limits.omegaMax) {
            saturated = true
            omega * (params.limits.omegaMax / omegaMag)
        } else {
            omega
        }
        motion.dOmega = dOmega
        return motion
    }

    /** 前进式游标：`at` 的 step 单调不减，所以区间索引也单调不减。 */
    private fun accelCursorFor(tUs: Float): Int {
        accelCursor = advance(trace.accel, tUs, accelCursor)
        return accelCursor
    }

    private fun gyroCursorFor(tUs: Float): Int {
        gyroCursor = advance(trace.gyro, tUs, gyroCursor)
        return gyroCursor
    }

    private fun advance(s: SensorStream, tUs: Float, cursor: Int): Int {
        if (s.size < 2) return 0
        var i = if (tUs < s.tUs[cursor]) 0 else cursor
        val hi = s.size - 2
        while (i < hi && s.tUs[i + 1] <= tUs) i++
        return i
    }

    /** 线性插值：t 落在 `[lo, lo+1]` 之间。 */
    private fun lerpStream(s: SensorStream, tUs: Float, lo: Int): Vec3 {
        if (s.size == 0) return Vec3.ZERO
        if (s.size == 1) return sampleAt(s, 0)
        if (tUs <= s.tUs[0]) return sampleAt(s, 0)
        if (tUs >= s.tUs[s.size - 1]) return sampleAt(s, s.size - 1)

        val hi = lo + 1
        val t0 = s.tUs[lo].toFloat()
        val t1 = s.tUs[hi].toFloat()
        val u = (tUs - t0) / (t1 - t0)
        return sampleAt(s, lo) * (1f - u) + sampleAt(s, hi) * u
    }

    private fun sampleAt(s: SensorStream, i: Int): Vec3 {
        val base = i * 3
        return Vec3(s.xyz[base], s.xyz[base + 1], s.xyz[base + 2])
    }

    /** `Ω̇` 用所在区间的差分（分段常值）。 */
    private fun gyroDelta(tUs: Float): Vec3 {
        val s = trace.gyro
        if (s.size < 2) return Vec3.ZERO
        if (tUs < s.tUs[0] || tUs >= s.tUs[s.size - 1]) return Vec3.ZERO
        val lo = advance(s, tUs, gyroCursor)
        val hi = lo + 1
        val dtUs = (s.tUs[hi] - s.tUs[lo]).toFloat()
        if (dtUs <= 0f) return Vec3.ZERO
        return (sampleAt(s, hi) - sampleAt(s, lo)) * (MICROS_PER_SECOND / dtUs)
    }
}

/** 恒定输入。静止场景就是 `Motion(f = (0,0,g))`。 */
internal class StillMotion(private val f: Vec3) : MotionSource {
    private val motion = Motion(f)
    override fun at(step: Int): Motion = motion
}
