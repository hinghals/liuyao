package com.liuyao.demo.physics

import kotlin.math.sqrt

/**
 * 边收边喂的运动源：只保留已经收到的样本，用和 [CapturedMotion] 一样的插值。
 *
 * 只允许推进到"两个流都还有数据"的时间点（`min(最后一条 accel, 最后一条 gyro)`），
 * 这样每一步的插值区间都和离线一致，结果才逐位相同。
 *
 * 性能：复用 [Motion] 与标量槽；时间游标随 step 单调前进，不再每步两次二分。
 */
internal class LiveMotion(private val params: Params) : MotionSource {

    private var accelT = IntArray(4096)
    private var accelXyz = FloatArray(4096 * 3)
    private var accelN = 0

    private var gyroT = IntArray(4096)
    private var gyroXyz = FloatArray(4096 * 3)
    private var gyroN = 0

    override var saturated: Boolean = false
        private set

    private val motion = Motion(0f, 0f, 0f)
    private val fScratch = V3M()
    private val omegaScratch = V3M()
    private val dOmegaScratch = V3M()
    private var lastStep = Int.MIN_VALUE
    private var accelCursor = 0
    private var gyroCursor = 0

    /** 已经收到、且两流都覆盖到的最后时刻（微秒）。 */
    val coveredUntilUs: Int
        get() = when {
            accelN == 0 || gyroN == 0 -> -1
            else -> minOf(accelT[accelN - 1], gyroT[gyroN - 1])
        }

    fun addAccel(us: Int, x: Float, y: Float, z: Float) {
        if (accelN * 3 + 3 > accelXyz.size) {
            accelXyz = accelXyz.copyOf(accelXyz.size * 2)
            accelT = accelT.copyOf(accelT.size * 2)
        }
        accelT[accelN] = us
        accelXyz[accelN * 3] = x
        accelXyz[accelN * 3 + 1] = y
        accelXyz[accelN * 3 + 2] = z
        accelN++
    }

    fun addGyro(us: Int, x: Float, y: Float, z: Float) {
        if (gyroN * 3 + 3 > gyroXyz.size) {
            gyroXyz = gyroXyz.copyOf(gyroXyz.size * 2)
            gyroT = gyroT.copyOf(gyroT.size * 2)
        }
        gyroT[gyroN] = us
        gyroXyz[gyroN * 3] = x
        gyroXyz[gyroN * 3 + 1] = y
        gyroXyz[gyroN * 3 + 2] = z
        gyroN++
    }

    override fun at(step: Int): Motion {
        if (step == lastStep) return motion
        lastStep = step
        val tUs = step * params.solver.dt * MICROS_PER_SECOND
        accelCursor = advance(accelT, accelN, tUs, accelCursor)
        gyroCursor = advance(gyroT, gyroN, tUs, gyroCursor)
        lerpInto(accelT, accelXyz, accelN, tUs, accelCursor, fScratch)
        lerpInto(gyroT, gyroXyz, gyroN, tUs, gyroCursor, omegaScratch)
        gyroDeltaInto(tUs, dOmegaScratch)

        val fx = fScratch.x
        val fy = fScratch.y
        val fz = fScratch.z
        val n = sqrt(fx * fx + fy * fy + fz * fz)
        if (n > params.limits.fMax) {
            saturated = true
            val scale = params.limits.fMax / n
            motion.fx = fx * scale
            motion.fy = fy * scale
            motion.fz = fz * scale
        } else {
            motion.fx = fx
            motion.fy = fy
            motion.fz = fz
        }
        // 与离线 CapturedMotion 相同的 Ω 限幅（偏差 Θ 14）：在线路径漏掉它会让
        // 超量程陀螺仪样本在边摇边算与离线回放中产生不同轨迹/分支位。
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

    /** 单调游标；排序样本上的结果与旧版二分查找完全一致。 */
    private fun advance(t: IntArray, count: Int, tUs: Float, cursor: Int): Int {
        if (count < 2) return 0
        var i = if (tUs < t[cursor]) 0 else cursor
        val hi = count - 2
        while (i < hi && t[i + 1] <= tUs) i++
        return i
    }

    /** 与 [CapturedMotion] 同一套插值：线性、端点夹住。结果写进复用的 [out]。 */
    private fun lerpInto(t: IntArray, xyz: FloatArray, count: Int, tUs: Float, lo: Int, out: V3M) {
        if (count == 0) {
            out.set(0f, 0f, 0f)
            return
        }
        if (count == 1 || tUs <= t[0]) {
            out.set(xyz[0], xyz[1], xyz[2])
            return
        }
        if (tUs >= t[count - 1]) {
            val b = (count - 1) * 3
            out.set(xyz[b], xyz[b + 1], xyz[b + 2])
            return
        }

        val hi = lo + 1
        val t0 = t[lo].toFloat()
        val t1 = t[hi].toFloat()
        val u = (tUs - t0) / (t1 - t0)
        val b0 = lo * 3
        val b1 = hi * 3
        out.set(
            xyz[b0] * (1f - u) + xyz[b1] * u,
            xyz[b0 + 1] * (1f - u) + xyz[b1 + 1] * u,
            xyz[b0 + 2] * (1f - u) + xyz[b1 + 2] * u,
        )
    }

    private fun gyroDeltaInto(tUs: Float, out: V3M) {
        if (gyroN < 2 || tUs < gyroT[0] || tUs >= gyroT[gyroN - 1]) {
            out.set(0f, 0f, 0f)
            return
        }
        val lo = gyroCursor
        val hi = lo + 1
        val dtUs = (gyroT[hi] - gyroT[lo]).toFloat()
        if (dtUs <= 0f) {
            out.set(0f, 0f, 0f)
            return
        }
        val b0 = lo * 3
        val b1 = hi * 3
        val scale = MICROS_PER_SECOND / dtUs
        out.set(
            (gyroXyz[b1] - gyroXyz[b0]) * scale,
            (gyroXyz[b1 + 1] - gyroXyz[b0 + 1]) * scale,
            (gyroXyz[b1 + 2] - gyroXyz[b0 + 2]) * scale,
        )
    }

    private companion object {
        const val MICROS_PER_SECOND = 1e6f
    }
}
