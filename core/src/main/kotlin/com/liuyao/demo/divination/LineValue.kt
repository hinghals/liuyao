package com.liuyao.demo.divination

/**
 * 六爻共用的四种合法状态。
 *
 * 阴阳与动静不是两个可以自由组合的布尔值：老阴 / 老阳必动，少阴 / 少阳必静。
 * 摇卦与手动指定都落成这四种状态，排盘内核因此不需要再判断输入是否自相矛盾。
 */
enum class LineValue(
    val outcome: Int,
    val label: String,
    val yinYang: String,
) {
    OLD_YIN(6, "老阴", "阴"),
    YOUNG_YANG(7, "少阳", "阳"),
    YOUNG_YIN(8, "少阴", "阴"),
    OLD_YANG(9, "老阳", "阳"),
    ;

    val isYang: Boolean get() = yinYang == "阳"
    val isMoving: Boolean get() = this == OLD_YIN || this == OLD_YANG

    companion object {
        fun fromOutcome(outcome: Int): LineValue? = entries.firstOrNull { it.outcome == outcome }
    }
}
