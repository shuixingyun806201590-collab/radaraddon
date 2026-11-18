#!/usr/bin/env python3
"""GV-RG town tour (docs/ai/tasks/2026-11-17-gvrg-real-game-tanks.md; towns: 工作经验/tech/TK-020-town-nav-refs.md): the full ground chain
(GV-2 nav + GV-1 driver + the real track / car hull physics, as test_ground_chain) drives a T-72 and the wheeled IFV through every TK-020
reference town: into the town from its main street to the street nearest its centre ("_in"), and from there across to the farthest
street ("_x"). One bench JVM per town (each scenario loads its whole town). Prints a scorecard; with --gate, fails when a march does not
arrive, gives up, ends at a stand-in goal, hits a wall, flips or goes into deep water.
Usage: python tools/ai/test_ground_towns.py [--towns plain,hill] [--gate] [--jdk DIR] [--out DIR]   (the towns are exported from this
tree's planner: ground_worlds.py, cached by source hash)"""
import argparse, os, subprocess, sys, tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ground_worlds  # noqa: E402
import test_ground_chain as chain  # noqa: E402  (same compile list and output format)

TOWNS = ["plain", "hill", "coast", "riverside", "valley", "mc-river", "mc-river-hills", "mc-hills", "mc-coast", "bay", "estuary", "capital"]
GATES = [("arrived", ">=", 1), ("failed", "<=", 0), ("partial", "<=", 0), ("solidHits", "<=", 0), ("flip", "<=", 0), ("deepWater", "<=", 0)]


def compile_bench(javac, folder):
    files = [chain.gv1.WHEEL / f"{n}.java" for n in chain.gv1.PURE_WHEEL] + [chain.gv1.GROUND / f"{n}.java" for n in chain.gv1.PURE_GROUND]
    files += sorted(chain.NAV.glob("*.java")) + [chain.BRIDGE, chain.gv1.HULL, chain.gv1.CAR_HULL, chain.gv1.BENCH] + sorted(chain.HARNESS.glob("*.java"))
    files += [chain.CHAIN] + chain.SIEGE + [chain.gv1.CREW / f"{n}.java" for n in chain.gv1.PURE_CREW]
    out = Path(folder) / "classes"
    out.mkdir(parents=True, exist_ok=True)
    subprocess.run([javac, "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none", "-d", str(out), *map(str, files)], check=True,
                   capture_output=True, text=True)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--towns", default=",".join(TOWNS))
    ap.add_argument("--gate", action="store_true")
    ap.add_argument("--jdk")
    ap.add_argument("--out")
    args = ap.parse_args()
    javac, java = ground_worlds.tools(args.jdk)
    towns = [t for t in args.towns.split(",") if t]
    gw = ground_worlds.ensure(specs=[f"city:{t}" for t in towns], javac=javac, java=java, out=args.out)
    print(f"towns from {gw}")
    metrics = {}
    with tempfile.TemporaryDirectory(prefix="radar-towns-") as folder:
        classes = compile_bench(javac, folder)
        for t in towns:
            r = subprocess.run([java, "-Xmx3g", f"-Dgw.dir={gw}", f"-Dtour.towns={t}", "-cp", str(classes), "GroundChainBench", "tours"],
                               capture_output=True, text=True)
            if r.returncode != 0 or "DONE" not in r.stdout:
                print(f"FAILED: bench on {t}\n{r.stdout[-2000:]}\n{r.stderr[-2000:]}")
                return 1
            m, _ = chain.parse(r.stdout)
            metrics.update(m)
            for s in sorted(m):
                v = m[s]
                print(f"  {s:28s} arrived {v.get('arrived', 0):.0f} time {v.get('time', 0):6.1f}/{v.get('timeLimit', 0):4.0f} travelled {v.get('travelled', 0):6.1f}"
                      f" partial {v.get('partial', 0):.0f} failed {v.get('failed', 0):.0f} navStuck {v.get('navStuck', 0):.0f} solidHits {v.get('solidHits', 0):.0f}"
                      f" minClear {v.get('minClear', 0):.2f} replans {v.get('replans', 0):.0f} flip {v.get('flip', 0):.0f} deepWater {v.get('deepWater', 0):.0f}",
                      flush=True)
    fails = []
    for s, v in sorted(metrics.items()):
        for k, op, thr in GATES:
            x = v.get(k)
            if x is None or not (x >= thr if op == ">=" else x <= thr):
                fails.append(f"{s}.{k} = {x}")
        if v.get("time", 0) >= v.get("timeLimit", 1e9) - 0.1:
            fails.append(f"{s}.time = {v.get('time')} (limit {v.get('timeLimit')})")
    arrived = sum(1 for v in metrics.values() if v.get("arrived", 0) >= 1)
    print(f"tour: {arrived}/{len(metrics)} marches arrived; {len(fails)} gate misses")
    for f in fails:
        print("  MISS " + f)
    if args.gate and fails:
        print("FAILED")
        return 1
    print("DONE" if not args.gate else "ALL PASSED")
    return 0


if __name__ == "__main__":
    sys.exit(main())
