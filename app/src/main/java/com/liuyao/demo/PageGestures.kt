package com.liuyao.demo

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import com.liuyao.demo.reading.ReadingPage
import kotlin.math.abs

/**
 * 跟手换页：手指一过横向意图阈值就启动转场，位移持续写入 progress；
 * 松手时 progress ≥ 30% 才提交，否则由调用方回弹。未识别前不消费，所以轻点和纵向滚动不受影响。
 * 右→左从左半屏起手（直达排盘），左→右从左侧起手（逐级回退）；反方向不接管。
 */
internal suspend fun PointerInputScope.detectPageSwipe(
    backStartFraction: () -> Float,
    onStart: (forward: Boolean) -> Boolean,
    onProgress: (Float) -> Unit,
    onEnd: (forward: Boolean, commit: Boolean) -> Unit,
) {
    val width = size.width.toFloat()
    val slop = viewConfiguration.touchSlop
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val startX = down.position.x
        val startY = down.position.y
        var started = false
        var forward = false
        var lastFraction = 0f
        var commit = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            val dx = change.position.x - startX
            val dy = change.position.y - startY
            if (!started) {
                val absDx = abs(dx)
                val absDy = abs(dy)
                if (absDx > slop || absDy > slop) {
                    if (absDx <= absDy * 1.3f) break
                    val isForward = dx < 0
                    val zoneOk = if (isForward) {
                        startX >= width * 0.5f
                    } else {
                        startX <= width * backStartFraction()
                    }
                    if (!zoneOk || !onStart(isForward)) break
                    started = true
                    forward = isForward
                }
            }
            if (started) {
                // 锁定方向后按带符号位移计进度：越过起点往反方向拖不会继续增加、
                // 更不会在松手时被当成已提交（以前用的是 abs(dx)）。
                val travelled = if (forward) -dx else dx
                lastFraction = ((travelled - slop) / (width * 0.58f)).coerceIn(0f, 1f)
                onProgress(lastFraction)
                event.changes.forEach { it.consume() }
            }
            if (!change.pressed) {
                commit = lastFraction >= 0.30f
                break
            }
        }
        if (started) onEnd(forward, commit)
    }
}

/**
 * 系统返回/预测性返回的桥：左边缘右滑写入 BackEventCompat.progress，
 * 右边缘左滑同样跟手；返回键/无动画的返回则直接走 onInvoked(edge, false)。
 */
@Composable
internal fun SystemBackBridge(
    page: ReadingPage,
    hasChart: Boolean,
    overlayVisible: Boolean,
    captureBusy: Boolean,
    onGestureStarted: (edge: Int, progress: Float) -> Boolean,
    onGestureProgress: (progress: Float) -> Unit,
    onGestureCancelled: () -> Unit,
    /** 返回 true 表示消费这次返回；false 表示交还给系统（通常是退出应用）。 */
    onInvoked: (edge: Int, fromGesture: Boolean) -> Boolean,
) {
    val dispatcherOwner = LocalOnBackPressedDispatcherOwner.current ?: return
    val dispatcher = dispatcherOwner.onBackPressedDispatcher
    val needsHandler = page != ReadingPage.HOME || hasChart || overlayVisible ||
        (page == ReadingPage.HOME && captureBusy)
    if (!needsHandler) return
    DisposableEffect(dispatcher, page, hasChart, overlayVisible, captureBusy) {
        val callback = object : OnBackPressedCallback(true) {
            private var lastEdge = BackEventCompat.EDGE_NONE
            private var gestureActive = false
            override fun handleOnBackStarted(backEvent: BackEventCompat) {
                lastEdge = backEvent.swipeEdge
                gestureActive = onGestureStarted(lastEdge, backEvent.progress.coerceIn(0f, 1f))
            }
            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                if (gestureActive) onGestureProgress(backEvent.progress.coerceIn(0f, 1f))
            }
            override fun handleOnBackCancelled() {
                if (gestureActive) onGestureCancelled()
                gestureActive = false
                lastEdge = BackEventCompat.EDGE_NONE
            }
            override fun handleOnBackPressed() {
                val edge = lastEdge
                val fromGesture = gestureActive
                gestureActive = false
                lastEdge = BackEventCompat.EDGE_NONE
                if (!onInvoked(edge, fromGesture)) {
                    // 根页面没有可回退层：临时禁用自己，让 Activity 的默认返回（finish）生效。
                    isEnabled = false
                    dispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        }
        dispatcher.addCallback(callback)
        onDispose { callback.remove() }
    }
}
