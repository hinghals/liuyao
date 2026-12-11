package com.liuyao.demo.application

import com.liuyao.demo.physics.Coin
import com.liuyao.demo.physics.GeometryConfig

/**
 * 一枚铜钱在画布上的位置与**完整朝向**（由模型的真实状态算出，不是另写的动画）。
 *
 * 为什么带四元数而不只是"压扁量 + 屏幕内转角"：后者分不清"币绕自身轴转"和
 * "币倾斜"，画不出正确的双面图案。带 q 之后，任何面上的点在正交投影下都是
 * 一个**仿射变换**，图案与文字都能精确跟随姿态。
 *
 * @param x 0..1 盒宽方向
 * @param y 0..1 屏幕向下（模型 y 向上，已翻转）
 * @param depth 0..1 离观察者远近，只影响大小与阴影
 * @param qw/qx/qy/qz 币体 → 世界 的旋转（单位四元数）
 */
data class CoinPose(
    val x: Float,
    val y: Float,
    val depth: Float,
    val qw: Float,
    val qx: Float,
    val qy: Float,
    val qz: Float,
) {
    companion object {
        /** 纯坐标变换：只读 [coin]，不修改任何物理状态。 */
        fun of(coin: Coin, g: GeometryConfig): CoinPose = CoinPose(
            x = (coin.p.x / g.lx).coerceIn(0f, 1f),
            y = (1f - coin.p.y / g.ly).coerceIn(0f, 1f),
            depth = (coin.p.z / g.lz).coerceIn(0f, 1f),
            qw = coin.q.w,
            qx = coin.q.x,
            qy = coin.q.y,
            qz = coin.q.z,
        )

        /** 模型还没建立时（等待摇动）用座位兜底：平躺、朝上。 */
        fun flatUp(spin: Float): CoinPose {
            val half = spin / 2f
            return CoinPose(
                x = 0.5f, y = 0.5f, depth = 0.05f,
                qw = kotlin.math.cos(half), qx = 0f, qy = 0f, qz = kotlin.math.sin(half),
            )
        }
    }
}
