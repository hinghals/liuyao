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

    fun integrate(state: SessionState, dt: Float, motion: Motion) {
        for (coin in state.coins) {
            coin.p += coin.v * dt
            coin.w += inertia.angularAccelBody(coin, motion.omega, motion.dOmega) * dt

            val angle = coin.w.length() * dt
            if (angle > MIN_SPIN_RAD) {
                val axis = coin.w * (1f / coin.w.length())
                val half = 0.5f * angle
                val s = sin(half)
                val dq = Quat(cos(half), axis.x * s, axis.y * s, axis.z * s)
                coin.q = (coin.q * dq).normalized()
            }
        }
    }

    /** 四元数乘法：`a ⊗ b`。 */
    private operator fun Quat.times(o: Quat): Quat = Quat(
        w * o.w - x * o.x - y * o.y - z * o.z,
        w * o.x + x * o.w + y * o.z - z * o.y,
        w * o.y - x * o.z + y * o.w + z * o.x,
        w * o.z + x * o.y - y * o.x + z * o.w,
    )
}
