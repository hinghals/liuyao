package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * Θ 第 13 条补的两个力：静/动摩擦、推出限速。
 */
class FrictionThresholdTest {

    private val p = Params()

    /** 39 推不动的门限：小于 μs·g 的侧向加速度不能把铜钱推动 */
    @Test
    fun `39 侧向加速度小于静摩擦门限时铜钱不动`() {
        val muS = p.material.muCW * p.settle.staticFrictionRatio
        val below = 0.9f * muS * Engine.GRAVITY
        val above = 1.5f * muS * Engine.GRAVITY

        val still = singleCoin()
        val moved = singleCoin()

        // 比力带上侧向分量：等效重力反向，等于给币一个水平推力 m·a
        run(still, Vec3(below, 0f, Engine.GRAVITY), steps = 400)
        run(moved, Vec3(above, 0f, Engine.GRAVITY), steps = 400)

        val dxStill = abs(still.coins[0].p.x - p.geometry.lx / 2f)
        val dxMoved = abs(moved.coins[0].p.x - p.geometry.lx / 2f)

        assertTrue(dxStill < 1e-4f, "0.9×门限不该推动：位移 $dxStill m")
        assertTrue(dxMoved > 1e-3f, "1.5×门限应该推动：位移 $dxMoved m")
    }

    /** 39b 深穿透时推出的速度要封顶，不能凭空给大力 */
    @Test
    fun `39b 深穿透时推出速度不超过 maxPushSpeed`() {
        // 直接把铜钱按进盒底 2 mm
        val state = SessionState.singleCoinAt(p.geometry.h / 2f - 0.002f, p)
        val stepper = Stepper(p, Vec3(0f, 0f, Engine.GRAVITY), state)
        stepper.step()

        val vz = state.coins[0].v.z
        val cap = p.settle.maxPushSpeed + Engine.GRAVITY * p.solver.dt + 1e-4f
        assertTrue(abs(vz) <= cap, "推出速度 ${vz} 超过上限 ${p.settle.maxPushSpeed}")
    }

    /** 39c 静摩擦比动摩擦大：推起来之后再测，阻力用 μk */
    @Test
    fun `39c 静摩擦系数大于动摩擦`() {
        assertTrue(p.settle.staticFrictionRatio > 1f, "μs 必须大于 μk，否则这条模型没意义")
        assertEquals(p.material.muCW * p.settle.staticFrictionRatio, 0.4375f, 1e-3f)
    }

    /** 39d 倾斜 20° 的币刚好贴地时，必须至少产生一个接触（否则会陷进地板） */
    @Test
    fun `39d 倾斜币落地当步就有接触`() {
        val tilt = Math.toRadians(20.0).toFloat()
        val q = quatAxisAngle(Vec3(1f, 0f, 0f), tilt)
        // 让币缘支撑点正好落在 z=0
        val zc = p.geometry.r * kotlin.math.sin(tilt) + 0.5f * p.geometry.h * kotlin.math.cos(tilt)
        val coin = Coin(p = Vec3(p.geometry.lx / 2f, p.geometry.ly / 2f, zc), q = q)

        val pool = ContactPool()
        ContactGenerator(p).generate(SessionState(listOf(coin)), pool)

        assertTrue(pool.size > 0, "倾斜 20° 的币贴地却没有任何接触")
    }
    /** 39e 平放叠放的两枚币：间隙应接近 0，而不是胶囊模型算出的 −2r */
    @Test
    fun `39e 叠放的两枚币不报假穿透`() {
        val lower = Coin(p = Vec3(p.geometry.lx / 2f, p.geometry.ly / 2f, 0.5f * p.geometry.h))
        val upper = Coin(p = lower.p + Vec3(0f, 0f, p.geometry.h))

        val pool = ContactPool()
        ContactGenerator(p).generate(SessionState(listOf(lower, upper)), pool)

        val cc = (0 until pool.size).map { pool[it] }.firstOrNull { it.b != null }
        assertTrue(cc != null, "叠放的两枚币应当有币币接触")
        assertTrue(
            cc!!.gap >= -p.solver.slop,
            "gap=${cc.gap} m 是胶囊模型的假穿透（真实约 0）",
        )
    }

