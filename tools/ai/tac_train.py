#!/usr/bin/env python3
"""GV-17 战术参数"训练"：同一套 GroundTacBench（战术层生产代码 + 车轮求解器 + 真炮控）跑 GV-13 的 18 场对战
（开阔 / 山脊 / 城镇 × 普通 / 困难 × 3 个敌炮手种子），按参数组合（GroundTacRules 公有字段，台架 --rules= 反射改）逐组比较：
胜（先打掉对方）/ 负 / 平、平均击毁时间、平均挨打、命中率、交战中移动比例（fightMoveFrac）、行进间开炮数。

用法（仓库根目录）：
  python tools/ai/tac_train.py                       跑内置的扫描表（第一行是现行默认 = 基线）
  python tools/ai/tac_train.py --rules "a=1;b=2" ...  只跑给出的组合（可多个）
  python tools/ai/tac_train.py --md out.md           另写一份 Markdown 表
只读源码、不改任何文件（除 --md）；台架只编译一次。
"""
from __future__ import annotations

import argparse
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_ground_ai as gv1  # noqa: E402
import test_ground_chain as chain  # noqa: E402
import test_ground_gunnery as gv3  # noqa: E402
import test_ground_tac as tac  # noqa: E402

DUELS = [f"tac_{k}_{d}_s{s}" for d in ("open", "ridge", "urban") for k in ("duel", "hard") for s in (1, 2, 3)]

# 扫描表：(名字, 覆盖) —— 第一行空覆盖 = 现行默认（基线）
SWEEP = [("baseline", "")] + [
    (f"move v{v} a{a} s{n}", f"moveFire=true;moveFireSpeed={v};moveAngle={a * 3.141592653589793 / 180:.4f};moveShots={n}")
    for v in (3, 5, 7) for a in (15, 25, 35) for n in (1, 2)
]


def compile_bench(folder: Path):
    stub = folder / "stub/net/minecraft/world/phys"
    stub.mkdir(parents=True, exist_ok=True)
    (stub / "Vec3.java").write_text(gv3.VEC3, encoding="utf-8")
    out = folder / "classes"
    out.mkdir(parents=True, exist_ok=True)
    javac = shutil.which("javac")
    files = tac.sources(None) + [stub / "Vec3.java"]
    subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(out), *map(str, files)], check=True,
                   capture_output=True, text=True)
    return out


def run(out: Path, rules: str, scen=DUELS):
    java = shutil.which("java")
    cmd = [java, "-cp", str(out), "GroundTacBench", "scenarios", ",".join(scen)] + ([f"--rules={rules}"] if rules else [])
    r = subprocess.run(cmd, check=True, capture_output=True, text=True)
    metrics, _ = chain.parse(r.stdout)
    return metrics


def summary(metrics, scen=DUELS):
    w = l = d = 0
    kill, taken, shots, hits, move, mshots, weaves = [], [], 0, 0, [], 0, 0
    for s in scen:
        m = metrics.get(s, {})
        o = m.get("outcome", 0)
        w += o > 0
        l += o < 0
        d += o == 0
        if m.get("killT", -1) >= 0:
            kill.append(m["killT"])
        taken.append(m.get("hitsTaken", 0))
        shots += m.get("shots", 0)
        hits += m.get("hits", 0)
        mshots += m.get("movingShots", 0)
        weaves += m.get("weaves", 0)
        if m.get("fightMoveFrac", -1) >= 0:
            move.append(m["fightMoveFrac"])
    avg = lambda xs: sum(xs) / len(xs) if xs else float("nan")  # noqa: E731
    return {"win": w, "loss": l, "draw": d, "killT": avg(kill), "taken": avg(taken), "hitRate": hits / shots if shots else 0.0,
            "shots": shots, "movingShots": mshots, "move": avg(move), "weaves": weaves}


def score(s):
    """越大越好：先胜负差，再少挨打，再快击毁。"""
    return (s["win"] - s["loss"], -s["taken"], -(s["killT"] if s["killT"] == s["killT"] else 999))


def table(rows):
    head = "| 组合 | 胜 | 负 | 平 | 平均击毁 s | 平均挨打 | 命中率 | 开炮 | 行进间开炮 | 交战中移动 | 换位段 |"
    out = [head, "|" + "---|" * 11]
    for name, s in rows:
        out.append(f"| {name} | {s['win']} | {s['loss']} | {s['draw']} | {s['killT']:.1f} | {s['taken']:.2f} | {s['hitRate']:.2f} | "
                   f"{int(s['shots'])} | {int(s['movingShots'])} | {s['move']:.0%} | {int(s['weaves'])} |")
    return "\n".join(out)


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--rules", action="append", help="一组覆盖，如 \"moveFire=true;moveFireSpeed=5\"；可多次")
    ap.add_argument("--md", help="另写 Markdown 表到这个文件")
    ap.add_argument("--jobs", type=int, default=2, help="同时跑几组（每组台架自己按核数并行场景）")
    a = ap.parse_args(argv)
    sweep = [("baseline", "")] + [(r, r) for r in a.rules] if a.rules else SWEEP
    with tempfile.TemporaryDirectory(prefix="gv17-train-") as tmp:
        out = compile_bench(Path(tmp))
        with ThreadPoolExecutor(max_workers=max(1, a.jobs)) as ex:
            res = list(ex.map(lambda nr: (nr[0], summary(run(out, nr[1]))), sweep))
    rows = sorted(res, key=lambda r: score(r[1]), reverse=True)
    text = table(rows)
    print(text)
    print("best:", rows[0][0])
    if a.md:
        Path(a.md).write_text(text + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
