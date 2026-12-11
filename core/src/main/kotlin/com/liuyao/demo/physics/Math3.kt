package com.liuyao.demo.physics

/** 容器系里的三维向量。物理核全程 float32（规范 §14 第 6 条）。 */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    infix fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x,
    )
    fun lengthSquared(): Float = this dot this
    fun length(): Float = kotlin.math.sqrt(lengthSquared())

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val UNIT_Z = Vec3(0f, 0f, 1f)
    }
}

/** 旋转四元数，体 → 容器。规范要求 `|q| = 1 ± 1e-6`。 */
data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    companion object {
        val IDENTITY = Quat(1f, 0f, 0f, 0f)
    }
}

/** 体坐标向量转到容器系：`v' = q v q*`。 */
fun rotate(q: Quat, v: Vec3): Vec3 {
    val u = Vec3(q.x, q.y, q.z)
    val t = u cross v * 2f
    return v + t * q.w + (u cross t)
}

/** 容器系向量转到体坐标（[rotate] 的逆，q 单位化时等于共轭）。 */
fun rotateInv(q: Quat, v: Vec3): Vec3 = rotate(Quat(q.w, -q.x, -q.y, -q.z), v)

fun Quat.normalized(): Quat {
    val n = kotlin.math.sqrt(w * w + x * x + y * y + z * z)
    return if (n <= 0f) Quat.IDENTITY else Quat(w / n, x / n, y / n, z / n)
}

/** 绕 [axis] 转 [angle] 弧度。 */
fun quatAxisAngle(axis: Vec3, angle: Float): Quat {
    val n = axis.length()
    if (n <= 0f) return Quat.IDENTITY
    val half = 0.5f * angle
    val s = kotlin.math.sin(half) / n
    return Quat(kotlin.math.cos(half), axis.x * s, axis.y * s, axis.z * s)
}
