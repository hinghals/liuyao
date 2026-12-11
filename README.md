# liuyao-demo

六爻摇卦 Demo v0.1 的工程。开发计划见 `../六爻/六爻Demo_v0.1_开发计划.md`。

## 为什么工程在这个目录

**工程必须放在纯 ASCII 路径。**

Windows 上路径含中文时，Gradle 测试 worker 的 classpath 编码会错乱，
表现为 `ClassNotFoundException`——而 `.class` 文件明明存在。

这不是 Gradle 版本问题：8.11.1 与 9.1.0 都复现。根因是 JVM 的
`sun.jnu.encoding`（Windows 上取自 ANSI 代码页）与 UTF-8 路径之间的转换。
文档可以放在中文目录，**代码不能**。

## 构建

当前版本：`versionCode 8 / versionName 0.2.1`；release 已开启 R8 + resource shrink（APK ≈0.89 MB）。

需要 JDK 27（`JAVA_HOME` 指向 `jdk-27.0.1.1`；`jdk-17` 也还装着，本工程用不到）。**Gradle 9.9.3 + Kotlin 2.5.0**（本机实测）。

Kotlin 2.5.0 确实支持 JVM target 27，但这里**故意不产出 27 的字节码**：core 在 v0.2
要被 app 模块复用，而 Android 的 d8（build-tools 37.0.0）实测只接受到 major 69
（Java 25），major 71 会直接报 `Unsupported class file major version 71`。

所以分工是：`jvmToolchain(27)` 决定用哪个 JDK 编译，`jvmTarget = 17` 加
`-Xjdk-release=17` 决定产出什么（顺带挡住"编译期看得见 Java 27 API、Android 上没有"的坑），
`java { sourceCompatibility/targetCompatibility = 17 }` 让 `compileJava` 与
`compileKotlin` 一致——Gradle 9 会校验这一致性，不一致直接失败。

工程带 Gradle wrapper（9.9.3）；Windows 用 `gradlew`，macOS/Linux 用 `./gradlew`：

```
gradlew :core:test                      # 快测试（约 10 s）
gradlew :core:slowTest                  # 统计测试（N=200，约 50 s）
gradlew :core:slowTest -Dstats.n=2000   # 规范要求的规模（约 13 min）
```

wrapper 的 distribution URL 是 `services.gradle.org`；如果本机网络拦截下载，回退到系统 Gradle 9.9.3 即可（命令相同，把 `gradlew` 换成 `gradle`）。

首跑约 15 s（冷启动 + 152 个测试）；守护进程热起来后 `clean test` 约 7 s。

打 APK（`app` 模块，AGP 9.5.3）：

```
gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk（约 11 MB）
```

安装到真机：`adb install -r app/build/outputs/apk/debug/app-debug.apk`。

内存配置在 `gradle.properties`：`-Xmx4096m`。用 2048m 时 R8 会把 GC 拉满，
Gradle 判定抖动后直接杀守护进程（`JVM garbage collector is thrashing`，实测撞过一次）。

## Android 侧技术栈（M4 用，均已实测）

| 项 | 值 | 坑 |
|---|---|---|
| AGP | **9.5.3** | ≥9.1 要求 Gradle ≥9.3.1；8.13.2 在 Gradle 9.9.3 下直接崩溃（`AndroidProblemReporterProvider`） |
| Kotlin | AGP 9 **内置** 2.5.0 | 9.0 起禁止再应用 `org.jetbrains.kotlin.android`，报错会直接让你删掉 |
| Compose 编译器 | `org.jetbrains.kotlin.plugin.compose` **2.5.0** | 必须显式加，AGP 不再代劳；版本要与内置 Kotlin 对齐 |
| Compose BOM | **2026.09.00** | 2026.11 / 2026.12 要求 compileSdk 37.1，本机只装了 37.0 |
| compileSdk / targetSdk | **37** | platform `android-37.0` 已装；build-tools 最高 37.0.0 |
| minSdk | 26 | 不变 |


## 应用图标

![六爻应用图标](docs/icon-preview.png)

深墨底 + 古铜钱 + 六爻：上三爻为阴（断），下三爻为阳（连），取“地天泰”。
Android 侧是 adaptive icon（背景/前景/monochrome 三层），支持 Android 13 主题图标；
预览图由 `docs/make_icon_preview.py` 生成。

## 界面重设计：月下问爻

![真机首页](docs/design/implemented-home.jpg)

- 主题：墨夜青玉 + 古金 + 朱砂印章；标题用 Noto Serif SC 子集，正文系统 sans。
- 首页：卦盘、六爻进度、朱砂“开始摇卦”；摇动中铜钱由真实模型投影。
- 卦成：玻璃卡 + 六爻从下到上点亮，只显示六爻，不显示卦名/卦辞。
- 实现：`DesignTokens.kt` / `LiuYaoTheme.kt` / `AmbientBackground` / `RitualOrb` / `YaoProgress` / `SealButton` / `ResultOverlay`。
- 字体：`res/font/noto_serif_sc.ttf`（OFL，子集约 472 KB），许可见 `docs/licenses` 与 `app/src/main/assets/licenses`。
- 完整设计规范：[DESIGN_SPEC.md](docs/design/DESIGN_SPEC.md)。

## 结构

```
core/                                 纯 JVM，不依赖 Android
  src/main/kotlin/com/liuyao/demo/
    trace/Trace.kt                    Trace / SensorStream / TraceFormatException
    trace/TraceCodec.kt               二进制编解码（严格校验）
    trace/TraceFlags.kt               flags 位定义（SATURATED / TRUNCATED）
    trace/TraceStore.kt               目录 + manifest + 原子写
    trace/StoredTrace.kt              清单条目 StoredTrace + Solution
    trace/AtomicFile.kt               tmp → fsync → rename
    trace/Manifest.kt                 manifest 编解码（字段名同计划 §7）
    trace/Json.kt                     手写 JSON 子集，零依赖
    capture/Sample.kt                 StreamKind + Sample（只带单调时间戳）
    capture/SensorSource.kt           传感器适配器的注入接口
    capture/SensorRecorder.kt         状态机 + 缓冲 + 截断 + 尾巴 + 断流兜底
    capture/ShakeStats.kt             摘要：缺口、峰值、饱和、时间戳回退
    solver/Solver.kt                  求解器接口 + StubSolver（桩）
    util/TimeSource.kt                唯一的读时钟入口
    util/Hash.kt                      SHA-256
    ui/CaptureUiState.kt              一屏状态 + 列表行
    ui/CaptureController.kt           状态层：点一下→等摇动→录→判静→等停稳→摘要→校验
    physics/Math3.kt                  Vec3 / Quat（float32）
    physics/Params.kt                 §3 参数表 + §14 八条已知差异
    physics/ParamHash.kt              paramsHash = SHA256(canonicalBytes(P))
    physics/SessionState.kt           Coin / SessionState / Branch / ThrowResult
    physics/Engine.kt                 Engine.simulate（M0：空 step + 回放摘要）
  src/test/kotlin/…                   M0–M5 + v0.2 第 1–8 步 + 架构/质量/性能/Bug 清查，共 148 个测试
  src/test/resources/fixtures/        7 条真机轨迹（854 KB）+ 原样 manifest

app/                                  Android 壳，只做装配与渲染
  src/main/java/com/liuyao/demo/
    MainActivity.kt                   装配 + 把控制器状态搬进 Compose + 两个定时器
    capture/SensorManagerSource.kt    生产适配器：包 SensorManager，主线程回调
    util/SystemTimeSource.kt          墙钟纳秒，只给 t0_ns
    ui/CaptureScreen.kt               哑层：只画 state、只发回调
```

