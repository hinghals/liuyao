package com.liuyao.demo.application

import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.RandomInitial
import com.liuyao.demo.physics.Vec3
import com.liuyao.demo.physics.rotate

/**
 * 一枚铜钱在盒子里的"座位"，给动画用。
 *
 * @param x 归一化位置 0..1（盒宽方向）
 * @param y 归一化位置 0..1（盒高方向）
 * @param upZ 币面法向的竖直分量：`1` 面朝上、`0` 立着、`-1` 面朝下
 * @param spin 体轴在屏幕平面上的投影角度（弧度），用来画方孔的旋转
 */
data class CoinSeat(
    val x: Float,
    val y: Float,
    val upZ: Float,
    val spin: Float,
)

/**
 * 用**和模型同一个初态生成器**给出三枚币的初始位置。
 *
 * 注意：这里传的是调用方自己抽的种子。模型的种子目前来自整条轨迹
 * （Θ 第 9 条），只有把种子提前到"点开始"，两边才会完全一致。
 */
fun previewSeats(seed: Long, params: Params = Params()): List<CoinSeat> =
    RandomInitial.sample(seed, params).coins.map { coin ->
        val up = rotate(coin.q, Vec3(0f, 0f, 1f))
        val axis = rotate(coin.q, Vec3(1f, 0f, 0f))
        CoinSeat(
            x = (coin.p.x / params.geometry.lx).coerceIn(0f, 1f),
            y = (coin.p.y / params.geometry.ly).coerceIn(0f, 1f),
            upZ = up.z.coerceIn(-1f, 1f),
            spin = kotlin.math.atan2(axis.y, axis.x),
        )
    }
