package com.liuyao.demo

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.liuyao.demo.application.CastOutcome
import com.liuyao.demo.application.CoinPose
import com.liuyao.demo.application.CoinSeat
import com.liuyao.demo.application.chartCastAt
import com.liuyao.demo.application.previewSeats
import com.liuyao.demo.application.toChartHexagram
import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.ui.CaptureController
import com.liuyao.demo.ui.CapturePhase
import com.liuyao.demo.ui.CaptureUiState
import com.liuyao.demo.ui.TraceRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

data class CompletedCast(val hexagram: HexagramValue, val castAt: Instant?)

/**
 * 采集/投掷/持久化的唯一所有者。
 *
 * Activity 只负责生命周期转发和渲染；依赖由 `bootstrap.AppGraph` 装配，本类不
 * 创建文件仓库或业务用例。配置变更时 ViewModel 存活，真正销毁时在 `onCleared`
 * 统一关闭在线模型与提交线程。
 *
 * 线程模型：
 * - 传感器回调、`CaptureController`、`StateFlow` 发布都在主线程；
 * - 物理在 `Dispatchers.Default`；
 * - 轨迹/会话落盘在 `liuyao-commit` 单线程，完成后 post 回主线程。
 */
class CaptureViewModel(
    dependencies: CaptureDependencies,
) : ViewModel() {

    private val params = dependencies.params
    private val traces = dependencies.traces
    private val throwCache = dependencies.throwCache
    private val live = dependencies.live
    private val haptics = dependencies.haptics
    private val commitExecutor = dependencies.commitExecutor
    private val cast = dependencies.cast
    private val source = dependencies.source
    private val solver = dependencies.solver
    private val clock = dependencies.clock

    private val _seats = MutableStateFlow(previewSeats(1L))
    val seats: StateFlow<List<CoinSeat>> = _seats.asStateFlow()

    private val controller = CaptureController(
        source = source,
        store = traces,
        solver = solver,
        clock = clock,
        settle = live.settleChecker,
        onSampleTap = { live.offer(it) },
        onRecordingStarted = { t0 ->
            // 真正开录的那一刻才建在线模型、才定铜钱座位（等待期什么都不跑）
            live.reset(t0, cast.session.lines.size)
            _seats.value = previewSeats(t0 xor (cast.session.lines.size.toLong() shl 32))
        },
        commitExecutor = commitExecutor,
        // 轨迹落盘、summary 可见之前把 pending 写进会话；这里已经在提交线程上
        onTraceSaved = { id -> cast.noteSaved(id) },
    )

    private var solving = false
    private var resetting = false
    private var topic = ""
    private var note = ""
    private var screenResumed = false
    private var attemptedSummaryId: String? = null
    private var failedSummaryId: String? = null
    private var tailSinceMs = 0L
    private var sensorStallSinceMs = 0L
    private var lastElapsedPublishMs = 0L
    private var castError: String? = null

    private val _state = MutableStateFlow(snapshot())
    val state: StateFlow<CaptureUiState> = _state.asStateFlow()

    /** 模型当前姿态（只读投影；CoinField 在 draw 阶段读）。 */
    val poses: List<CoinPose> get() = live.poses

    val coinRadius: Float = params.geometry.r / params.geometry.lx
    val holeRatio: Float = (params.geometry.holeSide / 2f) / params.geometry.r

    init {
        controller.prewarm()
        publish()

        // 读 manifest 也会碰磁盘；启动时不要占主线程
        viewModelScope.launch {
            val rows = loadRows()
            controller.updateRows(rows)
            publish()
        }
        viewModelScope.launch { resumePending() }
        viewModelScope.launch { ticker() }
        viewModelScope.launch { watchdog() }
    }

    // ---------------------------------------------------------------- 用户意图

    fun start() {
        if (solving || resetting || _state.value.committing) return
        // 刚提交完、ticker 还没把 solving 置起来的窗口里，也不能开始下一次摇动：
        // 否则 live 模型的 throwIndex 会按旧的 lines.size 生成。
        if (pendingSummaryId() != null) return
        throwCache.clear()
        attemptedSummaryId = null
        failedSummaryId = null
        castError = null
        controller.start()
        publish()
    }

    fun resetSession(onSuccess: () -> Unit = {}) {
        if (solving || resetting || _state.value.committing) return
        resetting = true
        attemptedSummaryId = null
        failedSummaryId = null
        castError = null
        publish()

        viewModelScope.launch {
            try {
                // 会话保存和几百个 trace 的 delete + fsync 都不该占主线程
                withContext(Dispatchers.IO) {
                    cast.reset()
                    traces.clear()
                }
                // 全部清盘成功后才清 UI 侧输入与摘要；失败时原来的草稿/摘要仍可见可重试。
                topic = ""
                note = ""
                controller.clearSummary()
                onSuccess()
                controller.updateRows(loadRows())
            } catch (t: Throwable) {
                castError = "重开失败：${t.message ?: t::class.simpleName}"
            } finally {
                resetting = false
                publish()
            }
        }
    }

    /** 已完成摇卦的只读排盘输入；未满六爻时返回 null。 */
    fun completedCast(): CompletedCast? {
        val session = cast.session
        val hexagram = session.toChartHexagram() ?: return null
        return CompletedCast(hexagram, session.chartCastAt())
    }

    /** 保存首页填写的所占之事；重开一卦时清空。 */
    fun setTopic(value: String) {
        val next = value.take(80)
        if (next == topic) return
        topic = next
        publish()
    }

    /** 保存排盘页的备注；重开一卦时清空。 */
    fun setNote(value: String) {
        val next = value.take(160)
        if (next == note) return
        note = next
        publish()
    }

    // ---------------------------------------------------------------- 生命周期

    fun onScreenResumed() {
        screenResumed = true
        controller.restartSensorsIfStale()
        controller.prewarm()
        publish()
    }

    fun onScreenPaused() {
        screenResumed = false
    }

    override fun onCleared() {
        cast.cancelPendingWrites()
        controller.shutdown()
        live.close()
        commitExecutor.close()
        super.onCleared()
    }

    // ---------------------------------------------------------------- 内部

    private fun snapshot(): CaptureUiState = controller.state.copy(
        lines = cast.session.lineLabels(),
        topic = topic,
        note = note,
        voided = cast.session.voided,
        solving = solving,
        committing = controller.state.committing,
        sensorReady = controller.sensorAlive,
        error = castError ?: controller.state.error,
        complete = cast.session.complete,
        resetting = resetting,
        pendingCast = pendingSummaryId() != null,
    )

    /** 已有 summary、但还没开始投的那一爻；null 表示没有待投。 */
    private fun pendingSummaryId(): String? {
        val row = controller.state.summary ?: return null
        // 已经失败过的 summary 不再算“正在提交”：它要能被错误条显示，
        // 也要允许下一次摇动（start 会清掉失败标记并重试这一条）。
        if (row.id == failedSummaryId) return null
        return if (cast.shouldCast(row.id)) row.id else null
    }

    private fun publish() {
        val next = snapshot()
        val previous = _state.value
        if (next == previous) return

        // 状态机每次传感器回调都会推进 elapsedUs，但当前界面不显示它。
        // 只让“仅计时变化”最多每 250 ms 发射一次，避免录制期间以 60 Hz
        // 让整屏重组；阶段、文案、卦爻、错误等任何可见变化仍立即发布。
        val nowMs = SystemClock.elapsedRealtime()
        val onlyElapsed = next.copy(elapsedUs = previous.elapsedUs) == previous
        if (onlyElapsed && nowMs - lastElapsedPublishMs < 250L) return

        _state.value = next
        lastElapsedPublishMs = nowMs
    }

    /** manifest 读取 + TraceRow 映射，调用方负责切到 IO。 */
    private suspend fun loadRows(): List<TraceRow> = withContext(Dispatchers.IO) {
        traces.list().map { TraceRow(it, null) }
    }

    /**
     * 刚存下一条轨迹 → 后台投一爻。
     *
     * 只在 ticker 里检查，避免 Compose effect 的取消/重入；同一个 summary 只尝试一次，
     * 失败后由用户重开或下一次摇动触发。
     */
    private fun maybeCast() {
        if (solving || resetting) return
        val row = controller.state.summary ?: return
        if (attemptedSummaryId == row.id) return
        if (!cast.shouldCast(row.id)) return

        attemptedSummaryId = row.id
        solving = true
        publish()
        viewModelScope.launch {
            try {
                val outcome = withContext(Dispatchers.Default) { cast.cast(row.id) }
                android.util.Log.d("Liuyao", "cast → $outcome")
                val failed = outcome as? CastOutcome.Failed
                if (failed != null) {
                    failedSummaryId = row.id
                    castError = failed.reason
                } else {
                    failedSummaryId = null
                    castError = null
                }
            } catch (t: Exception) {
                failedSummaryId = row.id
                castError = "投掷失败：${t.message ?: t::class.simpleName}"
            } finally {
                solving = false
                publish()
            }
        }
    }

    private suspend fun resumePending() {
        val outcome = withContext(Dispatchers.Default) { cast.resumePending() }
        if (outcome != null) {
            castError = (outcome as? CastOutcome.Failed)?.reason
            publish()
        }
    }

    /** 60Hz 发布状态 + 触感 + 尾巴兜底 + 触发投爻。 */
    private suspend fun ticker() {
        while (currentCoroutineContext().isActive) {
            val phase = controller.state.phase
            val active = phase == CapturePhase.RECORDING || phase == CapturePhase.TAIL ||
                controller.state.committing
            delay(if (active) 16 else 100)

            publish()
            if (controller.state.phase == CapturePhase.RECORDING) {
                haptics.fire(live.drainImpact())
            }
            val nowMs = SystemClock.elapsedRealtime()
            val stallPhase = controller.state.phase
            if ((stallPhase == CapturePhase.RECORDING || stallPhase == CapturePhase.TAIL) && !controller.sensorAlive) {
                if (sensorStallSinceMs == 0L) sensorStallSinceMs = nowMs
                else if (nowMs - sensorStallSinceMs >= 3_000L) {
                    sensorStallSinceMs = 0L
                    if (stallPhase == CapturePhase.TAIL) {
                        controller.forceFinish()
                    } else {
                        controller.abortStalledRecording("传感器断流，本次摇动已取消，请重新开始")
                    }
                    publish()
                }
            } else {
                sensorStallSinceMs = 0L
            }

            if (controller.state.phase == CapturePhase.TAIL) {
                if (tailSinceMs == 0L) tailSinceMs = SystemClock.elapsedRealtime()
                val capMs = CaptureController.SETTLE_CAP_US / 1_000L + 2_000L
                if (SystemClock.elapsedRealtime() - tailSinceMs > capMs) {
                    controller.forceFinish()
                    tailSinceMs = 0L
                }
            } else {
                tailSinceMs = 0L
            }
            maybeCast()
        }
    }

    /**
     * 传感器看门狗：Android 没有「监听器被注销」的回调，只能靠样本是否还在流判断。
     */
    private suspend fun watchdog() {
        var lastReady = controller.sensorAlive
        var lastRestartMs = 0L
        while (currentCoroutineContext().isActive) {
            delay(400)
            val ready = controller.sensorAlive
            if (ready != lastReady) {
                lastReady = ready
                publish()
            }
            val nowMs = SystemClock.elapsedRealtime()
            if (screenResumed && !ready && nowMs - lastRestartMs > 8_000L) {
                if (controller.restartSensorsIfStale()) {
                    lastRestartMs = nowMs
                    lastReady = false
                    publish()
                }
            }
        }
    }

}
