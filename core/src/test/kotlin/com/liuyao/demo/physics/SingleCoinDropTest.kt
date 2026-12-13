package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * T-ENERGY（规范 §11）：单币、无转动、只有重力落地。
 *
 * 这是求解器的第一道生死关——规范原文：“单币都过不了 T-ENERGY 的求解器，三币一定错。”
 * 四条断言分别管：不穿透、能量不增、恢复系数对账（<1%）、静止收敛。
 */
class SingleCoinDropTest {

    private val p = Params().let { it.copy(geometry = it.geometry.copy(container = ContainerShape.BOX)) } // 这些测的是**平面地板**上的物理，与容器形状无关，显式用盒子

    /** 32 落地不穿透，状态量始终合法 */
    @Test
    fun `32 落地不穿透，位置与速度始终合法`() {
        val (state, stepper) = drop(0.012f)
        val coin = state.coins[0]
        var deepest = 0f

        repeat(4096) {
            stepper.step()
            deepest = minOf(deepest, coin.p.z - p.geometry.h / 2f)
            assertFalse(coin.p.z.isNaN() || coin.v.z.isNaN(), "出现 NaN")
            assertTrue(coin.p.z <= p.geometry.lz - p.geometry.h / 2f + p.solver.margin, "铜钱跑出盒子：${coin.p.z}")
        }

        assertTrue(deepest >= -p.solver.slop - 1e-5f, "穿透超限：$deepest m（slop=${p.solver.slop}）")
        assertEquals(1f, quatNorm(coin.q), 1e-6f, "|q| 必须保持 1")
    }

    /**
     * 32b 不凭空造能量。
     *
     * 口径说明：这里断言的是"全程任何时刻都不超过初始能量"，而不是"逐步单调不增"。
     * 原因是规范 §5.5 为了 H2 用了连续恢复系数斜坡：静止接触时每步 `vn = g·dt`，
     * 仍会得到 `eEff ≈ e·g·dt/vRef ≈ 0.04` 的微小反弹（约 2e-4 m/s），
     * 于是静止的铜钱会有一点点微跳，能量在小数点后第 9 位上抛。
     * 那是斜坡的已知代价，不是能量爆炸——真正的碰撞耗散由 32c 对账。
     */
    @Test
    fun `32b 全程能量不超过初始值`() {
        val (state, stepper) = drop(0.012f)
        val e0 = energy(state)

        repeat(4096) {
            stepper.step()
            val e = energy(state)
            assertTrue(e <= e0 + 1e-12, "能量超过初始值：初始 $e0，现在 $e")
        }
    }

    /** 32c 恢复系数对账：反弹速度与理论值差 < 1% */
    @Test
    fun `32c 反弹速度等于 e 乘撞击速度，误差小于百分之一`() {
        val (state, stepper) = drop(0.012f)
        val coin = state.coins[0]
        var vnIn = 0f
        var vnOut = 0f
        var bounced = false

        repeat(2048) {
            if (bounced) return@repeat
            val before = coin.v.z
            stepper.step()
            if (before < 0f && coin.v.z > 0f) {
                // 接触发生在重力之后，所以撞击速度要把这一步的 g·dt 算进去
                vnIn = -(before - Engine.GRAVITY * p.solver.dt)
                vnOut = coin.v.z
                bounced = true
            }
        }

        assertTrue(bounced, "4096 步内没发生反弹，物理不对")
        val expected = p.material.eCW * vnIn
        val err = abs(vnOut - expected) / expected
        assertTrue(err < 0.01f, "恢复系数对账误差 ${"%.3f".format(err * 100)}%：实测 $vnOut，理论 $expected")
    }

    /** 32d 静止收敛 */
    @Test
    fun `32d 若干次反弹后停在盒底`() {
        val (state, stepper) = drop(0.012f)
        val coin = state.coins[0]

        repeat(6144) { stepper.step() }

        assertTrue(abs(coin.v.z) < p.settle.epsV, "最后还在动：v=${coin.v.z}")
        assertEquals(p.geometry.h / 2f, coin.p.z, 2e-3f, "没有停在盒底：z=${coin.p.z}")
    }

    // ---------------------------------------------------------------- 夹具

    private fun drop(height: Float): Pair<SessionState, Stepper> {
        val state = SessionState.singleCoinAt(p.geometry.h / 2f + height)
        return state to Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), state)
    }

    private fun energy(s: SessionState): Double = s.coins.sumOf { c ->
        0.5 * p.geometry.m * c.v.lengthSquared().toDouble() + p.geometry.m * Engine.GRAVITY * c.p.z
    }

    private fun quatNorm(q: Quat): Float =
        kotlin.math.sqrt(q.w * q.w + q.x * q.x + q.y * q.y + q.z * q.z)
}
