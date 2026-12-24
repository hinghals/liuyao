package com.liuyao.demo.reading

import com.liuyao.demo.chart.Chart
import com.liuyao.demo.chart.ChartEngine
import com.liuyao.demo.chart.ChartRequest
import com.liuyao.demo.chart.EarthlyBranch
import com.liuyao.demo.chart.GanzhiBasis
import com.liuyao.demo.chart.GanzhiCalendar
import com.liuyao.demo.chart.HeavenlyStem
import com.liuyao.demo.divination.ChartSource
import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.divination.LineValue
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 手动指定与排盘页面的纯 Kotlin 状态机（用例层）。
 *
 * 所有导航、草稿、时间/干支冻结、排盘和恢复规则都在这里；Android ViewModel
 * 只负责把 [state] 映射为 `StateFlow` 并转发用户意图。本类不依赖 Android、
 * 协程、文件或系统时钟，单测可注入固定时钟与内存仓库。
 *
 * 不变量：
 * - 当前请求在点击“排盘”时冻结；之后改草稿不会替换旧盘；
 * - 离开排盘页仍保留“最近一张盘”，右滑只回到它，不重算、不改输入；
 * - 持久化只保存输入与页面，排盘结果恢复时由请求重新派生；
 * - 非法旧状态恢复失败时回到空首页并暴露错误，不保留半份损坏数据。
 *
 * 由单一所有者（Android 主线程）串行调用；本类自身不做线程同步。
 */
