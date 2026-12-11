package com.liuyao.demo.physics

import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

/**
 * 微基准：`applyImpulse` 的两种写法谁快。
 *
 * - A（现状）：`deltaOmegaBody(rotateInv(q, r), rotateInv(q, j))` —— 每次 2 次四元数旋转
 * - B（候选）：`M · j` —— 每次 9 乘 6 加（M 每步预计算一次）
 *
 * 只测算子本身，不测物理。
 */
@Tag("bench")
class ImpulseCostBenchTest {

    @Test
    fun bench() {
        val q = quatAxisAngle(Vec3(0.3f, 1f, 0.2f).let { it * (1f / it.length()) }, 0.7f)
        val r = Vec3(0.004f, -0.003f, 0.0007f)
        val j = Vec3(0.001f, 0.002f, -0.001f)
        val p = Params()
        val inertia = Inertia(p)

        // 候选：把体坐标算子写成 3×3（行优先）
        val m = FloatArray(9)
        run {
            val rb = rotateInv(q, r)
            // I⁻¹ [rb]× Rᵀ
            val rbt = floatArrayOf(rb.x, rb.y, rb.z)
            val cross = arrayOf(
                floatArrayOf(0f, -rbt[2], rbt[1]),
                floatArrayOf(rbt[2], 0f, -rbt[0]),
                floatArrayOf(-rbt[1], rbt[0], 0f),
            )
            // Rᵀ 的列 = 把世界基转进体坐标
            val rt = arrayOf(
                floatArrayOf(1f, 0f, 0f),
                floatArrayOf(0f, 1f, 0f),
                floatArrayOf(0f, 0f, 1f),
            )
            val inv = floatArrayOf(1f / inertia.ixx, 1f / inertia.ixx, 1f / inertia.izz)
            for (row in 0 until 3) for (col in 0 until 3) {
                var acc = 0f
                for (k2 in 0 until 3) acc += cross[row][k2] * rt[k2][col]
                m[row * 3 + col] = acc * inv[row]
            }
        }

        val n = 5_000_000
        repeat(3) { // 预热
            var sink = 0f
            repeat(200_000) { sink += (rotateInv(q, j) cross r).z }
            repeat(200_000) { sink += m[0] * j.x + m[1] * j.y + m[2] * j.z }
            check(sink.isFinite())
        }

        var sink = 0f
        val tA = System.nanoTime()
        repeat(n) {
            val out = inertia.deltaOmegaBody(rotateInv(q, r), rotateInv(q, j))
            sink += out.x
        }
        val aNs = (System.nanoTime() - tA) / n.toDouble()

        val tB = System.nanoTime()
        repeat(n) {
            val out = Vec3(m[0] * j.x + m[1] * j.y + m[2] * j.z, m[3] * j.x + m[4] * j.y + m[5] * j.z, m[6] * j.x + m[7] * j.y + m[8] * j.z)
            sink += out.x
        }
        val bNs = (System.nanoTime() - tB) / n.toDouble()

        println("=== IMPULSE COST ===")
        println("A 现状（2×四元数旋转 + 叉积 + 除惯量）: ${"%.2f".format(aNs)} ns/次")
        println("B 候选（3×3 矩阵乘）              : ${"%.2f".format(bNs)} ns/次")
        println("加速比: ${"%.1f".format(aNs / bNs)}×   (sink=${sink % 10f})")
    }

    /** 有效质量 k 的转动项：四元数路径 vs 用 M 的路径 */
    @Test
    fun benchAngularTerm() {
        val q = quatAxisAngle(Vec3(0.3f, 1f, 0.2f).let { it * (1f / it.length()) }, 0.7f)
        val coin = Coin(p = Vec3(0f, 0f, 0f), q = q)
        val r = Vec3(0.004f, -0.003f, 0.0007f)
        val d = Vec3(0.6f, 0.8f, 0f)
        val p = Params()
        val inertia = Inertia(p)
        val m = inertia.responseMatrix(coin, r)

        val n = 3_000_000
        repeat(2) {
            var s = 0f
            repeat(100_000) { s += inertia.angularTerm(coin, r, d) }
            repeat(100_000) { s += d dot ((rotate(q, m * d) cross r)) }
            check(s.isFinite())
        }

        var a = 0f
        val tA = System.nanoTime()
        repeat(n) { a += inertia.angularTerm(coin, r, d) }
        val aNs = (System.nanoTime() - tA) / n.toDouble()

        var b = 0f
        val tB = System.nanoTime()
        repeat(n) { b += d dot ((rotate(q, m * d) cross r)) }
        val bNs = (System.nanoTime() - tB) / n.toDouble()

        println("=== ANGULAR TERM ===")
        println("A 现状（2×四元数旋转 + 回旋）: ${"%.2f".format(aNs)} ns/次")
        println("B 用 M（1×旋转 + 矩阵乘）    : ${"%.2f".format(bNs)} ns/次")
        println("加速比: ${"%.2f".format(aNs / bNs)}×  (a=$a b=$b)")
    }
}