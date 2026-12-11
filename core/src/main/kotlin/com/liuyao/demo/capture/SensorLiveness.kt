package com.liuyao.demo.capture

/**
 * 传感器存活探测。
 *
 * 为什么需要：Android **没有**「监听器被注销」的回调。`registerListener` 只返回
 * 注册是否成功；系统在后台回收监听器、或 HAL 掉线时不会通知应用。所以「还活着吗」
 * 只能靠**样本是否还在流**来判断：超过 [staleNs] 没有新样本，就当它已经停了。
 *
 * 回到前台时用它判断要不要重新注册（重新注册要等 hub 唤醒，能省则省）。
 */
class SensorLiveness(private val staleNs: Long = DEFAULT_STALE_NS) {

    @Volatile
    private var lastNs: Long = 0L

    /** 收到一条样本。 */
    fun onSample() {
        lastNs = System.nanoTime()
    }

    /** 此刻是否还在供数（从没收到过样本也算「不活」）。 */
    val alive: Boolean
        get() = lastNs != 0L && System.nanoTime() - lastNs < staleNs

    /** 重新注册之前调用：回到「还没供数」。 */
    fun reset() {
        lastNs = 0L
    }

    companion object {
        /**
         * 多久没有新样本就认定停了（纳秒）。
         *
         * 1.5 秒：正常 400Hz 下样本间隔 2.5ms，是 600 倍余量，不会误判；
         * 又足够快，用户从后台回来能立刻发现。
         */
        const val DEFAULT_STALE_NS = 1_500_000_000L
    }
}
