"""TKG-1 tank gun art, first version (card docs/ai/tasks/2026-11-24-tkg1-tank-gun-first-round.md 3.4, PL-032 section 6
art rules): 16 px a block, cool gun-steel ramp of 5 tones, flat fills with a dark outline, so it sits beside CBC's steel
parts. Everything painted here; no CBC or Modern Warfare texture copied.
  - tank_gun_barrel (v2, user 11-24 "没有cbc的美术风格 ... 比cbcms的标准炮还要小（标准炮是203 细炮是152）"): a 6 px tube
    (x/z 5..11; CBC's standard barrel is 12 px, CBC:MW's medium 8 px) shaded as CBC shades its barrels - lit
    centre band, dark flanks, 1 px outline, fixed speckle, a joint ring at each block end; the end faces a thin wall
    round the bore;
  - barrel sections (card 3.1 v2, PL-032 9.1 M256): sleeve = the tube in its thermal sleeve with two 8 px straps;
    evacuator = a 10 px fume evacuator drum with 8 px tapers; muzzle = the tube with the 8 px reference-sensor collar;
  - tank_gun_breech (+ _rotated, + the wedge partial tank_gun_breechblock), v3 (user 11-24 "你没发觉炮栓太大了吗"): no
    longer CBC's 16 px sliding-breech body - a 10 px breech ring (x 3..13) 12 px across the slide (z 2..14), the
    vertical sliding wedge 6 px (x 5..11) running through it and 2 px proud on both sides; CBC's quick-firing renderer
    slides the wedge 13 px along the same axis it slides its own (model z); every face its own outlined texture;
  - tank_apfsds_round: brass case (lower half, rim and primer at the base), dark green sabot petals with a yellow AP
    band, the black dart and its tip (upper half). 8 x 8 px across, drawn along +y (block FACING turns it).
Run: python3 tools/ai/gen_tank_gun_art.py
"""
from pathlib import Path
import json

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
TEX = "radaraddon:block/tank_gun/"


def hx(s):
    s = s.lstrip("#")
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


# gun steel: CBC's own idiom - every part shaded as a lit cylinder (bright centre band, darker flanks), a 1 px dark
# outline on its edges, a fixed speckle a tone up / down; joint rings at block ends; bores a thin wall round a big hole
OUT = hx("#1b1d20")
ST = [hx(c) for c in ("#2c2f33", "#3b3f44", "#4c5157", "#5e646a", "#71777d", "#868c92")]
BR = [hx(c) for c in ("#5a3c12", "#7c5620", "#a2742f", "#c69444", "#dfb25e", "#f0cd82")]
GR = [hx(c) for c in ("#1b2418", "#263321", "#33442d", "#41563a", "#506a48", "#5f7b55")]
BK = [hx(c) for c in ("#0e0f11", "#16181b", "#1f2226", "#2a2e33", "#363b41", "#444a51")]
BORE = hx("#0b0c0e")
BAND = hx("#d8c23a")
CLEAR = (0, 0, 0, 0)

# cylinder profile across a face of width w: index into a 6-tone ramp, 0 = outline
def profile(i, w):
    if i == 0 or i == w - 1:
        return -1
    x = (i + 0.5) / w                      # 0..1 across
    lit = 1.0 - abs(x - 0.38) * 2.2         # highlight a little off centre, as CBC's barrels
    return max(0, min(5, int(round(1 + lit * 4.4))))


def speck(u, v, salt=0):
    """Fixed speckle (not noise): -1 / 0 / +1 tone."""
    h = (u * 73 + v * 151 + salt * 37 + u * v * 7) % 23
    return -1 if h == 0 or h == 11 else 1 if h == 5 else 0


def tone(ramp, k, u, v, salt=0):
    return ramp[max(0, min(len(ramp) - 1, k + speck(u, v, salt)))]


def paint(fn):
    im = Image.new("RGBA", (16, 16), CLEAR)
    for v in range(16):
        for u in range(16):
            im.putpixel((u, v), fn(u, v))
    return im


TUBE0, TUBE1 = 5, 11   # the tank tube: 6 px (CBC's standard barrel is 12 px for 203 mm; 120-125 mm -> ~7 px)


