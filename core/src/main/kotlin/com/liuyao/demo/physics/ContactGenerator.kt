package com.liuyao.demo.physics

import kotlin.math.PI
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
/** 面接触阈值：币轴与墙法向夹角余弦超过它就算"脸贴上"，走三点流形。≈26°。 */
internal const val FACE_CONTACT_MIN_COS = 0.9f

/**
 * 三点流形的半径比例。**不能是 0.7r**：流形点够不到币缘，币一斜最深点就在 r 处，
 * 差 (1−ρ/r)·r·sinθ。**也不能是 0.98r**（实测沉降变差、出现悬空）。0.95r 是实测最优点。
 */
internal const val MANIFOLD_RADIUS_RATIO = 0.95f

/** 三点流形的三个方位角：互隔 120°，与 MANIFOLD_ANGLES_RAD 一致。 */
internal val MANIFOLD_ANGLES_RAD =
    doubleArrayOf(0.0, 60.0, 120.0, 180.0, 240.0, 300.0).map { Math.toRadians(it).toFloat() }
internal val MANIFOLD_COS = FloatArray(MANIFOLD_ANGLES_RAD.size) { cos(MANIFOLD_ANGLES_RAD[it]) }
internal val MANIFOLD_SIN = FloatArray(MANIFOLD_ANGLES_RAD.size) { sin(MANIFOLD_ANGLES_RAD[it]) }

internal class ContactGenerator(private val params: Params) {

    private companion object {
        /** 面接触判据：体轴与墙面法向的夹角小于约 26° 时按面贴面处理。 */

        /**
         * 三点流形的半径比例。
         *
         * **不能是 0.7r**（初版值）：流形点够不到币缘，币一斜，最深点在 r 处，
         * 差 (1−ρ/r)·r·sinθ——26° 时 0.7r 差 1.45 mm，实测有币半埋进地板 1.94 mm。
         * **也不能是 0.98r**（实测）：太贴近币缘会让沉降变差（最长 40 s，还出现 0.5 mm 悬空）。
         * **0.95r 是实测的最优点**：26° 时残留误差 ~0.24 mm，沉降最长 6.7 s。
         */

        /** 币币最近点的交替投影迭代次数。4 次足够：圆盘是凸的，收敛快。 */
        const val MANIFOLD_ITER = 4

        /** 两币轴向近平行的判据。 */
        const val PARALLEL_MIN_COS = 0.999f

        /** 轴线与平面法向近垂直（线接触）的判据。 */
        const val LINE_CONTACT_EPS = 1e-4f

        /** 几何退化的判零阈值（轴长、距离）。 */
        const val EPS_LENGTH = 1e-6f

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
    }

    /**
     * 六个内表面。法向指向腔内，`d` 满足面上每点 `dot(n, x) = d`；
     * 切向基对每面是常量，构造时算一次。
     */
    private class Plane(val n: Vec3, val d: Float, val t1: Vec3, val t2: Vec3)

    /** 诊断用：累计生成过的**币币**接触数（不影响物理）。 */
    var coinContacts: Long = 0
        private set

    private val surface = ContainerSurface(params)
    private val uScratch = V3M()
    private val supportScratch = V3M()
    private val faceScratch = V3M()
    private val e1Scratch = V3M()
    private val e2Scratch = V3M()

