package com.liuyao.demo.reading

/** 当前页面快照的持久化端口；Android 用 SharedPreferences 实现，测试用内存实现。 */
interface ReadingSnapshotRepository {
    fun load(): ReadingSnapshot?
    fun save(snapshot: ReadingSnapshot)
}
