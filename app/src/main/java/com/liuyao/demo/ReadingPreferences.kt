package com.liuyao.demo

import android.content.Context
import com.liuyao.demo.reading.ReadingSnapshot
import com.liuyao.demo.reading.ReadingSnapshotCodec
import com.liuyao.demo.reading.ReadingSnapshotRepository

/** 只保留当前一页的可恢复输入；不保存历史排盘。 */
class ReadingPreferences(context: Context) : ReadingSnapshotRepository {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): ReadingSnapshot? =
        prefs.getString(KEY, null)?.let(ReadingSnapshotCodec::decode)

    override fun save(snapshot: ReadingSnapshot) {
        prefs.edit().putString(KEY, ReadingSnapshotCodec.encode(snapshot)).apply()
    }

    private companion object {
        const val PREFS = "liuyao_reading"
        const val KEY = "current"
    }
}