app 里**没有业务逻辑**：按住/松手/校验都直接转给 `CaptureController`，
界面只读 `CaptureUiState`。所以 `:core` 的 32 个测试覆盖了全部行为。

## 状态

| 阶段 | 内容 | 状态 |
|---|---|---|
| M0 | 编解码 7 个测试 | 7/7 绿 |
| M1 | 统计 5 个测试 | 5/5 绿 |
| M2 | 存储（临时目录 + manifest + 原子写） | 8/8 绿 |
| M3 | 采集器（尾巴长度可配置） | 7/7 绿 |
| M4a | 状态层（开始→录→存→摘要→校验） | 5/5 绿 |
| M4b | app 模块 + Compose 哑层 | 能打出 APK；接线无自动化测试（见下） |
| M5 | 真机验收 A1–A8 | **已验收**：A1–A7 PASS；A8 为已知限制（由单测 #8 覆盖） |

## v0.2 物理核进度

按《可编程规范 v1》§15 的交付顺序走，**不跳步**（原文：“不要跳 M1”）。

| 步 | 内容 | 状态 |
|---|---|---|
| 1 | `Params` + 参数哈希 + 空 step（T-PARAMS / T-REPLAY） | **完成**（#30–#31c） |
| 2 | 单币落地：重力 + 地面接触（T-ENERGY） | **完成**（#32–#32d） |
| 3 | 加转动与摩擦（T-SYMMETRY） | **完成**（#33–#33d） |
| 4 | 三币互撞（T-MOMENTUM） | **完成**（#34–#34c） |
| 5 | 容器摇晃（§5.3b 四项惯性力） | **完成**（#35–#35d） |
| 6 | 停时 + 读面（T-STOP / T-FACE） | **完成**（#36–#36d） |
| 7 | 标定 μ、e | **决定不标定**：沿用 §3 默认值，写进 Θ 第 10 条（#37） |
| 8 | 统计（T-CONVERGE / T-CORR） | **完成**（慢测试，`gradle :core:slowTest`） |

### 规范修正 R1：推测式接触的恢复系数（改了三版）

§5.5 原文：`if (gap > 0) target = fmaxf(target, -gap/dt)`。三版实测把问题挖干净了：

| 版本 | 写法 | 实测 |
|---|---|---|
| v1（原文） | `max(bounce, -gap/dt)` | 0.48 m/s 下落、间隙 0.9 mm 时 `-gap/dt = -1.84`，`max(0,-1.84)=0` → 冲量把速度钳到 0，铜钱悬在 z=0.001637 不动，恢复系数全废 |
| v2 | `min(bounce, -gap/dt)` | 墙上反弹回到理论值；但币币正碰分离速度只有 0.36 / 1.0——间隙是极小正数时 `-gap/dt ≈ 0`，物体被"贴"在面上，恢复永不触发 |
| v3（现行） | 按"本步会不会撞上"分流 | 全部通过 |

现行规则：

```
approach·dt <  gap → target = -gap/dt        // 本步够不着，只防穿透
approach·dt >= gap → target = eEff·approach  // 本步会撞上，按恢复系数反弹
gap <= 0          → target = max(eEff·approach, β·(-gap-slop)/dt)  // 推出穿透
```

规范自己的推导也自相矛盾：它说边界处“`target = −gap/dt = vn` ⇒ `dλ = 0`”，
但 `max(0, 负数) = 0 ≠ vn`。

**代价（已知差异，未进 Θ）**：反弹发生在离面 `gap`（≤ margin = 1 mm）处，
位置上最多差 1 mm。这是离散步长的固有取舍。

### 规范缺口 R2：币币接触的几何没写

§5.4 只写了“圆柱 vs 平面”，`Contact` 里给了 `coinB` 字段、`muCC`/`eCC` 参数，
但**币币接触点怎么生成没写**。当前实现：把中轴当线段、半径 r 的胶囊近似，
取两线段最近点，距离 < 2r 即接触。

实测踩到的坑：两轴平行时最近点退化，若取端点（`s=0`）接触点会偏离质心 `h/2`，
法向冲量凭空产生力矩——两枚平放币对撞得到 `ω = 12 rad/s` 的假自转，
能量被吸进旋转、分离速度掉到 1/3。改成取中点后正确。

对薄圆片这是合理近似，但**不是圆柱-圆柱精确解**（会低估"立币被平币压住"这类边缘接触）。



### 另一个坑：盒子的坐标原点在角上

盒子内腔是 `[0,Lx]×[0,Ly]×[0,Lz]`，所以“盒子中央”是 `(Lx/2, Ly/2, …)`。
最初把铜钱放在 `(0,0,z)`，等于一半陷在 `x=0` 的墙里，Baumgarte 以 5 m/s 把它弹飞，
能量表上表现为 `+0.1 J` 的爆炸。已修正工厂方法 `threeCoinsAtRest` / `singleCoinAt`。

### 教训：Kotlin 的 `infix` 优先级低于 `+`

`c.coin.v + rotate(q, w) cross c.r` 会被解析成 `(c.coin.v + rotate(q, w)) × c.r`，
而不是 `v + (ω × r)`。角速度为零时它恒等于 0，接触点法向速度永远算成 0，
于是恢复系数失效、穿透加深、能量凭空增加——第 2 步的四个测试全部回退。
加括号后全部恢复。**物理代码里 `+` 与 `cross`/`dot` 混写时一律加括号。**

