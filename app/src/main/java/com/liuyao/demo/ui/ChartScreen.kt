package com.liuyao.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liuyao.demo.chart.Chart
import com.liuyao.demo.ui.theme.LiuYaoColors
import com.liuyao.demo.ui.theme.LiuYaoDimens
import com.liuyao.demo.ui.theme.LiuYaoSans

internal val SpiritColumn = 32.dp
internal val HiddenColumn = 32.dp
internal val MainRelationColumn = 36.dp
internal val MainYaoWidth = 30.dp
internal val MovingColumn = 30.dp
internal val ShiYingGroupWidth = 56.dp
internal val ChangedRelationColumn = 36.dp
internal val ChangedYaoColumn = 26.dp
internal val InnerColumnGap = 2.dp
internal val ChartPanelGutter = 16.dp

@Composable
fun ChartScreen(
    chart: Chart,
    topic: String,
    note: String = "",
    onNoteChange: (String) -> Unit = {},
    onTopicChange: (String) -> Unit = {},
) {
    var showNoteDialog by remember { mutableStateOf(false) }
    var showTopicDialog by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        AmbientBackground()
        ChartAtmosphere()
        CompositionLocalProvider(
            LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = LiuYaoSans, letterSpacing = 0.sp),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                ReadingRequestCard(chart, topic, onEditTopic = { showTopicDialog = true })
                ChartCorePanel(chart)
                NoteArea(note, onEdit = { showNoteDialog = true })
            }
            if (showNoteDialog) {
                TopicInputDialog(
                    initialTopic = note,
                    onDismiss = { showNoteDialog = false },
                    onConfirm = {
                        onNoteChange(it)
                        showNoteDialog = false
                    },
                    title = "备注",
                    placeholder = "写下断卦备注…",
                    hint = "",
                    maxLength = 160,
                )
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
}

@Composable
internal fun ChartPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(LiuYaoDimens.CardRadius)
    Box(
        modifier
            .fillMaxWidth()
            .shadow(18.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LiuYaoColors.GlassTop, LiuYaoColors.GlassBottom)))
            .drawBehind {
                // 月色在卡面左上化开的一层内光，只做材质，不改变文字对比。
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(LiuYaoColors.JadeSoft.copy(alpha = 0.075f), Color.Transparent),
                        center = Offset(size.width * 0.20f, size.height * 0.02f),
                        radius = size.width * 0.92f,
                    ),
                )
            }
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        LiuYaoColors.JadeSoft.copy(alpha = 0.38f),
                        LiuYaoColors.GlassBorder,
                        LiuYaoColors.Gold.copy(alpha = 0.17f),
                    ),
                ),
                shape = shape,
            )
            .padding(horizontal = ChartPanelGutter, vertical = 15.dp),
    ) {
        content()
    }
}

/**
 * 无序的一端：备注无框，六神字号16sp/21sp，自动换行，以四行高为纵向视窗，可上下拖动；
 * 标签固定在左侧，正文从同一列起排，保持“无序中又有序”。点击打开编辑。
 */
@Composable
private fun NoteArea(note: String, onEdit: () -> Unit) {
    val noteScroll = rememberScrollState()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onEdit),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            "备注：",
            color = ChartDuality.Yin.Bright.LabelInk,
            fontSize = ChartDuality.Yin.TextSize,
            lineHeight = ChartDuality.Yin.LineHeight,
            fontWeight = ChartDuality.Yin.Quiet.Weight,
            maxLines = 1,
            softWrap = false,
        )
        Box(
            Modifier
                .weight(1f)
                .heightIn(max = ChartDuality.Space.NoteMaxHeight)
                .verticalScroll(noteScroll),
        ) {
            Text(
                note.ifBlank { "—" },
                color = if (note.isBlank()) ChartDuality.Yin.Quiet.QuietInk else ChartDuality.Yin.Bright.MoonInk,
                fontSize = ChartDuality.Yin.TextSize,
                lineHeight = ChartDuality.Yin.LineHeight,
                fontWeight = ChartDuality.Yin.Quiet.Weight,
            )
        }
    }
}

@Composable
private fun ReadingRequestCard(chart: Chart, topic: String, onEditTopic: () -> Unit) {
    val pillars = chart.calendar.fourPillars
    val topicScroll = rememberScrollState()
    Column(Modifier.fillMaxWidth()) {
        // 阴·隐层：日期、四柱、卦题全部 16sp/21sp Normal Mist，无框、小行22dp。
        Box(Modifier.fillMaxWidth().height(ChartDuality.Yin.RowHeight), contentAlignment = Alignment.CenterStart) {
            Text(
                formatReadingTime(chart.request.castAt),
                color = ChartDuality.Yin.Bright.MoonInk,
                fontSize = ChartDuality.Yin.TextSize,
                lineHeight = ChartDuality.Yin.LineHeight,
                fontWeight = ChartDuality.Yin.Bright.Weight,
                maxLines = 1,
                softWrap = false,
            )
        }
        Box(Modifier.fillMaxWidth().height(ChartDuality.Yin.RowHeight), contentAlignment = Alignment.CenterStart) {
            Text(
                "${pillars.year.label} ${pillars.month.label} ${pillars.day.label} ${pillars.hour.label}",
                color = ChartDuality.Yin.Bright.GoldInk,
                fontSize = ChartDuality.Yin.TextSize,
                lineHeight = ChartDuality.Yin.LineHeight,
                fontWeight = ChartDuality.Yin.Quiet.Weight,
                maxLines = 1,
                softWrap = false,
            )
        }
        // 卦题只有一行：标签固定，值可左右拖动查看全句（不省略）。
        Row(
            Modifier
                .fillMaxWidth()
                .height(ChartDuality.Yin.RowHeight)
                .clickable(onClick = onEditTopic),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "卦题：",
                color = ChartDuality.Yin.Bright.LabelInk,
                fontSize = ChartDuality.Yin.TextSize,
                lineHeight = ChartDuality.Yin.LineHeight,
                fontWeight = ChartDuality.Yin.Quiet.Weight,
                maxLines = 1,
                softWrap = false,
            )
            Box(Modifier.weight(1f).horizontalScroll(topicScroll)) {
                Text(
                    topic.ifBlank { "—" },
                    color = if (topic.isBlank()) ChartDuality.Yin.Quiet.QuietInk else ChartDuality.Yin.Bright.MoonInk,
                    fontSize = ChartDuality.Yin.TextSize,
                    lineHeight = ChartDuality.Yin.LineHeight,
                    fontWeight = ChartDuality.Yin.Quiet.Weight,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
