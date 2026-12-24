package com.liuyao.demo.physics

import kotlin.math.sqrt

/**
 * 圆柱铜钱的刚体动力学（规范 §5.3）。
 *
 * 惯量在**体坐标系**里是对角的。铜钱**中间有方孔**（真实方孔圆钱），所以按
 * "圆盘减去中心正方形"的闭式解算，而不是实心圆柱：
 * ```
 * A   = πr² − a²                      （a = 方孔边长）
 * Izz = m (πr⁴/2 − a⁴/6) / A          （绕自身轴）
 * Ixx = m [(πr⁴/4 − a⁴/12)/A + h²/12]
 * ```
 * 注意：方孔挖掉的是**靠近转轴的低 r² 质量**，所以质量的下降（−9.5%）几乎被
 * 惯量的下降抵消——$I_{zz}$、$I_{xx}$ 只变化约 −0.8%（见 `InertiaTest`）。
 * 所以法向有效质量里的 `I⁻¹` 必须先转回体坐标再转回容器系——规范 §5.5 的伪代码
 * 直接写了 `mul(invI, …)`，对"轴对齐"成立，铜钱一歪就不准了。
 */
internal class Inertia(private val params: Params) {

    /** 实心部分的面积 πr² 减去方孔 a²。 */
    private val area: Float = (
        Math.PI * params.geometry.r * params.geometry.r -
            params.geometry.holeSide * params.geometry.holeSide
        ).toFloat()

    /** 绕直径：薄板项 + 厚度项。 */
    val ixx: Float = (
        params.geometry.m * (
            (Math.PI / 4.0 * r4() - a4() / 12.0) / area +
                params.geometry.h * params.geometry.h / 12.0
            )
        ).toFloat()

    /** 绕自身轴。 */
    val izz: Float = (params.geometry.m * ((Math.PI / 2.0 * r4() - a4() / 6.0) / area)).toFloat()

    private fun r4(): Float = params.geometry.r * params.geometry.r * params.geometry.r * params.geometry.r

    private fun a4(): Float = params.geometry.holeSide * params.geometry.holeSide * params.geometry.holeSide * params.geometry.holeSide

    // 仅在本对象的顺序调用中使用：把基向量旋转结果写进复用槽，避免每次 prepare 建向量。
    private val rbScratch = V3M()
    private val bxScratch = V3M()
    private val byScratch = V3M()
    private val bzScratch = V3M()

    private fun rotateInvInto(q: Quat, vx: Float, vy: Float, vz: Float, out: V3M) {
        val ux = -q.x
        val uy = -q.y
        val uz = -q.z
        val tx = (uy * vz - uz * vy) * 2f
        val ty = (uz * vx - ux * vz) * 2f
        val tz = (ux * vy - uy * vx) * 2f
        out.set(
            (vx + tx * q.w) + (uy * tz - uz * ty),
            (vy + ty * q.w) + (uz * tx - ux * tz),
            (vz + tz * q.w) + (ux * ty - uy * tx),
        )
    }

    /**
     * 冲量响应算子：`Δω_b = M · j`，其中
     * ```
     * M = I_b⁻¹ · [r_b]× · Rᵀ
     * ```
     * 推导：`τ_b = r_b × (Rᵀ j) = [r_b]× Rᵀ j`，再乘 `I_b⁻¹`（对角）。
     * `r`、`q` 在求解阶段不变，所以每个接触点每步算一次即可。
     *
     * 与 [deltaOmegaBody] 数学等价，只差浮点舍入顺序。
     */
    fun responseMatrix(coin: Coin, r: Vec3): Mat3 {
        val out = Mat3.zero()
        fillResponseMatrix(coin, r, out)
        return out
    }

    /** 无分配版本：结果直接写进接触池持有的 [out]。 */
    fun fillResponseMatrix(coin: Coin, r: Vec3, out: Mat3) {
        fillResponseMatrix(coin, r.x, r.y, r.z, out)
    }

    fun fillResponseMatrix(coin: Coin, rx: Float, ry: Float, rz: Float, out: Mat3) {
        val rb = rbScratch
        rotateInvInto(coin.q, rx, ry, rz, rb)
        // Rᵀ 的三列：世界基向量转到体坐标
        rotateInvInto(coin.q, 1f, 0f, 0f, bxScratch)
        rotateInvInto(coin.q, 0f, 1f, 0f, byScratch)
        rotateInvInto(coin.q, 0f, 0f, 1f, bzScratch)
        val ix = 1f / ixx
        val iz = 1f / izz
        // 惯量按**结果的行**（体坐标分量）施加：x/y 行除 ixx，z 行除 izz
        out.set(
            (rb.y * bxScratch.z - rb.z * bxScratch.y) * ix,
            (rb.y * byScratch.z - rb.z * byScratch.y) * ix,
            (rb.y * bzScratch.z - rb.z * bzScratch.y) * ix,
            (rb.z * bxScratch.x - rb.x * bxScratch.z) * ix,
            (rb.z * byScratch.x - rb.x * byScratch.z) * ix,
            (rb.z * bzScratch.x - rb.x * bzScratch.z) * ix,
            (rb.x * bxScratch.y - rb.y * bxScratch.x) * iz,
            (rb.x * byScratch.y - rb.y * byScratch.x) * iz,
            (rb.x * bzScratch.y - rb.y * bzScratch.x) * iz,
        )
    }
    /** 体坐标下作用在 [rBody] 处的冲量 [jBody]，返回体坐标角速度增量。 */
    fun deltaOmegaBody(rBody: Vec3, jBody: Vec3): Vec3 {
        val torque = rBody cross jBody
        return Vec3(torque.x / ixx, torque.y / ixx, torque.z / izz)
    }

