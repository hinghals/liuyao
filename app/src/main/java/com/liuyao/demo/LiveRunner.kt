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
    private val queue = LinkedBlockingQueue<Sample>()
    private val pending = ArrayList<Sample>()
    private val lock = Any()

    private var live: LiveThrow? = null
    private var firstTsNs = -1L

    @Volatile
    private var settled = false

    @Volatile
    private var result: ThrowResult? = null

    private val settleStarted = AtomicBoolean(false)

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
                    val sample = queue.take()
                    if (closed.get()) break
                    synchronized(lock) {
                        val model = live
                        if (model == null) {
                            pending += sample
                        } else {
                            feed(model, sample)
                            model.advance()
                            publish(model)
                        }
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
            firstTsNs = -1L
            settled = false
            result = null
            settleStarted.set(false)
            val model = LiveThrow(PhysicsApi.seedOf(t0Ns, throwIndex), params)
            live = model
            pending.forEach { feed(model, it) }
            pending.clear()
            model.advance()
            publish(model)
        }
    }

    fun offer(sample: Sample) {
        if (!closed.get()) queue.offer(sample)
    }

    /**
     * 判停：第一次被问时，在后台把收尾跑完（最多 `maxSteps` 步），之后读结果。
     */
    val settleChecker: SettleChecker = SettleChecker { trace: Trace ->
        if (settleStarted.compareAndSet(false, true)) {
            val model = synchronized(lock) { live }
            if (model == null) {
                settled = true
            } else {
                scope.launch {
                    try {
                        model.release(trace.shakeEndUs)
                        // 在线路径也必须把输入轨迹的指纹带进结果，否则 ThrowResult 的
                        // 溯源字段在"边摇边算"时永远是空的，和离线回放对不上。
                        val r = model.settle(PhysicsApi.fingerprint(trace))
                        result = r
                        settled = true
                        android.util.Log.d("Liuyao", "live settle tau=${r.tauSteps} branches=${r.branches}")
                    } catch (t: Throwable) {
                        android.util.Log.e("Liuyao", "live settle failed", t)
                        settled = true // 别把界面卡死在"等落定"
                    }
                }
            }
        }
        settled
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
        queue.offer(Sample(StreamKind.ACCEL, 0L, 0f, 0f, 0f))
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
