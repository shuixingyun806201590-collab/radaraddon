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
# --seeds 9: the bench's --train adds enemy gunner seeds 4..9 (54 duels)
DUELS9 = [f"tac_{k}_{d}_s{s}" for d in ("open", "ridge", "urban") for k in ("duel", "hard") for s in range(1, 10)]
# GV-18 AI-vs-AI duels (--train: seeds 1..9, each also with the sides swapped = 54)
MIR9 = [f"mir_{d}_{v}{s}" for d in ("open", "ridge", "urban") for v in ("s", "x") for s in range(1, 10)]
MIR_LIMIT = 180.0

# 扫描表：(名字, 覆盖) —— 第一行空覆盖 = 现行默认（基线）。GV-17 默认 = 第五轮选定、第六轮复核（任务卡第 5 段）；要比"不开"用 moveFire=false
SWEEP = [("baseline", "")] + [
    (f"move v{v} a{a} s{n}", f"moveFire=true;moveFireSpeed={v};moveAngle={a * 3.141592653589793 / 180:.4f};moveShots={n}")
    for v in (3, 5, 7) for a in (15, 25, 35) for n in (1, 2)
]


# 第二轮：围绕第一轮最好的 3 m/s 细扫车速 / 角度，再看受伤门槛（54 场）
SWEEP2 = [("baseline", "")] + [
    (f"move v{v} a{a} s1 hp{h}", f"moveFire=true;moveFireSpeed={v};moveAngle={a * 3.141592653589793 / 180:.4f};moveShots=1;moveFireHp={h}")
    for v in (2, 3, 4) for a in (20, 25, 30) for h in (0.4, 0.6)
]


# 第三轮：第二轮最好的（4 m/s、25°、1 发、血 40 %）再试到位后最多停多久（moveDwell）与车速 5（54 场）
SWEEP3 = [("baseline", ""), ("off", "moveFire=false")] + [
    (f"move v{v} a25 s1 hp0.4 d{d}", f"moveFire=true;moveFireSpeed={v};moveAngle=0.4363;moveShots=1;moveFireHp=0.4;moveDwell={d}")
    for v in (4, 5) for d in (40, 60, 100)
]


# 第四轮（11-04 修了"挨打换位也被压到行进间车速"和"过期计时"两个 bug 之后重训）：车速 3/4/5 × 每段最长 40/70/不限，25°、1 发、
# 血 ≥ 70 %（= 装填掩蔽门槛）、到位最多停 3 s，含"关"对照（54 场）
SWEEP4 = [("baseline", ""), ("off", "moveFire=false")] + [
    (f"move v{v} leg{leg}", f"moveFire=true;moveFireSpeed={v};moveAngle=0.4363;moveShots=1;moveFireHp=0.7;moveDwell=60;moveLegMax={leg}")
    for v in (3, 4, 5) for leg in (40, 70, 1000)
]


# 第五轮（11-04 查明第二轮困难山脊 54–0 来自 bug：开往普通射击位也被限速 → 路上开炮；做成规则 moveFireToSpot 再训）：
# 开往射击位限速 开 / 关 × 血量门槛 0.4 / 0.5 / 0.6 / 0.7 × 每段最长 40 / 不限，含"关"对照（54 场）
SWEEP5 = [("baseline", ""), ("off", "moveFire=false")] + [
    (f"move{' spot' if s else ''} hp{h} leg{leg}", f"moveFire=true;moveFireToSpot={'true' if s else 'false'};moveFireHp={h};moveLegMax={leg}")
    for s in (True, False) for h in (0.4, 0.5, 0.6, 0.7) for leg in (40, 1000)
]


# 第六轮（定稿复核，11-04 修了回归之后）：现行默认（开往射击位限速、血 ≥ 60 % 行进间开炮、≥ 70 % 才绕圈、20 m 内有友车不绕圈）
# 对 不开 / 受伤也绕圈 / 开往射击位不限速 / 每段最长 40 m（54 场）
SWEEP6 = [("baseline", ""), ("off", "moveFire=false"), ("weaveHp0.4", "weaveHp=0.4"), ("spot off", "moveFireToSpot=false"),
          ("leg40", "moveLegMax=40")]


# GV-18 第一轮（AI 对 AI，用户 11-04 "对峙时间太久了 两边就纯蹲坑 … ai要学会主动出击"）：逐项放宽现有的"保守"参数
SWEEP_M1 = [("baseline", ""), ("fireMin8", "fireMin=8"), ("scoot80", "scootApproachMax=80"), ("breakHp0.2", "breakHp=0.2"),
            ("breakHold60", "breakHold=60"), ("lost60", "lostAfter=60"),
            ("all", "fireMin=8;scootApproachMax=80;breakHp=0.2;breakHold=60;lostAfter=60")]


