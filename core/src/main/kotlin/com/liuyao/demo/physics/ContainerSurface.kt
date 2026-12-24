package com.liuyao.demo.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * **容器内表面**（v2.11，规范 §33）：`BOX` 用平面，`SHELL` 用抛物面穹顶，`SPHERE` 用球。
 *
 * ## 为什么最终选球
 *
 * 容器固定在手机上，重力在容器系里表现为比力 `f`。实测 `f` 与容器 +z 的夹角是
 * **137°–178°**——手机是斜着拿的。盒子和龟壳都有主轴，所以"哪一面是底"取决于手机怎么拿：
 * **同一个人换个手势，物理就变了。** 对一个占卜仪器这是硬伤。
 *
 * 球在 `SO(3)` 下不变，所以容器的几何与重力方向的相对关系**与手机姿态无关**。
 *
 * ## 球为什么也不容易"立着"
 *
 * 球面法向恒为径向 ⟹ 币的平面脸只能**点接触**，没有支撑多边形。
 * 币平放在球底时切平面必须垂直径向（竖直），所以**币被强制水平**；倾斜就抬高重心 ⟹ 稳定。
 * 赤道处曲面虽然竖直，但径向水平，法向撑不住重力 ⟹ 站不住。
 *
 * ## 龟壳的两重保险（保留）
 *
 * `SHELL` 的 `R(z) = R0·√(1−z/lz)` 在 `z=0` 处就有斜率 `−R0/(2lz) ≠ 0`，
 * 整个穹顶没有竖直切线；而且是曲面，只能点接触。
 */
internal class ContainerSurface(private val params: Params) {

    private val shape = params.geometry.container
    private val r0 = 0.5f * params.geometry.lx
    private val lz = params.geometry.lz
    private val cx = 0.5f * params.geometry.lx
    private val cy = 0.5f * params.geometry.ly
    private val cz = 0.5f * params.geometry.lz
    private val sphereR = 0.5f * minOf(params.geometry.lx, params.geometry.ly, params.geometry.lz)
    private val rotated = V3M()

    /** 18 个采样点的体坐标；只算一次，后续每币每步只做旋转与距离判定。 */
    private val sampleX = FloatArray(18)
    private val sampleY = FloatArray(18)
    private val sampleZ = FloatArray(18)

    init {
        val stepAngle = PI.toFloat() / 4f
        val hh = 0.5f * params.geometry.h
        val r = params.geometry.r
        for (side in 0..1) {
            val off = if (side == 0) -hh else hh
            val base = side * 9
            sampleX[base] = 0f
            sampleY[base] = 0f
            sampleZ[base] = off
            for (k in 0 until 8) {
                val angle = k * stepAngle
                sampleX[base + 1 + k] = r * cos(angle)
                sampleY[base + 1 + k] = r * sin(angle)
                sampleZ[base + 1 + k] = off
            }
        }
    }

    /** 抛物面半径（仅 SHELL 用）。 */
    fun radius(z: Float): Float {
        val t = (1f - z.coerceIn(0f, lz) / lz).coerceAtLeast(0f)
        return r0 * sqrt(t)
    }

    /** `R'(z)`，恒为负（仅 SHELL 用）。 */
    fun radiusSlope(z: Float): Float {
        val t = (1f - z.coerceIn(0f, lz) / lz).coerceAtLeast(1e-4f)
        return -r0 / (2f * lz * sqrt(t))
    }

    /** 有符号距离（一阶近似）：正值在腔内。`(x, y, z)` 是容器系坐标。 */
    fun gap(x: Float, y: Float, z: Float): Float = when (shape) {
        ContainerShape.SPHERE -> {
            val dx = x - cx; val dy = y - cy; val dz = z - cz
            sphereR - sqrt(dx * dx + dy * dy + dz * dz)
        }
        else -> {
            val dz = radiusSlope(z)
            (radius(z) - sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))) / sqrt(1f + dz * dz)
        }
    }

    /** 内法向。球：径向朝内；穹顶：`(−ρ̂ + R'·ẑ)/√(1+R'²)`，竖直分量向下。 */
    fun normal(x: Float, y: Float, z: Float): Vec3 = when (shape) {
        ContainerShape.SPHERE -> {
            val dx = x - cx; val dy = y - cy; val dz = z - cz
            val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-6f)
            Vec3(-dx / l, -dy / l, -dz / l)
        }
        else -> {
            val dz = radiusSlope(z)
            val ux = x - cx; val uy = y - cy
            val rp = sqrt(ux * ux + uy * uy).coerceAtLeast(1e-6f)
            val inv = 1f / sqrt(1f + dz * dz)
            Vec3(-(ux / rp) * inv, -(uy / rp) * inv, dz * inv)
        }
    }

    /**
     * 币与曲面的接触。币表面取 **8 个缘角 × 两个面 + 两个面心 = 18 点**找最深。
     *
     * 误差上界 `r(1−cos(π/8)) = 0.85 mm`，比 `margin` 小一个量级。
     */
    fun contacts(coin: Coin, pool: ContactPool) {
        val margin = params.solver.margin
        val hh = 0.5f * params.geometry.h
        val r = params.geometry.r
        var best = Float.MAX_VALUE
        var bx = 0f
        var by = 0f
        var bz = 0f

        // 18 点扫描是每步每币必经的最热路径。直接标量旋转 + 复用槽位，顺序不变。
        for (i in 0 until 18) {
            rotated.setRotate(coin.q, sampleX[i], sampleY[i], sampleZ[i])
            val wx = coin.p.x + rotated.x
            val wy = coin.p.y + rotated.y
            val wz = coin.p.z + rotated.z
            val g = gap(wx, wy, wz)
            if (g < best) { best = g; bx = wx; by = wy; bz = wz }
        }
        if (best >= margin) return

        val n = normal(bx, by, bz)
        val (t1, t2) = tangentBasis(n)
        val support = Vec3(bx, by, bz)
        val u = rotateInv(coin.q, n)

        // 脸朝法向：三点流形（撑住贴面的姿态）；否则单点。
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
            val g = gap(point.x, point.y, point.z)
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
