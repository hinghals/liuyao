package com.liuyao.demo.application

import com.liuyao.demo.physics.ThrowResult
import com.liuyao.demo.trace.Trace

/**
 * 一次投掷的物理结果缓存，键 = 轨迹指纹 + 投掷序号 + 旗标。
 *
 * 为什么需要：判停和正式投掷用同一份轨迹、同一个序号、同一个种子，
 * 算两遍纯属浪费——手机上每次 0.1–1 s，用户感受得到。
 */
class ThrowCache {

    private var key: String? = null
    private var value: ThrowResult? = null

    @Synchronized
    fun get(trace: Trace, throwIndex: Int): ThrowResult? =
        if (keyOf(trace, throwIndex) == key) value else null

    @Synchronized
    fun put(trace: Trace, throwIndex: Int, result: ThrowResult) {
        key = keyOf(trace, throwIndex)
        value = result
    }

    @Synchronized
    fun clear() {
        key = null
        value = null
    }

    private fun keyOf(trace: Trace, throwIndex: Int): String =
        PhysicsApi.fingerprint(trace) + "#" + throwIndex + "#" + trace.flags
}
