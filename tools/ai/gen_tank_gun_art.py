"""TKG-1 tank gun art, first version (card docs/ai/tasks/2026-11-24-tkg1-tank-gun-first-round.md 3.4, PL-032 section 6
art rules): 16 px a block, cool gun-steel ramp of 5 tones, flat fills with a dark outline, so it sits beside CBC's steel
parts. Everything painted here; no CBC or Modern Warfare texture copied.
  - tank_gun_barrel (v2, user 11-24 "没有cbc的美术风格 ... 比cbcms的标准炮还要小（标准炮是203 细炮是152）"): a 6 px tube
    (x/z 5..11; CBC's standard barrel is 12 px, CBC:MW's medium 8 px) shaded as CBC shades its barrels - lit
    centre band, dark flanks, 1 px outline, fixed speckle, a joint ring at each block end; the end faces a thin wall
    round the bore;
  - tank_gun_breech (+ _rotated, + the wedge partial tank_gun_breechblock): CBC's sliding-breech geometry
    (createbigcannons:block/sliding_breech*, item/sliding_breechblock) as parent, so CBC's quick-firing renderer slides
    our wedge exactly through our slot; our own textures (a boxy breech ring with bolt heads, a hatched wedge);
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


# ---- barrel ----------------------------------------------------------------------------------------------------------
def barrel_side(u, v):
    """Columns 5..10 carry the tube profile (faces map uv x 5..11); v along the tube. The bottom row is the joint ring
    (a lit lip and a dark seam), so a run of barrels reads as joined sections, as CBC's do."""
    if not TUBE0 <= u < TUBE1:
        return CLEAR
    k = profile(u - TUBE0, TUBE1 - TUBE0)
    if k < 0:
        return OUT
    if v == 15:
        return OUT
    if v == 14:
        return ST[min(5, k + 1)]
    if v == 0:
        return ST[max(0, k - 1)]
    return tone(ST, k, u, v)


def barrel_end(u, v):
    """End face 5..11: outline, a one-pixel wall lit on top, a 2 px dark bore."""
    if not (TUBE0 <= u < TUBE1 and TUBE0 <= v < TUBE1):
        return CLEAR
    i, j = u - TUBE0, v - TUBE0
    if i in (0, 5) or j in (0, 5):
        return OUT
    if 2 <= i <= 3 and 2 <= j <= 3:
        return BORE
    return ST[4] if j == 1 else ST[2] if j == 4 else ST[3]


# ---- breech (textures on CBC's sliding breech geometry) --------------------------------------------------------------
def plate(u, v, salt=0):
    """A CBC steel plate face: outline, a lit bevel on top / left, a dark one bottom / right, a soft vertical shade."""
    if u in (0, 15) or v in (0, 15):
        return OUT
    if v == 1 or u == 1:
        return ST[5] if v == 1 else ST[4]
    if v == 14 or u == 14:
        return ST[1]
    k = 4 if v < 5 else 3 if v < 11 else 2
    return tone(ST, k, u, v, salt)


def breech_side(u, v):
    if (u, v) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        return ST[5]
    if (u, v) in ((4, 4), (13, 4), (4, 13), (13, 13)):
        return OUT
    return plate(u, v, 1)


def breech_side_hole(u, v):
    # the face the wedge slides through: a dark slot with a lit frame
    if 5 <= v <= 10 and 2 <= u <= 13:
        return BORE if 6 <= v <= 9 else ST[0]
    if v == 4 and 2 <= u <= 13:
        return ST[5]
    if v == 11 and 2 <= u <= 13:
        return ST[1]
    return plate(u, v, 2)


def breech_hole(u, v):
    # bore faces: a ring sized to the tank tube round a dark bore
    if 6 <= u <= 9 and 6 <= v <= 9:
        return BORE
    if 5 <= u <= 10 and 5 <= v <= 10:
        return ST[1] if v >= 9 or u >= 9 else ST[4]
    if 4 <= u <= 11 and 4 <= v <= 11:
        return OUT
    return plate(u, v, 3)


def breech_inside(u, v):
    return tone(ST, 1 if v % 4 else 0, u, v, 4)


def wedge_side(u, v):
    if v in (0, 15) or u in (0, 15):
        return OUT
    if v in (1,):
        return ST[5]
    if v == 14:
        return ST[1]
    return tone(ST, 4 if v < 6 else 3, u, v, 5) if v % 5 else ST[2]


def wedge_end(u, v):
    if u in (0, 15) or v in (0, 15):
        return OUT
    if (u, v) in ((7, 7), (8, 7), (7, 8), (8, 8)):
        return ST[1]          # the firing-pin boss
    return tone(ST, 5 if v < 4 else 4 if v < 10 else 3, u, v, 6)


def wedge_top(u, v):
    return OUT if u in (0, 15) else tone(ST, 4 if u % 5 else 2, u, v, 7)


def wedge_bottom(u, v):
    return OUT if u in (0, 15) else tone(ST, 2 if u % 5 else 1, u, v, 8)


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


TEXTURES = {
    "barrel_side": barrel_side, "barrel_end": barrel_end,
    "breech_side": breech_side, "breech_side_hole": breech_side_hole, "breech_hole": breech_hole,
    "breech_inside": breech_inside,
    "wedge_side": wedge_side, "wedge_end": wedge_end, "wedge_top": wedge_top, "wedge_bottom": wedge_bottom,
    "round_side": round_side, "round_base": round_base, "round_shoulder": round_shoulder, "round_tip": round_tip,
}

DIRS = ("north", "south", "east", "west", "up", "down")


def face(tex, uv):
    return {"texture": tex, "uv": uv}


