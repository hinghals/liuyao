package com.liuyao.demo.chart

import com.liuyao.demo.divination.ChartSource
import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.divination.LineValue
import java.time.LocalDateTime
import java.time.ZoneId

object ChartRules {
    const val VERSION = "jingfang-najia-1"
    const val YEAR_MIN = 1901
    const val YEAR_MAX = 2099
}

/**
 * 排盘实际使用的三项干支依据。它们可以来自时间换算，也可以由用户单独指定。
 * 单独指定干支时时间保持不变，二者不再互为反推关系。
 */
data class GanzhiBasis(
    val monthBranch: EarthlyBranch,
    val dayStem: HeavenlyStem,
    val dayBranch: EarthlyBranch,
)

/**
 * 排盘唯一事实源：六个合法爻值 + 已冻结的起卦时间 + 三项干支依据。
 *
 * 排盘结果是它的派生数据；恢复页面时只需保存请求再重新计算。
 */
data class ChartRequest(
    val hexagram: HexagramValue,
    val castAt: LocalDateTime,
    val zoneId: ZoneId,
    val source: ChartSource,
    val ganzhi: GanzhiBasis = GanzhiCalendar.basisOf(castAt, zoneId),
    val rulesVersion: String = ChartRules.VERSION,
) {
    init {
        require(rulesVersion == ChartRules.VERSION) { "不支持的排盘规则版本：$rulesVersion" }
    }
}

data class CalendarChart(
    val fourPillars: FourPillars,
    val monthBranch: EarthlyBranch,
    val dayBranch: EarthlyBranch,
    val voidBranches: List<EarthlyBranch>,
)

data class ChangedLine(
    val naJia: NaJia,
    val element: Element,
    val relative: SixRelative,
)

data class HiddenLine(
    val relative: SixRelative,
    val naJia: NaJia,
    val element: Element,
)

data class ChartLine(
    val position: Int,
    val value: LineValue,
    val spirit: SixSpirit,
    val relative: SixRelative,
    val naJia: NaJia,
    val changed: ChangedLine?,
    val hidden: List<HiddenLine>,
    val isShi: Boolean,
    val isYing: Boolean,
) {
    val element: Element get() = naJia.branch.element
}

data class Chart(
    val request: ChartRequest,
    val calendar: CalendarChart,
    val original: HexagramInfo,
    val changed: HexagramInfo?,
    val lines: List<ChartLine>,
) {
    val source: ChartSource get() = request.source
    val hasMoving: Boolean get() = changed != null
}