### 六个已定的设计决定（v0.2 第 7 步）

1. **摇动阶段不设上限**。用户想摇多久就多久；`maxSteps` 改成"**收尾阶段**最多再跑 3 s"。
   实际天花板来自 v0.1 的 recorder 缓冲（60 s × 400 Hz，超了置 `TRUNCATED`），是采集层的事。
2. **初态每投掷重置且随机**：位置、朝向（阴阳面）都随机，允许重叠。
   但"随机"必须可回放——种子 `= SHA-256(trace 字节 ‖ 投掷序号)`，用 `java.util.Random`
   （算法固定），种子写进 `ThrowResult`。同轨迹同序号 ⇒ 同卦；换序号 ⇒ 换初态。
   **这偏离了数学规范 §2 的"跨投掷持久化"**，已作为 Θ 第 9 条。
3. **μ、e 不标定**：沿用 §3 默认值，作为 Θ 第 10 条。统计只作冒烟，不下分布结论。
   真要标定，最小可行方案是给采集层加"记录每次摇出的卦"，攒 100+ 条后用卦分布拟合——
   需要先改 v0.1 的采集与 UI。
4. **停稳只看运动**：`|v| < epsV` 且 `|ω| < epsW` 即为停；§5.7 里"必须平躺"的条件移除，
   斜停算停，朝向不确定由读面的 `BR_EDGE` 处理（§6.2 本来就允许退化照读）。Θ 第 11 条。

5. **立着 ⇒ 整卦作废**：币停在近乎垂直（`|d| < 1e-3`，离正垂直不到 0.06°）时读不出面，
   现实里这种卦不成立，所以**清空已投的爻、从第一爻重摇**。规范 §6.2 原文是"照读 + 置 EDGE"，
   这里反过来（Θ 第 12 条），参数 `edgeVoidsSession = true` 可关。

6. **补上"推不动"与"不许凭空推"**（Θ 第 13、14 条）：
   - 静摩擦系数 = `staticFrictionRatio × μ`（μs > μk），推不动的门限比推起来之后高；
   - Baumgarte 推出速度封顶 `maxPushSpeed = 0.05 m/s`，位置修正不许凭空产生大力；
   - 面接触改用**三点流形**（0.7r、120° 分布）。单点会被侧向力和摩擦的力偶"撬"着走：
     实测 0.9× 静摩擦门限下仍位移 8.2 mm，而现实里平放币要翻倒需 `g·r/(h/2) ≈ 163 m/s²`。

Θ 现在 **18 条**（§14 的 8 条 + 上面 10 条，含方孔），`paramsHash` 因此变了；
`30d` 断言 18 条——**这是模型变了，不是把断言放松**。


### 真机夹具跑出来的结果

决定 1、2、4 落地后重跑（随机初态、摇动不封顶、停稳只看运动），当时仍是 5/7 TIMEOUT，
根因是接触抖动。补上决定 6（三点流形 + 推出限速 + 静/动摩擦）之后：

| id | 松手后步数 | 卦 | 分支 |
|---|---|---|---|
| 216f71d8 | 31 | 7 | 无 |
| 46edc554 | 31 | 6 | 无 |
| 66a35bbd | 130 | 8 | 无 |
| 972024a5 | 31 | 7 | 无 |
| a4d7b99d | 51 | 7 | 无 |
| a6479e53 | 31 | 7 | 无 |
| f2af4edc | 31 | 7 | 无 |

**TIMEOUT 0/7**，全部正常停稳（松手后 15–64 ms）。`post = 31` 意味着松手时已经静止
（计数到 `settleSteps = 32` 立即收停），这正是"尾巴段本来就是静置"的预期。

`a4d7b99d` 的卦从 9 变成 7：物理改了（三点流形 + 推出限速 + 静摩擦），结果跟着变——
**这正是为什么每次改模型都要重跑全部夹具并记录**。
## 统计结果（T-CONVERGE / T-CORR）

输入是 **7 条真机轨迹**（每条截到前 3 s，轮流喂），不是合成正弦——这样骑在真实手摇的多样性上。

```
gradle :core:slowTest                 # N=200，约 1.5 分钟
gradle :core:slowTest -Dstats.n=2000  # 规范要求的规模
```

注：下面的统计是在 **R3 修正前**跑的数，7 与 8 两列的计数需对调（理论值本来就对称，结论不变）。
要重跑：`gradle :core:slowTest -Dstats.n=2000`。

N=2000（规范要求的规模，约 13 分钟）：

```
6/7/8/9 = [266, 795, 708, 231]
频率    = [0.133, 0.398, 0.354, 0.116]
理论    = [0.125, 0.375, 0.375, 0.125]   （三枚公平铜钱 1:3:3:1）

dt=1/2048: [266, 795, 708, 231]
dt=1/4096: [273, 790, 703, 234]
chi2    = 0.144   （df=3, p=0.05 临界 7.815）
```

N=200 时是 `[21, 80, 73, 26]` = `[0.105, 0.400, 0.365, 0.130]`，`chi2 = 0.476`。
两种规模都落在 1:3:3:1 的随机涨落范围内。

两条结论：

1. **模型没有系统性偏向某一面**——N=2000 时最大偏差 0.023（8 的期望 750，观测 708），
   在 3σ 抽样波动内；
2. **步长依赖可接受**——`dt` 减半后卡方 0.144（N=2000）/ 0.476（N=200），远小于临界值 7.815。

前提要说清：这是**未标定 μ、e**（Θ 第 10 条）下的结果，只能说明"模型自洽、无结构性偏向"，
**不能说明"与真实铜钱一致"**——那需要真实卦数据（每次摇完人工记录 6/7/8/9）。

## APP 现在做什么（v0.1 + v0.2 已接通）

真机上跑通的链路：**点一下 → 等摇动 → 摇动 → 自动判静 → 等铜钱落定 → 记轨迹 → 跑物理核 → 折成四值 → 记一爻**。

交互的三个要点（v0.2 改成"点一下"之后）：

1. **点完没摇就一直等**：没有任何运动就不算开始——真机上"点了但没动"曾经 0.4 s 就被判成结束；
2. **"摇动结束"是自动判的**：连续 400 ms 比力接近 1g 且角速度接近 0，就当用户停手；
3. **尾巴长度由物理核决定**：每 300 ms 问一次"三枚铜钱都静止了吗"，停了立刻收尾，
   最多等 6 s（物理核没配或一直不静止时到点也收）。
