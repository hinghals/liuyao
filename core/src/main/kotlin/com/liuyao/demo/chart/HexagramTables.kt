package com.liuyao.demo.chart

/**
 * 八卦的三爻从下到上排列，以及各自的五行。
 */
enum class Trigram(val label: String, val lines: String, val element: Element) {
    QIAN("乾", "111", Element.METAL),
    DUI("兑", "110", Element.METAL),
    LI("离", "101", Element.FIRE),
    ZHEN("震", "100", Element.WOOD),
    XUN("巽", "011", Element.WOOD),
    KAN("坎", "010", Element.WATER),
    GEN("艮", "001", Element.EARTH),
    KUN("坤", "000", Element.EARTH),
    ;

    internal fun bottomBits(): List<Boolean> = lines.map { it == '1' }

    companion object {
        internal fun fromBottomBits(bits: List<Boolean>): Trigram =
            entries.firstOrNull { trigram ->
                trigram.bottomBits().withIndex().all { (i, yang) -> bits[i] == yang }
            } ?: error("不是合法的三爻：$bits")
    }
}

data class HexagramInfo(
    val name: String,
    val upper: Trigram,
    val lower: Trigram,
    val palace: Trigram,
    /** 世爻，1 为初爻、6 为上爻。 */
    val shi: Int,
    val ying: Int,
    /** 六冲、六合、游魂、归魂之一；普通卦为 null。 */
    val nature: HexagramNature?,
) {
    val palaceLabel: String get() = "${palace.label}宫"
    val palaceElement: Element get() = palace.element
    val displayName: String get() = nature?.let { "$name（${it.label}）" } ?: name
}

/**
 * 六十四卦名、京房八宫归属与世应。
 *
 * 卦名矩阵的行是上卦，列是下卦，顺序均为
 * 乾、兑、离、震、巽、坎、艮、坤。卦由下往上生长，编码时初爻是最低位。
 */
object HexagramTable {
    private val trigramOrder = listOf(
        Trigram.QIAN, Trigram.DUI, Trigram.LI, Trigram.ZHEN,
        Trigram.XUN, Trigram.KAN, Trigram.GEN, Trigram.KUN,
    )

    private val namesByUpper = listOf(
        listOf("乾为天", "天泽履", "天火同人", "天雷无妄", "天风姤", "天水讼", "天山遁", "天地否"),
        listOf("泽天夬", "兑为泽", "泽火革", "泽雷随", "泽风大过", "泽水困", "泽山咸", "泽地萃"),
        listOf("火天大有", "火泽睽", "离为火", "火雷噬嗑", "火风鼎", "火水未济", "火山旅", "火地晋"),
        listOf("雷天大壮", "雷泽归妹", "雷火丰", "震为雷", "雷风恒", "雷水解", "雷山小过", "雷地豫"),
        listOf("风天小畜", "风泽中孚", "风火家人", "风雷益", "巽为风", "风水涣", "风山渐", "风地观"),
        listOf("水天需", "水泽节", "水火既济", "水雷屯", "水风井", "坎为水", "水山蹇", "水地比"),
        listOf("山天大畜", "山泽损", "山火贲", "山雷颐", "山风蛊", "山水蒙", "艮为山", "山地剥"),
        listOf("地天泰", "地泽临", "地火明夷", "地雷复", "地风升", "地水师", "地山谦", "坤为地"),
    )

    /** 八宫从本宫到归魂的世爻位置。 */
    private val shiByStage = listOf(6, 1, 2, 3, 4, 5, 4, 3)

    /** 从本宫起，每一阶段相对于本宫翻转的爻位（初爻为 bit 0）。 */
    private val flipByStage = listOf(0, 1, 3, 7, 15, 31, 23, 16)

    private val byMask: Map<Int, HexagramInfo> = buildMap {
        trigramOrder.forEach { palace ->
            val pureMask = trigramMask(palace) or (trigramMask(palace) shl 3)
            shiByStage.forEachIndexed { stage, shi ->
                val mask = pureMask xor flipByStage[stage]
                val lower = trigramOfMask(mask and 0b111)
                val upper = trigramOfMask((mask shr 3) and 0b111)
                val ying = ((shi - 1 + 3) % 6) + 1
                put(
                    mask,
                    HexagramInfo(
                        name = namesByUpper[upper.ordinal][lower.ordinal],
                        upper = upper,
                        lower = lower,
                        palace = palace,
                        shi = shi,
                        ying = ying,
                        nature = natureFor(stage, lower, upper),
                    ),
                )
            }
        }
    }

    init {
        check(byMask.size == 64) { "六十四卦表出现重复或缺失：${byMask.size}" }
    }

    fun info(bits: List<Boolean>): HexagramInfo {
        require(bits.size == 6) { "卦必须恰好六爻：${bits.size}" }
        return info(bits.toMask())
    }

    internal fun info(mask: Int): HexagramInfo = byMask.getValue(mask)

    internal fun pureMask(palace: Trigram): Int {
        val one = trigramMask(palace)
        return one or (one shl 3)
    }

    private fun trigramMask(trigram: Trigram): Int =
        trigram.lines.foldIndexed(0) { index, acc, bit ->
            if (bit == '1') acc or (1 shl index) else acc
        }

    private fun trigramOfMask(mask: Int): Trigram =
        trigramOrder.firstOrNull { trigramMask(it) == mask }
            ?: error("非法三爻掩码：$mask")

    private fun natureFor(stage: Int, lower: Trigram, upper: Trigram): HexagramNature? {
        if (stage == 6) return HexagramNature.WANDERING_SOUL
        if (stage == 7) return HexagramNature.RETURNING_SOUL
        val branches = NaJiaTable.forHexagram(lower, upper).map { it.branch }
        val clashes = (0..2).all { areClashing(branches[it], branches[it + 3]) }
        val harmonies = (0..2).all { areHarmonizing(branches[it], branches[it + 3]) }
        return when {
            clashes -> HexagramNature.SIX_CLASH
            harmonies -> HexagramNature.SIX_HARMONY
            else -> null
        }
    }

    private fun areClashing(a: EarthlyBranch, b: EarthlyBranch): Boolean =
        (a.ordinal - b.ordinal + 12) % 12 == 6

    private fun areHarmonizing(a: EarthlyBranch, b: EarthlyBranch): Boolean = when (a) {
        EarthlyBranch.ZI -> b == EarthlyBranch.CHOU
        EarthlyBranch.CHOU -> b == EarthlyBranch.ZI
        EarthlyBranch.YIN -> b == EarthlyBranch.HAI
        EarthlyBranch.HAI -> b == EarthlyBranch.YIN
        EarthlyBranch.MAO -> b == EarthlyBranch.XU
        EarthlyBranch.XU -> b == EarthlyBranch.MAO
        EarthlyBranch.CHEN -> b == EarthlyBranch.YOU
        EarthlyBranch.YOU -> b == EarthlyBranch.CHEN
        EarthlyBranch.SI -> b == EarthlyBranch.SHEN
        EarthlyBranch.SHEN -> b == EarthlyBranch.SI
        EarthlyBranch.WU -> b == EarthlyBranch.WEI
        EarthlyBranch.WEI -> b == EarthlyBranch.WU
    }

    private fun List<Boolean>.toMask(): Int =
        foldIndexed(0) { index, acc, yang -> if (yang) acc or (1 shl index) else acc }
}
