package com.liuyao.demo.ui

import com.liuyao.demo.capture.RecorderState
import com.liuyao.demo.capture.Sample
import com.liuyao.demo.capture.SensorRecorder
import com.liuyao.demo.capture.ShakeArm
import com.liuyao.demo.capture.SensorSource
import com.liuyao.demo.application.port.TraceRepository
import com.liuyao.demo.solver.Solver
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.util.TimeSource

/** "三个铜钱都静止了吗"——由物理核回答（APP 里用 [com.liuyao.demo.application.settleChecker]）。 */
fun interface SettleChecker {
    fun settled(trace: Trace): Boolean
}

/** 采集逻辑：开始 → 等运动 → 录制 → 判静 → 停稳判定 → 落盘；不依赖 Android。 */
class CaptureController(
    private val source: SensorSource,
    private val store: TraceRepository,
    private val solver: Solver,
    private val clock: TimeSource,
    /** 物理停稳判定。默认"一进尾巴就算停"，只用于没配物理核的场景。 */
    private val settle: SettleChecker = SettleChecker { true },
    private val recorder: SensorRecorder = SensorRecorder(tailUs = Int.MAX_VALUE),
    /** 连续安静多久算摇动结束（微秒）。 */
    private val quietUs: Int = QUIET_US,
    /** 尾巴里多久问一次物理核（微秒）。 */
    private val pollUs: Int = POLL_US,
    /** 摇动结束后最多等多久（微秒）。 */
    private val settleCapUs: Int = SETTLE_CAP_US,
    /** 每个样本都回调一次：给"边摇边算"喂数据。 */
    private val onSampleTap: ((Sample) -> Unit)? = null,
    /** 真正开始录的那一刻（第一次运动）：在线模型与铜钱座位要用同一个 t0。 */
    private val onRecordingStarted: ((Long) -> Unit)? = null,
    /** 提交调度：生产环境用后台线程 + main Handler；单测默认同步执行。 */
    private val commitExecutor: CommitExecutor = CommitExecutor { it() },
    /** 轨迹落盘、但还没记爻时调用（APP 用来写 pending）。在提交线程上执行。 */
    private val onTraceSaved: ((String) -> Unit)? = null,
) {

    private val committer = TraceCommitter(store, solver, commitExecutor, onTraceSaved)

    /** 采集阶段的纯状态机；`state.phase` 是它的投影。 */
    private val machine = CaptureMachine()

    /** 正在后台提交：期间不再重复收尾。 */
    @Volatile
    private var committing = false

    /** 提交代次：shutdown 后忽略在途提交的状态更新。 */
    @Volatile
    private var commitGeneration = 0

    var state: CaptureUiState = CaptureUiState()
        private set

    /** 本次投掷的起始时刻（与轨迹 t0_ns 相同）：在线模型的种子要用它。 */
    var startedAtNs: Long = 0L
        private set

    private var firstTsNs: Long = -1L
    private var lastUs: Int = 0
    private var quietSinceUs: Int = -1
    private var releaseUs: Int = -1
    private var lastPollUs: Int = -1
    private var accelQuiet = false
    private var gyroQuiet = false

    /**
     * 松手那一刻的快照：判停验它、落盘也用它。
     *
     * 只有指纹一致，正式投掷才能命中判停算出的结果；否则同一次投掷要算两遍物理
     * （真机上实测多花 5 秒）。
     */
    private var settleSnapshot: Trace? = null

    /**
     * 点完之后有没有真的摇过。
     *
     * 没有这道门槛，手机会在"点了但还没开始摇"的静止期被误判成"摇动结束"——
     * 真机上实测点完 0.4 s 就直接收尾了。用户点完可能要过几秒才动手。
     */
    private var seenMotion = false

    /** 传感器监听器是否已经注册（预热过）。 */
    private var sourceRunning = false

    /** 是否已经开始录（防抖判定通过之后）。 */
    private var recordingBegan = false

    /** 正在试录：有运动、但还没通过防抖判定。 */
    private var tentative = false

    /** 防抖判定器：区分"真的在摇"与"拿起手机碰了一下"。 */
    private val arm = ShakeArm()

    /** 点一下：进入"等待摇动"状态。没摇就一直等，**不录、不算**。 */
    fun start() {
        if (!machine.start()) return
        firstTsNs = -1L
        lastUs = 0
        quietSinceUs = -1
        releaseUs = -1
        lastPollUs = -1
        accelQuiet = false
        gyroQuiet = false
        seenMotion = false
        recordingBegan = false
        tentative = false
        arm.reset()
        settleSnapshot = null
        committing = false
        prewarm()
        state = CaptureUiState(phase = CapturePhase.RECORDING, rows = state.rows, waitingForMotion = true)
    }

    /**
     * 预热传感器：注册监听器但**不录、不算**（相位仍是 IDLE，样本直接丢弃）。
     *
     * 为什么需要：首次安装后第一次注册要等传感器 hub 唤醒，真机实测要几秒——
     * 用户点「摇卦」后立刻摇是没反应的。启动时先注册好，点下去就只剩状态切换。
     */
    /**
     * 传感器此刻是否还在供数。
     *
     * Android **没有**「监听器被注销」的回调：`registerListener` 只返回注册是否成功，
     * 系统在后台回收监听器、或 HAL 掉线时不会通知应用。唯一可靠的信号是
     * **样本是否还在流**——超过 [SENSOR_STALE_NS] 没有新样本，就当它已经停了。
     */
    val sensorAlive: Boolean get() = liveness.alive

    /** 存活探测（样本是否还在流）。 */
    private val liveness = com.liuyao.demo.capture.SensorLiveness()

    /**
     * 传感器被系统回收后重新注册（回到前台、或看门狗发现断流时调用）。
     *
     * 只在 IDLE 时动：摇动中重启会把一次投掷切断。重新注册后 [sensorAlive]
     * 立刻变 false，界面回到「正在唤醒传感器…」，等样本重新到达为止。
     *
     * @return 是否真的重新注册了
     */
    fun restartSensorsIfStale(): Boolean {
        if (machine.state != CaptureMachineState.Idle) return false
        if (sensorAlive) return false
        source.stop()
        sourceRunning = false
        liveness.reset()
        prewarm()
        state = state.copy(sensorReady = false)
        return true
    }

    fun prewarm() {
        if (sourceRunning) return
        source.start(::onSample)
        sourceRunning = true
    }

    /** 传感器回调入口。 */
    fun onSample(sample: Sample) {
        liveness.onSample()
        // 预热期（还没点开始）来的样本直接丢：不录、也不动状态
        if (machine.state == CaptureMachineState.Idle) return
        // 还没开始录：先"试录"，再由 ShakeArm 决定这一下算不算真的摇了。
        // 为什么要试录：真摇的开头几十毫秒不能丢；误触时整份丢弃。
        if (!recordingBegan) {
            val readout = MotionMath.readout(sample, state.motion)

            if (!tentative) {
                if (!MotionMath.isMotion(sample)) {
                    state = state.copy(motion = readout, waitingForMotion = true)
                    return
                }
                // 第一条"动"的样本：开试录，t0 就取这一刻（真摇时就是摇动的开始）
                firstTsNs = sample.timestampNs
                startedAtNs = clock.nowNs()
                recorder.start(startedAtNs)
                arm.reset()
                tentative = true
                // 试录也从第一运动样本开始：在线模型与 SensorRecorder 同时起源，复用全部防抖期样本。
                onRecordingStarted?.invoke(startedAtNs)
            }

            val candUs = ((sample.timestampNs - firstTsNs) / 1_000L).toInt()
            when (arm.onSample(candUs, MotionMath.deviationG(sample), MotionMath.gyroNorm(sample))) {
                ShakeArm.Verdict.ARMED -> {
                    // 真的摇了：从这一刻起才开始正式计时
                    tentative = false
                    recordingBegan = true
                    seenMotion = true
                    machine.armed()
                    state = state.copy(motion = readout)
                    syncPhase()
                }

                ShakeArm.Verdict.ABANDONED -> {
                    // 误触：丢掉试录的缓冲，回到等待
                    tentative = false
                    recorder.abandon()
                    firstTsNs = -1L
                    machine.abandon()
                    state = state.copy(motion = readout)
                    syncPhase()
                    return
                }

                ShakeArm.Verdict.CONTINUE -> {
                    // 观察期：样本照存（铜钱也跟着动），但还不算正式投掷
                    if (recorder.onSample(sample)) onSampleTap?.invoke(sample)
                    state = state.copy(motion = readout)
                    syncPhase()
                    return
                }
            }
        }

        val us = ((sample.timestampNs - firstTsNs) / 1_000L).toInt()
        lastUs = us

        if (recorder.onSample(sample)) onSampleTap?.invoke(sample)

        // 把最新读数带给界面（铜钱动画用它）
        state = state.copy(motion = MotionMath.readout(sample, state.motion))

        when (recorder.state) {
            RecorderState.RECORDING -> onWhileShaking(sample, us)
            RecorderState.TAIL -> onWhileSettling(us)
            RecorderState.IDLE, RecorderState.DONE -> Unit
        }
    }

    /** 判静：连续安静 [quietMs] 就当摇动结束。 */
    private fun onWhileShaking(sample: Sample, us: Int) {
        val quiet = MotionMath.isQuiet(sample)

        when (sample.kind) {
            com.liuyao.demo.capture.StreamKind.ACCEL -> accelQuiet = quiet
            com.liuyao.demo.capture.StreamKind.GYRO -> gyroQuiet = quiet
        }

        if (accelQuiet && gyroQuiet && seenMotion) {
            if (quietSinceUs < 0) quietSinceUs = us
        } else {
            quietSinceUs = -1
            if (!quiet) seenMotion = true
        }
        val quietElapsed = us >= MAX_RECORD_US || (accelQuiet && gyroQuiet && seenMotion && us - quietSinceUs >= quietUs)
        if (quietElapsed) {
            recorder.stop(); releaseUs = us; machine.quiet(us)
            state = state.copy(elapsedUs = us); syncPhase()
        }
        state = state.copy(elapsedUs = us)
        syncPhase()
    }

    /**
     * 尾巴里问物理"停了吗"。
     *
     * 关键认识：**模型里的停稳是"模拟"出来的，不是"等"出来的**。盒子静止之后，
     * 模型会自己往前推 `maxSteps` 看铜钱是否落定——再多录几百毫秒真实样本对判定
     * 毫无影响。所以这里不再轮询：判停一次，就**用判停的那份快照作为最终轨迹**，
     * 这样判停与正式投掷的轨迹指纹一致，物理只算一遍。
     */
    private fun onWhileSettling(us: Int) {
        if (committing) return
        state = state.copy(elapsedUs = us)
        if (lastPollUs >= 0 && us - lastPollUs < pollUs) return
        lastPollUs = us

        val overCap = releaseUs >= 0 && us - releaseUs >= settleCapUs
        // 只在松手那一刻取一次快照，之后一直用这一份：判停验它、落盘也用它，
        // 指纹才一致，物理才会命中缓存（否则等于白算一遍）。
        val snapshot = settleSnapshot ?: recorder.snapshot().also { settleSnapshot = it }
        // 模型里的停稳是"模拟"出来的，多录样本不会改变判定，所以不取新快照
        if (overCap || settle.settled(snapshot)) {
            finalize(snapshot)
        }
    }

    /** 兜底收尾：样本断流时由外部定时器调用（传感器死了也要能落盘）。 */
    fun forceFinish() {
        if (committing) return
        if (machine.state is CaptureMachineState.Settling) finalize(settleSnapshot ?: recorder.snapshot())
    }

    /**
     * 更新轨迹列表。列表读取由 ViewModel 在 IO 线程完成，控制器只接收不可变结果，
     * 不再在主线程碰 manifest / 目录。
     */
    fun updateRows(rows: List<TraceRow>) {
        state = state.copy(rows = rows)
    }

    /** 丢弃当前摘要卡片（重开一卦时用）。 */
    fun clearSummary() {
        if (state.summary != null) state = state.copy(summary = null)
    }

    /** 等待/录制中传感器持续断流：丢弃未完成的本次采集，回到可重试的 Idle 并显示原因。 */
    fun abortStalledRecording(message: String) {
        val phase = machine.state
        if (phase != CaptureMachineState.WaitingForMotion && phase !is CaptureMachineState.Recording) return
        recorder.abandon()
        tentative = false
        recordingBegan = false
        seenMotion = false
        settleSnapshot = null
        machine.reset()
        state = CaptureUiState(phase = CapturePhase.IDLE, rows = state.rows, error = message)
    }

    /** 采集器退出时调用（Activity 销毁）：停传感器并回到 IDLE，绝不半途落盘。 */
    fun shutdown() {
        source.stop()
        sourceRunning = false
        // 在途提交可能已经写了轨迹；忽略它回来的状态更新，pending 留给下次启动补投
        commitGeneration++
        committing = false
        machine.reset()
        if (state.phase != CapturePhase.IDLE || state.committing) {
            state = CaptureUiState(phase = CapturePhase.IDLE, rows = state.rows)
        }
    }

    // ---------------------------------------------------------------- 内部

    /**
     * 收尾提交。
     *
     * [recorded] 由调用方给出，而不是内部再取一次快照——判停用的是哪一份轨迹，
     * 落盘就必须是哪一份，否则指纹不同、物理要再算一遍（真机上实测多花了 5 秒）。
     *
     * **主线程只切状态**：统计、轨迹写入、manifest、pending 都在
     * [commitExecutor] 的线程里；完成后 post 回来。这样 768 KB 轨迹 + 多次 fsync
     * 不会落在 16 ms 的帧预算里。
     */
    private fun finalize(recorded: Trace) {
        if (committing) return
        // 注意：**不注销传感器**。
        // 真机上注册一次要等 hub 唤醒约 6 秒，投完一爻就注销的话，
        // 下一次点"摇卦"又要等 6 秒才收得到样本——用户看到的就是"摇不动"。
        // 保持注册、只把相位切回 IDLE：预热期来的样本会被 onSample 直接丢掉。
        recorder.finish()

        // 一条样本都没有：丢弃，不落盘
        if (recorder.sampleCount == 0) {
            machine.reset()
            state = CaptureUiState(phase = CapturePhase.IDLE, rows = state.rows)
            return
        }

        if (!machine.beginCommit()) return
        committing = true
        val generation = ++commitGeneration
        val accelRange = source.accelRange
        val gyroRange = source.gyroRange
        state = state.copy(committing = true, error = null)
        syncPhase()

        committer.submit(recorded, accelRange, gyroRange) { result ->
            if (generation != commitGeneration) return@submit
            committing = false
            machine.done()
            state = CaptureUiState(
                phase = CapturePhase.IDLE,
                rows = if (result.rows.isEmpty()) state.rows else result.rows,
                summary = result.summary,
                error = result.error,
            )
        }
    }

    /** 把纯状态机映射回 `CaptureUiState` 的向后兼容字段。 */
    private fun syncPhase() {
        state = state.withMachine(machine.state)
    }

    companion object {
        /** 判静阈值：比力偏离 1g 超过这个比例就不算安静。 */
        const val GRAVITY = MotionMath.GRAVITY

        /** 判静阈值：角速度模长（rad/s）。 */
        const val QUIET_GYRO = MotionMath.QUIET_GYRO

        /** 连续安静多久算摇动结束。 */
        const val QUIET_US = 400_000

        /** 尾巴里多久问一次物理核。 */
        const val POLL_US = 200_000

        /** 摇动结束后最多等多久：只是防死锁的兜底（物理里已经不再封顶）。 */
        const val SETTLE_CAP_US = 180_000_000

        /** 单次摇动最多录 60 s（从第一运动样本起）；到点进入收尾，对齐 README 的 60 s 上限。 */
        const val MAX_RECORD_US = 60_000_000
    }
}
