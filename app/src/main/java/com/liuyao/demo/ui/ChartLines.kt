package com.liuyao.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.liuyao.demo.chart.Chart
import com.liuyao.demo.chart.ChartLine
import com.liuyao.demo.ui.theme.LiuYaoColors

private val ShiYingColumn = 24.dp

@Composable
internal fun ChartLines(chart: Chart) {
    Column {
        for (position in 5 downTo 0) {
            ChartLineRow(chart.lines[position], drawDivider = position != 0)
        }
    }
}

@Composable
private fun ChartLineRow(line: ChartLine, drawDivider: Boolean = false) {
    val changed = line.changed
    Row(
        Modifier
            .fillMaxWidth()
            .height(ChartDuality.Yang.RowHeight)
            .drawBehind {
                if (drawDivider) {
                    val y = size.height - 0.25.dp.toPx()
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                LiuYaoColors.Jade.copy(alpha = 0.16f),
                                LiuYaoColors.Gold.copy(alpha = 0.11f),
                                Color.Transparent,
                            ),
                        ),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 0.5.dp.toPx(),
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            line.spirit.label,
            color = ChartDuality.Yin.Ink,
            fontSize = ChartDuality.Yin.TextSize,
            lineHeight = ChartDuality.Yin.LineHeight,
            fontWeight = ChartDuality.Yin.Weight,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(SpiritColumn),
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Text(
            line.hidden.joinToString(" ") {
                it.relative.shortLabel + it.naJia.branch.label
            },
            color = ChartDuality.Yin.Ink,
            fontSize = ChartDuality.Yin.TextSize,
            lineHeight = ChartDuality.Yin.LineHeight,
            fontWeight = ChartDuality.Yin.Weight,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(HiddenColumn),
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InnerColumnGap),
        ) {
            Text(
                line.relative.shortLabel + line.naJia.branch.label,
                modifier = Modifier.width(MainRelationColumn),
                color = if (line.value.isMoving) ChartDuality.Yang.WarmInk else ChartDuality.Yang.FocusInk,
                fontSize = ChartDuality.Yang.TextSize,
                lineHeight = ChartDuality.Yang.LineHeight,
                fontWeight = ChartDuality.Yang.Weight,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            YaoBar(
                isYang = line.value.isYang,
                color = ChartDuality.Yang.WarmInk,
                height = 12.dp,
                width = MainYaoWidth,
            )
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.width(ShiYingGroupWidth),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InnerColumnGap),
        ) {
            Box(Modifier.width(ShiYingColumn), contentAlignment = Alignment.Center) {
                if (line.isShi || line.isYing) {
                    PositionBadge(if (line.isShi) "世" else "应")
                }
            }
            Box(Modifier.width(MovingColumn), contentAlignment = Alignment.Center) {
                if (line.value.isMoving) {
                    MovingIndicator(isYang = line.value.isYang)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InnerColumnGap),
        ) {
            Text(
                if (changed != null) {
                    changed.relative.shortLabel + changed.naJia.branch.label
                } else {
                    ""
                },
                modifier = Modifier.width(ChangedRelationColumn),
                color = ChartDuality.Yang.ChangeInk,
                fontSize = ChartDuality.Yang.TextSize,
                lineHeight = ChartDuality.Yang.LineHeight,
                fontWeight = ChartDuality.Yang.Weight,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Box(Modifier.width(ChangedYaoColumn), contentAlignment = Alignment.Center) {
                if (changed != null) {
                    YaoBar(
                        isYang = line.value.isYang xor line.value.isMoving,
                        color = ChartDuality.Yang.ChangeInk,
                        height = 12.dp,
                        width = ChangedYaoColumn,
                    )
                }
            }
        }
    }
}

@Composable
private fun PositionBadge(text: String) {
    val shape = RoundedCornerShape(50)
    val isShi = text == "世"
    val background = if (isShi) {
        Brush.verticalGradient(listOf(LiuYaoColors.Jade.copy(alpha = 0.24f), LiuYaoColors.JadeDeep.copy(alpha = 0.34f)))
    } else {
        Brush.verticalGradient(listOf(LiuYaoColors.Gold.copy(alpha = 0.13f), LiuYaoColors.Gold.copy(alpha = 0.05f)))
    }
    Text(
        text,
        color = if (isShi) ChartDuality.Yang.FocusInk else ChartDuality.Yang.WarmInk,
        fontSize = ChartDuality.Yang.BadgeSize,
        lineHeight = ChartDuality.Yang.BadgeLineHeight,
        fontWeight = ChartDuality.Yang.Weight,
        modifier = Modifier
            .clip(shape)
            .background(background)
            .border(if (isShi) 0.9.dp else 0.7.dp, if (isShi) LiuYaoColors.Jade.copy(alpha = 0.55f) else LiuYaoColors.Hairline, shape)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}
