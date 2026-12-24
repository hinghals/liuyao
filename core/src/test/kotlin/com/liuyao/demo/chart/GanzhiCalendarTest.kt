package com.liuyao.demo.chart

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class GanzhiCalendarTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")

    private fun check(
        text: String,
        zone: ZoneId = shanghai,
        year: String,
        month: String,
        day: String,
        hour: String,
        void: String,
    ) {
        val calendar = GanzhiCalendar.of(LocalDateTime.parse(text), zone)
        assertEquals(year, calendar.fourPillars.year.label, "$text 年柱")
        assertEquals(month, calendar.fourPillars.month.label, "$text 月柱")
        assertEquals(day, calendar.fourPillars.day.label, "$text 日柱")
        assertEquals(hour, calendar.fourPillars.hour.label, "$text 时柱")
        assertEquals(void, calendar.voidBranches.joinToString("") { it.label }, "$text 旬空")
    }

    @Test
    fun `立春瞬间前后年柱月柱同时切换`() {
        // 2024 年立春为香港时间 16:27:07。
        check("2024-02-04T16:26:00", year = "癸卯", month = "乙丑", day = "戊戌", hour = "庚申", void = "辰巳")
        check("2024-02-04T16:28:00", year = "甲辰", month = "丙寅", day = "戊戌", hour = "庚申", void = "辰巳")
    }

    @Test
    fun `子初换日并同步改变时干与旬空`() {
        check("2024-02-04T22:59:00", year = "甲辰", month = "丙寅", day = "戊戌", hour = "癸亥", void = "辰巳")
        check("2024-02-04T23:00:00", year = "甲辰", month = "丙寅", day = "己亥", hour = "甲子", void = "辰巳")
        check("2024-02-09T22:59:00", year = "甲辰", month = "丙寅", day = "癸卯", hour = "癸亥", void = "辰巳")
        check("2024-02-09T23:00:00", year = "甲辰", month = "丙寅", day = "甲辰", hour = "甲子", void = "寅卯")
        check("2024-02-10T00:00:00", year = "甲辰", month = "丙寅", day = "甲辰", hour = "甲子", void = "寅卯")
    }

    @Test
    fun `惊蛰与清明只换月柱并按五虎遁换月干`() {
        check("2024-03-05T10:22:00", year = "甲辰", month = "丙寅", day = "戊辰", hour = "丁巳", void = "戌亥")
        check("2024-03-05T10:24:00", year = "甲辰", month = "丁卯", day = "戊辰", hour = "丁巳", void = "戌亥")
        check("2024-04-04T15:03:00", year = "甲辰", month = "戊辰", day = "戊戌", hour = "庚申", void = "辰巳")
    }

    @Test
    fun `跨立春年时月柱使用新干支年`() {
        check("2025-02-03T22:09:00", year = "甲辰", month = "丁丑", day = "癸卯", hour = "癸亥", void = "辰巳")
        check("2025-02-03T22:11:00", year = "乙巳", month = "戊寅", day = "癸卯", hour = "癸亥", void = "辰巳")
    }

    @Test
    fun `非东八区按当地钟表定日时但按同一瞬间比较节气`() {
        check(
            "2024-02-04T03:26:00",
            ZoneId.of("America/New_York"),
            year = "癸卯", month = "乙丑", day = "戊戌", hour = "甲寅", void = "辰巳",
        )
        check(
            "2024-02-04T03:28:00",
            ZoneId.of("America/New_York"),
            year = "甲辰", month = "丙寅", day = "戊戌", hour = "甲寅", void = "辰巳",
        )
        check(
            "2024-02-04T23:30:00",
            ZoneId.of("America/Los_Angeles"),
            year = "甲辰", month = "丙寅", day = "己亥", hour = "甲子", void = "辰巳",
        )
    }

    @Test
    fun `超出固化节气表范围的时间被拒绝`() {
        assertThrows<IllegalArgumentException> { GanzhiCalendar.of(LocalDateTime.of(1900, 12, 31, 23, 59), shanghai) }
        assertThrows<IllegalArgumentException> { GanzhiCalendar.of(LocalDateTime.of(2100, 1, 1, 0, 0), shanghai) }
        assertEquals("庚子", GanzhiCalendar.of(LocalDateTime.of(1901, 1, 15, 12, 0), shanghai).fourPillars.year.label)
        assertEquals("己未", GanzhiCalendar.of(LocalDateTime.of(2099, 12, 31, 12, 0), shanghai).fourPillars.year.label)
    }

    @Test
    fun `立冬边界与二〇二六年子初换日锚点`() {
        val taipei = ZoneId.of("Asia/Taipei")
        check("2026-11-07T17:51:00", taipei, year = "丙午", month = "戊戌", day = "乙酉", hour = "乙酉", void = "午未")
        check("2026-11-07T17:53:00", taipei, year = "丙午", month = "己亥", day = "乙酉", hour = "乙酉", void = "午未")
        check("2026-11-07T23:30:00", taipei, year = "丙午", month = "己亥", day = "丙戌", hour = "戊子", void = "午未")
    }

    @Test
    fun `夏令时跳跃造成的不存在时间明确拒绝`() {
        assertThrows<IllegalArgumentException> {
            GanzhiCalendar.of(LocalDateTime.of(2024, 3, 10, 2, 30), ZoneId.of("America/New_York"))
        }
    }

    @Test
    fun `负纪元亚秒时刻不会提前跨节`() {
        val utc8 = ZoneOffset.ofHours(8)
        val before = GanzhiCalendar.of(LocalDateTime.of(1901, 2, 4, 19, 39, 51, 500_000_000), utc8)
        assertEquals("庚子", before.fourPillars.year.label)
        assertEquals("己丑", before.fourPillars.month.label)
        val at = GanzhiCalendar.of(LocalDateTime.of(1901, 2, 4, 19, 39, 52), utc8)
        assertEquals("辛丑", at.fourPillars.year.label)
        assertEquals("庚寅", at.fourPillars.month.label)
    }

    @Test
    fun `按原时间重算三项干支能还原完整历法`() {
        val local = LocalDateTime.of(2024, 2, 10, 12, 0)
        val original = GanzhiCalendar.of(local, shanghai)
        val reapplied = GanzhiCalendar.applyBasis(original, GanzhiCalendar.basisOf(local, shanghai))
        assertEquals(original, reapplied)
    }

    @Test
    fun `手动三项干支重算月柱时干与旬空`() {
        val local = LocalDateTime.of(2024, 2, 10, 12, 0)
        val original = GanzhiCalendar.of(local, shanghai)
        val basis = GanzhiBasis(
            monthBranch = EarthlyBranch.WU,
            dayStem = HeavenlyStem.GUI,
            dayBranch = EarthlyBranch.HAI,
        )
        val adjusted = GanzhiCalendar.applyBasis(original, basis)
        assertEquals("甲辰", adjusted.fourPillars.year.label)
        assertEquals("庚午", adjusted.fourPillars.month.label)
        assertEquals("癸亥", adjusted.fourPillars.day.label)
        assertEquals("戊午", adjusted.fourPillars.hour.label)
        assertEquals(EarthlyBranch.WU, adjusted.monthBranch)
        assertEquals(EarthlyBranch.HAI, adjusted.dayBranch)
        assertEquals("子丑", adjusted.voidBranches.joinToString("") { it.label })
    }

    @Test
    fun `日干日支阴阳不配时旬空无定义`() {
        assertTrue(GanzhiCalendar.voidBranchesFor(HeavenlyStem.JIA, EarthlyBranch.CHOU).isEmpty())
        assertEquals(
            listOf(EarthlyBranch.XU, EarthlyBranch.HAI),
            GanzhiCalendar.voidBranchesFor(HeavenlyStem.JIA, EarthlyBranch.ZI),
        )
    }
}
