package com.liuyao.demo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * 六爻图示：**初爻在下**，逐爻向上。
 *
 * - 阳爻一条实线、朱砂；阴爻两条短横（中间断开）、墨色；
 * - 动爻在老爻后面标一个记号：老阳 `○`（朱砂空心圈）、老阴 `×`（墨黑叉）；
 * - 还没有的爻画一条很淡的横线占位。
 *
 * **动效**（本文件负责）：
 * 1. 新爻**原地淡入**（不位移、不变粗细，300ms 对称缓动）；
 * 2. 老爻的 ○/× 标记**延后**出现（等爻线基本落位），像"定睛再看"。
 *
 * 布局：六条爻线的左端对齐、整体水平居中；动爻记号挂在右侧，不参与居中。
 */
@Composable
fun HexagramView(
    labels: List<String>,
    modifier: Modifier = Modifier,
    /** 整体不透明度：和铜钱动画叠在同一块画布上时用。 */
    alpha: Float = 1f,
) {
    fun tint(c: Color) = c.copy(alpha = c.alpha * alpha.coerceIn(0f, 1f))

    val yang = tint(MaterialTheme.colorScheme.primary)     // 阳：朱砂
    val yin = tint(MaterialTheme.colorScheme.onSurface)    // 阴：墨
    val placeholder = tint(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

    // 新爻的浮现进度：0 = 还没开始，1 = 完全落位。
    // 关键：按**爻数**重建动画对象，这样新爻出现的第一帧就是 0——
    // 否则它会先以 1f 画一帧（"闪一下"），再由 effect 拉回 0 重新淡入。
    val reveal = remember(labels.size) { Animatable(if (labels.isEmpty()) 1f else 0f) }

    LaunchedEffect(labels.size) {
        if (labels.isEmpty()) return@LaunchedEffect
        // 安静地淡入：对称缓动（慢起、慢收），不用弹簧——弹簧起手太快，看起来像"弹"一下
        reveal.animateTo(1f, tween(durationMillis = 300, easing = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)))
    }

    Canvas(modifier = modifier) {
        val slots = 6
        val gap = size.height / slots
        val barH = gap * 0.26f

        // 六条爻线本身水平居中；动爻记号挂在线的右侧，不参与居中
        val barW = size.width * 0.58f
        val markR = barH * 0.42f
        val left = (size.width - barW) / 2f
        val markX = left + barW + size.width * 0.06f + markR

        val revealNow = reveal.value
        val newest = labels.size - 1

        for (i in 0 until slots) {
                val cy = size.height - gap * (i + 0.5f)
                val label = labels.getOrNull(i)

                if (label == null) {
                    drawLine(
                        placeholder,
                        Offset(left, cy),
                        Offset(left + barW, cy),
                        barH * 0.5f,
                        StrokeCap.Round,
                    )
                    continue
                }

                // 只有最新一爻做浮现动画
                val isNewest = i == newest && revealNow < 1f
                val lineAlpha = if (isNewest) revealNow else 1f
                // 老爻记号延后：等爻线到位 40% 再开始出现
                val markAlpha = if (isNewest) {
                    ((revealNow - 0.4f) / 0.6f).coerceIn(0f, 1f)
                } else {
                    1f
                }

                // 新爻：先画占位线并按同样节奏淡出，与真爻交叉过渡——
                // 否则占位线会先消失、真爻再从 0 淡入，中间几帧是"空一下"，看着像弹跳。
                if (isNewest) {
                    drawLine(
                        placeholder.copy(alpha = placeholder.alpha * (1f - revealNow)),
                        Offset(left, cy),
                        Offset(left + barW, cy),
                        barH * 0.5f,
                        StrokeCap.Round,
                    )
                }

                val color = if (label.endsWith("阳")) yang else yin
                val c = color.copy(alpha = color.alpha * lineAlpha)

                if (label.endsWith("阴")) {
                    val seg = barW * 0.42f
                    drawLine(c, Offset(left, cy), Offset(left + seg, cy), barH, StrokeCap.Round)
                    drawLine(c, Offset(left + barW - seg, cy), Offset(left + barW, cy), barH, StrokeCap.Round)
                } else {
                    drawLine(c, Offset(left, cy), Offset(left + barW, cy), barH, StrokeCap.Round)
                }

                when (label) {
                    // 老阳：朱砂空心圈
                    "老阳" -> drawCircle(
                        yang.copy(alpha = yang.alpha * markAlpha),
                        barH * 0.42f,
                        Offset(markX, cy),
                        style = Stroke(width = barH * 0.16f),
                    )
                    // 老阴：墨黑叉
                    "老阴" -> {
                        val r = barH * 0.36f
                        val mc = yin.copy(alpha = yin.alpha * markAlpha)
                        drawLine(mc, Offset(markX - r, cy - r), Offset(markX + r, cy + r), barH * 0.16f, StrokeCap.Round)
                        drawLine(mc, Offset(markX - r, cy + r), Offset(markX + r, cy - r), barH * 0.16f, StrokeCap.Round)
                    }
                }
            }
    }
}
