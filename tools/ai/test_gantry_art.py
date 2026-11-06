#!/usr/bin/env python3
"""GAN-A v2 / v3 (user 11-06: "龙门吊的相关模型你重置一下 一堆bug 还很丑", then "这轮子都没建模好啊" with dock-crane
references): offline checks of the gantry block models so the v1 kinds of bug do not come back - every texture they name
exists, elements stay inside the block (the bogie's flanges may reach half a pixel down beside the rail head), no two
elements put a face on the same plane facing the same way over the same area (z-fighting; round wheels are nested boxes
each a little narrower, showing the same texel at the same point, one texel per model pixel), the gantry base's shaft
ports are see-through at the block centre (Create's half shafts turn in them), the rail does not occlude its neighbours
and its shape is the model's; v3: the travel bogie block (wheels on the rail head, registered, shape = model).
"""
import json
import re
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
J = ROOT / "src/main/java/com/yourname/radaraddon"
NAMES = ("crane_trolley", "crane_gantry_base", "crane_gantry_base_powered", "crane_rail", "crane_gantry_bogie")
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
    low = lambda e, k: -0.5 if (n == "crane_gantry_bogie" and e["name"] == "flange" and k == 1) else 0
    inside = all(low(e, k) <= e["from"][k] < e["to"][k] <= 16 for e in m["elements"] for k in range(3))
    check(inside, f"{n}: elements inside the block (bogie flanges: down to -0.5 beside the rail head), positive size")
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

# round wheels: nested boxes of one disc show the same texel at the same point, one texel per model pixel
wheel_png = Image.open(RES / "textures/block/crane_trolley_wheel.png").convert("RGBA")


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


def discs(m, name):
    """The model's discs called name: groups of three nested boxes (consecutive, same axle)."""
    els = [e for e in m["elements"] if e["name"] == name]
    return [els[i:i + 3] for i in range(0, len(els), 3)]


def disc_ok(group):
    ok = len(group) == 3
    for e in group:
        for d in ("east", "west"):
            if d not in e["faces"]:
                continue
            uv = e["faces"][d]["uv"]
            # one texel per model pixel, both ways; the face's texels opaque
            ok &= abs((uv[2] - uv[0]) - (e["to"][2] - e["from"][2])) < 1e-9
            ok &= abs((uv[3] - uv[1]) - (e["to"][1] - e["from"][1])) < 1e-9
            ok &= all(wheel_png.getpixel((int(u), int(v)))[3] == 255
                      for u in range(int(uv[0]), int(uv[2])) for v in range(int(uv[1]), int(uv[3])))
    for i in range(3):
        for j in range(i + 1, 3):
            a, b = group[i], group[j]
            za, zb = max(a["from"][2], b["from"][2]), min(a["to"][2], b["to"][2])
            ya, yb = max(a["from"][1], b["from"][1]), min(a["to"][1], b["to"][1])
            for d in ("east", "west"):
                if d in a["faces"] and d in b["faces"]:
                    for p in ((za + 0.25, ya + 0.25), (zb - 0.25, yb - 0.25), ((za + zb) / 2, (ya + yb) / 2)):
                        ta, tb = tex_at(a, d, p), tex_at(b, d, p)
                        ok &= abs(ta[0] - tb[0]) < 1e-6 and abs(ta[1] - tb[1]) < 1e-6
    # nested: each next box wider and shorter, a little narrower in x
    ok &= all(group[k + 1]["to"][2] - group[k + 1]["from"][2] > group[k]["to"][2] - group[k]["from"][2] and
              group[k + 1]["to"][1] - group[k + 1]["from"][1] < group[k]["to"][1] - group[k]["from"][1] and
              group[k + 1]["from"][0] >= group[k]["from"][0] and group[k + 1]["to"][0] <= group[k]["to"][0]
              for k in range(len(group) - 1))
    return ok


