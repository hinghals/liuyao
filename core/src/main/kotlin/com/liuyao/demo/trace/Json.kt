package com.liuyao.demo.trace

/**
 * 手写的 JSON 子集读写，只服务 manifest。
 *
 * 为什么不用 `org.json`：`core` 是纯 JVM 模块，`org.json` 只随 `android.jar`
 * 提供；引第三方库会同时破坏"零依赖"和"存储层可在 `src/test` 里测"两条边界
 * （开发计划 §4）。这里只需要对象 / 数组 / 字符串 / 数字 / 布尔 / null。
 *
 * 解析是严格的：越界、缺引号、多逗号、非法转义一律抛 [ManifestFormatException]。
 * 不修补、不猜——清单是不可信的缓存，坏了就该重建（测试 #16）。
 */
internal sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue

    /** 数字保留原始字面量：`t0Ns ≈ 1.7e18 > 2^53`，先转 double 会丢精度。 */
    data class Num(val raw: String) : JsonValue

    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

internal class ManifestFormatException(message: String) : Exception(message)

internal fun jsonObj(vararg fields: Pair<String, JsonValue>): JsonValue.Obj =
    JsonValue.Obj(linkedMapOf(*fields))

// ------------------------------------------------------------------ 读取

internal fun JsonValue.asObject(where: String): JsonValue.Obj =
    this as? JsonValue.Obj ?: throw ManifestFormatException("$where 应为 JSON 对象")

internal fun JsonValue.Obj.str(key: String, where: String): String =
    (fields[key] as? JsonValue.Str)?.value
        ?: throw ManifestFormatException("$where.$key 应为字符串")

internal fun JsonValue.Obj.long(key: String, where: String): Long {
    val raw = (fields[key] as? JsonValue.Num)?.raw
        ?: throw ManifestFormatException("$where.$key 应为整数")
    return raw.toLongOrNull()
        ?: throw ManifestFormatException("$where.$key 不是整数：$raw")
}

internal fun JsonValue.Obj.int(key: String, where: String): Int =
    long(key, where).toInt()

internal fun JsonValue.Obj.float(key: String, where: String): Float {
    val raw = (fields[key] as? JsonValue.Num)?.raw
        ?: throw ManifestFormatException("$where.$key 应为数字")
    return raw.toFloatOrNull()
        ?: throw ManifestFormatException("$where.$key 不是数字：$raw")
}

internal fun JsonValue.Obj.bool(key: String, where: String): Boolean =
    (fields[key] as? JsonValue.Bool)?.value
        ?: throw ManifestFormatException("$where.$key 应为布尔")

/** 缺字段视为错误；`null` 返回 null。 */
internal fun JsonValue.Obj.nullable(key: String, where: String): JsonValue? {
    val v = fields[key] ?: throw ManifestFormatException("$where 缺字段 $key")
    return if (v is JsonValue.Null) null else v
}

/** 字段可以整条不存在（加字段之前录的老清单）：缺了当 null，不报错。 */
internal fun JsonValue.Obj.optionalNullable(key: String): JsonValue? = when (val v = fields[key]) {
    null, is JsonValue.Null -> null
    else -> v
}

// ------------------------------------------------------------------ 读写

internal object Json {

    fun write(value: JsonValue): String {
        val sb = StringBuilder()
        writeValue(sb, value, 0)
        sb.append('\n')
        return sb.toString()
    }

    private fun writeValue(sb: StringBuilder, v: JsonValue, depth: Int) {
        when (v) {
            is JsonValue.Obj -> writeObject(sb, v, depth)
            is JsonValue.Arr -> writeArray(sb, v, depth)
            is JsonValue.Str -> sb.append(quote(v.value))
            is JsonValue.Num -> sb.append(v.raw)
            is JsonValue.Bool -> sb.append(if (v.value) "true" else "false")
            JsonValue.Null -> sb.append("null")
        }
    }

    private fun writeObject(sb: StringBuilder, o: JsonValue.Obj, depth: Int) {
        if (o.fields.isEmpty()) {
            sb.append("{}")
            return
        }
        sb.append("{\n")
        val entries = o.fields.entries.toList()
        entries.forEachIndexed { index, (key, v) ->
            indent(sb, depth + 1)
            sb.append(quote(key)).append(": ")
            writeValue(sb, v, depth + 1)
            if (index != entries.lastIndex) sb.append(',')
            sb.append('\n')
        }
        indent(sb, depth)
        sb.append('}')
    }

