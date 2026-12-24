package com.liuyao.demo.capture

import com.liuyao.demo.trace.SensorStream
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.trace.TraceFlags

/** 采集状态机：IDLE → RECORDING → TAIL → DONE（开发计划 §9）。 */
enum class RecorderState { IDLE, RECORDING, TAIL, DONE }

/**
 * 纯逻辑采集器：缓冲、丢回退、截断、松手后 2 s 尾巴。
 * 不依赖 Android，也不读时钟——时间全部来自样本自己的 [Sample.timestampNs]，
 * 所以能在 JVM 上零等待地测。
 *
 * 状态机只允许这几条边，其余调用一律忽略（幂等，测试 #23）：
 * ```
 * IDLE      --start()--------------> RECORDING
 * RECORDING --stop()---------------> TAIL
 * TAIL      --样本越过 shakeEnd+2s-> DONE
 * TAIL      --forceFinish() 到点---> DONE   （断流兜底，#24c）
 * DONE      --start()--------------> RECORDING（下一次摇动）
 * ```
 *
 * 三条取舍，都是 v0.1 有意为之：
 * 1. [shakeEndUs] 取"松手前最后一条已接受样本"，不是 `stop()` 那一刻的时钟。
 *    松手时仍在事件队列里的样本时间戳不晚于它，会被计入 [droppedLate] 丢掉。
 * 2. 尾部结束由样本推动；传感器断流时靠 [forceFinish] 兜底，不靠内部定时器。
 * 3. 两流不配对、不重采样：各自保留自己的时间戳（开发计划 §7）。
 */
