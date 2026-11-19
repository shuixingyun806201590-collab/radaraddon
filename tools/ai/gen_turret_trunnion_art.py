"""PL-023 turret trunnion (耳轴) art, v3: a tank's own gun mount, not a field-gun carriage (user 11-18 on v2: "不是 要超脱于
cbc火炮底座的样式 你看我给你说的那俩的内构张什么样子" - the Abrams and the T-90M).
v1 (cast-iron carriage) is in git at c1c4086d, v2 (armoured cheeks on CBC's layout) at 24f37352.

What a modern tank's gun mount is (M1 Abrams / M256: a cylindrical cradle with a concentric recoil system, the mount
reaching below the turret ring with the hydraulics under it; T-90M / 2A46M-5: a cradle with a lengthened neck, roller
trunnion bearings held in the turret, recoil brakes and recuperator on the cradle): the CRADLE carries the gun and pitches
with it - it holds the trunnions, the recoil cylinders, the neck round the barrel and the breech guard - while the turret
holds only the trunnion BEARINGS and the elevation drive. v3 is therefore two models:
  - turret_trunnion (the block, fixed): a floor plate, two pillow-block bearing pedestals outside the gun's width
    (x -3..-1 / 17..19) with the bearings on the gun's axis (y 24, z 8), the elevation gearbox with its handwheel and
    pinion on the gunner's (left) side, the stabiliser's hydraulic power unit with its accumulator on the right;
  - turret_trunnion_cradle (moves with the gun; to be drawn by a block entity renderer turned about the gun's axis by the
    trunnion's elevation, as CBC's cannon mount draws its rotating part): two cradle side plates hugging the cannon block
    (x -1..0 / 16..17), the left one ending below in the elevating gear sector that always meets the pinion (it is an arc
    about the axis), the cradle trough under the cannon block with the two recoil cylinders, the neck framing the barrel
    in front, the perforated breech guard behind on the loader's (right) side.
Build unchanged: the CBC gun lies on the trunnion, the cannon block right above it is the pivot. Every fixed part inside
the block is at or below y 8; every cradle part is within 16 px of the axis (in the z-y plane), so no elevation brings it
below y 8 (24 - 16) - the cradle never cuts the fixed parts.
Made to docs/ai/reference/munition-modeling.md: every part for a reason, 16 px a block, details painted (seams, bolts,
bearing races, handwheel, teeth, hydraulic line); fixed parts in the vehicle's paint ("tan" as an Abrams, "green" as a
T-90M), the cradle in gun-metal greys so it reads as part of the gun; shapes the cuboids cannot give (the gear sector, the
guard's lightening holes) cut by transparent pixels (render type cutout).
Both paints are kept (user 11-18: "可能两个颜色都保留"): one block with a paint state, tan its default; the cradle is
the same for both.
Run: python tools/ai/gen_turret_trunnion_art.py --paint tan|green --out DIR   (preview: DIR/radaraddon/{models,textures},
         the fixed model under the block's own name, and the cradle)
     python tools/ai/gen_turret_trunnion_art.py --mod                         (into src/main/resources: turret_trunnion
         (tan), turret_trunnion_green, turret_trunnion_cradle and their sheets; the block state (facing x carried x
         paint), the item model and the renderer belong to turret/TurretTrunnionBlock's owner)
"""
from pathlib import Path
import hashlib
import json
import math
import sys

from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
import zfight_lib as Z  # noqa: E402
from gen_gantry_art import auto_uv, hx  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"
NAME, CRADLE = "turret_trunnion", "turret_trunnion_cradle"

