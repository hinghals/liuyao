package com.liuyao.demo.physics

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 随机初态（**v2.1：不再是"已知差异"**）。
 *
 * 规范 A8 原写"状态跨投掷连续"，已撤销（见 §23）。起卦的程序本来就是每投重来：
 * 大衍筮法每一爻都把四十九根**重新合拢再分**，三钱法每一爻都**重新摇**。
 * 所以每投重置初态是**对仪式的复现**，不是简化，也不进偏差清单。
 *
 * 模型选择：每次投掷重置，三枚铜钱的**位置与朝向都随机**，允许重叠——
 * 用户把币丢进盒子时本来就不看它怎么躺。真正决定结果的是之后那段摇动。
 *
 * 但"随机"必须可回放，否则审计链断掉，所以：
 * - 种子 = `SHA-256(trace 字节 ‖ 投掷序号)` 取前 8 字节（由 [Engine.simulateThrow] 计算）；
 * - 用 `java.util.Random`（算法由规范固定，跨 JVM 一致），而不是系统熵。
 *
 * 同一轨迹 + 同一投掷序号 ⇒ 同一初态 ⇒ 同一结果。
 *
 * **朝向与位置必须联合采样**：盒内腔 66 mm 立方，币径 22 mm。这个尺寸下立着的币放得进去，
 * 但仍要按朝向算出竖直半高再取 z（见下），否则立币的 z 下界只留 h/2，半个身子生在地板里。
 * 早先的写法里 x/y 留了 `r` 的边距、z 只留 `h/2`，于是随机朝向的币有约四成
 * 一半截生在地板/盒盖里（z 方向半高最大到 r=12.5 mm，而 z 下界只有 0.75 mm），
 * 投掷前 0.2 s 实际是"被挤出来"而不是摇动力学。
 */
internal object RandomInitial {

    /** 朝向不合法时最多重抽几次；再不行就退回平放。 */
    private const val MAX_ATTEMPTS = 64

    /**
     * @param seed 确定性种子
     * @param p 参数（决定盒子内腔）
     */
    fun sample(seed: Long, p: Params): SessionState {
        val rng = Random(seed)
        return SessionState(List(3) { sampleCoin(rng, p) })
    }

    private fun sampleCoin(rng: Random, p: Params): Coin {
        repeat(MAX_ATTEMPTS) {
            val q = randomQuat(rng)

            // 竖直方向的半高：体轴 u 与 +z 的夹角决定投影
            val u = rotate(q, Vec3(0f, 0f, 1f))
            val halfZ = 0.5f * p.geometry.h * abs(u.z) + p.geometry.r * sqrt(1f - u.z * u.z)

            val lo = halfZ
            val hi = p.geometry.lz - halfZ
            if (lo > hi) return@repeat // 这个朝向在这个盒子里放不下，重抽

            if (p.geometry.container != ContainerShape.BOX) {
                // 龟壳：先用**保守**水平半宽 r（真实值随朝向变小），再在半径内取圆盘点。
                val z = lerp(rng, lo, hi)
                val t = (1f - z / p.geometry.lz).coerceAtLeast(0f)
                val rz = 0.5f * p.geometry.lx * sqrt(t) - p.geometry.r
                if (rz <= 1e-4f) return@repeat // 这个高度装不下，重抽
                val ang = rng.nextFloat() * (2f * PI).toFloat()
                val rad = rz * sqrt(rng.nextFloat())
                return Coin(
                    p = Vec3(
                        0.5f * p.geometry.lx + rad * cos(ang),
                        0.5f * p.geometry.ly + rad * sin(ang),
                        z,
                    ),
                    q = q,
                )
            }

            val x = lerp(rng, p.geometry.r, p.geometry.lx - p.geometry.r)
            val y = lerp(rng, p.geometry.r, p.geometry.ly - p.geometry.r)
            val z = lerp(rng, lo, hi)
            return Coin(p = Vec3(x, y, z), q = q)
        }

        // 兜底：平放在盒底中央。64 次都放不下说明参数本身不自洽（盒比币还小）。
        return Coin(
            p = Vec3(p.geometry.lx / 2f, p.geometry.ly / 2f, 0.5f * p.geometry.h),
            q = Quat(1f, 0f, 0f, 0f),
        )
    }

    private fun lerp(rng: Random, lo: Float, hi: Float): Float {
        if (hi <= lo) return lo
        return lo + (hi - lo) * rng.nextFloat()
    }

    /** 均匀分布的单位四元数（Shoemake 方法）。 */
    private fun randomQuat(rng: Random): Quat {
        val u1 = rng.nextFloat()
        val u2 = rng.nextFloat()
        val u3 = rng.nextFloat()
        val s1 = sqrt(1f - u1)
        val s2 = sqrt(u1)
        val a = (2.0 * PI * u2).toFloat()
        val b = (2.0 * PI * u3).toFloat()
        return Quat(
            w = s2 * cos(b),
            x = s1 * sin(a),
            y = s1 * cos(a),
            z = s2 * sin(b),
        ).normalized()
    }
}
