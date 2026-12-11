package com.liuyao.demo

import android.app.Application
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.liuyao.demo.application.CastOutcome
import com.liuyao.demo.application.CastUseCase
import com.liuyao.demo.application.CoinPose
import com.liuyao.demo.application.CoinSeat
import com.liuyao.demo.application.PhysicsApi
import com.liuyao.demo.application.ThrowCache
import com.liuyao.demo.application.previewSeats
import com.liuyao.demo.capture.SensorManagerSource
import com.liuyao.demo.physics.Params
import com.liuyao.demo.solver.StubSolver
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.SessionStore
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceStore
import com.liuyao.demo.ui.CaptureController
import com.liuyao.demo.ui.CapturePhase
import com.liuyao.demo.ui.CaptureUiState
import com.liuyao.demo.ui.TraceRow
import com.liuyao.demo.util.SystemTimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 采集/投掷/持久化的唯一所有者。
 *
 * Activity 只负责生命周期转发和渲染；控制器状态、LiveRunner、CastUseCase、
 * 提交线程都活在这里，转屏/分屏不会重建它们。`viewModelScope` 取消时统一收尾。
 *
 * 线程模型：
 * - 传感器回调、`CaptureController`、`StateFlow` 发布都在主线程；
 * - 物理在 `Dispatchers.Default`；
 * - 轨迹/会话落盘在 `liuyao-commit` 单线程，完成后 post 回主线程。
 */
class CaptureViewModel(app: Application) : AndroidViewModel(app) {

    private val params = Params()
    private val traces = TraceStore(File(app.filesDir, "traces"))
    private val sessions = SessionStore(app.filesDir)
    private val throwCache = ThrowCache()
    private val live = LiveRunner(params)
    private val haptics = ImpactHaptics(app)
    private val commitExecutor = AndroidCommitExecutor()

    private val cast = CastUseCase(
        traces = traces,
        sessions = sessions,
        params = params,
        simulate = { trace, p, index ->
            live.takeResult()?.also { android.util.Log.d("Liuyao", "cast from live") }
                ?: throwCache.get(trace, index)?.also { android.util.Log.d("Liuyao", "cast hit settle cache") }
                ?: PhysicsApi.evaluateThrow(trace, p, index).also {
                    android.util.Log.d("Liuyao", "cast miss cache → simulate")
                    throwCache.put(trace, index, it)
                }
        },
    )

    private val source = SensorManagerSource(app.getSystemService(SensorManager::class.java))

    private val _seats = MutableStateFlow(previewSeats(1L))
    val seats: StateFlow<List<CoinSeat>> = _seats.asStateFlow()

    private val controller = CaptureController(
        source = source,
        store = traces,
        solver = StubSolver(),
        clock = SystemTimeSource(),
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
    private var screenResumed = false
    private var attemptedSummaryId: String? = null
    private var tailSinceMs = 0L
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
        viewModelScope.launch(Dispatchers.Default) { warmUp() }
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
        castError = null
        controller.start()
        publish()
    }

    fun resetSession() {
        if (solving || resetting || _state.value.committing) return
        resetting = true
        attemptedSummaryId = null
        castError = null
        controller.clearSummary()
        publish()

        viewModelScope.launch {
            try {
                // 会话保存和几百个 trace 的 delete + fsync 都不该占主线程
                withContext(Dispatchers.IO) {
                    cast.reset()
                    traces.clear()
                }
                controller.updateRows(loadRows())
            } catch (t: Throwable) {
                castError = "重开失败：${t.message ?: t::class.simpleName}"
            } finally {
                resetting = false
                publish()
            }
        }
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
        controller.shutdown()
        live.close()
        commitExecutor.close()
        super.onCleared()
    }

    // ---------------------------------------------------------------- 内部

    private fun snapshot(): CaptureUiState = controller.state.copy(
        lines = cast.session.lineLabels(),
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
        return if (cast.shouldCast(row.id)) row.id else null
    }

    private fun publish() {
        _state.value = snapshot()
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
                castError = (outcome as? CastOutcome.Failed)?.reason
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

    /** 只为了让 JIT 编译热循环，不参与任何占断。 */
    private fun warmUp() {
        val n = 1_600
        val t = IntArray(n) { it * 2_500 }
        val accel = FloatArray(n * 3) { if (it % 3 == 2) 9.80665f else 0f }
        val gyro = FloatArray(n * 3) { 0.1f * (it % 5) }
        val trace = Trace(
            t0Ns = 0L,
            shakeEndUs = 2_500 * (n - 1),
            flags = 0,
            accel = SensorStream(t, accel),
            gyro = SensorStream(t, gyro),
        )
        val started = System.nanoTime()
        repeat(2) { PhysicsApi.evaluateThrow(trace, params, 0) }
        android.util.Log.d("Liuyao", "warmup ${(System.nanoTime() - started) / 1_000_000}ms")
    }
}