# P0 gaps, P1 contact dark / down, P2 shadow side, P3 side, P4 lit side, P5 top, P6 top edge / bolt heads
PAINTS = {
    "tan": [hx(c) for c in ("#2f281c", "#4f4430", "#6d5e43", "#8c7a58", "#a8946b", "#c0ab80", "#d6c49a")],
    "green": [hx(c) for c in ("#171b12", "#262d1d", "#36402a", "#475536", "#596a43", "#6d8053", "#869a69")],
}
GUNMETAL = [hx(c) for c in ("#16191d", "#22272d", "#323840", "#434a53", "#565e68", "#6c7580", "#88929c")]
CHROME = [hx(c) for c in ("#3a4148", "#69737d", "#a3adb7", "#d5dde4", "#f2f5f8")]
CLEAR = (0, 0, 0, 0)
ALL = ("north", "south", "east", "west", "up", "down")
NORMAL = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
GUN_Y, GUN_Z = 24.0, 8.0          # the gun's axis (centre of the cannon block above), along x
R2 = math.sqrt(2.0)


def el(name, a, b, faces=ALL, cull=(), rot=None, **extra):
    e = {"name": name, "from": list(a), "to": list(b), "faces": {}}
    if rot:
        e["rotation"] = rot
    for d in faces:
        f = {"uv": auto_uv(d, a, b)}
        if d in cull:
            f["cullface"] = d
        e["faces"][d] = f
    e.update(extra)
    return e


def bevel(name, x0, x1, cz, cy, h, chamfer):
    """A 45 degree slope across x0..x1: the square of half-diagonal h about (cz, cy) in the z-y profile turned 45 degrees
    about x; its 'north' face is the slope from (cz - h, cy) to (cz, cy + h), its 'up' face the one from (cz, cy + h)
    to (cz + h, cy); the rest sinks into the flat boxes around it, 0.05 px in at both x faces so they never fight."""
    s = h / R2
    return el(name, (x0 + 0.05, cy - s, cz - s), (x1 - 0.05, cy + s, cz + s),
              rot={"origin": [(x0 + x1) / 2, cy, cz], "axis": "x", "angle": 45}, _chamfer=chamfer)


def fixed_elements():
    side = ("north", "south", "east", "west")
    e = [el("plate", (0, 0, 0), (16, 2, 16), cull=side + ("down",))]
    for s, x0, x1, fx0, fx1 in (("w", -3, -1, -3, 0), ("e", 17, 19, 16, 19)):
        outer, inner = ("west", "east") if s == "w" else ("east", "west")
        e += [
            # pillow-block pedestal outside the gun's width: foot on the floor, cast base, column, bearing housing on the axis
            el(f"foot_{s}", (fx0, 0, 2), (fx1, 2, 14), faces=("north", "south", "up", outer), cull=("down",)),
            el(f"base_{s}", (x0, 2, 3), (x1, 6, 13), faces=("north", "south", "up", outer, inner)),
            el(f"column_{s}", (x0, 6, 5), (x1, 19, 11), faces=("north", "south", outer, inner)),
            el(f"housing_{s}", (x0, 19, 4), (x1, 27, 12), faces=("north", "south", "down", outer, inner)),
            el(f"housing_{s}_top", (x0, 27, 6), (x1, 29, 10), faces=("up", outer, inner)),
            bevel(f"housing_{s}_fb", x0, x1, 6, 27, 2, "north"),
            bevel(f"housing_{s}_bb", x0, x1, 10, 27, 2, "up"),
        ]
    e += [
        # elevation gearbox on the gunner's side, handwheel on its front, its pinion meeting the cradle's gear sector
        el("gearbox", (0, 2, 4), (4, 8, 12), faces=("north", "south", "east", "west", "up")),
        el("pinion", (-1, 5, 7), (0, 8, 9), faces=("north", "south", "west", "up")),
        # the stabiliser's hydraulic power unit and its accumulator (top at 8: under every cradle part)
        el("hpu", (10, 2, 3), (15, 6, 13), faces=("north", "south", "east", "west", "up")),
        el("accumulator", (11, 6, 4.5), (14, 8, 11.5), faces=("north", "south", "east", "west", "up")),
    ]
    return e