不做卦名、不做变爻、不做占断——只要六个爻的阴阳。

实测（PMX110）：

```
摇卦记录（6/6）
第 1 次　少阳   第 2 次　少阴   第 3 次　老阳
第 4 次　老阴   第 5 次　少阳   第 6 次　少阴
```

（R3 修正后完整摇的一次，六爻 `[7, 8, 9, 6, 7, 8]` —— 少阴、老阳、老阴都在里面，
六次全部 `branches = 0`（正常停稳），无一次超时。）

`files/session.json`（v2；保留 `outcome`/`trace_id`，旧客户端仍能读）：

```json
{ "version": 2, "voided": false, "pending": null,
  "lines": [ {
    "outcome": 7, "trace_id": "aa51fb55…",
    "trace_sha256": "aa51…", "seed": 123, "throw_index": 0,
    "params_hash": "699c…", "engine_version": "0.2.0",
    "branches": 0, "tau_steps": 31, "trace_digest": 123, "created_at_ns": 1700000000000000000
  }, … ] }
```

三件事已验证：

1. **六爻逐次记录**：每次摇完日志 `cast outcome=9 阳 branches=0 tau=6143`；
2. **杀进程重开不丢**：force-stop 后重开，界面仍显示 `本卦（6/6）` 与同样的六爻；
3. **重开按钮**：清空并落盘（`lines: []`）。

物理在 `Dispatchers.Default` 上跑；落盘/统计在 `liuyao-commit` 单线程上跑，两者都不占主线程。每次投掷约 0.2–0.8 s。

**已知**：六次里有 1 次 `branches=2`（TIMEOUT，照读当前姿态）。原因是随机初态允许重叠，
三枚 25 mm 的币在 50 mm 盒子里偶尔要更久才分开——不影响出爻，但会让停时不算"真停"。

### 规范修正 R3：§6.3 把 7 和 8 写反了

规范 §6.3 的表是 `k=3→9、k=2→7 少阳、k=1→8 少阴、k=0→6`。但铜钱记数是
**背/阳 = 3、字/阴 = 2**，三枚求和：

| 面 | 和 | 爻 |
|---|---|---|
| 3 阳 | 3+3+3 = 9 | 老阳 |
| 2 阳 1 阴 | 3+3+2 = **8** | **少阴** |
| 1 阳 2 阴 | 3+2+2 = **7** | **少阳** |
| 3 阴 | 2+2+2 = 6 | 老阴 |

规范那张表会让“两阳一阴”得到 8 却标成 7，自相矛盾。已按上表修正（`Faces.outcomeOf`），
测试 #36c 按新表断言。

**影响**：修正前录的六爻里，7/8 两类的**阴阳也是反的**（`isYang` 按 7/9 判阳）。
手机上那条旧 `session.json` 不可信，需要按“重开”重摇。

## v0.2.1 数据完整性 / 运行时 / 边界修复（2026-12-11）

按架构评审修的 P0/P1，不改变物理数学与黄金值：

| 问题 | 修法 |
|---|---|
| 同一轨迹可能在崩溃恢复后重复记爻（六爻变七爻） | `CastUseCase` 的去重键从内存 `lastTraceId` 改为 `session.lines` 里的 `traceId`；`resumePending()` 发现已记过就清 pending 并拒绝 |
| `session.json` 与 `pending.json` 两次写，存在"记爻成功、pending 未清"和"轨迹已存、pending 未写"两个窗口 | session v2：pending 并入 `session.json`，一次原子写完成"记爻 + 清 pending"；提交顺序改为"先 pending、再轨迹、再记爻"；pending 指向不存在的轨迹时明确清掉 |
| 6 爻写回前不复查，两个并发 cast 可能把第 7 爻塞进去，或一个没记进去却返回 Cast | 物理跑完后在写回锁内重新检查 `complete` 与 `traceId` 重复；新增 43n 并发测试 |
| 主线程做 768 KB 轨迹写入 + 多次 fsync + 统计 + 列目录 | `TraceCommitter` + `AndroidCommitExecutor`：收尾只切状态，统计/落盘/pending 都在 `liuyao-commit` 单线程；完成后 post 回主线程。新增 60 测试 |
| 一爻只有 `outcome + traceId`，无法解释是哪个模型算的 | `CastLine` 增加 `traceSha256 / seed / throwIndex / paramsHash / engineVersion / branches / tauSteps / traceDigest / createdAtNs`；`paramsHash` 与 `ENGINE_VERSION` 由 `PhysicsApi` 提供；session v2 写盘；v1 旧文件按缺省字段读取 |
| 在线路径的 `ThrowResult.inputSha256` 是空串 | `LiveRunner` 把 `PhysicsApi.fingerprint(trace)` 传给 `LiveThrow.settle`；`CastUseCase` 最终以 manifest 的内容哈希为准 |
| 协程/LiveRunner 泄漏；solving 时还能开始 | `LiveRunner.close()`、Activity scope cancel、`commitExecutor.close()`；开始/重开按钮在 `solving`/`committing` 时禁用；`Session` 的关键字段 `@Volatile` |
| Activity 重建会把控制器/在线模型一起销毁；状态靠 Compose effect 手工同步 | 新增 `CaptureViewModel`：持有 `CaptureController` / `LiveRunner` / `CastUseCase` / `TraceStore` / `SessionStore` / 提交线程，`StateFlow` 发布状态，`collectAsStateWithLifecycle` 收集；`MainActivity` 只剩装配与生命周期转发 |
| 重开时 `cast.reset()` 和 `traces.clear()` 在主线程做 fsync/删除 | 重开移到 `Dispatchers.IO`，UI 显示 `resetting`；列表读取也改到 IO，控制器只接收 `updateRows(rows)` |
| `CoinField` 在 IDLE 也每帧重绘透明铜钱，并在 draw 阶段写 snapshot state | 帧循环按 `alpha` 启停；删除 draw 里的性能统计 state 写入 |
| UI 状态是 `phase` + 5 个布尔，Composable 靠 if 顺序猜 | 新增封闭 `CaptureStatus`（`WaitingForSensor/Idle/WaitingForMotion/Recording/Settling/Committing/Solving/PendingCast/Resetting/Complete/Error`），`CaptureScreen` 只 `when(status)`；新增 61/61b 归约/优先级测试 |
| 控制器阶段靠 `phase` + boolean 互相校验 | 抽出纯 `CaptureMachine`（Idle → WaitingForMotion → Recording → Settling → Committing → Idle），非法边幂等；新增 62/62b 合法/非法边测试 |
| `ui` 直接依赖 `TraceStore`/`Solver`，`CastUseCase` 直接依赖具体存储 | 新增 `TraceRepository` / `SessionRepository` 端口（`Repositories.kt`），`TraceStore` / `SessionStore` 实现；`CastUseCase`、`CaptureController`、`TraceCommitter` 只依赖端口 |
| A3 只扫 core，`CoinArt` 469 行仍能过 | `CoinArt` 拆成 `CoinArt`(347) + `CoinArtStyle` + `CoinArtShapes`；A3 扩到 `app`，全仓单文件 ≤400 行 |
| 版本散落在 build 文件；没有 CI | `gradle/libs.versions.toml` 收敛 AGP/Kotlin/Compose/JUnit/lifecycle；`.github/workflows/ci.yml` 跑 `:core:test`、`:app:lintDebug` + `:app:assembleDebug` |
| 项目没有版本库 | `git init` + baseline commit，`v0.2.1` tag；`.gitignore` 覆盖 build/dist/keystore/local.properties |
| 依赖系统 Gradle | 加入 wrapper（`gradlew` / `gradlew.bat` / `gradle-wrapper.jar`，distribution 9.9.3） |
| release 不裁剪（8.4 MB），R8 一直没开 | release 开启 R8 + resource shrink，APK 约 **0.89 MB**；补 ViewModel 反射 keep 规则；真机启动、投爻、冷重启通过 |
| lint 有 9 条 warning | 修 Modifier 参数顺序、补应用图标、KTX transform；`app/lint.xml` 只抑制有产品理由的 5 类，`lintDebug` 输出 **0 issues** |
| `ParamsHashTest` 漏测 `holeSide` / `spinFrictionGain` | 补上两个 variant（34 条），手写计数改为 34 |

