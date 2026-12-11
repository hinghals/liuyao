package com.liuyao.demo.physics

/**
 * 边收边喂的运动源：只保留已经收到的样本，用和 [CapturedMotion] **完全一样**的插值。
 *
 * 只允许推进到"两个流都还有数据"的时间点（`min(最后一条 accel, 最后一条 gyro)`），
 * 这样每一步的插值区间都和离线一致，结果才逐位相同。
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
        val tUs = step * params.solver.dt * MICROS_PER_SECOND
        val f = lerp(accelT, accelXyz, accelN, tUs)
        val omega = lerp(gyroT, gyroXyz, gyroN, tUs)
        val dOmega = gyroDelta(tUs)

        val n = f.length()
        val clamped = if (n > params.limits.fMax) {
            saturated = true
            f * (params.limits.fMax / n)
        } else {
            f
        }
        return Motion(clamped, omega, dOmega)
    }

    /** 与 [CapturedMotion] 同一套插值：线性、端点夹住。 */
    private fun lerp(t: IntArray, xyz: FloatArray, count: Int, tUs: Float): Vec3 {
        if (count == 0) return Vec3.ZERO
        if (count == 1) return sample(xyz, 0)
        if (tUs <= t[0]) return sample(xyz, 0)
        if (tUs >= t[count - 1]) return sample(xyz, count - 1)

        var lo = 0
        var hi = count - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (t[mid] <= tUs) lo = mid else hi = mid
        }
        val t0 = t[lo].toFloat()
        val t1 = t[hi].toFloat()
        val u = (tUs - t0) / (t1 - t0)
        return sample(xyz, lo) * (1f - u) + sample(xyz, hi) * u
    }

    private fun sample(xyz: FloatArray, i: Int): Vec3 =
        Vec3(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2])

    private fun gyroDelta(tUs: Float): Vec3 {
        if (gyroN < 2) return Vec3.ZERO
        if (tUs < gyroT[0] || tUs >= gyroT[gyroN - 1]) return Vec3.ZERO

        var lo = 0
        var hi = gyroN - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) / 2
            if (gyroT[mid] <= tUs) lo = mid else hi = mid
        }
        val dtUs = (gyroT[hi] - gyroT[lo]).toFloat()
        if (dtUs <= 0f) return Vec3.ZERO
        return (sample(gyroXyz, hi) - sample(gyroXyz, lo)) * (MICROS_PER_SECOND / dtUs)
    }

    private companion object {
        const val MICROS_PER_SECOND = 1e6f
    }
}
