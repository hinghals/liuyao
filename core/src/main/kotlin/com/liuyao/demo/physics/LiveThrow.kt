package com.liuyao.demo.physics

/**
 * **边摇边算**的一次投掷。
 *
 * 用法：
 * ```
 * val live = LiveThrow(seed, params)      // 点"开始"时创建：初态当场确定
 * live.onAccel(us, x, y, z)               // 收到样本就喂
 * live.onGyro(us, x, y, z)
 * live.advance()                          // 有足够数据就往前推进
 * live.release(shakeEndUs)                // 判定"摇动结束"
 * val result = live.settle()              // 只跑收尾阶段
 * ```
 *
 * **线程安全**：`advance` 在采样消费线程上跑，`settle` 在判停协程上跑，
 * 两者会同时碰同一个 `Stepper`（内部有可复用的 `ContactPool`）。
 * 真机上就是因为没加锁，两个线程一起步进把接触池踩坏，抛了 NPE 崩掉。
 * 现在所有入口都在同一把锁里，并且 `release` 之后 `advance` 直接返回。
 *
 * 前提：**种子必须在开始时给出**（Θ 第 9 条已改为"点开始时确定"）。
 */
class LiveThrow(
    val seed: Long,
    params: Params = Params(),
) {
    private val params = params
    private val motion = LiveMotion(params)
    private val initial = RandomInitial.sample(seed, params)
    private val runner = ThrowRunner(
        params = params,
        motion = motion,
        state = initial,
        shakeEndIndex = Int.MAX_VALUE,
        stepLimit = Int.MAX_VALUE,
    )

    private val lock = Any()

    @Volatile
    private var released = false

    /** 当前模型状态（动画可以照着画）。只在持有锁时读才安全。 */
    val session: SessionState get() = runner.session

    /** 已经推进的步数。 */
    val steps: Int get() = runner.steps

    val settled: Boolean get() = runner.done

    fun onAccel(us: Int, x: Float, y: Float, z: Float) = synchronized(lock) {
        if (!released) motion.addAccel(us, x, y, z)
    }

    fun onGyro(us: Int, x: Float, y: Float, z: Float) = synchronized(lock) {
        if (!released) motion.addGyro(us, x, y, z)
    }

    /**
     * 推进到"数据覆盖到的时刻"。没有足够数据就立即返回；松手之后不再推进。
     *
     * @return 本次推进的步数
     */
    fun advance(): Int = synchronized(lock) {
        if (released) return@synchronized 0
        val until = motion.coveredUntilUs
        if (until < 0) return@synchronized 0
        var stepped = 0
        while (!runner.done) {
            val nextUs = (runner.steps + 1) * params.solver.dt * MICROS_PER_SECOND
            if (nextUs > until) break
            runner.step()
            stepped++
        }
        stepped
    }

    /** 取走并清零"最重撞击"（m/s），给手机振动用。 */
    fun drainImpact(): Float = synchronized(lock) { runner.drainImpact() }

    /** 摇动结束：之后的步进进入收尾，并封顶 `maxSteps`。 */
    fun release(shakeEndUs: Int) = synchronized(lock) {
        if (released) return@synchronized
        released = true
        val index = (shakeEndUs / MICROS_PER_SECOND / params.solver.dt).toInt().coerceAtLeast(0)
        runner.shakeEndIndex = index
        runner.stepLimit = index + params.limits.maxSteps
    }

    /** 把收尾跑完（最多 `maxSteps` 步），返回结果。可重复调用（幂等）。 */
    fun settle(inputSha256: String = ""): ThrowResult = synchronized(lock) {
        runner.run()
        runner.result(inputSha256, seed)
    }

    private companion object {
        const val MICROS_PER_SECOND = 1e6f
    }
}
