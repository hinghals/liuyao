# 六爻 Demo v0.1 开发计划（TDD 版）：摇与记录

> 范围不变：**把"摇"变成一条可回放、可校验、可交给物理核的输入轨迹。**
> 方法改为测试先行：先写失败的测试，再写刚好通过的生产代码，再重构。
> 验收标准 A1–A8 每一条都必须能追到至少一个测试。

---

## 1. 目标

一句话：**按住摇、松手存、随时回放，且回放逐位一致。**

这条链路是地基。轨迹不可信，物理核再准也没意义；轨迹可信，物理核可以换、
可以重写、可以慢慢调。

## 2. 范围

**做**：原始采集（最高速率、`event.timestamp`）、开始/松手、**松手后自动再录 2 s 静置尾巴**、
二进制落盘、摘要统计、列表、回放、SHA-256 校验、杀进程不丢。

**不做**：物理、读面、六爻映射、六投会话、标定、统计、云同步。

**桩**：`StubSolver`（轨迹哈希 → 假结果），只用来打通"轨迹 → 结果记录"这段管道，
验收不依赖它的取值。

## 2.5 技术栈

| 项 | 选择 | 理由 |
|---|---|---|
| 语言 | Kotlin 2.5.0 | 与后续 JNI 核对接 |
| 构建 | Gradle 9.9.3（系统安装，无 wrapper） | 离线可用，已验证 |
| Android Gradle Plugin | 9.5.3 | 9.x 起内置 Kotlin；≥9.1 要求 Gradle ≥9.3.1，8.x 在 Gradle 9.9.3 下崩溃 |
| compileSdk / targetSdk | 37 | 本机只装 `android-37.0`；Compose BOM 2026.09.00 是兼容上限 |
| 字节码目标 | JVM 17（major 61） | d8 只接受到 major 69；core 要被 app 复用，不能用 JDK 27 的字节码 |
| UI | Jetpack Compose | 单屏 + 列表，状态驱动好测 |
| minSdk | 26 | 传感器 API 稳定 |
| 测试 | JVM：JUnit 5 (Jupiter)；UI：Compose `ui-test-junit4`（JUnit4 runner） | 不引断言库 |
| 存储 | app 内部 `filesDir` | 免权限、免 SAF |
| 序列化 | 手写二进制 | 格式要进 Θ，不能用会变的库 |
| 哈希 | `MessageDigest("SHA-256")` | 标准库 |
| 权限 | 无 | 不联网、不读外部存储 |

第三方依赖：**零**。物理核进 v0.2 时再评估 JNI。

## 3. TDD 约定

1. **没有失败的测试，不写生产代码。** 每个任务从"红灯清单"开始。
2. **测试即规格。** 一条验收标准 → 至少一个测试；测试名用中文描述行为，
   不用 `test1`、`testEncode2`。
3. **红要红得对。** 新测试必须先因为"功能不存在"而失败，不能因为拼写错误、
   依赖缺失而失败。
4. **最小实现。** 一次只让一个测试变绿；不为想象的未来加参数。
5. **重构只在绿的时候做**，且重构后全绿。
6. **不特判。** 为了让测试过而写 `if (testMode)` 视为失败。
7. **覆盖率不是指标。** 行为覆盖才是；一个分支没测到，要么补测，要么删掉。
8. **测试要快。** 纯 JVM 测试总时长 < 5 s；慢测试进单独的 tag。

**每个任务的完成定义（DoD）**：

- 测试清单全部点亮；
- 全量测试绿；
- 无 TODO、无注释掉的代码；
- 测试能在改坏实现时失败（手工做一次"变异检查"）。

## 4. 可测试性设计（编码前先定）

TDD 的前提是能注入。三个注入点：

```kotlin
interface SensorSource {
    fun start(onSample: (Sample) -> Unit)
    fun stop()
    val accelRange: Float      // maximumRange
    val gyroRange: Float
    val requestedPeriodUs: Long
}

interface TimeSource { fun nowNs(): Long }        // 只用于 t0 的墙钟参考

class TraceStore(private val dir: File)           // 测试注入临时目录
```

| 组件 | 生产实现 | 测试替身 |
|---|---|---|
| SensorSource | `SensorManagerSource`（包 SensorManager） | `ScriptedSensorSource`（脚本化样本） |
| TimeSource | `SystemTimeSource` | `FixedTimeSource` |
| TraceStore | 真实目录 | `TemporaryFolder` |
| Solver | 未来的物理核 | `StubSolver` |

