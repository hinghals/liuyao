package com.liuyao.demo.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HashTest {

    @Test
    fun `6 SHA-256 已知向量`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Hash.sha256Hex("abc".toByteArray(Charsets.US_ASCII)),
        )
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Hash.sha256Hex(ByteArray(0)),
        )
    }
}
