package com.liuyao.demo.physics

/**
 * 求解器内部的**可变**三维向量，只为了少建对象。
 *
 * 不对外暴露，也不改模型：每个方法都严格复刻 [Vec3] 同名运算的**运算顺序**，
 * 所以结果逐位相同（有黄金测试守着）。
 */
internal class V3M(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
) {
    fun set(x: Float, y: Float, z: Float): V3M {
        this.x = x; this.y = y; this.z = z
        return this
    }

    fun set(v: Vec3): V3M = set(v.x, v.y, v.z)

    /** 复刻 `rotate(q, v)`：`t = u × (v·2)`，`v + t·q.w + (u × t)`。 */
    fun setRotate(q: Quat, vx: Float, vy: Float, vz: Float): V3M {
        val ux = q.x
        val uy = q.y
        val uz = q.z
        val v2x = vx * 2f
        val v2y = vy * 2f
        val v2z = vz * 2f
        val tx = uy * v2z - uz * v2y
        val ty = uz * v2x - ux * v2z
        val tz = ux * v2y - uy * v2x
        val bx = vx + tx * q.w
        val by = vy + ty * q.w
        val bz = vz + tz * q.w
        val cx = uy * tz - uz * ty
        val cy = uz * tx - ux * tz
        val cz = ux * ty - uy * tx
        return set(bx + cx, by + cy, bz + cz)
    }

    fun setCross(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): V3M =
        set(ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx)
}
