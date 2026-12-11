package com.liuyao.demo.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 采集阶段纯状态机的合法边与非法边。 */
class CaptureMachineTest {

    @Test
    fun `62 合法边按顺序推进`() {
        val m = CaptureMachine()
        assertEquals(CaptureMachineState.Idle, m.state)

        assertTrue(m.start())
        assertEquals(CaptureMachineState.WaitingForMotion, m.state)

        assertTrue(m.armed())
        assertEquals(CaptureMachineState.Recording(0), m.state)

        assertTrue(m.recording(1234))
        assertEquals(CaptureMachineState.Recording(1234), m.state)

        assertTrue(m.quiet(5678))
        assertEquals(CaptureMachineState.Settling(5678), m.state)

        assertTrue(m.beginCommit())
        assertEquals(CaptureMachineState.Committing, m.state)

        assertTrue(m.done())
        assertEquals(CaptureMachineState.Idle, m.state)
    }

    @Test
    fun `62b 非法边不改变状态`() {
        val m = CaptureMachine()
        assertFalse(m.armed(), "Idle 不能直接 armed")
        assertFalse(m.quiet(1), "Idle 不能 quiet")
        assertFalse(m.beginCommit(), "Idle 不能 beginCommit")
        assertFalse(m.done(), "Idle 不能 done")

        assertTrue(m.start())
        assertFalse(m.start(), "重复 start 幂等")
        assertFalse(m.quiet(1), "等待摇动不能直接进尾巴")
        assertFalse(m.beginCommit(), "等待摇动不能提交")
        assertTrue(m.abandon())
        assertEquals(CaptureMachineState.WaitingForMotion, m.state)

        assertTrue(m.armed())
        assertFalse(m.beginCommit(), "录制中不能直接提交")
        assertTrue(m.quiet(2))
        assertTrue(m.beginCommit())
        assertFalse(m.beginCommit(), "重复提交幂等")

        m.reset()
        assertEquals(CaptureMachineState.Idle, m.state)
    }
}