# ---- round: one side sheet, v 0 = tip (y 16) .. 15 = base (y 0), columns 4..11 = the 8 px body ------------------------
def round_side(u, v):
    if not 4 <= u < 12:
        return CLEAR
    i = u - 4
    k = profile(i, 8)
    if v >= 8:   # brass case y 0..8, rim at the base
        if k < 0 or v == 15:
            return BR[0]
        if v == 14:
            return BR[min(5, k + 1)]
        return tone(BR, k, u, v, 9)
    if v >= 3:   # sabot petals y 8..13, the AP band, the petal seams
        if k < 0:
            return GR[0]
        if v == 4:
            return BAND
        if i == 4:
            return GR[0]
        return tone(GR, k, u, v, 10)
    # the dart: drawn on columns 7..8 only (the model maps those)
    return BK[4] if u == 7 else BK[2]


def round_base(u, v):
    if not (4 <= u < 12 and 4 <= v < 12):
        return CLEAR
    if u in (4, 11) or v in (4, 11):
        return BR[0]
    if 7 <= u <= 8 and 7 <= v <= 8:
        return BR[5]          # primer
    return tone(BR, 3 if v < 8 else 2, u, v, 11)


def round_shoulder(u, v):
    if u in (4, 11) or v in (4, 11):
        return GR[0]
    return tone(GR, 3, u, v, 12)


def round_tip(u, v):
    return BK[4]




def cyl(w, ramp=None, salt=0):
    """Side sheet of a w px cylinder: columns 8-w/2 .. 8+w/2 hold the lit profile, every row the same (+ speckle)."""
    ramp = ramp or ST
    c0 = 8 - w // 2

    def fn(u, v):
        if not c0 <= u < c0 + w:
            return CLEAR
        k = profile(u - c0, w)
        return OUT if k < 0 else tone(ramp, k, u, v, salt)
    return fn


def ring_end(w, bore=0):
    """End face of a w px part: outline, steel lit on top, a dark bore of `bore` px in the middle."""
    c0 = 8 - w // 2

    def fn(u, v):
        if not (c0 <= u < c0 + w and c0 <= v < c0 + w):
            return CLEAR
        i, j = u - c0, v - c0
        if i in (0, w - 1) or j in (0, w - 1):
            return OUT
        if bore and abs(u - 7.5) < bore / 2 and abs(v - 7.5) < bore / 2:
            return BORE
        return ST[4] if j == 1 else ST[2] if j == w - 2 else ST[3]
    return fn


