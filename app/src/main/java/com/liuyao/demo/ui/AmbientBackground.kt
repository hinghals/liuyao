package com.liuyao.demo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.liuyao.demo.ui.theme.LiuYaoColors
import kotlin.random.Random

/**
 * 月下轻玄学夜景：深靛底色、青玉与丁香极光、暖杏微光、月晕和星尘。
 * 全部是静态绘制，不跑帧循环；星点用固定种子，避免每次重组换位置。
 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
    val stars = remember {
        val rnd = Random(20261211)
        List(112) {
            Star(
                x = rnd.nextFloat(),
                y = rnd.nextFloat() * 0.90f,
                r = 0.5f + rnd.nextFloat() * 1.5f,
                alpha = 0.10f + rnd.nextFloat() * 0.30f,
                tone = rnd.nextInt(5),
            )
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(
            Brush.verticalGradient(
                0f to LiuYaoColors.Night,
                0.34f to LiuYaoColors.Abyss,
                0.72f to LiuYaoColors.Deep,
                1f to LiuYaoColors.Night,
            ),
        )
        // 青玉极光：左上主光源
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LiuYaoColors.Jade.copy(alpha = 0.22f), LiuYaoColors.JadeDeep.copy(alpha = 0.09f), Color.Transparent),
                center = Offset(w * 0.22f, h * 0.16f),
                radius = w * 0.78f,
            ),
            radius = w * 0.78f,
            center = Offset(w * 0.22f, h * 0.16f),
        )
        // 丁香与天青：右上空气感
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LiuYaoColors.Lilac.copy(alpha = 0.17f), LiuYaoColors.Sky.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(w * 0.90f, h * 0.18f),
                radius = w * 0.62f,
            ),
            radius = w * 0.62f,
            center = Offset(w * 0.90f, h * 0.18f),
        )
        // 暖杏：左下余温
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LiuYaoColors.Apricot.copy(alpha = 0.13f), LiuYaoColors.Cinnabar.copy(alpha = 0.04f), Color.Transparent),
                center = Offset(w * 0.12f, h * 0.90f),
                radius = w * 0.55f,
            ),
            radius = w * 0.55f,
            center = Offset(w * 0.12f, h * 0.90f),
        )
        // 珊瑚：右下一点灵动
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LiuYaoColors.Cinnabar.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(w * 0.88f, h * 0.96f),
                radius = w * 0.46f,
            ),
            radius = w * 0.46f,
            center = Offset(w * 0.88f, h * 0.96f),
        )
        // 月晕与云纹弧线
        val moon = Offset(w * 0.82f, h * 0.12f)
        drawCircle(LiuYaoColors.Moon.copy(alpha = 0.055f), w * 0.25f, moon, style = Stroke(width = 1.1.dp.toPx()))
        drawCircle(LiuYaoColors.JadeSoft.copy(alpha = 0.06f), w * 0.32f, moon, style = Stroke(width = 0.8.dp.toPx()))
        for (i in 0..3) {
            drawArc(
                color = if (i % 2 == 0) LiuYaoColors.JadeSoft.copy(alpha = 0.045f) else LiuYaoColors.GoldLight.copy(alpha = 0.035f),
                startAngle = 198f + i * 12f,
                sweepAngle = 124f,
                useCenter = false,
                topLeft = Offset(-w * 0.15f, h * (0.16f + i * 0.04f)),
                size = Size(w * 1.3f, h * 0.9f),
                style = Stroke(width = 1f),
            )
        }
        // 星尘：五种色调，较大的星带柔和光晕
        stars.forEach { s ->
            val color = when (s.tone) {
                0 -> LiuYaoColors.JadeSoft
                1 -> LiuYaoColors.GoldLight
                2 -> LiuYaoColors.Lilac
                3 -> LiuYaoColors.Sky
                else -> LiuYaoColors.Apricot
            }
            val center = Offset(w * s.x, h * s.y)
            if (s.r > 1.35f) {
                drawCircle(color.copy(alpha = s.alpha * 0.16f), s.r * density * 2.4f, center)
            }
            drawCircle(color.copy(alpha = s.alpha), s.r * density, center)
        }
    }
}

private data class Star(val x: Float, val y: Float, val r: Float, val alpha: Float, val tone: Int)
