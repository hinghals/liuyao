# 请卦 · 架构说明

> 状态：2026-12-23 已落地；本轮只重构架构，不改变摇卦、排盘、存储格式或界面行为。

## 1. 结论

请卦采用 **Clean / Hexagonal 的依赖倒置 + functional core / imperative shell + 单向数据流 + 显式组合根**。

这里的“先进”不是引入更多框架，而是让下面五件事同时成立：

1. **业务规则与 Android 解耦**：页面状态机、排盘规则、会话规则都能在纯 JVM 测试里直接运行。
2. **依赖只指向内层**：用例定义端口，文件、传感器、SharedPreferences 在更外层实现。
3. **只有一个装配点**：`app/bootstrap/AppGraph` 决定具体实现；ViewModel 与界面不创建基础设施。
4. **状态单向流动**：界面发意图 → 用例/状态机产生不可变状态 → ViewModel 投影 `StateFlow` → Compose 渲染。
5. **边界可执行**：依赖方向不是口头约定，而是 `ArchitectureTest` 中强制失败的规则。

没有引入 Hilt、Koin、事件总线、MVI 框架或额外 Gradle 模块：当前规模下它们带来的仪式和构建成本高于收益。

## 2. 依赖图

```mermaid
flowchart TB
  UI["app/ui · Compose"] --> VM["CaptureViewModel / ReadingViewModel"]
  VM --> R["core/reading · ReadingSession"]
  VM --> A["core/application · CastUseCase"]
  VM --> P["core/ui · CaptureController / 纯状态机"]
  R --> D["core 领域 · chart / divination / session / physics"]
  A --> D
  P --> D
  R --> RP["ReadingSnapshotRepository（端口）"]
  A --> AP["TraceRepository / SessionRepository（端口）"]
  AD["适配器 · trace / capture / Android SensorManager / SharedPreferences"] -. 实现 .-> RP
  AD -. 实现 .-> AP
  G["app/bootstrap · AppGraph"] --> VM
  G --> AD
  G --> D
```

允许的依赖方向：

```text
app/ui ──▶ ViewModel ──▶ core 用例 / 状态机 ──▶ 领域模型
                                  │
                                  ▼
                              出站端口 ◀── 适配器
                    组合根负责选择具体适配器并完成装配
```

禁止的方向：

- `core` 依赖 `android.*` / `androidx.*`；
- 用例依赖 `TraceStore`、`SessionStore`、`SharedPreferences` 等具体实现；
- `ViewModel` 直接计算排盘、导航、干支或读写文件；
- `app` 的非组合根代码自行创建存储与线程基础设施。

## 3. 分层与职责

| 层 | 位置 | 职责 | 不做什么 |
| :-- | :-- | :-- | :-- |
| 领域 | `core/physics`、`session`、`divination`、`chart` | 确定性物理、会话规则、爻值、排盘 | 不碰界面、文件、Android |
| 用例 | `core/application`、`core/reading` | 投掷编排、去重/恢复、手动与排盘页面状态机 | 不创建具体仓库、不读系统时钟 |
| 端口 | `core/application/port`、`reading/ReadingSnapshotRepository.kt` | 用用例的语言描述外部能力 | 不包含存储格式 |
| 适配器 | `core/trace`、`core/capture`、`app` 下 Android 实现 | 文件、编解码、传感器、触觉、SharedPreferences | 不决定业务规则 |
| 表现状态 | `core/ui`、`app` 的 ViewModel | 采集控制器、状态投影、意图转发 | 不直接落盘、不做排盘决策 |
| 组合根 | `core/domain` 之外的 `app/bootstrap/AppGraph.kt` | 选择实现、注入用例、管理一次性资源 | 不承载业务逻辑 |

`core` 仍在同一个 Gradle 模块内，按职责分包而不是为每个名词拆模块；将来若出现独立发布或编译隔离需求，可以沿现有端口边界拆模块而不改变用例 API。

## 4. 本轮落地的四个边界

### 4.1 端口归用例层，而不是存储层

`TraceRepository` 与 `SessionRepository` 从 `core/trace` 移到 `core/application/port`。
`TraceStore` / `SessionStore` 成为实现者。这样用例与 `ui` 控制器依赖的是“仓库能做什么”，而不是“文件仓库放在哪个包”。

`application` 仍复用轨迹 DTO 与编解码类型（`.lytr` 模型是当前内核的共享语言），但不再依赖任何文件存储适配器。

### 4.2 阅读页面从 ViewModel 收回纯用例

新增 `core/reading/ReadingSession`，集中拥有：

- 手动草稿、时间、月支/日干/日支；
- 请求冻结、排盘失败处理；
- `HOME ↔ MANUAL ↔ CHART` 的前进/回退规则；
- 右滑直达“最近一张盘”的规则（不重算、不改输入）；
- 页面快照恢复、旧 `CAST_CONFIRM` 快照迁移到排盘页；
- 只保存输入、恢复时由请求重算盘面的持久化口径。

依赖通过构造参数注入：

```kotlin
ReadingSession(
    snapshots = ReadingSnapshotRepository,
    clock = Clock,
    currentZone = () -> ZoneId,
    chartOf = (ChartRequest) -> Chart,
)
```

