package com.liuyao.demo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.liuyao.demo.ui.theme.LiuYaoColors
import kotlin.math.cos
import kotlin.math.sin

/**
 * 排盘页专属的“月下”空气：承接首页铜钱月轮的气质，只在卦框外沿与呼吸区出现光，
 * 不进入文字层、不跑帧循环；它是一个静态的氛围层，不是信息。
 */
@Composable
internal fun ChartAtmosphere(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // 卦框后的玉色月息：中心在卡内，但卡片玻璃会把它压成由边缘透出的微光。
        val core = Offset(w * 0.50f, h * 0.475f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    LiuYaoColors.Jade.copy(alpha = 0.11f),
                    LiuYaoColors.Gold.copy(alpha = 0.045f),
                    Color.Transparent,
                ),
                center = core,
                radius = w * 0.78f,
            ),
            radius = w * 0.78f,
            center = core,
        )
        // 左上偏青、右下偏金的两次空气折射，让光不是均匀的。
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LiuYaoColors.JadeSoft.copy(alpha = 0.055f), Color.Transparent),
                center = Offset(w * 0.13f, h * 0.30f),
                radius = w * 0.50f,
            ),
            radius = w * 0.50f,
            center = Offset(w * 0.13f, h * 0.30f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(LiuYaoColors.GoldLight.copy(alpha = 0.045f), Color.Transparent),
                center = Offset(w * 0.92f, h * 0.69f),
                radius = w * 0.48f,
            ),
            radius = w * 0.48f,
            center = Offset(w * 0.92f, h * 0.69f),
        )

        // 从首页延续下来的月轨：三段极细的弧在卦框上方与右侧掠过。
        val moon = Offset(w * 0.86f, h * 0.095f)
        for (i in 0..2) {
            val rr = w * (0.66f + i * 0.135f)
            drawArc(
                color = if (i == 1) {
                    LiuYaoColors.GoldLight.copy(alpha = 0.065f)
                } else {
                    LiuYaoColors.JadeSoft.copy(alpha = 0.060f - i * 0.012f)
                },
                startAngle = 112f + i * 4f,
                sweepAngle = 100f - i * 6f,
                useCenter = false,
                topLeft = Offset(moon.x - rr, moon.y - rr),
                size = Size(rr * 2f, rr * 2f),
                style = Stroke(width = (1.05f - i * 0.20f).dp.toPx()),
            )
        }

        // 六枚微光，沿外弧排成一爻的节奏；对应六爻，但不参与任何断读。
        for (i in 0 until 6) {
            val a = Math.toRadians((160 + i * 9).toDouble())
            val rr = w * 0.94f
            val p = Offset(moon.x + cos(a).toFloat() * rr, moon.y + sin(a).toFloat() * rr)
            drawCircle(LiuYaoColors.GoldLight.copy(alpha = 0.15f + (i % 2) * 0.05f), 2.0.dp.toPx(), p)
            drawCircle(LiuYaoColors.GoldLight.copy(alpha = 0.06f), 5.0.dp.toPx(), p)
        }
    }
}
