package com.liuyao.demo.trace

/**
 * `Trace.flags` 的位定义。格式见开发计划 §7；v0.1 用到两位。
 *
 * bit0 = 有饱和（`ShakeStats.saturated`，由摘要阶段置位）
 * bit1 = 缓冲截断（`SensorRecorder` 满了之后置位，不是饱和）
 */
object TraceFlags {
    const val SATURATED = 1 shl 0
    const val TRUNCATED = 1 shl 1
}
