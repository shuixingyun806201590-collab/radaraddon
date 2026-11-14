#!/usr/bin/env python3
"""PC-6 r2 (user 11-14 "灯的模型需要改", screenshot): the jump light v1 squeezed the 16 x 16 lens sheet onto a 5 x 3 face (an
oval, stretched), sat a flat box on a big plate and had two flat slats for hoods. v2: round lamps - a gunmetal ring, a lens
whose face shows its sheet at 1:1, a three-sided visor.
Checks, both models (red lit / green lit):
  L1 every lens face maps texels 1:1 (uv span = face size, within 3 %), square;
  L2 the lens sheets draw a round lamp at 1:1 (the 4 x 4 the face shows has its corners in the ring's colour), lit
     brighter than unlit, red red and green green;
  L3 each lamp has a ring and a three-sided visor (a top and two sides) standing proud of the lens;
  L4 one connected piece (every box touches another), nothing outside the block's shape, zfight clean;
  L5 the lit lens full bright: exactly one per model, the right colour;
  L6 the v1 model (git, before this change) fails L1 - the regression this guards.
Run: python tools/ai/test_jump_light_model.py
"""
import json
import subprocess
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib  # noqa: E402

PASS = FAIL = 0
V1 = "5c1c3340b"   # integrate's merge of PC-6 (the model the user screenshotted)


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def lens_one_to_one(m):
    bad = []
    for e in m["elements"]:
        if not e["name"].endswith("lamp"):
            continue
        f = e["faces"].get("south")
        w, h = e["to"][0] - e["from"][0], e["to"][1] - e["from"][1]
        u = abs(f["uv"][2] - f["uv"][0]), abs(f["uv"][3] - f["uv"][1])
        if abs(u[0] - w) > 0.03 * w + 0.15 or abs(u[1] - h) > 0.03 * h + 0.15 or abs(w - h) > 0.15:
            bad.append((e["name"], (w, h), u))
    return bad


def touch(a, b, eps=1e-6):
    return all(a["from"][i] <= b["to"][i] + eps and b["from"][i] <= a["to"][i] + eps for i in range(3))


for name, lit in (("jump_light", "red lamp"), ("jump_light_go", "green lamp")):
    m = json.loads((RES / f"models/block/{name}.json").read_text(encoding="utf-8"))
    els = m["elements"]
    check(not lens_one_to_one(m) and sum(e["name"].endswith("lamp") for e in els) == 2, f"L1 {name}: lens faces 1:1, square ({lens_one_to_one(m)})")
    for colour in ("red", "green"):
        lens = next(e for e in els if e["name"] == f"{colour} lamp")
        rings = [e for e in els if e["name"] == f"{colour} ring"]
        visors = [e for e in els if e["name"] == f"{colour} visor"]
        cx, cy = (lens["from"][0] + lens["to"][0]) / 2, (lens["from"][1] + lens["to"][1]) / 2
        top = [v for v in visors if v["from"][1] > lens["to"][1] and v["from"][0] < cx < v["to"][0]]
        side = [v for v in visors if v["to"][0] < cx or v["from"][0] > cx]
        check(len(rings) >= 2 and all(r["from"][0] < lens["from"][0] or r["from"][1] < lens["from"][1] for r in rings),
              f"L3 {name} {colour}: a ring round the lens")
        check(len(top) == 1 and len(side) == 2 and all(v["to"][2] > lens["to"][2] + 0.5 for v in top + side),
              f"L3 {name} {colour}: a three-sided visor standing proud of the lens")
    groups, seen = 0, set()
    for i in range(len(els)):
        if i in seen:
            continue
        groups += 1
        stack = [i]
        seen.add(i)
        while stack:
            k = stack.pop()
            for j in range(len(els)):
                if j not in seen and touch(els[k], els[j]):
                    seen.add(j)
                    stack.append(j)
    check(groups == 1, f"L4 {name}: one connected piece ({groups})")
    check(all(0 <= e["from"][i] <= e["to"][i] <= 16 for e in els for i in range(3)), f"L4 {name}: inside the block")
    check(zfight_lib.scan_data(m) in ([], None), f"L4 {name}: zfight clean")
    full = [e["name"] for e in els for f in e["faces"].values() if "forge_data" in f]
    check(full == [lit], f"L5 {name}: the lit lens full bright ({full})")

ring = Image.open(RES / "textures/block/jump_light_bezel.png").convert("RGB")
for colour, hue in (("red", 0), ("green", 1)):
    on = Image.open(RES / f"textures/block/jump_light_{colour}_on.png").convert("RGB")
    off = Image.open(RES / f"textures/block/jump_light_{colour}_off.png").convert("RGB")
    corners = [on.getpixel(p) for p in ((6, 6), (9, 6), (6, 9), (9, 9))]
    check(all(sum(c) < 200 for c in corners) and sum(on.getpixel((8, 8))) > 300, f"L2 {colour}: a round lamp in the 4 x 4 (dark corners, bright core)")
    core = on.getpixel((8, 7))
    check(core[hue] > 1.5 * max(core[(hue + 1) % 3], core[(hue + 2) % 3]), f"L2 {colour}: the colour {core}")
    check(sum(off.getpixel((8, 7))) < 0.5 * sum(core), f"L2 {colour}: unlit dim")
check(sum(ring.getpixel((8, 8))) < 220, "L2 the ring dark gunmetal")

old = subprocess.run(["git", "-C", str(ROOT), "show", f"{V1}:src/main/resources/assets/radaraddon/models/block/jump_light.json"],
                     capture_output=True, text=True)
if old.returncode == 0:
    check(bool(lens_one_to_one(json.loads(old.stdout))), "L6 the v1 lens (16 x 16 on a 5 x 3 face) fails L1")
else:
    print("  (v1 not in this checkout's history; L6 skipped)")

print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
