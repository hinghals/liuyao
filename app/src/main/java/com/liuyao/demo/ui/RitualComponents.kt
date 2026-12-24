package com.liuyao.demo.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.liuyao.demo.ui.theme.LiuYaoColors
import com.liuyao.demo.ui.theme.LiuYaoDimens

/** 六爻进度：初爻在下，逐爻向上。 */
@Composable
fun YaoProgress(
    lines: List<String>,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val rowH = if (compact) 18.dp else 22.dp
    val width = if (compact) 180.dp else 210.dp
    Canvas(modifier.height(rowH * 6).widthIn(width)) {
        val gap = size.height / 6f
        val barW = size.width * 0.78f
        val barH = if (compact) 5f else 7f
        val left = (size.width - barW) / 2f
        val activeBrush = Brush.horizontalGradient(
            listOf(LiuYaoColors.GoldLight, LiuYaoColors.Apricot, LiuYaoColors.JadeSoft),
            startX = left,
            endX = left + barW,
        )
        for (i in 0 until 6) {
            val cy = size.height - gap * (i + 0.5f)
            val label = lines.getOrNull(i)
            if (label == null) {
                drawLine(
                    color = LiuYaoColors.Jade.copy(alpha = 0.16f),
                    start = Offset(left, cy),
                    end = Offset(left + barW, cy),
                    strokeWidth = barH,
                    cap = StrokeCap.Round,
                )
                continue
            }
            val yin = label.endsWith("阴")
            if (yin) {
                val sel = barW * 0.4f
                drawLine(activeBrush, Offset(left, cy), Offset(left + sel, cy), barH, StrokeCap.Round)
                drawLine(activeBrush, Offset(left + barW - sel, cy), Offset(left + barW, cy), barH, StrokeCap.Round)
            } else {
                drawLine(activeBrush, Offset(left, cy), Offset(left + barW, cy), barH, StrokeCap.Round)
            }
        }
    }
}

/** 朱砂印章主按钮。 */
@Composable
fun SealButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Int = 64,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.97f else 1f, label = "sealScale")
    val shape = RoundedCornerShape(LiuYaoDimens.ButtonRadius)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(LiuYaoColors.CinnabarGlow, LiuYaoColors.Cinnabar, LiuYaoColors.CinnabarDeep),
                    start = Offset.Zero,
                    end = Offset(900f, 420f),
                ),
            )
            .border(1.dp, LiuYaoColors.Moon.copy(alpha = if (enabled) 0.30f else 0.14f), shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height((height - 12).dp)
                .border(0.7.dp, LiuYaoColors.Moon.copy(alpha = 0.10f), RoundedCornerShape(LiuYaoDimens.ButtonRadius))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge,
                color = LiuYaoColors.Moon,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 玻璃卡片容器：结果页/错误条共用。 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(LiuYaoDimens.CardRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LiuYaoColors.GlassTop, LiuYaoColors.GlassBottom)))
            .border(1.dp, LiuYaoColors.GlassBorder, shape)
            .padding(24.dp),
    ) {
        content()
    }
}

/** 未使用但保留给 UI 状态条：一条极细的金线。 */
@Composable
fun GoldHairline(modifier: Modifier = Modifier, color: Color = LiuYaoColors.Gold.copy(alpha = 0.35f)) {
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(color, Offset(0f, 0f), Offset(size.width, 0f), 1f, StrokeCap.Round)
    }
}