# GV-18 第二轮：第一轮起作用的是 breakHp（0.2 = 4 发击毁时不再脱离）与组合；细扫脱离门槛 × 换位上限 × 贴脸开炮 / 丢失即搜
SWEEP_M2 = [("baseline", ""), ("b0.2", "breakHp=0.2"), ("b0.3", "breakHp=0.3"), ("b0.2 s80", "breakHp=0.2;scootApproachMax=80"),
            ("b0.3 s80", "breakHp=0.3;scootApproachMax=80"), ("b0.2 s80 f8", "breakHp=0.2;scootApproachMax=80;fireMin=8"),
            ("b0.2 s80 f8 l60", "breakHp=0.2;scootApproachMax=80;fireMin=8;lostAfter=60")]


# GV-18 第三轮：breakHp 0.2 打破 GV-11 脱离（对面射得更快时要撤）→ 改成只在"势均力敌"时不撤（breakHpEven / reengageHpEven）；
# 在此组合（B3）上加"视线对着认定位置却没看见就去搜"（emptyLook）与"只听到的目标等多久"（cueLost）
B3 = "breakHpEven=0.2;reengageHpEven=0.2;scootApproachMax=80;fireMin=8;lostAfter=60"
SWEEP_M3 = [("baseline", ""), ("even0.2", "breakHpEven=0.2;reengageHpEven=0.2"), ("B3", B3), ("B3 e100", B3 + ";emptyLook=100"),
            ("B3 e200", B3 + ";emptyLook=200"), ("B3 c400", B3 + ";cueLost=400"), ("B3 e100 c400", B3 + ";emptyLook=100;cueLost=400")]


# GV-18 第四轮：breakHpEven 在脚本困难对战里判不准"势均力敌"（敌炮只在看见我们时才开，射速晚暴露）→ 输 3–4 场；改为照常撤、
# 撤完能回来（reengageHp 0.2：4 发击毁时 25 % 也回来，原 0.3 = 永远隐蔽待机），加"打一发后目标消失 = 打掉"（shotKillTicks，默认开）
R = "reengageHp=0.2"
C1 = R + ";scootApproachMax=80;fireMin=8;lostAfter=60"
SWEEP_M4 = [("baseline", ""), ("R", R), ("C1", C1), ("C1 e100", C1 + ";emptyLook=100"), ("C1 e200", C1 + ";emptyLook=200"),
            ("R e100", R + ";emptyLook=100")]


# GV-18 第五轮：第四轮最好的 C1 e100 上试"撤了更快回来"：掩蔽里无伤待多久算撤完（breakHold 200）、撤退最长多久（breakTimeout 900）
C2 = C1 + ";emptyLook=100"
SWEEP_M5 = [("baseline", ""), ("C2", C2), ("C2 h100", C2 + ";breakHold=100"), ("C2 h60", C2 + ";breakHold=60"),
            ("C2 t300", C2 + ";breakTimeout=300"), ("C2 h100 t300", C2 + ";breakHold=100;breakTimeout=300")]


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


def run(out: Path, rules: str, scen=DUELS, rules_b=None):
    java = shutil.which("java")
    cmd = [java, "-cp", str(out), "GroundTacBench", "scenarios", ",".join(scen)] + ([f"--rules={rules}"] if rules else []) \
        + ([f"--rulesB={rules_b}"] if rules_b else []) + (["--train"] if len(scen) > len(DUELS) else [])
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


def mirror_summary(vs, mm, scen=MIR9):
    """GV-18: vs = team 1 with the candidate rules against team 2 with the defaults (sides swapped in the x runs); mm = both sides the
    candidate. Wins / losses / draws of the candidate; in mm how long a fight lasts from contact (a draw counts to the time limit), the
    longest stretch nobody fired, the share of the fight both stood still, and the draws."""
    w = l = d = 0
    for s in scen:
        o = vs.get(s, {}).get("outcome", 0)
        w += o > 0
        l += o < 0
        d += o == 0
    fight, quiet, still, draws = [], [], [], 0
    for s in scen:
        m = mm.get(s, {})
        c = m.get("contactT", -1)
        if c < 0:
            draws += 1
            fight.append(MIR_LIMIT)
            continue
        e = m.get("endT", -1)
        if e < 0:
            draws += 1
        fight.append((e if e >= 0 else MIR_LIMIT) - c)
        quiet.append(m.get("quietMax", 0))
        if m.get("stillFrac", -1) >= 0:
            still.append(m["stillFrac"])
    avg = lambda xs: sum(xs) / len(xs) if xs else float("nan")  # noqa: E731
    return {"win": w, "loss": l, "draw": d, "fight": avg(fight), "quiet": avg(quiet), "quietWorst": max(quiet) if quiet else float("nan"),
            "still": avg(still), "mdraws": draws}


