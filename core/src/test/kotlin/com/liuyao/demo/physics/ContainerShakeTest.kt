package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * §15 第 5 步：容器摇晃。
 *
 * 规范给的最有效回归是：「四项全开时，静止场景（Ω=0, Ω̇=0, a=g）必须退化到纯重力」。
 * 这里就把它当主断言，另外逐项验证限幅、插值与离心项方向。
 */
class ContainerShakeTest {

    private val p = Params().let { it.copy(geometry = it.geometry.copy(container = ContainerShape.BOX)) } // 这些测的是**平面地板**上的物理，与容器形状无关，显式用盒子

    /** 35 静止场景必须退化成纯重力 */
    @Test
    fun `35 静止输入（Ω=0, a=g）与纯重力逐位一致`() {
        val trace = Fixtures.flatTrace(n = 2560, g = Engine.GRAVITY)
        val fromTrace = Engine.simulate(trace, SessionState.singleCoinAt(p.geometry.h / 2f + 0.01f, p), p)

        // 纯重力版：直接喂常数比力
        val state = SessionState.singleCoinAt(p.geometry.h / 2f + 0.01f, p)
        // 现在 simulate 会在停时处提前收停，所以纯重力对照也要只跑到 tau
        val stepper = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), state)
        repeat(fromTrace.tauSteps) { stepper.step() }

        val a = fromTrace.finalState.coins[0]
        val b = state.coins[0]
        assertEquals(b.p.x, a.p.x, 1e-6f, "x 不一致")
        assertEquals(b.p.y, a.p.y, 1e-6f, "y 不一致")
        assertEquals(b.p.z, a.p.z, 1e-6f, "z 不一致")
        assertEquals(b.v.z, a.v.z, 1e-5f, "vz 不一致")
        assertEquals(Branch.NONE, fromTrace.branches)
    }

    /** 35b 超过量程要限幅并记分支 */
    @Test
    fun `35b 比力超过 fMax 时限幅并置 SATURATION`() {
        val trace = Fixtures.flatTrace(n = 512, g = 300f)
        val motion = CapturedMotion(trace, p)
        val m0 = motion.at(0)

        assertEquals(p.limits.fMax, m0.f.length(), 1e-3f, "没有缩到量程")
        assertTrue(motion.saturated, "限幅应置 saturated")

        val result = Engine.simulate(trace, SessionState.singleCoinAt(p.geometry.h / 2f + 0.01f, p), p)
        assertTrue(result.branches and Branch.SATURATION != 0, "结果里应带 SATURATION 分支")
    }

    /** 35c 插值：落在两帧之间取线性插值，Ω̇ 取区间差分 */
    @Test
    fun `35c 比力线性插值、角速度差分`() {
        val accel = SensorStream(
            intArrayOf(0, 2_500),
            floatArrayOf(0f, 0f, 10f, 0f, 0f, 20f),
        )
        val gyro = SensorStream(
            intArrayOf(0, 2_500),
            floatArrayOf(0f, 0f, 1f, 0f, 0f, 3f),
        )
        val trace = Trace(0L, 0, 0, accel, gyro)
        val motion = CapturedMotion(trace, p)

        // dt=1/2048 → 一步 ≈ 488.28 μs；取第 1 步（≈488 μs）与中点
        val m = motion.at(1)
        val tUs = p.solver.dt * 1e6f
        val u = tUs / 2_500f
        assertEquals(10f + 10f * u, m.f.z, 1e-3f, "比力没插值")
        assertEquals(1f + 2f * u, m.omega.z, 1e-3f, "角速度没插值")
        assertEquals(2f / 2_500f * 1_000_000f, m.dOmega.z, 1f, "Ω̇ 差分不对")
    }

    /** 35d 离心项方向：转起来把铜钱甩向外侧 */
    @Test
    fun `35d 容器旋转产生离心项，把铜钱向壁面甩`() {
        val spin = object : MotionSource {
            val base = Motion(Vec3(0f, 0f, Engine.GRAVITY), Vec3(0f, 0f, 20f))
            override fun at(step: Int) = base
        }
        val resting = SessionState.singleCoinAt(p.geometry.h / 2f, p)
        val spun = SessionState.singleCoinAt(p.geometry.h / 2f, p)

        val a = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), resting)
        repeat(200) { a.step() }
        val b = Stepper(p, spin, spun)
        repeat(200) { b.step() }

        val still = resting.coins[0]
        val rotating = spun.coins[0]
        assertTrue(
            rotating.p.x > still.p.x + 1e-5f,
            "离心应把币往 +x 甩：静止 ${still.p.x}，旋转 ${rotating.p.x}",
        )
    }

    // ---------------------------------------------------------------- 夹具

}