def cradle_elements():
    return [
        # side plates hugging the cannon block; the left one carries the elevating gear sector below (cut by alpha)
        el("cheek_w", (-1, 16, -1), (0, 32, 17), faces=("north", "south", "up", "west", "east")),
        el("sector", (-1, 8, 0), (0, 16, 16), faces=("west", "east")),
        el("cheek_e", (16, 16, -1), (17, 32, 17), faces=("north", "south", "up", "down", "west", "east")),
        # trough under the cannon block and the two recoil cylinders under it, rods out at the back
        el("trough", (0, 13, -1), (16, 16, 17), faces=("north", "south", "down", "east", "west")),
        el("recoil_l", (1, 10.5, 0), (4.5, 13, 16), faces=("north", "south", "down", "east", "west")),
        el("recoil_r", (11.5, 10.5, 0), (15, 13, 16), faces=("north", "south", "down", "east", "west")),
        el("rod_l", (2.25, 11.25, 16), (3.25, 12.25, 17.5), faces=("south", "down", "east", "west", "up")),
        el("rod_r", (12.75, 11.25, 16), (13.75, 12.25, 17.5), faces=("south", "down", "east", "west", "up")),
        # the neck: a frame round the barrel (CBC barrel x 2..14, y 18..30) in front of the cannon block
        el("neck_top", (0, 30, -6), (16, 32, -1), faces=("north", "south", "up", "down", "east", "west")),
        el("neck_bot", (0, 16, -6), (16, 18, -1), faces=("north", "south", "up", "down", "east", "west")),
        el("neck_l", (0, 18, -6), (2, 30, -1), faces=("north", "south", "east", "west")),
        el("neck_r", (14, 18, -6), (16, 30, -1), faces=("north", "south", "east", "west")),
        # breech guard: perforated plate on the loader's (right) side behind the cannon block, a short rail on the left
        el("guard_r", (16, 18, 17), (17, 30, 22), faces=("north", "south", "up", "down", "east", "west")),
        el("guard_l", (-1, 18, 17), (0, 22, 22), faces=("south", "up", "down", "east", "west")),
    ]


def face_frame(d, a, b):
    """Width, height (model units) of face d of the box a..b, and the model point under pixel (col, row) of it, laid out
    as Minecraft's own UV lays the face (left to right, top to bottom): side faces give (horizontal, y), up / down (x, z)."""
    (x0, y0, z0), (x1, y1, z1) = a, b
    return {
        "north": (x1 - x0, y1 - y0, lambda c, r: (x1 - c, y1 - r)),
        "south": (x1 - x0, y1 - y0, lambda c, r: (x0 + c, y1 - r)),
        "east": (z1 - z0, y1 - y0, lambda c, r: (z1 - c, y1 - r)),
        "west": (z1 - z0, y1 - y0, lambda c, r: (z0 + c, y1 - r)),
        "up": (x1 - x0, z1 - z0, lambda c, r: (x0 + c, z0 + r)),
        "down": (x1 - x0, z1 - z0, lambda c, r: (x0 + c, z1 - r)),
    }[d]


def world_ny(e, d):
    n = NORMAL[d]
    r = e.get("rotation")
    if not r:
        return n[1]
    t = math.radians(r["angle"])
    return n[1] * math.cos(t) - n[2] * math.sin(t)


def base_tone(e, d, col, row, cols, rows):
    """Tone index by where the face looks and where the pixel sits: lit top edge, contact-dark bottom row."""
    ny = world_ny(e, d)
    if ny > 0.9:
        if row == 0 or col == 0:
            return 6
        if (row == rows - 1 or col == cols - 1) and min(rows, cols) >= 3:
            return 4
        return 5
    if ny > 0.3:
        return 5 if row == 0 else 4
    if ny < -0.3:
        return 1
    if row == 0:
        return 5
    if row == rows - 1 and rows >= 3:
        return 2
    return 3


