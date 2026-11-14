#!/usr/bin/env python3
"""GV-21 WoT 式记分卡：同一套 GroundTacBench（战术层生产代码 + 车轮求解器 + 真炮控）跑
  - 世界遭遇（真实道路 / 城镇生成器造的场景，GV-13 敌坦克：原地、看见即打、4 s 一发、4 发毁）× 敌炮手种子 1..N；
  - GV-13 对战 54 场（开阔 / 山脊 / 城镇 × 普通 / 困难 × 种子 1..9）；
按组汇总：胜 / 负 / 平、平均挨打、"装好弹露在外面不开炮"最长时长（反应）、装填时暴露在敌视线内的比例、刚丢视线后原地发呆最长时长、开炮数。

用法（仓库根目录）：
  python tools/ai/wot_scorecard.py                     现行默认（基线）
  python tools/ai/wot_scorecard.py --rules "a=1;b=2"   另加一组覆盖（GroundTacRules 公有字段，可多次）
  python tools/ai/wot_scorecard.py --seeds 8 --set wenc --detail
只读源码、不改任何文件（除 --md）；台架只编译一次。
"""
from __future__ import annotations

import argparse
import shutil
import statistics
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tac_train  # noqa: E402
import test_ground_chain as chain  # noqa: E402
import test_ground_tac as tac  # noqa: E402

KINDS = ("bridge", "tunnel", "town", "capital")


def wenc(seeds: int, ifv: bool) -> list[str]:
    v = "_ifv" if ifv else ""
    return [f"wenc_{k}{v}" + (f"_s{s}" if s > 1 else "") for s in range(1, seeds + 1) for k in KINDS]


def run(out: Path, rules: str, scen: list[str], extra=()) -> dict:
    java = shutil.which("java")
    cmd = [java] + ([f"-Dgw.dir={tac.GW_DIR}"] if tac.GW_DIR else []) + ["-cp", str(out), "GroundTacBench", "scenarios", ",".join(scen)] \
        + ([f"--rules={rules}"] if rules else []) + list(extra)
    r = subprocess.run(cmd, check=True, capture_output=True, text=True)
    metrics, _ = chain.parse(r.stdout)
    return metrics


def summary(metrics: dict, scen: list[str]) -> dict:
    w = l = d = 0
    taken, react, rexp, idle, shots, blocked = [], [], [], [], 0, 0
    for s in scen:
        m = metrics.get(s, {})
        o = m.get("outcome", 0)
        w += o > 0
        l += o < 0
        d += o == 0
        taken.append(m.get("hitsTaken", 0))
        shots += m.get("shots", 0)
        blocked += m.get("blockedShots", 0)
        if m.get("loadedExposedMax", -1) >= 0:
            react.append(m["loadedExposedMax"])
        if m.get("reloadExposedFrac", -1) >= 0:
            rexp.append(m["reloadExposedFrac"])
        if m.get("lostIdleMax", -1) >= 0:
            idle.append(m["lostIdleMax"])
    avg = lambda xs: sum(xs) / len(xs) if xs else float("nan")  # noqa: E731
    return {"n": len(scen), "win": w, "loss": l, "draw": d, "taken": avg(taken), "reactMed": statistics.median(react) if react else float("nan"),
            "reactMax": max(react) if react else float("nan"), "reloadExp": avg(rexp), "idleMax": max(idle) if idle else float("nan"),
            "idle2": sum(1 for x in idle if x >= 2.0), "shots": shots, "blocked": blocked}


def table(rows) -> str:
    head = "| 组合 | 集合 | 场 | 胜 | 负 | 平 | 平均挨打 | 露头不开炮 中位 s | 最长 s | 装填时暴露 | 丢视线发呆 最长 s | ≥2 s 场数 | 开炮 | 无视线开炮 |"
    out = [head, "|" + "---|" * 14]
    for name, setname, s in rows:
        out.append(f"| {name} | {setname} | {s['n']} | {s['win']} | {s['loss']} | {s['draw']} | {s['taken']:.2f} | {s['reactMed']:.1f} | "
                   f"{s['reactMax']:.1f} | {s['reloadExp']:.0%} | {s['idleMax']:.1f} | {s['idle2']} | {int(s['shots'])} | {int(s['blocked'])} |")
    return "\n".join(out)


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--rules", action="append", help="一组覆盖，如 \"peekHp=1.01\"；可多次")
    ap.add_argument("--seeds", type=int, default=4, help="世界遭遇的敌炮手种子数")
    ap.add_argument("--set", choices=("all", "wenc", "duels"), default="all")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--detail", action="store_true", help="另列每组每场的胜负 / 指标")
    ap.add_argument("--md", help="另写 Markdown 表到这个文件")
    a = ap.parse_args(argv)
    combos = [("baseline", "")] + [(r, r) for r in (a.rules or [])]
    javac = shutil.which("javac")
    tac.GW_DIR = chain.ground_worlds.ensure(javac=javac, java=shutil.which("java"))   # GV-20: the generator-built worlds
    sets = []
    if a.set in ("all", "wenc"):
        sets.append(("世界遭遇 T-72", wenc(a.seeds, False), [f"--worldSeeds={a.seeds}"]))
        sets.append(("世界遭遇 步战车", wenc(a.seeds, True), [f"--worldSeeds={a.seeds}"]))
    if a.set in ("all", "duels"):
        sets.append(("GV-13 对战 54", tac_train.DUELS9, ["--train"]))
    jobs = [(n, r, sn, sc, ex) for n, r in combos for sn, sc, ex in sets]
    with tempfile.TemporaryDirectory(prefix="gv21-score-") as tmp:
        out = tac_train.compile_bench(Path(tmp))
        with ThreadPoolExecutor(max_workers=max(1, a.jobs)) as pool:
            got = list(pool.map(lambda j: (j, run(out, j[1], j[3], j[4])), jobs))
    rows = [(j[0], j[2], summary(m, j[3])) for j, m in got]
    text = table(rows)
    if a.detail:
        lines = []
        for j, m in got:
            for s in j[3]:
                x = m.get(s, {})
                lines.append(f"- {j[0]} {s}: outcome {x.get('outcome', 0):+.0f} hitsTaken {x.get('hitsTaken', 0):.0f} shots {x.get('shots', 0):.0f} "
                             f"react {x.get('loadedExposedMax', -1):.1f} reloadExp {x.get('reloadExposedFrac', -1):.2f} idle {x.get('lostIdleMax', -1):.1f}")
        text += "\n\n" + "\n".join(lines)
    print(text)
    if a.md:
        Path(a.md).write_text(text + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
