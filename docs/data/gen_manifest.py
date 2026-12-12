#!/usr/bin/env python3
"""从 sessions/*.json 生成 manifest.csv —— 只用标准库。

用法：
    python gen_manifest.py            # 在当前目录生成 manifest.csv

注意：`params_hash`、`engine_version`、`created_at_ns`、`trace_sha256` 都记在
**每个爻**里，不在会话顶层（见 SessionStore 的序列化）。所以本脚本取第 0 爻的值，
并检查同一卦内各爻是否一致（跨模型版本的会话会被标出来）。

字段：
    snap          会话号 s001…
    created_utc   起卦时刻，UTC
    voided        是否作废（立币 / EDGE）
    n_lines       已记录爻数（6 为完整）
    lines         六爻结果（- 表示缺）
    yang          阳爻数 / 已记录爻数
    params_hash   模型参数哈希前 8 位 —— 用它区分 v2.0 (a7573862) 与 v2.1 (23d4207a)
    engine        engine_version
    hash_mixed    同一卦内出现多个 params_hash 时为 1（正常应为 0）
    traces        本地轨迹文件齐全数 / 应有数
"""
import csv
import datetime
import glob
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
SESS = os.path.join(HERE, "sessions")
TRACES = os.path.join(HERE, "traces")


def iso_utc(ns):
    if not ns:
        return ""
    return datetime.datetime.fromtimestamp(ns / 1e9, datetime.timezone.utc).strftime(
        "%Y-%m-%dT%H:%M:%SZ"
    )


def main():
    rows = []
    for path in sorted(glob.glob(os.path.join(SESS, "*.json"))):
        snap = os.path.splitext(os.path.basename(path))[0]
        with open(path, "r", encoding="utf-8") as f:
            d = json.load(f)
        lines = d.get("lines", [])
        vals = [ln.get("outcome") for ln in lines]
        tid = [ln.get("trace_id") for ln in lines]
        have = sum(
            1 for t in tid if t and os.path.isfile(os.path.join(TRACES, t + ".lytr"))
        )
        hashes = {ln.get("params_hash") for ln in lines}
        head = lines[0] if lines else {}
        rows.append(
            {
                "snap": snap,
                "created_utc": iso_utc(head.get("created_at_ns")),
                "voided": 1 if d.get("voided") else 0,
                "n_lines": len(lines),
                "lines": ",".join(str(v) for v in vals) if vals else "-",
                "yang": "{}/{}".format(sum(1 for v in vals if v in (7, 9)), len(vals)),
                "params_hash": (head.get("params_hash") or "")[:8],
                "engine": head.get("engine_version", ""),
                "hash_mixed": 1 if len(hashes) > 1 else 0,
                "traces": "{}/{}".format(have, len(tid)),
            }
        )

    out = os.path.join(HERE, "manifest.csv")
    with open(out, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)
    print("写入 {} （{} 个会话）".format(out, len(rows)))

    print("params_hash: " + ", ".join(sorted({r["params_hash"] for r in rows})))
    print("engine:      " + ", ".join(sorted({r["engine"] for r in rows})))
    print("混合哈希的卦: {}".format(sum(1 for r in rows if r["hash_mixed"])))
    ty = sum(int(r["yang"].split("/")[0]) for r in rows)
    tn = sum(int(r["yang"].split("/")[1]) for r in rows)
    if tn:
        print("合计阳比: {}/{} = {:.3f}".format(ty, tn, ty / tn))


if __name__ == "__main__":
    main()