**纯核心**：`Trace`、`TraceCodec`、`ShakeStats`、`Hash` 不依赖 Android，
全部在 `src/test` 的 JVM 上跑。Android 只出现在三个适配器里：
`SensorManagerSource`、`FilesDir`、Activity/Compose。

这条边界如果守不住，TDD 会退化成"手测驱动"。

## 5. 测试清单（按红灯顺序）

编号即实现顺序。每个编号先写测试，再写实现。

### M0 数据与编码（纯 JVM）

| # | 测试 | 断言 |
|---|---|---|
| 1 | 空轨迹往返 | `decode(encode(t)) == t` |
| 2 | 多样本往返 | 两条流各 100 条，逐字段相等 |
| 3 | 魔数错误 | 抛 `TraceFormatException`，不静默 |
| 4 | 截断文件 | 抛异常，不返回半条轨迹 |
| 5 | 时间戳保序 | `t_us` 严格递增被原样保留 |
| 6 | 哈希已知向量 | 固定字节 → 固定 SHA-256 十六进制 |
| 7 | 版本不匹配 | 抛异常，提示版本号 |

### M1 统计（纯 JVM）

| # | 测试 | 断言 |
|---|---|---|
| 8 | 缺口计数 | 中位数间隔的 5 倍 → 计 1 个缺口 |
| 9 | 饱和检测 | `0.98 × range` 触发；`0.9 × range` 不触发 |
| 10 | 峰值 | `maxF`、`maxW` 取绝对值最大 |
| 11 | 单样本边界 | 时长 0、缺口 0、不除零 |
| 12 | 时间戳回退 | 计数 +1，不抛异常 |

### M2 存储与管道（临时目录）

| # | 测试 | 断言 |
|---|---|---|
| 13 | 存-列-取 | 取出的轨迹与存入相等 |
| 14 | 校验通过 | `verify(id) == true` |
| 15 | 篡改检测 | 改一个字节 → `verify == false` |
| 16 | manifest 损坏 | 删掉/写坏 → 扫目录重建，不崩 |
| 16b | 空目录 | `list()` 返回空表，不顺手建目录 |
| 17 | 原子写 | 写完无 `.tmp` 残留；写入中途抛异常时，旧文件不变、不留半文件 |
| 18 | 并发保存 | 10 线程同时存 → manifest 不丢条目 |
| 19 | 结果记录 | 桩结果写入后能读回，字段完整 |

### M3 采集器（假传感器）

| # | 测试 | 断言 |
|---|---|---|
| 20 | 样本数 | 喂 100 条 → 轨迹 100 条 |
| 21 | 双流独立 | 加速度 100、陀螺 80 → 各自计数正确 |
| 22 | 缓冲上限 | 超过容量 → `TRUNCATED`，不越界、不覆盖 |
| 23 | 幂等 | 连续 `start` 两次、`stop` 两次不崩 |
| 24 | 回退丢弃 | 乱序样本被丢弃并计数 |
| 24b | 松手后尾巴 | `stop()` 后继续录 2 s；`shake_end_us` 等于松手时刻；尾段样本 `t_us > shake_end_us` |
| 24c | 断流兜底 | 尾巴录到一半传感器不再来样本 → `forceFinish(nowNs)` 到点收尾，已收样本一条不丢；提前调用不生效 |

### M4 UI（状态测试 + 接线冒烟）

状态层是纯 Kotlin（`:core` 的 `ui/`），Compose 只做 `render(state)`，不藏逻辑。
#25–#28 断言状态迁移；两条 Robolectric 冒烟只断言"状态到文案"的接线，不测业务。

| # | 测试 | 断言 |
|---|---|---|
| 25 | 按下进入录制 | `phase == RECORDING`；`elapsedUs` 随样本增长；连按不重置 |
| 26 | 松手保存并跳摘要 | 端到端：落盘 1 条、摘要非空、桩结果已写入、收尾后传感器已停 |
| 26b | 断流兜底 | 样本断了，`finishDue` 到点才收尾，且已收样本一条不丢 |
| 27 | 列表回放校验 | `verify` 后该行 `verified == true`；未校验时是 `null` 而不是 `false` |
| 28 | 空列表 | 无行、无摘要；乱调（没按就松手、未知 id）不崩 |
| 28b | 接线：空列表引导 | **未做**：Robolectric 在 SDK 37 上跑不通 Compose 测试（§11），并入 M5 真机首验 |
| 28c | 接线：按住 / 松手 | **未做**：同上 |

