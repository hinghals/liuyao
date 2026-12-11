package com.liuyao.demo.trace

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * 原子写：写入临时文件 → fsync → rename 到 [target] → fsync 父目录。
 *
 * 契约：**rename 成功之前，[target] 的旧内容不会被改动。**
 *
 * 三个细节都是踩过的坑：
 * - 先 `fd.sync()` 再改名，否则掉电后可能出现"文件名换了、内容还是空的"；
 * - 临时文件名**带上 pid + 线程 + 序号**：固定叫 `<target>.tmp` 时，两个实例写同一个
 *   目录会互相截断（第二个 `FileOutputStream` 会清空第一个正在写的内容）；
 * - rename 之后 fsync **父目录**：只 fsync 文件只保证内容落盘，目录项可能还在缓存里，
 *   掉电后 rename 整体丢失。
 *
 * 之所以是 open：测试要注入"写到一半就崩"的替身（`TraceStoreTest` #17）。
 */
open class AtomicFile {

    open fun write(target: File, bytes: ByteArray) {
        val parent = target.parentFile ?: throw IOException("目标没有父目录：$target")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("无法创建目录：$parent")
        }
        val tmp = File(parent, uniqueTmpName(target))
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                // 某些文件系统（网络盘、跨卷）不支持原子改名，退一步仍要保证替换语义
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            syncDirectory(parent)
        } catch (t: Throwable) {
            // 只清理自己的临时文件：别人正在写的 tmp 不能删
            tmp.delete()
            throw t
        }
    }

    /**
     * 唯一临时文件名。
     *
     * **不能用 `ProcessHandle`**：Android 上没有 `java.lang.ProcessHandle`，
     * 真机上直接 `ClassNotFoundException`（这个坑是真机冒烟抓到的）。
     * 线程 id + 序号 + 随机后缀，跨进程也够唯一。
     */
    private fun uniqueTmpName(target: File): String {
        val tid = Thread.currentThread().id
        val salt = UUID.randomUUID().toString().take(8)
        return "${target.name}.$tid.${SEQ.incrementAndGet()}.$salt$TMP_SUFFIX"
    }

    /**
     * best-effort 目录 fsync：Windows 不支持对目录开通道，忽略即可；
     * 桌面 Linux / Android 上能让 rename 真正落盘。
     */
    private fun syncDirectory(dir: File) {
        try {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (_: Exception) {
            // 平台不支持就退化为"内容已 fsync"，不比之前更差
        }
    }

    companion object {
        const val TMP_SUFFIX = ".tmp"

        private val SEQ = AtomicLong(0)
    }
}
