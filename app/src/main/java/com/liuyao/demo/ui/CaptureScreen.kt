package com.liuyao.demo.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liuyao.demo.application.CoinPose
import com.liuyao.demo.application.CoinSeat
import com.liuyao.demo.ui.theme.LiuYaoColors
import com.liuyao.demo.ui.theme.LiuYaoDimens

/**
 * 首页：**一屏完成“静候 → 摇动 → 落定 → 卦成 → 重开”**。
 *
 * 视觉层只读 [CaptureUiState] 与 `CaptureStatus`，不判断业务；
 * 所有状态文案都由 [statusCopy] 统一给出。
 */
@Composable
fun CaptureScreen(
    state: CaptureUiState,
    onStart: () -> Unit,
    onResetSession: () -> Unit,
    modifier: Modifier = Modifier,
    readingError: String? = null,
    onManualEntry: () -> Unit = {},
    onTopicChange: (String) -> Unit = {},
    onChart: () -> Unit = {},
    showResultOverlay: Boolean = true,
    onShowResult: () -> Unit = {},
    canStart: Boolean = true,
    seats: List<CoinSeat> = emptyList(),
    poses: () -> List<CoinPose> = { emptyList() },
    coinRadius: Float = 0.0833f,
    holeRatio: Float = 0.2727f,
) {
    val status = state.status
    val active = status is CaptureStatus.Recording ||
        status is CaptureStatus.Settling ||
        status is CaptureStatus.Committing ||
        status is CaptureStatus.Solving

    var showResetDialog by remember { mutableStateOf(false) }
    var showTopicDialog by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        AmbientBackground()

        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .padding(horizontal = LiuYaoDimens.ScreenGutter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TopBar(status)
            Spacer(Modifier.height(LiuYaoDimens.Space16))

            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val orb = minOf(maxWidth * 0.86f, LiuYaoDimens.OrbSize)
                RitualOrb(
                    lines = state.lines,
                    active = active,
                    committing = status is CaptureStatus.Committing,
                    poses = poses,
                    seats = seats,
                    coinRadius = coinRadius,
                    holeRatio = holeRatio,
                    modifier = Modifier.size(orb),
                )
            }

            YaoProgress(state.lines, compact = true)
            Spacer(Modifier.height(LiuYaoDimens.Space12))

            val copy = statusCopy(status)
            if (status is CaptureStatus.Idle) {
                TopicPrompt(topic = state.topic, onClick = { showTopicDialog = true }, widthFraction = 0.9f)
            } else {
                Text(
                    text = copy.first,
                    style = MaterialTheme.typography.headlineSmall,
                    color = LiuYaoColors.Moon,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(LiuYaoDimens.Space8))
            Text(
                text = copy.second,
                style = MaterialTheme.typography.bodyMedium,
                color = LiuYaoColors.Mist,
                textAlign = TextAlign.Center,
            )

            if (state.voided) {
                Spacer(Modifier.height(LiuYaoDimens.Space12))
                Text(
                    "有一枚立着，卦象未成；再摇一卦。",
                    style = MaterialTheme.typography.bodySmall,
                    color = LiuYaoColors.Cinnabar,
                    textAlign = TextAlign.Center,
                )
            }
            if (state.error != null && status !is CaptureStatus.Error) {
                Spacer(Modifier.height(LiuYaoDimens.Space8))
                Text(
                    state.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = LiuYaoColors.Cinnabar,
                    textAlign = TextAlign.Center,
                )
            }
            if (readingError != null && status !is CaptureStatus.Error) {
                Spacer(Modifier.height(LiuYaoDimens.Space8))
                Text(
                    readingError,
                    style = MaterialTheme.typography.bodySmall,
                    color = LiuYaoColors.Cinnabar,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.height(LiuYaoDimens.Space24))
            val resultHidden = status is CaptureStatus.Complete && !showResultOverlay
            SealButton(
                text = if (resultHidden) "查看卦成" else buttonText(status, canStart, state.lines.size),
                enabled = resultHidden || (canStart && (status is CaptureStatus.Idle || status is CaptureStatus.Error)),
                onClick = if (resultHidden) onShowResult else onStart,
            )
            Spacer(Modifier.height(LiuYaoDimens.Space8))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val resetEnabled = status !is CaptureStatus.Recording &&
                    status !is CaptureStatus.Settling &&
                    status !is CaptureStatus.Committing &&
                    status !is CaptureStatus.Solving &&
                    status !is CaptureStatus.Resetting
                CaptureFooterAction(
                    text = "重开",
                    enabled = resetEnabled,
                    color = if (state.lines.isNotEmpty()) LiuYaoColors.GoldLight else LiuYaoColors.Muted,
                    onClick = {
                        if (state.lines.isEmpty()) onResetSession() else showResetDialog = true
                    },
                )
                val manualEnabled = status is CaptureStatus.Idle ||
                    status is CaptureStatus.WaitingForSensor ||
                    status is CaptureStatus.Error
                CaptureFooterAction(
                    text = "手动指定",
                    enabled = manualEnabled,
                    color = LiuYaoColors.GoldLight,
                    onClick = onManualEntry,
                )
                CaptureRecordedCount(state.lines.size)
            }
            Spacer(Modifier.height(LiuYaoDimens.Space4))
        }

        if (showResetDialog) {
            ResetDialog(
                onDismiss = { showResetDialog = false },
                onConfirm = {
                    showResetDialog = false
                    onResetSession()
                },
            )
        }

        if (showTopicDialog) {
            TopicInputDialog(
                initialTopic = state.topic,
                onDismiss = { showTopicDialog = false },
                onConfirm = {
                    onTopicChange(it)
                    showTopicDialog = false
                },
            )
        }

        AnimatedVisibility(
            visible = status is CaptureStatus.Complete && showResultOverlay,
            enter = fadeIn(tween(260)) + slideInVertically(tween(520)) { it / 8 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(240)) { it / 10 },
        ) {
            ResultOverlay(
                lines = state.lines,
                topic = state.topic,
                onTopicChange = onTopicChange,
                onChart = onChart,
                onReset = onResetSession,
            )
        }
    }
}