    /** 39f 平币贴侧墙是线接触：支撑点要落在轴线中点，不能带 h/2 力臂 */
    @Test
    fun `39f 侧墙线接触的支撑点在轴线中点`() {
        val coin = Coin(p = Vec3(p.geometry.lx - p.geometry.r + 5e-4f, 0.5f * p.geometry.ly, 0.5f * p.geometry.h))
        // 这条测的是**长方体的侧墙**（龟壳没有侧墙），所以显式用盒子。
        val box = p.copy(geometry = p.geometry.copy(container = ContainerShape.BOX))
        val pool = ContactPool()
        ContactGenerator(box).generate(SessionState(listOf(coin)), pool)

        val wall = (0 until pool.size).map { pool[it] }.firstOrNull { it.b == null && it.n.x < -0.5f }
        assertTrue(wall != null, "贴侧墙却没有墙接触")
        assertEquals(0f, wall!!.rA.z, 1e-6f, "接触点 rA=${wall.rA}，力臂 ${wall.rA.z}")
    }

    /** 39g 三枚初始币互不重叠 */
    @Test
    fun `39g threeCoinsAtRest 三枚互不重叠`() {
        val cs = SessionState.threeCoinsAtRest(p).coins
        for (i in cs.indices) for (j in i + 1 until cs.size) {
            val d = (cs[i].p - cs[j].p).length()
            assertTrue(d >= 2f * p.geometry.r - p.solver.slop, "币 $i/$j 质心距 $d m")
        }
    }
    /** 39h 角速度超过 omegaMax 要截断并置饱和（以前这个参数只进哈希、从未生效） */
    @Test
    fun `39h 角速度超限会被截断并置饱和`() {
        val trace = Trace(
            t0Ns = 0L,
            shakeEndUs = 0,
            flags = 0,
            accel = SensorStream(intArrayOf(0), floatArrayOf(0f, 0f, Engine.GRAVITY)),
            gyro = SensorStream(intArrayOf(0), floatArrayOf(100f, 0f, 0f)),
        )
        val motion = CapturedMotion(trace, p)
        val m = motion.at(0)

        assertTrue(m.omega.length() <= p.limits.omegaMax + 1e-3f, "Ω=${m.omega.length()} 未被截断")
        assertTrue(motion.saturated, "截断要置饱和标记")
    }
    /** 47 冲量响应矩阵必须与四元数路径等价（重排，不是改模型） */
    @Test
    fun `47 矩阵响应与四元数路径等价`() {
        val inertia = Inertia(p)
        val coin = Coin(
            p = Vec3(0.02f, 0.03f, 0.01f),
            q = quatAxisAngle(Vec3(0.3f, 1f, 0.2f).let { it * (1f / it.length()) }, 0.7f),
        )
        val r = Vec3(0.004f, -0.003f, 0.0007f)

        val matrix = inertia.responseMatrix(coin, r)
        val cases = listOf(
            Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f),
            Vec3(0.001f, -0.002f, 0.003f), Vec3(-0.02f, 0.01f, 0.004f),
        )
        for (j in cases) {
            val viaQuat = inertia.deltaOmegaBody(rotateInv(coin.q, r), rotateInv(coin.q, j))
            val viaMatrix = matrix * j
            val diff = (viaQuat - viaMatrix).length()
            val scale = maxOf(viaQuat.length(), 1e-9f)
            assertTrue(diff / scale < 1e-5f, "j=$j 相对误差 ${diff / scale}")
        }
    }
    // ---------------------------------------------------------------- 工具

    private fun singleCoin(): SessionState = SessionState.singleCoinAt(p.geometry.h / 2f, p)

    private fun run(state: SessionState, f: Vec3, steps: Int) {
        val stepper = Stepper(p, f, state)
        repeat(steps) { stepper.step() }
    }
}