class ReadingSession(
    private val snapshots: ReadingSnapshotRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val currentZone: () -> ZoneId = ZoneId::systemDefault,
    private val chartOf: (ChartRequest) -> Chart = ChartEngine::chart,
) {

    var state: ReadingUiState = restore()
        private set

    init {
        persist(state)
    }

    fun openManual() {
        val current = state
        if (current.page != ReadingPage.HOME) return
        // manualAt 非空表示手动页已经初始化过；即使还没选任何爻，用户调整过的时间/干支也要保留。
        val resume = current.manualAt != null
        val next = if (resume) {
            val basis = current.manualGanzhi
                ?: GanzhiCalendar.basisOf(current.manualAt, current.zoneId)
            current.copy(
                page = ReadingPage.MANUAL,
                manualGanzhi = basis,
                error = null,
            )
        } else {
            val zone = currentZone()
            val now = nowIn(zone)
            current.copy(
                page = ReadingPage.MANUAL,
                draft = List(ReadingUiState.LINE_COUNT) { null },
                manualAt = now,
                manualGanzhi = GanzhiCalendar.basisOf(now, zone),
                zoneId = zone,
                error = null,
            )
        }
        update(next)
    }

    fun selectLine(index: Int, value: LineValue) {
        val current = state
        if (current.page != ReadingPage.MANUAL || index !in current.draft.indices) return
        val draft = current.draft.toMutableList().also { it[index] = value }
        update(current.copy(draft = draft, error = null))
    }

    fun clearManual() {
        val current = state
        if (current.page != ReadingPage.MANUAL) return
        val zone = currentZone()
        val now = nowIn(zone)
        update(
            current.copy(
                draft = List(ReadingUiState.LINE_COUNT) { null },
                manualAt = now,
                manualGanzhi = GanzhiCalendar.basisOf(now, zone),
                zoneId = zone,
                error = null,
            ),
        )
    }

    fun setManualTime(value: LocalDateTime) {
        val current = state
        if (current.page != ReadingPage.MANUAL) return
        val basis = try {
            GanzhiCalendar.basisOf(value, current.zoneId)
        } catch (error: RuntimeException) {
            // 日期/时间选择器可以选到夏令时跳变造成的“本地不存在”的时刻。
            // 与排盘失败一样，保留旧输入并把原因显示在手动页，而不是让异常逃出 UI 事件。
            update(current.copy(error = error.message ?: "该时间无法用于排盘"))
            return
        }
        update(
            current.copy(
                manualAt = value,
                manualGanzhi = basis,
                error = null,
            ),
        )
    }

    fun setManualMonthBranch(value: EarthlyBranch) = updateManualGanzhi { it.copy(monthBranch = value) }

    fun setManualDayStem(value: HeavenlyStem) = updateManualGanzhi { it.copy(dayStem = value) }

    fun setManualDayBranch(value: EarthlyBranch) = updateManualGanzhi { it.copy(dayBranch = value) }

    private fun updateManualGanzhi(transform: (GanzhiBasis) -> GanzhiBasis) {
        val current = state
        if (current.page != ReadingPage.MANUAL) return
        val at = current.manualAt ?: nowIn(current.zoneId)
        val basis = current.manualGanzhi ?: GanzhiCalendar.basisOf(at, current.zoneId)
        update(current.copy(manualGanzhi = transform(basis), error = null))
    }

    /** 把手动页时间恢复为设备此刻，并按新时间重算三项干支。 */
    fun useCurrentManualTime() {
        val current = state
        if (current.page != ReadingPage.MANUAL) return
        val zone = currentZone()
        val now = nowIn(zone)
        update(
            current.copy(
                manualAt = now,
                manualGanzhi = GanzhiCalendar.basisOf(now, zone),
                zoneId = zone,
                error = null,
            ),
        )
    }

    fun submitManual() {
        val current = state
        if (current.page != ReadingPage.MANUAL) return
        val request = manualRequestOrNull(current) ?: return
        showChart(request)
    }

    /** 从摇卦页点“排盘”调用：用第六爻成功时间直接生成并进入最终排盘，不再经过确认页。 */
    fun beginCastChart(hexagram: HexagramValue, castAt: Instant?) {
        val current = state
        if (current.page != ReadingPage.HOME) return
        val request = castRequestOrNull(hexagram, castAt) ?: return
        showChart(request)
    }

    /** 摇卦会话被“重开”时同时丢弃最近一张排盘与手动草稿；只保留当前时区的空首页。 */
    fun clearAll() {
        update(ReadingUiState(zoneId = currentZone()))
    }

    /**
     * 任意页面右半屏向左滑：只要已经有一张完整排盘，就直接打开那张盘。
     * 不读取当前草稿/摇卦/时间/干支，不重排、不修改任何输入数据；没有完整盘则不动作。
     */
    fun swipeToChart() {
        val current = state
        if (current.page == ReadingPage.CHART) return
        val request = current.request ?: return
        val chart = current.chart
        if (chart != null) update(current.copy(page = ReadingPage.CHART, error = null)) else showChart(request)
    }

    fun back() {
        val current = state
        val next = when (current.page) {
            ReadingPage.HOME -> return
            ReadingPage.MANUAL -> current.copy(page = ReadingPage.HOME, error = null)
            ReadingPage.CAST_CONFIRM -> current.copy(page = ReadingPage.HOME, error = null)
            ReadingPage.CHART -> when (current.request?.source) {
                ChartSource.MANUAL -> current.copy(page = ReadingPage.MANUAL, error = null)
                else -> current.copy(page = ReadingPage.HOME, error = null)
            }
        }
        update(next)
    }

    private fun manualRequestOrNull(current: ReadingUiState): ChartRequest? {
        if (!current.draftComplete) return null
        val at = current.manualAt ?: nowIn(current.zoneId)
        return ChartRequest(
            hexagram = HexagramValue.of(current.draft.filterNotNull()),
            castAt = at,
            zoneId = current.zoneId,
            source = ChartSource.MANUAL,
            ganzhi = current.manualGanzhi ?: GanzhiCalendar.basisOf(at, current.zoneId),
        )
    }

    private fun castRequestOrNull(hexagram: HexagramValue, castAt: Instant?): ChartRequest? {
        val zone = currentZone()
        val localAt = castAt?.atZone(zone)?.toLocalDateTime() ?: nowIn(zone)
        return ChartRequest(
            hexagram = hexagram,
            castAt = localAt,
            zoneId = zone,
            source = ChartSource.CAST,
            ganzhi = GanzhiCalendar.basisOf(localAt, zone),
        )
    }

    private fun showChart(request: ChartRequest) {
        try {
            val chart = chartOf(request)
            update(state.copy(page = ReadingPage.CHART, request = request, chart = chart, error = null))
        } catch (error: RuntimeException) {
            update(state.copy(error = error.message ?: "排盘失败"))
        }
    }

    private fun update(next: ReadingUiState) {
        state = next
        persist(next)
    }

    private fun persist(current: ReadingUiState) {
        snapshots.save(
            ReadingSnapshot(
                page = current.page,
                draft = current.draft,
                manualAt = current.manualAt,
                zoneId = current.zoneId,
                request = current.request,
                manualGanzhi = current.manualGanzhi,
            ),
        )
    }

    private fun restore(): ReadingUiState {
        val snapshot = snapshots.load() ?: return ReadingUiState(zoneId = currentZone())
        val resolvedZone = snapshot.zoneId ?: currentZone()
        val manualBasis = try {
            snapshot.manualGanzhi
                ?: snapshot.manualAt?.let { GanzhiCalendar.basisOf(it, resolvedZone) }
        } catch (error: RuntimeException) {
            // 旧 v1 快照只存时间；时间落在夏令时缺口或表外年份时不能在建构造器时崩溃。
            return ReadingUiState(
                error = "上次状态无法恢复：${error.message ?: "未知错误"}",
                zoneId = currentZone(),
            )
        }
        val base = ReadingUiState(
            page = snapshot.page,
            draft = snapshot.draft,
            manualAt = snapshot.manualAt,
            manualGanzhi = manualBasis,
            zoneId = resolvedZone,
            request = snapshot.request,
        )
        val request = snapshot.request
        if (snapshot.page == ReadingPage.CHART) {
            if (request == null) return ReadingUiState(zoneId = currentZone())
            return runCatching { base.copy(chart = chartOf(request)) }
                .getOrElse {
                    ReadingUiState(
                        error = "上次排盘无法恢复：${it.message ?: "未知错误"}",
                        zoneId = currentZone(),
                    )
                }
        }
        if (snapshot.page == ReadingPage.CAST_CONFIRM) {
            if (request == null) return ReadingUiState(zoneId = currentZone())
            return runCatching {
                base.copy(page = ReadingPage.CHART, chart = chartOf(request))
            }.getOrElse {
                ReadingUiState(
                    error = "上次排盘无法恢复：${it.message ?: "未知错误"}",
                    zoneId = currentZone(),
                )
            }
        }
        if (request != null) {
            // 只要还存在冻结请求，旧盘就是“最近一张盘”。恢复时重新派生缓存，
            // 这样从手动页/首页重启后右滑仍能直达它，且滑动手势不需要临时重算。
            return runCatching { base.copy(chart = chartOf(request)) }.getOrElse {
                base.copy(
                    request = null,
                    chart = null,
                    error = "上次排盘无法恢复：${it.message ?: "未知错误"}",
                )
            }
        }
        return base
    }

    private fun nowIn(zone: ZoneId): LocalDateTime =
        LocalDateTime.ofInstant(clock.instant(), zone)
}
