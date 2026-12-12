package com.liuyao.demo.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * **龟壳穹顶**（v2.10，规范 §32）：平底之上的抛物面 `ρ = R(z) = R0·√(1 − z/lz)`。
 *
 * 为什么换成这个形状：长方体的四面竖墙是**平的**，币立着把脸贴上去是**面接触**，
 * 三点流形给出内切半径 5.2 mm 的支撑多边形，质心偏 5 mm 都还站得住——
 * 实测 12% 的币最后立着，而现实中这是不可能的（平地上立在边上是刀锋平衡）。
 *
 * 抛物面有两重保险：
 * 1. **没有竖直切线**。`R'(z) = −R0/(2·lz·√(1−z/lz))`，在 `z=0` 处就是 `−R0/(2lz) ≠ 0`，
 *    所以整个穹顶的内法向竖直分量 `R'/√(1+R'²)` **恒为负（向下）**，币压在穹顶上会被推下去。
 * 2. **曲面只能点接触**。币的平面脸不可能和曲面重合，只在一个点上相切，
 *    形不成支撑多边形，质心偏一点就倒。
 *
 * 坐标：容器系，轴心在 `(lx/2, ly/2)`，底面 `z = 0`，顶点 `z = lz`。
 */
internal class DomeSurface(private val params: Params) {

    private val r0 = 0.5f * params.geometry.lx
    private val lz = params.geometry.lz
    private val cx = 0.5f * params.geometry.lx
    private val cy = 0.5f * params.geometry.ly

    /** 抛物面半径。 */
    fun radius(z: Float): Float {
        val t = (1f - z.coerceIn(0f, lz) / lz).coerceAtLeast(0f)
        return r0 * sqrt(t)
    }

    /** `R'(z)`，恒为负。 */
    fun radiusSlope(z: Float): Float {
        val t = (1f - z.coerceIn(0f, lz) / lz).coerceAtLeast(1e-4f)
        return -r0 / (2f * lz * sqrt(t))
    }

    /** 有符号距离（一阶近似）：正值在腔内。`(x, y)` 是相对轴心的坐标。 */
    fun gap(x: Float, y: Float, z: Float): Float {
        val dz = radiusSlope(z)
        return (radius(z) - sqrt(x * x + y * y)) / sqrt(1f + dz * dz)
    }

    /** 内法向 `(−ρ̂ + R'·ẑ)/√(1+R'²)`；`R' < 0` ⟹ 竖直分量向下。 */
    fun normal(x: Float, y: Float, z: Float): Vec3 {
        val dz = radiusSlope(z)
        val rp = sqrt(x * x + y * y).coerceAtLeast(1e-6f)
        val inv = 1f / sqrt(1f + dz * dz)
        return Vec3(-(x / rp) * inv, -(y / rp) * inv, dz * inv)
    }

    /**
     * 币与穹顶的接触。币表面取 **8 个缘角 × 两个面 + 两个面心 = 18 点**找最深。
     *
     * 为什么不解析求最近点：圆柱 vs 抛物面要解四次方程。18 个采样点的误差上界是
     * `r(1−cos(π/8)) = 0.85 mm`，比 `margin` 小一个量级，够用。
     */
    fun contacts(coin: Coin, pool: ContactPool) {
        val margin = params.solver.margin
        val hh = 0.5f * params.geometry.h
        val r = params.geometry.r
        var best = Float.MAX_VALUE
        var bx = 0f
        var by = 0f
        var bz = 0f

        for (side in 0..1) {
            val off = if (side == 0) -hh else hh
            val fc = coin.p + rotate(coin.q, Vec3(0f, 0f, off))
            val g0 = gap(fc.x - cx, fc.y - cy, fc.z)
            if (g0 < best) { best = g0; bx = fc.x; by = fc.y; bz = fc.z }
            for (k in 0 until 8) {
                val a = k * (PI.toFloat() / 4f)
                val w = coin.p + rotate(coin.q, Vec3(r * cos(a), r * sin(a), off))
                val g = gap(w.x - cx, w.y - cy, w.z)
                if (g < best) { best = g; bx = w.x; by = w.y; bz = w.z }
            }
        }
        if (best >= margin) return

        val n = normal(bx - cx, by - cy, bz)
        val (t1, t2) = tangentBasis(n)
        val support = Vec3(bx, by, bz)
        val u = rotateInv(coin.q, n)

        // 脸朝法向：三点流形（撑住平躺的姿态）；否则单点。
        if (abs(u.z) <= FACE_CONTACT_MIN_COS) {
            pool.next().setup(
                a = coin, b = null, n = n, rA = support - coin.p, rB = Vec3.ZERO,
                gap = best, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = t1, t2 = t2,
            )
            return
        }
        val sign = if (u.z >= 0f) 1f else -1f
        val faceCenter = coin.p + rotate(coin.q, Vec3(0f, 0f, sign * hh))
        val e1 = rotate(coin.q, Vec3(1f, 0f, 0f)) * (MANIFOLD_RADIUS_RATIO * r)
        val e2 = rotate(coin.q, Vec3(0f, 1f, 0f)) * (MANIFOLD_RADIUS_RATIO * r)
        var emitted = 0
        for (angle in MANIFOLD_ANGLES_RAD) {
            val point = faceCenter + e1 * cos(angle) + e2 * sin(angle)
            val g = gap(point.x - cx, point.y - cy, point.z)
            if (g >= margin) continue
            pool.next().setup(
                a = coin, b = null, n = n, rA = point - coin.p, rB = Vec3.ZERO,
                gap = g, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = t1, t2 = t2,
            )
            emitted++
        }
        if (emitted == 0) {
            pool.next().setup(
                a = coin, b = null, n = n, rA = support - coin.p, rB = Vec3.ZERO,
                gap = best, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = t1, t2 = t2,
            )
        }
    }

    private fun tangentBasis(n: Vec3): Pair<Vec3, Vec3> {
        val helper = if (abs(n.x) < 0.9f) Vec3(1f, 0f, 0f) else Vec3(0f, 1f, 0f)
        val t1 = (n cross helper).let { it * (1f / it.length()) }
        return t1 to (n cross t1)
    }
}
