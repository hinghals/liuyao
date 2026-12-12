package com.liuyao.demo.physics

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 接触生成（规范 §5.4）。
 *
 * 顺序固定：**墙（平面索引 → 币索引 → 点索引）→ 币币（i<j）**。
 * 顺序变了结果就变，这是 Θ 的一部分（§5.6）。
 *
 * 性能：接触写进 [ContactPool]，不 new；墙面的法向与切向基**常量预计算**，每步不再算。
 */
internal class ContactGenerator(private val params: Params) {

    private companion object {
        /** 面接触判据：体轴与墙面法向的夹角小于约 26° 时按面贴面处理。 */
        const val FACE_CONTACT_MIN_COS = 0.9f

        /** 三点流形的半径比例：0.7r 避开币缘，又能形成足够力臂抵抗倾斜。 */
        const val MANIFOLD_RADIUS_RATIO = 0.7f

        /** 两币轴向近平行的判据。 */
        const val PARALLEL_MIN_COS = 0.999f

        /** 轴线与平面法向近垂直（线接触）的判据。 */
        const val LINE_CONTACT_EPS = 1e-4f

        /** 几何退化的判零阈值（轴长、距离）。 */
        const val EPS_LENGTH = 1e-6f

        /** 线段最近点公式的分母判零阈值。 */
        const val EPS_DENOMINATOR = 1e-12f

        /**
         * 三点流形在体坐标 xy 面上的三个方位角（度）。
         *
         * **这个集合在 θ ↦ −θ 下不封闭**（`{90,210,330}` 取负得 `{270,150,30}`），
         * 而读面用的对称变换（体坐标系里绕水平直径转 π）正是 θ ↦ −θ。
         * 所以理论上改用 `{0,120,240}` 更对称——**但实测无差别**（SymmetryTest，
         * 120 条真机轨迹：63.3% → 59.2%，在噪声内），说明瓶颈不在这里，
         * 而在**顺序冲量的处理次序**（K=8 次迭代，换序即换解）。
         * 既然换角度不改结果还改黄金值，就保持原样，把原因记在这里。见 §24。
         */
        val MANIFOLD_ANGLES_RAD = doubleArrayOf(90.0, 210.0, 330.0).map { Math.toRadians(it).toFloat() }
    }

    /**
     * 六个内表面。法向指向腔内，`d` 满足面上每点 `dot(n, x) = d`；
     * 切向基对每面是常量，构造时算一次。
     */
    private class Plane(val n: Vec3, val d: Float, val t1: Vec3, val t2: Vec3)

    private val planes: List<Plane> = listOf(
        plane(Vec3(0f, 0f, 1f), 0f),
        plane(Vec3(0f, 0f, -1f), -params.geometry.lz),
        plane(Vec3(1f, 0f, 0f), 0f),
        plane(Vec3(-1f, 0f, 0f), -params.geometry.lx),
        plane(Vec3(0f, 1f, 0f), 0f),
        plane(Vec3(0f, -1f, 0f), -params.geometry.ly),
    )

    private fun plane(n: Vec3, d: Float): Plane {
        val (t1, t2) = tangentBasis(n)
        return Plane(n, d, t1, t2)
    }

    /** 把这一帧的接触写进 [pool]（先 clear）。 */
    fun generate(state: SessionState, pool: ContactPool) {
        pool.clear()
        for (plane in planes) {
            for (coin in state.coins) wallContacts(plane, coin, pool)
        }
        for (i in state.coins.indices) {
            for (j in i + 1 until state.coins.size) {
                coinContact(state.coins[i], state.coins[j], pool)
            }
        }
    }

    // ---------------------------------------------------------------- 墙

    /**
     * 一面墙与一枚币的接触。
     *
     * **面接触用三点流形**（Θ 第 14 条）：平躺的铜钱底面是一整片，只给一个面心点的话，
     * 侧向力与摩擦构成力偶、没有反力矩，币会被"撬"着走。
     */
    private fun wallContacts(plane: Plane, coin: Coin, pool: ContactPool) {
        val support = support(coin, -plane.n)
        val firstGap = (plane.n dot support) - plane.d
        if (firstGap >= params.solver.margin) return

        val u = rotateInv(coin.q, -plane.n)
        val faceContact = abs(u.z) > FACE_CONTACT_MIN_COS

        if (!faceContact) {
            pool.next().setup(
                a = coin, b = null, n = plane.n, rA = support - coin.p, rB = Vec3.ZERO,
                gap = firstGap, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = plane.t1, t2 = plane.t2,
            )
            return
        }

        val sign = if (u.z >= 0f) 1f else -1f
        val faceCenter = coin.p + rotate(coin.q, Vec3(0f, 0f, sign * 0.5f * params.geometry.h))
        val e1 = rotate(coin.q, Vec3(1f, 0f, 0f)) * (MANIFOLD_RADIUS_RATIO * params.geometry.r)
        val e2 = rotate(coin.q, Vec3(0f, 1f, 0f)) * (MANIFOLD_RADIUS_RATIO * params.geometry.r)

        var emitted = 0
        for (angle in MANIFOLD_ANGLES_RAD) {
            val point = faceCenter + e1 * cos(angle) + e2 * sin(angle)
            val gap = (plane.n dot point) - plane.d
            if (gap >= params.solver.margin) continue
            pool.next().setup(
                a = coin, b = null, n = plane.n, rA = point - coin.p, rB = Vec3.ZERO,
                gap = gap, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = plane.t1, t2 = plane.t2,
            )
            emitted++
        }

        // 面点全在 margin 外、但币缘已经贴上了：必须退回入口算出的币缘支撑点。
        // 否则倾斜 7°–26° 的币会"一枚接触都不产生"——币缘可以陷进墙里 2.5 mm 才被接住。
        if (emitted == 0) {
            pool.next().setup(
                a = coin, b = null, n = plane.n, rA = support - coin.p, rB = Vec3.ZERO,
                gap = firstGap, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = plane.t1, t2 = plane.t2,
            )
        }
    }

