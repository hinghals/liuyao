package com.liuyao.demo.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** UI 封闭状态的归约规则：Composable 只依赖 [CaptureUiState.status]。 */
class CaptureStatusTest {

    private val base = CaptureUiState(sensorReady = true)

    @Test
    fun `61 每个状态都能归约到唯一 CaptureStatus`() {
        assertEquals(CaptureStatus.Idle, base.status)

        assertEquals(CaptureStatus.WaitingForSensor, base.copy(sensorReady = false).status)
        assertEquals(
            CaptureStatus.WaitingForMotion,
            base.copy(phase = CapturePhase.RECORDING, waitingForMotion = true).status,
        )
        assertEquals(
            CaptureStatus.Recording(1234),
            base.copy(phase = CapturePhase.RECORDING, elapsedUs = 1234).status,
        )
        assertEquals(
            CaptureStatus.Settling(5678),
            base.copy(phase = CapturePhase.TAIL, elapsedUs = 5678).status,
        )
        assertEquals(CaptureStatus.Committing, base.copy(phase = CapturePhase.TAIL, committing = true).status)
        assertEquals(CaptureStatus.Solving, base.copy(solving = true).status)
        assertEquals(CaptureStatus.PendingCast, base.copy(pendingCast = true).status)
        assertEquals(CaptureStatus.Complete, base.copy(complete = true).status)
        assertEquals(CaptureStatus.Resetting, base.copy(resetting = true).status)
        assertEquals(CaptureStatus.Error("保存失败"), base.copy(error = "保存失败").status)
    }

    @Test
    fun `61b 忙碌状态优先级高于底层 phase`() {
        val busy = base.copy(
            phase = CapturePhase.TAIL,
            committing = true,
            solving = true,
            pendingCast = true,
            complete = true,
            error = "x",
        )
        assertEquals(CaptureStatus.Committing, busy.status, "提交中优先于求解/待投/错误")
        assertEquals(CaptureStatus.Resetting, busy.copy(resetting = true).status, "重开优先级最高")
        assertEquals(
            CaptureStatus.Error("x"),
            busy.copy(committing = false, solving = false, pendingCast = false, complete = false).status,
        )
    }

    @Test
    fun `61c 传感器断流不会把进行中的录制伪装成等待传感器`() {
        val waiting = base.copy(
            sensorReady = false,
            phase = CapturePhase.RECORDING,
            waitingForMotion = true,
        )
        assertEquals(CaptureStatus.WaitingForMotion, waiting.status)
        assertEquals(
            CaptureStatus.Recording(1200),
            waiting.copy(waitingForMotion = false, elapsedUs = 1200).status,
        )
        assertEquals(
            CaptureStatus.Settling(3400),
            waiting.copy(waitingForMotion = false, phase = CapturePhase.TAIL, elapsedUs = 3400).status,
        )
        assertEquals(CaptureStatus.WaitingForSensor, base.copy(sensorReady = false).status)
    }
}