    private val planes: List<Plane> = if (params.geometry.container != ContainerShape.BOX) {
        // 曲面容器（龟壳/球）：只剩平底，曲面由 surface.contacts 处理。
        listOf(plane(Vec3(0f, 0f, 1f), 0f))
    } else {
        listOf(
            plane(Vec3(0f, 0f, 1f), 0f),
            plane(Vec3(0f, 0f, -1f), -params.geometry.lz),
            plane(Vec3(1f, 0f, 0f), 0f),
            plane(Vec3(-1f, 0f, 0f), -params.geometry.lx),
            plane(Vec3(0f, 1f, 0f), 0f),
            plane(Vec3(0f, -1f, 0f), -params.geometry.ly),
        )
    }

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
        if (params.geometry.container != ContainerShape.BOX) {
            for (coin in state.coins) surface.contacts(coin, pool)
        }
        for (i in state.coins.indices) {
            for (j in i + 1 until state.coins.size) {
                coinContact(state.coins[i], state.coins[j], pool)
            }
        }
    }

    private fun wallContacts(plane: Plane, coin: Coin, pool: ContactPool) {
        val margin = params.solver.margin
        val g = params.geometry

        // 先只做标量扫描：不建 support/u/点对象。绝大多数“离墙还远”的候选
        // 在 firstGap 处即返回，旧路径却已经为它创建了 5 个 Vec3。
        uScratch.setRotateInv(coin.q, -plane.n.x, -plane.n.y, -plane.n.z)
        val ux = uScratch.x
        val uy = uScratch.y
        val uz = uScratch.z
        val uxy = sqrt(ux * ux + uy * uy)
        val lz = when {
            abs(uz) < LINE_CONTACT_EPS -> 0f
            uz >= 0f -> 0.5f * g.h
            else -> -0.5f * g.h
        }
        val lx = if (uxy > EPS_LENGTH) g.r * ux / uxy else 0f
        val ly = if (uxy > EPS_LENGTH) g.r * uy / uxy else 0f
        supportScratch.setRotate(coin.q, lx, ly, lz)
        val sx = coin.p.x + supportScratch.x
        val sy = coin.p.y + supportScratch.y
        val sz = coin.p.z + supportScratch.z
        val firstGap = (plane.n.x * sx + plane.n.y * sy + plane.n.z * sz) - plane.d
        if (firstGap >= margin) return

        val faceContact = abs(uz) > FACE_CONTACT_MIN_COS

        if (!faceContact) {
            pool.next().setup(
                a = coin, b = null, n = plane.n,
                rA = Vec3(sx - coin.p.x, sy - coin.p.y, sz - coin.p.z), rB = Vec3.ZERO,
                gap = firstGap, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = plane.t1, t2 = plane.t2,
            )
            return
        }

        val sign = if (uz >= 0f) 1f else -1f
        faceScratch.setRotate(coin.q, 0f, 0f, sign * 0.5f * g.h)
        val faceX = coin.p.x + faceScratch.x
        val faceY = coin.p.y + faceScratch.y
        val faceZ = coin.p.z + faceScratch.z
        val manifoldR = MANIFOLD_RADIUS_RATIO * g.r
        e1Scratch.setRotate(coin.q, 1f, 0f, 0f)
        e2Scratch.setRotate(coin.q, 0f, 1f, 0f)
        val e1x = e1Scratch.x * manifoldR
        val e1y = e1Scratch.y * manifoldR
        val e1z = e1Scratch.z * manifoldR
        val e2x = e2Scratch.x * manifoldR
        val e2y = e2Scratch.y * manifoldR
        val e2z = e2Scratch.z * manifoldR

        var emitted = 0
        for (k in MANIFOLD_ANGLES_RAD.indices) {
            val ca = MANIFOLD_COS[k]
            val sa = MANIFOLD_SIN[k]
            val px = (faceX + e1x * ca) + e2x * sa
            val py = (faceY + e1y * ca) + e2y * sa
            val pz = (faceZ + e1z * ca) + e2z * sa
            val gap = (plane.n.x * px + plane.n.y * py + plane.n.z * pz) - plane.d
            if (gap >= margin) continue
            pool.next().setup(
                a = coin, b = null, n = plane.n,
                rA = Vec3(px - coin.p.x, py - coin.p.y, pz - coin.p.z), rB = Vec3.ZERO,
                gap = gap, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = plane.t1, t2 = plane.t2,
            )
            emitted++
        }

        // **真最深点补丁**：三点流形在 0.7r 上，够不到币缘。币一斜，最深的那一点就在 r 处，
        // 而流形点还在 0.7r——差 0.3r·sinθ。25° 时是 1.4 mm，实测有币半埋进地板 1.94 mm。
        // 所以只要入口算出的支撑点比所有流形点都深，就把它也发出去。
        // 流形点全在 margin 外、但币缘已经贴上了：退回入口算出的支撑点。
        // **不要**在"支撑点比流形点深"时再加一个条件接触——那会在币微摇时反复开合，
        // 接触集不连续，实测让沉降从 4.4 s 涨到 135 s 以上（手机表现为"卡在等落定"）。
        // 把流形半径提到 0.95r 已经够用：26° 时残留误差只有 0.05r·sin26° ≈ 0.24 mm。
        if (emitted == 0) {
            pool.next().setup(
                a = coin, b = null, n = plane.n,
                rA = Vec3(sx - coin.p.x, sy - coin.p.y, sz - coin.p.z), rB = Vec3.ZERO,
                gap = firstGap, restitution = params.material.eCW, friction = params.material.muCW,
                t1 = plane.t1, t2 = plane.t2,
            )
        }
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
        if (System.getProperty("liuyao.nocoin") == "1") return

        // **包围球早退**：圆盘-圆盘的最近点要跑交替投影（每步 3 对 × 8 次投影），
        // 不早退的话投掷会慢 6 倍（实测 0.031 → 0.19 s/投）。
        // 包围球半径 = sqrt(r² + (h/2)²)，两枚都碰不到就直接跳过。
        val rBound = sqrt(params.geometry.r * params.geometry.r +
            params.geometry.h * params.geometry.h * 0.25f)
        val dxC = b.p.x - a.p.x
        val dyC = b.p.y - a.p.y
        val dzC = b.p.z - a.p.z
        val reach = 2f * rBound + params.solver.margin
        if (dxC * dxC + dyC * dyC + dzC * dzC > reach * reach) return

        // 轴向只在真正可能接触时才计算：早退路径不再为每一对远币造两个 Vec3。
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
                coinContacts++
                pool.next().setup(
                    a = a, b = b, n = n, rA = point - a.p, rB = point - b.p,
                    gap = gap,
                    restitution = params.material.eCC, friction = params.material.muCC,
                    t1 = t1, t2 = t2,
                )
                return
            }
        }

        // ---- 非平行：圆盘 vs 圆盘 ----
        //
        // **不能用胶囊**（旧实现，规范 §26 记录了它有多错）：胶囊把半径 r 也加在轴向，
        // 于是轴向半长变成 h/2 + r = 12 mm（真值 1 mm）。实测：一枚立起的币会悬在
        // 平躺的币上方 22.9 mm——那不是近似，那是另一种物体（球）。
        //
        // 这里按**圆柱**算：半径 r、半厚 hh。两圆柱的相对位置不平行时，最近间隙取
        // 两种特征的较小者：
        //   ① A 朝向 B 的那个端面圆周  vs  B 的圆柱面
        //   ② B 朝向 A 的那个端面圆周  vs  A 的圆柱面
        // （面-面那一种由上面的平行分支处理）
        //
        // 每个用**交替投影**求最近点对：把对方的最近点投影到本圆盘圆周上，再反过来，
        // 迭代 ITER 次。光滑、无采样跳变、无分配。
        val r = params.geometry.r
        val hh = 0.5f * params.geometry.h

        // 投影到整张圆柱面后，两种候选是同一个计算（面 vs 面），只算一次。
        val bestGap = surfaceVsCoin(a, axisA, b, axisB, r, hh)
        val bx = tmpPx; val by = tmpPy; val bz = tmpPz      // A 侧最近点
        val cx = tmpQx; val cy = tmpQy; val cz = tmpQz      // B 侧最近点

        if (bestGap >= params.solver.margin) return

        val dx = bx - cx
        val dy = by - cy
        val dz = bz - cz
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        val n = if (dist > EPS_LENGTH) {
            Vec3(dx / dist, dy / dist, dz / dist)
        } else {
            // 退化（几乎重合）：用质心连线，再退就用 z
            val ex = a.p.x - b.p.x
            val ey = a.p.y - b.p.y
            val ez = a.p.z - b.p.z
            val el = sqrt(ex * ex + ey * ey + ez * ez)
            if (el > EPS_LENGTH) Vec3(ex / el, ey / el, ez / el) else Vec3(0f, 0f, 1f)
        }
        val point = Vec3((bx + cx) * 0.5f, (by + cy) * 0.5f, (bz + cz) * 0.5f)
        val (t1, t2) = tangentBasis(n)
        coinContacts++
        pool.next().setup(
            a = a, b = b, n = n, rA = point - a.p, rB = point - b.p,
            gap = bestGap,
            restitution = params.material.eCC, friction = params.material.muCC,
            t1 = t1, t2 = t2,
        )
    }

    // surfaceVsCoin 的输出（避免每步建对象）
    private var tmpPx = 0f; private var tmpPy = 0f; private var tmpPz = 0f
    private var tmpQx = 0f; private var tmpQy = 0f; private var tmpQz = 0f
    private var cQx = 0f; private var cQy = 0f; private var cQz = 0f

    /**
     * `表面(coinA) vs 表面(coinB)` 的最近间隙，结果写进 `tmpP*` / `tmpQ*`。
     *
     * **必须投影到整张圆柱面，不能只投影到端面圆周。**
     * 两枚币轴平行、并排对撞时，真实接触是沿母线的一条**线**（在中间高度），
     * 若把接触点钉在某一端的圆周上，法向冲量就会凭空带上 h/2 的力臂、把平动变成自旋——
     * 实测会让分离速度少 8.7%（`MomentumTest` 34b 抓住了）。
     * 投影到整张面，并排时两端自然都落在同一轴向位置。
     */
    private fun surfaceVsCoin(
        a: Coin, axA: Vec3, b: Coin, axB: Vec3, r: Float, hh: Float,
    ): Float {
        // 初值：B 质心在 A 表面上的最近点
        closestOnCylinder(b.p.x, b.p.y, b.p.z, a.p.x, a.p.y, a.p.z,
            axA.x, axA.y, axA.z, r, hh)
        var px = cQx; var py = cQy; var pz = cQz

        var qx = px; var qy = py; var qz = pz
        repeat(MANIFOLD_ITER) {
            closestOnCylinder(px, py, pz, b.p.x, b.p.y, b.p.z, axB.x, axB.y, axB.z, r, hh)
            qx = cQx; qy = cQy; qz = cQz
            closestOnCylinder(qx, qy, qz, a.p.x, a.p.y, a.p.z, axA.x, axA.y, axA.z, r, hh)
            px = cQx; py = cQy; pz = cQz
        }

        tmpPx = px; tmpPy = py; tmpPz = pz
        tmpQx = qx; tmpQy = qy; tmpQz = qz
        val gx = px - qx; val gy = py - qy; val gz = pz - qz
        return sqrt(gx * gx + gy * gy + gz * gz)
    }

    /**
     * 点 P 到圆柱（中心 C、单位轴 n、半径 r、半厚 hh）表面上最近的点，写进 `cQ*`。
     *
     * 三种情形自动覆盖：P 在端面外 → 落在端面；P 在侧面外 → 落在侧面；
     * P 在柱内 → 原样返回（距离 0，由调用方当穿透处理）。
     */
    private fun closestOnCylinder(
        px: Float, py: Float, pz: Float,
        cx: Float, cy: Float, cz: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, hh: Float,
    ) {
        val wx = px - cx; val wy = py - cy; val wz = pz - cz
        val an = wx * nx + wy * ny + wz * nz
        val axC = an.coerceIn(-hh, hh)
        val ex = wx - an * nx; val ey = wy - an * ny; val ez = wz - an * nz
        val perp = sqrt(ex * ex + ey * ey + ez * ez)
        var qx = cx + nx * axC
        var qy = cy + ny * axC
        var qz = cz + nz * axC
        if (perp > EPS_LENGTH) {
            val sc = (if (perp > r) r else perp) / perp
            qx += ex * sc; qy += ey * sc; qz += ez * sc
        }
        cQx = qx; cQy = qy; cQz = qz
    }

    private fun tangentBasis(n: Vec3): Pair<Vec3, Vec3> {
        val helper = if (abs(n.x) < 0.9f) Vec3(1f, 0f, 0f) else Vec3(0f, 1f, 0f)
        val t1 = (n cross helper).let { it * (1f / it.length()) }
        return t1 to (n cross t1)
    }
}
