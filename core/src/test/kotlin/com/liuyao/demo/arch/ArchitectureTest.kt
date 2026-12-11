package com.liuyao.demo.arch

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * 架构守门测试（fitness function）。
 *
 * 为什么要有：靠人自律的分层三个月就烂。这些断言把"依赖方向"变成 CI 的一部分，
 * 谁把 `File` 或 JSON 助手引进领域层，谁就先把测试修绿。
 *
 * 规则：
 * 1. `core` 不依赖 Android；
 * 2. `physics`（领域）不碰文件系统；
 * 3. `physics` 不依赖 `trace` 包的 internal JSON 助手（跨包穿墙）；
 * 4. `ui` 不依赖 `physics`（界面只吃状态）；
 * 5. `session` 既不碰文件也不碰 Android。
 */
class ArchitectureTest {

    private val coreRoot = File("src/main/kotlin")
    private val appRoot = File("../app/src/main/java")

    /** 41 所有规则一次跑完，失败信息里带文件名与行号 */
    @Test
    fun `A1 分层依赖方向不得反转`() {
        val violations = ArrayList<String>()

        rules.forEach { (name, rule) ->
            coreFiles().forEach { file ->
                val path = file.invariantSeparatorsPath
                if (!rule.appliesTo(path)) return@forEach
                file.readLines().forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("import ") && !trimmed.startsWith("package ")) return@forEachIndexed
                    if (rule.banned.any { trimmed.contains(it) }) {
                        violations += "$name: ${file.name}:${index + 1} → $trimmed"
                    }
                }
            }
        }

        assertTrue(
            violations.isEmpty(),
            "依赖方向被打破：\n" + violations.joinToString("\n"),
        )
    }

    /** 42 领域层不得出现 IO 具体类型 */
    @Test
    fun `A2 领域层不出现文件系统类型`() {
        val hits = coreFiles()
            .filter { it.invariantSeparatorsPath.contains("/physics/") }
            .flatMap { f ->
                f.readLines().withIndex()
                    .filter { (_, l) -> l.contains("java.io.File") || l.contains("java.nio.file") }
                    .map { (i, l) -> "${f.name}:${i + 1} → ${l.trim()}" }
            }
        assertTrue(hits.isEmpty(), "physics 里出现了文件系统类型：\n" + hits.joinToString("\n"))
    }

    /** 43 源码文件不得超过 400 行（core + app 都扫，超过就该拆） */
    @Test
    fun `A3 单文件不超过 400 行`() {
        val tooBig = allFiles()
            .map { it to it.readLines().size }
            .filter { (_, lines) -> lines > 400 }
            .map { (f, lines) -> "${f.invariantSeparatorsPath}: $lines 行" }
        assertTrue(tooBig.isEmpty(), "文件过大，应该拆分：\n" + tooBig.joinToString("\n"))
    }

    // ---------------------------------------------------------------- 规则

    private class Rule(val appliesTo: (String) -> Boolean, val banned: List<String>)

    private val rules: List<Pair<String, Rule>> = listOf(
        "R1 core 不得依赖 Android" to Rule(
            appliesTo = { true },
            banned = listOf("import android.", "import androidx."),
        ),
        "R2 physics 不得用 trace 的 internal JSON 助手" to Rule(
            appliesTo = { it.contains("/physics/") },
            banned = listOf(
                "com.liuyao.demo.trace.Json",
                "com.liuyao.demo.trace.JsonValue",
                "com.liuyao.demo.trace.jsonObj",
                "com.liuyao.demo.trace.asObject",
                "com.liuyao.demo.trace.int(",
                "com.liuyao.demo.trace.str(",
            ),
        ),
        "R3 physics 不得依赖存储实现" to Rule(
            appliesTo = { it.contains("/physics/") },
            banned = listOf(
                "com.liuyao.demo.trace.TraceStore",
                "com.liuyao.demo.trace.AtomicFile",
                "com.liuyao.demo.trace.SessionStore",
            ),
        ),
        "R4 ui 不得依赖 physics" to Rule(
            appliesTo = { it.contains("/ui/") },
            banned = listOf("import com.liuyao.demo.physics."),
        ),
        "R5 session 不得碰 IO 与 Android" to Rule(
            appliesTo = { it.contains("/session/") },
            banned = listOf("import android.", "import androidx.", "import java.io.", "import java.nio."),
        ),
    )

    private fun coreFiles(): List<File> {
        assertTrue(coreRoot.isDirectory, "找不到源码目录：${coreRoot.absolutePath}")
        return kotlinFiles(coreRoot)
    }

    private fun appFiles(): List<File> {
        assertTrue(appRoot.isDirectory, "找不到 app 源码目录：${appRoot.absolutePath}")
        return kotlinFiles(appRoot)
    }

    private fun allFiles(): List<File> = coreFiles() + appFiles()

    private fun kotlinFiles(root: File): List<File> =
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
}
