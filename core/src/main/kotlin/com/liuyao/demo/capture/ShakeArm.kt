package com.liuyao.demo.capture

import kotlin.math.max

/**
 * "真的开始摇了吗"的判定：**防抖**。
 *
 * 背景：点完"摇卦"后，拿起手机、放下手机、手轻轻一抖，都会产生"动"的样本。
 * 此前只要**一条**样本超过阈值就开始录，于是会出现"点完 0.4 秒就摇完了"的假卦。
 *
 * 实测数据（六条真机轨迹）给了很宽的判别带：
 * ```
 * 真摇：加速度峰值偏离 2.3–4.3g，陀螺峰值 8–10 rad/s
 * 误触：0.2g，陀螺 0.8 rad/s（一条超阈样本都没有）
 * ```
 *
 * 所以判据是**两件事同时成立**：
 * 1. **够久**：动过的时间跨度 ≥ [MIN_SPAN_US]（一次磕碰只有几十毫秒）；
 * 2. **够猛**：过程里出现过 ≥ [PEAK_DEV_G] 倍的比力偏离，或 ≥ [PEAK_GYRO] 的角速度
 *    （拿起手机不会有这个量级）。
 *
 * 只要中间安静超过 [GAP_US]，就判定"刚才那下不算"，回到等待。
 *
 * 纯逻辑、不依赖 Android、时间全部来自样本时间戳，可在 JVM 上零等待测试。
 */
class ShakeArm(
    /** 需要持续多久才算"真的在摇"（微秒）。 */
    private val minSpanUs: Int = MIN_SPAN_US,
    /** 中间断开多久就判"那下不算"（微秒）。 */
    private val gapUs: Int = GAP_US,
    /** 峰值比力偏离（以 g 为单位）。 */
    private val peakDevG: Float = PEAK_DEV_G,
    /** 峰值角速度（rad/s）。 */
    private val peakGyro: Float = PEAK_GYRO,
    /** 单条样本算"动"的门槛。 */
    private val motionDevG: Float = MOTION_DEV_G,
    private val motionGyro: Float = MOTION_GYRO,
) {

    enum class Verdict {
        /** 还没有结论：继续等，或继续观察。 */
        CONTINUE,

        /** 判定成立：真的开始摇了。 */
        ARMED,

        /** 判定失败：刚才那一下不算，回到等待。 */
        ABANDONED,
    }

    private var started = false
    private var armed = false
    private var firstMotionUs = 0
    private var lastMotionUs = 0
    private var peakDev = 0f
    private var peakGyroSeen = 0f

    /** 到目前为止的峰值比力偏离（诊断用）。 */
    val peekPeakDev: Float get() = peakDev

    /** 到目前为止的峰值角速度（诊断用）。 */
    val peekPeakGyro: Float get() = peakGyroSeen

    /** 已经观察到多少条"动"的样本（调试/测试用）。 */
    var motionSamples: Int = 0
        private set

    /** 从第一下运动到最近一下运动的跨度（微秒）。 */
    val spanUs: Int get() = if (started) lastMotionUs - firstMotionUs else 0

    fun reset() {
        started = false
        armed = false
        firstMotionUs = 0
        lastMotionUs = 0
        peakDev = 0f
        peakGyroSeen = 0f
        motionSamples = 0
    }

    /**
     * 喂一条样本。
     *
     * @param us 相对首样本的时间（微秒）
     * @param devG 该样本的 |‖a‖ − g| / g（陀螺样本传 0 或上次的加速度值都行）
     * @param gyroNorm 该样本的角速度模长（加速度样本传 0）
     */
    fun onSample(us: Int, devG: Float, gyroNorm: Float): Verdict {
        if (armed) return Verdict.ARMED

        val motion = devG >= motionDevG || gyroNorm >= motionGyro
        if (motion) {
            if (!started) {
                started = true
                firstMotionUs = us
            }
            lastMotionUs = us
            motionSamples++
            peakDev = max(peakDev, devG)
            peakGyroSeen = max(peakGyroSeen, gyroNorm)
        }

        if (!started) return Verdict.CONTINUE

        // 断开太久：刚才那一下是误触
        if (us - lastMotionUs > gapUs) {
            reset()
            return Verdict.ABANDONED
        }

        // 够猛 + 够久，才承认"开始摇了"
        if ((peakDev >= peakDevG || peakGyroSeen >= peakGyro) && lastMotionUs - firstMotionUs >= minSpanUs) {
            armed = true
            return Verdict.ARMED
        }

        return Verdict.CONTINUE
    }

    companion object {
        /** 最少持续 250 ms。 */
        const val MIN_SPAN_US = 250_000

        /** 超过 180 ms 没动静就算刚才那下是误触。 */
        const val GAP_US = 180_000

        /**
         * 峰值比力偏离 1.2g ≈ 11.8 m/s²。
         * 实测真摇 2.3–4.3g，拿起手机 ~0.2g，取中间偏下。
         */
        const val PEAK_DEV_G = 1.2f

        /** 峰值角速度 3.5 rad/s（实测真摇 8–10，误触 0.8）。 */
        const val PEAK_GYRO = 3.5f

        /** 单条样本算"动"：比力偏离 0.25g。 */
        const val MOTION_DEV_G = 0.25f

        /** 单条样本算"动"：角速度 1.0 rad/s。 */
        const val MOTION_GYRO = 1.0f
    }
}