    private fun writeArray(sb: StringBuilder, a: JsonValue.Arr, depth: Int) {
        if (a.items.isEmpty()) {
            sb.append("[]")
            return
        }
        sb.append("[\n")
        a.items.forEachIndexed { index, v ->
            indent(sb, depth + 1)
            writeValue(sb, v, depth + 1)
            if (index != a.items.lastIndex) sb.append(',')
            sb.append('\n')
        }
        indent(sb, depth)
        sb.append(']')
    }

    private fun indent(sb: StringBuilder, depth: Int) {
        repeat(depth) { sb.append("  ") }
    }

    private fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    fun parse(text: String): JsonValue = Parser(text).parseDocument()

    private class Parser(private val s: String) {
        private var i = 0

        fun parseDocument(): JsonValue {
            skipWs()
            val v = value()
            skipWs()
            if (i != s.length) fail("末尾还有多余内容")
            return v
        }

        private fun value(): JsonValue {
            if (i >= s.length) fail("内容意外结束")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> JsonValue.Str(string())
                't' -> literal("true", JsonValue.Bool(true))
                'f' -> literal("false", JsonValue.Bool(false))
                'n' -> literal("null", JsonValue.Null)
                else -> if (c == '-' || c in '0'..'9') number() else fail("非法字符 '$c'")
            }
        }

        private fun obj(): JsonValue.Obj {
            expect('{')
            val fields = LinkedHashMap<String, JsonValue>()
            skipWs()
            if (peek() == '}') {
                i++
                return JsonValue.Obj(fields)
            }
            while (true) {
                skipWs()
                val key = string()
                skipWs()
                expect(':')
                skipWs()
                fields[key] = value()
                skipWs()
                when (peek()) {
                    ',' -> {
                        i++
                        if (peek() == '}') fail("对象末尾不能有逗号")
                    }
                    '}' -> {
                        i++
                        return JsonValue.Obj(fields)
                    }
                    else -> fail("对象里缺 ',' 或 '}'")
                }
            }
        }

        private fun arr(): JsonValue.Arr {
            expect('[')
            val items = ArrayList<JsonValue>()
            skipWs()
            if (peek() == ']') {
                i++
                return JsonValue.Arr(items)
            }
            while (true) {
                skipWs()
                items.add(value())
                skipWs()
                when (peek()) {
                    ',' -> {
                        i++
                        if (peek() == ']') fail("数组末尾不能有逗号")
                    }
                    ']' -> {
                        i++
                        return JsonValue.Arr(items)
                    }
                    else -> fail("数组里缺 ',' 或 ']'")
                }
            }
        }

        private fun string(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("字符串没有结束引号")
                when (val c = s[i++]) {
                    '"' -> return sb.toString()
                    '\\' -> sb.append(escape())
                    else -> {
                        if (c < ' ') fail("字符串里有未转义的控制字符 U+%04X".format(c.code))
                        sb.append(c)
                    }
                }
            }
        }

        private fun escape(): Char {
            if (i >= s.length) fail("转义符后内容结束")
            return when (val c = s[i++]) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    if (i + 4 > s.length) fail("\\u 后不足 4 位十六进制")
                    val hex = s.substring(i, i + 4)
                    i += 4
                    val validHex = hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                    if (!validHex) fail("\\u 转义非法：$hex")
                    hex.toInt(16).toChar()
                }
                else -> fail("非法转义 \\$c")
            }
        }

        private fun number(): JsonValue.Num {
            val start = i
            if (peek() == '-') i++
            if (peek() == '0') {
                i++
                val next = peek()
                if (next != null && next in '0'..'9') fail("数字不能有前导零")
            } else if (!skipDigits()) {
                fail("数字缺少整数部分")
            }
            if (peek() == '.') {
                i++
                if (!skipDigits()) fail("小数点后缺少数字")
            }
            if (peek() == 'e' || peek() == 'E') {
                i++
                if (peek() == '+' || peek() == '-') i++
                if (!skipDigits()) fail("指数部分缺少数字")
            }
            return JsonValue.Num(s.substring(start, i))
        }

        private fun literal(word: String, v: JsonValue): JsonValue {
            if (!s.startsWith(word, i)) fail("期望字面量 $word")
            i += word.length
            return v
        }

        private fun skipDigits(): Boolean {
            val start = i
            while (i < s.length && s[i] in '0'..'9') i++
            return i > start
        }

        private fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++
        }

        private fun expect(c: Char) {
            if (i >= s.length || s[i] != c) fail("期望 '$c'")
            i++
        }

        private fun peek(): Char? = if (i < s.length) s[i] else null

        private fun fail(msg: String): Nothing =
            throw ManifestFormatException("manifest JSON 非法（偏移 $i）：$msg")
    }
}