### M5 硬件手测（无法自动化）

A1、A5、A6、A7（见 §6）。A8 已改为单测覆盖，不再手测。

## 6. 验收标准与自动化映射

| # | 动作 | 通过条件 | 自动化 |
|---|---|---|---|
| A1 | 连摇 3 次约 3 s | 3 条轨迹（含 2 s 静置尾巴）落盘 | 手测 |
| A2 | 样本数与时间戳 | ≥ 0.85 × (1e6/minDelay) × 时长；严格递增；无 NaN | **#20–#24** |
| A3 | 回放 | 哈希一致 | **#13–#15** |
| A4 | 杀进程重开 | 仍在且能验 | 手测 + #16 |
| A5 | 连录 30 s | 不 OOM、不 ANR | 手测 |
| A6 | 旋转屏幕 | 不丢当前轨迹 | 手测（锁竖屏） |
| A7 | 剧烈摇动 | SATURATION 出现并计入摘要 | **#9** + 手测 |
| A8 | 息屏断流 | 缺口计数 > 0 并标黄 | **#8（缺口计数）**；手测不可行——采集期 `FLAG_KEEP_SCREEN_ON`，屏幕不会自动息屏，且锁屏会取消触摸提前进 TAIL |

## 7. 数据格式

**两条独立流**，不强行配对——采样率、相位不同，配对要重采样，引入误差。

```
magic        "LYTR"        4 B
version      u16           2 B
flags        u16           2 B      bit0 = 有饱和
t0_ns        i64           8 B
accel_n      u32           4 B
gyro_n       u32           4 B
shake_end_us u32           4 B      松手时刻（相对 t0 的微秒）；尾段样本 t_us > 它
accel: accel_n × { t_us u32, x f32, y f32, z f32 }   16 B
gyro : gyro_n  × { t_us u32, x f32, y f32, z f32 }   16 B
```

- `t_us` 是相对 `t0_ns` 的微秒偏移。**不要用 u32 纳秒**——上限 4.29 s，
  稍长的摇动就溢出（可编程规范 §10.1 原稿有此错，已修正）。
- `shake_end_us` 是 v0.2 停时计算的起点（§6.1 的 `n_shake`）。没有它，
  物理核会把"摇动前的静止"误判为停稳。
- 400 Hz × 5 s × 2 流 ≈ 64 KB。

manifest 存 id、文件、哈希、`t0_ns`、量程、摘要、结果。**不用 `org.json`**：
`core` 是纯 JVM 模块，`org.json` 只随 `android.jar` 提供，引它要么加第三方
依赖、要么把存储层挪进 Android 模块，两条都破坏 §4 的边界。改为手写 JSON 子集
（`trace/Json.kt`，严格要求解析，坏一个字节就当清单不存在并重建）。

`t0_ns` 必须写成整数字面量，不能先转 double——1.7e18 > 2^53，精度会丢。

## 8. 架构

```
app/src/main/java/…/
  MainActivity.kt
  ui/CaptureScreen.kt        按住摇 + 能量条
  ui/TraceListScreen.kt      列表 + 校验 + 摘要
  capture/SensorSource.kt    接口
  capture/SensorManagerSource.kt
  capture/SensorRecorder.kt  纯逻辑：缓冲、去重、截断
  capture/ShakeStats.kt      纯函数
  trace/Trace.kt             纯数据
  trace/TraceCodec.kt        纯编解码
  trace/TraceStore.kt        目录 + manifest + 哈希
  solver/StubSolver.kt       桩
  util/Hash.kt

app/src/test/…               M0–M3（JVM）
app/src/androidTest/…        M4（Compose）
```

`SensorRecorder` 只依赖 `SensorSource` 接口，所以能在 JVM 上测。

## 9. 实现要点（测试会逼出来的细节）

- **时间戳**：只用 `event.timestamp`；单流内非递增丢弃并计数。
- **状态机**：`IDLE → RECORDING → TAIL(2 s) → DONE`。`stop()` 只做
  `RECORDING → TAIL` 的转移；在 `TAIL` 里再按一次无效（幂等）。
  `TAIL → DONE` 由样本推动（越过 `shakeEnd + 2 s`）；传感器断流时
  （息屏，A8）由 UI 的定时器调 `forceFinish(nowNs)` 兜底。
