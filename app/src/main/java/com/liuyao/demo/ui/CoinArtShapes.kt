package com.liuyao.demo.ui

import android.graphics.Path

/**
 * 币面图案的几何与颜色混合。
 *
 * 纯函数/纯 Path 构造，不持有绘制状态，所以从 `CoinArt` 拆出来不影响缓存与帧率。
 */

/** 乾（三连）在上、坤（六断）在下。 */
internal fun buildYang(): Path {
    val p = Path()
    val half = BAR_HALF_WIDTH
    val barH = BAR_HEIGHT

    fun bar(cy: Float) {
        p.addRect(-half, cy - barH / 2f, half, cy + barH / 2f, Path.Direction.CW)
    }

    fun broken(cy: Float) {
        // 左右两段等宽；中间只留一个明显的缝
        val gap = half * 0.08f
        p.addRect(-half, cy - barH / 2f, -gap, cy + barH / 2f, Path.Direction.CW)
        p.addRect(gap, cy - barH / 2f, half, cy + barH / 2f, Path.Direction.CW)
    }

    bar(QIAN_Y + BAR_GAP)
    bar(QIAN_Y)
    bar(QIAN_Y - BAR_GAP)
    broken(KUN_Y + BAR_GAP)
    broken(KUN_Y)
    broken(KUN_Y - BAR_GAP)
    return p
}

internal fun brighten(c: Int, amount: Float): Int = blend(c, 0xFFFFFFFF.toInt(), amount)

internal fun darken(c: Int, amount: Float): Int = blend(c, 0xFF000000.toInt(), amount)

internal fun blend(c: Int, target: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    val r = ((c shr 16 and 0xFF) + ((target shr 16 and 0xFF) - (c shr 16 and 0xFF)) * k).toInt()
    val g = ((c shr 8 and 0xFF) + ((target shr 8 and 0xFF) - (c shr 8 and 0xFF)) * k).toInt()
    val b = ((c and 0xFF) + ((target and 0xFF) - (c and 0xFF)) * k).toInt()
    val al = (c ushr 24 and 0xFF)
    return (al shl 24) or (r shl 16) or (g shl 8) or b
}
