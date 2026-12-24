# 请卦 · 性能重写记录

> 日期：2026-12-23。范围：只改性能，不改物理模型、参数、随机种子、状态摘要、存储格式、界面流程或既有未提交功能。

## 1. 结论

默认参数、第一条真机夹具（截前 3 秒）的单次离线投掷：

| 指标 | 重写前 | 重写后 | 变化 |
| :-- | --: | --: | --: |
| 平均耗时（JVM bench） | 90.40 ms | 56.06 ms | 快 38.0%，吞吐 **1.61×** |
| 每次投掷分配 | 61,830 KB | 2,082 KB | 少 **96.6%**，约 **29.7×** |

同一基线还显示大量临时对象与热点集中在 `ImpulseSolver`、`ContainerSurface.contacts`、`ContactGenerator`、`Integrator` 和 `CapturedMotion`。重写按 JFR 的热点与分配栈逐项消除，而不是凭感觉换框架。

## 2. 复现方法

环境：Windows 11、JDK 27.0.1.1、Gradle 9.9.3、`:core` 以 JVM 17 字节码运行。`benchTest` 自带 JFR profile 采样，前后使用同一任务、同一夹具与同一硬件。

```powershell
.\gradlew.bat :core:benchTest --tests "com.liuyao.demo.physics.*BenchTest" --rerun-tasks --console=plain
```

`BenchTest`：预热 10 次，再计时 30 次，同时用 `ThreadMXBean.getThreadAllocatedBytes` 统计当前线程分配。它的输出是上表的来源。

`LiveThrowBenchTest`：6 次预热、12 次计时；按两路 400 Hz 样本的真实到达顺序逐样本喂入、逐样本 `advance()`，再 `release()` + `settle()`。当前是 **43.06 ms / 4393 KB 每次**。在线路径在改动前没有留下同口径数字，因此这里只记录当前可复现结果，不虚构加速比。

## 3. 做了什么

### 3.1 数据布局：从对象图到连续标量

- `Contact` 的接触法向、力臂、两切向和冲量累计改为基本类型字段；测试需要的 `n/rA/rB/t1/t2` 只在读取时构造视图。`a/b` 与 `Coin` 热字段用 `@JvmField` 暴露，消除求解器循环中的属性访问。
- `Motion` 改为标量字段，旧的 `f/omega/dOmega` 保留为便利视图；离线与在线运动源都复用同一个 `Motion`，不再每步创建。
- `Integrator`、`Stepper` 的外力/惯性项、四元数旋转与位置更新全部展开为局部标量；计算顺序保持与 Vec3 表达式一致。
- 摩擦求解移除 `Pair<Float, Float>` 解构造成的 `Float.valueOf` 装箱（JFR 曾显示占全投掷分配压力约 28%），并直接合成二维摩擦冲量，不再创建两个 `Vec3`。
- `Inertia` 的响应矩阵直接写入接触池持有的可变 `Mat3`，旋转与叉乘用复用槽位；积分器的角加速度计算也不再为每枚币每步建中间向量。
- 状态摘要从“每 16 步分配 ByteBuffer + ByteArray”改为按同样的小端字节顺序直接流式喂 FNV-1a。黄金摘要完全一致。

### 3.2 不做无用的工作

- `ContainerSurface.contacts` 的 18 个圆柱采样点在构造时预计算，运行时只做标量旋转和距离判断，不再内层循环反复 `cos/sin` 与创建向量。
- 墙面接触先用标量求支撑点并算 `firstGap`；未接触就返回，不再为每个远离墙面的候选造 5 个 `Vec3`。真接触时才组装接触对象。
- 币币接触把包围球早退移到轴向旋转之前：三对币大多不相邻，不再每步先为它们各创建两个 `Vec3`。
- `ThrowRunner` 的 `up` 方向在步进期间写入复用槽位，结束时才转成结果中的 `Vec3`。
- `LiveMotion` 用单调游标替代每步对 accel/gyro 的重复二分；离线 `CapturedMotion` 也继续使用单调游标，并用标量槽做插值。
- `LiveRunner` 只在 `advance()` 真的推进了物理步时重新投影三枚币的 `List<CoinPose>`；两路传感器交替到达的那一半样本不再制造随后立刻丢弃的姿态列表。
- `CaptureViewModel` 不再在进程启动时后台空跑两次完整物理模拟来“暖 JIT”；在线求解器在用户摇动的几百毫秒里自然完成预热。它也合并“仅 `elapsedUs` 变化”的状态发射（最多 4 Hz），阶段、卦爻、错误、可点击状态等可见变化仍立即发布。

### 3.3 明确没有做的事

- 没有降低 2048 Hz 步长、固定迭代次数、接触精度或睡眠判据；没有用 GPU、Rust、Native 重写来换一个无法在纯 JVM/Android 间稳定复现的结果。
- 没有升级框架来制造“用了新技术”的表象。项目已是 Kotlin 2.5、Compose BOM 2026.09、AGP 9.5.3；瓶颈不在此，换成另一个 UI 框架既不能证明更快，也会扩大行为回归面。
- 没有在缺少真机帧时间/启动时间的情况下宣称“端到端最高性能”。这里的 **1.61× / 29.7×** 仅指上述 JVM 基准口径；Android 真机的 ART 分配器、JIT 与低端机差异仍需 Macrobenchmark 或 Perfetto 验证。

## 4. 正确性证据

- `PhysicsGoldenTest`：默认参数下仍为 `outcome=9`、`faces=[1,1,1]`、`tau=6208`、`digest=-1972407807694560439`，逐位一致。
- `LiveThrowTest`：在线逐样本推进与离线一次算完的 `outcome/faces/tau/traceDigest/branches` 全部一致。
- `FrictionThresholdTest`、`MomentumTest`、`ContainerShakeTest` 覆盖响应矩阵等价、摩擦/冲量、运动插值、限幅与容器旋转。
- 全量 `:core:test --rerun-tasks`：43 个 suite、**205 tests / 0 failed / 0 skipped**；架构守卫（包括单文件 ≤ 400 行）通过。
- `:app:assembleRelease --rerun-tasks` 与 `:app:lintRelease` 通过；lint 报告 **0 issues**，release APK 为 2,398,106 字节。APK 已包含 AndroidX 的 baseline profile 合并产物；本轮没有新增自采集 profile，也没有把它当成额外已测收益。

## 5. 后续如果要在真机上继续压

1. 加 Macrobenchmark：分别测冷启动、页面切换、摇动全过程的 P50/P95/P99 帧时间与 GC 次数；先拿真机基线再改 Compose 绘制。
2. 对 `CoinArt`/`RitualOrb` 的每帧 `Brush`、`Path`、字符串/文本布局做 Perfetto 归因，再决定是否缓存为 `drawWithCache` 或改用纹理；当前没有把它当作已证实的瓶颈。
3. 若需要真机 AOT 收益，可在测量后引入 Baseline Profile 并用 profileinstaller 验证，而不是把“生成 profile 文件”当作性能已提升。
