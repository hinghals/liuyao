# 六爻 Demo v0.1 验收报告（A1–A8）

> 验收对象：`app-debug.apk`（`com.liuyao.demo`，versionName 0.1）
> 日期：2026-12-10

## 1. 环境

| 项 | 值 |
|---|---|
| 设备 | PMX110（`3B169F01ABA00000`） |
| Android | 17 / SDK 37（与 compileSdk 一致） |
| ABI | arm64-v8a |
| 加速度计 / 陀螺 | `icm456xy`，minRate 5 Hz，**maxRate 400 Hz**（`minDelay` = 2500 μs）；量程 **±78.45 m/s²（8 g）** / **±34.91 rad/s（2000 °/s）** |
| 屏幕 | 1272 × 2772，density 560 |

## 2. 结果总表

| # | 动作 | 通过条件 | 结果 | 实测 |
|---|---|---|---|---|
| A1 | 连摇 3 次约 3 s | 3 条轨迹（含 2 s 静置尾巴）落盘 | **PASS** | 5 条（3 次 3 s + 1 次 6 s + 1 次 30 s）；每条 1978–1980 条/流，时长 4.976–4.981 s，文件 63,324–63,356 B |
| A2 | 样本数与时间戳 | ≥ 0.85 × 400 Hz；严格递增；无 NaN | **PASS** | **397.4 Hz**（门槛 340 Hz，达 99.4%）；回退 0；NaN 0；逐条严格递增 |
| A3 | 回放 | 哈希一致 | **PASS** | 5/5 的 SHA-256 与 manifest 一致；界面点"校验"显示 `校验通过 ✓` |
| A4 | 杀进程重开 | 仍在且能验 | **PASS** | `am force-stop` 后重开，5 条仍在，校验照常可用 |
| A5 | 连录 30 s | 不 OOM、不 ANR | **PASS** | 每流 12,709 条，31.98 s，文件 406,716 B；PSS 119 → 136 MB（+17 MB）；无 ANR / OOM / 崩溃 |
| A6 | 旋转屏幕 | 不丢当前轨迹 | **PASS** | 录制中强制 `user_rotation=1`：Activity **未重建**（pid 不变），8 s 轨迹照常落盘（每流 3,176 条） |
| A7 | 剧烈摇动 | SATURATION 出现并计入摘要 | **PASS** | 用力甩一次：峰值 **84.69 m/s²（8.64 g）** > 阈值 76.88，角速度 13.68 rad/s；manifest `saturated=true`，界面显示"检测到饱和（量程打满）" |
| A8 | 息屏断流 | 缺口计数 > 0 并标黄 | **已知限制** | 采集期常亮 ⇒ 屏幕不会自动息屏；锁屏会取消合成触摸、提前进 TAIL。缺口逻辑由单测 **#8** 覆盖，已从手测清单移除（见 §4） |

## 3. 发现并修复的缺陷

### D1（阻断级）缺 `HIGH_SAMPLING_RATE_SENSORS` 权限，按下即崩

复现：装上首版 APK，按住"按住摇动"区域，进程立即退出。

```
java.lang.SecurityException: To use the sampling rate of 0 microseconds,
app needs to declare the normal permission HIGH_SAMPLING_RATE_SENSORS.
    at android.hardware.SensorManager.registerListener(SensorManager.java:887)
    at com.liuyao.demo.capture.SensorManagerSource.start(SensorManagerManagerSource.kt:53)
```

原因：`SENSOR_DELAY_FASTEST` 是 0 μs，Android 12 起要求声明该普通权限
（安装即授予，无运行时弹窗）。A2 要求 ≥0.85 × 最高速率，只能用最快档，权限不可省。

修复：`AndroidManifest.xml` 增 `<uses-permission android:name="android.permission.HIGH_SAMPLING_RATE_SENSORS" />`，
重装后已验证授予（`dumpsys package` 可见），A1–A6 全部通过。

**这是纯 JVM 测试抓不到的问题**：单元测试用的是 `ScriptedSensorSource`，
不经过真实 `SensorManager`，权限与系统行为只会在真机上暴露。

### D2（格式不一致）饱和没写进 `.lytr` 的 flags bit0

现象：A7 那条饱和轨迹，manifest 里 `saturated: true`，但拉回来的文件 `flags = 0`。