- **缺口**：3 × 中位数间隔；计数不修补。
- **缓冲**：预分配 60 s × 400 Hz；超限置 `TRUNCATED`，不覆盖。
- **饱和**：`0.98 × maximumRange` 计数；不裁剪。
- **坐标系**：v0.1 原样记录。**量程已进 manifest**（`ranges.accel` / `ranges.gyro`，
  饱和阈值靠它复算，测试 #19b）；`displayRotation` 仍未存，留 v0.2。
- **写入**：临时文件 → `fsync` → `rename`；哈希在 rename 之后算。
- **常亮**：采集期间 `FLAG_KEEP_SCREEN_ON`。
- **锁竖屏**：demo 阶段最省事，避免配置变更丢状态。

## 10. TDD 排期

| 阶段 | 内容 | 估时 |
|---|---|---|
| M0 | 编码 7 个测试 + 实现 | 0.75 d |
| M1 | 统计 5 个测试 + 实现 | 0.5 d |
| M2 | 存储/管道 7 个测试 + 实现 | 1.25 d |
| M3 | 采集器 6 个测试 + 实现（含尾巴） | 1.25 d |
| M4 | UI 4 个测试 + 实现 | 1.0 d |
| M5 | 真机验收 A1–A8 + 修 | 1.0 d |
| — | 缓冲（含变异检查） | 0.5 d |
| | **合计** | **≈6.25 d** |

比非 TDD 版多约 0.75 天，换来的是：回归可自动跑、改坏实现会立刻红、
v0.2 接物理核时不用重测采集层。

**关键路径**：M0 → M2 → M3 → M4。M1 可与 M0 并行。

## 11. 风险与对策

| 风险 | 表现 | 对策 |
|---|---|---|
| 硬件行为无法自动化 | 真机丢包、断流 | 适配器隔离 + 手测清单；真机样本回放做回归 |
| 假传感器与真机不符 | 测试全绿但真机坏 | 用真机录的轨迹做 `ScriptedSensorSource` 的夹具 |
| UI 测试脆弱 | 改文案就红 | 只断言状态与语义，不断言像素 |
| UI 接线没被覆盖 | 状态层全绿但界面接错（文案绑错、点击没连上） | 实测 Robolectric 4.18.1 在 SDK 37 下炸在 `InputManager.getInstance()`；降 SDK 每档要拉 100 MB、一轮 7 分钟。改由 M5 真机首验兜底，代价是接线错只能到真机才发现 |
| 模拟器跑不起来 | 无 cmdline-tools / 虚拟化未开 | 不依赖模拟器：状态层纯 JVM，接线用 Robolectric |
| 测试变慢 | 每次改都等 | 纯 JVM 测试 < 5 s；慢测试打 tag |
| 为测试而特判 | 生产代码出现分支 | DoD 里的变异检查；review 时专查 |
| manifest 并发 | 丢条目 | 单线程队列 + 原子写，测试 #18 覆盖 |
| **工程路径含中文** | Gradle 测试 worker `ClassNotFoundException`（class 文件存在） | **工程放纯 ASCII 路径**；文档可留中文目录 |
| wrapper 下载失败 | services.gradle.org 不可达 | 用系统 Gradle + 本地已缓存的发行版 |

## 12. 交付物

1. APK（debug）；
2. 源码 + **测试源码**；
3. 3 条真机样例轨迹 + manifest；
4. 验收报告：A1–A8 实测数字（速率、样本数、缺口、峰值、哈希）；
5. 测试报告：29 个测试的通过情况 + 一次变异检查记录。

## 13. 下一步（v0.2）

采集层被测试锁住之后，接物理核：

- 盒子 + 三枚圆柱、PGS + CFM、连续恢复（可编程规范 §5）；
- 停时从 `shakeEndIndex` 起算（§6.1）；
- 读面：繁阴简阳，`simpleSideSign`（§6.2）；
- 双哈希：轨迹哈希 + 物理轨迹摘要。

v0.2 同样测试先行：**物理核的第一批测试用 v0.1 的真机轨迹当夹具**，
这样"回放一致"从第一天就是可测的。
