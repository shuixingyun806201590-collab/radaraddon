#!/usr/bin/env python3
"""PC-5 r2 (user 11-16 "radaraddon:twin_drag_chute 模型贴图有问题", screenshot: a plain grey box and, apart from it, a lone grey
slab, the world showing between them). Causes: the body had no fore face and the fore cap, a pixel smaller all round, left
a one-pixel slot - Minecraft draws faces one-sided, so through it the hollow housing showed only the far side's slab; the
shell UVs cut the sheet's panel line off (flat grey faces); the twin's 5.2 x 7.6 doors had the 16 x 16 door sheet squeezed
on; the open door leaves' top and bottom UVs ran past 0..16 (into neighbouring atlas sprites) and their fore edge was open.
Checks, the four housing models (drag_chute / twin_drag_chute, packed / spent):
  M1 every UV inside 0..16;
  M2 closed: every face an element leaves out is covered - just past it lies inside another element, or another element
     draws a face there the same way (one-sided faces: an uncovered gap shows the far side's back through the model);
  M3 big shell faces (both sides >= 3 px) show the whole panel sheet (its frame); thin ones a patch of one colour;
  M4 the door paint true to shape: on every door and painted leaf face the UV's x / y scale agree within 15 %;
  M5 the open leaves: painted face outward, bare steel toward the housing, clear of the body;
  M6 zfight clean; the sheets 16 x 16, a few flat colours (user 11-12 "贴图不要做的太脏"), the twin's door sheet drawn as
     its UV reads (red ring, white line, the centre plate), the twin models on it, the single on the round-door sheet;
  M7 the models before this change (git) fail M2 and M4 (twin) / M1 (spent) - the regressions this guards.
Run: python tools/ai/test_drag_chute_model.py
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
V1 = "1e7c42864"   # integrate when the user screenshotted the twin housing
NAMES = ("drag_chute", "drag_chute_spent", "twin_drag_chute", "twin_drag_chute_spent")
AX = {"east": (0, 1), "west": (0, -1), "up": (1, 1), "down": (1, -1), "south": (2, 1), "north": (2, -1)}
# the face's (u, v) axes, as Minecraft lays a face's UV out
UV_AX = {"east": (2, 1), "west": (2, 1), "north": (0, 1), "south": (0, 1), "up": (0, 2), "down": (0, 2)}


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def uv_out(m):
    return [(e["name"], d, f["uv"]) for e in m["elements"] for d, f in e["faces"].items() if not all(0 <= u <= 16 for u in f["uv"])]


def inside(p, e, eps=1e-6):
    return all(e["from"][i] + eps < p[i] < e["to"][i] - eps for i in range(3))


def on_face(p, e, d, eps=1e-6):
    k, s = AX[d]
    plane = e["to"][k] if s > 0 else e["from"][k]
    return d in e["faces"] and abs(p[k] - plane) < eps and all(
        e["from"][i] - eps <= p[i] <= e["to"][i] + eps for i in range(3) if i != k)


def gaps(m, n=9, inset=0.05, step=0.01):
    """Points on left-out faces that nothing covers: (element, face, point)."""
    els, out = m["elements"], []
    for i, e in enumerate(els):
        for d, (k, s) in AX.items():
            if d in e["faces"]:
                continue
            a, b = [j for j in range(3) if j != k]
            plane = e["to"][k] if s > 0 else e["from"][k]
            for ia in range(n):
                for ib in range(n):
                    p = [0.0, 0.0, 0.0]
                    p[k] = plane
                    p[a] = e["from"][a] + inset + (e["to"][a] - e["from"][a] - 2 * inset) * ia / (n - 1)
                    p[b] = e["from"][b] + inset + (e["to"][b] - e["from"][b] - 2 * inset) * ib / (n - 1)
                    q = list(p)
                    q[k] += s * step
                    if not any(j != i and (inside(q, f) or on_face(p, f, d)) for j, f in enumerate(els)):
                        out.append((e["name"], d, [round(c, 2) for c in p]))
    return out


def size(e, d):
    u, v = UV_AX[d]
    return e["to"][u] - e["from"][u], e["to"][v] - e["from"][v]


def texels(uv):
    u0, v0, u1, v1 = min(uv[0], uv[2]), min(uv[1], uv[3]), max(uv[0], uv[2]), max(uv[1], uv[3])
    return [(x, y) for x in range(int(u0), max(int(u0) + 1, -int(-u1))) for y in range(int(v0), max(int(v0) + 1, -int(-v1)))]


def shell_bad(m, sheet):
    bad = []
    for e in m["elements"]:
        for d, f in e["faces"].items():
            if f["texture"] != "#shell":
                continue
            w, h = size(e, d)
            if min(w, h) >= 3:
                if sorted([f["uv"][0], f["uv"][2]]) != [0, 16] or sorted([f["uv"][1], f["uv"][3]]) != [0, 16]:
                    bad.append((e["name"], d, f["uv"]))
            elif len({sheet.getpixel(t) for t in texels(f["uv"])}) != 1:
                bad.append((e["name"], d, f["uv"], "thin face, mixed texels"))
    return bad


def paint_bad(m):
    bad = []
    for e in m["elements"]:
        for d, f in e["faces"].items():
            if f["texture"] != "#door":
                continue
            w, h = size(e, d)
            su, sv = abs(f["uv"][2] - f["uv"][0]) / w, abs(f["uv"][3] - f["uv"][1]) / h
            if abs(su / sv - 1) > 0.15:
                bad.append((e["name"], d, round(su / sv, 2)))
    return bad


shell = Image.open(RES / "textures/block/drag_chute_shell.png").convert("RGBA")
for name in NAMES:
    m = json.loads((RES / f"models/block/{name}.json").read_text(encoding="utf-8"))
    els = m["elements"]
    check(not uv_out(m), f"M1 {name}: every UV inside 0..16 ({uv_out(m)[:3]})")
    g = gaps(m)
    check(not g, f"M2 {name}: closed, no gap into the hollow housing ({len(g)} uncovered points, e.g. {g[:2]})")
    check(not shell_bad(m, shell), f"M3 {name}: shell faces show the panel sheet ({shell_bad(m, shell)[:3]})")
    check(not paint_bad(m), f"M4 {name}: the door paint true to shape ({paint_bad(m)})")
    body = next(e for e in els if e["name"] == "body")
    leaves = [e for e in els if e["name"] == "door leaf"]
    check(len(leaves) == (0 if "spent" not in name else 2 if "twin" in name else 1), f"M5 {name}: the open leaves ({len(leaves)})")
    for lf in leaves:
        out = "west" if lf["to"][0] <= body["from"][0] else "east"
        inn = "east" if out == "west" else "west"
        check(lf["faces"][out]["texture"] == "#door" and lf["faces"][inn]["texture"] == "#steel" and len(lf["faces"]) == 6,
              f"M5 {name}: leaf painted outward ({out}), steel inside, all six faces")
        check(lf["to"][0] <= body["from"][0] or lf["from"][0] >= body["to"][0], f"M5 {name}: leaf clear of the body")
    check(zfight_lib.scan_data(m) in ([], None), f"M6 {name}: zfight clean")
    door = m["textures"]["door"]
    check(door == "radaraddon:block/" + ("drag_chute_door_twin" if "twin" in name else "drag_chute_door")
          and (RES / f"textures/block/{door.split('/')[-1]}.png").exists(), f"M6 {name}: its door sheet ({door})")

for tex in ("drag_chute_shell", "drag_chute_door", "drag_chute_door_twin", "drag_chute_rim", "drag_chute_bay"):
    im = Image.open(RES / f"textures/block/{tex}.png").convert("RGBA")
    check(im.size == (16, 16) and im.getcolors(5) is not None, f"M6 {tex}: 16 x 16, a few flat colours")
tw = Image.open(RES / "textures/block/drag_chute_door_twin.png").convert("RGB")
red = tw.getpixel((5, 4))
check(red[0] > 150 and red[1] < 90 and all(tw.getpixel(p) == red for p in ((10, 4), (5, 11), (10, 11), (7, 4), (5, 8))),
      "M6 twin door sheet: the red ring round the 6 x 8 door at 5..10 x 4..11")
check(all(min(tw.getpixel(p)) > 200 for p in ((6, 5), (9, 5), (6, 10), (9, 10))), "M6 twin door sheet: the white line inside it")
check(tw.getpixel((7, 7)) == tw.getpixel((8, 8)) and sum(tw.getpixel((7, 7))) > sum(tw.getpixel((7, 6))) + 60,
      "M6 twin door sheet: the plain centre plate, lighter than the field")
check(tw.getpixel((0, 0)) == tw.getpixel((7, 6)), "M6 twin door sheet: the rest the door's dark grey")

for name in NAMES:
    old = subprocess.run(["git", "-C", str(ROOT), "show", f"{V1}:src/main/resources/assets/radaraddon/models/block/{name}.json"],
                         capture_output=True, text=True)
    if old.returncode != 0:
        print(f"  ({V1} not in this checkout's history; M7 {name} skipped)")
        continue
    m = json.loads(old.stdout)
    check(bool(gaps(m)), f"M7 {name} before: the slot round the fore cap fails M2")
    if "twin" in name:
        check(bool(paint_bad(m)), f"M7 {name} before: the squeezed door fails M4")
    if "spent" in name:
        check(bool(uv_out(m)), f"M7 {name} before: the leaf's UVs past the sheet fail M1")

print(f"{PASS}/{PASS + FAIL} passed")
sys.exit(1 if FAIL else 0)