    private fun support(coin: Coin, dirWorld: Vec3): Vec3 {
        val u = rotateInv(coin.q, dirWorld)
        val uxy = sqrt(u.x * u.x + u.y * u.y)
        // 圆柱侧面贴平面时是**线接触**，支撑点沿接触线不唯一。取轴线中点，
        // 否则按 u.z 的符号固定选 ±h/2 会让法向冲量凭空带上 h/2 的力臂
        // （平放币贴侧墙时最明显，u.z 在 0 附近翻转还会让接触点跳 1.5 mm）。
        val z = when {
            kotlin.math.abs(u.z) < LINE_CONTACT_EPS -> 0f
            u.z >= 0f -> 0.5f * params.geometry.h
            else -> -0.5f * params.geometry.h
        }
        val local = if (uxy > EPS_LENGTH) {
            Vec3(params.geometry.r * u.x / uxy, params.geometry.r * u.y / uxy, z)
        } else {
            Vec3(0f, 0f, z)
        }
        return coin.p + rotate(coin.q, local)
    }

    // ---------------------------------------------------------------- 币币

    /**
     * 币币接触（**规范缺口 R2**）：§5.4 只写了"圆柱 vs 平面"。
     *
     * 中轴当线段、半径 r 的胶囊近似。两轴平行时最近点不唯一，**必须取中点**——
     * 取端点会让接触点偏离质心 h/2，法向冲量凭空产生力矩。
     */
    private fun coinContact(a: Coin, b: Coin, pool: ContactPool) {
        // 先把"面对面"这一支分出来：胶囊模型在两轴平行且近乎重合时，
        // 中轴最近距离 ≈ 0，会算出 gap = −2r（−25 mm）的假穿透——
        // 平放叠放恰恰是最常见的姿态，求解器会因此每步注入 ~10g 的挤压。
        val axisA = rotate(a.q, Vec3(0f, 0f, 1f))
        val axisB = rotate(b.q, Vec3(0f, 0f, 1f))
        if (abs(axisA dot axisB) > PARALLEL_MIN_COS) {
            val d = b.p - a.p
            val axial = d dot axisA
            val lateral = (d - axisA * axial).length()
            // 侧面投影重叠 → 两枚面对面，间隙按轴向算
            if (lateral < 2f * params.geometry.r - params.solver.slop) {
                val gap = abs(axial) - params.geometry.h
                if (gap >= params.solver.margin) return
                val sign = if (axial >= 0f) 1f else -1f
                val n = axisA * -sign
                val faceA = a.p + axisA * (sign * 0.5f * params.geometry.h)
                val faceB = b.p - axisA * (sign * 0.5f * params.geometry.h)
                val point = (faceA + faceB) * 0.5f
                val (t1, t2) = tangentBasis(n)
                pool.next().setup(
                    a = a, b = b, n = n, rA = point - a.p, rB = point - b.p,
                    gap = gap,
                    restitution = params.material.eCC, friction = params.material.muCC,
                    t1 = t1, t2 = t2,
                )
                return
            }
        }

        val halfA = rotate(a.q, Vec3(0f, 0f, 0.5f * params.geometry.h))
        val halfB = rotate(b.q, Vec3(0f, 0f, 0.5f * params.geometry.h))
        val (pa, pb) = closestPoints(a.p - halfA, a.p + halfA, b.p - halfB, b.p + halfB)
        val delta = pa - pb
        val dist = delta.length()
        val diameter = 2f * params.geometry.r
        if (dist >= diameter + params.solver.margin) return

        val n = if (dist > EPS_LENGTH) delta * (1f / dist) else Vec3(0f, 0f, 1f)
        val point = (pa + pb) * 0.5f
        val (t1, t2) = tangentBasis(n)
        pool.next().setup(
            a = a, b = b, n = n, rA = point - a.p, rB = point - b.p,
            gap = dist - diameter,
            restitution = params.material.eCC, friction = params.material.muCC,
            t1 = t1, t2 = t2,
        )
    }

    /** 两线段最近点（Ericson, Real-Time Collision Detection, 5.1.9）。 */
    private fun closestPoints(p1: Vec3, q1: Vec3, p2: Vec3, q2: Vec3): Pair<Vec3, Vec3> {
        val d1 = q1 - p1
        val d2 = q2 - p2
        val r = p1 - p2
        val a = d1 dot d1
        val e = d2 dot d2
        val f = d2 dot r
        val c = d1 dot r
        val b = d1 dot d2
        val denom = a * e - b * b

        var s = if (denom > EPS_DENOMINATOR) ((b * f - c * e) / denom).coerceIn(0f, 1f) else 0.5f
        var t = (b * s + f) / e
        if (t < 0f) {
            t = 0f
            s = (-c / a).coerceIn(0f, 1f)
        } else if (t > 1f) {
            t = 1f
            s = ((b - c) / a).coerceIn(0f, 1f)
        }
        return (p1 + d1 * s) to (p2 + d2 * t)
    }

    private fun tangentBasis(n: Vec3): Pair<Vec3, Vec3> {
        val helper = if (abs(n.x) < 0.9f) Vec3(1f, 0f, 0f) else Vec3(0f, 1f, 0f)
        val t1 = (n cross helper).let { it * (1f / it.length()) }
        return t1 to (n cross t1)
    }
}
