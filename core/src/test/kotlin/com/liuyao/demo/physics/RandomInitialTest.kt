package com.liuyao.demo.physics

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 已知差异 9：初态每投掷重置且随机，但必须可回放。
 */
class RandomInitialTest {

    /** 37 同轨迹同序号可复现，不同序号结果不同 */
    @Test
    fun `37 同轨迹同序号可复现，不同序号不同种子`() {
        val trace = Fixtures.flatTrace(n = 512, shakeEndUs = 250_000)
        val p = Params()

        val a = Engine.simulateThrow(trace, p, throwIndex = 0)
        val b = Engine.simulateThrow(trace, p, throwIndex = 0)
        val c = Engine.simulateThrow(trace, p, throwIndex = 1)

        assertEquals(a.seed, b.seed, "同轨迹同序号必须同种子")
        assertEquals(a.traceDigest, b.traceDigest, "回放必须逐位一致")
        assertEquals(a.outcome, b.outcome)

        assertNotEquals(a.seed, c.seed, "序号参与哈希，种子必须变")
        assertEquals(Engine.seedOf(trace.t0Ns, 0), a.seed, "种子应可由 t0 + 序号重算")
    }

    /** 37b 初态在盒内、朝向随机、彼此不同 */
    @Test
    fun `37b 随机初态在盒内且朝向随机`() {
        val p = Params()
        val states = (0 until 20).map { RandomInitial.sample(it.toLong(), p) }

        states.forEach { s ->
            assertEquals(3, s.coins.size)
            s.coins.forEach { c ->
                assertTrue(c.p.x in p.geometry.r..(p.geometry.lx - p.geometry.r), "x 出界：${c.p.x}")
                assertTrue(c.p.y in p.geometry.r..(p.geometry.ly - p.geometry.r), "y 出界：${c.p.y}")
                assertTrue(c.p.z in (0.5f * p.geometry.h)..(p.geometry.lz - 0.5f * p.geometry.h), "z 出界：${c.p.z}")
                assertEquals(1f, Inertia.norm(c.q), 1e-6f, "|q| 必须是 1")
            }
        }

        // 朝向必须真的随机：至少有一枚明显偏离"体 +z 朝上"
        val tilted = states.any { s -> s.coins.any { kotlin.math.abs(rotate(it.q, Vec3.UNIT_Z).z) < 0.9f } }
        assertTrue(tilted, "20 个初态里没有一枚是歪的，朝向没随机")
    }

    /** 37c 随机初态允许重叠，但求解器不能炸出 NaN */
    @Test
    fun `37c 随机初态（允许重叠）不产生 NaN`() {
        val trace = Fixtures.flatTrace(n = 512, shakeEndUs = 0)
        val results = (0 until 5).map { Engine.simulateThrow(trace, Params(), it) }

        results.forEach { r ->
            r.finalState.coins.forEach { c ->
                assertTrue(!c.p.x.isNaN() && !c.p.y.isNaN() && !c.p.z.isNaN(), "位置 NaN")
                assertTrue(!c.v.x.isNaN() && !c.v.z.isNaN(), "速度 NaN")
                assertTrue(c.p.z > -0.01f && c.p.z < 0.06f, "z 飞了：${c.p.z}")  // 盒高 66 mm，旧上限 0.03 是 18 mm 时代的
            }
            assertTrue(r.outcome in 6..9)
        }
    }


    /**
     * 37d 整枚币必须在盒内（竖直方向最容易出错：盒高 18 mm，币径 25 mm，
     * 随机朝向的币竖直半高最多到 r=12.5 mm，而正交采样只留 h/2 的边距就会穿地）。
     */
    @Test
    fun `37d 整枚币都在盒内`() {
        val p = Params()
        repeat(50) { seed ->
            RandomInitial.sample(seed.toLong(), p).coins.forEach { c ->
                val u = rotate(c.q, Vec3(0f, 0f, 1f))
                val halfZ = 0.5f * p.geometry.h * kotlin.math.abs(u.z) +
                    p.geometry.r * kotlin.math.sqrt(1f - u.z * u.z)
                assertTrue(c.p.z - halfZ >= -1e-6f, "seed=$seed 穿地：z=${c.p.z}, 半高=$halfZ")
                assertTrue(c.p.z + halfZ <= p.geometry.lz + 1e-6f, "seed=$seed 穿盖")
            }
        }
    }
}