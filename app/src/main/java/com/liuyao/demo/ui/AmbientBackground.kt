package com.liuyao.demo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.liuyao.demo.ui.theme.LiuYaoColors
import kotlin.random.Random

/**
 * 夜色底：墨色渐变 + 青玉灵光 + 星点。
 *
 * 全部是静态绘制，不跑帧循环；星点用固定种子，避免每次重组换位置。
 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    val stars = remember {
        val rnd = Random(20261211)
        List(96) {
            Star(
                x = rnd.nextFloat(),
                y = rnd.nextFloat() * 0.72f,
                r = 0.6f + rnd.nextFloat() * 1.4f,
                alpha = 0.10f + rnd.nextFloat() * 0.28f,
                jade = rnd.nextFloat() < 0.62f,
            )
        }
    }
    Canvas(modifier.fillMaxSize()) {
        drawRect(
            Brush.verticalGradient(
                0f to LiuYaoColors.Night,
                0.38f to LiuYaoColors.Abyss,
                0.72f to LiuYaoColors.Deep,
                1f to LiuYaoColors.Night,
            ),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    LiuYaoColors.Jade.copy(alpha = 0.15f),
                    LiuYaoColors.JadeDeep.copy(alpha = 0.06f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.5f, size.height * 0.36f),
                radius = size.width * 0.72f,
            ),
            radius = size.width * 0.72f,
            center = Offset(size.width * 0.5f, size.height * 0.36f),
        )
        // 极淡的云纹弧线
        for (i in 0..3) {
            drawArc(
                color = LiuYaoColors.Gold.copy(alpha = 0.035f),
                startAngle = 200f + i * 12f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(-size.width * 0.15f, size.height * (0.18f + i * 0.04f)),
                size = androidx.compose.ui.geometry.Size(size.width * 1.3f, size.height * 0.9f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
            )
        }
        stars.forEach { s ->
            val color = if (s.jade) LiuYaoColors.JadeSoft else LiuYaoColors.GoldLight
            drawCircle(
                color = color.copy(alpha = s.alpha),
                radius = s.r * density,
                center = Offset(size.width * s.x, size.height * s.y),
            )
        }
        // 底部一层朱砂余温
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LiuYaoColors.Cinnabar.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(size.width * 0.82f, size.height * 0.98f),
                radius = size.width * 0.55f,
            ),
            radius = size.width * 0.55f,
            center = Offset(size.width * 0.82f, size.height * 0.98f),
        )
    }
}

private data class Star(val x: Float, val y: Float, val r: Float, val alpha: Float, val jade: Boolean)
