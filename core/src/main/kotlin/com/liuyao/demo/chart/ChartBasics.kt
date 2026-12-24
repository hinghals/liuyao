package com.liuyao.demo.chart

/** 五行及其生克关系。 */
enum class Element(val label: String) {
    WOOD("木"),
    FIRE("火"),
    EARTH("土"),
    METAL("金"),
    WATER("水"),
    ;

    fun generates(): Element = when (this) {
        WOOD -> FIRE
        FIRE -> EARTH
        EARTH -> METAL
        METAL -> WATER
        WATER -> WOOD
    }

    fun controls(): Element = when (this) {
        WOOD -> EARTH
        EARTH -> WATER
        WATER -> FIRE
        FIRE -> METAL
        METAL -> WOOD
    }

    /** 以 [me] 为“我”，判断当前五行所代表的六亲。 */
    fun relativeFrom(me: Element): SixRelative = when {
        this == me -> SixRelative.SIBLING
        me.generates() == this -> SixRelative.CHILD
        me.controls() == this -> SixRelative.WEALTH
        this.generates() == me -> SixRelative.PARENT
        else -> SixRelative.OFFICER
    }
}

enum class SixRelative(val label: String, val shortLabel: String) {
    PARENT("父母", "父"),
    SIBLING("兄弟", "兄"),
    CHILD("子孙", "孙"),
    WEALTH("妻财", "财"),
    OFFICER("官鬼", "官"),
}

/** 卦的特殊称谓；没有这四种属性时不作标注。 */
enum class HexagramNature(val label: String) {
    SIX_CLASH("六冲"),
    SIX_HARMONY("六合"),
    WANDERING_SOUL("游魂"),
    RETURNING_SOUL("归魂"),
}

/** 六神按初爻到上爻的固定顺序循环。 */
enum class SixSpirit(val label: String) {
    AZURE_DRAGON("青龙"),
    VERMILION_BIRD("朱雀"),
    HOOK("勾陈"),
    SNAKE("螣蛇"),
    WHITE_TIGER("白虎"),
    BLACK_TORTOISE("玄武"),
}

enum class HeavenlyStem(val label: String) {
    JIA("甲"),
    YI("乙"),
    BING("丙"),
    DING("丁"),
    WU("戊"),
    JI("己"),
    GENG("庚"),
    XIN("辛"),
    REN("壬"),
    GUI("癸"),
}

enum class EarthlyBranch(val label: String, val element: Element) {
    ZI("子", Element.WATER),
    CHOU("丑", Element.EARTH),
    YIN("寅", Element.WOOD),
    MAO("卯", Element.WOOD),
    CHEN("辰", Element.EARTH),
    SI("巳", Element.FIRE),
    WU("午", Element.FIRE),
    WEI("未", Element.EARTH),
    SHEN("申", Element.METAL),
    YOU("酉", Element.METAL),
    XU("戌", Element.EARTH),
    HAI("亥", Element.WATER),
}

/** 一柱干支。 */
data class Pillar(val stem: HeavenlyStem, val branch: EarthlyBranch) {
    val label: String get() = "${stem.label}${branch.label}"
}

data class FourPillars(
    val year: Pillar,
    val month: Pillar,
    val day: Pillar,
    val hour: Pillar,
)
