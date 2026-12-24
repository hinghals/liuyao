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
    @JvmField var a: Coin = Coin()
    @JvmField var b: Coin? = null

    // 数据导向：求解器每次迭代只读这些连续标量，不再穿过不可变 Vec3 的引用。
    // 对测试保留的 n/rA/rB/t1/t2 视图只在读取时构造，不参与热循环。
    @JvmField var nx: Float = 0f
    @JvmField var ny: Float = 0f
    @JvmField var nz: Float = 0f
    @JvmField var rAx: Float = 0f
    @JvmField var rAy: Float = 0f
    @JvmField var rAz: Float = 0f
    @JvmField var rBx: Float = 0f
    @JvmField var rBy: Float = 0f
    @JvmField var rBz: Float = 0f
    @JvmField var t1x: Float = 0f
    @JvmField var t1y: Float = 0f
    @JvmField var t1z: Float = 0f
    @JvmField var t2x: Float = 0f
    @JvmField var t2y: Float = 0f
    @JvmField var t2z: Float = 0f
    @JvmField var gap: Float = 0f
    @JvmField var restitution: Float = 0f
    @JvmField var friction: Float = 0f

    /** 预计算的冲量响应算子（对象池持有，每个准备阶段原地重填）。 */
    @JvmField var mA: Mat3 = Mat3.zero()
    @JvmField var mB: Mat3 = Mat3.zero()

    @JvmField var k: Float = 0f
    @JvmField var kt1: Float = 0f
    @JvmField var kt2: Float = 0f
    @JvmField var vnTarget: Float = 0f

    /** 求解前的接近速度（正 = 正在撞上来）；静止贴着墙时 ≈0，用来区分"撞击"和"持续接触"。 */
    @JvmField var approach: Float = 0f
    @JvmField var lambda: Float = 0f
    @JvmField var lambdaT1: Float = 0f
    @JvmField var lambdaT2: Float = 0f

    var n: Vec3
        get() = Vec3(nx, ny, nz)
        set(v) { nx = v.x; ny = v.y; nz = v.z }
    var rA: Vec3
        get() = Vec3(rAx, rAy, rAz)
        set(v) { rAx = v.x; rAy = v.y; rAz = v.z }
    var rB: Vec3
        get() = Vec3(rBx, rBy, rBz)
        set(v) { rBx = v.x; rBy = v.y; rBz = v.z }
    var t1: Vec3
        get() = Vec3(t1x, t1y, t1z)
        set(v) { t1x = v.x; t1y = v.y; t1z = v.z }
    var t2: Vec3
        get() = Vec3(t2x, t2y, t2z)
        set(v) { t2x = v.x; t2y = v.y; t2z = v.z }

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
        this.nx = n.x; this.ny = n.y; this.nz = n.z
        this.rAx = rA.x; this.rAy = rA.y; this.rAz = rA.z
        this.rBx = rB.x; this.rBy = rB.y; this.rBz = rB.z
        this.gap = gap
        this.restitution = restitution
        this.friction = friction
        this.t1x = t1.x; this.t1y = t1.y; this.t1z = t1.z
        this.t2x = t2.x; this.t2y = t2.y; this.t2z = t2.z
        this.lambda = 0f
        this.lambdaT1 = 0f
        this.lambdaT2 = 0f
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
