package com.liuyao.demo.ui

import com.liuyao.demo.application.CoinPose
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * 哑层：只把 [CaptureUiState] 画出来，把点击转成回调。
 *
 * 这一屏只做三件事：**摇卦、看卦象、重开**。
 * 轨迹列表、摘要卡片都不显示——数据层还在（`rows` / `summary` 仍然存在，
 * 调试和导出用得上），但界面不呈现，避免把"过程"和"结果"混在一起。
 */
@Composable
fun CaptureScreen(
    state: CaptureUiState,
    onStart: () -> Unit,
    onResetSession: () -> Unit,
    modifier: Modifier = Modifier,
    canStart: Boolean = true,
    seats: List<com.liuyao.demo.application.CoinSeat> = emptyList(),
    /** 模型当前的铜钱姿态（投影用）。 */
    poses: () -> List<CoinPose> = { emptyList() },
    /** 币半径 / 盒宽（真实比例）。 */
    coinRadius: Float = 0.0833f,
    /** 方孔半边长 / 币半径（真实比例）。 */
    holeRatio: Float = 0.2727f,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("六爻 · 摇与记", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            text = statusLine(state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.error != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(24.dp))

        // 卦象区：整块区域都是画布，铜钱就在这上面飞（不再是卦象里面的一个小方框）
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val shaking = state.status is CaptureStatus.Recording ||
                state.status is CaptureStatus.WaitingForMotion
            // 整块（卦象 + 铜钱）共用同一个盒子位移，才能一起跟着手抖
            val coinsAlpha by animateFloatAsState(
                targetValue = if (shaking) 1f else 0f,
                animationSpec = tween(durationMillis = 420),
                label = "coinsAlpha",
            )
            // 铜钱入场时轻微放大（0.94 → 1），出场时缩回，配合淡入淡出
            val coinsScale by animateFloatAsState(
                targetValue = if (shaking) 1f else 0.94f,
                animationSpec = tween(durationMillis = 420),
                label = "coinsScale",
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                // 卦象居中、尺寸不变
                HexagramView(
                    labels = state.lines,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(230.dp)
                        .height(300.dp),
                )
                // 铜钱铺满这一整块区域
                CoinField(
                    poses = poses,
                    seats = seats,
                    coinRadius = coinRadius,
                    holeRatio = holeRatio,
                    // 传 lambda：不透明度在绘制阶段才读，整屏不会每帧重组
                    alpha = { coinsAlpha },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = coinsScale
                            scaleY = coinsScale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                        },
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "${state.lines.size} / 6",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.voided) {
            Text(
                "有一枚立着，整卦作废，请重开。",
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
        }

        OutlinedButton(
            onClick = onStart,
            enabled = canStart && state.phase == CapturePhase.IDLE,
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        ) {
            Text(
                text = when (state.status) {
                    is CaptureStatus.WaitingForSensor -> "正在唤醒传感器…"
                    is CaptureStatus.WaitingForMotion -> "等待摇动…"
                    is CaptureStatus.Recording -> "摇动中…"
                    is CaptureStatus.Settling -> "等铜钱落定…"
                    is CaptureStatus.Committing -> "正在保存这一投…"
                    is CaptureStatus.Solving -> "正在解这一次…"
                    is CaptureStatus.PendingCast -> "正在提交上一爻…"
                    is CaptureStatus.Resetting -> "正在重开…"
                    is CaptureStatus.Complete -> "卦已成，点「重开」再来一卦"
                    is CaptureStatus.Error -> if (canStart) "重新开始" else "出错了"
                    is CaptureStatus.Idle -> if (canStart) "开始摇卦" else "暂时不能开始"
                },
                style = MaterialTheme.typography.titleLarge,
            )
        }

        TextButton(
            onClick = onResetSession,
            enabled = state.phase == CapturePhase.IDLE && !state.solving &&
                !state.committing && !state.resetting,
        ) {
            Text("重开", style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(8.dp))
    }
}

private fun statusLine(state: CaptureUiState): String = when (val status = state.status) {
    is CaptureStatus.Resetting -> "正在重开一卦…"
    is CaptureStatus.Committing -> "正在保存这一投…"
    is CaptureStatus.Solving -> "正在解这一次…"
    is CaptureStatus.PendingCast -> "正在提交上一爻…"
    is CaptureStatus.Error -> status.message
    is CaptureStatus.Complete -> "六爻已成，点「重开」再来一卦"
    is CaptureStatus.WaitingForSensor -> "正在唤醒传感器…"
    is CaptureStatus.WaitingForMotion -> "已就绪，开始摇动吧…"
    is CaptureStatus.Recording -> "摇动中 · ${status.elapsedUs / 1000} ms"
    is CaptureStatus.Settling -> "等你停手后，铜钱还在落定…（${status.elapsedUs / 1000} ms）"
    is CaptureStatus.Idle -> "点一下开始，然后摇动盒子"
}
