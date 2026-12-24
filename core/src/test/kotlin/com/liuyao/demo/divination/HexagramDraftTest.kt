package com.liuyao.demo.divination

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class HexagramDraftTest {
    @Test
    fun `四种爻值同时决定阴阳与动静`() {
        assertEquals(6, LineValue.OLD_YIN.outcome)
        assertFalse(LineValue.OLD_YIN.isYang)
        assertTrue(LineValue.OLD_YIN.isMoving)
        assertEquals("少阳", LineValue.YOUNG_YANG.label)
        assertTrue(LineValue.YOUNG_YANG.isYang)
        assertFalse(LineValue.YOUNG_YANG.isMoving)
        assertFalse(LineValue.YOUNG_YIN.isYang)
        assertFalse(LineValue.YOUNG_YIN.isMoving)
        assertTrue(LineValue.OLD_YANG.isYang)
        assertTrue(LineValue.OLD_YANG.isMoving)
    }

    @Test
    fun `手动草稿从全空开始且必须六爻齐全`() {
        var draft = HexagramDraft()
        assertEquals(0, draft.filledCount)
        assertFalse(draft.isComplete)
        assertNull(draft.complete())
        draft = draft.withLine(0, LineValue.YOUNG_YANG)
        assertEquals(1, draft.filledCount)
        assertNull(draft.complete())
        val complete = HexagramDraft(
            List(6) { LineValue.YOUNG_YANG },
        )
        assertTrue(complete.isComplete)
        assertEquals(6, complete.complete()?.lines?.size)
        assertFalse(complete.clear().isComplete)
    }

    @Test
    fun `草稿和确定卦都不允许缺少或超出六爻`() {
        assertThrows<IllegalArgumentException> { HexagramDraft(List(5) { null }) }
        assertThrows<IllegalArgumentException> { HexagramValue.of(List(7) { LineValue.YOUNG_YIN }) }
        assertThrows<IllegalArgumentException> { HexagramDraft().withLine(6, LineValue.YOUNG_YANG) }
        assertThrows<IllegalArgumentException> { HexagramValue.fromOutcomes(listOf(6, 7, 8, 9, 7)) }
        assertThrows<IllegalArgumentException> { HexagramValue.fromOutcomes(listOf(6, 7, 8, 9, 7, 5)) }
    }

    @Test
    fun `变卦只翻转老阴和老阳`() {
        val hexagram = HexagramValue.of(
            listOf(
                LineValue.OLD_YIN,
                LineValue.YOUNG_YANG,
                LineValue.YOUNG_YIN,
                LineValue.OLD_YANG,
                LineValue.YOUNG_YANG,
                LineValue.YOUNG_YIN,
            ),
        )
        assertEquals(listOf(false, true, false, true, true, false), hexagram.baseBits())
        assertEquals(listOf(true, true, false, false, true, false), hexagram.changedBits())
        assertEquals(2, hexagram.movingCount)

        val still = HexagramValue.of(List(6) { LineValue.YOUNG_YIN })
        assertFalse(still.hasMoving)
        assertEquals(still.baseBits(), still.changedBits())
    }
}
