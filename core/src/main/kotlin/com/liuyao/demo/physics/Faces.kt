package com.liuyao.demo.physics

import kotlin.math.abs

/**
 * 停时判据与读面（规范 §6.1 / §6.2 / §6.3）。
 *
 * 三个约定必须记死：
 * 1. `up = +f/|f|`（**不是** `−f/|f|`）——写反会把每个卦读反；
 * 2. 繁为阴、简为阳：`simpleSideSign` 是声明参数，进 Θ；
 * 3. 停时从 `shakeEndIndex` 之后起算，否则 n=0 本来就静止，τ 会退化成 settleSteps−1。
 */
object Faces {

    /** 「上」方向：比力归一化。比力太小（自由落体）时退回 +z，避免 NaN。 */
    fun upFrom(f: Vec3): Vec3 {
        val n = f.length()
        return if (n > 1e-6f) f * (1f / n) else Vec3(0f, 0f, 1f)
    }

    /**
     * 一枚币是否停稳：只看运动（线速度、角速度都小于阈值）。
     *
     * **已知差异 11**：§5.7 原文还要求"体 +z 与上夹角小于 5°"，即必须平躺。
     * 实测那条会把斜靠在壁上的币判成"永不停"，三条真机轨迹全部 TIMEOUT。
     * 斜停在物理上就是停；朝向的不确定由读面时的 [isEdge] + `BR_EDGE` 处理（§6.2）。
     */
    fun settled(coin: Coin, p: Params): Boolean =
        coin.v.length() < p.settle.epsV && coin.w.length() < p.settle.epsW

    /**
     * [Coin] 全部停稳。**v2.6 起以睡眠标志为准**（规范 §29）。
     *
     * 旧写法要求三枚币**同时**连续 32 步低于阈值；只要有一枚在某一刻尖峰，计数器就清零，
     * 于是永远凑不齐。改成逐枚独立睡眠后，已静止的币被冻结，不会再被自己的数值抖动推起来。
     */
    fun allSettled(state: SessionState, p: Params): Boolean =
        state.coins.all { it.asleep }

    /**
     * 读面（§6.2）：`d = (R·ẑ)·up`，`s = simpleSideSign · d`。
     * `s > 0` 记作 +1（简面朝上 = 阳），否则 −1。
     *
     * @return +1 或 −1；退化情形（|d| 很小）照样有定义，调用方置 BR_EDGE
     */
    fun readFace(coin: Coin, up: Vec3, simpleSideSign: Int): Int {
        val d = rotate(coin.q, Vec3.UNIT_Z) dot up
        val s = simpleSideSign * d
        return if (s > 0f) 1 else -1
    }

    /** |d| 小于这个值就认为擦边（§6.2 的退化情形，只标记不重摇）。 */
    /**
     * 判定"立在边上、朝向不可读"的阈值：`|轴·上|` 低于它就算 edge。
     *
     * **v2.10 从 `1e-3` 改成 `0.05`**（距竖立 2.9°）。推导：
     * 睡眠判据允许窗口内 2.9° 的姿态变化（`sleepMoveAngle`），
     * **比检测器自身角分辨率还小的朝向差别没有意义**——`0.05` 正好是这个角度。
     *
     * 旧值 `1e-3` 只对应 0.057°，比判据分辨率小五十倍。
     * 实测长方体的立着币 `|轴·up|` 落在 0.018–0.1，**一枚都不会被标记**，
     * 于是它们的"面"（实际上由微小扰动决定）被当成了确定的爻。
     *
     * 注意：`edgeVoidsSession = true` 时 `BR_EDGE` 会让**整卦作废**，
     * 所以这个数不能放大到"斜放着也算 edge"——斜放的币 `sign(轴·上)` 是明确的。
     */
    const val EDGE_D = 0.05f

    /** 是否擦边。 */
    fun isEdge(coin: Coin, up: Vec3): Boolean =
        abs(rotate(coin.q, Vec3.UNIT_Z) dot up) < EDGE_D

    /**
     * 映射到爻（**规范修正 R3**）：按铜钱记数，背/阳 = 3、字/阴 = 2，三枚求和：
     * ```
     * 3 阳 → 9 老阳      2 阳 1 阴 → 8 少阴
     * 1 阳 2 阴 → 7 少阳   3 阴 → 6 老阴
     * ```
     * §6.3 原文把 7 和 8 写反了（`k=2→7、k=1→8`）：两阳一阴的和是 3+3+2 = 8，不是 7。
     */
    fun outcomeOf(faces: List<Int>): Int {
        val k = faces.count { it > 0 }
        return when (k) {
            3 -> 9
            2 -> 8
            1 -> 7
            0 -> 6
            else -> error("三枚铜钱怎么数出 $k 个阳面")
        }
    }

    /**
     * 爻的阴阳：6（老阴）、8（少阴）为阴；7（少阳）、9（老阳）为阳。
     *
     * 这是"记录六个爻"需要的唯一信息；卦名、变爻怎么解，v0.1 不做。
     */
    fun isYang(outcome: Int): Boolean = outcome == 7 || outcome == 9

    /** 给 UI 用的两个字：`阳` / `阴`。 */
    fun yinYangOf(outcome: Int): String = if (isYang(outcome)) "阳" else "阴"

    /**
     * 爻的四种名称：6 老阴、7 少阳、8 少阴、9 老阳。
     *
     * 界面显示这个而不是 [yinYangOf]：光看阴阳看不出是老爻还是少爻，
     * 而老爻（6/9）在变卦里是要变的，信息量不一样。
     */
    fun lineName(outcome: Int): String = when (outcome) {
        6 -> "老阴"
        7 -> "少阳"
        8 -> "少阴"
        9 -> "老阳"
        else -> error("非法爻值：$outcome")
    }
}
