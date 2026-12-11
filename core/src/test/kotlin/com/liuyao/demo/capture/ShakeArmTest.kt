package com.liuyao.demo.capture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 防抖：区分"真的在摇"与"拿起手机碰了一下"。
 *
 * 阈值来自六条真机轨迹的实测：真摇峰值 2.3–4.3g、陀螺 8–10；误触 0.2g、陀螺 0.8。
 */
class ShakeArmTest {

    /** 91 轻微抖动不足以开始：拿起手机就是这种 */
    @Test
    fun `91 轻微抖动不开始`() {
        val arm = ShakeArm()
        var verdict = ShakeArm.Verdict.CONTINUE
        // 0.2g 的偏离，持续 1 秒——连"动"的门槛（0.25g）都不到
        for (i in 0..400) {
            verdict = arm.onSample(i * 2_500, devG = 0.2f, gyroNorm = 0.8f)
            assertEquals(ShakeArm.Verdict.CONTINUE, verdict, "第 $i 条就下结论了")
        }
        assertEquals(0, arm.motionSamples, "不该记录到任何'动'的样本")
    }

    /** 92 一下猛磕不能算：峰值够，但持续时间不够 */
    @Test
    fun `92 单次猛磕不开始`() {
        val arm = ShakeArm()
        var verdict = ShakeArm.Verdict.CONTINUE
        // 25 ms 内几条 2.5g 的冲击
        for (i in 0..9) {
            verdict = arm.onSample(i * 2_500, devG = 2.5f, gyroNorm = 0f)
            assertEquals(ShakeArm.Verdict.CONTINUE, verdict, "磕一下不该判定开始")
        }
        // 随后安静 200 ms：判定"刚才那下不算"
        verdict = arm.onSample(10 * 2_500 + 200_000, devG = 0f, gyroNorm = 0f)
        assertEquals(ShakeArm.Verdict.ABANDONED, verdict)
        assertEquals(0, arm.motionSamples, "放弃后应当清零")
    }

    /** 93 持续摇动才判定开始 */
    @Test
    fun `93 持续摇动判定开始`() {
        val arm = ShakeArm()
        var armedAt = -1
        for (i in 0..200) {
            val us = i * 2_500
            val verdict = arm.onSample(us, devG = 2.5f, gyroNorm = 6f)
            if (verdict == ShakeArm.Verdict.ARMED && armedAt < 0) armedAt = us
        }
        assertTrue(armedAt >= ShakeArm.MIN_SPAN_US, "应当至少摇满 ${ShakeArm.MIN_SPAN_US} us 才判定：$armedAt")
        assertEquals(ShakeArm.Verdict.ARMED, arm.onSample(600_000, 2.5f, 6f))
    }

    /** 94 陀螺单独达标也算：甩腕不一定有大的线加速度 */
    @Test
    fun `94 陀螺够大也算开始`() {
        val arm = ShakeArm()
        var verdict = ShakeArm.Verdict.CONTINUE
        for (i in 0..200) {
            verdict = arm.onSample(i * 2_500, devG = 0.3f, gyroNorm = 5f)
        }
        assertEquals(ShakeArm.Verdict.ARMED, verdict)
    }

    /** 95 放弃之后还能重新开始：抖一下不算，接着真摇仍要能录 */
    @Test
    fun `95 放弃后可重来`() {
        val arm = ShakeArm()
        repeat(8) { i -> arm.onSample(i * 2_500, 2.5f, 0f) }
        assertEquals(ShakeArm.Verdict.ABANDONED, arm.onSample(400_000, 0f, 0f))

        var verdict = ShakeArm.Verdict.CONTINUE
        for (i in 0..200) {
            verdict = arm.onSample(500_000 + i * 2_500, 2.5f, 6f)
        }
        assertEquals(ShakeArm.Verdict.ARMED, verdict)
        assertFalse(arm.motionSamples == 0)
    }
}
