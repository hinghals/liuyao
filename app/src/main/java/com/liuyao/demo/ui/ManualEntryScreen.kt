package com.liuyao.demo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liuyao.demo.reading.ReadingUiState
import com.liuyao.demo.chart.EarthlyBranch
import com.liuyao.demo.chart.HeavenlyStem
import com.liuyao.demo.divination.LineValue
import com.liuyao.demo.ui.theme.LiuYaoColors
import java.time.LocalDateTime

@Composable
fun ManualEntryScreen(
    state: ReadingUiState,
    onBack: () -> Unit,
    onSelectLine: (Int, LineValue) -> Unit,
    onClear: () -> Unit,
    onPickTime: (LocalDateTime) -> Unit,
    onUseCurrentTime: () -> Unit,
    onMonthBranch: (EarthlyBranch) -> Unit,
    onDayStem: (HeavenlyStem) -> Unit,
    onDayBranch: (EarthlyBranch) -> Unit,
    onSubmit: () -> Unit,
    topic: String = "",
    onTopicChange: (String) -> Unit = {},
) {
    val now = LocalDateTime.now(state.zoneId)
    val basis = state.manualBasis(now)
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focusManager = LocalFocusManager.current
    var topicFieldBounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .clearFocusOnTapOutside(focusManager) { topicFieldBounds },
    ) {
        AmbientBackground()
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            CompactReadingTopBar(title = "手动指定", onBack = onBack)
            Spacer(Modifier.height(6.dp))
            InlineTopicField(
                topic = topic,
                onTopicChange = onTopicChange,
                modifier = Modifier.onGloballyPositioned { topicFieldBounds = it.boundsInRoot() },
            )
            Spacer(Modifier.height(5.dp))
            CompactReadingTimeField(
                value = state.manualAt ?: now,
                onPicked = onPickTime,
                onUseCurrent = onUseCurrentTime,
            )
            if (!imeVisible) {
                Spacer(Modifier.height(5.dp))
                GanzhiAdjustRow(
                    basis = basis,
                    onMonthBranch = onMonthBranch,
                    onDayStem = onDayStem,
                    onDayBranch = onDayBranch,
                )
                Spacer(Modifier.height(8.dp))
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    val gap = 6.dp
                    val rowHeight = minOf(
                        54.dp,
                        ((maxHeight - gap * 5) / 6).coerceAtLeast(38.dp),
                    )
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Top,
                    ) {
                        for (position in 5 downTo 0) {
                            ManualLineRow(
                                position = position,
                                selected = state.draft[position],
                                onSelect = { onSelectLine(position, it) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeight),
                            )
                            if (position != 0) Spacer(Modifier.height(gap))
                        }
                    }
                }
                val error = state.error
                if (error != null) {
                    Spacer(Modifier.height(4.dp))
                    ErrorBanner(error)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onClear,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("清空", color = LiuYaoColors.Mist, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.width(6.dp))
                    SealButton(
                        text = "排 盘",
                        enabled = state.draftComplete,
                        onClick = onSubmit,
                        height = 48,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * 一行三块：前 1/3 是爻象预览；后 2/3 再由我们分配为动静灯 + 唯一的阴阳切换键。
 *
 * 阴阳不再分成两个按钮：点一下在阳 / 阴之间翻转，动静状态保留。
 * 阳用朱砂红，阴用天青蓝，待定用冷雾色。
 */
@Composable
private fun ManualLineRow(
    position: Int,
    selected: LineValue?,
    onSelect: (LineValue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LiuYaoColors.GlassTop, LiuYaoColors.GlassBottom)))
            .border(1.dp, LiuYaoColors.GlassBorder, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ManualLinePreview(
            position = position,
            selected = selected,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        Row(
            modifier = Modifier
                .weight(2f)
                .fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MovingLamp(
                moving = selected?.isMoving == true,
                enabled = selected != null,
                onClick = { selected?.let { onSelect(toggleMoving(it)) } },
                modifier = Modifier
                    .weight(0.62f)
                    .fillMaxHeight(),
            )
            YinYangToggle(
                selected = selected,
                onClick = { onSelect(cycleYinYang(selected)) },
                modifier = Modifier
                    .weight(1.38f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ManualLinePreview(
    position: Int,
    selected: LineValue?,
    modifier: Modifier = Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // 预览锚定在左三分之一中央；上为爻位，下为红阳/蓝阴的卦画与动标记。
        Text(
            yaoPositionLabel(position),
            style = MaterialTheme.typography.labelSmall,
            color = LiuYaoColors.Gold,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            modifier = Modifier.width(46.dp),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(1.dp))
        Row(
            Modifier.height(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 第一列：只画阴阳爻；第二列：只放圈叉。两列宽度固定，六行严格对齐。
            Box(
                Modifier.width(46.dp).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                if (selected == null) {
                    Text(
                        "待定",
                        color = LiuYaoColors.Mist.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                } else {
                    YaoBar(
                        isYang = selected.isYang,
                        color = if (selected.isYang) LiuYaoColors.Cinnabar else LiuYaoColors.Sky,
                        height = 12.dp,
                        width = 44.dp,
                    )
                }
            }
            Spacer(Modifier.width(2.dp))
            Box(
                Modifier.width(16.dp).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                if (selected?.isMoving == true) {
                    Text(
                        text = if (selected.isYang) "○" else "×",
                        color = LiuYaoColors.Moon,
                        fontSize = 17.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MovingLamp(
    moving: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.36f)
            .clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            if (moving) {
                Box(Modifier.size(30.dp).background(LiuYaoColors.Cinnabar.copy(alpha = 0.16f), CircleShape))
            }
            Box(
                Modifier
                    .size(if (moving) 24.dp else 21.dp)
                    .clip(CircleShape)
                    .background(if (moving) LiuYaoColors.CinnabarDeep else LiuYaoColors.Deep)
                    .border(
                        if (moving) 1.3.dp else 0.7.dp,
                        if (moving) LiuYaoColors.GoldLight else LiuYaoColors.Hairline,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(if (moving) 8.dp else 6.dp)
                        .background(
                            if (moving) LiuYaoColors.Cinnabar else LiuYaoColors.Muted.copy(alpha = 0.35f),
                            CircleShape,
                        ),
                )
            }
        }
        Spacer(Modifier.width(2.dp))
        Text(
            if (moving) "动" else "静",
            color = if (moving) LiuYaoColors.GoldLight else LiuYaoColors.Muted,
            fontSize = 9.sp,
            lineHeight = 11.sp,
        )
    }
}

/** 唯一阴阳切换键：当前阳→点按变阴→再点变阳；待定先变阳。 */
@Composable
private fun YinYangToggle(selected: LineValue?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val isYang = selected?.isYang
    val accent = when (isYang) { true -> LiuYaoColors.Cinnabar; false -> LiuYaoColors.Sky; null -> LiuYaoColors.Mist }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.clip(shape).background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.08f))))
            .border(1.dp, accent.copy(alpha = if (isYang == null) 0.42f else 0.78f), shape).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (isYang == null) {
            Text("待定", color = LiuYaoColors.Mist, fontSize = 13.sp, lineHeight = 18.sp)
        } else {
            Text(if (isYang) "阳" else "阴", color = accent, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(5.dp))
            Text(if (isYang) "点按变阴" else "点按变阳", color = LiuYaoColors.Moon.copy(alpha = 0.72f), fontSize = 10.sp, lineHeight = 14.sp)
        }
    }
}

private fun withYinYang(current: LineValue?, isYang: Boolean): LineValue {
    val moving = current?.isMoving == true
    return when {
        isYang && moving -> LineValue.OLD_YANG
        isYang -> LineValue.YOUNG_YANG
        moving -> LineValue.OLD_YIN
        else -> LineValue.YOUNG_YIN
    }
}

/** 待定 → 阳 → 阴 → 阳；已有动静状态在翻转阴阳时保留。 */
private fun cycleYinYang(current: LineValue?): LineValue =
    when (current) {
        null -> LineValue.YOUNG_YANG
        else -> withYinYang(current, isYang = !current.isYang)
    }

private fun toggleMoving(current: LineValue): LineValue = when (current) {
    LineValue.OLD_YIN -> LineValue.YOUNG_YIN
    LineValue.YOUNG_YIN -> LineValue.OLD_YIN
    LineValue.YOUNG_YANG -> LineValue.OLD_YANG
    LineValue.OLD_YANG -> LineValue.YOUNG_YANG
}