新增测试：`42f/42g/42h`（v2 审计字段、v1 迁移、旧 pending）、`43m`（重复恢复）、`43n`（并发写回）、`43o`（审计字段落盘）、`60`（后台提交）、`61/61b`（UI 状态归约）、`62/62b`（采集阶段状态机）。`gradle :core:test` 现在 **152 个测试全绿**；A3 同时扫 core 与 app。

**尚未做（评审里的 P1/P2）**：UI 有封闭 `CaptureStatus`、采集阶段有纯 `CaptureMachine`，但录制计时/缓冲仍是控制器字段，尚未做成完整 reducer；`CastUseCase.reset()` 仍是同步 API（APP 已放到 IO）；detekt/ktlint 未做（Android Lint 已 0 issues）；baseline profile、macrobenchmark 未做；真机手摇的六爻体验验收还没做。

## 代码质量约定

| 约定 | 怎么保证 |
|---|---|
| 警告即错误 | `allWarningsAsErrors = true`（`core/build.gradle.kts`），编译警告直接打断构建 |
| API 面收敛 | `physics` 只暴露 14 个类型；`Stepper` / `ContactGenerator` / `ImpulseSolver` / `Integrator` / `Inertia` / `Stats` 等**全部 `internal`**。`app` 目前直接使用 `Params`/`LiveThrow`/`CoinPose`（P1 目标是把在线模型收进 core 的 use case） |
| 分层方向 | `ArchitectureTest`：5 条依赖规则 + 2 条结构规则进 CI（见上） |
| 无死代码 | 删掉了 `Session.cast`、`Inertia.effectiveMass`、`Coin.asleep`、`Faces.isChanging`、`Branch.GRAZING/WAKE`——没人调用的公开 API 就是负债 |
| 无魔法数字 | 面接触阈值 `FACE_CONTACT_MIN_COS`、流形半径 `MANIFOLD_RADIUS_RATIO`、判零阈值、单位换算都成了命名常量 |
| 测试夹具不重复 | 三段 `flatTrace` 合并成 `Fixtures.flatTrace` |
| 命名不与标准库混淆 | `Session.apply` → `Session.acceptThrow` |

## 分层（实际的包结构）

```
core/
  physics/         纯物理：Stepper(门面) → ContactGenerator / ImpulseSolver / Integrator
  capture/         采集：SensorRecorder / ShakeStats / ShakeArm
  session/         会话：Session + CastLine（含审计字段）+ pending
  trace/           纯 JVM IO + 端口：TraceStore / SessionStore(v2) / AtomicFile / Json / Repositories
  application/     用例编排：CastUseCase / PhysicsApi / ThrowCache
  ui/              一屏状态 + CaptureController + TraceCommitter + MotionMath（不依赖 physics）
app/               装配 + Compose + 传感器适配 + CaptureViewModel + AndroidCommitExecutor
```

`TraceRepository` / `SessionRepository` 是端口，`TraceStore` / `SessionStore` 是实现；
`CastUseCase`、`CaptureController`、`TraceCommitter` 不再直接依赖具体存储。
app 侧仍直接构造具体实现（`TraceStore`/`SessionStore`）作为 composition root，这是有意的。

依赖方向由 **`ArchitectureTest`** 守门（进 CI）：

| 规则 | 断言 |
|---|---|
| A1 / R1 | `core` 任何文件不得 `import android.*` / `androidx.*` |
| A1 / R2 | `physics` 不得使用 `trace` 包的 internal JSON 助手 |
| A1 / R3 | `physics` 不得依赖 `TraceStore` / `AtomicFile` / `SessionStore` |
| A1 / R4 | `ui` 不得依赖 `physics` |
| A1 / R5 | `session` 不得碰 `java.io` / `java.nio` / Android |
| A2 | 领域层不出现文件系统类型 |
| A3 | **core + app** 单文件 ≤ 400 行 |


## 性能

基准：`gradle :core:benchTest`（一条 3 s 真机轨迹、三币静止初态、预热 10 次后测 30 次）。

| 指标 | 优化前 | 优化后 | 变化 |
|---|---|---|---|
| 单次投掷耗时 | 94.85 ms | **~64 ms** | **−32%** |
| 单次分配 | 118 MB | **~94 MB** | **−20%** |

`gradle :core:benchTest -Pjfr` 会开 JFR 采样，产物 `core/build/bench.jfr`。

### 做了什么

1. **接触对象池**：每步原本 new 一批 `Contact` + 中间 `List`（6 面 × 3 币），改成写进
   `ContactPool`，`clear()` 只重置计数；
