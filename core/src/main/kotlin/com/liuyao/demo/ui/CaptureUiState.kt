package com.liuyao.demo.ui

import com.liuyao.demo.trace.StoredTrace

/** 最近一次传感器读数（给铜钱动画用）。 */
data class MotionReadout(
    val ax: Float = 0f,
    val ay: Float = 0f,
    val az: Float = 9.80665f,
    val gx: Float = 0f,
    val gy: Float = 0f,
    val gz: Float = 0f,
)

/** 屏幕状态。录制中只有 RECORDING 一个"活"状态，松手后进 TAIL。 */
enum class CapturePhase { IDLE, RECORDING, TAIL }

/**
 * UI 的**封闭状态**：由 [CaptureUiState] 的底层字段按固定优先级归约而来。
 *
 * 为什么还要这一层：`phase + waitingForMotion + solving + committing + ...`
 * 可以组合出十几亿种"看起来合法"的组合，界面只能靠 if 顺序猜。
 * Composable 只 `when (status)`，非法组合在归约里就被收口。
 *
 * 注意：这是 **UI 状态机**。控制器内部仍保留 [CapturePhase] 与录制缓冲状态；
 * 把 reducer 完全下沉到控制器是下一步。
 */
sealed interface CaptureStatus {
    data object WaitingForSensor : CaptureStatus
    data object Idle : CaptureStatus
    data object WaitingForMotion : CaptureStatus
    data class Recording(val elapsedUs: Int) : CaptureStatus
    data class Settling(val elapsedUs: Int) : CaptureStatus
    data object Committing : CaptureStatus
    data object Solving : CaptureStatus
    data object PendingCast : CaptureStatus
    data object Resetting : CaptureStatus
    data object Complete : CaptureStatus
    data class Error(val message: String) : CaptureStatus
}

/**
 * 列表里的一行。
 *
 * @param verified 校验结果；null = 还没校验过（不是"校验失败"）
 */
data class TraceRow(
    val entry: StoredTrace,
    val verified: Boolean?,
) {
    val id: String get() = entry.id
}

/**
 * 一整屏的状态。Composable 只读它、只发事件，不自己算东西。
 *
 * @param elapsedUs 录制中已经录了多久（来自最近一条样本）
 * @param summary   刚存下的那条；非 null 时 UI 显示摘要卡片
 */
data class CaptureUiState(
    val phase: CapturePhase = CapturePhase.IDLE,
    val elapsedUs: Int = 0,
    val rows: List<TraceRow> = emptyList(),
    val summary: TraceRow? = null,
    /** 已投出的六爻，每项是 `少阳` / `老阳` / `少阴` / `老阴`。 */
    val lines: List<String> = emptyList(),
    /** 用户在首页填写的所占之事。 */
    val topic: String = "",
    /** 排盘页卦辞下方的备注。 */
    val note: String = "",
    /** 最近一次传感器读数，铜钱动画跟着它动。 */
    val motion: MotionReadout = MotionReadout(),
    /** 整卦是否因"立着"被作废。 */
    val voided: Boolean = false,
    /** 正在解这一爻（物理还没跑完）。 */
    val solving: Boolean = false,

    /** 正在把这一投落盘（统计、轨迹、manifest、pending）。 */
    val committing: Boolean = false,

    /** 最近一次提交/触发的错误；null 表示没有错误。 */
    val error: String? = null,

    /** 六爻是否已满（界面用它禁用开始）。 */
    val complete: Boolean = false,

    /** 正在重开一卦（清会话 + 删轨迹）。 */
    val resetting: Boolean = false,

    /** 已有轨迹落盘、但还没开始投爻：此时不能再开始下一次摇动。 */
    val pendingCast: Boolean = false,

    /** 已经点了开始，但还没检测到摇动（用户可能还没开始摇）。 */
    val waitingForMotion: Boolean = false,

    /**
     * 传感器是否已经开始供数。
     *
     * 首次注册后，传感器 hub 要几秒才真正开始投递样本（真机实测 5.9 秒）。
 * 没好之前必须禁用“首请”，否则用户会以为摇不动。
     */
    val sensorReady: Boolean = false,
) {
    /**
     * 固定优先级归约。Composable 只读它，不再自己组合 phase/布尔。
     *
     * 顺序：重开 > 提交 > 求解 > 待投 > 错误 > 六爻满 > 等待摇动 > 录制 > 落定 >
     * 传感器未就绪 > 空闲。
     *
     * 传感器断流不能把进行中的摇动改写成 WaitingForSensor：那会让忙碌保护、
     * 返回键拦截与“重开”按钮误判为空闲，从而在录制/落定时打断正在进行的投掷。
     */
    val status: CaptureStatus
        get() = when {
            resetting -> CaptureStatus.Resetting
            committing -> CaptureStatus.Committing
            solving -> CaptureStatus.Solving
            pendingCast -> CaptureStatus.PendingCast
            error != null -> CaptureStatus.Error(error)
            complete -> CaptureStatus.Complete
            phase == CapturePhase.RECORDING && waitingForMotion -> CaptureStatus.WaitingForMotion
            phase == CapturePhase.RECORDING -> CaptureStatus.Recording(elapsedUs)
            phase == CapturePhase.TAIL -> CaptureStatus.Settling(elapsedUs)
            !sensorReady -> CaptureStatus.WaitingForSensor
            else -> CaptureStatus.Idle
        }
}
