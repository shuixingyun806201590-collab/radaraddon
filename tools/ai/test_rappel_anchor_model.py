#!/usr/bin/env python3
"""RP-1 v3 (user 11-14 "radaraddon:rappel_anchor 模型有点问题" -> "下半截零件像飘着"): the anchor's fairlead had gaps -
the cross bars 0.1 px short of the cheek feet, the exit eye 0.2 px clear of the straps - so it read as loose parts in the
air. Now every part of both models (stowed / deployed) touches another: one connected piece.
Checks: the element boxes form one connected group (touching = closed boxes overlap or meet face to face); the old models
(git: integrate before v3) were not; the fairlead parts specifically meet their neighbours; nothing outside the block's
collision shape that the player could see floating below it; z-fighting clean.
Run: python tools/ai/test_rappel_anchor_model.py
"""
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MOD = ROOT / "src/main/resources/assets/radaraddon/models/block"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib  # noqa: E402

PASS = FAIL = 0
EPS = 1e-6


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def touch(a, b):
    return all(a["from"][i] <= b["to"][i] + EPS and b["from"][i] <= a["to"][i] + EPS for i in range(3))


def groups(model):
    els = model["elements"]
    seen, out = set(), []
    for i in range(len(els)):
        if i in seen:
            continue
        stack, g = [i], []
        seen.add(i)
        while stack:
            k = stack.pop()
            g.append(k)
            for j in range(len(els)):
                if j not in seen and touch(els[k], els[j]):
                    seen.add(j)
                    stack.append(j)
        out.append(g)
    return out


def names(model, g):
    return sorted({model["elements"][k].get("name", "?") for k in g})


for name in ("rappel_anchor", "rappel_anchor_stowed"):
    m = json.loads((MOD / f"{name}.json").read_text(encoding="utf-8"))
    gs = groups(m)
    check(len(gs) == 1, f"M1 {name}: one connected piece ({[names(m, g) for g in gs] if len(gs) > 1 else 'ok'})")
    els = {e.get("name"): [x for x in m["elements"] if x.get("name") == e.get("name")] for e in m["elements"]}
    for part, neighbour in (("fairlead bar", "cheek foot"), ("fairlead strap", "fairlead bar"), ("roller", "fairlead strap"),
                            ("exit eye", "fairlead strap")):
        ok = all(any(touch(a, b) for b in els.get(neighbour, [])) for a in els.get(part, []))
        check(bool(els.get(part)) and ok, f"M2 {name}: every {part} meets a {neighbour}")
    check(zfight_lib.scan_data(m) in ([], None), f"M3 {name}: no z-fighting faces")
    lo = min(e["from"][1] for e in m["elements"])
    check(lo >= 0.0, f"M3 {name}: nothing below the block's bottom face")

# the models before v3 (from git, the commit before this fix) were in pieces
try:
    old = subprocess.run(["git", "-C", str(ROOT), "show", "3f6260ad0:src/main/resources/assets/radaraddon/models/block/rappel_anchor.json"],
                         capture_output=True, text=True)
    if old.returncode == 0:
        om = json.loads(old.stdout)
        og = groups(om)
        check(len(og) > 1, f"M4 the old deployed model (integrate 3f6260ad0) was in {len(og)} pieces: "
                           + "; ".join(",".join(names(om, g)) for g in og if len(g) < len(om["elements"]) // 2))
    else:
        print("  (old model not in this checkout's history; M4 skipped)")
except FileNotFoundError:
    print("  (no git; M4 skipped)")

print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
