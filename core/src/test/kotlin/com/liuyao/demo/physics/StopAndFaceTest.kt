package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 第 6 步：停时（T-STOP）与读面（T-FACE）。
 */
class StopAndFaceTest {

    private val p = Params()

    /** 36 停时不能退化：初态就静止，但必须等过 shakeEndIndex 才允许收停 */
    @Test
    fun `36 初态就静止时 tau 仍要等过 shakeEndIndex`() {
        val big = p.copy(geometry = p.geometry.copy(lx = 0.30f, ly = 0.30f, lz = 0.10f, container = ContainerShape.BOX))
        val resting = SessionState(
            listOf(
                Coin(p = Vec3(0.10f, 0.10f, big.geometry.h / 2f)),
                Coin(p = Vec3(0.15f, 0.15f, big.geometry.h / 2f)),
                Coin(p = Vec3(0.20f, 0.20f, big.geometry.h / 2f)),
            ),
        )
        // 0.5 s 松手 → shakeEndIndex = 1024
        val trace = Fixtures.flatTrace(n = 4096, g = Engine.GRAVITY, shakeEndUs = 500_000)

        val r = Engine.simulate(trace, resting, big)

        val shakeEndIndex = (500_000 / 1e6f / big.solver.dt).toInt()
        assertTrue(r.tauSteps > shakeEndIndex, "tau=${r.tauSteps} 不该退化到 shakeEndIndex 之前")
        assertTrue(
            r.tauSteps >= shakeEndIndex + big.settle.settleSteps - 1,
            "tau=${r.tauSteps} 应至少跑满 settleSteps 才收停",
        )
        assertTrue(r.branches and Branch.TIMEOUT == 0, "静置场景不该超时")
    }

    /** 36b 读面：朝向决定 ±1，simpleSideSign 翻转全部结果 */
    @Test
    fun `36b 读面符号与 simpleSideSign 一致`() {
        val up = Vec3(0f, 0f, 1f)
        val flat = Coin(q = Quat.IDENTITY)
        val flipped = Coin(q = quatAxisAngle(Vec3(1f, 0f, 0f), kotlin.math.PI.toFloat()))

        assertEquals(1, Faces.readFace(flat, up, +1), "体 +z 朝上应读 +1")
        assertEquals(-1, Faces.readFace(flipped, up, +1), "翻过来应读 -1")
        assertEquals(-1, Faces.readFace(flat, up, -1), "simpleSideSign=-1 必须整体翻转")
        assertEquals(1, Faces.readFace(flipped, up, -1))
    }

    /** 36c 映射到爻 */
    @Test
    fun `36c 三枚面数映射到 6 7 8 9`() {
        assertEquals(9, Faces.outcomeOf(listOf(1, 1, 1)), "3 阳 = 老阳 9")
        assertEquals(8, Faces.outcomeOf(listOf(1, 1, -1)), "2 阳 1 阴 = 少阴 8")
        assertEquals(7, Faces.outcomeOf(listOf(1, -1, -1)), "1 阳 2 阴 = 少阳 7")
        assertEquals(6, Faces.outcomeOf(listOf(-1, -1, -1)), "0 阳 = 老阴 6")
    }

    /** 36d 停不下来就超时，但结果仍然有定义 */
    @Test
    fun `36d 一直不停就置 TIMEOUT，且照读当前姿态`() {
        // 三点流形让铜钱停得快，这里把停稳阈值压到几乎不可能达到，专门逼出超时分支
        val short = p.copy(limits = p.limits.copy(maxSteps = 200), settle = p.settle.copy(epsV = 1e-9f, epsW = 1e-9f))
        val state = SessionState(
            listOf(
                Coin(p = Vec3(0.025f, 0.025f, short.geometry.h / 2f), v = Vec3(2f, 0f, 0f)),
                Coin(p = Vec3(0.025f, 0.030f, short.geometry.h / 2f), v = Vec3(0f, 2f, 0f)),
                Coin(p = Vec3(0.025f, 0.020f, short.geometry.h / 2f), v = Vec3(-2f, 0f, 0f)),
            ),
        )
        val trace = Fixtures.flatTrace(n = 512, g = Engine.GRAVITY, shakeEndUs = 0)

        val r = Engine.simulate(trace, state, short)

        assertEquals(short.limits.maxSteps, r.tauSteps)
        assertNotEquals(0, r.branches and Branch.TIMEOUT, "应标记超时")
        assertTrue(r.outcome in 6..9, "超时也必须给出定义好的爻：${r.outcome}")
        assertEquals(3, r.faces.size)
    }

    // ---------------------------------------------------------------- 夹具

}