```
文件 flags = 0（bit0=饱和应为 1）
manifest saturated = True
结论: 不一致 —— 文件里没置饱和位
```

原因：饱和要拿量程（`maximumRange`）才判得了，而 `Trace` 是采集器构造的，
那时还没有量程；控制器算完 `ShakeStats` 却只把它写进了 manifest，没回写 flags。
§7 明确写了 `bit0 = 有饱和`，所以这是格式违约。

修复：`Trace.withFlags(extra)`，`finalize` 里若 `stats.saturated` 就先补 bit0 再落盘
（补位会改变文件内容，内容寻址的 id 也跟着变，这是期望行为）。新增测试 **#26c**：
饱和时文件 flags 与 manifest 必须同时为真。

注意：**修复前落盘的样本仍是 `flags = 0`**（包括 cf907ec1），无法追溯，只能重录。

修复后真机复验（第三次甩动，新录一条）：

```
峰值 98.02 m/s² (9.99 g)，manifest saturated=True
文件 flags = 1 (0001)      bit0 饱和 = True，bit1 截断 = False
长度 89,020 字节 = 28 + (2777+2777)×16，精确吻合
SHA-256 与 manifest 匹配
```

D2 关闭。

## 4. A8 为什么验不了：与"采集期间常亮"互斥

§9 规定采集期间 `FLAG_KEEP_SCREEN_ON`（已实现）。这条规则一旦生效，
**采集时屏幕不会自动息屏**，A8 描述的"息屏断流"在正常采集路径上不会发生。

而且即便手动锁屏，行为也已被设计吃掉：锁屏会取消合成触摸 → `pressUp()` → 进 TAIL →
2.2 s 的 `finishDue` 兜底先收尾，等不到"息屏后恢复"的样本，因此也产生不了缺口。

结论：缺口计数逻辑由单测 **#8（缺口计数）** 覆盖；真机上要复现 A8，
得让样本在一次活跃录制中途断掉再恢复（例如传感器 HAL 卡住），这需要改代码注入故障，
不属于 v0.1 手测范围。**建议把 A8 改成"由单测覆盖 + 已知限制"，不再列入手测。**

## 5. 附带提供的数字（计划 §12 要求）

- 轨迹大小：`28 + (accel_n + gyro_n) × 16` 字节，实测全部精确吻合
  （1980+1978 → 63,356 B；12,709×2 → 406,716 B）。
- `shake_end_us`：按住 3 s 时为 2,982 ms，比松手晚 18 ms——正是"最后一条已接受样本"
  与松手时刻之间的差，与 M3 的取舍一致。
- 尾巴：794 条 ≈ 1,998 ms（理论 800 条，差 6 条与整段 397.4 Hz 的丢帧一致）。
- 静止时 `max_f ≈ 9.8`（重力），`max_w ≈ 0.003`（几乎不动），`saturated=false`——符合预期。

## 5.1 量程入库（验收后补做）

§9 要求"存下量程"，但 §7 的二进制格式里没有这个字段。验收后按"加进 manifest、不动二进制版本"
的方案补上：`StoredTrace.ranges`（`accel` / `gyro`），未指定时为 `null`。

真机确认（新录一条后）：

```json
"ranges": { "accel": 78.453606, "gyro": 34.9063 }
```

旧条目读回为 `null`——manifest 加字段是向后兼容的（`JsonValue.Obj.optionalNullable`），
7 条真机夹具正是靠这条兼容性继续可解析（测试 #29）。

## 6. 复现方式（无需手工点屏）

```powershell
# 长按 = 同点 swipe（duration 即按住时长）
adb shell input swipe 636 644 636 644 3000

# 看界面状态（Compose 的语义会进无障碍树）
adb shell uiautomator dump /sdcard/ui.xml; adb pull /sdcard/ui.xml

# 读落盘数据
adb shell run-as com.liuyao.demo cat files/traces/manifest.json
adb exec-out run-as com.liuyao.demo cat files/traces/<id>.lytr > <id>.lytr
```

## 7. 结论

A1–A7 通过；A8 判定为设计冲突、由单测覆盖。

v0.1 的"摇 → 存 → 回放 → 校验"在真机上成立。真机阶段抓到两个缺陷（D1 崩溃、D2 格式违约），
两个都是纯 JVM 测试抓不到的——D1 在真实 `SensorManager`，D2 在"量程只有适配器知道"这条边界上。
