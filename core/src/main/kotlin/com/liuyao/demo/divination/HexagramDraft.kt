package com.liuyao.demo.divination

/**
 * 手动指定中的六爻草稿。顺序固定为初爻 → 上爻，允许尚未选完。
 */
data class HexagramDraft(
    val lines: List<LineValue?> = List(LINE_COUNT) { null },
) {
    init {
        require(lines.size == LINE_COUNT) { "六爻草稿必须恰好六行：${lines.size}" }
    }

    val filledCount: Int get() = lines.count { it != null }
    val isComplete: Boolean get() = lines.none { it == null }

    fun withLine(index: Int, value: LineValue?): HexagramDraft {
        require(index in 0 until LINE_COUNT) { "爻位越界：$index" }
        return copy(lines = lines.toMutableList().also { it[index] = value })
    }

    fun clear(): HexagramDraft = HexagramDraft()

    fun complete(): HexagramValue? =
        if (isComplete) HexagramValue.of(lines.filterNotNull()) else null

    companion object {
        const val LINE_COUNT = 6
    }
}

/**
 * 已确定的六爻，顺序为初爻 → 上爻。
 */
@JvmInline
value class HexagramValue private constructor(val lines: List<LineValue>) {
    val hasMoving: Boolean get() = lines.any { it.isMoving }
    val movingCount: Int get() = lines.count { it.isMoving }

    /** 初爻在最低位；本卦的六位阴阳。 */
    fun baseBits(): List<Boolean> = lines.map { it.isYang }

    /** 只有老阴、老阳翻转；少阴、少阳不动。 */
    fun changedBits(): List<Boolean> = lines.map { it.isYang xor it.isMoving }

    companion object {
        fun of(lines: List<LineValue>): HexagramValue {
            require(lines.size == HexagramDraft.LINE_COUNT) { "六爻必须恰好六行：${lines.size}" }
            return HexagramValue(lines.toList())
        }

        fun fromOutcomes(outcomes: List<Int>): HexagramValue = of(
            outcomes.map { outcome ->
                LineValue.fromOutcome(outcome) ?: throw IllegalArgumentException("非法爻值：$outcome")
            },
        )
    }
}