@Composable
private fun TopBar(status: CaptureStatus) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = LiuYaoDimens.Space8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                // 正式品牌字：请大、卦小；请用暖金，先看见敬意，再看见卦。
                Text(
                    "请",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 38.sp,
                        lineHeight = 42.sp,
                        letterSpacing = 0.sp,
                    ),
                    color = LiuYaoColors.GoldLight,
                    modifier = Modifier.alignByBaseline(),
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    "卦",
                    style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 2.sp),
                    color = LiuYaoColors.Moon,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            Text(
                "以 敬 请 之",
                style = MaterialTheme.typography.labelSmall,
                color = LiuYaoColors.Mist,
            )
        }
        val label = when (status) {
            is CaptureStatus.Recording -> "听"
            is CaptureStatus.Settling, is CaptureStatus.Committing, is CaptureStatus.Solving -> "定"
            is CaptureStatus.Complete -> "成"
            is CaptureStatus.Error -> "误"
            else -> "静"
        }
        val dot = when (status) {
            is CaptureStatus.Recording -> LiuYaoColors.Jade
            is CaptureStatus.Error -> LiuYaoColors.Cinnabar
            is CaptureStatus.Complete -> LiuYaoColors.GoldLight
            else -> LiuYaoColors.Jade.copy(alpha = 0.65f)
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(LiuYaoColors.Deep.copy(alpha = 0.72f))
                .border(1.dp, LiuYaoColors.Hairline, RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).background(dot, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = LiuYaoColors.Mist)
        }
    }
}

@Composable
private fun ResetDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.82f)
                .clip(RoundedCornerShape(28.dp))
                .background(LiuYaoColors.Deep)
                .border(1.dp, LiuYaoColors.GlassBorder, RoundedCornerShape(28.dp))
                .padding(24.dp)
                .clickable(enabled = false, onClick = {}),
        ) {
            Text("重开一卦？", style = MaterialTheme.typography.titleLarge, color = LiuYaoColors.Moon)
            Spacer(Modifier.height(8.dp))
            Text(
                "当前卦爻、所问与轨迹会被清空，无法恢复。",
                style = MaterialTheme.typography.bodyMedium,
                color = LiuYaoColors.Mist,
            )
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text("取消", color = LiuYaoColors.Mist)
                }
                TextButton(onClick = onConfirm) {
                    Text("重开", color = LiuYaoColors.Cinnabar)
                }
            }
        }
    }
}

private fun statusCopy(status: CaptureStatus): Pair<String, String> = when (status) {
    is CaptureStatus.WaitingForSensor -> "正在唤醒传感器" to "让铜钱先听见你的手"
    is CaptureStatus.WaitingForMotion -> "静候一卦" to "轻摇手机，听铜钱落定"
    is CaptureStatus.Recording -> "正在听卦" to "松手前，保持摇动"
    is CaptureStatus.Settling -> "铜钱落定中" to "等它自己停下来"
    is CaptureStatus.Committing -> "正在收卦" to "把这一爻记下来"
    is CaptureStatus.Solving -> "正在解这一次" to "卦爻会一条一条亮起"
    is CaptureStatus.PendingCast -> "正在提交上一爻" to "请稍候"
    is CaptureStatus.Resetting -> "正在重开" to "把上一卦收好"
    is CaptureStatus.Complete -> "卦成" to "请已落定 · 心有所问"
    is CaptureStatus.Error -> "这一投没成" to (status.message)
    is CaptureStatus.Idle -> "凝神，输入所问之事" to "轻摇手机，听铜钱落定"
}

private fun buttonText(status: CaptureStatus, canStart: Boolean, recorded: Int): String = when (status) {
    is CaptureStatus.WaitingForSensor -> "正在唤醒传感器…"
    is CaptureStatus.WaitingForMotion -> "等待摇动…"
    is CaptureStatus.Recording -> "凝神，勿动"
    is CaptureStatus.Settling -> "等铜钱落定…"
    is CaptureStatus.Committing -> "正在保存这一投…"
    is CaptureStatus.Solving -> "正在解这一次…"
    is CaptureStatus.PendingCast -> "正在提交上一爻…"
    is CaptureStatus.Resetting -> "正在重开…"
    is CaptureStatus.Complete -> "卦已成 · 点重开"
    is CaptureStatus.Error -> if (canStart) "重新开始" else "出错了"
    is CaptureStatus.Idle -> if (canStart) startButtonLabel(recorded) else "暂时不能开始"
}

private val invokeLabels = arrayOf("首请", "再请", "三请", "四请", "五请", "末请")

/** 首投为“首请”；录有 n 爻后，下一次依次为再请、三请、四请、五请、末请。 */
private fun startButtonLabel(recorded: Int): String = invokeLabels[recorded.coerceIn(0, 5)]
