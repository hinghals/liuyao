package com.liuyao.demo.divination

/** 排盘输入的整体来源；不存在摇卦后手动改爻的混合来源。 */
enum class ChartSource(val label: String) {
    CAST("摇卦"),
    MANUAL("手动指定"),
}
