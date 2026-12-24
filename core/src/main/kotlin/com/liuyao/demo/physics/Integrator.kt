package com.liuyao.demo.physics

import kotlin.math.cos
import kotlin.math.sin

/**
 * 积分（规范 §5.3 / §5.3b）：位置 + 姿态。
 *
 * 半隐式 Euler：先更新速度（在 [ImpulseSolver] 与重力里完成），再推位置；
 * 姿态用 `q ← normalize(q ⊗ exp(½ ω dt))`。
 */
internal class Integrator(private val params: Params) {

    private companion object {
        /** 角速度小到这个量级就不必更新姿态。 */
        const val MIN_SPIN_RAD = 1e-9f
    }

    private val inertia = Inertia(params)
    private val angular = V3M()

    fun integrate(state: SessionState, dt: Float, motion: Motion) {
        for (coin in state.coins) {
            // 全部标量更新：与 Vec3 表达式的运算顺序一致，但不产生中间向量。
            coin.p = Vec3(coin.p.x + coin.vx * dt, coin.p.y + coin.vy * dt, coin.p.z + coin.vz * dt)
            inertia.angularAccelBodyInto(
                coin,
                motion.omegaX, motion.omegaY, motion.omegaZ,
                motion.dOmegaX, motion.dOmegaY, motion.dOmegaZ,
                angular,
            )
            coin.wx += angular.x * dt
            coin.wy += angular.y * dt
            coin.wz += angular.z * dt

            val w2 = coin.wx * coin.wx + coin.wy * coin.wy + coin.wz * coin.wz
            val wLen = kotlin.math.sqrt(w2)
            val angle = wLen * dt
            if (angle > MIN_SPIN_RAD) {
                val invLen = 1f / wLen
                val half = 0.5f * angle
                val s = sin(half)
                val dw = cos(half)
                val dx = coin.wx * invLen * s
                val dy = coin.wy * invLen * s
                val dz = coin.wz * invLen * s
                val q = coin.q
                val nw = q.w * dw - q.x * dx - q.y * dy - q.z * dz
                val nx = q.w * dx + q.x * dw + q.y * dz - q.z * dy
                val ny = q.w * dy - q.x * dz + q.y * dw + q.z * dx
                val nz = q.w * dz + q.x * dy - q.y * dx + q.z * dw
                val n = kotlin.math.sqrt(nw * nw + nx * nx + ny * ny + nz * nz)
                coin.q = if (n <= 0f) Quat.IDENTITY else Quat(nw / n, nx / n, ny / n, nz / n)
            }
        }
    }
}
