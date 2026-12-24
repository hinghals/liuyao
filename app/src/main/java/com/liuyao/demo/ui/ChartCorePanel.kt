package com.liuyao.demo.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import com.liuyao.demo.chart.Chart
import com.liuyao.demo.chart.HexagramInfo
import com.liuyao.demo.chart.StarSpirits
import com.liuyao.demo.ui.theme.LiuYaoSans
import kotlin.math.max

/**
 * 断卦主体：卦辞、星煞、日月旬空与六神所在的六爻盘面共用同一张卡。
 * 卦辞第一行为“卦名（性质）”，第二行只有“宫位·五行”；备注在卡外最下方无框。
 */
@Composable
internal fun ChartCorePanel(chart: Chart) {
    ChartPanel {
        Column(Modifier.fillMaxWidth()) {
            HexagramSummary(chart)
            Spacer(Modifier.height(ChartDuality.Space.Section))
            StarSpiritTable(StarSpirits.of(chart.calendar))
            Spacer(Modifier.height(ChartDuality.Space.Inner))
            CalendarSummary(chart)
            Spacer(Modifier.height(ChartDuality.Space.Inner))
            ChartLines(chart)
        }
    }
}

@Composable
private fun HexagramSummary(chart: Chart) {
    val original = chart.original
    val changed = chart.changed
    val mainTitle = hexagramTitle(original.name, original.nature?.label, ChartDuality.Yang.FocusInk)
    val changedTitle = hexagramTitle(
        changed?.name ?: "无变卦",
        changed?.nature?.label,
        if (changed != null) ChartDuality.Yang.ChangeInk else ChartDuality.Yin.QuietInk,
    )
    val titleStyle = TextStyle(
        fontFamily = ChartDuality.Yang.DisplayFamily,
        fontSize = ChartDuality.Yang.DisplaySize,
        lineHeight = ChartDuality.Yang.DisplayLineHeight,
        fontWeight = ChartDuality.Yang.DisplayWeight,
    )
    val measurer = rememberTextMeasurer()
    val mainTitleWidth = measurer.measure(mainTitle, titleStyle, maxLines = 1, softWrap = false).size.width
    val changedTitleWidth = measurer.measure(changedTitle, titleStyle, maxLines = 1, softWrap = false).size.width
    // 与 ChartLineRow 使用同一套列宽和四段权重留白，算出主六亲与变六亲文字列的中心。
    val fixedWidth = SpiritColumn + HiddenColumn +
        (MainRelationColumn + InnerColumnGap + MainYaoWidth) +
        ShiYingGroupWidth +
        (ChangedRelationColumn + InnerColumnGap + ChangedYaoColumn)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rowWidth = maxWidth
        val gap = (rowWidth - fixedWidth) / 4
        val mainCenter = SpiritColumn + gap + HiddenColumn + gap + MainRelationColumn / 2
        val changedCenter = SpiritColumn + gap + HiddenColumn + gap +
            (MainRelationColumn + InnerColumnGap + MainYaoWidth) + gap + ShiYingGroupWidth + gap +
            ChangedRelationColumn / 2
        val density = LocalDensity.current
        val gutter = with(density) { ChartPanelGutter.toPx() }
        val margin = with(density) { ChartDuality.Space.TitleInset.toPx() }
        // 卦名（性质）仍以主/变六亲列中心为目标；仅当变卦带性质、右侧会碰到卡边时整体左移，
        // 让整行始终完整落在卡内，不裁掉右括号。
        val safeLeft = -gutter + margin
        val safeRight = constraints.maxWidth + gutter - margin
        val titleGap = with(density) { ChartDuality.Space.TitleGap.toPx() }
        // 窄屏或放大字体时两列并排会叠字：只把这两行标题等比缩小到能留出 gap；
        // 副标题与其余盘面不缩，正常宽度下 scale=1（视觉不变）。
        val available = safeRight - safeLeft
        val scale = ((available - titleGap) / (mainTitleWidth + changedTitleWidth))
            .coerceIn(0.25f, 1f)
        val mainWidth = mainTitleWidth * scale
        val changedWidth = changedTitleWidth * scale
        val mainCenterPx = with(density) { mainCenter.toPx() }
            .coerceIn(safeLeft + mainWidth / 2f, safeRight - mainWidth / 2f)
        val changedCenterPx = with(density) { changedCenter.toPx() }
            .coerceIn(safeLeft + changedWidth / 2f, safeRight - changedWidth / 2f)
        // 两列都带性质且卦名各四字时，给主/变卦辞之间留出明确空隙。
        val mainCenterWithGap = (changedCenterPx - changedWidth / 2f - titleGap - mainWidth / 2f)
            .coerceAtLeast(safeLeft + mainWidth / 2f)
        val adjustedMainCenterPx = minOf(mainCenterPx, mainCenterWithGap)
        val shift = rowWidth / 2
        Box(Modifier.fillMaxWidth()) {
            HexagramCaption(
                title = mainTitle,
                caption = hexagramSubtitle(original),
                titleScale = scale,
                modifier = Modifier.offset(x = with(density) { adjustedMainCenterPx.toDp() } - shift).width(rowWidth),
            )
            HexagramCaption(
                title = changedTitle,
                caption = changed?.let { hexagramSubtitle(it) },
                titleScale = scale,
                modifier = Modifier.offset(x = with(density) { changedCenterPx.toDp() } - shift).width(rowWidth),
            )
        }
    }
}