class SensorRecorder(
    private val capacity: Int = DEFAULT_CAPACITY,
    /** 尾巴最长时长；[Int.MAX_VALUE] 表示无界——由调用方（物理停稳判定）决定何时收尾。 */
    private val tailUs: Int = TAIL_US,
) {

    var state: RecorderState = RecorderState.IDLE
        private set

    /** 松手时刻（相对首样本的微秒）：松手前最后一条已接受样本的时间。 */
    var shakeEndUs: Int = 0
        private set

    /** 单流内时间戳非递增而被丢弃的条数。 */
    var droppedBackward: Int = 0
        private set

    /** `TAIL` 里到达、但时间戳不晚于松手时刻的在途样本，被丢弃的条数。 */
    var droppedLate: Int = 0
        private set

    /** 缓冲已满后到达的条数。不覆盖旧数据。 */
    var droppedByCapacity: Int = 0
        private set

    // 时基：t0Ns 是墙钟（只用于显示），firstTsNs 是首样本的设备单调时钟。
    private var t0Ns: Long = 0
    private var firstTsNs: Long = 0
    private var hasOrigin: Boolean = false

    // 预分配，不扩容：中途扩容会复制大数组，采集线程上不能干这个
    private val accelT = IntArray(capacity)
    private val accelXyz = FloatArray(capacity * 3)
    private val gyroT = IntArray(capacity)
    private val gyroXyz = FloatArray(capacity * 3)

    private var accelN = 0
    private var gyroN = 0
    private var lastAccelUs = 0
    private var lastGyroUs = 0
    private var truncated = false

    fun start(t0Ns: Long) {
        if (state == RecorderState.RECORDING || state == RecorderState.TAIL) return
        this.t0Ns = t0Ns
        hasOrigin = false
        accelN = 0
        gyroN = 0
        lastAccelUs = 0
        lastGyroUs = 0
        truncated = false
        shakeEndUs = 0
        droppedBackward = 0
        droppedLate = 0
        droppedByCapacity = 0
        state = RecorderState.RECORDING
    }

    fun stop() {
        if (state != RecorderState.RECORDING) return
        state = RecorderState.TAIL
    }

    /**
     * 丢弃这一次试录：防抖判定失败（只是碰了一下）时用。
     *
     * 回到 IDLE 并清空缓冲，下一次运动重新 [start]。**不落盘、不留残样**。
     */
    fun abandon() {
        if (state != RecorderState.RECORDING) return
        accelN = 0
        gyroN = 0
        lastAccelUs = 0
        lastGyroUs = 0
        hasOrigin = false
        truncated = false
        shakeEndUs = 0
        state = RecorderState.IDLE
    }

    /** @return 样本是否真的进入了轨迹缓冲；在线物理只能使用被接受的样本。 */
    fun onSample(sample: Sample): Boolean = when (state) {
        RecorderState.IDLE, RecorderState.DONE -> false
        RecorderState.RECORDING -> onShakeSample(sample)
        RecorderState.TAIL -> onTailSample(sample)
    }

    /**
     * 断流兜底：传感器不再来样本时，到点强行收尾（息屏断流，A8）。
     *
     * 只对 [RecorderState.TAIL] 有效，且必须真的到点——调用方通常是一个
     * `postDelayed(2.2 s)` 的定时器，这里再挡一次"提前收"。
     *
     * @param nowNs 单调时钟的"现在"（与样本时间戳同源）
     * @return 是否真的转到了 [RecorderState.DONE]
     */
    fun forceFinish(nowNs: Long): Boolean {
        if (state != RecorderState.TAIL) return false
        // 一条样本都没来（传感器没注册 / 首事件始终没到）：没什么可等，直接收尾。
        // 以前这里要求 hasOrigin，结果 TAIL 成了死状态——界面永远停在"静置中"。
        if (!hasOrigin) {
            state = RecorderState.DONE
            return true
        }
        val elapsedUs = (nowNs - firstTsNs) / 1_000L
        if (elapsedUs < shakeEndUs.toLong() + TAIL_US) return false
        state = RecorderState.DONE
        return true
    }

    /** 收到过多少条样本（0 表示空轨迹，收尾时应丢弃而不是落盘）。 */
    val sampleCount: Int get() = accelN + gyroN

    /**
     * 到目前为止的轨迹快照。允许在 [RecorderState.TAIL] 调用——
     * 新交互里"摇卦是否结束"由物理停稳判定，需要边录边看。
     */
    fun snapshot(): Trace = build()

    /** 由调用方判定结束后收尾（不必再等样本）。 */
    fun finish(): Boolean {
        if (state != RecorderState.TAIL) return false
        state = RecorderState.DONE
        return true
    }

    /** 只允许在 [RecorderState.DONE] 后取；否则抛 [IllegalStateException]。 */
    fun trace(): Trace {
        check(state == RecorderState.DONE) { "轨迹还没结束，当前状态：$state" }
        return build()
    }

    private fun build(): Trace {
        return Trace(
            t0Ns = t0Ns,
            shakeEndUs = shakeEndUs,
            flags = if (truncated) TraceFlags.TRUNCATED else 0,
            accel = SensorStream(accelT.copyOf(accelN), accelXyz.copyOf(accelN * 3)),
            gyro = SensorStream(gyroT.copyOf(gyroN), gyroXyz.copyOf(gyroN * 3)),
        )
    }

    // ---------------------------------------------------------------- 内部

    private fun onShakeSample(sample: Sample): Boolean {
        val us = relativeUs(sample.timestampNs)
        val stored = store(sample, us)
        if (stored && us > shakeEndUs) shakeEndUs = us
        return stored
    }

    private fun onTailSample(sample: Sample): Boolean {
        val us = relativeUs(sample.timestampNs)
        // 边界检查在容量检查之前：缓冲满了也必须能收尾，否则卡死在 TAIL
        if (us.toLong() > shakeEndUs.toLong() + tailUs.toLong()) {
            state = RecorderState.DONE
            return false
        }
        if (us <= shakeEndUs) {
            droppedLate++
            return false
        }
        return store(sample, us)
    }

    private fun relativeUs(timestampNs: Long): Int {
        if (!hasOrigin) {
            firstTsNs = timestampNs
            hasOrigin = true
        }
        return ((timestampNs - firstTsNs) / 1_000L).toInt()
    }

    /** 写一条样本；返回 true 表示真的进了缓冲。 */
    private fun store(sample: Sample, us: Int): Boolean {
        val isAccel = sample.kind == StreamKind.ACCEL
        val n = if (isAccel) accelN else gyroN
        val lastUs = if (isAccel) lastAccelUs else lastGyroUs

        if (n > 0 && us <= lastUs) {
            droppedBackward++
            return false
        }
        if (n >= capacity) {
            droppedByCapacity++
            truncated = true
            return false
        }

        if (isAccel) {
            accelT[n] = us
            accelXyz[n * 3] = sample.x
            accelXyz[n * 3 + 1] = sample.y
            accelXyz[n * 3 + 2] = sample.z
            accelN = n + 1
            lastAccelUs = us
        } else {
            gyroT[n] = us
            gyroXyz[n * 3] = sample.x
            gyroXyz[n * 3 + 1] = sample.y
            gyroXyz[n * 3 + 2] = sample.z
            gyroN = n + 1
            lastGyroUs = us
        }
        return true
    }

    companion object {
        /** 预分配 60 s × 400 Hz，每流。 */
        const val DEFAULT_CAPACITY = 60 * 400

        /** 松手后静置尾巴：2 s。 */
        const val TAIL_US = 2_000_000
    }
}