2. **墙面切向基预计算**：六个平面的 `t1/t2` 是常量，构造时算一次；
3. **输入缓存 + 单调游标**：`Engine` 每步调两次 `at(step)`（先取 `up` 再推进），
   按 step 缓存 `Motion`；采样区间从"每步二分"改成前进式游标；
4. **`Motion` 复用**：每步不再 new 对象和三个 `Vec3`。

### 试过但被数据否掉的

**缓存体坐标力臂**（`rotateInv(q, rA)` 在求解阶段是常量，预存进 `Contact`）：
想法正确，实测**更慢**（91→100 ms）且分配涨到 127 MB——多出来的字段破坏了 JIT 的
标量替换/逃逸分析。已回退。这条教训比优化本身值钱：**光看"少算了什么"不够，要测。**

### 块求解摩擦：从"回退"到"采纳"

**数学**：接触点切平面上的摩擦冲量必须落在圆盘内
`λt1² + λt2² ≤ (μλn)²`。逐轴钳位（`|λt1| ≤ μλn` 且 `|λt2| ≤ μλn`）是**方形/金字塔**约束，
允许 `|λt|` 最大到 `√2·μλn` —— 对角方向多给 **41%** 的摩擦力。更糟的是切向基由法向确定性
算出、对墙面接触**与世界轴对齐**，所以这个各向异性是系统性的：同一个币沿 x 轴滑和沿 45° 斜滑，
摩擦系数最多差 1.41 倍。块求解（合成 2D 冲量后按模长钳位）才是真正的 Coulomb 圆锥。

**上一次为什么回退**：块求解让"第 5 条夹具"超时。后来查明是**测试夹具截断**造成的假象——
那次用的是截到 3 s 的轨迹，`shake_end` 被截在摇动中途，收尾窗口从错误的时刻起算。
换成完整轨迹后，同一条轨迹在块求解下 **31 步就停稳**。

**采纳后的实测**：七条真机轨迹 7/7 停稳，分布 `[27, 66, 87, 20]` 与逐轴版本一致，
单次投掷 68–79 ms（比逐轴快约 15–25%）。黄金摘要与 `paramsHash` 已重钉，
Θ 记为第 16 条偏差（记录"此前是金字塔近似"）。
### 冲量响应矩阵化（第三次数值优化）

`applyImpulse` 原来每次做两次四元数旋转，现在用每步预计算的 3×3 算子：

```
M = I_b⁻¹ · [r_b]× · Rᵀ        Δω_b = M · j
```

**数学等价**（同一线性算子，只差浮点舍入），有等价性测试守着：随机姿态下
矩阵路径与四元数路径的相对误差 < 1e-5（测试 47）。

- 微基准：单次冲量 20.2 ns → **2.65 ns（7.6×）**；
- 端到端：78 ms → **~64 ms（−18%）**，比微基准的比例小，因为求解器里还有
  相对速度计算、接触生成、`prepare` 等没被矩阵化；
- **黄金摘要的 outcome/faces/tau 完全没变**（`9 / [1,1,1] / 6175`），只有 digest 变了——
  这正是"重排而非改模型"的证据；
- 分布 `[27, 66, 87, 20]`、7/7 停稳、`dt` 减半卡方 0，全都没变。

Θ 记为第 17 条，理由是同一个输入在不同版本会得到不同 digest，审计链需要能解释这件事。

### 为什么停在 −4%

JFR 采样（349 个栈顶在 demo 代码的样本）：

```
243  70%  ImpulseSolver.applyImpulse
 18   5%  ContactGenerator.wallContacts
 18   5%  ImpulseSolver.tangentMass
 11   3%  ImpulseSolver.prepare
```

`applyImpulse` 每次做 4 次四元数旋转 + 2 次张量变换，而它被调用
`迭代次数(8) × 接触点(≤21) × 3(法向+两个切向)` ≈ 每步数百次。

要再快，只有改数学：

- **块求解摩擦**（两个切向合成一个 2D 冲量一次钳位）——法向/切向的调用次数直接减半；
- **矩阵形式的冲量响应**（把 `I⁻¹[r×]Rᵀ` 预算成 3×3）——把四元数旋转换成矩阵乘。

两者都会改变浮点结合顺序，**结果不再是逐位相同的**，现有黄金值（`PhysicsGoldenTest`）
会红，历史投掷结果也全部作废。这是一次"用确定性换性能"的决策，要单独拍板。

## Bug 清查（第 6 轮）

三路独立审计（物理 / 存储 / 运行时）+ 真机冒烟，修掉 25 个，每个都有回归测试。

### 已修：会话与用例

| # | 问题 | 修法 |
|---|---|---|
| 1 | `cast()` 在读轨迹**之前**就写去重键：一次读盘失败后同一条轨迹永远投不出来 | 成功才写 `lastTraceId`（测试 43g） |
| 2 | 六爻满后第 7 次 `cast()` 仍返回 `Cast`，但那一爻没被记录（UI 多一爻） | 返回 `Rejected`，先查 `complete`（43h） |
| 3 | 落盘失败抛裸 `IOException`：内存已前进、磁盘没变，杀进程后爻序错位 | 快照回滚 + 归一成 `Failed`（43i） |
| 4 | `CastUseCase` 的 `params` 没传给内部 `Session`，自定义约定失效 | `load(params)` / `restored(…, params)` / `reset` 都用注入的 params（43f） |
| 5 | `session` / `lastTraceId` 跨线程无同步（主线程 reset vs 后台 cast） | 三个入口 `@Synchronized` |

### 已修：存储

| # | 问题 | 修法 |
|---|---|---|
| 6 | manifest 深嵌套 → `StackOverflowError` 是 `Error`，`catch(Exception)` 拦不住，存储层必崩且不自愈 | 改 `catch(Throwable)` |
| 7 | 非有限浮点写成 `Infinity`/`NaN` → 整份 JSON 不可解析 → 重建时**别人的摘要也被清空** | 写入时兜底成 `0` |
| 8 | 会话 JSON 逐条 `mapNotNull`：坏一条就把后面的爻整体前移，产出"看似合法但爻序错位"的卦 | 全有或全无 + 值域 6..9 + 六爻上限校验（42d/42e） |
| 9 | 临时文件名固定 `<target>.tmp`：两个实例写同一目录互相截断 | 唯一名（线程 id + 序号 + 随机后缀）；陈旧 tmp 只清一分钟以前的（17b） |
| 10 | 只 fsync 文件、不 fsync 父目录：rename 掉电后可能整体丢失 | 补 best-effort 目录 fsync |

### 已修：采集与 UI

