package com.liuyao.demo.physics

/**
 * 一个接触点。**可复用**：由 [ContactPool] 持有，每一步重新 [setup]，不再每步 new。
 *
 * 性能背景：一次 3 s 投掷约 6000 步、每步最多 21 个接触，如果每步都 new 一次，
 * 光接触对象就是十几万个垃圾——实测每次投掷分配过 116 MB，优化后见 README。
 *
 * @param a 主体（铜钱）
 * @param b 对方；`null` 表示静态墙
 * @param n 法向，从 [b] 指向 [a]
 * @param rA 接触点相对 a 质心
 * @param rB 接触点相对 b 质心
 * @param gap 有符号间隙，正数表示还没碰到
 */
internal class Contact {
    lateinit var a: Coin
    var b: Coin? = null
    var n: Vec3 = Vec3.ZERO
    var rA: Vec3 = Vec3.ZERO
    var rB: Vec3 = Vec3.ZERO
    var gap: Float = 0f
    var restitution: Float = 0f
    var friction: Float = 0f
    var t1: Vec3 = Vec3.ZERO
    var t2: Vec3 = Vec3.ZERO

    /** 预计算的冲量响应算子（每步算一次，每次冲量一次矩阵乘）。 */
    var mA: Mat3 = Mat3.ZERO
    var mB: Mat3 = Mat3.ZERO


    var k: Float = 0f
    var kt1: Float = 0f
    var kt2: Float = 0f
    var vnTarget: Float = 0f

    /** 求解前的接近速度（正 = 正在撞上来）；静止贴着墙时 ≈0，用来区分"撞击"和"持续接触"。 */
    var approach: Float = 0f
    var lambda: Float = 0f
    var lambdaT1: Float = 0f
    var lambdaT2: Float = 0f

    fun setup(
        a: Coin,
        b: Coin?,
        n: Vec3,
        rA: Vec3,
        rB: Vec3,
        gap: Float,
        restitution: Float,
        friction: Float,
        t1: Vec3,
        t2: Vec3,
    ) {
        this.a = a
        this.b = b
        this.n = n
        this.rA = rA
        this.rB = rB
        this.gap = gap
        this.restitution = restitution
        this.friction = friction
        this.t1 = t1
        this.t2 = t2
        this.k = 0f
        this.kt1 = 0f
        this.kt2 = 0f
        this.vnTarget = 0f
        this.lambda = 0f
        this.lambdaT1 = 0f
        this.lambdaT2 = 0f
        this.mA = Mat3.ZERO
        this.mB = Mat3.ZERO
    }
}

/**
 * 接触对象池：预分配并复用，`clear()` 只重置计数。
 *
 * 单线程使用，配合固定顺序（平面 → 币 → 点）保证确定性。
 */
internal class ContactPool(initialCapacity: Int = 32) {

    private var slots = arrayOfNulls<Contact>(initialCapacity)

    var size: Int = 0
        private set

    fun clear() {
        size = 0
    }

    /** 取一个可写槽位；池满时按 2 倍扩容。 */
    fun next(): Contact {
        if (size == slots.size) slots = slots.copyOf(slots.size * 2)
        val c = slots[size] ?: Contact().also { slots[size] = it }
        size++
        return c
    }

    operator fun get(index: Int): Contact = slots[index]!!
}
