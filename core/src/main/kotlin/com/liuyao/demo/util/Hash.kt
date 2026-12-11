package com.liuyao.demo.util

import java.security.MessageDigest

/** 轨迹与记录的哈希。SHA-256，十六进制小写。 */
object Hash {

    fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)

    fun sha256Hex(bytes: ByteArray): String =
        sha256(bytes).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
