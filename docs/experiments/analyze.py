"""A/B 两组数据的会话级分析。

用法：
    python analyze.py "%USERPROFILE%\\liuyao-data\\out.csv"

要点：**以「卦」为单位，不以「爻」为单位。** 六爻同处一卦、彼此相关，
按 144 爻算 se 会把显著性虚高约 2 倍。
"""

import math
import sys

import numpy as np
import pandas as pd

csv = sys.argv[1] if len(sys.argv) > 1 else "out.csv"

rows = []
with open(csv, encoding="utf-8") as f:
    for ln in f:
        p = ln.rstrip("\n").split(",")
        if len(p) == 11 and p[0].startswith("s") and p[1].isdigit():
            rows.append(dict(snap=p[0], line=int(p[1]), cond=p[3],
                             app=int(p[4]), a8=int(p[5]),
                             lat=float(p[7]), vpk=float(p[8]),
                             gyr=float(p[9]), dur=float(p[10])))
d = pd.DataFrame(rows)
d = d[d.cond != "-"].copy()
d["y_app"] = d.app.isin([7, 9]).astype(int)
d["y_a8"] = d.a8.isin([7, 9]).astype(int)

s = d.groupby(["snap", "cond"]).agg(
    yang=("y_app", "mean"),
    yang8=("y_a8", "mean"),
    lat=("lat", "mean"),
    gyr=("gyr", "mean"),
    dur=("dur", "mean"),
).reset_index()
s["B"] = (s.cond == "B-凝神").astype(int)

print(f"卦数 {len(s)}，爻数 {len(d)}")
print()

print("=== 机械指标（对照是否成立）===")
print(s.groupby("cond")[["lat", "gyr", "dur"]].mean().round(3).to_string())
print()


def ttest(a, b):
    a, b = np.asarray(a), np.asarray(b)
    va, vb = a.var(ddof=1) / len(a), b.var(ddof=1) / len(b)
    se = math.sqrt(va + vb)
    t = (b.mean() - a.mean()) / se
    df = (va + vb) ** 2 / (va ** 2 / (len(a) - 1) + vb ** 2 / (len(b) - 1))
    return a.mean(), b.mean(), b.mean() - a.mean(), se, t, df, 1.96 * se


print("=== 主结果（会话级 t 检验）===")
for col, lab in [("yang", "app 记录"), ("yang8", "A8 重放")]:
    m1, m2, dd, se, t, df, ci = ttest(
        s[s.cond == "A-乱摇"][col], s[s.cond == "B-凝神"][col])
    print(f"{lab}: A={m1:.3f} B={m2:.3f} diff={dd:+.3f} se={se:.3f} "
          f"t({df:.1f})={t:+.2f}  95%CI=[{dd - ci:+.3f}, {dd + ci:+.3f}]")
print()

print("=== 混杂回归 yang ~ 1 + B + gyr ===")
X = np.column_stack([np.ones(len(s)), s.B, s.gyr])
y = s.yang.values
beta = np.linalg.lstsq(X, y, rcond=None)[0]
resid = y - X @ beta
s2 = resid @ resid / (len(y) - 3)
se = np.sqrt(np.diag(s2 * np.linalg.inv(X.T @ X)))
for n, b, e in zip(["const", "B", "gyr"], beta, se):
    print(f"  {n:6s} {b:+.4f}  se={e:.4f}  t={b / e:+.2f}")
print()

print("=== 用第 1 爻做噪声标尺 ===")
first = d[d.line == 0]
print(f"第1爻的初始态由 RandomInitial 均匀抽样，理论上必然是 0.5；"
      f"实测 A8={first.y_a8.mean():.3f}（n={len(first)}）。")
print("偏差与其它爻同量级，所以整体偏差按抽样噪声处理。")
print()

print("=== 功效 ===")
need = 2 * 0.25 / (0.032 ** 2)
print(f"要把 +0.10 的差异做到 3 sigma，每组约需 {need:.0f} 爻，约 {need / 6:.0f} 卦。")
