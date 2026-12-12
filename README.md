<div align="center">

<img src="assets/banner.svg" alt="六爻 · LIU YAO" width="100%" />

<br/>

**把真实铜钱的投掷搬进手机。**

`400 Hz 传感器` → `确定性刚体物理` → `六爻成卦`

<br/>

[![CI](https://img.shields.io/github/actions/workflow/status/hinghals/liuyao/ci.yml?style=for-the-badge&label=CI&logo=githubactions&logoColor=white&branch=main)](https://github.com/hinghals/liuyao/actions/workflows/ci.yml)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose](https://img.shields.io/badge/Compose-BOM%202026.09-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-26%20%E2%86%92%2037-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#run)
[![Tests](https://img.shields.io/badge/tests-152%20passing-3E7C6A?style=for-the-badge)](#quality)
[![Lint](https://img.shields.io/badge/lint-0%20issues-C9A45C?style=for-the-badge&logo=androidstudio&logoColor=white)](#quality)
[![Download](https://img.shields.io/badge/Download-APK%201.2%20MB-C9A45C?style=for-the-badge&logo=android&logoColor=white)](https://github.com/hinghals/liuyao/releases/latest)

<br/>

[**为什么**](#why) · [**怎么算**](#how) · [**架构**](#arch) · [**跑起来**](#run) · [**质量**](#quality) · [**路线图**](#roadmap)

<br/>

<sub>v0.2.2 · 六次投掷，一卦六爻</sub>

</div>

<br/>

## <a id="why"></a>✦ 不是一个随机数生成器

三枚铜钱、一个盒子、一根手指。摇一摇，松手，等它停。

每次停稳之后，手机把**原始 IMU 数据**、当时的**参数哈希**、**引擎版本**和整条轨迹的 **SHA-256** 一起写进磁盘。同一份轨迹重新跑一遍，永远得到同一卦；改一个参数，`paramsHash` 就会变，历史记录立刻能指认出"这一爻是哪版模型算的"。

> 卦不是算出来的，是投出来的。

**它刻意不做的事**

- 不生成卦名、不写卦辞、不做占断 —— 只出六个阴阳。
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
| 求解 | 三币互撞 + 六面墙，冲量求解器跑固定步长 | `dt = 1/2048` · 单投 ≈ 64 ms |
| 读面 | 停稳后按法向与 z 轴的夹角判阴阳，立币则整卦作废 | `abs(d) < 1e-3` 重摇 |

真机一次完整摇卦：`少阳 · 少阴 · 老阳 · 老阴 · 少阳 · 少阴`（六次全部正常停稳，零超时）

<br/>

## <a id="arch"></a>⟡ 一个纯 JVM 的核，一个很薄的壳

`core` 不知道 Android 存在，`app` 不含业务逻辑 —— 这条边界由测试守着，不靠自觉。

```mermaid
flowchart LR
  A["app<br/>Compose · 传感器装配"] --> B["core/ui<br/>状态机 · 控制器"]
  B --> C["core/physics<br/>接触 · 冲量 · 步进"]
  C --> D["core/session<br/>六爻 + 审计字段"]
  D --> E["core/trace<br/>.lytr · manifest · 原子写"]
```

| 模块 | 职责 | 一句话 |
| :-- | :-- | :-- |
| `core/physics` | 刚体求解 | 面接触用三点流形，推出速度封顶，静摩擦高于动摩擦 |
| `core/capture` | 采集 | 缓冲、截断、断流兜底、摘要 |
| `core/session` | 会话 | 六爻、pending、v1 → v2 迁移 |
| `core/trace` | 存取 | 二进制编解码 + manifest + 端口 |
| `core/application` | 用例 | 投掷、去重、崩溃恢复 |
| `app` | 壳 | Compose 渲染、传感器适配、`ViewModel` |

<details>
<summary><b>分层规则（CI 里跑，A1–A3）</b></summary>

<br/>

| 规则 | 断言 |
| :-- | :-- |
| A1 | `core` 不 `import android.*` / `androidx.*` |
| A1 | `physics` 不碰 `trace` / `session` / `ui` |
| A1 | `ui` 不依赖 `physics` |
| A2 | 领域层不出现文件系统类型 |
| A3 | `core` + `app` 单文件 ≤ 400 行 |

</details>

<br/>

## <a id="stack"></a>⚙ 技术栈

| 层 | 选型 | 版本 |
| :-- | :-- | :-- |
| 语言 | Kotlin（AGP 9 内置） | 2.5.0 |
| UI | Jetpack Compose + Material 3 | BOM 2026.09.00 |
| 构建 | AGP / Gradle / JDK | 9.5.3 / 9.9.3 / 27（产出 JVM 17 字节码） |
| 目标 | compileSdk / targetSdk / minSdk | 37 / 37 / 26 |
| 测试 | JUnit 5 + 真机轨迹夹具 | 152 tests |
| 体积 | R8 + resource shrink | release ≈ 1.2 MB |

<br/>

## <a id="run"></a>▶ 跑起来

> [!TIP]
> 不想编译？直接下载 [release APK](https://github.com/hinghals/liuyao/releases/latest)，`adb install -r liuyao.apk` 即可。

需要 **JDK 27** 与 **Android SDK 37**（`local.properties` 里的 `sdk.dir`）。

```bash
git clone https://github.com/hinghals/liuyao.git
cd liuyao

./gradlew :core:test              # 152 个测试，约 10 s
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

| 152 | 0 | ≤ 400 | 7 / 7 |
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
core/                      纯 JVM
  physics/                 接触生成 · 冲量求解 · 步进 · 参数
  capture/                 采样缓冲 · 判静 · 摘要
  session/                 六爻 · pending · 审计字段
  trace/                   .lytr 编解码 · manifest · 原子写
  application/             用例 · 去重 · 崩溃恢复
  ui/                      控制器 · 状态机 · 提交线程
app/                       Compose 壳 · 传感器 · ViewModel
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
- [ ] 录制计时与缓冲收进纯 reducer
- [ ] 真机手感验收 + baseline profile
- [ ] 卦名与变爻（可选，且默认关闭）

**已知边界**：六爻只表示阴阳，不含卦辞与占断；μ、e 未用真实卦数据标定；立币作废是产品选择，不是物理必然。

<br/>

## 许可

代码暂未指定开源许可证（保留所有权利）。内置字体 **Noto Serif SC** 子集遵循 [SIL OFL 1.1](app/src/main/assets/licenses/OFL_NotoSerifSC.txt)。

<br/>

<div align="center">

<sub>月下问爻 · 墨夜青玉 + 古金 + 朱砂 · Kotlin × Compose</sub>

<br/><br/>

[![Star](https://img.shields.io/badge/%E7%82%B9%E4%B8%AA%20star-C9A45C?style=for-the-badge&logo=github&logoColor=white)](https://github.com/hinghals/liuyao)

</div>