因此测试可以固定时间、固定时区、使用内存仓库并统计排盘次数。Android 的 `ReadingViewModel` 只剩 56 行：把 `ReadingSession.state` 投影成 `StateFlow`，逐项转发意图。

### 4.3 显式组合根

`LiuYaoApplication` 持有进程级 `AppGraph`；`MainActivity` 通过 `LiuYaoViewModelFactory` 获取两个 ViewModel。

`AppGraph` 是唯一可以同时看到具体实现与构造函数的地方：

- `TraceStore`、`SessionStore`、`ReadingPreferences`；
- `SensorManagerSource`、`ImpactHaptics`、`AndroidCommitExecutor`；
- `LiveRunner`、`ThrowCache`、`CastUseCase` 及其在线/缓存/离线回退策略。

每次真正创建 `CaptureViewModel` 时，图会创建一组新的队列、线程和在线模型；配置变更时 ViewModel 存活、工厂不再调用；真正销毁时 `onCleared` 关闭一次性资源。这样既避免在 Activity 里装配，也避免 Application 单例里保存已关闭对象。

### 4.4 展示组件按职责拆分

排盘行与位置徽标从 `ChartScreen.kt` 拆到 `ChartLines.kt`，满足“单文件 ≤ 400 行”的既有红线；Composable 名称、参数、颜色、间距和交互保持不变。

## 5. 运行时约束

### 线程

| 工作 | 所在线程 |
| :-- | :-- |
| 传感器回调、采集状态机、`StateFlow` 发布 | 主线程 |
| 在线物理推进 / 正式投掷求解 | `Dispatchers.Default` |
| 轨迹、manifest、会话落盘 | `liuyao-commit` 单线程 + 主线程回调 |
| 轨迹列表读取 | `Dispatchers.IO` |

`CastUseCase` 继续在锁外跑物理、锁内复查并提交；`ReadingSession` 由主线程单一所有者串行调用。

### 生命周期与前台常亮

- ViewModel 在配置变更时保留，真正销毁时释放采集器、在线模型与提交线程。
- `MainActivity.onResume` 添加 `FLAG_KEEP_SCREEN_ON`，`onPause` 先清理再交给系统；只在最前台常亮。
- 应用进程级图不持有短命协程或关闭后的资源。

### 兼容性

- 页面快照仍使用 `liuyao-reading-v1/v2` 单行编码，旧数据可读。
- 会话、轨迹、manifest、排盘规则版本与哈希口径未改。
- Compose 布局、手势和用户可见文案未因本次重构改变。

## 6. 架构适应度函数

`core/src/test/kotlin/com/liuyao/demo/arch/ArchitectureTest.kt` 是 CI 门禁：

| 规则 | 断言 |
| :-- | :-- |
| A1 / R1–R5 | `core` 不依赖 Android；`physics` 不碰存储 / JSON 助手；`ui` 不依赖 `physics`；`session` 不碰 IO |
| A2 | `physics` 不出现 `java.io.File` / `java.nio.file` |
| A3 | `core` + `app` 每个 Kotlin 文件 ≤ 400 行 |
| R6 | `application` 不依赖 `TraceStore` / `SessionStore` / `AtomicFile` / `Manifest` / `Json` |
| R7 | `reading` 不依赖 Android、`java.io`、`java.nio`、`trace`、`capture` |
| A4 / R8 | Android 非 `bootstrap` 代码不创建存储适配器或 `TraceCodec` |
| R9 | `ReadingViewModel` 不出现 `ChartEngine` / `GanzhiCalendar` / `ChartRequest` / `ChartSource` / 快照编解码 |
| R10 | ViewModel 不直接出现文件 / `SharedPreferences` IO |
| R11 | Android 非 `bootstrap` 代码不直接调用 `ChartEngine` / `GanzhiCalendar`，也不自行选择 `StubSolver` / `SystemTimeSource` |

新增规则时只扫描 import/package 行，因此结果确定、无外部依赖、失败可定位。行为兼容由现有物理黄金值、存储迁移、排盘、快照与新增 `ReadingSessionTest` 共同覆盖。

## 7. 有意不做的事

- **不重写技术栈**：Kotlin 2.5 / Compose / AGP 9 已满足需求；迁移到别的 UI 框架不是架构重构。
- **不引入 DI 框架**：组合根已经显式、可追踪；当前只有两个 ViewModel 与少量适配器。
- **不拆十个模块**：模块边界在没有独立构建/发布需求前只增加维护成本。
- **不加事件总线或通用状态容器**：现有单向数据流和纯状态机足够，额外抽象会降低可读性。
- **不改变产品行为**：不新增占卜功能、历史列表、断语、网络访问或后台任务。

## 8. 演进规则

1. 新外部能力先在用例层定义最小端口，再到外层实现并接入 `AppGraph`。
2. 新页面规则放进对应的纯会话/状态机；ViewModel 只保留投影与转发。
3. 新 Android 系统能力以窄接口适配器接入，不让 `core` 看到 Android 类型。
4. 触及 400 行前先按职责拆文件，不靠压缩空行或格式化绕过红线。
5. 每次边界调整同时更新架构测试与本文档；测试必须能指出违规文件与行号。
