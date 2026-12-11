package com.liuyao.demo.ui

/**
 * 撞击强度 → 振动振幅：**由真实数据标定、公式线性映射**。
 *
 * 端点不是手挑的，取自 6 条真机轨迹、80 秒摇动、5256 次撞击的实测分位：
 *
 * ```
 * p05=0.080  p10=0.125  p25=0.256  p50=0.593
 * p75=1.086  p90=1.665  p95=1.893  p99=2.407  max=3.39   (m/s)
 * ```
 *
 * 公式：
 * ```
 * t   = (v − P10) / (P95 − P10)          // 在数据自己的分位尺度上归一化
 * amp = AMP_MIN + clamp(t, 0, 1) · (AMP_MAX − AMP_MIN)
 * ```
 *
 * 即：**p10 的轻碰 → [AMP_MIN]，p95 的重砸 → 255**，中间严格线性，两端夹住。
 * 这样"轻重对比"由数据分布决定，不是由几个采样点拍脑袋。
 */
object ImpactCurve {

    /** 低于这个速度变化当成"没撞"（贴着墙的微抖）。 */
    const val MIN_IMPACT = 0.05f

    /** 实测分位锚点（m/s）。改数据源就改这两个数。 */
    const val P10 = 0.125f
    const val P95 = 1.893f

    /** 振幅端点（Android 范围 1..255）。[AMP_MIN] 是"轻碰刚好能感到"的档位。 */
    const val AMP_MIN = 50
    const val AMP_MAX = 255

    /** 所有撞击统一时长；强度只由振幅表达（设备会把短脉冲映射到固定波形档）。 */
    const val DURATION_MS = 14L

    /**
     * @param impactSpeed 撞击造成的速度变化（m/s，来自模型）
     * @return 振幅 0..255；低于 [MIN_IMPACT] 返回 0（不振）
     */
    fun amplitude(impactSpeed: Float): Int {
        if (impactSpeed < MIN_IMPACT) return 0
        val t = ((impactSpeed - P10) / (P95 - P10)).coerceIn(0f, 1f)
        return (AMP_MIN + t * (AMP_MAX - AMP_MIN)).toInt().coerceIn(1, AMP_MAX)
    }
}
