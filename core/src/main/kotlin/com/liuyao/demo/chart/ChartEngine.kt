package com.liuyao.demo.chart

/**
 * 京房八宫纳甲排盘内核。
 *
 * 只接收已冻结的 [ChartRequest]，不读系统时钟、不碰 Android。
 * 伏藏列完整呈现本宫首卦（八纯卦）的六爻；变卦列完整呈现变卦六爻，
 * 即使某爻不动也同样给出，便于界面按六个爻完整展示。无动爻时没有变卦。
 */
object ChartEngine {
    fun chart(request: ChartRequest): Chart {
        val timeCalendar = GanzhiCalendar.of(request.castAt, request.zoneId)
        val calendar = GanzhiCalendar.applyBasis(timeCalendar, request.ganzhi)
        val hexagram = request.hexagram
        val original = HexagramTable.info(hexagram.baseBits())
        val changed = if (hexagram.hasMoving) HexagramTable.info(hexagram.changedBits()) else null

        val palace = original.palace
        val baseNaJia = NaJiaTable.forHexagram(original)
        val baseRelatives = baseNaJia.map { it.branch.element.relativeFrom(palace.element) }
        val changedNaJia = changed?.let(NaJiaTable::forHexagram)

        val pureInfo = HexagramTable.info(HexagramTable.pureMask(palace))
        val pureNaJia = NaJiaTable.forHexagram(pureInfo)
        val pureRelatives = pureNaJia.map { it.branch.element.relativeFrom(palace.element) }
        val spiritOffset = spiritOffset(calendar.fourPillars.day.stem)

        val lines = hexagram.lines.mapIndexed { index, value ->
            val naJia = baseNaJia[index]
            val hidden = listOf(
                HiddenLine(
                    relative = pureRelatives[index],
                    naJia = pureNaJia[index],
                    element = pureNaJia[index].branch.element,
                ),
            )
            val changedLine = changedNaJia?.get(index)?.let { changedNaJiaLine ->
                ChangedLine(
                    naJia = changedNaJiaLine,
                    element = changedNaJiaLine.branch.element,
                    relative = changedNaJiaLine.branch.element.relativeFrom(palace.element),
                )
            }
            ChartLine(
                position = index,
                value = value,
                spirit = SixSpirit.entries[(spiritOffset + index) % 6],
                relative = baseRelatives[index],
                naJia = naJia,
                changed = changedLine,
                hidden = hidden,
                isShi = index + 1 == original.shi,
                isYing = index + 1 == original.ying,
            )
        }

        return Chart(
            request = request,
            calendar = calendar,
            original = original,
            changed = changed,
            lines = lines,
        )
    }

    /** 甲乙起青龙、丙丁起朱雀、戊起勾陈、己起螣蛇、庚辛起白虎、壬癸起玄武。 */
    private fun spiritOffset(dayStem: HeavenlyStem): Int = when (dayStem) {
        HeavenlyStem.JIA, HeavenlyStem.YI -> 0
        HeavenlyStem.BING, HeavenlyStem.DING -> 1
        HeavenlyStem.WU -> 2
        HeavenlyStem.JI -> 3
        HeavenlyStem.GENG, HeavenlyStem.XIN -> 4
        HeavenlyStem.REN, HeavenlyStem.GUI -> 5
    }
}