def tube(name, a, b, side_uv_v, tex_side, tex_end=None, end_uv=None):
    """Box along y; side faces use u 0..16 across, v range side_uv_v."""
    v0, v1 = side_uv_v
    f = {d: face(tex_side, [0, v0, 16, v1]) for d in ("north", "south", "east", "west")}
    if tex_end:
        f["up"] = face(tex_end, end_uv or [0, 0, 16, 16])
        f["down"] = face(tex_end, end_uv or [0, 0, 16, 16])
    return {"name": name, "from": list(a), "to": list(b), "faces": f}


def models():
    out = {}
    # barrel: the 6 px tube; uv picks columns 5..11 of its sheets (pixel-true)
    out["block/tank_gun_barrel"] = {
        "parent": "minecraft:block/block", "render_type": "minecraft:cutout",
        "textures": {"particle": "#side", "side": TEX + "barrel_side", "end": TEX + "barrel_end"},
        "elements": [tube("tube", (TUBE0, 0, TUBE0), (TUBE1, 16, TUBE1), (0, 16), "#side", "#end", [TUBE0, TUBE0, TUBE1, TUBE1])],
    }
    for f in ("north", "south", "east", "west"):
        out["block/tank_gun_barrel"]["elements"][0]["faces"][f]["uv"] = [TUBE0, 0, TUBE1, 16]
    breech_tex = {"particle": TEX + "breech_side", "hole": TEX + "breech_hole", "inside": TEX + "breech_inside",
                  "side": TEX + "breech_side", "side_hole": TEX + "breech_side_hole"}
    out["block/tank_gun_breech"] = {"parent": "createbigcannons:block/sliding_breech", "textures": dict(breech_tex)}
    out["block/tank_gun_breech_rotated"] = {"parent": "createbigcannons:block/sliding_breech_rotated",
                                            "textures": dict(breech_tex)}
    wedge = {"bottom": TEX + "wedge_bottom", "end": TEX + "wedge_end", "side": TEX + "wedge_side",
             "top": TEX + "wedge_top", "particle": TEX + "wedge_side"}
    out["block/tank_gun_breechblock"] = {"parent": "createbigcannons:item/sliding_breechblock", "textures": wedge}
    item_tex = dict(breech_tex)
    item_tex.update({"breechblock_" + k: v for k, v in wedge.items() if k != "particle"})
    out["item/tank_gun_breech"] = {"parent": "createbigcannons:block/sliding_breech_item", "textures": item_tex}
    out["item/tank_gun_barrel"] = {"parent": "radaraddon:block/tank_gun_barrel"}
    # round along +y: case y0..8, sabot y8..13, dart y13..16 (side sheet v = 16 - y)
    rt = {"particle": "#side", "side": TEX + "round_side", "base": TEX + "round_base",
          "shoulder": TEX + "round_shoulder", "tip": TEX + "round_tip"}
    case = tube("case", (4, 0, 4), (12, 8, 12), (8, 16), "#side")
    for f in ("north", "south", "east", "west"):
        case["faces"][f]["uv"] = [4, 8, 12, 16]
    case["faces"]["down"] = face("#base", [4, 4, 12, 12])
    case["faces"]["up"] = face("#shoulder", [4, 4, 12, 12])
    sabot = tube("sabot", (4.5, 8, 4.5), (11.5, 13, 11.5), (3, 8), "#side")
    for f in ("north", "south", "east", "west"):
        sabot["faces"][f]["uv"] = [4, 3, 12, 8]
    sabot["faces"]["up"] = face("#shoulder", [4, 4, 12, 12])
    dart = tube("dart", (7, 13, 7), (9, 16, 9), (0, 3), "#side")
    for d in ("north", "south", "east", "west"):
        dart["faces"][d]["uv"] = [7, 0, 9, 3]
    dart["faces"]["up"] = face("#tip", [7, 7, 9, 9])
    out["block/tank_apfsds_round"] = {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
                                      "textures": rt, "elements": [case, sabot, dart]}
    out["item/tank_apfsds_round"] = {"parent": "radaraddon:block/tank_apfsds_round"}
    return out


def facing_states(model):
    rot = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
           "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}
    return {"variants": {"facing=" + f: dict({"model": model}, **r) for f, r in rot.items()}}


def breech_states():
    # same table as CBC's quick-firing breeches (axis_along_first picks the plain or the rotated slot)
    rot = {"down": {"x": 180}, "east": {"x": 90, "y": 90}, "north": {"x": 90}, "south": {"x": 90, "y": 180},
           "up": {}, "west": {"x": 90, "y": 270}}
    plain, turned = "radaraddon:block/tank_gun_breech", "radaraddon:block/tank_gun_breech_rotated"
    v = {}
    for along in ("false", "true"):
        for f, r in rot.items():
            horizontal_x = f in ("east", "west")
            use_plain = (along == "false") == horizontal_x
            v["axis_along_first=%s,facing=%s" % (along, f)] = dict({"model": plain if use_plain else turned}, **r)
    return {"variants": v}


def main():
    tdir = RES / "textures/block/tank_gun"
    tdir.mkdir(parents=True, exist_ok=True)
    for name, fn in TEXTURES.items():
        paint(fn).save(tdir / (name + ".png"))
    for path, m in models().items():
        p = RES / "models" / (path + ".json")
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    states = {"tank_gun_barrel": facing_states("radaraddon:block/tank_gun_barrel"),
              "tank_apfsds_round": facing_states("radaraddon:block/tank_apfsds_round"),
              "tank_gun_breech": breech_states()}
    for name, s in states.items():
        (RES / "blockstates" / (name + ".json")).write_text(json.dumps(s, indent=2) + "\n", encoding="utf-8")
    print("textures", len(TEXTURES), "models", len(models()), "blockstates", len(states))


if __name__ == "__main__":
    main()