    /**
     * 沿方向 [dir] 的有效质量：`1/m + dir·((R I⁻¹ Rᵀ (r×dir)) × r)`。
     * 纯转动项对轴对齐的圆柱是 0（r 与轴共线），倾一点就有。
     */
    fun effectiveMass(coin: Coin, r: Vec3, dir: Vec3): Float =
        1f / params.geometry.m + angularTerm(coin, r, dir)

    /** 只有转动那一项，供两体接触把两边加起来用。 */
    fun angularTerm(coin: Coin, r: Vec3, dir: Vec3): Float {
        return angularTerm(coin, r.x, r.y, r.z, dir.x, dir.y, dir.z)
    }

    /** 标量版 [angularTerm]，不创建中间向量；运算顺序与原四元数路径一致。 */
    fun angularTerm(
        coin: Coin,
        rx: Float, ry: Float, rz: Float,
        dx: Float, dy: Float, dz: Float,
    ): Float {
        rotateInvInto(coin.q, rx, ry, rz, rbScratch)
        rotateInvInto(coin.q, dx, dy, dz, bxScratch)
        val tx = rbScratch.y * bxScratch.z - rbScratch.z * bxScratch.y
        val ty = rbScratch.z * bxScratch.x - rbScratch.x * bxScratch.z
        val tz = rbScratch.x * bxScratch.y - rbScratch.y * bxScratch.x
        byScratch.setRotate(coin.q, tx / ixx, ty / ixx, tz / izz)
        val cx = byScratch.y * rz - byScratch.z * ry
        val cy = byScratch.z * rx - byScratch.x * rz
        val cz = byScratch.x * ry - byScratch.y * rx
        return cx * dx + cy * dy + cz * dz
    }

    /** 无外力矩的 Euler 方程：`ω̇ = −I⁻¹(ω × Iω)`。 */
    fun angularAccelBody(w: Vec3): Vec3 {
        val iw = Vec3(ixx * w.x, ixx * w.y, izz * w.z)
        val torque = w cross iw
        return Vec3(-torque.x / ixx, -torque.y / ixx, -torque.z / izz)
    }

    /**
     * 容器系里的完整角加速度（规范 §5.3b）：
     * ```
     * Ω_b = Rᵀ Ω
     * ω_in = ω + Ω_b
     * ω̇ = I⁻¹(τ − ω_in × Iω_in) − RᵀΩ̇ + ω × Ω_b
     * ```
     * 漏掉 `−RᵀΩ̇` 会让币的自转与容器转动解耦，读面直接偏；
     * 漏掉 `ω × Ω_b` 同理。
     */
    fun angularAccelBody(coin: Coin, omega: Vec3, dOmega: Vec3): Vec3 {
        val out = V3M()
        angularAccelBodyInto(coin, omega, dOmega, out)
        return Vec3(out.x, out.y, out.z)
    }

    /**
     * [angularAccelBody] 的无分配版本，逐项保持原表达式顺序。
     * 积分器每步每币调用一次，结果写进复用的 [out]。
     */
    fun angularAccelBodyInto(coin: Coin, omega: Vec3, dOmega: Vec3, out: V3M) {
        angularAccelBodyInto(coin, omega.x, omega.y, omega.z, dOmega.x, dOmega.y, dOmega.z, out)
    }

    /** 标量输入版本，供运动源直接喂字段，避免每步构造三个 Vec3。 */
    fun angularAccelBodyInto(
        coin: Coin,
        ox: Float, oy: Float, oz: Float,
        dx: Float, dy: Float, dz: Float,
        out: V3M,
    ) {
        rotateInvInto(coin.q, ox, oy, oz, rbScratch)
        val obX = rbScratch.x
        val obY = rbScratch.y
        val obZ = rbScratch.z
        val winX = coin.wx + obX
        val winY = coin.wy + obY
        val winZ = coin.wz + obZ
        val iwX = ixx * winX
        val iwY = ixx * winY
        val iwZ = izz * winZ
        val torqueX = winY * iwZ - winZ * iwY
        val torqueY = winZ * iwX - winX * iwZ
        val torqueZ = winX * iwY - winY * iwX
        rotateInvInto(coin.q, dx, dy, dz, bxScratch)
        val crossX = coin.wy * obZ - coin.wz * obY
        val crossY = coin.wz * obX - coin.wx * obZ
        val crossZ = coin.wx * obY - coin.wy * obX
        out.set(
            (-torqueX / ixx - bxScratch.x) + crossX,
            (-torqueY / ixx - bxScratch.y) + crossY,
            (-torqueZ / izz - bxScratch.z) + crossZ,
        )
    }

    /** 角动量在体坐标下的模，用来检查自由旋转守恒。 */
    fun angularMomentum(w: Vec3): Vec3 = Vec3(ixx * w.x, ixx * w.y, izz * w.z)

    companion object {
        /** 单位四元数附近的归一化检查用。 */
        fun norm(q: Quat): Float = sqrt(q.w * q.w + q.x * q.x + q.y * q.y + q.z * q.z)
    }
}
