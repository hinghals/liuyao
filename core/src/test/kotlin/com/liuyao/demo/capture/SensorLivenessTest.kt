package com.liuyao.demo.capture

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 传感器存活探测：Android 没有「被注销」回调，只能看样本是否还在流。
 */
class SensorLivenessTest {

    /** 96 没收到过样本 = 不活；收到即活；reset 后回到不活 */
    @Test
    fun `96 样本流决定存活`() {
        val l = SensorLiveness()
        assertFalse(l.alive, "一条样本都没有，不能算活着")
        l.onSample()
        assertTrue(l.alive)
        l.reset()
        assertFalse(l.alive, "重新注册前应当回到不活")
    }

    /** 97 断流超过阈值就判定失效 */
    @Test
    fun `97 超时判定失效`() {
        val l = SensorLiveness(staleNs = 50_000_000L) // 50 ms
        l.onSample()
        assertTrue(l.alive)
        Thread.sleep(90)
        assertFalse(l.alive, "断流超时后必须判定失效（否则回前台不会重新注册）")
    }
}
