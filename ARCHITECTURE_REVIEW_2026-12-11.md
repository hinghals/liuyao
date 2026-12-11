# 六爻 Demo 架构评审（2026-12-11）

> 评审对象：`C:\Users\hingh\Desktop\liuyao-demo`（core 47 个 Kotlin 文件、app 10 个、`core:test` 141 个测试、7 条真机夹具）。
> 本次只做评审；除一个临时探针测试（已删除）外，没有改生产代码。
> 基线：`gradle :core:test --rerun-tasks` 全绿（34 个测试套件 / 141 个测试，约 32 s）。
>
> **2026-12-11 修复状态**：P0-1（幂等事务）、P0-4（审计溯源）已修；P0-2（主线程 I/O）
> 已把收尾提交、重开/清轨迹、启动列表读取移出主线程；P0-3 已引入 `CaptureViewModel` + `StateFlow`、
> `LiveRunner.close`、scope 取消、开始按钮 gate 和写回复查；P1-1 已加
> `TraceRepository` / `SessionRepository` 端口；P1-3 的 A3 已扩到 core + app，`CoinArt`
> 已拆分，版本目录、CI workflow、R8/resource shrink、lint 0 issues 已完成；
> P1-4 的 `CoinField` 帧循环/draw 状态写入已修，UI 已加封闭 `CaptureStatus`，
> 采集阶段已抽出纯 `CaptureMachine`；git 仓库已初始化并打 `v0.2.1` tag。
> 录制计时/缓冲的完整 reducer、Gradle wrapper/detekt、baseline/macrobenchmark
> 和 P2 仍保留。修复细节见 `README.md` 的“v0.2.1 修复”。

---

## 0. 结论

**按“能上架、能长期演进”的顶级标准，还需要优化；但方向不是加框架，而是补四件事：提交事务、运行时所有权、审计账本、边界收口。**

如果只按 v0.1 Demo 的验收标准（A1–A7 通过、真机能摇出六爻），这个工程已经是 **8.5/10**：
内核纯 Kotlin、可注入、可回放、有黄金测试、有架构守门、有性能基准，文档甚至记录了“试过但被数据否掉的优化”。
但按“顶级架构”的四条判据——**变更成本低、失败可恢复、行为可解释、性能可预测**——它是 **6.8/10**：

| 维度 | 分数 | 判断 |
|---|---:|---|
| 领域建模与确定性 | 9.0 | trace + paramsHash + seed + golden digest，在线/离线等价性有测试；这是全仓最强的地方 |
| 可测试性与守门 | 8.5 | 注入点干净、141 个测试、变异检查记录；但守门规则有盲区（见 P1-6） |
| 数据完整性 | 6.0 | 原子写/fsync/内容寻址很扎实；但崩溃恢复有两个窗口，其中一个会**多记一爻**（已复现） |
| 运行时与生命周期 | 4.0 | 主线程做 fsync、协程作用域不取消、状态跨线程无同步、`solving` 不是状态机的一部分 |
| 可审计性 | 5.0 | 有哈希，但一爻只存 `outcome + trace_id`；换 Params 后无法解释旧卦属于哪个模型 |
| 性能 | 6.5 | 物理核做了三轮实测优化；但 UI 主线程 I/O、常驻帧循环、每步分配仍在 |
| 工程化/交付 | 4.0 | 没有 git、wrapper、CI、lint、版本目录；A3 规则不覆盖 app；R8 关闭 |
| 可演进性 | 6.0 | core 纯净，但 README 声称的 `domain/application/infrastructure` 分层并不存在，边界靠约定 |

一句话：**这是一个“内核接近生产级、外壳还是 Demo 级”的工程。** 下一阶段最值钱的不是 Hilt、不是 KMP、不是拆 8 个模块，而是把“一次投掷”做成一个幂等、可恢复、可审计的提交事务。

---

## 1. 评审基线

我读了 core 的全部主代码、app 的装配/UI/传感器适配、架构测试、参数哈希测试、真机夹具说明和 README。关键事实：

- `:core:test` 141 个测试全绿（34 个套件）；`slow` / `bench` 默认排除。
- 7 条真机轨迹夹具在 `core/src/test/resources/fixtures`，`RealDeviceTraceTest` 守着自洽性。
- `ArchitectureTest` 有“依赖方向 / 领域无文件系统 / 单文件 ≤400 行”三类守门，但只扫 `core/src/main/kotlin`。
- 当前目录不是 git 仓库（`git status` → `not a git repository`），也没有 `.github/`、`gradle/wrapper`、`libs.versions.toml`、detekt/ktlint。
- `app` 的 release 明确关闭 R8（`isMinifyEnabled = false`），APK 在 `dist/`。

**一个已复现的 P0 缺陷**（临时探针，跑完已删除）：

```
lines after first=1
resumed=Cast(line=CastLine(outcome=7, traceId=e085fa908a4f841d), ...)
lines after resume=2
persisted lines=2
```

场景：`CastUseCase.cast()` 里先 `sessions.save(session)`，再在锁外 `sessions.savePending(null)`。如果进程恰好死在两者之间，重启后 `resumePending()` 会把同一条轨迹再投一次，六爻变七爻（或重复一爻）。这不是理论问题：`pending.json` 与 `session.json` 是两次独立原子写，中间没有事务。

