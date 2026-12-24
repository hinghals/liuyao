<div align="center">

<img src="assets/banner.svg" alt="请卦 · QING GUA" width="100%" />

<br/>

**请卦 · 以敬问之。** 把真实铜钱的投掷搬进手机。

`400 Hz 传感器` → `确定性刚体物理` → `一卦请成`

<br/>

[![CI](https://img.shields.io/github/actions/workflow/status/hinghals/liuyao/ci.yml?style=for-the-badge&label=CI&logo=githubactions&logoColor=white&branch=main)](https://github.com/hinghals/liuyao/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Compose-BOM%202026.09-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-26%20%E2%86%92%2037-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#run)
[![Tests](https://img.shields.io/badge/tests-224%20passing-3E7C6A?style=for-the-badge)](#quality)
[![Lint](https://img.shields.io/badge/lint-0%20issues-C9A45C?style=for-the-badge&logo=androidstudio&logoColor=white)](#quality)
[![Download](https://img.shields.io/badge/Download-APK%202.3%20MB-C9A45C?style=for-the-badge&logo=android&logoColor=white)](https://github.com/hinghals/liuyao/releases/latest)

<br/>

[**为什么**](#why) · [**怎么算**](#how) · [**架构**](#arch) · [**跑起来**](#run) · [**质量**](#quality) · [**路线图**](#roadmap)

<br/>

<sub>v0.4.0 · 六次投掷，一卦请成</sub>

</div>

<br/>

## <a id="name"></a>✦ 名称：请卦

**请**，是敬意，也是动作。把心中所问郑重地请成一卦——先有「请」，才有「卦」。

- 正式名称：**请卦**（Qing Gua）。首页品牌字 **「请」大、「卦」小**；「请」用暖金，副题「以敬请之」。
- 「请」字在先：不是冷冰冰地起卦，而是带敬意地发问，静候卦成。
- 原开发名「六爻 · 月下问爻」自本版起不再作为产品名；包名 `com.liuyao.demo`、仓库地址与历史发布记录中的技术标识保留，以保证安装升级与本地数据连续。

<br/>

## <a id="why"></a>✦ 不是一个随机数生成器

三枚铜钱、一个盒子、一根手指。摇一摇，松手，等它停。

每次停稳之后，手机把**原始 IMU 数据**、当时的**参数哈希**、**引擎版本**和整条轨迹的 **SHA-256** 一起写进磁盘。同一份轨迹重新跑一遍，永远得到同一卦；改一个参数，`paramsHash` 就会变，历史记录立刻能指认出"这一爻是哪版模型算的"。

> 卦不是算出来的，是投出来的。

**它刻意不做的事**

- 不写卦辞、不做占断 —— 排盘只按固定规则呈现盘面，不替人下结论。
- 不用 `Random` 决定结果 —— 随机只决定初始姿态，结果由物理决定。
- 不把铜钱动画当装饰 —— 屏幕上的位置就是求解器的输出，动画只是投影。

<br/>

## <a id="how"></a>◈ 一爻是怎么来的
```mermaid
flowchart LR
  A["点一下<br/>等待运动"] --> B["摇动<br/>400 Hz 采样"]
  B --> C["自动判静<br/>切片 + 收尾"]
  C --> D[".lytr 轨迹<br/>二进制 · 可校验"]
  D --> E["刚体物理重放<br/>2048 Hz"]
  E --> F["停稳读面<br/>6 / 7 / 8 / 9"]
  F --> G["点亮一爻"]
```

| 阶段 | 发生了什么 | 关键数字 |
| :-- | :-- | :-- |
| 采集 | 加速度计 + 陀螺仪写入环形缓冲，连续 400 ms 接近静止即判"松手" | 400 Hz · 60 s 上限 |
| 轨迹 | 采样、初值、时间戳压成 `.lytr`，manifest 记内容哈希 | 7 条真机夹具 · 854 KB |
| 求解 | 三币互撞 + 六面墙，冲量求解器跑固定步长 | `dt = 1/2048` · JVM 单投 ≈ 56 ms |
| 读面 | 停稳后按法向与 z 轴的夹角判阴阳，立币则整卦作废 | `abs(d) < 1e-3` 重摇 |

真机一次完整摇卦：`少阳 · 少阴 · 老阳 · 老阴 · 少阳 · 少阴`（六次全部正常停稳，零超时）

<br/>

## <a id="arch"></a>⟡ 六边形内核，组合根外壳

`core` 不知道 Android 存在，`app` 不写业务规则。架构采用 Clean / Hexagonal 的依赖倒置、functional core / imperative shell、单向数据流与显式组合根；不是靠框架名称，边界由 CI 里的架构测试守住。完整决策与依赖矩阵见 [架构说明](docs/ARCHITECTURE.md)。

```mermaid
flowchart TB
  UI["app/ui · Compose 只读状态"] --> VM["ViewModel · 投影 StateFlow / 转发意图"]
  VM --> R["core/reading · ReadingSession 纯状态机"]
  VM --> A["core/application · CastUseCase + 端口"]
  R --> D["core/domain · physics / session / divination / chart"]
  A --> D
  AD["适配器与模型 · trace / capture / SensorManager / SharedPreferences"] -. 实现端口 .-> A
  G["app/bootstrap · AppGraph 组合根"] --> VM
  G --> AD
```

| 区域 | 职责 | 架构约束 |
| :-- | :-- | :-- |
| `core/physics` | 刚体求解 | 纯 JVM；面接触三点流形、静摩擦与动摩擦分离 |
| `core/session` · `divination` · `chart` | 会话与排盘领域 | 不碰 IO / Android；规则确定、无界面依赖 |
| `core/reading` | `ReadingSession` 纯用例 + 快照端口 | 手动草稿、冻结请求、导航、恢复都在这里；可注入时钟与仓库 |
| `core/application` | `CastUseCase`、`PhysicsApi`、端口 | 只依赖端口与领域模型；不创建文件仓库 |
| `core/capture` · `core/trace` | 采集与存储适配器、轨迹模型 | 实现核心端口；编码、原子写、迁移细节留在外层 |
| `core/ui` | 采集状态机与控制器 | 只产出状态、接收事件；不依赖 Android |
| `app/bootstrap` | `AppGraph` 组合根 | 唯一创建具体仓库、传感器、触觉、线程和在线物理模型的地方 |
| `app` 其余 | Compose、ViewModel、Android 适配器 | ViewModel 只投影状态与转发意图，不直接做文件 / SharedPreferences IO |

**当前两条路径**：首页“手动指定”卦爻后直接排盘；摇卦卦爻完成后从“卦成”进入只读确认，再直接排盘。摇卦结果不允许手动改爻，两种来源不混合。

**双向手势回看**：界面按 `摇卦 → 卦成 / 手动指定 → 排盘` 的空间顺序排列，手势是页面的前后移动：

- **左往右滑 = 逐界面回退**：屏幕左半区向右滑，或系统左边缘向右滑、系统返回键，都会退回上一界面。摇卦路线为 `排盘 → 卦成 → 摇卦`，手动路线为 `排盘 → 手动指定 → 摇卦`。从卦成往右滑会收起卦成浮层、保留六爻回到摇卦主界面，主按钮变为“查看卦成”可重新展开；回退不重排、不丢草稿与卦果。
- **右往左滑 = 直接回排盘**：只要本会话已有一张完整排盘，在非排盘页从屏幕右半区向左滑，或系统右边缘向左滑，都只切回那张已有排盘；没有完整排盘时不动作，排盘页本身保持原页。它不重算、不改动手动草稿、时间、干支、所问、备注或摇卦数据；之后改动草稿也不会替换旧盘，只有再次点击“排盘”才会生成并替换新盘。
- **换界动画**：所有非手势换界（点“排盘/手动指定/查看卦成”、卦成自动叠出、系统返回键等）统一让新界面从右侧滑入、旧界面向左离场（约 320ms）。左右滑与系统左右边缘手势则跟手：旧页和新页随手指实时移动，松手时位移达到约 30% 才提交（买定离手），不够则回弹到原页，期间不改任何数据；提交时页面继续滑到目标位置后才真正落定。
- 摇卦进行中（等待摇动、录制、落定、求解、提交、重开）不截取手势，系统返回也不打断；页面上的按钮与「‹ 返回」仍保留。排盘页的左往右手势只在左侧 15% 起手，避开卦题的横向滚动。

**前台常亮**：软件在前台运行期间，`MainActivity.onResume()` 为窗口添加 `FLAG_KEEP_SCREEN_ON`，系统不会按屏幕超时自动息屏，也不会在亮屏期间进入休眠；`onPause()` 退到后台时立即清除该标记，避免影响其他应用和系统省电。无需额外权限，也不使用后台唤醒锁。

**排盘口径**：京房八宫纳甲，年柱立春换年、月柱交十二节换月、日柱子初 23:00 换日；默认不做真太阳时校正。支持 1901–2099 年的固化节气表，结果带规则版本；只保留当前卦，不做历史列表或自动断卦。

**干支调整**：手动指定页在起卦时间下方提供月支、日干、日支三项。改时间会自动重算三项；单独改干支时不反改时间，排盘以冻结的三项干支依据为准。日干、日支阴阳不配时无法定旬空，盘面以“—”显示。

<details>
<summary><b>分层规则（CI 里跑，A1–A4）</b></summary>

<br/>

| 规则 | 断言 |
| :-- | :-- |
| A1 | `core` 不 `import android.*` / `androidx.*`；`physics` 不碰存储；`ui` 不依赖 `physics`；`session` 不碰 IO |
| A2 | 领域层不出现文件系统类型 |
| A3 | `core` + `app` 单文件 ≤ 400 行 |
| A4 | `application` / `reading` 只依赖端口；只有 `bootstrap` 能创建存储适配器；Android ViewModel 不做 IO、不算排盘或导航，外壳不绕过用例调用领域服务 |

</details>

<br/>

## <a id="stack"></a>⚙ 技术栈

| 层 | 选型 | 版本 |
| :-- | :-- | :-- |
| 语言 | Kotlin（AGP 9 内置） | 2.5.0 |
| UI | Jetpack Compose + Material 3 | BOM 2026.09.00 |
| 构建 | AGP / Gradle / JDK | 9.5.3 / 9.9.3 / 27（产出 JVM 17 字节码） |
| 目标 | compileSdk / targetSdk / minSdk | 37 / 37 / 26 |
| 测试 | JUnit 5 + 真机轨迹夹具 | 224 tests（含架构守卫） |
| 体积 | R8 + resource shrink | release ≈ 2.3 MB |

<br/>

## <a id="run"></a>▶ 跑起来

> [!TIP]
> 不想编译？直接下载 [release APK](https://github.com/hinghals/liuyao/releases/latest)，`adb install -r liuyao.apk` 即可。

需要 **JDK 27** 与 **Android SDK 37**（`local.properties` 里的 `sdk.dir`）。

```bash
git clone https://github.com/hinghals/liuyao.git
cd liuyao

./gradlew :core:test              # 224 个测试，约 10 s
./gradlew :app:assembleDebug      # debug APK ≈ 11.5 MB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

想跑统计（N=200 的收敛 / 相关性测试，约 1.5 分钟）：

```bash
./gradlew :core:slowTest
```

> [!WARNING]
> Windows 上工程必须放在**纯 ASCII 路径**：中文路径会让 Gradle 测试 worker 的 classpath 编码错乱，报出"文件明明在"的 `ClassNotFoundException`。

<br/>

## <a id="quality"></a>✓ 质量红线

> 性能重写的基线、逐项手段与复现命令见 [性能记录](docs/PERFORMANCE.md)。同一 JVM 基准下，单投从 90.4 ms / 61.8 MB 降到 56.1 ms / 2.1 MB，黄金摘要与在线/离线等价测试不变。

| 224 | 0 | ≤ 400 | 7 / 7 |
| :--: | :--: | :--: | :--: |
| 单元测试 | lint issue | 单文件行数 | 真机夹具停稳 |

- **警告即错误** —— `allWarningsAsErrors = true`，编译警告直接打断构建。
- **确定性有黄金值** —— 同一轨迹的 `outcome / faces / steps` 写死在 `PhysicsGoldenTest`，改模型必须显式重钉。
- **审计字段齐全** —— 每爻带 `traceSha256 / seed / paramsHash / engineVersion / branches`，崩溃恢复不会重复记爻。
- **写盘是原子的** —— `tmp → fsync → rename`，pending 并入 `session.json`，一次写完成。

<br/>

## <a id="deep"></a>◇ 三件难事

<details>
<summary><b>为什么"同一轨迹同一卦"这么难</b></summary>

<br/>

随机初态的种子是 `SHA-256(轨迹字节 ‖ 投掷序号)`，用算法固定的 `java.util.Random`；`paramsHash` 是参数规范化的 SHA-256；`engineVersion` 随模型走。三者一起进 `session.json`，才让"三个月前那一爻"可解释。

17 条与数学规范的已知偏差（Θ）也都记在册：从"立币作废"到"推出限速"，每一条都能指回测试。
（v2.1 删掉了一条：每投重抽初态**不是**偏差——大衍每一爻都重新合拢、三钱每一爻都重新摇，
每投独立就是仪式本身。详见规范 §23。）

</details>

<details>
<summary><b>接触求解踩过的坑</b></summary>

<br/>

- 猜测式接触的恢复系数改了三版：`max` 会把速度钳成 0，`min` 会让物体永远"贴"在面上，最后按"本步会不会撞上"分流才对。
- 两枚平放币对撞时，最近点退化到端点会凭空产生 12 rad/s 的自转 —— 取中点后归零。
- Baumgarte 推出限速 `0.05 m/s`，否则位置修正会变成"凭空大力"。

细节都在测试名里，不在这里。

</details>

<details>
<summary><b>统计：模型有没有偏向</b></summary>

<br/>

7 条真机轨迹轮流喂，N = 2000：

```
6/7/8/9 = [266, 795, 708, 231]
理论    = [0.125, 0.375, 0.375, 0.125]   # 三枚公平铜钱 1:3:3:1
chi2    = 0.144   (df=3, 临界值 7.815)
```

模型自洽、无结构性偏向；但 μ、e **未标定**，所以这只能说明"算得对"，不能说明"和真铜钱一样"。

> **⚠️ 2026-12-12 修正**：后来量了这 7 条夹具的能量，**其中 5 条基本是静止的**
> （横向 RMS 0.019 g，只有重力）。只有 2 条是真摇动（1.20 / 3.15 g）。
> 所以上面这个 `chi2 = 0.144` 测的其实是 `RandomInitial` 的对称性，
> **不是摇动**——随机初态与 `u` 无关，夹具静不静都一样得出 1:3:3:1。

</details>

<details>
<summary><b>这次要对照的基线：意念有没有用（EXP-001，24 卦实测）</b></summary>

<br/>

2026-12-12，PMX110 真机，A（乱摇）/ B（凝神定问）各 12 卦，共 144 爻。

| | A 乱摇 | B 凝神 | 判定 |
| :-- | :-- | :-- | :-- |
| 横向能量 | 0.635 g | 0.627 g | 匹配（t=−0.81） |
| **陀螺 RMS** | 3.995 | **3.471** | **−13.1%，t=−7.75，d=−3.16** |
| 阳比 | 0.500 | 0.597 | +0.097，95% CI [−0.066, +0.260] |

三件事：

1. **凝神确实改变了摇法**，而且只改旋转、不改平移。效应量大到两组完全不重叠。
2. **这个改变没有传导到卦**：13% 的陀螺差异，阳比变化的上界是 26 个百分点。
3. **把三枚铜钱的初态整个翻过来，结果分布只移动 7.3%（TVD）**——这是物理通道的天花板。

所以结论是：**意念进了手，没进卦。** 不是"没找到"，是量出来只有 7% 宽，
而要检出 7% 需要每组 220–2000 卦。

原始数据、离线探针、分析脚本与完整报告都在 [`docs/experiments/`](docs/experiments/)。
规范里的对应章节是 `§22 实测传递函数`。

</details>

<br/>

## <a id="tree"></a>⌘ 目录

```text
core/                      纯 JVM（领域 + 用例 + 端口 + 适配器）
  physics/                 接触生成 · 冲量求解 · 步进 · 参数
  capture/                 采样缓冲 · 判静 · 摘要
  session/                 六爻 · pending · 审计字段
  trace/                   .lytr 编解码 · manifest · 原子写
  application/             用例 · 去重 · 崩溃恢复 · port/ 出站端口
  divination/              四种爻值 · 六爻草稿 · 整体来源
  chart/                   京房八宫纳甲 · 干支历 · 世应六亲六神伏神
  reading/                 ReadingSession 纯状态机 · 快照端口与编解码
  ui/                      控制器 · 状态机 · 提交线程
app/                       Android 适配器 · 单向数据流 UI
  bootstrap/               AppGraph 组合根 · ViewModel 工厂
docs/ARCHITECTURE.md       分层、依赖矩阵与架构决策
assets/                    README 资源
```

<br/>

## <a id="roadmap"></a>→ 路线图

- [x] **v0.1** 采集 / 存储 / 状态机 / 真机验收
- [x] **v0.2** 刚体物理核 / 在线投掷 / 7 条真机夹具全部停稳
- [x] **v0.2.1** 崩溃恢复不重复记爻 / CI / lint 0 issues / APK 1.2 MB
- [x] **v0.2.2** 撤销公理 A8：每投独立，依大衍「合拢再分」/ 三钱「重摇」。
      规范升 v2.1，删 1 条偏差，统计协议回到 iid；43 卦真机数据归档进 `docs/data/`。
      **物理核一行未改**（黄金测试步数 6175 不变），`paramsHash` 变为 `23d4207a…`
- [x] **v0.4.0** 手动指定六爻（阴阳 × 动静，六爻齐全才可排盘）；摇卦结果只读直排盘
- [x] **v0.4.0** 京房八宫纳甲基础盘：四柱、月建日辰、旬空、本卦变卦、纳甲、六亲六神、世应、动爻、伏神
- [x] **v0.4.0** 架构重构：纯 `ReadingSession` 用例 · 显式组合根 · ViewModel 去业务化 · A1–A4 架构守卫
- [ ] 录制计时与缓冲收进纯 reducer
- [ ] 真机手感验收 + baseline profile

**已知边界**：排盘不做卦辞、用神选择与断语；不支持 1901 年前或 2099 年后的日期，不校正真太阳时；μ、e 未用真实卦数据标定；立币作废是产品选择，不是物理必然。

<br/>

## 许可

代码暂未指定开源许可证（保留所有权利）。内置字体 **Noto Serif SC** 与 **Noto Sans SC** 子集遵循 [SIL OFL 1.1](app/src/main/assets/licenses/OFL_NotoSerifSC.txt)（正文另见 [Noto Sans SC 许可](app/src/main/assets/licenses/OFL_NotoSansSC.txt)）。

<br/>

<div align="center">

<sub>请卦 · 以敬问之 · 墨夜青玉 + 古金 + 朱砂 · Kotlin × Compose</sub>

<br/><br/>

[![Star](https://img.shields.io/badge/%E7%82%B9%E4%B8%AA%20star-C9A45C?style=for-the-badge&logo=github&logoColor=white)](https://github.com/hinghals/liuyao)

</div>
