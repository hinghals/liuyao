package com.liuyao.demo.physics

import kotlin.math.sqrt

/**
 * 顺序冲量求解（规范 §5.5 / §5.6）：固定 K 次，先法向后摩擦。
 *
 * 三个已知修正都在这里：
 * - **R1**：推测式接触按"本步会不会撞上"分流，避免贴面停死；
 * - **Θ13**：静/动摩擦分离 + Baumgarte 推出限速；
 * - 符号约定：`dλ = (vnTarget − vn)/k`，不混用两种约定。
 */
internal class ImpulseSolver(private val params: Params) {

    private val inertia = Inertia(params)
    private val invMass = 1f / params.geometry.m

    fun solve(pool: ContactPool) {
        val count = pool.size
        for (i in 0 until count) prepare(pool[i])
        repeat(params.solver.iterations) {
            for (i in 0 until count) solveNormal(pool[i])
            for (i in 0 until count) solveFriction(pool[i])
        }
        applySpinFriction(pool)
    }

    /**
     * 自旋摩擦（Θ 新增）：铜钱躺着绕自身轴打转时，接触面的切向速度会产生力矩。
     *
     * 没有这一项，纯自转的角动量**不会衰减**——真机上新几何（88³ 立方体）里就出现过
     * 一枚币以 ω≈0.49 rad/s 永远原地转，判停永远不成立，收尾跑了几十万步。
     *
     * 力矩上限取 μ·λ·r（和接触摩擦同源），只削角速度，不碰线速度。
     */
    private fun applySpinFriction(pool: ContactPool) {
        val mu = params.material.muCW
        val r = params.geometry.r
        for (k in 0 until pool.size) {
            val c = pool[k]
            if (c.lambda <= 0f) continue

            val w = c.a
            val wm = sqrt(w.wx * w.wx + w.wy * w.wy + w.wz * w.wz)
            if (wm <= 0f) continue

            // 每步可消掉的角速度上限（冲量 → 角速度：Δω = I⁻¹·τ·dt，这里用 λ 近似法向冲量）
            val dwMax = mu * c.lambda * r / inertia.izz * params.settle.spinFrictionGain
            val scale = (dwMax / wm).coerceAtMost(1f)
            w.wx -= w.wx * scale
            w.wy -= w.wy * scale
            w.wz -= w.wz * scale
        }
    }

    // ---------------------------------------------------------------- 预计算

    private fun prepare(c: Contact) {
        val other = c.b
        c.k = invMass + (if (other != null) invMass else 0f) +
            inertia.angularTerm(c.a, c.rA, c.n) +
            (if (other != null) inertia.angularTerm(other, c.rB, c.n) else 0f) +
            params.solver.cfmEps
        c.kt1 = tangentMass(c, c.t1)
        c.kt2 = tangentMass(c, c.t2)
        val vn0 = normalVelocity(c)
        c.approach = -vn0
        c.vnTarget = computeVnTarget(c.gap, vn0, c.restitution, params)
        // 冲量响应算子：位姿在整段求解里不变，每步算一次
        c.mA = inertia.responseMatrix(c.a, c.rA)
        c.mB = c.b?.let { inertia.responseMatrix(it, c.rB) } ?: Mat3.ZERO
        c.lambda = 0f
        c.lambdaT1 = 0f
        c.lambdaT2 = 0f
    }

    private fun tangentMass(c: Contact, dir: Vec3): Float {
        val other = c.b
        return invMass + (if (other != null) invMass else 0f) +
            inertia.angularTerm(c.a, c.rA, dir) +
            (if (other != null) inertia.angularTerm(other, c.rB, dir) else 0f) +
            params.solver.cfmEps
    }

    /**
     * 目标法向速度（§5.5）。
     *
     * **规范修正 R1**：原文 `if (gap > 0) target = fmaxf(target, -gap/dt)` 不行——
     * `-gap/dt` 在接近时是负数，取 max 会把目标钳到 0，物体在离面 `gap` 处停死。
     * 现在按"本步到底会不会撞上"分流：
     * - `approach·dt < gap`：本步够不着，只防穿透；
     * - 否则按恢复系数反弹，恢复量按超出部分做连续斜坡。
     */
    private fun computeVnTarget(gap: Float, vn: Float, e: Float, p: Params): Float {
        val approach = -vn
        // **低速恢复系数截断**（v2.5）：撞击速度低于 vRef 时恢复系数直接取 0（完全非弹性）。
        //
        // 数学依据（规范 §28）：沉降段的币会进入**微弹跳**守恒极限环——能量实测恒定
        // （0.0932→0.0929 mJ，±0.6%），振幅约 0.04 mm，切向漂移 v ≈ 0.011 m/s 永远压在
        // epsV = 0.01 之上，停不下来。平地上没有切向力，摩擦本该刹停它，
        // **唯一的活口就是 eEff = e·approach/vRef ≈ 2% 的恢复系数**。
        // 截断成 0 后每次微弹跳完全非弹性，一两步即停；而它不改变摩擦，静摩擦测试不受影响。
        val eCut = if (approach < p.solver.vRef) 0f else e
        if (gap > 0f) {
            val reach = approach * p.solver.dt
            if (reach < gap) return -gap / p.solver.dt
            val excess = approach - gap / p.solver.dt
            val eEff = eCut * (excess / p.solver.vRef).coerceIn(0f, 1f)
            return eEff * approach
        }
        val eEff = eCut * (approach / p.solver.vRef).coerceIn(0f, 1f)
        // **位置修正不进速度**（v2.6，规范 §29）。
        //
        // 旧写法把 Baumgarte 推出速度 `pushOut` 写进真实法向速度，于是陷进墙里的币
        // 获得真实动能 → 被弹出 → 落回 → 再陷，形成一个高度约 `maxPushSpeed` 的弹跳循环；
        // 而它在顶点附近低于 `epsV` 的时间只有 `2·epsV/g ≈ 4 步`，永远凑不齐
        // `settleSteps = 32`。实测那枚币 `ω = 1.5–1.67 rad/s` 摇了几十秒不衰减。
        //
        val pushOut = p.solver.baumgarte * maxOf(-gap - p.solver.slop, 0f) / p.solver.dt
        // 位置修正不许凭空产生大力（Θ 第 13 条）
        return maxOf(eEff * approach, minOf(pushOut, p.settle.maxPushSpeed))
    }

