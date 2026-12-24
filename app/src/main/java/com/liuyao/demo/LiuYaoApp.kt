package com.liuyao.demo

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.liuyao.demo.application.CoinSeat
import com.liuyao.demo.reading.ReadingPage
import com.liuyao.demo.ui.CaptureScreen
import com.liuyao.demo.ui.CaptureStatus
import com.liuyao.demo.ui.CaptureUiState
import com.liuyao.demo.ui.ChartScreen
import com.liuyao.demo.ui.ManualEntryScreen
import kotlinx.coroutines.launch

@Composable
fun LiuYaoApp(captureVm: CaptureViewModel, readingVm: ReadingViewModel) {
    val capture by captureVm.state.collectAsStateWithLifecycle()
    val seats by captureVm.seats.collectAsStateWithLifecycle()
    val reading by readingVm.state.collectAsStateWithLifecycle()

    // 卦成是叠在摇卦上的一层。左→右收起后保留六爻，主按钮变成“查看卦成”。
    var showResultOverlay by rememberSaveable { mutableStateOf(true) }
    var resultSeenComplete by rememberSaveable { mutableStateOf(capture.complete) }
    LaunchedEffect(capture.complete) {
        // 只在“本次摇卦刚刚完成”的边沿展开；配置变更/进程恢复时尊重用户已收起的浮层。
        if (capture.complete && !resultSeenComplete) showResultOverlay = true
        resultSeenComplete = capture.complete
    }
    val captureBusy = capture.status.isCaptureBusy()
    val overlayVisible = reading.page == ReadingPage.HOME && capture.complete && showResultOverlay
    val actualSnapshot = ScreenSnapshot(reading, showResultOverlay, capture.complete)
    val actualKey = actualSnapshot.routeKey()

    var restingState by remember { mutableStateOf(actualSnapshot) }
    var outgoing by remember { mutableStateOf<ScreenSnapshot?>(null) }
    var incoming by remember { mutableStateOf<ScreenSnapshot?>(null) }
    var direction by remember { mutableFloatStateOf(1f) }
    var interactive by remember { mutableStateOf(false) }
    var gestureForward by remember { mutableStateOf(false) }
    val progress = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    fun currentSnapshot() = ScreenSnapshot(
        readingVm.state.value,
        showResultOverlay,
        captureVm.state.value.complete,
    )

    fun beginGesture(forward: Boolean): Boolean {
        if (interactive || outgoing != null) return false
        val now = currentSnapshot()
        if (now.routeKey() != restingState.routeKey()) return false
        if (captureVm.state.value.status.isCaptureBusy()) return false
        val target = if (forward) previewForwardTarget(now) else previewBackTarget(now) ?: return false
        outgoing = now
        incoming = target
        direction = if (forward) 1f else -1f
        gestureForward = forward
        interactive = true
        return true
    }

    suspend fun finishGesture(commit: Boolean) {
        if (!interactive) return
        val target = incoming
        if (!commit) {
            progress.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
            outgoing = null
            incoming = null
            interactive = false
            gestureForward = false
            progress.snapTo(1f)
            return
        }
        val forward = gestureForward
        val pageBefore = readingVm.state.value.page
        progress.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
        if (forward) {
            readingVm.swipeToChart()
        } else if (pageBefore == ReadingPage.HOME) {
            showResultOverlay = false
        } else {
            readingVm.back()
        }
        val now = currentSnapshot()
        if (target != null && now.reading.page == target.reading.page) {
            showResultOverlay = target.showResultOverlay
        }
        restingState = currentSnapshot()
        outgoing = null
        incoming = null
        interactive = false
        gestureForward = false
        progress.snapTo(1f)
    }

    // 非手势的换界：统一从右侧滑入；capture 完成叠出卦成时也走同一转场。
    val pendingAuto = !interactive && outgoing == null && actualKey != restingState.routeKey()
    LaunchedEffect(actualKey) {
        if (interactive) return@LaunchedEffect
        if (outgoing != null) {
            progress.snapTo(1f)
            outgoing = null
            incoming = null
            restingState = currentSnapshot()
            return@LaunchedEffect
        }
        if (actualKey == restingState.routeKey()) return@LaunchedEffect
        val from = restingState
        val to = currentSnapshot()
        outgoing = from
        incoming = to
        direction = 1f
        progress.snapTo(0f)
        progress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        restingState = to
        outgoing = null
        incoming = null
        progress.snapTo(1f)
    }
    SideEffect {
        if (!interactive && outgoing == null && actualSnapshot.routeKey() == restingState.routeKey() &&
            actualSnapshot != restingState
        ) restingState = actualSnapshot
    }

    SystemBackBridge(
        page = reading.page,
        hasChart = reading.request != null,
        overlayVisible = overlayVisible,
        captureBusy = captureBusy,
        onGestureStarted = { edge, edgeProgress ->
            // 有的机型对返回键也会回调 onBackStarted(EDGE_NONE)；那算普通换页，走“从右往左进”，不当跟手拖动。
            val started = edge != BackEventCompat.EDGE_NONE &&
                beginGesture(edge == BackEventCompat.EDGE_RIGHT)
            if (started) scope.launch { progress.snapTo(edgeProgress) }
            started
        },
        onGestureProgress = { edgeProgress ->
            scope.launch { if (interactive) progress.snapTo(edgeProgress) }
        },
        onGestureCancelled = { scope.launch { finishGesture(commit = false) } },
        onInvoked = { edge, fromGesture ->
            if (fromGesture) {
                scope.launch { finishGesture(commit = true) }
                true
            } else if (!interactive && outgoing == null) {
                when {
                    reading.page == ReadingPage.CHART ->
                        if (edge != BackEventCompat.EDGE_RIGHT) readingVm.back()
                    reading.page == ReadingPage.HOME && overlayVisible ->
                        if (edge == BackEventCompat.EDGE_RIGHT) {
                            if (reading.request != null) readingVm.swipeToChart()
                        } else showResultOverlay = false
                    reading.page == ReadingPage.HOME && captureBusy -> Unit
                    reading.page == ReadingPage.HOME -> {
                        if (edge == BackEventCompat.EDGE_RIGHT) {
                            if (reading.request != null) readingVm.swipeToChart()
                            return@SystemBackBridge true
                        }
                        // 首页已无可回退层：把普通返回交还给系统（退出），不能永久吞掉。
                        return@SystemBackBridge false
                    }
                    reading.request != null ->
                        if (edge == BackEventCompat.EDGE_RIGHT) readingVm.swipeToChart() else readingVm.back()
                    edge == BackEventCompat.EDGE_RIGHT -> Unit
                    else -> readingVm.back()
                }
                true
            } else {
                true
            }
        },
    )

    Surface(
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            // pointerInput 的 key 必须稳定：手势开始会把 interactive 置高，不能用它做 key 重启检测器。
            detectPageSwipe(
                backStartFraction = { if (readingVm.state.value.page == ReadingPage.CHART) 0.15f else 0.5f },
                onStart = { forward ->
                    val started = beginGesture(forward)
                    if (started) scope.launch { progress.snapTo(0f) }
                    started
                },
                onProgress = { fraction -> scope.launch { if (interactive) progress.snapTo(fraction) } },
                onEnd = { _, commit -> scope.launch { finishGesture(commit) } },
            )
        },
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
            val from = outgoing ?: if (pendingAuto) restingState else null
            val to = incoming ?: if (pendingAuto) actualSnapshot else null
            if (from != null && to != null) {
                val fraction = if (pendingAuto) 0f else progress.value
                val slideDirection = if (pendingAuto) 1f else direction
                AppScreen(
                    state = from,
                    captureVm = captureVm,
                    capture = capture,
                    readingVm = readingVm,
                    seats = seats,
                    onShowResult = { showResultOverlay = true },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        translationX = -slideDirection * fraction * size.width
                    },
                )
                AppScreen(
                    state = to,
                    captureVm = captureVm,
                    capture = capture,
                    readingVm = readingVm,
                    seats = seats,
                    onShowResult = { showResultOverlay = true },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        translationX = slideDirection * (1f - fraction) * size.width
                    },
                )
            } else {
                AppScreen(
                    state = actualSnapshot,
                    captureVm = captureVm,
                    capture = capture,
                    readingVm = readingVm,
                    seats = seats,
                    onShowResult = { showResultOverlay = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun AppScreen(
    state: ScreenSnapshot,
    captureVm: CaptureViewModel,
    capture: CaptureUiState,
    readingVm: ReadingViewModel,
    seats: List<CoinSeat>,
    onShowResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        val reading = state.reading
        when (reading.page) {
            ReadingPage.HOME, ReadingPage.CAST_CONFIRM -> CaptureHome(
                captureVm = captureVm,
                readingVm = readingVm,
                capture = capture,
                seats = seats,
                showResultOverlay = state.overlayVisible,
                onShowResult = onShowResult,
                readingError = reading.error,
            )

            ReadingPage.MANUAL -> ManualEntryScreen(
                state = reading,
                onBack = readingVm::back,
                onSelectLine = readingVm::selectLine,
                onClear = readingVm::clearManual,
                onPickTime = readingVm::setManualTime,
                onUseCurrentTime = readingVm::useCurrentManualTime,
                onMonthBranch = readingVm::setManualMonthBranch,
                onDayStem = readingVm::setManualDayStem,
                onDayBranch = readingVm::setManualDayBranch,
                onSubmit = readingVm::submitManual,
                topic = capture.topic,
                onTopicChange = captureVm::setTopic,
            )

            ReadingPage.CHART -> {
                val chart = reading.chart
                if (chart == null) {
                    CaptureHome(
                        captureVm = captureVm,
                        readingVm = readingVm,
                        capture = capture,
                        seats = seats,
                        showResultOverlay = false,
                        onShowResult = onShowResult,
                        readingError = reading.error,
                    )
                } else {
                    ChartScreen(
                        chart = chart,
                        topic = capture.topic,
                        note = capture.note,
                        onNoteChange = captureVm::setNote,
                        onTopicChange = captureVm::setTopic,
                    )
                }
            }
        }
    }
}

private fun CaptureStatus.isCaptureBusy(): Boolean =
    this is CaptureStatus.WaitingForMotion || this is CaptureStatus.Recording ||
        this is CaptureStatus.Settling || this is CaptureStatus.Committing ||
        this is CaptureStatus.PendingCast || this is CaptureStatus.Solving ||
        this is CaptureStatus.Resetting

@Composable
private fun CaptureHome(
    captureVm: CaptureViewModel,
    readingVm: ReadingViewModel,
    capture: CaptureUiState,
    seats: List<CoinSeat>,
    showResultOverlay: Boolean,
    onShowResult: () -> Unit,
    readingError: String?,
) {
    CaptureScreen(
        state = capture,
        readingError = readingError,
        seats = seats,
        poses = { captureVm.poses },
        coinRadius = captureVm.coinRadius,
        holeRatio = captureVm.holeRatio,
        onStart = captureVm::start,
        canStart = !capture.complete && capture.sensorReady &&
            !capture.solving && !capture.committing && !capture.resetting &&
            !capture.pendingCast,
        onResetSession = { captureVm.resetSession(onSuccess = readingVm::clearAll) },
        onManualEntry = readingVm::openManual,
        onTopicChange = captureVm::setTopic,
        showResultOverlay = showResultOverlay,
        onShowResult = onShowResult,
        onChart = {
            captureVm.completedCast()?.let { cast ->
                readingVm.beginCastChart(cast.hexagram, cast.castAt)
            }
        },
    )
}
