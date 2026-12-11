package com.liuyao.demo.trace

import com.liuyao.demo.capture.ShakeStats

/**
 * 求解器给出的结果。v0.1 只有桩，所以字段刻意保持自由：
 *
 * @param solver  求解器标识（如 `"stub-v1"`），接物理核后旧记录仍可区分来源
 * @param payload 求解器自己的结果文本；v0.1 是 JSON，但存储层不解析它
 */
data class Solution(
    val solver: String,
    val payload: String,
)

/**
 * 采集设备的量程。
 *
 * 饱和阈值是 `0.98 × 量程`，没有它就算不出 [ShakeStats.saturated]，
 * 所以量程属于"这条记录"本身，而不是"当时的设备状态"。v0.2 的物理核也要它。
 */
data class SensorRanges(
    /** 加速度量程，m/s²。 */
    val accel: Float,
    /** 角速度量程，rad/s。 */
    val gyro: Float,
)

/**
 * 清单条目：一条已落盘轨迹在 manifest 里的那一行。
 *
 * @param id       轨迹标识，同时是文件名前缀
 * @param file     轨迹文件名（相对 [TraceStore] 目录），v0.1 恒为 `"<id>.lytr"`
 * @param sha256   轨迹文件内容的 SHA-256（小写十六进制）；校验以它为准
 * @param t0Ns     首样本墙钟时间；[TraceStore.list] 按它降序排
 * @param stats    摘要；为 null 表示 manifest 曾损坏、摘要已无法重建
 * @param solution 求解结果；为 null 表示尚未求解
 * @param ranges   采集时的量程；为 null 表示是加量程之前录的旧记录
 */
data class StoredTrace(
    val id: String,
    val file: String,
    val sha256: String,
    val t0Ns: Long,
    val stats: ShakeStats?,
    val solution: Solution?,
    val ranges: SensorRanges? = null,
)
