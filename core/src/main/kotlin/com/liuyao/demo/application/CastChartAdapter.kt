package com.liuyao.demo.application

import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.session.Session
import java.time.Instant

/**
 * 把已完成的摇卦会话转成排盘输入。只读，不修改会话或审计字段。
 */
fun Session.toChartHexagram(): HexagramValue? {
    if (!complete) return null
    return HexagramValue.fromOutcomes(lines.map { it.outcome })
}

/** 第六爻开始时记录的墙钟时间；旧会话缺该字段时返回 null，由界面回退到当前时间。 */
fun Session.chartCastAt(): Instant? {
    if (!complete) return null
    val ns = lines.last().createdAtNs
    if (ns <= 0L) return null
    return Instant.ofEpochSecond(
        Math.floorDiv(ns, 1_000_000_000L),
        Math.floorMod(ns, 1_000_000_000L),
    )
}
