package com.liuyao.demo

import android.os.Handler
import android.os.Looper
import com.liuyao.demo.ui.CommitExecutor
import java.util.concurrent.Executors

/**
 * 生产环境的提交线程：单线程执行落盘/统计，结果 post 回主线程。
 *
 * 用单线程而不是线程池：会话提交天然串行，单线程也把"两个 commit 同时写
 * session"这类竞争挡在结构上。线程名带上 `liuyao-commit`，卡顿时一眼能认出来。
 */
class AndroidCommitExecutor : CommitExecutor {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "liuyao-commit").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    override fun execute(block: () -> Unit) {
        executor.execute(block)
    }

    override fun post(block: () -> Unit) {
        main.post(block)
    }

    /** Activity/ViewModel 销毁：不再接新任务；已排队的提交会跑完。 */
    fun close() {
        executor.shutdown()
    }
}
