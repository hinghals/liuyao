package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 撞击触感的信号源：撞墙的冲量要能折算成"速度变化"，并且可以被取走。
 */
class ImpactSignalTest {

    /** 86 铜钱砸到盒底时，撞击强度大于 0，且取走后清零 */
    @Test
    fun `86 撞墙会产出撞击强度`() {
        val p = Params()
        // 从盒底上方 20mm 落下
        val state = SessionState(listOf(Coin(p = Vec3(p.geometry.lx / 2f, p.geometry.ly / 2f, 0.022f))))
        val stepper = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), state)

        var peak = 0f
        repeat(4_000) {
            stepper.step()
            peak = maxOf(peak, stepper.lastImpactSpeed)
        }

        assertTrue(peak > 0.05f, "落地应当产生撞击强度（实际 $peak m/s）")

        val runner = ThrowRunner(p, StillMotion(Vec3(0f, 0f, Engine.GRAVITY)), state, 0, 100)
        runner.step()
        runner.run()
        val drained = runner.drainImpact()
        assertTrue(drained >= 0f)
        assertEquals(0f, runner.drainImpact(), 1e-6f, "取走后应当清零")
    }
}
