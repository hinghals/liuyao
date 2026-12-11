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
        val rb = rotateInv(coin.q, r)
        // Rᵀ 的三列：世界基向量转到体坐标
        val c0 = rb cross rotateInv(coin.q, Vec3(1f, 0f, 0f))
        val c1 = rb cross rotateInv(coin.q, Vec3(0f, 1f, 0f))
        val c2 = rb cross rotateInv(coin.q, Vec3(0f, 0f, 1f))
        val ix = 1f / ixx
        val iz = 1f / izz
        // 惯量按**结果的行**（体坐标分量）施加：x/y 行除 ixx，z 行除 izz
        return Mat3(
            c0.x * ix, c1.x * ix, c2.x * ix,
            c0.y * ix, c1.y * ix, c2.y * ix,
            c0.z * iz, c1.z * iz, c2.z * iz,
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
        val rBody = rotateInv(coin.q, r)
        val dirBody = rotateInv(coin.q, dir)
        val torqueBody = rBody cross dirBody
        val dOmegaBody = Vec3(torqueBody.x / ixx, torqueBody.y / ixx, torqueBody.z / izz)
        val dOmega = rotate(coin.q, dOmegaBody)
        return (dOmega cross r) dot dir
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
        val ob = rotateInv(coin.q, omega)
        val win = coin.w + ob
        val iw = Vec3(ixx * win.x, ixx * win.y, izz * win.z)
        val torque = win cross iw
        var dw = Vec3(-torque.x / ixx, -torque.y / ixx, -torque.z / izz)
        dw -= rotateInv(coin.q, dOmega)
        dw += coin.w cross ob
        return dw
    }

    /** 角动量在体坐标下的模，用来检查自由旋转守恒。 */
    fun angularMomentum(w: Vec3): Vec3 = Vec3(ixx * w.x, ixx * w.y, izz * w.z)

    companion object {
        /** 单位四元数附近的归一化检查用。 */
        fun norm(q: Quat): Float = sqrt(q.w * q.w + q.x * q.x + q.y * q.y + q.z * q.z)
    }
}
