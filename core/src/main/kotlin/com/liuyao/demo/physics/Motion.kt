package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import kotlin.math.sqrt

/**
 * 一步的输入：比力、容器角速度、容器角加速度（规范 §4）。
 *
 * 数值字段直接连续存放，热循环不再每步拆装 Vec3；旧的 `f/omega/dOmega`
 * 仍作为测试与公开结果的只读便利视图保留。
 */
internal class Motion(
    fx: Float, fy: Float, fz: Float,
    omegaX: Float = 0f, omegaY: Float = 0f, omegaZ: Float = 0f,
    dOmegaX: Float = 0f, dOmegaY: Float = 0f, dOmegaZ: Float = 0f,
) {
    @JvmField var fx: Float = fx
    @JvmField var fy: Float = fy
    @JvmField var fz: Float = fz
    @JvmField var omegaX: Float = omegaX
    @JvmField var omegaY: Float = omegaY
    @JvmField var omegaZ: Float = omegaZ
    @JvmField var dOmegaX: Float = dOmegaX
    @JvmField var dOmegaY: Float = dOmegaY
    @JvmField var dOmegaZ: Float = dOmegaZ

    constructor(f: Vec3, omega: Vec3 = Vec3.ZERO, dOmega: Vec3 = Vec3.ZERO) :
        this(f.x, f.y, f.z, omega.x, omega.y, omega.z, dOmega.x, dOmega.y, dOmega.z)

    var f: Vec3
        get() = Vec3(fx, fy, fz)
        set(v) { fx = v.x; fy = v.y; fz = v.z }
    var omega: Vec3
        get() = Vec3(omegaX, omegaY, omegaZ)
        set(v) { omegaX = v.x; omegaY = v.y; omegaZ = v.z }
    var dOmega: Vec3
        get() = Vec3(dOmegaX, dOmegaY, dOmegaZ)
        set(v) { dOmegaX = v.x; dOmegaY = v.y; dOmegaZ = v.z }
}

/** 第 [step] 步的输入。必须是确定性的：同 step 同输出。 */
internal fun interface MotionSource {
    fun at(step: Int): Motion

    /** 任一步发生限幅就置位（对应 BR_SATURATION）。 */
    val saturated: Boolean get() = false
}

/**
 * 从真机轨迹喂动力学（规范 §4.3）：
 * - `f`、`Ω` 线性插值；`Ω̇` 由相邻两帧差分（分段常值）；
 * - `f`、`Ω` 超量程时按比例截断并置 [saturated]。
 *
 * 性能：每步复用同一个 [Motion]；插值结果写进复用标量槽；区间查找用单调游标。
 * 运算顺序与旧 Vec3 版本逐项一致，在线/离线与黄金摘要因此不变。
 */
internal class CapturedMotion(
    private val trace: Trace,
    private val params: Params,
) : MotionSource {

    private companion object {
        const val MICROS_PER_SECOND = 1e6f
    }

    override var saturated: Boolean = false
        private set

    private val motion = Motion(0f, 0f, 0f)
    private val fScratch = V3M()
    private val omegaScratch = V3M()
    private val dOmegaScratch = V3M()
    private var lastStep = Int.MIN_VALUE
    private var accelCursor = 0
    private var gyroCursor = 0

    override fun at(step: Int): Motion {
        if (step == lastStep) return motion
        lastStep = step

        val tUs = step * params.solver.dt * MICROS_PER_SECOND
        lerpStreamInto(trace.accel, tUs, accelCursorFor(tUs), fScratch)
        lerpStreamInto(trace.gyro, tUs, gyroCursorFor(tUs), omegaScratch)
        gyroDeltaInto(tUs, dOmegaScratch)

        val n = sqrt(fScratch.x * fScratch.x + fScratch.y * fScratch.y + fScratch.z * fScratch.z)
        if (n > params.limits.fMax) {
            saturated = true
            val scale = params.limits.fMax / n
            motion.fx = fScratch.x * scale
            motion.fy = fScratch.y * scale
            motion.fz = fScratch.z * scale
        } else {
            motion.fx = fScratch.x
            motion.fy = fScratch.y
            motion.fz = fScratch.z
        }
        val omegaMag = sqrt(
            omegaScratch.x * omegaScratch.x +
                omegaScratch.y * omegaScratch.y +
                omegaScratch.z * omegaScratch.z,
        )
        if (omegaMag > params.limits.omegaMax) {
            saturated = true
            val scale = params.limits.omegaMax / omegaMag
            motion.omegaX = omegaScratch.x * scale
            motion.omegaY = omegaScratch.y * scale
            motion.omegaZ = omegaScratch.z * scale
        } else {
            motion.omegaX = omegaScratch.x
            motion.omegaY = omegaScratch.y
            motion.omegaZ = omegaScratch.z
        }
        motion.dOmegaX = dOmegaScratch.x
        motion.dOmegaY = dOmegaScratch.y
        motion.dOmegaZ = dOmegaScratch.z
        return motion
    }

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

    private fun lerpStreamInto(s: SensorStream, tUs: Float, lo: Int, out: V3M) {
        if (s.size == 0) {
            out.set(0f, 0f, 0f)
            return
        }
        if (s.size == 1 || tUs <= s.tUs[0]) {
            out.set(s.xyz[0], s.xyz[1], s.xyz[2])
            return
        }
        if (tUs >= s.tUs[s.size - 1]) {
            val base = (s.size - 1) * 3
            out.set(s.xyz[base], s.xyz[base + 1], s.xyz[base + 2])
            return
        }

        val hi = lo + 1
        val t0 = s.tUs[lo].toFloat()
        val t1 = s.tUs[hi].toFloat()
        val u = (tUs - t0) / (t1 - t0)
        val b0 = lo * 3
        val b1 = hi * 3
        out.set(
            s.xyz[b0] * (1f - u) + s.xyz[b1] * u,
            s.xyz[b0 + 1] * (1f - u) + s.xyz[b1 + 1] * u,
            s.xyz[b0 + 2] * (1f - u) + s.xyz[b1 + 2] * u,
        )
    }

    private fun gyroDeltaInto(tUs: Float, out: V3M) {
        val s = trace.gyro
        if (s.size < 2 || tUs < s.tUs[0] || tUs >= s.tUs[s.size - 1]) {
            out.set(0f, 0f, 0f)
            return
        }
        val lo = gyroCursor
        val hi = lo + 1
        val dtUs = (s.tUs[hi] - s.tUs[lo]).toFloat()
        if (dtUs <= 0f) {
            out.set(0f, 0f, 0f)
            return
        }
        val b0 = lo * 3
        val b1 = hi * 3
        val scale = MICROS_PER_SECOND / dtUs
        out.set(
            (s.xyz[b1] - s.xyz[b0]) * scale,
            (s.xyz[b1 + 1] - s.xyz[b0 + 1]) * scale,
            (s.xyz[b1 + 2] - s.xyz[b0 + 2]) * scale,
        )
    }
}

/** 恒定输入。静止场景就是 `Motion(f = (0,0,g))`。 */
internal class StillMotion(f: Vec3) : MotionSource {
    private val motion = Motion(f)
    override fun at(step: Int): Motion = motion
}
