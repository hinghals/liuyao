package com.liuyao.demo.chart

import com.liuyao.demo.divination.HexagramValue
import com.liuyao.demo.divination.LineValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HexagramTablesTest {
    private val palaceMasks = listOf(0, 1, 3, 7, 15, 31, 23, 16)

    @Test
    fun `六十四卦名在全部六位阴阳中一一对应`() {
        val infos = (0 until 64).map(HexagramTable::info)
        assertEquals(64, infos.map { it.name }.toSet().size)
        // 每宫只有 1–6 世，游魂世四、归魂世三，因此八宫共 48 个“宫 + 世位”组合。
        assertEquals(48, infos.map { it.palace to it.shi }.toSet().size)
        assertEquals(8, infos.map { it.palace }.toSet().size)
    }

    @Test
    fun `八宫每一宫的八卦名称与京房八宫卦序一致`() {
        val expected = mapOf(
            Trigram.QIAN to listOf("乾为天", "天风姤", "天山遁", "天地否", "风地观", "山地剥", "火地晋", "火天大有"),
            Trigram.DUI to listOf("兑为泽", "泽水困", "泽地萃", "泽山咸", "水山蹇", "地山谦", "雷山小过", "雷泽归妹"),
            Trigram.LI to listOf("离为火", "火山旅", "火风鼎", "火水未济", "山水蒙", "风水涣", "天水讼", "天火同人"),
            Trigram.ZHEN to listOf("震为雷", "雷地豫", "雷水解", "雷风恒", "地风升", "水风井", "泽风大过", "泽雷随"),
            Trigram.XUN to listOf("巽为风", "风天小畜", "风火家人", "风雷益", "天雷无妄", "火雷噬嗑", "山雷颐", "山风蛊"),
            Trigram.KAN to listOf("坎为水", "水泽节", "水雷屯", "水火既济", "泽火革", "雷火丰", "地火明夷", "地水师"),
            Trigram.GEN to listOf("艮为山", "山火贲", "山天大畜", "山泽损", "火泽睽", "天泽履", "风泽中孚", "风山渐"),
            Trigram.KUN to listOf("坤为地", "地雷复", "地泽临", "地天泰", "雷天大壮", "泽天夬", "水天需", "水地比"),
        )
        val expectedShi = listOf(6, 1, 2, 3, 4, 5, 4, 3)
        Trigram.entries.forEach { palace ->
            val pure = HexagramTable.pureMask(palace)
            val names = palaceMasks.map { HexagramTable.info(pure xor it).name }
            assertEquals(expected.getValue(palace), names, "${palace.label}宫卦序")
            palaceMasks.forEachIndexed { stage, flip ->
                val info = HexagramTable.info(pure xor flip)
                assertEquals(palace, info.palace)
                assertEquals(expectedShi[stage], info.shi)
                assertEquals(((info.shi + 2) % 6) + 1, info.ying)
            }
        }
    }

    @Test
    fun `卦名按上卦在下卦与阴阳位取正确`() {
        val tianFengGou = HexagramTable.info(
            listOf(
                LineValue.YOUNG_YIN, LineValue.YOUNG_YANG, LineValue.YOUNG_YANG,
                LineValue.YOUNG_YANG, LineValue.YOUNG_YANG, LineValue.YOUNG_YANG,
            ).map { it.isYang },
        )
        assertEquals("天风姤", tianFengGou.name)
        assertEquals(Trigram.QIAN, tianFengGou.upper)
        assertEquals(Trigram.XUN, tianFengGou.lower)
        assertEquals(Trigram.QIAN, tianFengGou.palace)
        assertEquals(1, tianFengGou.shi)
        assertEquals(4, tianFengGou.ying)
        assertEquals("火地晋", HexagramTable.info(0b101000).name)
        assertEquals("乾为天", HexagramTable.info(0b111111).name)
        assertEquals("坤为地", HexagramTable.info(0).name)
    }

    @Test
    fun `六冲六合游魂归魂标注与六十四卦全表一致`() {
        val infos = (0 until 64).map(HexagramTable::info)
        fun namesOf(nature: HexagramNature) = infos.filter { it.nature == nature }.map { it.name }.toSet()

        assertEquals(
            setOf("乾为天", "兑为泽", "离为火", "震为雷", "巽为风", "坎为水", "艮为山", "坤为地", "天雷无妄", "雷天大壮"),
            namesOf(HexagramNature.SIX_CLASH),
        )
        assertEquals(
            setOf("天地否", "地天泰", "泽水困", "水泽节", "山火贲", "火山旅", "雷地豫", "地雷复"),
            namesOf(HexagramNature.SIX_HARMONY),
        )
        assertEquals(
            setOf("火地晋", "雷山小过", "天水讼", "泽风大过", "山雷颐", "地火明夷", "风泽中孚", "水天需"),
            namesOf(HexagramNature.WANDERING_SOUL),
        )
        assertEquals(
            setOf("火天大有", "雷泽归妹", "天火同人", "泽雷随", "山风蛊", "地水师", "风山渐", "水地比"),
            namesOf(HexagramNature.RETURNING_SOUL),
        )
        assertEquals(30, infos.count { it.nature == null })
        val byName = infos.associateBy { it.name }
        assertEquals("乾为天（六冲）", byName.getValue("乾为天").displayName)
        assertEquals("天地否（六合）", byName.getValue("天地否").displayName)
        assertEquals("火地晋（游魂）", byName.getValue("火地晋").displayName)
        assertEquals("火天大有（归魂）", byName.getValue("火天大有").displayName)
        assertEquals("风天小畜", byName.getValue("风天小畜").displayName)
    }

    @Test
    fun `纳甲按内外卦取干支且八纯卦表正确`() {
        val qian = HexagramTable.info(listOf(true, true, true, true, true, true))
        assertEquals(
            listOf("甲子", "甲寅", "甲辰", "壬午", "壬申", "壬戌"),
            NaJiaTable.forHexagram(qian).map { it.label },
        )
        val gou = HexagramTable.info(listOf(false, true, true, true, true, true))
        assertEquals(
            listOf("辛丑", "辛亥", "辛酉", "壬午", "壬申", "壬戌"),
            NaJiaTable.forHexagram(gou).map { it.label },
        )
        val kun = HexagramTable.info(List(6) { false })
        assertEquals(
            listOf("乙未", "乙巳", "乙卯", "癸丑", "癸亥", "癸酉"),
            NaJiaTable.forHexagram(kun).map { it.label },
        )
    }

    @Test
    fun `五行生克与六亲映射完整`() {
        assertEquals(Element.FIRE, Element.WOOD.generates())
        assertEquals(Element.METAL, Element.FIRE.controls())
        val me = Element.METAL
        assertEquals(
            listOf(SixRelative.PARENT, SixRelative.SIBLING, SixRelative.CHILD, SixRelative.WEALTH, SixRelative.OFFICER),
            listOf(Element.EARTH, Element.METAL, Element.WATER, Element.WOOD, Element.FIRE)
                .map { it.relativeFrom(me) },
        )
        assertEquals(
            listOf("父", "兄", "孙", "财", "官"),
            listOf(SixRelative.PARENT, SixRelative.SIBLING, SixRelative.CHILD, SixRelative.WEALTH, SixRelative.OFFICER)
                .map { it.shortLabel },
        )
        assertTrue(Element.entries.all { it.generates().generates().generates().generates().generates() == it })
    }
}
