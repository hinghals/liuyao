package com.liuyao.demo.chart

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StarSpiritsTest {
    private data class StemStars(
        val nobleman: List<EarthlyBranch>,
        val luShen: EarthlyBranch,
        val yangBlade: EarthlyBranch,
        val wenchang: EarthlyBranch,
    )

    private val byStem = mapOf(
        HeavenlyStem.JIA to StemStars(listOf(EarthlyBranch.CHOU, EarthlyBranch.WEI), EarthlyBranch.YIN, EarthlyBranch.MAO, EarthlyBranch.SI),
        HeavenlyStem.YI to StemStars(listOf(EarthlyBranch.ZI, EarthlyBranch.SHEN), EarthlyBranch.MAO, EarthlyBranch.YIN, EarthlyBranch.WU),
        HeavenlyStem.BING to StemStars(listOf(EarthlyBranch.YOU, EarthlyBranch.HAI), EarthlyBranch.SI, EarthlyBranch.WU, EarthlyBranch.SHEN),
        HeavenlyStem.DING to StemStars(listOf(EarthlyBranch.YOU, EarthlyBranch.HAI), EarthlyBranch.WU, EarthlyBranch.SI, EarthlyBranch.YOU),
        HeavenlyStem.WU to StemStars(listOf(EarthlyBranch.CHOU, EarthlyBranch.WEI), EarthlyBranch.SI, EarthlyBranch.WU, EarthlyBranch.SHEN),
        HeavenlyStem.JI to StemStars(listOf(EarthlyBranch.ZI, EarthlyBranch.SHEN), EarthlyBranch.WU, EarthlyBranch.SI, EarthlyBranch.YOU),
        HeavenlyStem.GENG to StemStars(listOf(EarthlyBranch.YIN, EarthlyBranch.WU), EarthlyBranch.SHEN, EarthlyBranch.YOU, EarthlyBranch.HAI),
        HeavenlyStem.XIN to StemStars(listOf(EarthlyBranch.YIN, EarthlyBranch.WU), EarthlyBranch.YOU, EarthlyBranch.SHEN, EarthlyBranch.ZI),
        HeavenlyStem.REN to StemStars(listOf(EarthlyBranch.MAO, EarthlyBranch.SI), EarthlyBranch.HAI, EarthlyBranch.ZI, EarthlyBranch.YIN),
        HeavenlyStem.GUI to StemStars(listOf(EarthlyBranch.MAO, EarthlyBranch.SI), EarthlyBranch.ZI, EarthlyBranch.HAI, EarthlyBranch.MAO),
    )

    @Test
    fun `十干四星贵人禄神羊刃文昌逐干核实`() {
        HeavenlyStem.entries.forEach { stem ->
            val values = StarSpirits.of(stem, EarthlyBranch.YOU, EarthlyBranch.WEI).associateBy { it.spirit }
            val expected = byStem.getValue(stem)
            assertEquals(expected.nobleman, values.getValue(StarSpirit.NOBLEMAN).branches, "$stem 贵人")
            assertEquals(listOf(expected.luShen), values.getValue(StarSpirit.LU_SHEN).branches, "$stem 禄神")
            assertEquals(listOf(expected.yangBlade), values.getValue(StarSpirit.YANG_BLADE).branches, "$stem 羊刃")
            assertEquals(listOf(expected.wenchang), values.getValue(StarSpirit.WENCHANG).branches, "$stem 文昌")
        }
    }

    @Test
    fun `日支十煞按申子辰巳酉丑寅午戌亥卯未四局取`() {
        val expected = mapOf(
            listOf(EarthlyBranch.SHEN, EarthlyBranch.ZI, EarthlyBranch.CHEN) to listOf("驿马—寅", "华盖—辰", "劫煞—巳", "灾煞—午", "桃花—酉", "谋星—戌", "将星—子"),
            listOf(EarthlyBranch.SI, EarthlyBranch.YOU, EarthlyBranch.CHOU) to listOf("驿马—亥", "华盖—丑", "劫煞—寅", "灾煞—卯", "桃花—午", "谋星—未", "将星—酉"),
            listOf(EarthlyBranch.YIN, EarthlyBranch.WU, EarthlyBranch.XU) to listOf("驿马—申", "华盖—戌", "劫煞—亥", "灾煞—子", "桃花—卯", "谋星—辰", "将星—午"),
            listOf(EarthlyBranch.HAI, EarthlyBranch.MAO, EarthlyBranch.WEI) to listOf("驿马—巳", "华盖—未", "劫煞—申", "灾煞—酉", "桃花—子", "谋星—丑", "将星—卯"),
        )
        expected.forEach { (branches, displays) ->
            branches.forEach { dayBranch ->
                val values = StarSpirits.of(HeavenlyStem.JIA, dayBranch, EarthlyBranch.YIN)
                assertEquals(
                    displays,
                    values.filter {
                        it.spirit in setOf(
                            StarSpirit.TRAVEL_HORSE, StarSpirit.CANOPY, StarSpirit.ROBBERY, StarSpirit.DISASTER,
                            StarSpirit.PEACH_BLOSSOM, StarSpirit.PLAN, StarSpirit.GENERAL,
                        )
                    }.map { it.display },
                    "$dayBranch 日",
                )
            }
        }
    }

    @Test
    fun `双支按子丑寅卯顺序排列且亥子保留`() {
        assertEquals(listOf(EarthlyBranch.CHOU, EarthlyBranch.WEI), StarSpirits.branchOrder(EarthlyBranch.WEI, EarthlyBranch.CHOU))
        assertEquals(listOf(EarthlyBranch.YIN, EarthlyBranch.WU), StarSpirits.branchOrder(EarthlyBranch.WU, EarthlyBranch.YIN))
        assertEquals(listOf(EarthlyBranch.YOU, EarthlyBranch.HAI), StarSpirits.branchOrder(EarthlyBranch.HAI, EarthlyBranch.YOU))
        assertEquals(listOf(EarthlyBranch.CHOU, EarthlyBranch.CHEN), StarSpirits.branchOrder(EarthlyBranch.CHEN, EarthlyBranch.CHOU))
        assertEquals(listOf(EarthlyBranch.WEI, EarthlyBranch.XU), StarSpirits.branchOrder(EarthlyBranch.XU, EarthlyBranch.WEI))
        assertEquals(listOf(EarthlyBranch.HAI, EarthlyBranch.ZI), StarSpirits.branchOrder(EarthlyBranch.ZI, EarthlyBranch.HAI))
    }

    @Test
    fun `天医取月支前一位天喜按四季取支`() {
        val joy = mapOf(
            EarthlyBranch.YIN to EarthlyBranch.XU, EarthlyBranch.MAO to EarthlyBranch.XU, EarthlyBranch.CHEN to EarthlyBranch.XU,
            EarthlyBranch.SI to EarthlyBranch.CHOU, EarthlyBranch.WU to EarthlyBranch.CHOU, EarthlyBranch.WEI to EarthlyBranch.CHOU,
            EarthlyBranch.SHEN to EarthlyBranch.CHEN, EarthlyBranch.YOU to EarthlyBranch.CHEN, EarthlyBranch.XU to EarthlyBranch.CHEN,
            EarthlyBranch.HAI to EarthlyBranch.WEI, EarthlyBranch.ZI to EarthlyBranch.WEI, EarthlyBranch.CHOU to EarthlyBranch.WEI,
        )
        EarthlyBranch.entries.forEach { month ->
            val values = StarSpirits.of(HeavenlyStem.JIA, EarthlyBranch.ZI, month).associateBy { it.spirit }
            assertEquals(
                listOf(EarthlyBranch.entries[(month.ordinal + 11) % 12]),
                values.getValue(StarSpirit.HEAVENLY_DOCTOR).branches,
                "$month 月天医",
            )
            assertEquals(listOf(joy.getValue(month)), values.getValue(StarSpirit.HEAVENLY_JOY).branches, "$month 月天喜")
        }
    }

    @Test
    fun `己酉日未月排出十三星煞完整表`() {
        val values = StarSpirits.of(HeavenlyStem.JI, EarthlyBranch.YOU, EarthlyBranch.WEI)
        assertEquals(
            listOf(
                StarSpirit.LU_SHEN, StarSpirit.YANG_BLADE, StarSpirit.WENCHANG, StarSpirit.TRAVEL_HORSE,
                StarSpirit.CANOPY, StarSpirit.ROBBERY, StarSpirit.DISASTER, StarSpirit.PEACH_BLOSSOM,
                StarSpirit.PLAN, StarSpirit.GENERAL, StarSpirit.HEAVENLY_DOCTOR, StarSpirit.HEAVENLY_JOY,
                StarSpirit.NOBLEMAN,
            ),
            values.map { it.spirit },
        )
        assertEquals(
            listOf(
                "禄神—午", "羊刃—巳", "文昌—酉", "驿马—亥",
                "华盖—丑", "劫煞—寅", "灾煞—卯", "桃花—午",
                "谋星—未", "将星—酉", "天医—午", "天喜—丑",
                "贵人—子申",
            ),
            values.map { it.display },
        )
    }
}
