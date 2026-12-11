package com.liuyao.demo.util

/** 固定时钟：让 `t0Ns` 可预测，测试不依赖真实时间。 */
class FixedTimeSource(private val nowNs: Long) : TimeSource {
    override fun nowNs(): Long = nowNs
}