def fixed_colour(e, d, col, row, cols, rows, a, b, P):
    name = e["name"]
    k = base_tone(e, d, col, row, cols, rows)
    ch = e.get("_chamfer")
    if ch and d in ("east", "west"):
        (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
        edge = a - z0 < 1.0 if ch == "north" else y1 - b < 1.0
        return P[5 if edge else 3]
    if name == "plate" and d == "up":
        if (int(a), int(b)) in ((1, 1), (14, 1), (1, 14), (14, 14)):
            return P[6]
        if 4 <= b < 12 and (0 <= a < 4 or 10 <= a < 15):
            return P[1]                                   # under the gearbox / the power unit (contact)
        if 4 <= a < 10 and 7 <= b < 8:
            return P[0]                                   # hydraulic line from the power unit to the gearbox
        if 4 <= a < 10 and 8 <= b < 9:
            return P[4]
    if name.startswith("foot") and d == "up" and int(b) in (3, 12) and int(math.floor(a)) in (-2, 17):
        return P[6]
    if name in ("housing_w", "housing_e") and d in ("east", "west"):
        outer = (d == "west") == name.endswith("_w")
        if outer:
            # the bearing seen end on: the trunnion's end in its roller race, then the cap's bolt ring
            dz, dy = a - GUN_Z, b - GUN_Y
            r = math.hypot(dz, dy)
            if r < 1.2:
                return GUNMETAL[5] if dz < 0 and dy > 0 else GUNMETAL[2]
            if r < 2.0:
                return GUNMETAL[1]
            if r < 2.7:
                return CHROME[2] if dy > 0 else CHROME[1]
            if abs(r - 3.35) < 0.5 and (abs(dz) < 0.6 or abs(dy) < 0.6):
                return P[6] if dy >= 0 else P[5]
    if name == "gearbox":
        if d == "north":
            # the manual elevation handwheel: rim, spokes, hub
            dx, dy = a - 2.0, b - 5.0
            r = math.hypot(dx, dy)
            if abs(r - 1.6) < 0.5:
                return CHROME[2] if dy > 0 else CHROME[1]
            if r < 0.6:
                return CHROME[3]
        if d == "up" and int(a) in (1, 2) and int(b) == 10:
            return P[6]
    if name == "pinion":
        if d == "west":
            return GUNMETAL[5] if int(b * 2) % 2 == 0 else GUNMETAL[2]
        return GUNMETAL[4 if d == "up" else 3]
    if name == "hpu":
        if d in ("east", "west", "north", "south") and 3 <= b < 5 and int(a) % 2 == 0:
            return P[1]                                   # cooling louvres
        if d == "up":
            return P[2]
    if name == "accumulator":
        if d in ("north", "south"):
            dx, dy = a - 12.5, b - 7.0
            return P[5] if dy > 0.3 else P[2] if abs(dx) > 1.0 else P[3]
        if d in ("east", "west"):
            return P[1] if row == rows - 1 else P[4] if row == 0 else P[3]
        if d == "up":
            return P[6] if col in (cols // 2, cols // 2 - 1) else P[5]
    return P[k]


def cradle_colour(e, d, col, row, cols, rows, a, b, P):
    G = GUNMETAL
    name = e["name"]
    k = base_tone(e, d, col, row, cols, rows)
    if name == "sector":
        # the elevating gear sector: an arc about the axis, 32 degrees each side of straight down, teeth on its rim
        dz, dy = a - GUN_Z, b - GUN_Y
        r = math.hypot(dz, dy)
        ang = math.degrees(math.atan2(dz, -dy))
        if r > 16.0 or abs(ang) > 32.0:
            return CLEAR
        if r > 14.8:
            return G[5] if int((ang + 40) // 4) % 2 == 0 else CLEAR
        if r > 14.0:
            return G[1]                                   # the teeth's root line
        if abs(ang) > 29.0:
            return G[2]
        return G[3] if r > 10.5 else G[2]
    if name.startswith("cheek") and d in ("east", "west"):
        outer = (d == "west") == name.endswith("_w")
        if not outer:
            return G[2]
        if 16 <= b < 17:
            return G[1]                                   # where the trough meets the plate
        if (int(math.floor(a)), int(b)) in ((0, 30), (15, 30), (0, 18), (15, 18), (4, 30), (11, 30)):
            return G[6]                                   # bolts along the edges
        if b >= 31:
            return G[5]
    if name.startswith("recoil"):
        if d in ("east", "west"):
            # a round cylinder read by its stripes; collars at both ends
            if a < 1.0 or a >= 15.0:
                return G[1]
            return G[5] if row == 0 else G[1] if row == rows - 1 else G[3]
        if d in ("north", "south"):
            return G[2] if col in (0, cols - 1) or row == rows - 1 else G[4]
        if d == "down":
            return G[1] if col in (0, cols - 1) else G[2]
    if name.startswith("rod"):
        return CHROME[3 if d == "up" else 2 if d in ("east", "west") and row == 0 else 1]
    if name == "trough" and d in ("east", "west", "north", "south"):
        return G[4] if row == 0 else G[1] if row == rows - 1 else G[3]
    if name.startswith("neck"):
        if d == "north":
            # the front face of the neck: lit outer rim, the barrel's opening dark round its edge
            if name == "neck_top" and row == 0 or name == "neck_l" and col == cols - 1 or name == "neck_r" and col == 0:
                return G[5]
            if name == "neck_bot" and row == 0 or name == "neck_top" and row == rows - 1 \
                    or name == "neck_l" and col == 0 or name == "neck_r" and col == cols - 1:
                return G[1]
            return G[4]
        if d == "down" and name == "neck_top" or d == "up" and name == "neck_bot" \
                or d == "east" and name == "neck_l" or d == "west" and name == "neck_r":
            return G[1]                                   # inside the opening
        if d in ("east", "west") and int(math.floor(a)) in (-5, -2) or d == "up" and int(math.floor(b)) in (-5, -2):
            return G[2]                                   # two clamp bands round the neck
    if name == "guard_r" and d in ("east", "west"):
        # lightening holes through the guard plate, each with a shadow under its top edge
        if 18.5 <= a < 20.5 and (20 <= b < 23 or 25 <= b < 28):
            return CLEAR
        if 18.5 <= a < 20.5 and (19 <= b < 20 or 24 <= b < 25):
            return G[2]
    return G[k]


def atlas(elems, colour, P):
    """Paint every face at 1 px a model unit (16 px a block), merge identical ones, pack them on one sheet with a 1 px
    extruded border (no bleeding at a distance), and point each face's UV at its patch (UV 16 = the whole sheet)."""
    patches, where = [], {}
    for e in elems:
        for d, f in e["faces"].items():
            w, h, at = face_frame(d, e["from"], e["to"])
            cols, rows = max(1, math.ceil(w - 1e-6)), max(1, math.ceil(h - 1e-6))
            im = Image.new("RGBA", (cols, rows))
            for r in range(rows):
                for c in range(cols):
                    a, b = at(c + 0.5, r + 0.5)
                    im.putpixel((c, r), colour(e, d, c, r, cols, rows, a, b, P))
            key = hashlib.sha1(im.tobytes() + bytes([cols, rows])).hexdigest()
            if key not in where:
                where[key] = None
                patches.append((key, im))
            f["_patch"], f["_size"] = key, (w, h)
    patches.sort(key=lambda p: (-p[1].height, -p[1].width))
    for size in (32, 64, 128, 256):
        x = y = shelf = 0
        spots, ok = {}, True
        for key, im in patches:
            pw, ph = im.width + 2, im.height + 2
            if x + pw > size:
                x, y, shelf = 0, y + shelf, 0
            if y + ph > size or pw > size:
                ok = False
                break
            spots[key] = (x + 1, y + 1)
            x, shelf = x + pw, max(shelf, ph)
        if ok:
            break
    sheet = Image.new("RGBA", (size, size), CLEAR)
    for key, im in patches:
        px, py = spots[key]
        sheet.paste(im, (px, py))
        for c in range(-1, im.width + 1):                 # extrude the border
            for r in range(-1, im.height + 1):
                if 0 <= c < im.width and 0 <= r < im.height:
                    continue
                sheet.putpixel((px + c, py + r), im.getpixel((min(max(c, 0), im.width - 1), min(max(r, 0), im.height - 1))))
    s = size / 16.0
    for e in elems:
        e.pop("_chamfer", None)
        for f in e["faces"].values():
            px, py = spots[f.pop("_patch")]
            w, h = f.pop("_size")
            f["uv"] = [round(px / s, 4), round(py / s, 4), round((px + w) / s, 4), round((py + h) / s, 4)]
            f["texture"] = "#tex"
    return sheet


def model(elems, sheet_name, credit, item_display):
    t = {"particle": f"radaraddon:block/{sheet_name}", "tex": f"radaraddon:block/{sheet_name}"}
    m = {"credit": credit, "parent": "minecraft:block/block", "render_type": "minecraft:cutout", "textures": t,
         "elements": elems}
    if item_display:
        # TURRET-L1: the fixed carriage is drawn without smooth lighting. Its posts reach 3 px into the cells beside it;
        # with smooth lighting their corners take the light inside an opaque neighbour (0) and the posts turn dark
        # beside armour - in a turret's turning part most of all. Flat lighting takes the block's own cell.
        m["ambientocclusion"] = False
        m["display"] = {"gui": {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.5, 0.5, 0.5]},
                        "fixed": {"scale": [0.4, 0.4, 0.4]}, "ground": {"translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]}}
    Z.fix_data(m)
    return m


def fixed_name(paint, ship):
    """The fixed model's (and its sheet's) name: shipped, tan keeps the block's own name and green is a variant beside it
    (user 11-18: "可能两个颜色都保留" - one block, a paint state); a preview always uses the block's own name."""
    return NAME if paint == "tan" or not ship else f"{NAME}_{paint}"


def build(paint, ship=False):
    P = PAINTS[paint]
    fe = fixed_elements()
    fs = atlas(fe, fixed_colour, P)
    credit = f"PL-023 turret trunnion v3, {paint} (tools/ai/gen_turret_trunnion_art.py)"
    name = fixed_name(paint, ship)
    return [(name, model(fe, name, credit, True), fs)]


SUPPORTS = {"right": (1, 0), "right_back": (1, -1), "right_front": (1, 1), "left": (-1, 0), "left_back": (-1, -1), "left_front": (-1, 1)}


def arm_elements(side, along):
    """The support arm for a sight block beside the gun (user 11-18: the modern sight must not hang in the air). Model
    frame: the trunnion faces north, so right is +x and "front" (toward the muzzle) is -z; the sight's cell is the one
    beside the gun's cell (x 16..32, y 16..32), level with the breech or one cell before / behind it. A tray lies in the
    3 px under the sight's body (its body starts 3 px above its cell's floor, on whichever wall it is turned to), on two
    cross beams from a collar round the bearing post; a strut under it. Fixed carriage part: it turns with the turret,
    not with the cradle. The left arm is the right one mirrored."""
    c0 = -16 * along                                    # the sight cell's z range is c0 .. c0 + 16
    e = [
        el("arm_tray", (18, 17.5, c0 + 1), (31, 19, c0 + 15)),
        el("arm_lip_out", (30, 19, c0 + 1), (31, 20, c0 + 15), faces=("north", "south", "east", "west", "up")),
        el("arm_beam_a", (19.1, 15.5, c0 + 3), (30, 17.5, c0 + 5), faces=("north", "south", "east", "down")),
        el("arm_beam_b", (19.1, 15.5, c0 + 11), (30, 17.5, c0 + 13), faces=("north", "south", "east", "down")),
        # collar round the post (0.1 px proud of it on every side: nothing coplanar with the post's faces)
        el("arm_collar", (16.9, 15.5, min(4.9, c0 + 3)), (19.1, 17.5, max(11.1, c0 + 13))),
    ]
    if along == 0:
        # strut from low on the post out under the cross beams
        e.append(el("arm_strut", (17.5, 11.2, 7.25), (28.5, 12.7, 8.75), rot={"origin": [23, 12, 8], "axis": "z", "angle": 45}))
    else:
        zc = 8 - 12 * along                             # between the post and the sight cell
        e.append(el("arm_strut", (17.25, 11.2, zc - 5.5), (18.75, 12.7, zc + 5.5),
                    rot={"origin": [18, 12, zc], "axis": "x", "angle": 45 if along > 0 else -45}))
    if side < 0:
        for q in e:
            (x0, y0, z0), (x1, y1, z1) = q["from"], q["to"]
            m = el(q["name"], (16 - x1, y0, z0), (16 - x0, y1, z1), faces=tuple({"east": "west", "west": "east"}.get(d, d) for d in q["faces"]))
            if "rotation" in q:
                r = dict(q["rotation"])
                r["origin"] = [16 - r["origin"][0], r["origin"][1], r["origin"][2]]
                if r["axis"] == "z":
                    r["angle"] = -r["angle"]
                m["rotation"] = r
            q.clear()
            q.update(m)
    return e


CREW_TOP = 26.4     # a seated crewman under the sight: the seat's cell and the sight's up to a seated player's shoulders are his


def grip_elements(side, along):
    """The arm for a sight with a seat under it (user 11-19: the tray "cut the gunner in two" - his body is in the seat's
    cell, his head in the lower half of the sight's). A clamp at the top of the sight's cell instead: a rail from
    the bearing housing it is bolted to as far as the front face of the sight's cell (the face toward the muzzle, where a
    gunner's sight stands with its eyepiece toward the seat), and one jaw across that face with a hook at its end.
    Nothing beside or behind the gunner's head: an earlier version with a second jaw behind the head framed a seated
    player's neck (seen in the test client, 11-19). Everything is at y 27.5..30.5 (0.72..0.91 up the sight's cell), on top of the bearing housing:
    nothing of it is in the seat's column below the sight's upper half (checked in grip_clear), and it is above the
    shoulders of a seated player too (feet 0.15 above the seat's floor, shoulders at 0.65 of the sight's cell = 26.4)."""
    c0 = -16 * along
    e = [
        el("grip_rail", (16.9, 28, min(4.9, c0)), (19.1, 30, max(11.1, c0 + 1.5))),
        el("grip_jaw", (19.1, 28, c0), (31, 30, c0 + 1.5), faces=("north", "south", "east", "up", "down")),
        el("grip_hook", (30, 27.5, c0 + 1.5), (31, 30.5, c0 + 3), faces=("north", "south", "east", "west", "up", "down")),
    ]
    grip_clear(e, along)
    if side < 0:
        for q in e:
            (x0, y0, z0), (x1, y1, z1) = q["from"], q["to"]
            m = el(q["name"], (16 - x1, y0, z0), (16 - x0, y1, z1), faces=tuple({"east": "west", "west": "east"}.get(d, d) for d in q["faces"]))
            q.clear()
            q.update(m)
    return e


def grip_clear(elems, along):
    """No part of the grip (right-hand frame) in the crewman's space: the column of the sight's cell (x 16..32, the cell's
    z range) below CREW_TOP. Fails the build otherwise."""
    c0 = -16 * along
    for q in elems:
        (x0, y0, z0), (x1, y1, z1) = q["from"], q["to"]
        in_column = x1 > 16 and x0 < 32 and z1 > c0 and z0 < c0 + 16
        if in_column and y0 < CREW_TOP:
            sys.exit(f"grip part {q['name']} reaches into the crew space (y {y0} < {CREW_TOP})")


def arm_name(key, paint, grip=False):
    return f"{NAME}_{'grip' if grip else 'arm'}_{key}" + ("" if paint == "tan" else f"_{paint}")


def build_arms(paint):
    out = []
    for key, (side, along) in SUPPORTS.items():
        ae = arm_elements(side, along)
        sheet = atlas(ae, fixed_colour, PAINTS[paint])
        name = arm_name(key, paint)
        m = model(ae, name, f"PL-023 turret trunnion support arm {key}, {paint} (tools/ai/gen_turret_trunnion_art.py)", False)
        m["ambientocclusion"] = False                   # as the fixed carriage (TURRET-L1): it reaches outside its cell
        out.append((name, m, sheet))
        ge = grip_elements(side, along)
        gsheet = atlas(ge, fixed_colour, PAINTS[paint])
        gname = arm_name(key, paint, True)
        gm = model(ge, gname, f"PL-023 turret trunnion sight grip {key}, {paint} (tools/ai/gen_turret_trunnion_art.py)", False)
        gm["ambientocclusion"] = False
        out.append((gname, gm, gsheet))
    return out


def blockstate():
    """facing x carried x paint x support as a multipart: the carriage (nothing while a turret carries the block - its
    stand-in in the turret's part is drawn instead), plus the arm for the sight's place."""
    rot = {"north": 0, "east": 90, "south": 180, "west": 270}
    # The first part decides smooth lighting for the whole multipart (MultiPartBakedModel takes it from its first
    # selector): it must be a model with "ambientocclusion": false - the carriage (TURRET-L1). With the empty "carried"
    # model first, smooth lighting came back on and every part outside the block's cell went dark (seen 11-19).
    parts = []
    for facing, y in rot.items():
        for paint in PAINTS:
            ap = {"model": f"radaraddon:block/{fixed_name(paint, True)}"}
            if y:
                ap["y"] = y
            parts.append({"when": {"carried": "false", "facing": facing, "paint": paint}, "apply": ap})
            for key in SUPPORTS:
                for grip in (False, True):
                    ap = {"model": f"radaraddon:block/{arm_name(key, paint, grip)}"}
                    if y:
                        ap["y"] = y
                    parts.append({"when": {"carried": "false", "facing": facing, "paint": paint, "support": key,
                                           "support_side": "true" if grip else "false"}, "apply": ap})
    parts.append({"when": {"carried": "true"}, "apply": {"model": f"radaraddon:block/{NAME}_carried"}})
    return {"multipart": parts}


def build_cradle():
    """The cradle is gun-metal whatever the paint: one model for both."""
    ce = cradle_elements()
    cs = atlas(ce, cradle_colour, PAINTS["tan"])
    return [(CRADLE, model(ce, CRADLE, "PL-023 turret trunnion v3, cradle (tools/ai/gen_turret_trunnion_art.py)", False), cs)]


def main():
    mod = "--mod" in sys.argv
    if not mod and ("--out" not in sys.argv or "--paint" not in sys.argv):
        sys.exit("usage: --paint tan|green --out DIR (preview)  or  --mod (both paints and the cradle into src/main/resources)")
    if mod:
        base, outs = RES, build("tan", True) + build("green", True) + build_cradle() + build_arms("tan") + build_arms("green")
        (RES / "blockstates" / f"{NAME}.json").write_text(json.dumps(blockstate(), indent=2) + "\n", encoding="utf-8")
    else:
        paint = sys.argv[sys.argv.index("--paint") + 1]
        if paint not in PAINTS:
            sys.exit("paint: " + " / ".join(PAINTS))
        base, outs = Path(sys.argv[sys.argv.index("--out") + 1]) / "radaraddon", build(paint) + build_cradle() + build_arms(paint)
    (base / "textures/block").mkdir(parents=True, exist_ok=True)
    (base / "models/block").mkdir(parents=True, exist_ok=True)
    for name, m, sheet in outs:
        sheet.save(base / "textures/block" / f"{name}.png")
        (base / "models/block" / f"{name}.json").write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
        print(f"{name} v3: {len(m['elements'])} elements, one {sheet.width}x{sheet.height} sheet")
    print("->", base)


if __name__ == "__main__":
    main()
