package com.liuyao.demo.arch

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * 架构守门测试（fitness function）。
 *
 * 边界不靠自觉：依赖方向、IO 隔离、组合根与文件规模都必须是 CI 的一部分。
 * 规则：
 * 1. `core` 不依赖 Android；
 * 2. `physics`（领域）不碰文件系统；
 * 3. `physics` 不依赖 `trace` 包的 internal JSON 助手（跨包穿墙）；
 * 4. `ui` 不依赖 `physics`（界面只吃状态）；
 * 5. `session` 既不碰文件也不碰 Android；
 * 6. `application` 只依赖端口，不依赖文件适配器；
 * 7. `reading` 纯 Kotlin 用例不碰 IO、Android 或存储实现；
 * 8. Android 外壳只有在 `bootstrap` 组合根里才能创建存储适配器；
 * 9. `ReadingViewModel` 不承担排盘或导航决策；
 * 10. Android ViewModel 不直接做文件或 SharedPreferences IO。
 * 11. Android 外壳不绕过用例直接调用排盘/历法内核或具体时钟、求解器。
 *
 * 检测方式是对 import/package 行做确定性扫描：零额外依赖、毫秒级、失败时给
 * 出文件与行号。它约束的是可观察的依赖方向，不替代对用例行为的功能测试。
 */
class ArchitectureTest {

    private val coreRoot = File("src/main/kotlin")
    private val appRoot = File("../app/src/main/java")

    /** A1 分层依赖方向不得反转（core 规则） */
    @Test
    fun `A1 分层依赖方向不得反转`() {
        assertNoViolations("依赖方向被打破", violations(coreFiles(), rules))
    }

    /** A2 领域层不得出现 IO 具体类型 */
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

    /** A3 源码文件不得超过 400 行（core + app 都扫，超过就该拆） */
    @Test
    fun `A3 单文件不超过 400 行`() {
        val tooBig = allFiles()
            .map { it to it.readLines().size }
            .filter { (_, lines) -> lines > 400 }
            .map { (f, lines) -> "${f.invariantSeparatorsPath}: $lines 行" }
        assertTrue(tooBig.isEmpty(), "文件过大，应该拆分：\n" + tooBig.joinToString("\n"))
    }

    /** A4 Android 外壳只通过组合根创建基础设施，ViewModel 不做 IO 或业务决策 */
    @Test
    fun `A4 Android 外壳依赖边界不得穿透`() {
        assertNoViolations("Android 外壳越过了组合根或用例边界", violations(appFiles(), appRules))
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
        "R6 application 只能依赖存储端口" to Rule(
            appliesTo = { it.contains("/application/") },
            banned = listOf(
                "com.liuyao.demo.trace.TraceStore",
                "com.liuyao.demo.trace.SessionStore",
                "com.liuyao.demo.trace.AtomicFile",
                "com.liuyao.demo.trace.Manifest",
                "com.liuyao.demo.trace.Json",
            ),
        ),
        "R7 reading 用例不得碰 IO、Android 或存储实现" to Rule(
            appliesTo = { it.contains("/reading/") },
            banned = listOf(
                "import android.",
                "import androidx.",
                "import java.io.",
                "import java.nio.",
                "com.liuyao.demo.trace.",
                "com.liuyao.demo.capture.",
            ),
        ),
    )

    private val appRules: List<Pair<String, Rule>> = listOf(
        "R8 只有 bootstrap 组合根可以创建存储适配器" to Rule(
            appliesTo = { it.contains("/app/") && !it.contains("/bootstrap/") },
            banned = listOf(
                "com.liuyao.demo.trace.TraceStore",
                "com.liuyao.demo.trace.SessionStore",
                "com.liuyao.demo.trace.AtomicFile",
                "com.liuyao.demo.trace.TraceCodec",
                "com.liuyao.demo.trace.Manifest",
            ),
        ),
        "R9 ReadingViewModel 不承担排盘或导航决策" to Rule(
            appliesTo = { it.endsWith("/ReadingViewModel.kt") },
            banned = listOf(
                "com.liuyao.demo.chart.ChartEngine",
                "com.liuyao.demo.chart.GanzhiCalendar",
                "com.liuyao.demo.chart.ChartRequest",
                "com.liuyao.demo.divination.ChartSource",
                "com.liuyao.demo.reading.ReadingSnapshot",
            ),
        ),
        "R10 ViewModel 不直接做文件或 SharedPreferences IO" to Rule(
            appliesTo = { it.endsWith("ViewModel.kt") },
            banned = listOf("java.io.", "java.nio.", "SharedPreferences", "getSharedPreferences"),
        ),
        "R11 Android 外壳不绕过用例调用领域服务或具体时钟/求解器" to Rule(
            appliesTo = { it.contains("/app/") && !it.contains("/bootstrap/") },
            banned = listOf(
                "com.liuyao.demo.chart.ChartEngine",
                "com.liuyao.demo.chart.GanzhiCalendar",
                "com.liuyao.demo.solver.StubSolver",
                "com.liuyao.demo.util.SystemTimeSource",
            ),
        ),
    )

    private fun violations(
        files: List<File>,
        rules: List<Pair<String, Rule>>,
    ): List<String> = buildList {
        rules.forEach { (name, rule) ->
            files.forEach { file ->
                val path = file.invariantSeparatorsPath
                if (!rule.appliesTo(path)) return@forEach
                file.readLines().forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("import ") && !trimmed.startsWith("package ")) return@forEachIndexed
                    if (rule.banned.any { trimmed.contains(it) }) {
                        add("$name: ${file.name}:${index + 1} → $trimmed")
                    }
                }
            }
        }
    }

    private fun assertNoViolations(title: String, violations: List<String>) {
        assertTrue(violations.isEmpty(), "$title：\n" + violations.joinToString("\n"))
    }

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
