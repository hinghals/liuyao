# 真机轨迹夹具

这批文件不是造出来的，是 **PMX110（Android 17 / SDK 37）** 上用 v0.1 的 APK 真录的，
供 v0.1 回归与 v0.2 物理核的第一批测试使用（开发计划 §11「用真机录的轨迹做夹具」）。

| 项 | 值 |
|---|---|
| 设备 | PMX110（`ro.product.model`） |
| Android | 17 / SDK 37 |
| 加速度计 | `icm456xy`，maxRate 400 Hz，量程 ±78.45 m/s²（8 g） |
| 陀螺 | `icm456xy`，maxRate 400 Hz，量程 ±34.91 rad/s（2000 °/s） |
| 采样 | `SENSOR_DELAY_FASTEST`，实测 397.4 Hz |

## 每条是什么

| 文件 | 时长 | 用途 |
|---|---|---|
| `972024a5…` `a6479e53…` `46edc554…` | ≈5.0 s | A1：三次 3 s 按住（各自独立的一次摇动） |
| `216f71d8…` | 8.0 s | A6：录制中强制旋转屏幕，轨迹仍完整 |
| `66a35bbd…` | 6.1 s | A7 第一次尝试：峰值 50.74（5.2 g），**未饱和** |
| `a4d7b99d…` | 7.0 s | A7 通过：峰值 98.02（9.99 g），**饱和** |
| `f2af4edc…` | 32.0 s | A5：连录 30 s，每流 12,709 条，未截断 |

## 为什么少了一条

真机上还有一条 `cf907ec1457eec49`（峰值 84.69，饱和），但它是**修复前**的 APK 录的：
`flags = 0` 而 manifest `saturated = true`，正是 D2 那个格式违约的产物。
它不能当"正确样本"入库，已排除（见验收报告 §3 的 D2）。

## 怎么用

```kotlin
val entries = Manifest.decode(resource("/fixtures/manifest.json"))
val trace = TraceCodec.decode(resource("/fixtures/${entry.file}"))
```

`manifest.json` 是设备上原样的清单（去掉被排除的那条），里面的 `sha256`、
`accel_n` 等就是当时的真值，`RealDeviceTraceTest` 会逐条核对。
