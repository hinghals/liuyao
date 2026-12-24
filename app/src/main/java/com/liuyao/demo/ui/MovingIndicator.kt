package com.liuyao.demo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * 动爻标记：○（老阳）与 ×（老阴）在同一正方形边界内用同一条描边绘制，
 * 再在同一画布、同一垂直轴 cy 上追加箭头。三笔都不再依赖 U+25CB / U+00D7 / U+2192
 * 各自的字形宽度与基线，因此有世/应时也不会被固定槽宽挤压或偏移。
 */
@Composable
internal fun MovingIndicator(isYang: Boolean, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .width(MovingColumn)
            .height(ChartDuality.Yin.RowHeight)
            .semantics { contentDescription = if (isYang) "阳动变阴" else "阴动变阳" },
    ) {
        val stroke = 1.8.dp.toPx()
        val cy = size.height / 2f
        val glyph = 13.4.dp.toPx()
        val radius = glyph / 2f
        val iconCenter = Offset(radius, cy)
        val motionInk = ChartDuality.Yang.MotionInk
        val changeInk = ChartDuality.Yang.ChangeInk

        if (isYang) {
            drawCircle(
                color = motionInk,
                radius = radius - stroke / 2f,
                center = iconCenter,
                style = Stroke(width = stroke),
            )
        } else {
            // 圆与叉占用同一个 13.4dp 外接方框，端点圆帽也包含在内。
            val arm = radius - stroke / 2f
            drawLine(motionInk, Offset(radius - arm, cy - arm), Offset(radius + arm, cy + arm), stroke, StrokeCap.Round)
            drawLine(motionInk, Offset(radius - arm, cy + arm), Offset(radius + arm, cy - arm), stroke, StrokeCap.Round)
        }

        // 箭头始终与图标同 cy、同描边，固定长度与箭头角度，位置不再随前面的字形宽度变化。
        val arrowStart = glyph + 3.dp.toPx()
        val arrowEnd = size.width - 0.8.dp.toPx()
        val head = 4.2.dp.toPx()
        drawLine(changeInk, Offset(arrowStart, cy), Offset(arrowEnd, cy), stroke, StrokeCap.Round)
        drawLine(changeInk, Offset(arrowEnd - head, cy - head), Offset(arrowEnd, cy), stroke, StrokeCap.Round)
        drawLine(changeInk, Offset(arrowEnd - head, cy + head), Offset(arrowEnd, cy), stroke, StrokeCap.Round)
    }
}