---

## 2. 四条判据

“顶级架构”不等于更多层、更多框架。对这个产品，我会用四条判据：

1. **变更成本**：换存储、换传感器、换物理核、加第七爻/变爻，要改几处？
2. **失败可恢复**：掉电、杀进程、磁盘满、传感器掉线，用户会看到什么？数据会错吗？
3. **行为可解释**：三个月后能否回答“这一爻为什么是 7？当时用的哪个模型？”
4. **性能可预测**：主线程有没有不可控的 fsync/GC/全屏重组？长尾从哪里来？

下面按这四条展开。

---

## 3. 已经做对的（重构时不要丢）

1. **纯 Kotlin 内核 + 明确注入点**：`SensorSource`、`TimeSource`、`TraceStore`、`Solver`、`simulate` 都可替换。`core` 不依赖 Android，这是 141 个测试能跑在 JVM 上的根因。
2. **确定性链完整**：`trace` 内容哈希 → `paramsHash` → 投掷种子 → 黄金摘要。`LiveThrowTest` 守着“在线/离线逐位一致”，`EngineReplayTest` 守着同输入同摘要。
3. **存储的失败模型想得很清楚**：`AtomicFile` 的 tmp → fsync → rename → 目录 fsync；manifest 是缓存不是真相；内容寻址天然幂等；幽灵条目会剪；session 解析全有或全无。这些是很多生产 App 都做不到的。
4. **架构守门 + 变异检查**：`ArchitectureTest` 把依赖方向变成 CI 的一部分；README 记录了“改坏哪里、哪条测试会红”。这是文化资产。
5. **性能决策有数据**：接触池、墙面切向基、单调游标、冲量矩阵化、块求解摩擦，都有前后对比；连“缓存体坐标力臂反而更慢”这种反直觉结论都记了。
6. **Θ 偏差记录**：18 条已知差异写进 `Params.deviations` 并进哈希。这是“隐藏干预 = 架构债”的正确认识。

**结论：不要推倒重来。** 真正要补的是外壳和事务，不是内核。

---

## 4. P0：会写坏数据 / 会 ANR / 会泄漏

### P0-1 会话提交不是幂等的（已复现，最高优先级）

**证据链**

