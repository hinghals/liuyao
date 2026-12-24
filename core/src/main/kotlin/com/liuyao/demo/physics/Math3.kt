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
    // 展开 q v q*，保持原向量表达式的运算顺序，但只创建最终结果。
    // 热路径里每个接触候选都会调用它，中间 Vec3 会直接变成 GC 压力。
    val tx = (q.y * v.z - q.z * v.y) * 2f
    val ty = (q.z * v.x - q.x * v.z) * 2f
    val tz = (q.x * v.y - q.y * v.x) * 2f
    return Vec3(
        (v.x + tx * q.w) + (q.y * tz - q.z * ty),
        (v.y + ty * q.w) + (q.z * tx - q.x * tz),
        (v.z + tz * q.w) + (q.x * ty - q.y * tx),
    )
}

/** 容器系向量转到体坐标（[rotate] 的逆，q 单位化时等于共轭）。 */
fun rotateInv(q: Quat, v: Vec3): Vec3 {
    val ux = -q.x
    val uy = -q.y
    val uz = -q.z
    val tx = (uy * v.z - uz * v.y) * 2f
    val ty = (uz * v.x - ux * v.z) * 2f
    val tz = (ux * v.y - uy * v.x) * 2f
    return Vec3(
        (v.x + tx * q.w) + (uy * tz - uz * ty),
        (v.y + ty * q.w) + (uz * tx - ux * tz),
        (v.z + tz * q.w) + (ux * ty - uy * tx),
    )
}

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
