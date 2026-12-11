package com.liuyao.demo.capture

/** 两条独立流，采样率、相位都不同，不强行配对（开发计划 §7）。 */
enum class StreamKind { ACCEL, GYRO }

/**
 * 一条原始传感器样本。
 *
 * [timestampNs] 只来自 `event.timestamp`（设备单调时钟，纳秒），
 * 不用墙钟：墙钟会被 NTP 跳变，单调时钟不会。
 */
data class Sample(
    val kind: StreamKind,
    val timestampNs: Long,
    val x: Float,
    val y: Float,
    val z: Float,
)
