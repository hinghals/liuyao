package com.liuyao.demo.util

/**
 * 唯一的读时钟入口（开发计划 §4）。只用于"按下那一刻的墙钟"，写给 [com.liuyao.demo.trace.Trace.t0Ns]。
 *
 * 采集本身不看时钟：所有时间都来自样本自己的设备单调时间戳，
 * 这样 `SensorRecorder` 才能在 JVM 上零等待地测。
 */
fun interface TimeSource {
    fun nowNs(): Long
}