    // ---------------------------------------------------------------- 速度与冲量

    /** 相对速度写入 [rel]（原地算，不建 Vec3）。 */
    private val rel = V3M()
    private val tmp = V3M()

    private fun pointVelocityInto(coin: Coin, rx: Float, ry: Float, rz: Float) {
        tmp.setRotate(coin.q, coin.wx, coin.wy, coin.wz)
        val cx = tmp.y * rz - tmp.z * ry
        val cy = tmp.z * rx - tmp.x * rz
        val cz = tmp.x * ry - tmp.y * rx
        rel.set(coin.vx + cx, coin.vy + cy, coin.vz + cz)
    }

    private fun relativeVelocity(c: Contact) {
        pointVelocityInto(c.a, c.rA.x, c.rA.y, c.rA.z)
        val ax = rel.x
        val ay = rel.y
        val az = rel.z
        val other = c.b ?: return
        pointVelocityInto(other, c.rB.x, c.rB.y, c.rB.z)
        rel.set(ax - rel.x, ay - rel.y, az - rel.z)
    }

    private fun normalVelocity(c: Contact): Float {
        relativeVelocity(c)
        return rel.x * c.n.x + rel.y * c.n.y + rel.z * c.n.z
    }

    private fun applyImpulse(c: Contact, dir: Vec3, lambda: Float) {
        if (lambda == 0f) return
        val jx = dir.x * lambda
        val jy = dir.y * lambda
        val jz = dir.z * lambda

        val a = c.a
        a.vx += jx * invMass
        a.vy += jy * invMass
        a.vz += jz * invMass
        // Δω_b = M·j，按 Mat3.times 的同一顺序展开
        val ma = c.mA
        a.wx += ma.m00 * jx + ma.m01 * jy + ma.m02 * jz
        a.wy += ma.m10 * jx + ma.m11 * jy + ma.m12 * jz
        a.wz += ma.m20 * jx + ma.m21 * jy + ma.m22 * jz

        val other = c.b ?: return
        other.vx -= jx * invMass
        other.vy -= jy * invMass
        other.vz -= jz * invMass
        val mb = c.mB
        other.wx -= mb.m00 * jx + mb.m01 * jy + mb.m02 * jz
        other.wy -= mb.m10 * jx + mb.m11 * jy + mb.m12 * jz
        other.wz -= mb.m20 * jx + mb.m21 * jy + mb.m22 * jz
    }

    private fun solveNormal(c: Contact) {
        val vn = normalVelocity(c)
        val dLambda = (c.vnTarget - vn) / c.k
        val newLambda = maxOf(0f, c.lambda + dLambda)
        applyImpulse(c, c.n, newLambda - c.lambda)
        c.lambda = newLambda
    }

    private fun solveFriction(c: Contact) {
        // 块求解：合成 2D 冲量后按模长钳位（真正的 Coulomb 圆锥）
        relativeVelocity(c)
        val vt1 = rel.x * c.t1.x + rel.y * c.t1.y + rel.z * c.t1.z
        val vt2 = rel.x * c.t2.x + rel.y * c.t2.y + rel.z * c.t2.z
        val target1 = c.lambdaT1 - vt1 / c.kt1
        val target2 = c.lambdaT2 - vt2 / c.kt2
        val mag = sqrt(target1 * target1 + target2 * target2)

        val kinetic = c.friction * c.lambda
        val staticLimit = kinetic * params.settle.staticFrictionRatio
        val (new1, new2) = if (mag <= staticLimit || mag <= 1e-12f) {
            target1 to target2
        } else {
            val scale = kinetic / mag
            (target1 * scale) to (target2 * scale)
        }

        val d1 = new1 - c.lambdaT1
        val d2 = new2 - c.lambdaT2
        if (d1 != 0f || d2 != 0f) applyImpulse(c, c.t1 * d1 + c.t2 * d2, 1f)
        c.lambdaT1 = new1
        c.lambdaT2 = new2
    }
}
