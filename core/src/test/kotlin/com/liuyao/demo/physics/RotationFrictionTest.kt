package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * §15 第 3 步：转动与摩擦。
 *
 * 四条：惯量对账、自由旋转守恒、摩擦让滑行停住、镜像对称（T-SYMMETRY 的最小版本）。
 */
class RotationFrictionTest {

    private val p = Params().let { it.copy(geometry = it.geometry.copy(container = ContainerShape.BOX)) } // 这些测的是**平面地板**上的物理，与容器形状无关，显式用盒子

    /** 33 惯量与理论值一致 */
    @Test
    fun `33 惯量 Izz、Ixx 与理论值一致`() {
        val inertia = Inertia(p)
        // 独立按"圆盘减方孔"的闭式解算一遍期望值（用 Double 算，避免与实现同源）
        val m = p.geometry.m.toDouble()
        val r = p.geometry.r.toDouble()
        val a = p.geometry.holeSide.toDouble()
        val h = p.geometry.h.toDouble()
        val area = Math.PI * r * r - a * a
        val r4 = r * r * r * r
        val a4 = a * a * a * a
        val expectedIzz = m * ((Math.PI / 2.0) * r4 - a4 / 6.0) / area
        val expectedIxx = m * (((Math.PI / 4.0) * r4 - a4 / 12.0) / area + h * h / 12.0)
        assertEquals(expectedIzz.toFloat(), inertia.izz, 5e-13f)
        assertEquals(expectedIxx.toFloat(), inertia.ixx, 5e-13f)
    }

    /** 33b 无外力矩时角动量守恒 */
    @Test
    fun `33b 自由旋转时角动量与转动动能守恒`() {
        val inertia = Inertia(p)
        val state = SessionState(listOf(Coin(p = Vec3(0.025f, 0.025f, 0.009f), w = Vec3(5f, 3f, 20f))))
        // 零重力、无接触：只跑 Euler 方程
        val stepper = Stepper(p, Vec3.ZERO, state)
        val coin = state.coins[0]

        val l0 = inertia.angularMomentum(coin.w).length()
        val ke0 = 0.5f * (inertia.ixx * (coin.w.x * coin.w.x + coin.w.y * coin.w.y) + inertia.izz * coin.w.z * coin.w.z)

        repeat(500) { stepper.step() }

        val l1 = inertia.angularMomentum(coin.w).length()
        val ke1 = 0.5f * (inertia.ixx * (coin.w.x * coin.w.x + coin.w.y * coin.w.y) + inertia.izz * coin.w.z * coin.w.z)

        assertTrue(abs(l1 - l0) / l0 < 5e-3f, "角动量漂了：$l0 → $l1")
        assertTrue(abs(ke1 - ke0) / ke0 < 5e-3f, "转动动能漂了：$ke0 → $ke1")
        assertEquals(1f, Inertia.norm(coin.q), 1e-6f, "|q| 必须保持 1")
    }

    /** 33c 摩擦让滑行的铜钱停下，滑行距离与 μ 对得上 */
    @Test
    fun `33c 地面摩擦使滑行铜钱停下，距离接近 v²-2μg`() {
        val v0 = 0.2f
        val state = SessionState(listOf(Coin(p = Vec3(0.02f, 0.025f, p.geometry.h / 2f), v = Vec3(v0, 0f, 0f))))
        val stepper = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), state)
        val coin = state.coins[0]
        val x0 = coin.p.x

        repeat(4096) { stepper.step() }

        val travelled = coin.p.x - x0
        val expected = v0 * v0 / (2f * p.material.muCW * Engine.GRAVITY)
        assertTrue(abs(coin.v.x) < 0.02f, "还滑着：v=${coin.v.x}")
        assertEquals(expected, travelled, expected * 0.15f, "滑行距离与 v²/(2μg) 差太多")
        assertTrue(coin.p.x < p.geometry.lx - p.geometry.r, "撞到墙了，测试前提不成立")
    }

    /** 33d 镜像对称：左右对称的初态跑出左右对称的轨迹 */
    @Test
    fun `33d 镜像初态跑出镜像轨迹`() {
        val tilt = 0.3f
        val a = SessionState(listOf(Coin(
            p = Vec3(p.geometry.lx / 2f - 0.008f, p.geometry.ly / 2f, p.geometry.h / 2f + 0.004f),
            q = quatAxisAngle(Vec3(0f, 1f, 0f), tilt),
            v = Vec3(0.1f, 0f, 0f),
        )))
        val b = SessionState(listOf(Coin(
            p = Vec3(p.geometry.lx / 2f + 0.008f, p.geometry.ly / 2f, p.geometry.h / 2f + 0.004f),
            q = quatAxisAngle(Vec3(0f, 1f, 0f), -tilt),
            v = Vec3(-0.1f, 0f, 0f),
        )))

        val sa = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), a)
        val sb = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), b)
        repeat(600) { sa.step(); sb.step() }

        val ca = a.coins[0]
        val cb = b.coins[0]
        // **容差不能是 1e-5。** 这是混沌系统：600 步 ≈ 8.8 个 Lyapunov 时间
        // （λ ≈ 30 /s，dt = 1/2048），放大倍率 e^8.8 ≈ 6600，
        // 所以 1e-9 的浮点不对称会长到 ~6e-6。实测 1.46e-5。
        // 这条检验的是"镜像对称在结构上成立"，不是"逐位重合"——后者在混沌里不可能。
        assertEquals(p.geometry.lx, ca.p.x + cb.p.x, 1e-4f, "x 不镜像")
        assertEquals(ca.p.y, cb.p.y, 1e-5f)
        assertEquals(ca.p.z, cb.p.z, 1e-5f)
        assertEquals(1f, Inertia.norm(ca.q), 1e-6f)
        assertEquals(1f, Inertia.norm(cb.q), 1e-6f)
    }
}
