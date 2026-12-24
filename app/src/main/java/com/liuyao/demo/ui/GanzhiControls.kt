package com.liuyao.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liuyao.demo.chart.EarthlyBranch
import com.liuyao.demo.chart.GanzhiBasis
import com.liuyao.demo.chart.HeavenlyStem
import com.liuyao.demo.ui.theme.LiuYaoColors

private enum class GanzhiField { MONTH_BRANCH, DAY_STEM, DAY_BRANCH }

/**
 * 地支方图：四边顺时针为 寅→卯→辰→巳→午→未→申→酉→戌→亥→子→丑。
 * 四角：左下寅、左上巳、右上申、右下亥；中间四格留空。
 */
private val BranchPickerGrid = listOf(
    listOf("巳", "午", "未", "申"),
    listOf("辰", null, null, "酉"),
    listOf("卯", null, null, "戌"),
    listOf("寅", "丑", "子", "亥"),
)

/**
 * 天干方图：与上面对应的十二个位置一一配对（阳干配阳支、阴干配阴支）。
 * 四边顺时针为 甲→乙→戊→丁→丙→己→庚→辛→戊→癸→壬→己；戊、己各出现两次。
 */
private val StemPickerGrid = listOf(
    listOf("丁", "丙", "己", "庚"),
    listOf("戊", null, null, "辛"),
    listOf("乙", null, null, "戊"),
    listOf("甲", "己", "壬", "癸"),
)

/**
 * 起卦时间下方的一行干支调整：月支、日干、日支。
 * 点某个字段会打开对应选择框；这里只改三项干支依据，不修改时间。
 */
@Composable
fun GanzhiAdjustRow(
    basis: GanzhiBasis,
    onMonthBranch: (EarthlyBranch) -> Unit,
    onDayStem: (HeavenlyStem) -> Unit,
    onDayBranch: (EarthlyBranch) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editing by remember { mutableStateOf<GanzhiField?>(null) }
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GanzhiValueCell(
            label = "月支",
            value = basis.monthBranch.label,
            onClick = { editing = GanzhiField.MONTH_BRANCH },
            modifier = Modifier.weight(1f),
        )
        GanzhiValueCell(
            label = "日干",
            value = basis.dayStem.label,
            onClick = { editing = GanzhiField.DAY_STEM },
            modifier = Modifier.weight(1f),
        )
        GanzhiValueCell(
            label = "日支",
            value = basis.dayBranch.label,
            onClick = { editing = GanzhiField.DAY_BRANCH },
            modifier = Modifier.weight(1f),
        )
    }

    when (editing) {
        GanzhiField.MONTH_BRANCH -> GanzhiChoiceDialog(
            title = "月支",
            grid = BranchPickerGrid,
            selected = basis.monthBranch.label,
            onSelect = { label ->
                onMonthBranch(EarthlyBranch.entries.first { it.label == label })
                editing = null
            },
            onDismiss = { editing = null },
        )

        GanzhiField.DAY_STEM -> GanzhiChoiceDialog(
            title = "日干",
            grid = StemPickerGrid,
            selected = basis.dayStem.label,
            onSelect = { label ->
                onDayStem(HeavenlyStem.entries.first { it.label == label })
                editing = null
            },
            onDismiss = { editing = null },
        )

        GanzhiField.DAY_BRANCH -> GanzhiChoiceDialog(
            title = "日支",
            grid = BranchPickerGrid,
            selected = basis.dayBranch.label,
            onSelect = { label ->
                onDayBranch(EarthlyBranch.entries.first { it.label == label })
                editing = null
            },
            onDismiss = { editing = null },
        )

        null -> Unit
    }
}

@Composable
private fun GanzhiValueCell(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .height(38.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LiuYaoColors.GlassTop, LiuYaoColors.GlassBottom)))
            .border(0.8.dp, LiuYaoColors.GlassBorder, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = LiuYaoColors.Gold, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(5.dp))
            Text(
                value,
                color = LiuYaoColors.Moon,
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun GanzhiChoiceDialog(
    title: String,
    grid: List<List<String?>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LiuYaoColors.Deep,
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 0.dp,
        title = {
            Text("选择$title", color = LiuYaoColors.GoldLight, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, LiuYaoColors.GlassBorder, RoundedCornerShape(20.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                grid.forEach { rowOptions ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowOptions.forEach { option ->
                            if (option == null) {
                                Spacer(Modifier.weight(1f).aspectRatio(1f))
                            } else {
                                GanzhiOption(
                                    text = option,
                                    selected = option == selected,
                                    onClick = { onSelect(option) },
                                    modifier = Modifier.weight(1f).aspectRatio(1f),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = LiuYaoColors.JadeSoft)
            }
        },
    )
}

@Composable
private fun GanzhiOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(
                if (selected) {
                    Brush.verticalGradient(listOf(LiuYaoColors.Jade.copy(alpha = 0.28f), LiuYaoColors.JadeDeep.copy(alpha = 0.38f)))
                } else {
                    Brush.verticalGradient(listOf(LiuYaoColors.GlassTop, LiuYaoColors.GlassBottom))
                },
            )
            .border(
                if (selected) 1.2.dp else 0.7.dp,
                if (selected) LiuYaoColors.Jade else LiuYaoColors.GlassBorder,
                shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) LiuYaoColors.Moon else LiuYaoColors.Mist,
            fontSize = 17.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            textAlign = TextAlign.Center,
        )
    }
}
