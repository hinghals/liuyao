package com.liuyao.demo.physics

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 自旋摩擦（Θ 新增）：躺着原地打转的铜钱必须被接触面力矩停住。
 *
 * 没有这一项时，真机上新几何（88³）出现过一枚币以 ω≈0.49 rad/s 永远打转，
 * 判停永不成立、收尾跑了几十万步——这条测试就是那个 bug 的看门人。
 */
class SpinFrictionTest {

    /** 85 纯自转的铜钱最终会停 */
    @Test
    fun `85 原地打转的铜钱会停住`() {
        val p = Params()
        val state = SessionState.singleCoinAt(p.geometry.h / 2f, p)
        state.coins[0].wz = 20f

        val stepper = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), state)
        var settledAt = -1
        var hold = 0
        for (n in 0 until 200_000) {
            if (Faces.allSettled(state, p)) {
                if (++hold >= p.settle.settleSteps) {
                    settledAt = n
                    break
                }
            } else {
                hold = 0
            }
            stepper.step()
        }

        assertTrue(settledAt in 0 until 200_000, "自转没有停下来（settledAt=$settledAt）")
    }
}
