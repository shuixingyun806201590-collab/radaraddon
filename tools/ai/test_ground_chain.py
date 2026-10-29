"""GV-INT 闭环回归门：路网 → 寻路（GV-2）→ 换算（GroundNavBridge）→ 驾驶（GV-1）→ 真实履带（WheelVehicleSolver，GV-3 真蓝图质量表）。

编译 vehicle/wheel 纯类 + ai/ground 纯类（含 GroundNavBridge）+ ai/ground/nav + GV-2 替身场景库 + GV-1 闭环台 + tools/ai/ground/GroundChainBench.java，
然后：
  1. convert：航向 / 曲率 / 意图 / 回喂的换算单元检查（全部为 1）；
  2. scenarios：GV-2 场景库里的平地远距、缓坡、山脊（上坡）、过桥、窄门、弹坑、树林、村庄、交叉会车 + 掉头 + 2 车编队，用真车跑：到达、
     不碰硬格、不翻、不下深水、时限内、驾驶员 ARRIVED 且停在 0.5 m 内（领车）；
  3. mutants：换算层改坏一处（曲率反号 / 航向少转 π / 回喂航向错），对应场景必须失败。
Run: python tools/ai/test_ground_chain.py [--verbose] [--no-mutants] [--only=a,b] [--replay=DIR]
（--replay：每个场景写一份回放 JSON 到 DIR，给 GV-6 查看器 tools/ai/ground_viewer/；不改门）
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

REPO = Path(__file__).resolve().parents[2]
SRC = REPO / "src/main/java/com/yourname/radaraddon"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_ground_ai as gv1  # noqa: E402  (PURE_WHEEL / PURE_GROUND 文件表、HULL、BENCH)

NAV = SRC / "ai/ground/nav"
BRIDGE = SRC / "ai/ground/GroundNavBridge.java"
HARNESS = REPO / "tools/ai/ground_nav"
CHAIN = REPO / "tools/ai/ground/GroundChainBench.java"
CHAIN_REPLAY = REPO / "tools/ai/ground/ChainReplay.java"

# 真车闭环场景与门（时限 = GV-2 场景时限 × 1.5，GroundChainBench.TIME_FACTOR）
SCEN = ["flat", "hills_gentle", "ridge_climb", "river_bridge", "narrow_gate", "craters", "forest", "village", "crossing", "chain_uturn", "chain_platoon2"]
GATES = [
    *[(s, "arrived", ">=", 1, "导航到达（GroundNavPilot ARRIVED）") for s in SCEN],
    *[(s, "failed", "<=", 0, "导航未放弃") for s in SCEN],
    *[(s, "hardHits", "<=", 0, "车体四角不进硬格（墙 / 树 / 护栏）") for s in SCEN],
    *[(s, "flip", "<=", 0, "翻车 0") for s in SCEN],
    *[(s, "deepWater", "<=", 0, "不进深水（> 涉水深度 1 m）") for s in SCEN],
    *[(s, "driverArrived", ">=", 1, "驾驶员停车点模式报 ARRIVED（停在 0.5 m 内）") for s in SCEN],
    *[(s, "goalDist", "<=", 0.6, "领车终点误差 ≤ 0.6 m（GV-1 到点半径 0.5 + 一拍）") for s in SCEN],
    *[(s, "endV", "<=", 0.1, "结束时停住") for s in SCEN],
    *[(s, "minClear", ">=", 0.25, "车体角离硬格 ≥ 0.25 m") for s in ("river_bridge", "narrow_gate", "forest", "village", "craters")],
    ("river_bridge", "ratio", "<=", 1.3, "过桥路程 / 参考 ≤ 1.3"),
    ("narrow_gate", "ratio", "<=", 1.3, "窄门路程 / 参考 ≤ 1.3"),
    ("flat", "ratio", "<=", 1.1, "平地路程 / 参考 ≤ 1.1"),
    ("flat", "maxV", ">=", 10.0, "平地跑到 ≥ 10 m/s（真车极速 14.9）"),
    ("crossing", "vehGap", ">=", 0.5, "交叉会车不碰（中心距 ≥ 车对角线 9.4 m 的一半以上）"),
    ("chain_platoon2", "followerSlotErr", "<=", 8.0, "编队结束时跟随车离站位 ≤ 8 m"),
    ("chain_platoon2", "vehGap", ">=", 9.0, "编队两车不碰（中心距 ≥ 9 m）"),
    ("chain_uturn", "arrived", ">=", 1, "起点朝西：导航 PIVOT → 驾驶员原地掉头后到达"),
]
# 变异：(名字, 原文, 改成, 跑哪些场景, 期望失败的 (场景, 指标))
MUTANTS = [
    ("曲率不反号", "return -navCurvatureOrRate;", "return navCurvatureOrRate;", "flat,narrow_gate,crossing",
     [("flat", "arrived"), ("flat", "goalDist"), ("narrow_gate", "arrived"), ("narrow_gate", "hardHits"), ("crossing", "arrived"), ("flat", "ratio")]),
    ("航向换算少转 π（PIVOT 目标反向）", "return GroundState.wrap(Math.PI - h);", "return GroundState.wrap(-h);", "chain_uturn,flat",
     [("chain_uturn", "arrived"), ("chain_uturn", "goalDist"), ("flat", "arrived"), ("flat", "goalDist")]),
    ("回喂航向不换算", "out.set(s.x(), s.z(), s.y(), yawToNavHeading(s.yaw()), s.speed(), driveTurnToNav(s.yawRate()));",
     "out.set(s.x(), s.z(), s.y(), s.yaw(), s.speed(), driveTurnToNav(s.yawRate()));", "flat,narrow_gate",
     [("flat", "arrived"), ("flat", "goalDist"), ("narrow_gate", "arrived"), ("narrow_gate", "hardHits")]),
    ("导航到达后不交给驾驶员停车点模式", "return GroundDriveIntent.toPoint(in.stopX, in.stopZ, ARRIVE_SPEED);", "return GroundDriveIntent.STOP;",
     "flat", [("flat", "driverArrived"), ("flat", "goalDist")]),
]


def compile_and_run(javac, java, folder, mode, only=None, bridge_src=None, replay=None):
    files = [gv1.WHEEL / f"{n}.java" for n in gv1.PURE_WHEEL] + [gv1.GROUND / f"{n}.java" for n in gv1.PURE_GROUND]
    files += sorted(NAV.glob("*.java")) + [bridge_src or BRIDGE, gv1.HULL, gv1.BENCH] + sorted(HARNESS.glob("*.java")) + [CHAIN, CHAIN_REPLAY]
    out_dir = Path(folder) / "classes"
    out_dir.mkdir(parents=True, exist_ok=True)
    subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(out_dir), *map(str, files)], check=True,
                   capture_output=True, text=True)
    props = [f"-Dchain.replay={replay}"] if replay else []
    cmd = [java, *props, "-cp", str(out_dir), "GroundChainBench", mode] + ([only] if only else [])
    r = subprocess.run(cmd, check=True, capture_output=True, text=True)
    return r.stdout


def parse(out):
    metrics, conv = {}, {}
    for line in out.splitlines():
        p = line.split()
        if len(p) == 4 and p[0] == "M":
            metrics.setdefault(p[1], {})[p[2]] = float(p[3])
        elif len(p) == 3 and p[0] == "C":
            conv[p[1]] = int(p[2])
    return metrics, conv


def check(metrics, gates, limit_time=True):
    rows, fails = [], []
    for scen, key, op, thr, label in gates:
        m = metrics.get(scen, {})
        if key not in m:
            rows.append((False, scen, key, "missing", label))
            fails.append(f"missing {scen}.{key}")
            continue
        v = m[key]
        ok = v <= thr if op == "<=" else v >= thr
        shown = f"{v:.4g} {'≤' if op == '<=' else '≥'} {thr}"
        rows.append((ok, scen, key, shown, label))
        if not ok:
            fails.append(f"{scen}.{key}: {shown} ({label})")
    if limit_time:
        for scen, m in metrics.items():
            if "time" in m and "timeLimit" in m:
                ok = m["time"] < m["timeLimit"] - 0.1
                rows.append((ok, scen, "time", f"{m['time']:.1f} < {m['timeLimit']:.0f}", "时限内结束"))
                if not ok:
                    fails.append(f"{scen}.time: {m['time']:.1f} (limit {m['timeLimit']:.0f})")
    return rows, fails


def run_mutant(javac, java, mut):
    name, old, new, only, expect = mut
    text = BRIDGE.read_text(encoding="utf-8")
    if text.count(old) != 1:
        return False, f"mutation anchor not found once ({text.count(old)})"
    with tempfile.TemporaryDirectory(prefix="radar-chain-mut-") as folder:
        mf = Path(folder) / "GroundNavBridge.java"
        mf.write_text(text.replace(old, new), encoding="utf-8")
        try:
            out = compile_and_run(javac, java, folder, "scenarios", only, mf)
        except subprocess.CalledProcessError:
            return True, "compile/run failed (counts as caught)"
    metrics, _ = parse(out)
    gates = [g for g in GATES if (g[0], g[1]) in expect]
    _, fails = check(metrics, gates, limit_time=False)
    return bool(fails), "; ".join(fails[:3]) if fails else "NOT CAUGHT: " + ", ".join(f"{s}.{k}={metrics.get(s, {}).get(k)}" for s, k in expect)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jdk")
    ap.add_argument("--verbose", action="store_true")
    ap.add_argument("--no-mutants", action="store_true")
    ap.add_argument("--only")
    ap.add_argument("--replay", help="write one replay JSON per scenario into this directory (GV-6 viewer)")
    args = ap.parse_args()
    jdk = args.jdk or os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    javac = str(Path(jdk) / "bin" / ("javac" + suffix)) if jdk else shutil.which("javac")
    if not javac or not Path(javac).is_file():
        javac = shutil.which("javac")
    if not javac:
        ap.error("No javac found; supply --jdk pointing to JDK 17 or newer")
    java = str(Path(javac).with_name("java" + suffix))
    with tempfile.TemporaryDirectory(prefix="radar-chain-") as folder:
        replay = None
        if args.replay:
            Path(args.replay).mkdir(parents=True, exist_ok=True)
            replay = str(Path(args.replay).resolve())
        out = compile_and_run(javac, java, folder, "all", args.only, replay=replay)
    if "DONE" not in out:
        print(out)
        print("FAILED: bench did not finish")
        sys.exit(1)
    metrics, conv = parse(out)
    rows, fails = check(metrics, [g for g in GATES if args.only is None or g[0] in args.only.split(",")])
    for k, v in sorted(conv.items()):
        rows.append((v == 1, "convert", k, str(v), "换算单元检查"))
        if v != 1:
            fails.append(f"convert.{k}")
    if not conv:
        fails.append("no convert checks")
    if not args.no_mutants and args.only is None:
        for mut in MUTANTS:
            caught, why = run_mutant(javac, java, mut)
            rows.append((caught, "mutant", mut[0], "", why))
            if not caught:
                fails.append(f"mutant not caught: {mut[0]}: {why}")
    for ok, s, key, shown, label in rows:
        if args.verbose or not ok:
            print(("OK   " if ok else "FAIL ") + f"{s:16s} {key:18s} {shown:26s} {label}")
    if args.verbose:
        print("--- raw ---")
        for s in sorted(metrics):
            print(s, " ".join(f"{k}={v:.4g}" for k, v in sorted(metrics[s].items())))
    if fails:
        print(f"FAILED {len(fails)} / {len(rows)}")
        for f in fails:
            print("  " + f)
        sys.exit(1)
    print(f"ALL PASSED ({len(rows)} gates)")


if __name__ == "__main__":
    main()
