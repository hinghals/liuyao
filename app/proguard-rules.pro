# v0.2.0：release 开启 R8。规则只保留"反射入口"，不阻止代码/资源裁剪。

# ViewModel 由 AndroidViewModelFactory 反射实例化
-keep class com.liuyao.demo.CaptureViewModel {
    <init>(android.app.Application);
}

# 保留 Activity 名称，便于 adb / 崩溃栈定位（manifest 已引用，这里只是可读性）
-keepnames class com.liuyao.demo.MainActivity