| # | 问题 | 修法 |
|---|---|---|
| 11 | 一条样本都没有时 `forceFinish` 因 `hasOrigin` 直接返回 false → TAIL 是死状态，界面永久"静置中"、传感器常开 | 直接收尾；空轨迹丢弃不落盘（47/47b） |
| 12 | Activity 销毁后没有停传感器的出口 → `SensorManager` 持有 listener，整条链泄漏 | `CaptureController.shutdown()` + `DisposableEffect`（48） |
| 13 | 投爻 effect 被取消时 `solving` 永久卡在"正在解这一爻…" | `try/finally` 复位 |
| 14 | 六爻已满仍可摇，这一投被静默吞掉并留下永不成爻的轨迹 | 按压区禁用 + 提示"卦已成" |
| 15 | 重开后摘要卡片残留（`summary` 不在 session 里） | `clearSummary()`（48b） |
| 16 | 量程为 0（传感器缺失）时判据退化成 `0 >= 0`，每条轨迹都标饱和 | 量程 ≤ 0 视为不可判定（46） |

### 已修：物理（初态与接触几何）

| # | 问题 | 修法 |
|---|---|---|
| 17 | 随机初态 z 方向只留 `h/2` 边距：盒高 18 mm、币径 25 mm，随机朝向的币竖直半高最大到 `r=12.5 mm`，**约四成一半截生在地板/盒盖里**（seed=0 实测陷地 8.9 mm） | 朝向与位置联合采样：算出竖直半高再取 z 范围，放不下的朝向重抽（37d） |
| 18 | 面接触判据 26° 与三点流形的 `margin` 不匹配：倾斜 7°–26° 的币落地时**一枚接触都不产生**，币缘可陷进墙里 2.5 mm（`slop` 的 25 倍） | 三个面点全被 margin 丢掉时，退回入口算出的币缘支撑点（39d） |

这两条改的是生产路径（每次投掷的初态与每次落地的接触），
但黄金测试用的是固定初态 `threeCoinsAtRest`，所以**不需要重钉基准**；
七条真机轨迹仍全部停稳，分布 `[27, 66, 87, 20]`，`dt` 减半卡方 0.026。

### 修的过程中自己引入、又被真机抓到的

`AtomicFile` 用 `ProcessHandle.current().pid()` 做临时文件名 —— **Android 上没有这个类**，
真机 `ClassNotFoundException` 直接崩在 `onSensorChanged`。JVM 测试全绿也发现不了。
已改成线程 id + 序号 + 随机后缀。

### 第二轮：物理几何与流程的 4 条

| # | 问题 | 修法 |
|---|---|---|
| 19 | **平放叠放的两枚币**：胶囊模型在两轴近乎重合时给出 `gap = −2r`（−25 mm）的假穿透，求解器每步注入 ~10g 挤压 | 两轴近平行且侧面投影重叠时走"面对面"分支，间隙按轴向算（39e） |
| 20 | **`threeCoinsAtRest` 三枚互相重叠 10–17.5 mm**，名字却叫 AtRest，还是黄金/基准的初态 | 改成两枚贴左墙、一枚靠右的合法布局（39g） |
| 21 | **墙接触把接触线端点当接触点**（`u.z ≈ 0` 时）：平币贴侧墙凭空产生 `h/2` 力臂力矩，接触点还会在 ±h/2 间跳 | `\|u.z\| < 1e-4` 视为线接触，支撑点取轴线中点（39f） |
| 22 | **投爻崩溃不可恢复**：投爻在 `finalize()` 之后跑物理，这中间被杀就"轨迹已存、爻没记" | `pending.json` 待投标记 + 启动时 `resumePending()` 补投；成功后清标记（43j/43k） |

修完重钉了黄金值（`6957475530545342947`）——**这是有意的基准变更，不是断言放松**：
第 19–21 条改的是接触几何与初态，数值路径必然变。七条真机轨迹仍全部停稳，
分布 `[27, 66, 87, 20]`，`dt` 减半后逐条一致（卡方 0）。

### 第三轮：加固项 3 条

| # | 问题 | 修法 |
|---|---|---|
| 23 | **manifest 幽灵条目**：`.lytr` 被外部删掉后条目仍在，`load()` 抛异常、`cast()` 永久失败 | `entries()` 过滤掉文件已消失的条目并回写清单（21） |
| 24 | **`load(id)` 不校验内容**：被篡改但仍结构合法的文件会被当成原轨迹跑物理 | 用 `id`（内容哈希前 16 位）校验，不符抛 `CorruptTraceException`（22） |
| 25 | **`omegaMax` 只进哈希、从未生效**：`CapturedMotion` 只对 `f` 限幅 | Ω 超限按比例截断并置饱和；记为 Θ 第 15 条偏差（39h） |

三条都做了变异验证：不剪幽灵条目 → 只有 21 红；不校验哈希 → 只有 22 红；
不截断角速度 → 只有 39h 红。

`paramsHash` 因 Θ 第 15 条更新为 `699c9942…b3270c0d`（黄金值同步重钉）。

### 已核对、确认不需要改的

- 尾段边界（`>` 入尾、`>=` 收尾）、状态机其余边、Handler 顺序、时钟同源、
  `TraceStore` 的实例锁串行化——都核过，语义一致。
- 物理主链路数学（四元数共轭、`I⁻¹` 双向变换、角加速度惯性项、单位换算、
  6/7/8/9 映射、`paramsHash` 字段覆盖）逐项核对无符号或单位错误。

## 测试清单

