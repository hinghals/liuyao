package com.liuyao.demo.physics

/**
 * 3×3 矩阵，只为冲量响应服务（行优先存 9 个 float）。
 *
 * 用法见 [Inertia.responseMatrix]：把"世界冲量 → 体坐标角速度增量"合成一个算子，
 * 每步算一次，每次冲量只做一次矩阵乘（9 乘 6 加），比两次四元数旋转便宜约 7 倍。
 */
internal class Mat3(
    var m00: Float, var m01: Float, var m02: Float,
    var m10: Float, var m11: Float, var m12: Float,
    var m20: Float, var m21: Float, var m22: Float,
) {
    fun set(
        m00: Float, m01: Float, m02: Float,
        m10: Float, m11: Float, m12: Float,
        m20: Float, m21: Float, m22: Float,
    ) {
        this.m00 = m00; this.m01 = m01; this.m02 = m02
        this.m10 = m10; this.m11 = m11; this.m12 = m12
        this.m20 = m20; this.m21 = m21; this.m22 = m22
    }

    operator fun times(v: Vec3): Vec3 = Vec3(
        m00 * v.x + m01 * v.y + m02 * v.z,
        m10 * v.x + m11 * v.y + m12 * v.z,
        m20 * v.x + m21 * v.y + m22 * v.z,
    )

    companion object {
        fun zero(): Mat3 = Mat3(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    }
}
