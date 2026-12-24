package com.liuyao.demo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.liuyao.demo.ui.theme.LiuYaoColors

/**
 * 卦成卡片：呈现六爻与爻名，把所问入口放在这里，不显示卦名/卦辞。
 * 这是产品边界：当前只做“摇与记”，不做占断。
 */
@Composable
fun ResultOverlay(
    lines: List<String>,
    topic: String,
    onTopicChange: (String) -> Unit,
    onChart: () -> Unit,
    onReset: () -> Unit,
) {
    var showTopicDialog by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .background(LiuYaoColors.Night.copy(alpha = 0.70f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("卦 成", style = MaterialTheme.typography.displaySmall, color = LiuYaoColors.GoldLight)
                Spacer(Modifier.height(6.dp))
                Text(
                    "请已落定 · 心有所问",
                    style = MaterialTheme.typography.bodySmall,
                    color = LiuYaoColors.Mist,
                )
                Spacer(Modifier.height(24.dp))
                for (i in 5 downTo 0) {
                    val label = lines.getOrNull(i) ?: continue
                    ResultYaoRow(
                        label = label,
                        position = i,
                    )
                    if (i != 0) Spacer(Modifier.height(14.dp))
                }
                Spacer(Modifier.height(20.dp))
                TopicPrompt(
                    topic = topic,
                    onClick = { showTopicDialog = true },
                    placeholder = "输入所问之事",
                    placeholderStyle = MaterialTheme.typography.labelLarge,
                    placeholderColor = LiuYaoColors.Gold.copy(alpha = 0.82f),
                    filledStyle = MaterialTheme.typography.bodySmall,
                    filledColor = LiuYaoColors.Moon,
                )
                Spacer(Modifier.height(24.dp))
                SealButton(
                    text = "排 盘",
                    enabled = true,
                    onClick = onChart,
                    height = 56,
                )
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                    Text("重摇", style = MaterialTheme.typography.bodyMedium, color = LiuYaoColors.JadeSoft)
                }
            }
        }
        if (showTopicDialog) {
            TopicInputDialog(
                initialTopic = topic,
                onDismiss = { showTopicDialog = false },
                onConfirm = {
                    onTopicChange(it)
                    showTopicDialog = false
                },
            )
        }
    }
}

@Composable
private fun ResultYaoRow(label: String, position: Int) {
    val yin = label.endsWith("阴")
    val changing = label.startsWith("老")
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            lineName(position, yin),
            style = MaterialTheme.typography.bodySmall,
            color = LiuYaoColors.Mist,
            modifier = Modifier.width(42.dp),
        )
        Canvas(
            Modifier
                .width(210.dp)
                .height(18.dp),
        ) {
            val cy = size.height / 2f
            val bar = size.width * 0.88f
            val left = (size.width - bar) / 2f
            val color = LiuYaoColors.GoldLight
            if (yin) {
                val seg = bar * 0.40f
                drawLine(color, Offset(left, cy), Offset(left + seg, cy), 2.4.dp.toPx(), StrokeCap.Round)
                drawLine(color, Offset(left + bar - seg, cy), Offset(left + bar, cy), 2.4.dp.toPx(), StrokeCap.Round)
            } else {
                drawLine(color, Offset(left, cy), Offset(left + bar, cy), 2.4.dp.toPx(), StrokeCap.Round)
            }
        }
        Box(
            Modifier
                .width(20.dp)
                .height(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (changing) {
                Box(Modifier.size(5.dp).background(LiuYaoColors.Cinnabar, CircleShape))
            }
        }
    }
}

/** 爻名：初/二/三/四/五/上 + 九/六。 */
private fun lineName(position: Int, yin: Boolean): String {
    val number = if (yin) "六" else "九"
    val positions = arrayOf("初", "二", "三", "四", "五", "上")
    return if (position == 0 || position == 5) {
        "${positions[position]}$number"
    } else {
        "$number${positions[position]}"
    }
}

/** 小尺寸的错误提示条，给保存失败/传感器异常用。 */
@Composable
fun ErrorBanner(message: String, onRetry: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(LiuYaoColors.Deep)
            .border(1.dp, LiuYaoColors.Cinnabar.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(2.dp).height(20.dp).background(LiuYaoColors.Cinnabar))
        Spacer(Modifier.width(10.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = LiuYaoColors.Mist,
            modifier = Modifier.weight(1f),
        )
        if (onRetry != null) {
            TextButton(onClick = onRetry) {
                Text("重试", color = LiuYaoColors.Cinnabar)
            }
        }
    }
}
