package com.liuyao.demo.capture

/**
 * `SensorSource` 的测试替身：把一份脚本化的样本序列按原顺序重放。
 *
 * v0.1 用它驱动 `SensorRecorder`；接真机之后，脚本内容换成真机录的轨迹，
 * 就成了"假传感器与真机不符"这条风险的长期回归闸门（开发计划 §11）。
 */
class ScriptedSensorSource(
    private val script: List<Sample>,
    override val accelRange: Float = 39.2f,
    override val gyroRange: Float = 17.4f,
    override val requestedPeriodUs: Long = 2_500,
) : SensorSource {

    var isStarted: Boolean = false
        private set

    private var callback: ((Sample) -> Unit)? = null

    override fun start(onSample: (Sample) -> Unit) {
        isStarted = true
        callback = onSample
        script.forEach(onSample)
    }

    override fun stop() {
        isStarted = false
        callback = null
    }

    /**
     * 手动投递一条样本，模拟"松手后仍在排队的事件"。
     * 控制器测试用它逐条喂，而不是靠 [start] 一次性重放。
     */
    fun push(sample: Sample) {
        callback?.invoke(sample)
    }
}
