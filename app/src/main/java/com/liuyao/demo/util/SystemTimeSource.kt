package com.liuyao.demo.util

/** 生产时钟：墙钟纳秒，只用于 `t0_ns`（显示用）。 */
class SystemTimeSource : TimeSource {
    override fun nowNs(): Long = System.currentTimeMillis() * 1_000_000L
}