```
TraceCodecTest        1 空轨迹往返  2 多样本往返  3 魔数错误  4 截断
                      5 时间戳保序  7 版本不匹配
HashTest              6 SHA-256 已知向量
ShakeStatsTest        8 缺口计数  9 饱和  10 峰值  11 单样本  12 时间戳回退
TraceStoreTest        13 存-列-取  14 校验通过  15 篡改检测  16 manifest 损坏重建
                      16b 空目录  17 原子写  18 并发保存  19 结果记录  19b 量程入库
SensorRecorderTest    20 样本数  21 双流独立  22 缓冲上限  23 幂等
                      24 回退丢弃  24b 松手后尾巴  24c 断流兜底
CaptureControllerTest 25 按下进入录制  26 松手保存并跳摘要（端到端）  26b 断流兜底
                      26c 饱和写进文件 flags  27 列表回放校验  28 空列表  60 后台提交
CaptureStatusTest     61 状态归约  61b 忙碌优先级
CaptureMachineTest    62 合法边  62b 非法边幂等
RealDeviceTraceTest   29 夹具自洽  29b 夹具覆盖
ParamsHashTest        30 默认值同 §3  30b 哈希稳定  30c 每个字段都进 Θ（34 variants）  30d 全部已知差异
EngineReplayTest      31 同输入两次摘要相同  31b 初态不同则摘要不同  31c 输入哈希与摘要
SingleCoinDropTest    32 落地不穿透  32b 能量不超初始值  32c 恢复系数对账 <1%  32d 停在盒底
RotationFrictionTest  33 惯量对账  33b 自由旋转角动量守恒  33c 摩擦滑行距离  33d 镜像对称
MomentumTest          34 无接触动量守恒  34b 币币正碰  34c 互撞不重叠
ContainerShakeTest    35 静止输入退化成纯重力  35b 限幅  35c 插值与差分  35d 离心方向
StopAndFaceTest       36 停时不退化  36b 读面符号  36c 映射 6/7/8/9  36d 超时仍有定义
RandomInitialTest     37 可复现性  37b 初态在盒内且随机  37c 重叠初态不炸
SessionTest           38 六投成卦  38b 立着整卦作废  38c 关开关则照读
FrictionThresholdTest 39 推不动门限  39b 推出限速  39c μs > μk
SessionStoreTest      42 会话落盘可读回  42b 作废状态持久化  42c 文件损坏返回空会话
                      42f v2 审计字段与 pending  42g v1 缺省迁移  42h 旧 pending 兼容
SessionTest           38 六投成卦  38b 立着整卦作废  38c 关开关则照读  38d 六爻封顶  38e 恢复
CastUseCaseTest       43 投一爻落盘  43b EDGE 作废  43c 轨迹缺失不动记录  43d 重开  43e 不重复记
                      43m 重复恢复  43n 并发写回  43o 审计字段落盘
ArchitectureTest      A1 依赖方向  A2 领域无文件系统  A3 单文件 ≤400（core+app）
ParamHashRegression   44 黄金哈希  44b 字节长度与字段数吻合
StatsTest             40 卡方性质  40b 桶映射  40c 小规模分布自洽
SlowStatsTest（tag=slow，默认不跑）  T-CONVERGE dt 减半  T-CORR 频率报告
```

## 变异检查记录

| 改坏的地方 | 应红的测试 | 实际 |
|---|---|---|
| `verify` 恒返回 true | #15 篡改检测 | 只有 #15 红 |
| 失败后不清理 `.tmp` | #17 原子写 | 只有 #17 红 |
| `recordSolution` 不写回 manifest | #19 结果记录 | 只有 #19 红 |
| manifest 读不出来时不重建 | #16 manifest 损坏 | 只有 #16 红 |
| 量程不写进 manifest | #19b 量程入库 | 只有 #19b 红 |
| 去掉时间戳回退检查 | #24 回退丢弃 | 只有 #24 红 |
| 尾巴边界 `>` 改 `>=` | #24b 松手后尾巴 | 只有 #24b 红 |
| `forceFinish` 不看是否到点 | #24c 断流兜底 | 只有 #24c 红 |
| `pressUp()` 里顺手停传感器 | #25 / #26 / #26b | 三个都红（都依赖尾巴期间还有样本） |
| 收尾时不写桩结果 | #26 松手保存并跳摘要 | 只有 #26 红 |
| 校验结果取反 | #27 列表回放校验 | 只有 #27 红 |
| 推测式接触 `min` 改回规范的 `max` | #32c 恢复系数对账 | 只有 #32c 红 |
| 关掉摩擦求解 | #33c 摩擦滑行距离 | 只有 #33c 红 |
| 关掉币币接触 | #34b / #34c | 两条红；无接触的 #34 仍绿 |
| 去掉离心项 | #35d 离心方向 | 只有 #35d 红 |
| 读面不看 `simpleSideSign` | #36b 读面符号 | 只有 #36b 红 |
| 种子不含投掷序号 | #37 可复现性 | 只有 #37 红 |
| EDGE 不作废会话 | #38b 立着整卦作废 | 只有 #38b 红 |
| 三点流形退化成单点 | #39 推不动门限 | 只有 #39 红 |
| 去掉推出限速 | #39b 推出限速 | 只有 #39b 红 |
| 静摩擦比归 1 | #39 推不动门限 | 只有 #39 红 |

## 采集器的三条取舍

1. **`shake_end_us` 取"松手前最后一条已接受样本"**，不是 `stop()` 那一刻的时钟。
   recorder 不读时钟，时间全部来自样本；代价是松手瞬间仍在队列里的样本
   （`t_us ≤ shake_end_us`）会被当成在途丢掉，记在 `droppedLate`。方向保守。
2. **尾巴结束由样本推动**：越过 `shakeEnd + 2 s` 的第一条样本触发 `DONE`，不收录。
   边界含端点。传感器断流时（息屏，A8）靠 `forceFinish(nowNs)` 兜底。
3. **两流不配对、不重采样**：各自保留自己的时间戳，首值都是 0，最后一条互不相等。

## manifest 长什么样

`filesDir/traces/manifest.json`，可读 JSON，`t0_ns` 用整数字面量保存
（不走 double，1.7e18 不丢精度）：

```json
{
  "version": 1,
  "traces": [
    {
      "id": "6fd6d67828351a84",
      "file": "6fd6d67828351a84.lytr",
      "sha256": "6fd6d67828351a84b8ff7120…",
      "t0_ns": 1700000000000000000,
      "stats": { "accel_n": 4, "gyro_n": 3, "duration_us": 10000,
                 "accel_gaps": 0, "gyro_gaps": 0, "ts_back": 0,
                 "max_f": 9.905049, "max_w": 0.13928388, "saturated": false },
      "ranges": { "accel": 78.453606, "gyro": 34.9063 },
      "solution": null
    }
  ]
}
```

`id` 取轨迹字节 SHA-256 的前 16 位，同一条轨迹重复保存是幂等的。

## 为什么 M4b 没有 Compose 自动化测试

计划里原本有两条 Robolectric 接线冒烟（#28b/#28c），实测放弃：

- Robolectric 4.18.1 在 `@Config(sdk = [37])` 下跑 Compose 测试会炸在
  `NoSuchMethodException: android.hardware.input.InputManager.getInstance()`；
- 降到 36 / 34 每档要重下约 100 MB 的 `android-all`，一轮 7 分钟。

于是退回纯 A：接线错误留给 **M5 真机首验**。代价明确：**文案绑错或点击没接上，
只有到真机上才能发现**。

