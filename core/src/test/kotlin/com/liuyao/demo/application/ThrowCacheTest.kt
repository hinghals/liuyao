package com.liuyao.demo.application

import com.liuyao.demo.physics.Params
import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceFlags
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 判停与正式投掷复用同一次物理结果（避免算两遍）。
 */
class ThrowCacheTest {

    private val params = Params()
    private val trace = Trace(0L, 0, 0, SensorStream.EMPTY, SensorStream.EMPTY)

    /** 60 同轨迹同序号命中，不同序号不命中 */
    @Test
    fun `60 同轨迹同序号命中缓存`() {
        val cache = ThrowCache()
        assertNull(cache.get(trace, 0))

        val result = PhysicsApi.evaluateThrow(trace, params, 0)
        cache.put(trace, 0, result)

        assertNotNull(cache.get(trace, 0), "同一段轨迹同一序号应命中")
        assertEquals(result, cache.get(trace, 0))
        assertNull(cache.get(trace, 1), "换了投掷序号就不能命中——种子不同，结果不同")
    }

    /** 61 旗标参与键：加了 SATURATED 就是另一条轨迹 */
    @Test
    fun `61 旗标不同不命中`() {
        val cache = ThrowCache()
        cache.put(trace, 0, PhysicsApi.evaluateThrow(trace, params, 0))

        val flagged = trace.withFlags(TraceFlags.SATURATED)
        assertNull(cache.get(flagged, 0), "旗标变了就不再是同一条轨迹")
    }

    /** 62 clear 之后不命中 */
    @Test
    fun `62 clear 后失效`() {
        val cache = ThrowCache()
        cache.put(trace, 0, PhysicsApi.evaluateThrow(trace, params, 0))
        cache.clear()
        assertNull(cache.get(trace, 0))
    }

    /** 63 指纹稳定且随内容变化 */
    @Test
    fun `63 轨迹指纹稳定`() {
        val a = PhysicsApi.fingerprint(trace)
        val b = PhysicsApi.fingerprint(trace)
        assertEquals(a, b)

        val other = Trace(1L, 0, 0, SensorStream.EMPTY, SensorStream.EMPTY)
        assertTrue(a != PhysicsApi.fingerprint(other), "内容不同指纹必须不同")
    }
}
