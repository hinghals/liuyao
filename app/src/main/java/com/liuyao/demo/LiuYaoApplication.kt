package com.liuyao.demo

import android.app.Application
import com.liuyao.demo.bootstrap.AppGraph

/** 进程级组合根入口；页面级 ViewModel 每次由工厂按需创建。 */
class LiuYaoApplication : Application() {
    val graph: AppGraph by lazy { AppGraph(this) }
}
