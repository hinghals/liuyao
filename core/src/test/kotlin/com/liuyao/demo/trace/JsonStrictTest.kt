package com.liuyao.demo.trace

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** 手写解析器也遵守 JSON 的数字与 \u 转义语法；畸形 manifest 应走缓存重建而不是被接受。 */
class JsonStrictTest {

    @Test
    fun `前导零数字与带符号的 unicode 转义被拒绝`() {
        assertThrows<ManifestFormatException> { Json.parse("01") }
        assertThrows<ManifestFormatException> { Json.parse("-00") }
        assertThrows<ManifestFormatException> { Json.parse("\"\\u-001\"") }
        assertThrows<ManifestFormatException> { Json.parse("\"\\u+041\"") }
        assertEquals(JsonValue.Num("0.5"), Json.parse("0.5"))
        assertEquals(JsonValue.Str("A"), Json.parse("\"\\u0041\""))
    }
}
