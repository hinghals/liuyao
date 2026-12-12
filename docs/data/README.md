# 真机数据存档（43 卦 / 258 条轨迹）

> **这是 EXP-001 与 EXP-002 的原始数据。** 它从手机上搬出来后不再留在设备里，
> 在这里作为**审计证据**长期保存。

---

## 1. 里面是什么

| 路径 | 内容 | 数量 | 体积 |
|---|---|---|---|
| `sessions/*.json` | 每卦的六爻结果、种子、参数哈希、轨迹 id | 43 | 123 KB |
| `traces/*.lytr` | 每爻的 IMU 原始采样（比力 + 陀螺） | 258 | 11.7 MB |
| `manifest.csv` | 每卦一行的摘要（见下） | 43 | — |
| `conditions.txt` | A/B/C 分组的时间标记 | — | — |
| `gen_manifest.py` | 重新生成 `manifest.csv` | — | — |
| `restore.ps1` | 把这批数据装回设备（供复测） | — | — |

**一个会话 = 一卦 = 6 条轨迹。** `trace_id` 是 16 位十六进制，
对应 `traces/<trace_id>.lytr`；完整性用 `trace_sha256` 校验。

---

## 2. 这两批数据是什么

| 会话 | 分组 | 条件 | 用途 |
|---|---|---|---|
| s001 | — | 校准 | 弃用 |
| s002–s013 | **A** | 乱摇（不专注） | EXP-001 对照组 |
| s014–s025 | **B** | 凝神（专注） | EXP-001 实验组 |
| s026–s031 | **C0** | 轻摇 + 斜持 | 冻结（排除） |
| s032–s043 | **C** | 快频小幅度 | EXP-002 |

分组边界见 `conditions.txt`（时间戳标记，探针按"最近的前一条"分配）。

---

## 3. 全部是 v2.0 的数据

```
params_hash  a7573862       （43/43，无一例外，无一卦内混合）
engine       0.2.0
```

**说人话**：这批数据产生于**撤销 A8 之前**的模型身份下。

v2.1 撤销 A8 后 `paramsHash` 变成 `23d4207a`，**物理核一行没改**
（`PhysicsGoldenTest` 的步数 6175 一位不差）。所以：

> **这批数据用 v2.1 的代码重放，结果逐位相同。**
> **变的只是账本上的版本标记，不是算出来的卦。**

这也是为什么它们能留在这里当证据：**可重放性没有被模型改名破坏。**

---

## 4. 怎么校验（不需要设备）

```powershell
# 从仓库根目录跑，直接指向这份存档
.\docs\experiments\probe.ps1 -Root "docs\data"

# 出 CSV 再做分组分析
.\docs\experiments\probe.ps1 -Root "docs\data" -Csv "build\archive.csv"
```

探针会重放每条轨迹，输出 app 判定与 A8 串联链判定两列，并打印
`traceDigest` 一致性。**这是"数据没被动过"的唯一硬证据。**

`manifest.csv` 的列：

```
snap         会话号
created_utc  起卦时刻（UTC）
voided       是否作废（立币 / EDGE）
n_lines      已记录爻数（6 为完整）
lines        六爻结果，逗号分隔
yang         阳爻数 / 爻数
params_hash  模型参数哈希前 8 位
engine       engine_version
hash_mixed   同一卦内出现多个 params_hash（正常为 0）
traces       本地轨迹齐全数 / 应有数
```

---

## 5. 设备上的数据

**app 只保存一份 `files/session.json` + 当前这一卦的轨迹，它不存历史。**
这 43 卦是 `docs/experiments/pull.ps1` 每次导出累积出来的，
所以**没有"把 43 卦装回设备"这种操作**——设备上根本没有那个槽位。

```powershell
.\docs\data\device.ps1 -Verify   # 报告设备上有什么 + session.json 的 md5
.\docs\data\device.ps1 -Clear    # 清空，让 app 从零开始
```

清空前先 `-Verify`，确认设备上那一卦的 md5 已经出现在 `sessions/` 里。
**本目录是唯一的长期副本**；设备上的那份是临时工作区。

---

## 6. 两条隐私说明（因为本仓库是公开的）

1. **没有所问之事。** 会话 JSON 从设计上就不存问题内容——顶层只有
   `version / voided / pending / lines`，六爻里只有结果、种子、哈希、轨迹 id。
2. **但有两个东西是个人性的**，公开它们是有意为之：
   - `created_at_ns` —— **每卦的起卦时刻**（精确到纳秒）
   - `traces/*.lytr` —— **手部运动原始数据**，等价于一段生物特征

---

## 7. 汇总数

```
会话 43 · 爻 258 · 轨迹 258（齐全）
阳爻 126 / 258 = 0.488
单爻分布 见 manifest.csv
```

分组统计与显著性见 `docs/experiments/EXP-001.md`、`EXP-002.md`。
**本目录只放数据，不放结论。**