/** 第一行是“卦名”20sp 宋体；有六合/六冲等性质时，用小一号16sp黑体括号紧接在卦名后面。 */
private fun hexagramTitle(name: String, natureLabel: String?, nameColor: Color): AnnotatedString =
    buildAnnotatedString {
        withStyle(SpanStyle(color = nameColor)) { append(name) }
        if (natureLabel != null) {
            withStyle(
                SpanStyle(
                    color = ChartDuality.Yin.Ink,
                    fontFamily = LiuYaoSans,
                    fontSize = ChartDuality.Yin.TextSize,
                    fontWeight = ChartDuality.Yin.Weight,
                ),
            ) {
                append("（")
                append(natureLabel)
                append("）")
            }
        }
    }

/** 第一行“卦名（性质）”；第二行只有“宫位·五行”，如“震宫·木”。 */
@Composable
private fun HexagramCaption(
    title: AnnotatedString,
    caption: String?,
    modifier: Modifier = Modifier,
    titleScale: Float = 1f,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(ChartDuality.Yang.RowHeight), contentAlignment = Alignment.Center) {
            Text(
                title,
                fontFamily = ChartDuality.Yang.DisplayFamily,
                fontSize = ChartDuality.Yang.DisplaySize,
                lineHeight = ChartDuality.Yang.DisplayLineHeight,
                fontWeight = ChartDuality.Yang.DisplayWeight,
                modifier = if (titleScale < 1f) {
                    Modifier.graphicsLayer { scaleX = titleScale; scaleY = titleScale }
                } else {
                    Modifier
                },
                maxLines = 1,
                softWrap = false,
            )
        }
        if (caption != null) {
            Box(Modifier.height(ChartDuality.Yin.RowHeight), contentAlignment = Alignment.Center) {
                Text(
                    caption,
                    color = ChartDuality.Yin.Ink,
                    fontSize = ChartDuality.Yin.TextSize,
                    lineHeight = ChartDuality.Yin.LineHeight,
                    fontWeight = ChartDuality.Yin.Weight,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else {
            Spacer(Modifier.height(ChartDuality.Yin.RowHeight))
        }
    }
}

/** 卦辞第二行：“宫位·五行”，例如“震宫·木”；性质已移到第一行括号内。 */
private fun hexagramSubtitle(info: HexagramInfo): String =
    info.palaceLabel + "·" + info.palaceElement.label

@Composable
private fun CalendarSummary(chart: Chart) {
    val calendar = chart.calendar
    val voidText = calendar.voidBranches.joinToString("") { it.label }.ifEmpty { "—" }
    // 只让“月+日”这两个主字居中，括号地支作为日后的附加信息追加；不参与居中配重。
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            // 与卦名同为宋体文书分支：20sp / 26sp SemiBold。
            Text(
                "${calendar.monthBranch.label}月",
                color = ChartDuality.Yang.FocusInk,
                fontFamily = ChartDuality.Yang.DisplayFamily,
                fontSize = ChartDuality.Yang.DisplaySize,
                lineHeight = ChartDuality.Yang.DisplayLineHeight,
                fontWeight = ChartDuality.Yang.DisplayWeight,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                "${calendar.fourPillars.day.label}日",
                color = ChartDuality.Yang.FocusInk,
                fontFamily = ChartDuality.Yang.DisplayFamily,
                fontSize = ChartDuality.Yang.DisplaySize,
                lineHeight = ChartDuality.Yang.DisplayLineHeight,
                fontWeight = ChartDuality.Yang.DisplayWeight,
                maxLines = 1,
                softWrap = false,
            )
            // 与六神同为 16sp / 21sp。
            Text(
                "（$voidText）",
                color = ChartDuality.Yin.Ink,
                fontSize = ChartDuality.Yin.TextSize,
                lineHeight = ChartDuality.Yin.LineHeight,
                fontWeight = ChartDuality.Yin.Weight,
                maxLines = 1,
                softWrap = false,
            )
        },
    ) { measurables, constraints ->
        val month = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val day = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val void = measurables[2].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val monthDayGap = ChartDuality.Space.MonthDay.roundToPx()
        val dayVoidGap = ChartDuality.Space.DayVoid.roundToPx()
        val mainWidth = month.width + monthDayGap + day.width
        val mainStart = (constraints.maxWidth - mainWidth) / 2
            // 本行含 20sp 的月/日（文书字号），仍按阳层大行37dp对齐；旬空小字在大行内垂直居中。
        val height = max(ChartDuality.Yang.RowHeight.roundToPx(), max(month.height, max(day.height, void.height)))
        layout(constraints.maxWidth, height) {
            val monthY = (height - month.height) / 2
            val dayY = (height - day.height) / 2
            val voidY = (height - void.height) / 2
            month.place(mainStart, monthY)
            day.place(mainStart + month.width + monthDayGap, dayY)
            void.place(mainStart + mainWidth + dayVoidGap, voidY)
        }
    }
}
