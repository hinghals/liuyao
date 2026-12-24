package com.liuyao.demo.reading

import com.liuyao.demo.chart.Chart
import com.liuyao.demo.chart.ChartEngine
import com.liuyao.demo.chart.ChartRequest
import com.liuyao.demo.chart.EarthlyBranch
import com.liuyao.demo.chart.GanzhiCalendar
import com.liuyao.demo.chart.HeavenlyStem
import com.liuyao.demo.divination.ChartSource
import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.divination.LineValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** `ReadingSession` 是纯 Kotlin 用例：固定时钟 + 内存仓库即可覆盖全部页面规则。 */
class ReadingSessionTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val clock = Clock.fixed(Instant.parse("2025-03-01T04:30:00Z"), ZoneOffset.UTC)
    private val localNow = LocalDateTime.of(2025, 3, 1, 12, 30)
    private val store = MemorySnapshots()

    private fun session(chartOf: (ChartRequest) -> Chart = ChartEngine::chart): ReadingSession =
        ReadingSession(store, clock, { shanghai }, chartOf)

    @Test
    fun `打开手动页使用注入时区和时钟并立即持久化空页面`() {
        val session = session()

        assertEquals(ReadingPage.HOME, session.state.page)
        assertEquals(ReadingPage.HOME, store.saved?.page)

        session.openManual()

        assertEquals(ReadingPage.MANUAL, session.state.page)
        assertEquals(localNow, session.state.manualAt)
        assertEquals(shanghai, session.state.zoneId)
        assertEquals(GanzhiCalendar.basisOf(localNow, shanghai), session.state.manualGanzhi)
        assertEquals(session.state.manualAt, store.saved?.manualAt)
        assertEquals(session.state.manualGanzhi, store.saved?.manualGanzhi)
    }

    @Test
    fun `六爻齐全才提交且离开排盘后修改草稿不替换旧盘`() {
        val session = session()
        session.openManual()
        repeat(5) { session.selectLine(it, LineValue.YOUNG_YANG) }
        session.submitManual()
        assertEquals(ReadingPage.MANUAL, session.state.page)
        assertNull(session.state.request)

        session.selectLine(5, LineValue.YOUNG_YIN)
        session.submitManual()
        val firstRequest = session.state.request
        val firstChart = session.state.chart

        assertEquals(ReadingPage.CHART, session.state.page)
        assertEquals(ChartSource.MANUAL, firstRequest?.source)
        assertNotNull(firstChart)

        session.back()
        session.selectLine(0, LineValue.OLD_YIN)

        assertEquals(firstRequest, session.state.request)
        assertSame(firstChart, session.state.chart)
        assertNull(session.state.error)
    }

    @Test
    fun `右滑直达旧盘不重算且不修改草稿与冻结请求`() {
        var charts = 0
        val session = session { request ->
            charts++
            ChartEngine.chart(request)
        }
        session.openManual()
        session.fillManual(LineValue.YOUNG_YANG)
        session.submitManual()
        val frozenRequest = session.state.request
        val frozenChart = session.state.chart
        session.back()
        session.selectLine(2, LineValue.OLD_YANG)
        val editedDraft = session.state.draft

        session.swipeToChart()

        assertEquals(1, charts)
        assertEquals(ReadingPage.CHART, session.state.page)
        assertEquals(frozenRequest, session.state.request)
        assertSame(frozenChart, session.state.chart)
        assertEquals(editedDraft, session.state.draft)
    }

    @Test
    fun `没有完整盘时右滑不动作`() {
        val session = session()
        session.openManual()
        session.swipeToChart()
        assertEquals(ReadingPage.MANUAL, session.state.page)
        assertNull(session.state.request)
    }

    @Test
    fun `手动修改干支只改变依据不反改时间`() {
        val session = session()
        session.openManual()
        val at = LocalDateTime.of(2024, 2, 10, 12, 0)
        session.setManualTime(at)
        val recomputed = session.state.manualGanzhi

        session.setManualMonthBranch(EarthlyBranch.WU)
        session.setManualDayStem(HeavenlyStem.GUI)
        session.setManualDayBranch(EarthlyBranch.HAI)

        assertEquals(at, session.state.manualAt)
        assertEquals(EarthlyBranch.WU, session.state.manualGanzhi?.monthBranch)
        assertEquals(HeavenlyStem.GUI, session.state.manualGanzhi?.dayStem)
        assertEquals(EarthlyBranch.HAI, session.state.manualGanzhi?.dayBranch)
        assertTrue(recomputed != session.state.manualGanzhi)

        session.setManualTime(LocalDateTime.of(2024, 3, 1, 9, 0))
        assertEquals(
            GanzhiCalendar.basisOf(LocalDateTime.of(2024, 3, 1, 9, 0), shanghai),
            session.state.manualGanzhi,
        )
    }

    @Test
    fun `摇卦排盘使用第六爻时刻并标记整体来源`() {
        val session = session()
        val hexagram = HexagramValue.of(List(6) { LineValue.YOUNG_YANG })

        session.beginCastChart(hexagram, Instant.parse("2025-03-01T04:30:00Z"))

        assertEquals(ReadingPage.CHART, session.state.page)
        assertEquals(ChartSource.CAST, session.state.request?.source)
        assertEquals(localNow, session.state.request?.castAt)
        assertEquals(hexagram, session.state.request?.hexagram)
        assertNotNull(session.state.chart)
    }

    @Test
    fun `恢复排盘页时只保存请求并重新派生盘面`() {
        val request = manualRequest()
        store.saved = ReadingSnapshot(
            page = ReadingPage.CHART,
            manualAt = LocalDateTime.of(2025, 3, 1, 12, 30),
            zoneId = shanghai,
            request = request,
        )
        var charts = 0

        val session = session { stored ->
            charts++
            ChartEngine.chart(stored)
        }

        assertEquals(1, charts)
        assertEquals(ReadingPage.CHART, session.state.page)
        assertEquals(request, session.state.request)
        assertNotNull(session.state.chart)
    }

    @Test
    fun `旧的确认页快照恢复为排盘页`() {
        store.saved = ReadingSnapshot(
            page = ReadingPage.CAST_CONFIRM,
            request = manualRequest(),
        )

        val session = session()

        assertEquals(ReadingPage.CHART, session.state.page)
        assertNotNull(session.state.chart)
    }

    @Test
    fun `恢复时排盘失败回到首页并保留可读错误`() {
        store.saved = ReadingSnapshot(page = ReadingPage.CHART, request = manualRequest())

        val session = session { error("排盘内核不可用") }

        assertEquals(ReadingPage.HOME, session.state.page)
        assertNull(session.state.request)
        assertNull(session.state.chart)
        assertEquals("上次排盘无法恢复：排盘内核不可用", session.state.error)
        assertEquals(ReadingPage.HOME, store.saved?.page)
    }

    @Test
    fun `空仓库首次创建也会写入规范化的空快照`() {
        val empty = MemorySnapshots()
        ReadingSession(empty, clock, { shanghai })

        assertEquals(ReadingSnapshot(page = ReadingPage.HOME, zoneId = shanghai), empty.saved)
    }

    @Test
    fun `手动时间落在夏令时缺口时保留旧输入并显示原因`() {
        val zone = ZoneId.of("America/New_York")
        val session = ReadingSession(store, clock, { zone })
        session.openManual()
        val oldAt = session.state.manualAt
        val oldBasis = session.state.manualGanzhi

        session.setManualTime(LocalDateTime.of(2024, 3, 10, 2, 30))

        assertEquals(ReadingPage.MANUAL, session.state.page)
        assertEquals(oldAt, session.state.manualAt)
        assertEquals(oldBasis, session.state.manualGanzhi)
        assertTrue(session.state.error?.contains("不存在") == true)
        assertEquals(oldAt, store.saved?.manualAt)
    }

    @Test
    fun `旧手动快照的时间无法换算时回到首页并暴露错误而不是崩溃`() {
        store.saved = ReadingSnapshot(
            page = ReadingPage.MANUAL,
            draft = List(6) { LineValue.YOUNG_YANG },
            manualAt = LocalDateTime.of(2024, 3, 10, 2, 30),
            zoneId = ZoneId.of("America/New_York"),
        )

        val session = session()

        assertEquals(ReadingPage.HOME, session.state.page)
        assertNull(session.state.request)
        assertTrue(session.state.error?.startsWith("上次状态无法恢复：") == true)
        assertEquals(ReadingPage.HOME, store.saved?.page)
    }

    @Test
    fun `非排盘页恢复后仍保留最近一张盘并支持右滑直达`() {
        val request = manualRequest()
        store.saved = ReadingSnapshot(
            page = ReadingPage.MANUAL,
            draft = List(6) { LineValue.OLD_YANG },
            manualAt = LocalDateTime.of(2025, 3, 1, 12, 30),
            zoneId = shanghai,
            request = request,
            manualGanzhi = request.ganzhi,
        )
        var charts = 0
        val session = session { stored ->
            charts++
            ChartEngine.chart(stored)
        }

        assertEquals(ReadingPage.MANUAL, session.state.page)
        assertEquals(1, charts, "恢复时派生一次旧盘缓存")
        assertNotNull(session.state.chart)

        session.swipeToChart()
        assertEquals(ReadingPage.CHART, session.state.page)
        assertEquals(1, charts, "右滑只读已恢复的旧盘，不再重算")
        assertEquals(request, session.state.request)
    }

    @Test
    fun `手动页只改时间后返回再进入仍保留该时间`() {
        val session = session()
        session.openManual()
        val picked = LocalDateTime.of(2024, 3, 1, 9, 0)
        session.setManualTime(picked)
        session.back()

        session.openManual()

        assertEquals(picked, session.state.manualAt)
        assertEquals(GanzhiCalendar.basisOf(picked, shanghai), session.state.manualGanzhi)
    }

    @Test
    fun `清空阅读会话会丢弃旧盘和草稿`() {
        val session = session()
        session.openManual()
        session.fillManual(LineValue.YOUNG_YANG)
        session.submitManual()
        session.back()
        session.back()

        session.clearAll()

        assertEquals(ReadingPage.HOME, session.state.page)
        assertNull(session.state.request)
        assertNull(session.state.chart)
        assertNull(session.state.manualAt)
        assertNull(session.state.manualGanzhi)
        assertTrue(session.state.draft.all { it == null })
        assertEquals(ReadingSnapshot(page = ReadingPage.HOME, zoneId = shanghai), store.saved)
    }

    private fun ReadingSession.fillManual(value: LineValue) {
        repeat(ReadingUiState.LINE_COUNT) { selectLine(it, value) }
    }

    private fun manualRequest() = ChartRequest(
        hexagram = HexagramValue.of(List(6) { LineValue.YOUNG_YANG }),
        castAt = LocalDateTime.of(2025, 3, 1, 12, 30),
        zoneId = shanghai,
        source = ChartSource.MANUAL,
    )

    private class MemorySnapshots(
        var saved: ReadingSnapshot? = null,
    ) : ReadingSnapshotRepository {
        override fun load(): ReadingSnapshot? = saved

        override fun save(snapshot: ReadingSnapshot) {
            saved = snapshot
        }
    }
}
