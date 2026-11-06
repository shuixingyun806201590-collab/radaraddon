#!/usr/bin/env python3
"""PL-016 S8 render cost check (offline, standard library): for every soldier model, vertices drawn per soldier at each LOD level
(SoldierLod.EDGE, read from the Java source; same longest-edge rule as SamNode.soldierLod) and key-search steps per frame for the
old per-axis linear scan (SamTrack.sample) vs the soldier path's one binary search per track (SamTrack.sample3), plus a check that
both searches pick the same key segment on the real tracks. Fails unless the soldier path cuts both (search steps cut to 1/20; vertices at far <= 60 %, mid <= 80 % of full). Usage: python tools/ai/soldier-tests/lod_counts.py"""
import bisect, glob, json, math, pathlib, re, sys

ROOT = pathlib.Path(__file__).resolve().parents[3]
src = (ROOT / "src/main/java/com/yourname/radaraddon/campaign/soldier/SoldierLod.java").read_text(encoding="utf-8")
EDGE = [float(x.rstrip("f")) for x in re.search(r"EDGE = \{([^}]*)\}", src).group(1).replace(" ", "").split(",")]
NEAR, MID, MAX = (float(re.search(name + r" = ([0-9.]+)", src).group(1)) for name in ("NEAR", "MID", "MAX"))


def edge(q):
    return max(math.dist(q[a * 8:a * 8 + 3], q[((a + 1) % 4) * 8:((a + 1) % 4) * 8 + 3]) for a in range(4))


def linear_steps(keys, t):
    if not keys or t <= keys[0][0]: return 1, 0
    for i in range(1, len(keys)):
        if t <= keys[i][0]: return i, i
    return len(keys), len(keys)


def binary(keys, t):
    if not keys or t <= keys[0][0]: return 0
    if t > keys[-1][0]: return len(keys)
    times = [k[0] for k in keys]
    return bisect.bisect_left(times, t, 1, len(keys) - 1 + 1)


fail = 0
worst_old = worst_new = 0
for f in sorted(glob.glob(str(ROOT / "src/main/resources/assets/radaraddon/sam_models/soldier_*.json"))):
    d = json.load(open(f))
    quads, tracks = [], []

    def walk(n):
        quads.extend(n["q"])
        for k in "prs": tracks.append(n["launch"][k])
        for c in n["children"]: walk(c)

    for n in d["nodes"]: walk(n)
    E = [edge(q) for q in quads]
    verts = [4 * sum(e >= m for e in E) if m > 0 else 4 * len(E) for m in EDGE]
    # key search work at many clip times: old = 3 axes x linear scan per track; new = one binary search per non-empty track
    old_steps = new_steps = samples = 0
    length = max((t[-1][0] for t in tracks if t), default=0)
    for s in range(0, 101):
        t = length * s / 100
        for keys in tracks:
            steps, idx = linear_steps(keys, t)
            old_steps += 3 * steps
            if keys:
                new_steps += max(1, math.ceil(math.log2(max(2, len(keys)))))
                b = binary(keys, t)
                lin = idx if t <= keys[-1][0] else len(keys)
                if t > keys[0][0] and b != lin:
                    print(f"FAIL {pathlib.Path(f).name}: binary search picks key {b}, linear {lin} at t={t}")
                    fail += 1
        samples += 1
    old_steps //= samples
    new_steps //= samples
    # cost model per soldier per frame: one unit per vertex, one per search step
    old_cost = 4 * len(E) + old_steps
    costs = [v + new_steps for v in verts]
    print(f"{pathlib.Path(f).stem:24s} vertices near/mid/far {verts[0]}/{verts[1]}/{verts[2]}  key steps old {old_steps} new {new_steps}"
          f"  cost old {old_cost} -> near {costs[0]} ({costs[0] / old_cost:.0%}) mid {costs[1] / old_cost:.0%} far {costs[2] / old_cost:.0%}")
    # the two costs are checked apart (a vertex costs far more than a key comparison; their ratio is not measured here)
    if new_steps * 20 > old_steps:
        print(f"FAIL {pathlib.Path(f).name}: key search not cut to 1/20")
        fail += 1
    if verts[2] > 0.6 * verts[0] or verts[1] > 0.8 * verts[0]:
        print(f"FAIL {pathlib.Path(f).name}: far LOD keeps over 60% (mid 80%) of the vertices")
        fail += 1
print(f"LOD bands: full < {NEAR:.0f}, edge >= {EDGE[1]} < {MID:.0f}, edge >= {EDGE[2]} to {MAX:.0f}, nothing past {MAX:.0f}")
print("lod counts:", "PASS" if fail == 0 else f"{fail} FAIL")
sys.exit(1 if fail else 0)
