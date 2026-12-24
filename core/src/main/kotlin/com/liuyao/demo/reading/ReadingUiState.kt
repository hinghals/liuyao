package com.liuyao.demo.reading

import com.liuyao.demo.chart.Chart
import com.liuyao.demo.chart.ChartRequest
import com.liuyao.demo.chart.GanzhiBasis
import com.liuyao.demo.chart.GanzhiCalendar
import com.liuyao.demo.divination.HexagramDraft
import com.liuyao.demo.divination.LineValue
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 手动指定与排盘页面的完整可渲染状态。
 *
 * 状态只属于 `reading` 用例；Android 层仅把 [ReadingSession.state] 投影成
 * `StateFlow`。排盘结果是当前请求的派生缓存，不是独立事实源。
 */
data class ReadingUiState(
    val page: ReadingPage = ReadingPage.HOME,
    val draft: List<LineValue?> = List(HexagramDraft.LINE_COUNT) { null },
    val manualAt: LocalDateTime? = null,
    val manualGanzhi: GanzhiBasis? = null,
    val zoneId: ZoneId = ZoneId.systemDefault(),
    val request: ChartRequest? = null,
    val chart: Chart? = null,
    val error: String? = null,
) {
    val draftComplete: Boolean get() = draft.none { it == null }
    val filledCount: Int get() = draft.count { it != null }

    /** 手动页展示用的干支依据；旧快照缺依据时按时间补算，规则属于核心而非界面。 */
    fun manualBasis(now: LocalDateTime): GanzhiBasis =
        manualGanzhi ?: GanzhiCalendar.basisOf(manualAt ?: now, zoneId)

    companion object {
        const val LINE_COUNT = HexagramDraft.LINE_COUNT
    }
}
