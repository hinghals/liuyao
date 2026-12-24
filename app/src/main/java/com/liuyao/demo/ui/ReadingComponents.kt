package com.liuyao.demo.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liuyao.demo.chart.ChartRules
import com.liuyao.demo.ui.theme.LiuYaoColors
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DateTimeText = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm:ss", Locale.CHINA)

fun formatReadingTime(value: LocalDateTime): String = value.format(DateTimeText)

fun yaoPositionLabel(position: Int): String =
    arrayOf("初爻", "二爻", "三爻", "四爻", "五爻", "上爻")[position]

@Composable
fun ReadingTopBar(title: String, subtitle: String, onBack: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BackPill(onBack)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = LiuYaoColors.Moon)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = LiuYaoColors.Mist)
        }
    }
}

/** 手动指定页用的单行标题，不显示副标题。 */
@Composable
fun CompactReadingTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackPill(onBack)
        Spacer(Modifier.width(14.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = LiuYaoColors.Moon)
    }
}

@Composable
private fun BackPill(onBack: () -> Unit) {
    val shape = RoundedCornerShape(50)
    TextButton(onClick = onBack, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(44.dp)) {
        Text(
            "‹ 返回",
            color = LiuYaoColors.JadeSoft,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .clip(shape)
                .background(LiuYaoColors.Jade.copy(alpha = 0.10f))
                .border(0.7.dp, LiuYaoColors.Jade.copy(alpha = 0.28f), shape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

/** 一爻卦画；动爻以朱砂点标出。 */
@Composable
fun YaoBar(
    isYang: Boolean,
    modifier: Modifier = Modifier,
    color: Color = LiuYaoColors.GoldLight,
    moving: Boolean = false,
    height: Dp = 14.dp,
    width: Dp = 52.dp,
) {
    Canvas(modifier.width(width).height(height)) {
        val cy = size.height / 2f
        val stroke = (height.toPx() * 0.24f).coerceAtLeast(2.dp.toPx())
        // 极轻的同色光晕垫在爻画下方：只增加月下玉金的温润，不改变线宽与几何对齐。
        val halo = color.copy(alpha = 0.15f)
        val haloStroke = stroke + 3.6.dp.toPx()
        if (isYang) {
            drawLine(halo, Offset(0f, cy), Offset(size.width, cy), haloStroke, StrokeCap.Round)
            drawLine(color, Offset(0f, cy), Offset(size.width, cy), stroke, StrokeCap.Round)
        } else {
            val gap = size.width * 0.18f
            val center = size.width / 2f
            drawLine(halo, Offset(0f, cy), Offset(center - gap / 2f, cy), haloStroke, StrokeCap.Round)
            drawLine(halo, Offset(center + gap / 2f, cy), Offset(size.width, cy), haloStroke, StrokeCap.Round)
            drawLine(color, Offset(0f, cy), Offset(center - gap / 2f, cy), stroke, StrokeCap.Round)
            drawLine(color, Offset(center + gap / 2f, cy), Offset(size.width, cy), stroke, StrokeCap.Round)
        }
        if (moving) drawCircle(LiuYaoColors.Cinnabar, stroke * 0.72f, Offset(size.width / 2f, cy))
    }
}

@Composable
fun ReadingTimeField(
    value: LocalDateTime,
    zoneId: ZoneId,
    modifier: Modifier = Modifier,
    editable: Boolean = true,
    onPicked: ((LocalDateTime) -> Unit)? = null,
    onUseCurrent: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("起卦时间", style = MaterialTheme.typography.labelSmall, color = LiuYaoColors.Gold)
            Spacer(Modifier.height(3.dp))
            Text(formatReadingTime(value), style = MaterialTheme.typography.titleMedium, color = LiuYaoColors.Moon)
            Text("时区 ${zoneId.id}", style = MaterialTheme.typography.labelSmall, color = LiuYaoColors.Muted)
        }
        if (editable && onPicked != null) {
            if (onUseCurrent != null) {
                TimeAction("当前", onUseCurrent)
            }
            TimeAction("调整", onClick = { openDateTimePicker(context, value, onPicked) })
        }
    }
}

/** 手动指定页用的单行起卦时间，不显示解释文字和时区说明。 */
@Composable
fun CompactReadingTimeField(
    value: LocalDateTime,
    onPicked: (LocalDateTime) -> Unit,
    onUseCurrent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LiuYaoColors.GlassTop, LiuYaoColors.GlassBottom)))
            .border(1.dp, LiuYaoColors.GlassBorder, shape)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimeAction("当前", onUseCurrent, Modifier.width(58.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(
                formatReadingTime(value),
                style = MaterialTheme.typography.bodyMedium,
                color = LiuYaoColors.Moon,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
        TimeAction("调整", { openDateTimePicker(context, value, onPicked) }, Modifier.width(58.dp))
    }
}

@Composable
private fun TimeAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .height(40.dp)
            .clip(shape)
            .background(LiuYaoColors.Jade.copy(alpha = 0.10f))
            .border(0.7.dp, LiuYaoColors.Jade.copy(alpha = 0.26f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = LiuYaoColors.JadeSoft,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

private fun openDateTimePicker(
    context: android.content.Context,
    current: LocalDateTime,
    onPicked: (LocalDateTime) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val dialog = DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    onPicked(LocalDateTime.of(year, month + 1, day, hour, minute))
                },
                current.hour,
                current.minute,
                true,
            ).show()
        },
        current.year,
        current.monthValue - 1,
        current.dayOfMonth,
    )
    dialog.datePicker.minDate = LocalDate.of(ChartRules.YEAR_MIN, 1, 1)
        .atStartOfDay(zone).plusHours(12).toInstant().toEpochMilli()
    dialog.datePicker.maxDate = LocalDate.of(ChartRules.YEAR_MAX, 12, 31)
        .atStartOfDay(zone).plusHours(12).toInstant().toEpochMilli()
    dialog.show()
}

@Composable
fun ReadingFooter(text: String = "京房八宫纳甲 · 规则 ${ChartRules.VERSION}") {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.labelSmall,
        color = LiuYaoColors.Muted,
        textAlign = TextAlign.Center,
    )
}
