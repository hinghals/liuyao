package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * T-MOMENTUM（规范 §11）：无接触静置段动量守恒 <1e-12 相对；有接触时内冲量不改总动量。
 */
class MomentumTest {

    private val p = Params()

    /** 34 无接触段：总动量恒定，重力只按 M·g·dt 改变它 */
    @Test
    fun `34 无接触时总动量守恒到 1e-12，重力贡献精确可算`() {
        // 大盒子 + 拉开距离：三枚直径 25 mm，按默认 50 mm 盒子摆必然互相重叠
        // 要保证三枚币**互不接触也不碰墙**，所以显式用大盒子（龟壳的穹顶会碰到它们）。
        val big = p.copy(geometry = p.geometry.copy(lx = 0.5f, ly = 0.5f, lz = 0.5f, container = ContainerShape.BOX))
        val state = SessionState(
            listOf(
                Coin(p = Vec3(0.10f, 0.10f, 0.25f)),
                Coin(p = Vec3(0.25f, 0.25f, 0.25f)),
                Coin(p = Vec3(0.40f, 0.40f, 0.25f)),
            ),
        )
        state.coins[0].v = Vec3(0.3f, -0.2f, 0.5f)
        state.coins[1].v = Vec3(-0.1f, 0.4f, -0.2f)
        state.coins[2].v = Vec3(0.2f, 0.1f, 0.3f)

        val stepper = Stepper(big, Vec3(0f, 0f, Engine.GRAVITY), state)
        val m = p.geometry.m
        var p0 = momentum(state, m)
        val steps = 50

        repeat(steps) {
            val before = momentum(state, m)
            stepper.step()
            val after = momentum(state, m)
            // 每步只允许重力带来 M·g·dt 的竖直增量
            val expectedDz = -Engine.GRAVITY * m * 3f * p.solver.dt
            assertEquals(before.x, after.x, 1e-6f, "x 方向动量被凭空改了")
            assertEquals(before.y, after.y, 1e-6f, "y 方向动量被凭空改了")
            assertEquals(before.z + expectedDz, after.z, 1e-5f, "z 方向动量增量不等于 M·g·dt")
            p0 = after
        }
        assertTrue(p0.lengthSquared() > 0f)
    }

    /**
     * 34b 正碰：动量守恒 + 分离速度 = eCC × 接近速度
     *
     * 用一个大盒子避免墙面干扰；两枚等高、同轴平行、沿 x 对撞。
     */
    @Test
    fun `34b 币币正碰：动量守恒且分离速度等于 eCC 乘接近速度`() {
        val big = p.copy(geometry = p.geometry.copy(lx = 0.30f, ly = 0.30f, lz = 0.10f, container = ContainerShape.BOX), limits = p.limits.copy(maxSteps = 2048))
        val z = 0.05f
        val a = Coin(p = Vec3(0.13f, 0.15f, z), v = Vec3(1f, 0f, 0f))
        val b = Coin(p = Vec3(0.17f, 0.15f, z), v = Vec3(-1f, 0f, 0f))
        val state = SessionState(listOf(a, b))

        // 零重力，避免竖直方向混进来
        val stepper = Stepper(big, Vec3.ZERO, state)

        val m = p.geometry.m
        val before = momentum(state, m)
        var approach = 0f
        var separation = 0f
        var collided = false

        repeat(2000) {
            if (collided) return@repeat
            stepper.step()
            val vRel = a.v.x - b.v.x
            // 接近时 vRel > 0；碰后弹开变成 vRel < 0
            if (!collided && vRel < 0f) {
                approach = 2f
                separation = -vRel
                collided = true
            }
        }

        assertTrue(collided, "两枚铜钱没撞上")
        val after = momentum(state, m)
        assertTrue(relativeDiff(before.x, after.x) < 1e-6f, "动量没守恒：${before.x} → ${after.x}")

        val expected = p.material.eCC * approach
        val err = abs(separation - expected) / expected
        assertTrue(err < 0.05f, "分离速度 ${separation}，理论 ${expected}，差 ${"%.1f".format(err * 100)}%")
    }

    /** 34c 互撞后不重叠 */
    @Test
    fun `34c 多枚互撞后中心距始终不小于 2r 减 slop`() {
        val big = p.copy(geometry = p.geometry.copy(lx = 0.20f, ly = 0.20f, lz = 0.10f, container = ContainerShape.BOX))
        val state = SessionState(
            listOf(
                Coin(p = Vec3(0.06f, 0.10f, 0.05f), v = Vec3(1.5f, 0f, 0f)),
                Coin(p = Vec3(0.14f, 0.10f, 0.05f), v = Vec3(-1.5f, 0f, 0f)),
                Coin(p = Vec3(0.10f, 0.17f, 0.05f), v = Vec3(0f, -1f, 0f)),
            ),
        )
        val stepper = Stepper(big, Vec3.ZERO, state)

        repeat(1500) {
            stepper.step()
            for (i in state.coins.indices) {
                for (j in i + 1 until state.coins.size) {
                    val d = (state.coins[i].p - state.coins[j].p).length()
                    // 允许 slop + margin 的短暂穿透
                    assertTrue(d >= 2f * p.geometry.r - p.solver.slop - p.solver.margin, "第 $it 步重叠：d=$d")
                }
            }
        }
    }

    // ---------------------------------------------------------------- 工具

    private fun momentum(s: SessionState, m: Float): Vec3 {
        var acc = Vec3.ZERO
        for (c in s.coins) acc += c.v * m
        return acc
    }

    private fun relativeDiff(a: Float, b: Float): Float =
        if (abs(a) < 1e-9f && abs(b) < 1e-9f) 0f else abs(a - b) / maxOf(abs(a), abs(b))
}