tr = models["crane_trolley"]
tw = discs(tr, "wheel")
check(len(tw) == 4 and all(disc_ok(g) for g in tw), "trolley: four round 6 px wheels, same texels where their boxes overlap")
check(all(min(e["from"][1] for e in g) == 0 and max(e["to"][1] for e in g) == 6 for g in tw)
      and min(e["from"][1] for e in tr["elements"] if e["name"] == "side frame") == 6,
      "trolley: wheels stand on the girder (y 0..6), the side frames sit on them")
bg = models["crane_gantry_bogie"]
rail_head = [e for e in models["crane_rail"]["elements"] if e["name"] == "rail head"][0]
treads, flanges = discs(bg, "tread"), discs(bg, "flange")
check(len(treads) == 2 and len(flanges) == 4 and all(disc_ok(g) for g in flanges), "bogie: two wheels, double flanged")
check(all(min(e["from"][1] for e in g) == 0 and e["from"][0] == rail_head["from"][0] and e["to"][0] == rail_head["to"][0]
          for g in treads for e in g), "bogie: the treads stand on the rail head (y 0, x = the head's x)")
check(all(min(e["from"][1] for e in g) < 0 and (max(e["to"][0] for e in g) <= rail_head["from"][0]
          or min(e["from"][0] for e in g) >= rail_head["to"][0]) for g in flanges),
      "bogie: the flanges reach down either side of the rail head, clear of it")
check(sum(1 for e in bg["elements"] if e["name"] == "axle box") == 4 and
      any(e["name"] == "travel motor" for e in bg["elements"]), "bogie: axle boxes and a travel motor")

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
# v3: the bogie block
bog = (J / "crane/rig/CraneBogieBlock.java").read_text(encoding="utf-8")
mod = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
check(".noOcclusion()" in bog and "extends Block {" in bog and "EntityBlock" not in bog and "IBE<" not in bog,
      "bogie: no occlusion, a plain block (no block entity, no logic)")
first = [float(x) for x in re.search(r"BOXES = \{\{([^}]*)\}", bog).group(1).split(",")]
body = [e for e in bg["elements"] if e["name"] in ("tread", "flange", "axle box", "end carriage")]
check(first == [min(e["from"][0] for e in body), 0, min(max(e["from"][2], 0) for e in body),
                max(e["to"][0] for e in body), max(e["to"][1] for e in body), max(e["to"][2] for e in body)],
      f"bogie: the shape's main box is the model's wheels + end carriage ({first})")
check("16 - b[5], b[1], b[0], 16 - b[2], b[4], b[3]" in bog, "bogie: along x the shape turns as the block state (y 90)")
check("below.getBlock() instanceof CraneRailBlock ? below.getValue(CraneRailBlock.AXIS)" in bog, "bogie: placed on a rail it takes the rail's axis")
bb = json.loads((RES / "blockstates/crane_gantry_bogie.json").read_text(encoding="utf-8"))["variants"]
check(bb == {"axis=z": {"model": "radaraddon:block/crane_gantry_bogie"}, "axis=x": {"model": "radaraddon:block/crane_gantry_bogie", "y": 90}},
      "bogie: block states along z / x")
check('BLOCKS.register(\n      "crane_gantry_bogie"' in mod and 'ITEMS.register(\n      "crane_gantry_bogie"' in mod
      and "RadarAddonMod.CRANE_GANTRY_BOGIE_ITEM" in (J / "RadarAddonCreativeTabs.java").read_text(encoding="utf-8"),
      "bogie: block + item registered, in the creative tab")
for f in ("assets/radaraddon/models/item/crane_gantry_bogie.json", "data/radaraddon/loot_tables/blocks/crane_gantry_bogie.json",
          "data/radaraddon/recipes/crane_gantry_bogie.json"):
    check((ROOT / "src/main/resources" / f).exists(), f"bogie: {f}")
for lang in ("en_us", "zh_cn"):
    lj = json.loads((RES / f"lang/{lang}.json").read_text(encoding="utf-8"))
    check("block.radaraddon.crane_gantry_bogie" in lj and "radaraddon.crane_gantry_bogie.tooltip" in lj, f"bogie: {lang} name and tooltip")
print(f"test_gantry_art: {PASS} passed, {FAIL} failed")
raise SystemExit(1 if FAIL else 0)
