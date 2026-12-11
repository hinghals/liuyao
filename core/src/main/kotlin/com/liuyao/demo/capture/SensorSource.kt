package com.liuyao.demo.capture

/**
 * 传感器适配器的唯一注入点（开发计划 §4）。
 *
 * 生产实现 `SensorManagerSource` 包 `SensorManager`；测试用
 * `ScriptedSensorSource` 重放脚本。`SensorRecorder` 只认这个接口，
 * 所以采集逻辑能在纯 JVM 上测。
 */
interface SensorSource {

    /** 开始投递样本。回调在传感器线程上发生，实现方不得阻塞。 */
    fun start(onSample: (Sample) -> Unit)

    fun stop()

    /** `maximumRange`，单位 m/s²。摘要判饱和要用。 */
    val accelRange: Float

    /** `maximumRange`，单位 rad/s。 */
    val gyroRange: Float

    /** 实际请求的采样周期（微秒），写进记录以便复盘。 */
    val requestedPeriodUs: Long
}
