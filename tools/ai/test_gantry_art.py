#!/usr/bin/env python3
"""GAN-A v2 (user 11-06: "龙门吊的相关模型你重置一下 一堆bug 还很丑"): offline checks of the gantry block models so the v1
kinds of bug do not come back - every texture they name exists, elements stay inside the block, no two elements put a
face on the same plane facing the same way over the same area (z-fighting, the wheels' cross included: its wide box
sits 0.05 px inside the tall one and maps the same texture pixels), the gantry base's shaft ports are see-through at the block centre
(Create's half shafts turn in them), the rail does not occlude its neighbours and its shape is the model's.
"""
import json
import re
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
J = ROOT / "src/main/java/com/yourname/radaraddon"
NAMES = ("crane_trolley", "crane_gantry_base", "crane_gantry_base_powered", "crane_rail")
AXIS = {"north": 2, "south": 2, "west": 0, "east": 0, "up": 1, "down": 1}
AT = {"north": "from", "south": "to", "west": "from", "east": "to", "up": "to", "down": "from"}
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def tex_path(ref):
    ns, path = ref.split(":", 1)
    return RES / "textures" / (path + ".png") if ns == "radaraddon" else None


models = {n: json.loads((RES / f"models/block/{n}.json").read_text(encoding="utf-8")) for n in NAMES}
for n, m in models.items():
    refs = set(m["textures"].values())
    missing = [r for r in refs if r.startswith("radaraddon:") and not tex_path(r).exists()]
    check(not missing, f"{n}: every texture exists ({missing})")
    keys = set(m["textures"])
    used = {f["texture"][1:] for e in m["elements"] for f in e["faces"].values()}
    check(used <= keys and "particle" in keys, f"{n}: every face's texture is defined, particle set")
    check(m.get("render_type") == "minecraft:cutout", f"{n}: cutout render type")
    inside = all(0 <= e["from"][k] < e["to"][k] <= 16 for e in m["elements"] for k in range(3))
    check(inside, f"{n}: elements inside the block, positive size")
    check(all("uv" in f for e in m["elements"] for f in e["faces"].values()), f"{n}: every face's UV written out")
    # same-direction coplanar overlaps
    bad = []
    els = m["elements"]
    for i in range(len(els)):
        for j in range(i + 1, len(els)):
            a, b = els[i], els[j]
            for d in a["faces"]:
                if d not in b["faces"]:
                    continue
                ax = AXIS[d]
                if abs(a[AT[d]][ax] - b[AT[d]][ax]) > 1e-9:
                    continue
                o = [k for k in range(3) if k != ax]
                ov = all(min(a["to"][k], b["to"][k]) - max(a["from"][k], b["from"][k]) > 1e-9 for k in o)
                if ov:
                    bad.append(f"{a['name']} / {b['name']} {d}")
    check(not bad, f"{n}: no z-fighting face pairs ({bad})")

# the trolley's wheels: the two boxes of a wheel map the same texture pixel to the same point where they overlap
tr = models["crane_trolley"]
tall = [e for e in tr["elements"] if e["name"] == "wheel tall"]
wide = [e for e in tr["elements"] if e["name"] == "wheel wide"]
check(len(tall) == 4 and len(wide) == 4, "trolley: four round wheels (a tall and a wide box each)")


def tex_at(e, d, p):
    """Texture pixel (u, v) of face d of element e at the model point p (2 coordinates in the face plane, Minecraft's
    east / west convention: u along -z for east, +z for west; v down from the top)."""
    uv = e["faces"][d]["uv"]
    z0, z1, y0, y1 = e["from"][2], e["to"][2], e["from"][1], e["to"][1]
    fz = (p[0] - z0) / (z1 - z0)
    fy = (y1 - p[1]) / (y1 - y0)
    if d == "east":
        fz = 1 - fz
    return uv[0] + fz * (uv[2] - uv[0]), uv[1] + fy * (uv[3] - uv[1])


same = True
for t, w in zip(tall, wide):
    for d in ("east", "west"):
        for p in ((t["from"][2] + 0.5, w["from"][1] + 0.5), (t["to"][2] - 0.5, w["to"][1] - 0.5)):
            a, b = tex_at(t, d, p), tex_at(w, d, p)
            same &= abs(a[0] - b[0]) < 1e-6 and abs(a[1] - b[1]) < 1e-6
check(same, "trolley wheels: the cross's two boxes show the same pixels where they overlap (no visible fight)")

# the gantry base's shaft ports: see-through at the block centre on back / west / east, opaque front
gb = models["crane_gantry_base"]
port = Image.open(RES / "textures/block/crane_gantry_port.png").convert("RGBA")
check(port.getpixel((7, 7))[3] == 0 and port.getpixel((8, 8))[3] == 0 and port.getpixel((0, 0))[3] == 255,
      "port texture: a transparent hole in the middle, opaque plate round it")
ok = True
for e in gb["elements"]:
    for d, f in e["faces"].items():
        if f["texture"] != "#port":
            continue
        uv = f["uv"]
        # the block centre (8, 8) on this face: v of y = 8, u of the horizontal coordinate 8
        y0, y1 = e["from"][1], e["to"][1]
        v = uv[1] + (y1 - 8) / (y1 - y0) * (uv[3] - uv[1])
        u = (uv[0] + uv[2]) / 2
        ok &= abs(v - 7.5) <= 1.0 and abs(u - 8) <= 1.0 and port.getpixel((int(u), int(v)))[3] == 0
ports = sorted(d for e in gb["elements"] for d, f in e["faces"].items() if f["texture"] == "#port")
check(ok and ports == ["east", "south", "west"], f"gantry base: see-through ports at the block centre on back / sides ({ports})")
check(all(f["texture"] != "#port" for e in gb["elements"] for d, f in e["faces"].items() if d == "north"),
      "gantry base: the front (gantry side) is closed")

# the rail: no occlusion, shape = model
rail = (J / "crane/rig/CraneRailBlock.java").read_text(encoding="utf-8")
rm = models["crane_rail"]
bed = [e for e in rm["elements"] if e["name"] == "bed"][0]
check(".noOcclusion()" in rail, "rail: does not occlude its neighbours (v1 bug: faces next to it culled, world seen through)")
m = re.search(r"Block\.box\(0, 0, 0, 16, (\d+), 16\)", rail)
check(m and int(m.group(1)) == bed["to"][1], "rail: collision bed height = the model's bed")
check("Block.box(5, 12, 0, 11, 16, 16)" in rail and "Block.box(0, 12, 5, 16, 16, 11)" in rail
      and max(e["to"][1] for e in rm["elements"]) == 16, "rail: the rail part of the shape reaches the block top, both axes")
check(all(("cullface" in f) == (d != "up") for d, f in bed["faces"].items()) and
      all("cullface" not in f for e in rm["elements"] if e is not bed for f in e["faces"].values()),
      "rail: only the bed's sides / bottom cull against full neighbours (its top and the rail never)")
# block states still point at these models
bs = json.loads((RES / "blockstates/crane_trolley.json").read_text(encoding="utf-8"))["variants"]
check(all(v["model"] == "radaraddon:block/crane_trolley" for v in bs.values()) and len(bs) == 8, "trolley block states unchanged")
print(f"test_gantry_art: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