def mirror_score(s, ref=0):
    """越大越好：先不比默认差（胜 − 负 不低于"默认打默认"的参照 ref 两场以上：54 场里一两场是噪声），再交战时间短、空档短。"""
    return (min(0, s["win"] - s["loss"] - ref + 2), -s["fight"] - s["quiet"])


def mirror_table(rows):
    head = "| 组合 | 对默认 胜 | 负 | 平 | 双方同参数：交战时长 s | 最长空档均值 s | 最长空档最坏 s | 都站着 | 不分胜负 |"
    out = [head, "|" + "---|" * 10]
    for name, s in rows:
        out.append(f"| {name} | {s['win']} | {s['loss']} | {s['draw']} | {s['fight']:.1f} | {s['quiet']:.1f} | {s['quietWorst']:.1f} | "
                   f"{s['still']:.0%} | {s['mdraws']} |")
    return "\n".join(out)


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
    ap.add_argument("--seeds", type=int, default=3, choices=(3, 9), help="每种对战的敌炮手种子数（9 = 54 场）")
    ap.add_argument("--detail", action="store_true", help="另列每组每场的胜负")
    ap.add_argument("--sweep", choices=("v1", "v2", "v3", "v4", "v5", "v6", "m1", "m2", "m3", "m4", "m5"), default="v1", help="内置扫描表（m* = GV-18 AI 对 AI）")
    ap.add_argument("--mirror", action="store_true", help="GV-18：AI 对 AI 对战（54 场 × 两种对局）")
    a = ap.parse_args(argv)
    sweep = [("baseline", "")] + [(r, r) for r in a.rules] if a.rules else {"v1": SWEEP, "v2": SWEEP2, "v3": SWEEP3, "v4": SWEEP4, "v5": SWEEP5, "v6": SWEEP6,
                                                                          "m1": SWEEP_M1, "m2": SWEEP_M2, "m3": SWEEP_M3, "m4": SWEEP_M4, "m5": SWEEP_M5}[a.sweep]
    if a.mirror or a.sweep.startswith("m"):
        return main_mirror(sweep, a)
    scen = DUELS9 if a.seeds == 9 else DUELS
    with tempfile.TemporaryDirectory(prefix="gv17-train-") as tmp:
        out = compile_bench(Path(tmp))
        with ThreadPoolExecutor(max_workers=max(1, a.jobs)) as ex:
            raw = list(ex.map(lambda nr: (nr[0], run(out, nr[1], scen)), sweep))
    res = [(n, summary(m, scen)) for n, m in raw]
    rows = sorted(res, key=lambda r: score(r[1]), reverse=True)
    text = table(rows)
    if a.detail:
        lost = {n: [s for s in scen if m.get(s, {}).get("outcome", 0) < 0] for n, m in raw}
        text += "\n\n" + "\n".join(f"- {n}: 负 {', '.join(v) if v else '无'}" for n, v in lost.items())
    print(text)
    print("best:", rows[0][0])
    if a.md:
        Path(a.md).write_text(text + "\n", encoding="utf-8")
    return 0


def main_mirror(sweep, a) -> int:
    with tempfile.TemporaryDirectory(prefix="gv18-train-") as tmp:
        out = compile_bench(Path(tmp))
        jobs = []
        for _, r in sweep:
            jobs.append((r, ""))      # candidate (team 1) vs defaults (team 2)
            if r:
                jobs.append((r, r))   # both sides the candidate
        with ThreadPoolExecutor(max_workers=max(1, a.jobs)) as ex:
            got = dict(zip(jobs, ex.map(lambda j: run(out, j[0], MIR9, j[1] or None), jobs)))
    res = [(n, mirror_summary(got[(r, "")], got[(r, r)] if r else got[(r, "")])) for n, r in sweep]
    base = [s for (n, r), (_, s) in zip(sweep, res) if not r]
    ref = base[0]["win"] - base[0]["loss"] if base else 0   # the sides are not equal (start spots, seeds): default vs default is the reference
    rows = sorted(res, key=lambda r: mirror_score(r[1], ref), reverse=True)
    text = mirror_table(rows)
    print(text)
    print("best:", rows[0][0])
    if a.md:
        Path(a.md).write_text(text + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
