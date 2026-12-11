package com.liuyao.demo.ui

/**
 * 采集阶段的纯状态机。
 *
 * 只负责"哪些阶段可以互相到达"，不碰传感器、计时、缓冲和 IO。控制器把
 * 样本事件喂进来，再按 [state] 渲染 [CaptureUiState] 的向后兼容字段。
 *
 * 合法边：
 * ```
 * Idle --start--> WaitingForMotion --armed--> Recording --quiet--> Settling --commit--> Committing --done--> Idle
 *                      ^                          |
 *                      +-------- abandon --------+
 * ```
 * 其余调用一律忽略（幂等），测试见 `CaptureMachineTest`。
 */
internal sealed interface CaptureMachineState {
    data object Idle : CaptureMachineState
    data object WaitingForMotion : CaptureMachineState
    data class Recording(val elapsedUs: Int) : CaptureMachineState
    data class Settling(val elapsedUs: Int) : CaptureMachineState
    data object Committing : CaptureMachineState
}

internal class CaptureMachine {

    var state: CaptureMachineState = CaptureMachineState.Idle
        private set

    /** 点一下开始。只有 Idle 能进等待摇动。 */
    fun start(): Boolean {
        if (state != CaptureMachineState.Idle) return false
        state = CaptureMachineState.WaitingForMotion
        return true
    }

    /** 防抖通过：真的开始摇。 */
    fun armed(): Boolean {
        if (state != CaptureMachineState.WaitingForMotion) return false
        state = CaptureMachineState.Recording(0)
        return true
    }

    /** 试录误触：回到同一个等待态。 */
    fun abandon(): Boolean {
        if (state != CaptureMachineState.WaitingForMotion) return false
        state = CaptureMachineState.WaitingForMotion
        return true
    }

    /** 录制中的计时更新。 */
    fun recording(elapsedUs: Int): Boolean {
        if (state !is CaptureMachineState.Recording) return false
        state = CaptureMachineState.Recording(elapsedUs)
        return true
    }

    /** 连续安静够了：进入尾巴。 */
    fun quiet(elapsedUs: Int): Boolean {
        if (state !is CaptureMachineState.Recording) return false
        state = CaptureMachineState.Settling(elapsedUs)
        return true
    }

    /** 开始提交：只有尾巴可以提交。 */
    fun beginCommit(): Boolean {
        if (state !is CaptureMachineState.Settling) return false
        state = CaptureMachineState.Committing
        return true
    }

    /** 提交完成（成功或失败都回 Idle，由 UI 的 error 字段区分）。 */
    fun done(): Boolean {
        if (state != CaptureMachineState.Committing) return false
        state = CaptureMachineState.Idle
        return true
    }

    /** 兜底/销毁：无条件回 Idle。 */
    fun reset() {
        state = CaptureMachineState.Idle
    }
}

/** 把状态机映射回 `CaptureUiState` 的向后兼容字段。 */
internal fun CaptureUiState.withMachine(machine: CaptureMachineState): CaptureUiState = copy(
    phase = when (machine) {
        CaptureMachineState.Idle -> CapturePhase.IDLE
        CaptureMachineState.WaitingForMotion,
        is CaptureMachineState.Recording,
        -> CapturePhase.RECORDING
        is CaptureMachineState.Settling,
        CaptureMachineState.Committing,
        -> CapturePhase.TAIL
    },
    waitingForMotion = machine == CaptureMachineState.WaitingForMotion,
)
