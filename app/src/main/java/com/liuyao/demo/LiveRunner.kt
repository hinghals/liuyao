package com.liuyao.demo

import com.liuyao.demo.application.PhysicsApi
import com.liuyao.demo.capture.Sample
import com.liuyao.demo.capture.StreamKind
import com.liuyao.demo.physics.LiveThrow
import com.liuyao.demo.physics.Params
import com.liuyao.demo.physics.ThrowResult
import com.liuyao.demo.trace.Trace
import com.liuyao.demo.application.CoinPose
import com.liuyao.demo.ui.SettleChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * "边摇边算"的装配层：样本进队列，后台线程喂给 [LiveThrow] 并推进。
 *
 * 线程模型：**一把锁**保护 `live` 与待处理样本；`LiveThrow` 自己也是线程安全的。
 * 之所以强调：真机上没锁的时候，推进线程和判停协程同时步进同一个物理核，
 * 把接触池踩坏直接 NPE 崩了。
 *
 * 松手后只跑收尾（最多 `maxSteps` 步），算完把结果给 [takeResult]，
 * 正式记录时直接用它，不再重跑物理。
 */
class LiveRunner(private val params: Params) {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    /**
     * 样本与“收尾”命令走同一个 FIFO，由唯一消费线程按到达顺序执行：
     * 收尾必须发生在它之前的所有样本都已喂完、而之后的尾巴样本尚未推进之间，
     * 否则在线结果会随调度少喂前缀/多推尾巴，和离线逐位不一致。
     */
    private sealed interface Command
    private data class SampleCommand(val sample: Sample, val generation: Int) : Command
    private data class SettleCommand(val trace: Trace, val generation: Int) : Command

    private val queue = LinkedBlockingQueue<Command>()
    private val pending = ArrayList<SampleCommand>()
    private val lock = Any()

    private var live: LiveThrow? = null
    private var firstTsNs = -1L
    @Volatile
    private var generation = 0

    @Volatile
    private var settled = false
    @Volatile
    private var settleRequested = false

    @Volatile
    private var result: ThrowResult? = null

    /** close 之后不再接样本；用一个哨兵把阻塞在 `queue.take()` 的消费者叫醒。 */
    private val closed = AtomicBoolean(false)

    /** 模型当前的三枚铜钱姿态（投影用）。后台线程写、UI 线程读。 */
    @Volatile
    var poses: List<CoinPose> = emptyList()
        private set

    init {
        scope.launch {
            try {
                while (true) {
                    val command = queue.take()
                    if (closed.get()) break
                    when (command) {
                        is SampleCommand -> synchronized(lock) {
                            if (command.generation != generation) return@synchronized
                            val model = live
                            if (model == null) {
                                pending += command
                            } else {
                                feed(model, command.sample)
                                // 两个传感器流交替到达：样本已喂但时间还没跨过一个物理步时，
                                // 铜钱姿态完全没变，不投影、不分配新的 List，也不发布给 UI 线程。
                                if (model.advance() > 0) publish(model)
                            }
                        }
                        is SettleCommand -> settle(command)
                    }
                }
            } catch (t: Throwable) {
                // 后台线程崩了不能带走整个进程：记录下来，界面按"没算出来"处理
                android.util.Log.e("Liuyao", "live loop failed", t)
            }
        }
    }

    /** 点"开始"时调用：[t0Ns] 必须和轨迹的 `t0_ns` 一致，[throwIndex] 是第几次。 */
    fun reset(t0Ns: Long, throwIndex: Int) {
        if (closed.get()) return
        synchronized(lock) {
            generation++
            firstTsNs = -1L
            settled = false
            settleRequested = false
            result = null
            val model = LiveThrow(PhysicsApi.seedOf(t0Ns, throwIndex), params)
            live = model
            pending.forEach { if (it.generation == generation) feed(model, it.sample) }
            pending.clear()
            model.advance()
            publish(model)
        }
    }

    fun offer(sample: Sample) {
        if (!closed.get()) queue.offer(SampleCommand(sample, generation))
    }

    /**
     * 判停：第一次被问时，在后台把收尾跑完（最多 `maxSteps` 步），之后读结果。
     */
    val settleChecker: SettleChecker = SettleChecker { trace: Trace ->
        if (!settleRequested) {
            settleRequested = true
            queue.offer(SettleCommand(trace, generation))
        }
        settled
    }

    /** 只有消费线程会调用：此时此前所有样本都已喂完，之后的样本会被 released 挡掉。 */
    private fun settle(command: SettleCommand) {
        val model = synchronized(lock) {
            if (command.generation != generation) return
            live
        }
        if (model == null) {
            if (command.generation == generation) settled = true
            return
        }
        try {
            model.release(command.trace.shakeEndUs)
            // 在线路径也必须把输入轨迹的指纹带进结果，否则溯源字段和离线回放对不上。
            val r = model.settle(PhysicsApi.fingerprint(command.trace))
            synchronized(lock) {
                if (command.generation == generation && live === model) {
                    result = r
                    settled = true
                }
            }
            android.util.Log.d("Liuyao", "live settle tau=${r.tauSteps} branches=${r.branches}")
        } catch (t: Throwable) {
            android.util.Log.e("Liuyao", "live settle failed", t)
            synchronized(lock) {
                if (command.generation == generation) settled = true
            }
        }
    }

    /** 取走最重撞击（m/s），给触感用；没有就返回 0。 */
    fun drainImpact(): Float = synchronized(lock) { live?.drainImpact() ?: 0f }

    /** 取走在线算出的结果；没有就返回 null（调用方回退到离线计算）。 */
    fun takeResult(): ThrowResult? {
        val r = result
        result = null
        return r
    }

    /** Activity/ViewModel 销毁时调用：停止队列消费者，释放模型引用。 */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        // queue.take() 是阻塞调用，不是挂起点；只 cancel scope 唤不醒它。
        // 先清空再投一个哨兵，消费者醒来看到 closed 就退出。
        queue.clear()
        queue.offer(SampleCommand(Sample(StreamKind.ACCEL, 0L, 0f, 0f, 0f), generation))
        scope.cancel()
        synchronized(lock) {
            live = null
            pending.clear()
            poses = emptyList()
        }
    }

    /** 把模型状态投影成 3 个 [CoinPose]（只读模型，不产生任何物理）。 */
    private fun publish(model: LiveThrow) {
        val g = params.geometry
        poses = model.session.coins.map { CoinPose.of(it, g) }
    }
    private fun feed(model: LiveThrow, sample: Sample) {
        if (firstTsNs < 0) firstTsNs = sample.timestampNs
        val us = ((sample.timestampNs - firstTsNs) / 1_000L).toInt()
        when (sample.kind) {
            StreamKind.ACCEL -> model.onAccel(us, sample.x, sample.y, sample.z)
            StreamKind.GYRO -> model.onGyro(us, sample.x, sample.y, sample.z)
        }
    }
}
