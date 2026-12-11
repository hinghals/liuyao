package com.liuyao.demo.physics

/**
 * 3×3 矩阵，只为冲量响应服务（行优先存 9 个 float）。
 *
 * 用法见 [Inertia.responseMatrix]：把"世界冲量 → 体坐标角速度增量"合成一个算子，
 * 每步算一次，每次冲量只做一次矩阵乘（9 乘 6 加），比两次四元数旋转便宜约 7 倍。
 */
internal class Mat3(
    val m00: Float, val m01: Float, val m02: Float,
    val m10: Float, val m11: Float, val m12: Float,
    val m20: Float, val m21: Float, val m22: Float,
) {
    operator fun times(v: Vec3): Vec3 = Vec3(
        m00 * v.x + m01 * v.y + m02 * v.z,
        m10 * v.x + m11 * v.y + m12 * v.z,
        m20 * v.x + m21 * v.y + m22 * v.z,
    )

    companion object {
        val ZERO = Mat3(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    }
}
