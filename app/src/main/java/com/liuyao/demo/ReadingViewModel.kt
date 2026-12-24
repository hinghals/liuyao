package com.liuyao.demo

import androidx.lifecycle.ViewModel
import com.liuyao.demo.chart.EarthlyBranch
import com.liuyao.demo.chart.HeavenlyStem
import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.divination.LineValue
import com.liuyao.demo.reading.ReadingSession
import com.liuyao.demo.reading.ReadingUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant
import java.time.LocalDateTime

/**
 * `ReadingSession` 的 Android 投影：只把纯 Kotlin 状态转成 [StateFlow]，
 * 并把界面意图原样转发。导航、干支、排盘与恢复规则都不在 Android 层。
 */
class ReadingViewModel(
    private val session: ReadingSession,
) : ViewModel() {

    private val _state = MutableStateFlow(session.state)
    val state: StateFlow<ReadingUiState> = _state.asStateFlow()

    fun openManual() = mutate(session::openManual)

    fun selectLine(index: Int, value: LineValue) = mutate { session.selectLine(index, value) }

    fun clearManual() = mutate(session::clearManual)

    fun setManualTime(value: LocalDateTime) = mutate { session.setManualTime(value) }

    fun setManualMonthBranch(value: EarthlyBranch) = mutate { session.setManualMonthBranch(value) }

    fun setManualDayStem(value: HeavenlyStem) = mutate { session.setManualDayStem(value) }

    fun setManualDayBranch(value: EarthlyBranch) = mutate { session.setManualDayBranch(value) }

    fun useCurrentManualTime() = mutate(session::useCurrentManualTime)

    fun submitManual() = mutate(session::submitManual)

    fun beginCastChart(hexagram: HexagramValue, castAt: Instant?) =
        mutate { session.beginCastChart(hexagram, castAt) }

    fun swipeToChart() = mutate(session::swipeToChart)

    fun back() = mutate(session::back)

    fun clearAll() = mutate(session::clearAll)

    private fun mutate(change: () -> Unit) {
        change()
        _state.value = session.state
    }
}