- `CastUseCase.cast()`：入口检查 `session.complete` 与 `lastTraceId`，然后**锁外**跑物理，最后持锁 `session.acceptThrow` → `sessions.save(session)`；锁外再 `sessions.savePending(null)`。见 [CastUseCase.kt](core/src/main/kotlin/com/liuyao/demo/application/CastUseCase.kt#L90-L125)。
- `SessionStore` 把会话和待投标记放在两个文件：`session.json` 与 `pending.json`，各自原子写。见 [SessionStore.kt](core/src/main/kotlin/com/liuyao/demo/trace/SessionStore.kt#L29-L98)。
- `CastUseCase` 只记内存里的 `lastTraceId`，不检查 `session.lines` 里是否已有这个 `traceId`。见 [CastUseCase.kt](core/src/main/kotlin/com/liuyao/demo/application/CastUseCase.kt#L45-L58)。

**两个崩溃窗口**

| 崩溃点 | 后果 |
|---|---|
| 轨迹已落盘、`pending.json` 还没写 | 这一爻永远不会被补投；轨迹成孤儿，用户少一爻且无提示 |
| `session.json` 已写、`pending.json` 还没清 | 重启后 `resumePending()` 再投一次；**同一爻重复，六爻变七爻**（探针已复现） |

**为什么现有测试没抓到**：43j 测的是“pending 落盘后重启能补投”，43k 测的是“补投失败保留标记”，没有测“已经记过但又看到 pending”的幂等场景。见 [CastUseCaseTest.kt](core/src/test/kotlin/com/liuyao/demo/application/CastUseCaseTest.kt#L159-L189)。

**修法（按彻底程度排序）**

1. **最小修**：`cast()` 在入口和写回前都检查 `session.lines.any { it.traceId == traceId }`，命中返回 `Rejected`；`shouldCast()` 也改成从 session 派生，删掉 `lastTraceId`。这能消掉重复，但消不掉“轨迹已存、pending 未写”的丢爻窗口。
2. **推荐修**：把 `pending` 放进 `session.json`（schema v2），一次原子写完成“记爻 + 清 pending”；启动时 `pending` 指向的轨迹若不存在，清掉并报告，而不是永久失败。
3. **目标态**：manifest 作为唯一账本——每条 trace 条目带 `cast` 结果（或 null），`Session` 只是“最近六条已 cast 条目”的投影；一次 manifest 原子写就是一个状态转移。这能同时消掉两个窗口，并天然支持审计（见 P0-4）。代价是要重做 `SessionStore` 与 `TraceStore` 的边界，但比在每个调用点打补丁干净。

**验收**：新增三条测试——崩溃窗口重复、轨迹缺失、并发 cast；跑完必须 `session.lines.size <= 6`，且同一 `traceId` 至多一条。

---

### P0-2 主线程做磁盘 I/O 和统计

**证据链**

- `SensorManagerSource` 把所有样本 `handler.post` 到主线程。见 [SensorManagerSource.kt](app/src/main/java/com/liuyao/demo/capture/SensorManagerSource.kt#L42-L59)。
- 主线程的 `onSample` → `onWhileSettling` → `finalize()`。见 [CaptureController.kt](core/src/main/kotlin/com/liuyao/demo/ui/CaptureController.kt#L304-L381)。
- `finalize()` 在 `onSample` 的调用栈里同步做：
  - `ShakeStats.compute`（分配 + 排序每流 2.4 万个间隔）；
  - `TraceStore.save`：编码（60 s 轨迹约 768 KB）、写 tmp、`fd.sync()`、rename、目录 fsync、**回读整文件再算 SHA-256**、再写 manifest + fsync；
  - `recordSolution`：**第二次 manifest 原子写 + 第二次 fsync**；
  - `store.list()`：再读 manifest + 扫目录。
- 另外 `cast.noteSaved`（写 `pending.json`）和 `cast.reset`（写 `session.json`）也在主线程的 `LaunchedEffect` / 点击回调里，各带一次 fsync。见 [MainActivity.kt](app/src/main/java/com/liuyao/demo/MainActivity.kt#L213-L260)。

**影响**：这一投结束时正好是用户盯着屏幕看卦象的时刻；慢盘上多次 fsync（轨迹一次、manifest 两次）+ 768 KB 读写可以轻松超过 16 ms 一帧，表现为“卡一下”，极端情况 ANR。README 说“物理在 `Dispatchers.Default` 上跑，不卡主线程”只对物理成立，**提交不在**。

**修法**：把“采集”和“提交”分开。

- `CaptureController` 只负责状态机，产出 `Trace` 后发一个事件；
- 新增 `CompleteThrowUseCase`，在 `Dispatchers.IO` 上做“存轨迹 → 写 pending → 跑物理（Default）→ 写 session（一次）→ 清 pending”；
- UI 增加 `COMMITTING` 阶段，按钮显示“正在落盘…”；
- 提交必须 **不可取消**（离开页面也要写完）且 **幂等**（重复执行不产生第二爻）；
- 合并 manifest 写：`store.save` 与 `recordSolution` 一次完成，或直接删掉 `StubSolver` 这条支路（见 P2-4）。

**验收**：debug 包开 `StrictMode.detectDiskWrites()`，主线程零磁盘写；`CaptureController` 的单测不再需要真实目录。

---

### P0-3 运行时所有权：Activity 在当容器，协程没人收

**证据链**

- `MainActivity.onCreate` 里创建 `LiveRunner`、`CastUseCase`、两个 `CoroutineScope(Dispatchers.Default)`；`LiveRunner` 自己在 `init` 里起一个 `scope.launch { while(true) queue.take() }`。见 [MainActivity.kt](app/src/main/java/com/liuyao/demo/MainActivity.kt#L71-L133) 与 [LiveRunner.kt](app/src/main/java/com/liuyao/demo/LiveRunner.kt#L29-L73)。
- 这些 scope 都没有 `cancel()`；`DisposableEffect` 只调 `controller.shutdown()` 停传感器。见 [MainActivity.kt](app/src/main/java/com/liuyao/demo/MainActivity.kt#L231-L234)。
- `CastUseCase.session` 是普通 `var`；主线程 `cast.session.lineLabels()` / `lines.size` 与后台 `acceptThrow` 的写没有同步。见 [CastUseCase.kt](core/src/main/kotlin/com/liuyao/demo/application/CastUseCase.kt#L44-L45) 与 [MainActivity.kt](app/src/main/java/com/liuyao/demo/MainActivity.kt#L112-L113)。
- `solving` 是旁路 boolean，不是 `CapturePhase` 的一部分；按钮的 `enabled = canStart && phase == IDLE`，而 `canStart` 不含 `!solving`。见 [CaptureScreen.kt](app/src/main/java/com/liuyao/demo/ui/CaptureScreen.kt#L136-L159) 与 [MainActivity.kt](app/src/main/java/com/liuyao/demo/MainActivity.kt#L247-L248)。所以“正在解这一爻”时按钮仍然可点，用户可再摇一次。

**由此产生的并发后果**：两个 `cast()` 可以同时进入（入口检查都通过），各自锁外跑物理，再先后写回：

- 第 5 爻时两个并发 cast：第一个把第 6 爻记进去；第二个在 `acceptThrow` 里因 `size == 6` 不追加，但 `cast()` 仍返回 `Cast`，违反“返回即事实”；
- 0 爻时两个并发 cast：爻序按物理完成顺序而不是摇动顺序落盘，卦序可能颠倒；
- 主线程读 `session.lines` 与后台写之间没有 happens-before，UI 可能读到旧列表。

**修法**：

- 引入 `CaptureViewModel`（`viewModelScope`）拥有 `LiveRunner`、`CastUseCase`、`StateFlow<CaptureUiState>`；
- 传感器回调 → 单一 `CaptureActor`（单线程 dispatcher）→ 状态机；UI 只 collect，不直接读可变对象；
- `onCleared` 里 `live.close()`、取消所有 scope；
- 把 `SOLVING/COMMITTING` 做成显式 phase，所有入口（开始、重开、补投）都在 reducer 里做前置条件；
- `CastUseCase` 内部改成不可变 `SessionState` + `Mutex`/单写者，写回前重新检查 `complete` 与 `traceId` 重复。

**注意**：Manifest 锁了 portrait，旋转不会重建 Activity，所以这个泄漏在“转屏”路径上不明显；但进程死亡、分屏/折叠屏、返回后台再回来仍会触发。A6 的“未重建”不能当成“没有生命周期问题”的证据。

---

### P0-4 结果溯源断链：一爻只有 `outcome + traceId`

**证据链**

- `CastLine` 只存两个字段。见 [Session.kt](core/src/main/kotlin/com/liuyao/demo/session/Session.kt#L16-L25)。
- `SessionStore` 只写 `outcome` 和 `trace_id`，schema `version: 1`。见 [SessionStore.kt](core/src/main/kotlin/com/liuyao/demo/trace/SessionStore.kt#L29-L42)。
- `ThrowResult` 有 `inputSha256`，但**在线路径是空的**：`LiveThrow.settle(inputSha256: String = "")`，`LiveRunner` 调 `model.settle()` 不传。见 [LiveThrow.kt](core/src/main/kotlin/com/liuyao/demo/physics/LiveThrow.kt#L90-L94) 与 [LiveRunner.kt](app/src/main/java/com/liuyao/demo/LiveRunner.kt#L98-L119)。
- 没有 `paramsHash`、`seed`、`throwIndex`、`engineVersion` 落进会话。

**影响**：README 反复强调“模型一变，历史结果作废”“每次改模型都要重跑夹具”，但磁盘上没有“这条旧卦属于哪个模型”的标记。三个月后你只能看到 `outcome=7` 和一条轨迹，无法判断它是在 `paramsHash=699c…` 还是新哈希下算出来的，也无法复现。对“六爻”这种以结果可信为卖点的产品，这是产品级缺口，不是锦上添花。

**修法**：

```kotlin
data class CastRecord(
    val traceId: String,
    val outcome: Int,
    val seed: Long,
    val throwIndex: Int,
    val paramsHash: String,
    val engineVersion: String,
    val branches: Int,
    val tauSteps: Int,
    val traceDigest: Long,
    val createdAtNs: Long,
)
```

- `Session` 持有 `List<CastRecord>`；`SessionStore` 升 v2，带迁移（v1 旧数据补 `paramsHash = "legacy"` 或拒绝并提示）；
- `LiveRunner` 把 `PhysicsApi.fingerprint(trace)` 传给 `settle`，让在线/离线的 `inputSha256` 一致；
- `paramsHash` 从 internal 提为可注入的 `paramsHashOf(params)`，application 层写记录时取；
- 更彻底：`session.jsonl` 追加式账本，每行一条 `CastRecord`，重放即得会话；文件小、追加写、天然审计；六条上限在重放时裁剪。

**验收**：给定 `trace + paramsHash + seed + throwIndex`，在任意机器上能重算出同一 `CastRecord`（同 runtime 内）；旧会话能显示“由哪个 paramsHash 产生”。

---

## 5. P1：结构性缺口

### P1-1 “分层”是文档里的，不是代码里的

README 的“分层（架构重构后）”画了 `domain / application / infrastructure`，但实际包是 `physics / capture / session / trace / ui`，没有 `domain`、`application`、`infrastructure` 目录。更实质的问题：

- `ui.CaptureController` 直接 import `TraceStore`、`TraceFlags`、`SensorRanges`、`Solver`，并在 `finalize()` 里 `store.save` / `store.recordSolution` / `store.list`。**UI 层在干 application + infrastructure 的活。**
- `CastUseCase` 也在编排“读轨迹 → 跑物理 → 记爻 → 落盘”，和 `CaptureController.finalize` 是两条并行的提交路径。
- `Session` 构造函数有一个**从未使用**的 `thrower` 参数，默认值还是 `Engine::simulateThrow`；这既让 domain 依赖物理入口，又是死代码。见 [Session.kt](core/src/main/kotlin/com/liuyao/demo/session/Session.kt#L35-L38)。grep 全仓没有任何调用方传第二个参数。
- `app` 并不是“只看见 `Params` 一个 physics 类型”：`LiveRunner` 直接用 `LiveThrow`、`ThrowResult`、`CoinPose`，`CoinArt` 直接用 `Quat`、`Vec3`、`rotate`。README 的说法与代码不符。

**修法**：先做包边界 + 端口，不急着拆 Gradle 模块。

```
ui/            CaptureController 只做状态机；不 import trace.*
application/   CastThrowUseCase / CompleteThrowUseCase / ResetSession / ResumePending
ports/         TraceRepository, SessionRepository, SensorSource, SettleGate, Clock
infrastructure/ FileTraceRepository, FileSessionRepository, SensorManagerAdapter
```

- `CaptureController` 通过 `SettleGate` 问“停了吗”，通过 `TraceRepository` 存轨迹，不再直接碰 `File`。
- `CompleteThrowUseCase` 成为唯一提交入口；`CastUseCase` 可以合并进去。
- 删掉 `Session.thrower`，domain 只依赖 `ThrowResult`、`Params`、`Faces`。
- 等出现第二个 feature / 第二个平台 / 多人并行时，再把 `ports+infrastructure` 拆成 Gradle 模块；现在拆是负收益。

### P1-2 状态机是 enum + 四个 boolean，非法状态可表示

`CapturePhase` 只有 `IDLE / RECORDING / TAIL`，但实际还有 `waitingForMotion`、`solving`、`sensorReady`、`voided` 四个旁路标志，散落在 `CaptureUiState`、`CaptureController`、`MainActivity` 三层。结果就是 P0-3 里的“solving 时还能开始”。这类 bug 不可能靠加 `if` 修干净，因为非法状态是类型系统允许的。

**修法**：sealed interface / sealed class：

```kotlin
sealed interface CaptureState {
    data object Idle : CaptureState
    data class WaitingForSensor(val sinceMs: Long) : CaptureState
    data class WaitingForMotion(val startedAtNs: Long) : CaptureState
    data class Recording(val startedAtNs: Long, val elapsedUs: Int) : CaptureState
    data class Settling(val trace: Trace) : CaptureState
    data class Committing(val traceId: String) : CaptureState
    data class Error(val message: String, val retry: (() -> Unit)?) : CaptureState
}
```

转移函数是纯函数，单测覆盖每条边；Compose 只 `when(state)`。这比“加一个 `@Immutable` 注解”更能消灭 UI 状态 bug。

### P1-3 工程化/交付：没有 VCS、wrapper、CI、lint、版本目录

这不是“代码架构”，但它决定架构能不能被守住：

- 当前目录不是 git 仓库；没有 CI；没有 `gradle/wrapper`；没有 `libs.versions.toml`；没有 detekt/ktlint；`app` 没有 `allWarningsAsErrors`；`ArchitectureTest` 只扫 core。
- 直接后果：`CoinArt.kt` **469 行**，超过项目自己的 400 行规则，但 A3 不扫 app，所以没人红；`CaptureScreen` 里有未使用的 import；app 的警告不会打断构建。
- release 关闭 R8（`isMinifyEnabled = false`），没有 baseline profile，没有 macrobenchmark；启动靠 `MainActivity` 里手工 `warmUpTrace()` + 两次物理来“预热 JIT”。这在 Demo 可以，在顶级工程里应该由 baseline profile 解决。

**修法（按顺序）**：

1. `git init` + 首次提交 + `.gitignore` 已有；把 `dist/*.apk` 从版本库排除（现在不是 git，但将来别把 8 MB APK 提进去）。
2. `gradle wrapper --gradle-version 9.9.3`，提交 wrapper；CI 与本地用同一个 Gradle。
3. `gradle/libs.versions.toml` 收敛 AGP/Kotlin/Compose/JUnit 版本。
4. GitHub Actions / 本地脚本：`:core:test`、`:app:assembleDebug`、`:core:slowTest`（nightly）、A3 扫描全仓。
5. detekt 或 ktlint + `allWarningsAsErrors` 扩到 app。
6. debug 开 StrictMode（磁盘/线程），把 P0-2 变成可回归的测试。

### P1-4 Compose/UI 运行时：常驻帧循环 + 每帧写 snapshot state

`CoinField` 有两个问题，读代码就能确认：

- `LaunchedEffect(Unit) { while (true) { withFrameNanos { tick += dt } } }` **无条件**跑，即使 `alpha == 0`、铜钱不可见、甚至没有模型，也每帧 `tick` 一次并触发 `Canvas` 重绘。见 [CoinField.kt](app/src/main/java/com/liuyao/demo/ui/CoinField.kt#L41-L50)。
- `frameCostNs` / `frameCount` 是 `mutableLongStateOf` / `mutableIntStateOf`，却在 **draw 阶段** `+=`。见 [CoinField.kt](app/src/main/java/com/liuyao/demo/ui/CoinField.kt#L88-L104)。这至少是每帧无谓的 snapshot 写入/失效，严重时会触发额外重组；性能统计应该在 `PERF_LOG` 开启时用普通 `Long` 局部变量，或 `remember` 的非 state 容器。

另外 `MainActivity` 在 RECORDING/TAIL 每 16 ms `sync()` 一次，`sync()` 里 `cast.session.lineLabels()` 每次都新建 `List<String>`；`CaptureUiState` 带多个 `List` 字段，即使开了 strong skipping，也会因为实例变化而失去跳过。见 [MainActivity.kt](app/src/main/java/com/liuyao/demo/MainActivity.kt#L271-L277)。

**修法**：

- `CoinField` 的帧循环按“是否可见/是否在摇”启停；不可见时不读 `tick`、不重绘；
- 性能统计用普通变量，或只在 debug flag 下写；
- 传感器数据在专用线程处理，UI 只以 60 Hz 发布不可变快照；
- `CaptureUiState` 用 `@Immutable` + 持久化集合，或拆成多个小的 `State`，让“爻列表”和“motion”分别失效；
- 文案/状态派生用 `derivedStateOf`，不要在 60 Hz 循环里重算。

### P1-5 失败路径：`finalize` 没有 catch，磁盘满会崩

`CaptureController.finalize()` 里 `store.save`、`store.recordSolution`、`store.list` 都没有 try/catch。见 [CaptureController.kt](core/src/main/kotlin/com/liuyao/demo/ui/CaptureController.kt#L357-L381)。磁盘满、manifest 写失败、目录不可写时，异常会从 `onSample` 一路抛到主线程，直接崩溃；而且此时轨迹可能已写、session 未写，状态不一致。

`CastUseCase.reset()` 则相反：`sessions.save` 失败被静默吞掉，内存清零、磁盘还是旧卦；用户以为重开了，下次启动又回来。见 [CastUseCase.kt](core/src/main/kotlin/com/liuyao/demo/application/CastUseCase.kt#L127-L140)。

**修法**：提交用例返回 `Result`/sealed `CommitError`；UI 进入 `Error` 状态并提供重试/导出；`reset` 失败要回滚内存或明确提示；所有“提交”操作统一走一个事务边界。

### P1-6 测试守门有盲区

- `ParamsHashTest` 的 30c 声称“任一字段改动都会改变哈希”，但 32 个 variant 里**没有 `holeSide`，也没有 `spinFrictionGain`**；`assert 32` 是手写常量，不是反射。把 `ParamHash` 里这两行删掉，30c 仍会绿。见 [ParamsHashTest.kt](core/src/test/kotlin/com/liuyao/demo/physics/ParamsHashTest.kt#L69-L107) 与 [ParamHash.kt](core/src/main/kotlin/com/liuyao/demo/physics/ParamHash.kt#L32-L67)。
- `ArchitectureTest` 只扫 core；A3 管不到 `CoinArt`（469 行）。
- 没有 UI/instrumentation 测试；README 已承认 M4b 放弃 Robolectric，但代价是“文案绑错/点击没接上只有真机发现”。
- 没有崩溃一致性测试（P0-1 的探针就是缺口）、没有并发 cast 测试、没有“主线程零磁盘写”测试。

**修法**：30c 改成反射遍历 `Params` 的构造参数，或至少显式列出 `holeSide`/`spinFrictionGain` 并加注释；A3 的 `srcRoot` 扩到 `app/src/main/java`；把 P0 的三个场景写成回归测试；CI 里跑 `:app:assembleDebug` 至少保证接线能编译。

---

## 6. P2：增量优化（做了更好，不做不阻塞）

### P2-1 物理热路径仍有分配

- `Stepper.step()` 每步 `BooleanArray(state.coins.size)`。见 [Stepper.kt](core/src/main/kotlin/com/liuyao/demo/physics/Stepper.kt#L58-L80)。
- 每个墙接触 `state.coins.indexOfFirst { it === c.a }`，可以预计算 coin 索引。见 [Stepper.kt](core/src/main/kotlin/com/liuyao/demo/physics/Stepper.kt#L72-L79)。
- `ThrowRunner.stateBytes` 每 16 步 `ByteBuffer.allocate` + `ByteArray`。见 [ThrowRunner.kt](core/src/main/kotlin/com/liuyao/demo/physics/ThrowRunner.kt#L42-L59) 与 [ThrowRunner.kt](core/src/main/kotlin/com/liuyao/demo/physics/ThrowRunner.kt#L104-L123)。

这些都可以在**不改变浮点顺序**的前提下复用缓冲区（digest 字节完全一样，黄金值不会变）。但项目自己的教训是对的：**先测再改**，别为了“少算”破坏 JIT 标量替换。

### P2-2 存储的重复扫描/哈希

- `TraceStore.save` 写完后 `target.readBytes()` 再算一次 SHA-256（为了登记“真正落盘的那份”）。见 [TraceStore.kt](core/src/main/kotlin/com/liuyao/demo/trace/TraceStore.kt#L45-L63)。
- `entries()` 每次 `list/save/verify` 都读 manifest + 扫目录；`finalize` 一次投掷会触发 `save`（内部 entries）、`recordSolution`（entries）、`list`（entries）三轮。见 [TraceStore.kt](core/src/main/kotlin/com/liuyao/demo/trace/TraceStore.kt#L141-L160)。
- `ThrowCache` 的 key 每次 `get/put` 都对整条 trace 做 SHA-256；离线回退时 `Engine` 还会再算一次。可以直接用 `traceId`/manifest 里的 `sha256` 做 key。见 [ThrowCache.kt](core/src/main/kotlin/com/liuyao/demo/application/ThrowCache.kt#L33-L35)。

6 条轨迹时这些都不痛；如果将来保留历史（1000 条），`list()` 会变成 O(n) 读 manifest + 目录扫描，需要内存索引/增量更新。

### P2-3 可观测性

现在错误只进 `Log`；`CastOutcome.Failed` 在 `MainActivity` 只打日志，UI 没有失败态；`branches`/`tauSteps` 不展示。对一个“物理核可能超时/立着/饱和”的产品，应该有一个本地事件账本（不联网）：

```
trace_saved, pending_set, cast_start, cast_done(outcome, tau, branches, ms),
cast_failed(reason), session_reset, sensor_restart
```

它同时服务于调试、审计和用户支持；比加 Crashlytics 更符合“无网络/隐私”的产品约束。

### P2-4 删掉 v0.1 的 `StubSolver` 支路

`finalize()` 里 `store.recordSolution(entry.id, solver.solve(entry.sha256))` 只是把 `{"shaky_hash": ...}` 写进 manifest，多一次 fsync，对 v0.2 没有任何价值；`Solution` 还是自由文本。建议删除，或把它替换成 P0-4 的类型化 `CastRecord`。见 [Solver.kt](core/src/main/kotlin/com/liuyao/demo/solver/Solver.kt#L5-L18) 与 [StoredTrace.kt](core/src/main/kotlin/com/liuyao/demo/trace/StoredTrace.kt#L5-L14)。

### P2-5 产品/隐私/无障碍

- `AndroidManifest.xml` 没有 `android:allowBackup="false"`，也没有 `dataExtractionRules`；默认云备份可能把 `filesDir` 里的轨迹/会话备份走。见 [AndroidManifest.xml](app/src/main/AndroidManifest.xml#L11-L23)。对一个“离线、不联网”的产品，应该显式声明备份策略。
- 文案全硬编码在 Compose 里（`"六爻 · 摇与记"`、`"正在唤醒传感器…"` 等），没有 `strings.xml`；做国际化/文案校对会很痛。
- Canvas 画的铜钱、卦象没有 contentDescription/语义；屏幕阅读器读不到“第几爻、阴/阳”。如果目标用户包含视障，至少给卦象加语义节点。
- `screenOrientation="portrait"` + 无 `configChanges`：A6 靠 portrait 避免了重建，但分屏/折叠屏仍会重建；ViewModel 仍然值得做。

### P2-6 文档漂移

- README 说“112 个测试”，实际 141；说“Θ 现在 17 条”，实际 18（`ParamsHashTest` 已断言 18）。
- README 的“分层”目录与真实包结构不符（P1-1）。
- `Engine.kt` 顶部还写着“M0 是骨架：跑固定步数的空 step”，但它早已是完整投掷入口。见 [Engine.kt](core/src/main/kotlin/com/liuyao/demo/physics/Engine.kt#L9-L14)。
- `ParamHash.kt` 第 67 行缩进不一致（小问题，但说明手写清单容易漂）。

文档是资产，但“手写数字”会腐烂。测试数、Θ 条数、文件行数应该由脚本/测试生成或校验。

---

## 7. 目标架构

```
app/
  LiuYaoApp / AppGraph            手工装配（一个屏幕，不需要 Hilt）
  MainActivity                    只 setContent + 生命周期转发
  CaptureViewModel                viewModelScope；拥有 LiveRunner/CastUseCase
  ui/                            stateless Compose；只读 UiState、只发 Intent
core/
  domain/                        Trace, CastRecord, Session, Params, Faces（零 IO/Android）
  application/                   CastThrow, CompleteThrow, ResetSession, ResumePending
  ports/                         TraceRepository, SessionRepository, SensorSource, SettleGate, Clock
  infrastructure/                FileTraceRepository, FileSessionRepository, SensorManagerAdapter
  physics/                       Engine（纯计算，internal）
```

**六条规则**：

1. **domain 零 IO/Android**；application 拥有事务；infrastructure 只做适配；ui 不碰存储。
2. **一个可变状态只有一个所有者**；跨线程只传不可变快照。
3. **每次状态转移一次原子写**；提交幂等，键是 `traceId`。
4. **提交在 IO/Default 上跑**，UI 只观察 `StateFlow`；提交不可取消。
5. **每条 `CastRecord` 带 provenance**：`traceId + paramsHash + seed + throwIndex + engineVersion`。
6. **失败是状态**：`Error(message, retry)`，不是 `Log.e` + 崩溃。

**一次投掷的事务序列（目标态）**：

```
sensor thread
  └─> CaptureActor（单写者）
        └─> TraceSnapshot
              └─> CompleteThrow (IO, NonCancellable)
                    ├─ save trace (content-addressed, idempotent)
                    ├─ write pending（与 session 同一份文件，或 manifest 条目标记）
                    ├─ physics (Default)
                    └─ append CastRecord + clear pending（一次原子写）
                          └─> StateFlow<UiState> → Compose
```

崩溃语义：

| 崩溃点 | 结果 |
|---|---|
| trace 落盘前 | 没有副作用 |
| trace 落盘后、pending 前 | 启动扫描 manifest 的未 cast 条目，补投 |
| pending 后、physics 前 | 补投 |
| physics 后、commit 前 | 补投（幂等，不会重复） |
| commit 后、清 pending 前 | pending 与 commit 在同一次写里，不存在这个窗口 |

---

## 8. 路线图（按投入产出排序）

### 第 0 步：半天，先止血

- 修 P0-1 最小版：`cast()` 入口 + 写回前都检查 `session.lines.any { traceId }`，删 `lastTraceId`；`shouldCast()` 从 session 派生。
- 加三条回归测试：崩溃窗口重复、并发 cast、轨迹缺失。
- 跑 7 条真机夹具，确认 `[27, 66, 87, 20]` 与黄金摘要不变。

### 第 1 步：1–2 天，补运行时

- `CaptureViewModel` + `StateFlow`；`LiveRunner.close()`；`onCleared` 取消所有 scope。
- 把 `finalize` 的存储/统计移到 `CompleteThrowUseCase`（IO），UI 加 `COMMITTING` phase。
- 开始按钮加 `!solving` / phase 约束；写回前重新检查 `complete` 与重复。
- debug StrictMode：主线程磁盘写直接失败。

### 第 2 步：1–2 天，补审计

- `CastRecord` + `SessionStore` v2（或 `session.jsonl`）；迁移旧 v1。
- `LiveThrow.settle` 传入 trace fingerprint，在线/离线 `inputSha256` 一致。
- `paramsHash` 写进每条记录；UI/调试页能显示“本卦模型哈希”。

### 第 3 步：2–3 天，补边界与工程化

- `ports` + `CompleteThrowUseCase`；`CaptureController` 只做状态机；删 `Session.thrower`、`StubSolver` 支路。
- sealed `CaptureState`；转移函数纯测。
- git + wrapper + version catalog + CI（test/assemble/slow nightly）+ detekt/ktlint + A3 扫 app。
- 可选：R8 + baseline profile + macrobenchmark；debug StrictMode 进 CI。

### 第 4 步：可选，性能/体验

- `CoinField` 帧循环按可见性启停；移除 draw 里的 snapshot state 写。
- 物理缓冲区复用（先 benchmark）；存储索引/缓存；`ThrowCache` 用 traceId。
- 无障碍/strings.xml/备份策略；本地事件账本。

**不要一次性全做。** 第 0–2 步做完，架构分从 6.8 到 8.5；第 3 步决定它能不能被团队长期维护；第 4 步是体验税。

---

## 9. 不建议做的事

| 诱惑 | 为什么不 |
|---|---|
| 上 Hilt/Koin | 一个屏幕、一个 `AppGraph` 足够；DI 框架会把编译期和阅读成本带进来，收益接近零 |
| 立刻拆 8 个 Gradle 模块 | 没有第二个 feature/第二个平台；先做包边界 + 端口 + fitness function，等团队/平台真的分叉再拆 |
| 把 `Json` 换成 kotlinx.serialization | 二进制/JSON 格式是审计链的一部分，手写 codec 的“格式进 Θ”是资产；换库只会引入格式漂移 |
| 物理核重写成 ECS/数据导向 | 现在 64 ms/投掷，瓶颈在主线程 I/O 和 UI，不在物理；先修 P0-2，再决定要不要为 10% 重写数学 |
| 上 KMP | 只有 Android 一个目标；`trace`/`Hash` 用了 `java.io`/`java.nio`，现在做 KMP 是纯成本。等 iOS/桌面是真实需求再隔离平台层 |
| 为了“Clean Architecture”造 `domain/application/infrastructure` 目录但不改依赖 | 目录名不产生架构；依赖方向和所有权才产生。宁可包少一点，规则硬一点 |
| 用浮点保证跨设备逐位一致 | Θ 第 6 条已承认 `float32` 跨设备不保证位精确；如果产品需要“任意设备可复算”，要上定点/softfloat，这是产品决策，不是顺手优化 |

---

## 10. 一句话总结

**内核已经是“可验证的物理实验”，外壳还停在“Activity 里跑 Demo”。**
下一步只做三件事就能跨过顶级门槛：**把一次投掷做成幂等事务（P0-1/P0-2）、把状态的所有权收到 ViewModel（P0-3）、把每条爻的模型指纹写进账本（P0-4）。** 其余都是加分项。

---

## 附：证据索引

| 主题 | 文件 |
|---|---|
| 提交/回滚/待投 | [CastUseCase.kt](core/src/main/kotlin/com/liuyao/demo/application/CastUseCase.kt#L90-L140) |
| 会话/待投两文件 | [SessionStore.kt](core/src/main/kotlin/com/liuyao/demo/trace/SessionStore.kt#L29-L98) |
| 采集收尾主线程 I/O | [CaptureController.kt](core/src/main/kotlin/com/liuyao/demo/ui/CaptureController.kt#L357-L381) |
| 传感器主线程回调 | [SensorManagerSource.kt](app/src/main/java/com/liuyao/demo/capture/SensorManagerSource.kt#L42-L59) |
| Activity 装配/作用域 | [MainActivity.kt](app/src/main/java/com/liuyao/demo/MainActivity.kt#L71-L133) |
| 在线循环/结果 | [LiveRunner.kt](app/src/main/java/com/liuyao/demo/LiveRunner.kt#L29-L119) |
| 在线 settle 丢指纹 | [LiveThrow.kt](core/src/main/kotlin/com/liuyao/demo/physics/LiveThrow.kt#L90-L94) |
| 会话只存两字段 | [Session.kt](core/src/main/kotlin/com/liuyao/demo/session/Session.kt#L16-L25) |
| 架构守门只扫 core | [ArchitectureTest.kt](core/src/test/kotlin/com/liuyao/demo/arch/ArchitectureTest.kt#L22-L70) |
| 参数哈希盲区 | [ParamsHashTest.kt](core/src/test/kotlin/com/liuyao/demo/physics/ParamsHashTest.kt#L69-L107) |
| UI 帧循环/状态写 | [CoinField.kt](app/src/main/java/com/liuyao/demo/ui/CoinField.kt#L41-L104) |
| 开始按钮没排除 solving | [CaptureScreen.kt](app/src/main/java/com/liuyao/demo/ui/CaptureScreen.kt#L136-L159) |
| 物理每步分配 | [Stepper.kt](core/src/main/kotlin/com/liuyao/demo/physics/Stepper.kt#L58-L80) |
| 存储重复扫描/哈希 | [TraceStore.kt](core/src/main/kotlin/com/liuyao/demo/trace/TraceStore.kt#L45-L63) |
| v0.1 桩求解器 | [Solver.kt](core/src/main/kotlin/com/liuyao/demo/solver/Solver.kt#L5-L18) |
| 备份策略缺失 | [AndroidManifest.xml](app/src/main/AndroidManifest.xml#L11-L23) |