def rect_plate(r, salt=0, slot=False):
    """A plate face painted only inside uv rect r = (u0, v0, u1, v1): outline on the rect's edge, lit bevel top/left,
    dark bottom/right, speckled body; slot: a dark horizontal slot across the middle (where the wedge passes)."""
    u0, v0, u1, v1 = r

    def fn(u, v):
        if not (u0 <= u < u1 and v0 <= v < v1):
            return CLEAR
        if u in (u0, u1 - 1) or v in (v0, v1 - 1):
            return OUT
        if v == v0 + 1:
            return ST[5]
        if u == u0 + 1:
            return ST[4]
        if v == v1 - 2 or u == u1 - 2:
            return ST[1]
        return tone(ST, 4 if v < v0 + (v1 - v0) // 3 else 3, u, v, salt)
    return fn


TEXTURES = {
    "cyl6": cyl(6), "cyl8": cyl(8, salt=1), "cyl10": cyl(10, salt=2),
    "strap8": cyl(8, ramp=[ST[0], ST[0], ST[1], ST[2], ST[3], ST[3]], salt=3),
    "end6": ring_end(6, bore=2), "end8": ring_end(8), "end10": ring_end(10),
    "round_side": round_side, "round_base": round_base, "round_shoulder": round_shoulder, "round_tip": round_tip,
}

DIRS = ("north", "south", "east", "west", "up", "down")


def face(tex, uv):
    return {"texture": tex, "uv": uv}


def auto_uv(d, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {"up": [x0, z0, x1, z1], "down": [x0, 16 - z1, x1, 16 - z0],
            "north": [16 - x1, 16 - y1, 16 - x0, 16 - y0], "south": [x0, 16 - y1, x1, 16 - y0],
            "west": [z0, 16 - y1, z1, 16 - y0], "east": [16 - z1, 16 - y1, 16 - z0, 16 - y0]}[d]


def cyl_part(name, w, y0, y1, side, end, ends=("up", "down")):
    """A w px square-section part along y (centred), sides on the cylinder sheet, ends on an end sheet."""
    c0, c1 = 8 - w / 2, 8 + w / 2
    f = {d: face(side, [c0, 16 - y1, c1, 16 - y0]) for d in ("north", "south", "east", "west")}
    for d in ends:
        f[d] = face(end, [c0, c0, c1, c1])
    return {"name": name, "from": [c0, y0, c0], "to": [c1, y1, c1], "faces": f}


PLATE_TEX = {}


def plate_box(name, a, b, salt, slot_faces=()):
    """A breech element: each face gets its own texture outlined on exactly that face's uv rect."""
    f = {}
    for d in DIRS:
        uv = auto_uv(d, a, b)
        r = (int(min(uv[0], uv[2])), int(min(uv[1], uv[3])), int(max(uv[0], uv[2])), int(max(uv[1], uv[3])))
        if r[2] - r[0] < 1 or r[3] - r[1] < 1:
            continue
        key = "brp_%d_%d_%d_%d_%d" % (salt, *r)
        PLATE_TEX[key] = rect_plate(r, salt)
        f[d] = face(TEX + key, uv)
    return {"name": name, "from": list(a), "to": list(b), "faces": f}


def swap_xz(el):
    """The rotated breech: the same elements turned 90 degrees about the barrel (x <-> z)."""
    a, b = el["from"], el["to"]
    out = {"name": el["name"], "from": [a[2], a[1], a[0]], "to": [b[2], b[1], b[0]], "faces": {}}
    m = {"north": "west", "south": "east", "west": "north", "east": "south", "up": "up", "down": "down"}
    for d, fc in el["faces"].items():
        out["faces"][m[d]] = dict(fc)
    return out          # each face keeps its uv: the texture is painted on exactly that rect (same size after the swap)


def breech_body():
    return [
        plate_box("ring_left", (3, 1, 2), (5, 16, 14), 1),
        plate_box("ring_right", (11, 1, 2), (13, 16, 14), 2),
        plate_box("ring_rear", (5, 1, 2), (11, 4, 14), 3),
        plate_box("ring_front", (5, 13, 2), (11, 16, 14), 4),
    ]


def wedge():
    return [plate_box("wedge", (5.0, 4, 0), (11.0, 13, 16), 5)]


def model(textures, elements):
    """Faces may name a texture path directly while building; Minecraft only takes '#keys' on faces, so every direct
    path goes into the texture map under its own name (the first version showed purple-black breech faces)."""
    t = {"particle": textures.get("particle", TEX + "cyl6")}
    t.update(textures)
    for el in elements:
        for fc in el["faces"].values():
            if not fc["texture"].startswith("#"):
                key = fc["texture"].rsplit("/", 1)[-1]
                t[key] = fc["texture"]
                fc["texture"] = "#" + key
    return {"parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": t, "elements": elements}


def models():
    out = {}
    tx = {k: TEX + k for k in ("cyl6", "cyl8", "cyl10", "strap8", "end6", "end8", "end10")}
    tube = lambda y0=0, y1=16: cyl_part("tube", 6, y0, y1, "#cyl6", "#end6")
    out["block/tank_gun_barrel_sleeve"] = model(tx, [
        tube(), cyl_part("strap", 8, 3, 4, "#strap8", "#end8"), cyl_part("strap", 8, 11, 12, "#strap8", "#end8")])
    out["block/tank_gun_barrel_evacuator"] = model(tx, [
        tube(), cyl_part("taper", 8, 1, 3, "#cyl8", "#end8"), cyl_part("drum", 10, 3, 13, "#cyl10", "#end10"),
        cyl_part("taper", 8, 13, 15, "#cyl8", "#end8")])
    out["block/tank_gun_barrel_muzzle"] = model(tx, [
        tube(), cyl_part("collar", 8, 12, 15, "#cyl8", "#end8")])
    body = breech_body()
    out["block/tank_gun_breech"] = model({}, body)
    out["block/tank_gun_breech_rotated"] = model({}, [swap_xz(e) for e in breech_body()])
    out["block/tank_gun_breechblock"] = model({}, wedge())
    out["item/tank_gun_breech"] = model({}, breech_body() + [plate_box("wedge", (5.0, 4, 2), (11.0, 13, 14), 5)])
    for m in ("block/tank_gun_breech", "block/tank_gun_breech_rotated", "block/tank_gun_breechblock", "item/tank_gun_breech"):
        out[m]["textures"]["particle"] = TEX + "cyl10"
    out["item/tank_gun_barrel"] = {"parent": "radaraddon:block/tank_gun_barrel_evacuator"}
    # round along +y: case y0..8, sabot y8..13, dart y13..16 (side sheet v = 16 - y)
    rt = {"particle": "#side", "side": TEX + "round_side", "base": TEX + "round_base",
          "shoulder": TEX + "round_shoulder", "tip": TEX + "round_tip"}
    side4 = lambda v0, v1: {d: face("#side", [4, v0, 12, v1]) for d in ("north", "south", "east", "west")}
    case = {"name": "case", "from": [4, 0, 4], "to": [12, 8, 12], "faces": dict(side4(8, 16), down=face("#base", [4, 4, 12, 12]),
            up=face("#shoulder", [4, 4, 12, 12]))}
    sabot = {"name": "sabot", "from": [4.5, 8, 4.5], "to": [11.5, 13, 11.5], "faces": dict(side4(3, 8), up=face("#shoulder", [4, 4, 12, 12]))}
    dart = {"name": "dart", "from": [7, 13, 7], "to": [9, 16, 9],
            "faces": dict({d: face("#side", [7, 0, 9, 3]) for d in ("north", "south", "east", "west")}, up=face("#tip", [7, 7, 9, 9]))}
    out["block/tank_apfsds_round"] = {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
                                      "textures": rt, "elements": [case, sabot, dart]}
    out["item/tank_apfsds_round"] = {"parent": "radaraddon:block/tank_apfsds_round"}
    return out


ROT = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
       "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}


def barrel_states():
    v = {}
    for sec in ("evacuator", "muzzle", "sleeve"):
        for f, r in ROT.items():
            v["facing=%s,section=%s" % (f, sec)] = dict({"model": "radaraddon:block/tank_gun_barrel_" + sec}, **r)
    return {"variants": v}


def facing_states(m):
    return {"variants": {"facing=" + f: dict({"model": m}, **r) for f, r in ROT.items()}}


def breech_states():
    # same table as CBC's quick-firing breeches (axis_along_first picks the plain or the rotated slot)
    plain, turned = "radaraddon:block/tank_gun_breech", "radaraddon:block/tank_gun_breech_rotated"
    v = {}
    for along in ("false", "true"):
        for f, r in ROT.items():
            use_plain = (along == "false") == (f in ("east", "west"))
            v["axis_along_first=%s,facing=%s" % (along, f)] = dict({"model": plain if use_plain else turned}, **r)
    return {"variants": v}


def main():
    ms = models()
    tdir = RES / "textures/block/tank_gun"
    tdir.mkdir(parents=True, exist_ok=True)
    for old in tdir.glob("*.png"):
        old.unlink()
    for name, fn in list(TEXTURES.items()) + list(PLATE_TEX.items()):
        paint(fn).save(tdir / (name + ".png"))
    for old in ("block/tank_gun_barrel",):
        f = RES / "models" / (old + ".json")
        if f.exists():
            f.unlink()
    for path, m in ms.items():
        p = RES / "models" / (path + ".json")
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    states = {"tank_gun_barrel": barrel_states(), "tank_apfsds_round": facing_states("radaraddon:block/tank_apfsds_round"),
              "tank_gun_breech": breech_states()}
    for name, st in states.items():
        (RES / "blockstates" / (name + ".json")).write_text(json.dumps(st, indent=2) + "\n", encoding="utf-8")
    print("textures", len(TEXTURES) + len(PLATE_TEX), "models", len(ms), "blockstates", len(states))


if __name__ == "__main__":
    main()
