package com.liuyao.demo.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.liuyao.demo.application.CoinPose
import com.liuyao.demo.application.CoinSeat
import com.liuyao.demo.ui.theme.LiuYaoColors
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 卦盘：光晕、星轨、六爻刻度、三枚铜钱。
 *
 * 静候时不跑帧循环；只有 active（摇动/收卦/提交）才让灵光呼吸。
 * 摇动中的真实铜钱由 [CoinField] 叠在同一个 Box 里，静态币只是静候占位。
 */
@Composable
fun RitualOrb(
    lines: List<String>,
    active: Boolean,
    committing: Boolean,
    poses: () -> List<CoinPose>,
    seats: List<CoinSeat>,
    coinRadius: Float,
    holeRatio: Float,
    modifier: Modifier = Modifier,
) {
    val glow = remember { Animatable(0.42f) }
    LaunchedEffect(active) {
        if (!active) {
            glow.snapTo(0.42f)
            return@LaunchedEffect
        }
        while (isActive) {
            glow.animateTo(1f, tween(2200, easing = LinearEasing))
            glow.animateTo(0.5f, tween(2200, easing = LinearEasing))
        }
    }

    val stars = remember {
        val rnd = Random(7)
        List(18) { Triple(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = minOf(size.width, size.height) / 2f * 0.94f
            val g = glow.value

            // 灵光
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        LiuYaoColors.Jade.copy(alpha = 0.10f + 0.08f * g),
                        Color.Transparent,
                    ),
                    center = c,
                    radius = r * 1.12f,
                ),
                radius = r * 1.12f,
                center = c,
            )

            // 三层环
            drawCircle(LiuYaoColors.Gold.copy(alpha = 0.22f + 0.10f * g), r * 0.98f, c, style = Stroke(1.2f))
            drawCircle(LiuYaoColors.Gold.copy(alpha = 0.13f), r * 0.88f, c, style = Stroke(1f))
            drawCircle(LiuYaoColors.Jade.copy(alpha = 0.12f + 0.08f * g), r * 0.72f, c, style = Stroke(1f))

            // 六爻刻度
            val filled = lines.size
            for (i in 0 until 6) {
                val angle = Math.toRadians((-90 + i * 60).toDouble())
                val on = i < filled
                val start = r * (0.91f - if (on) 0.03f else 0f)
                val end = r * 0.995f
                drawLine(
                    color = if (on) LiuYaoColors.GoldLight else LiuYaoColors.Gold.copy(alpha = 0.16f),
                    start = Offset(c.x + cos(angle).toFloat() * start, c.y + sin(angle).toFloat() * start),
                    end = Offset(c.x + cos(angle).toFloat() * end, c.y + sin(angle).toFloat() * end),
                    strokeWidth = if (on) 4.2f else 1.4f,
                    cap = StrokeCap.Round,
                )
            }

            // 星轨：14 个点，固定
            val pts = List(14) { i ->
                val a = Math.toRadians(-90 + i * 360.0 / 14)
                val rr = r * (0.58f + stars[i % stars.size].third * 0.18f)
                Offset(c.x + cos(a).toFloat() * rr, c.y + sin(a).toFloat() * rr)
            }
            for (i in 0 until pts.size - 1) {
                if (i % 3 != 1) {
                    drawLine(
                        color = LiuYaoColors.Jade.copy(alpha = 0.12f + 0.05f * g),
                        start = pts[i],
                        end = pts[i + 1],
                        strokeWidth = 1f,
                    )
                }
            }
            pts.forEach { p -> drawCircle(LiuYaoColors.JadeSoft.copy(alpha = 0.38f), 2.2f, p) }

            // 中央六爻水印
            val yaoW = r * 0.50f
            val yaoH = 6f
            val gap = r * 0.13f
            for (i in 0 until 6) {
                val y = c.y + (i - 2.5f) * gap
                val yin = lines.getOrNull(i)?.endsWith("阴") ?: (i < 3)
                val color = LiuYaoColors.Gold.copy(alpha = if (lines.isEmpty()) 0.16f else 0.26f)
                drawYao(Offset(c.x, y), yaoW, yaoH, yin, color)
            }

            // 静候三币
            if (!active && !committing) {
                val coinR = r * 0.26f
                drawStylizedCoin(Offset(c.x, c.y - r * 0.44f), coinR, 0.96f)
                drawStylizedCoin(Offset(c.x + r * 0.40f, c.y + r * 0.30f), coinR * 0.94f, 0.88f)
                drawStylizedCoin(Offset(c.x - r * 0.40f, c.y + r * 0.30f), coinR * 0.94f, 0.88f)
            }

            // 活跃粒子
            if (active) {
                val rnd = Random(11)
                repeat(22) {
                    val a = rnd.nextFloat() * Math.PI * 2
                    val rr = r * (0.34f + rnd.nextFloat() * 0.58f)
                    val x = c.x + cos(a).toFloat() * rr
                    val y = c.y + sin(a).toFloat() * rr
                    drawCircle(
                        color = LiuYaoColors.GoldLight.copy(alpha = 0.10f + 0.18f * rnd.nextFloat()),
                        radius = 1.2f + rnd.nextFloat() * 1.6f,
                        center = Offset(x, y),
                    )
                }
            }
        }

        if (active || committing) {
            CoinField(
                poses = poses,
                alpha = { 1f },
                seats = seats,
                coinRadius = coinRadius,
                holeRatio = holeRatio,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun DrawScope.drawYao(center: Offset, width: Float, height: Float, yin: Boolean, color: Color) {
    if (yin) {
        val gap = width * 0.18f
        val seg = (width - gap) / 2f
        drawLine(color, Offset(center.x - width / 2f, center.y), Offset(center.x - width / 2f + seg, center.y), height, StrokeCap.Round)
        drawLine(color, Offset(center.x + width / 2f - seg, center.y), Offset(center.x + width / 2f, center.y), height, StrokeCap.Round)
    } else {
        drawLine(color, Offset(center.x - width / 2f, center.y), Offset(center.x + width / 2f, center.y), height, StrokeCap.Round)
    }
}

private fun DrawScope.drawStylizedCoin(center: Offset, radius: Float, alpha: Float) {
    val outer = radius
    val inner = radius * 0.92f
    drawCircle(LiuYaoColors.GoldDeep.copy(alpha = 0.75f * alpha), outer, center)
    drawCircle(LiuYaoColors.Gold.copy(alpha = 0.95f * alpha), inner, center)
    drawCircle(LiuYaoColors.GoldLight.copy(alpha = 0.55f * alpha), inner * 0.82f, center, style = Stroke(1.5f))
    val h = radius * 0.36f
    drawRect(
        color = LiuYaoColors.Abyss,
        topLeft = Offset(center.x - h, center.y - h),
        size = Size(h * 2, h * 2),
    )
    drawRect(
        color = LiuYaoColors.GoldLight.copy(alpha = 0.65f * alpha),
        topLeft = Offset(center.x - h, center.y - h),
        size = Size(h * 2, h * 2),
        style = Stroke(1.2f),
    )
}
