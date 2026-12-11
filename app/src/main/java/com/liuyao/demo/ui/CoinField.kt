package com.liuyao.demo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import com.liuyao.demo.application.CoinPose
import com.liuyao.demo.application.CoinSeat
import kotlinx.coroutines.delay

/**
 * 三枚铜钱的画面——**直接投影模型状态**，币身由 [CoinArt] 用纯代码绘制。
 *
 * 每帧读 [poses]（`LiveRunner` 把 `LiveThrow.session` 投影出来），所以碰撞、
 * 翻滚、正反面切换都是占断那套 3D 刚体算出来的。
 */
@Composable
fun CoinField(
    poses: () -> List<CoinPose>,
    /** 用 lambda 取不透明度：在**绘制阶段**读，避免每帧重组整屏（爻的浮现会抖）。 */
    alpha: () -> Float,
    modifier: Modifier = Modifier,
    /** 模型还没建立时（等待摇动）按座位摆着。 */
    seats: List<CoinSeat> = emptyList(),
    /** 币半径 / 盒宽（真实比例）。 */
    coinRadius: Float = 0.125f,
    /** 方孔半边长 / 币半径（真实比例）。 */
    holeRatio: Float = 0.2727f,
) {
    var tick by remember { mutableFloatStateOf(0f) }
    val art = remember { CoinArt() }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            // 不可见（alpha=0）时不跑帧循环：否则 IDLE 会一直 60fps 重绘透明铜钱
            if (alpha() <= 0.001f) {
                delay(80)
                last = 0L
                continue
            }
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0.001f, 0.033f)
                last = now
                tick += dt
            }
        }
    }

    Canvas(modifier = modifier) {
        val _redraw = tick
        val fromModel = poses()
        val list = if (fromModel.isNotEmpty()) {
            fromModel
        } else {
            seats.map { seat ->
                CoinPose(
                    x = seat.x, y = seat.y, depth = 0.4f,
                    qw = 1f, qx = 0f, qy = 0f, qz = 0f,
                )
            }
        }
        if (list.isEmpty()) return@Canvas

        val side = minOf(size.width, size.height)
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val radiusPx = side * coinRadius
        val a = alpha().coerceIn(0f, 1f)

        // TEMP 双面预览：阳面 / 阴面 / 倾斜，各一枚，固定位置便于度量
        if (DEBUG_FACES) {
            val poses = listOf(
                CoinPose(0.50f, 0.5f, 0.5f, 0f, 0f, 1f, 0f),          // 只看阴面（量八字）
            )
            poses.forEach { pose ->
                val cx = left + pose.x * side
                val cy = top + pose.y * side
                with(art) { drawCoin(pose, cx, cy, radiusPx, 1f, 0) }
            }
            return@Canvas
        }

        list.forEachIndexed { index, pose ->
            val cx = left + pose.x * side
            val cy = top + pose.y * side
            with(art) { drawCoin(pose, cx, cy, radiusPx, a, index) }
        }
    }
}


/** TEMP：双面预览开关（度量完删除）。 */
private const val DEBUG_FACES = false
