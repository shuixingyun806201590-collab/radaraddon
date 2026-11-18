"""PL-023 turret trunnion (耳轴) art, v2: a modern tank gun mount (user 11-18 on v1: "要更现代 比如说艾布拉姆斯或者t90m").
v1 (cast-iron carriage in the grapple cannon's greys) is in git at c1c4086d and docs/ai/assets/turret_trunnion_20261118.

Build convention (PL-023 section 9.3 Q4), unchanged from v1: the trunnion is a one-block gun mount glued into the turret;
the CBC gun lies on top of it - the cannon block right above it is the one the gun turns about (like CBC's cannon mount,
but the gun one block above instead of two), the barrel runs out along the trunnion's facing, the breech stays free
behind. The two armour cheeks stand just outside the block's width (as CBC's rotating mount, x -2..0 / 16..18) and
reach past the gun's axis (y 24), so a full-width CBC chamber turns between them; everything inside the block stays at
or below y 8, under the lowest point a cannon block's corner reaches when the gun turns about its centre
(24 - 8*sqrt(2) = 12.7), so any elevation clears it.

v2, drawn facing north (the gun towards -z, the gunner's right = +x): a bolted mounting flange; the cradle bed (the
elevation drive's housing) with a sloped front and an access hatch; two slab armour cheeks with a big 45 degree front
chamfer (the wedge of a modern turret front) and a small back bevel; flat octagonal trunnion bearing caps with their bolts
on the gun's axis; on the right cheek the hydraulic elevation ram (painted cylinder, chrome rod) from a foot bracket up
to the drive lug under the bearing cap. Slopes are real 45 degree planes (a square turned 45 degrees about x, sunk
0.05 px into the flat faces so the faces never fight), not stair steps. Two paints: "tan" (desert, as an Abrams) and
"green" (as a T-90M); chrome for the ram rod.
Made to docs/ai/reference/munition-modeling.md: every part for a reason (bed = drive housing the cheeks stand on, cheeks
carry the trunnions, ram elevates); 16 px a block; detail in the texture (seams with a lit lower lip, painted bolts,
hatch, stencil plate); tones chosen by the face's normal after its rotation.
Texture: every face painted at 16 px a block, identical faces merged, all packed on one sheet with a 1 px extruded
border; each face's UV points at its own patch, so parts past the block never sample outside the sprite (GRP-1 lesson).
Run: python tools/ai/gen_turret_trunnion_art.py --paint tan|green --out DIR   (preview: DIR/radaraddon/{models,textures})
     python tools/ai/gen_turret_trunnion_art.py --paint tan|green --mod       (into src/main/resources: block model +
         texture only; the block state (facing x carried) and the item model belong to turret/TurretTrunnionBlock's
         owner and stay as they are)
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
NAME = "turret_trunnion"

# P0 gaps / pits, P1 contact dark / down faces, P2 shadow side, P3 side, P4 lit side / chamfer, P5 top, P6 top edge
PAINTS = {
    "tan": [hx(c) for c in ("#2f281c", "#4f4430", "#6d5e43", "#8c7a58", "#a8946b", "#c0ab80", "#d6c49a")],
    "green": [hx(c) for c in ("#171b12", "#262d1d", "#36402a", "#475536", "#596a43", "#6d8053", "#869a69")],
}
CHROME = [hx(c) for c in ("#3a4148", "#69737d", "#a3adb7", "#d5dde4", "#f2f5f8")]
ALL = ("north", "south", "east", "west", "up", "down")
NORMAL = {"north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0)}
GUN_Y, GUN_Z = 24.0, 8.0          # the gun's axis (centre of the cannon block above), along z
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
    """A 45 degree slope across x0..x1: the square of half-diagonal h about (cz, cy) in the z-y profile, turned 45 degrees
    about x; its edge from (cz - h, cy) to (cz, cy + h) (chamfer 'north') or from (cz, cy + h) to (cz + h, cy) ('up') is
    the slope, the rest sinks into the flat boxes around it. Sunk 0.05 px at both x faces so it never fights them."""
    s = h / R2
    return el(name, (x0 + 0.05, cy - s, cz - s), (x1 - 0.05, cy + s, cz + s),
              rot={"origin": [(x0 + x1) / 2, cy, cz], "axis": "x", "angle": 45}, _chamfer=chamfer)


def elements():
    side = ("north", "south", "east", "west")
    e = [
        # mounting flange, bolted to the turret floor
        el("base", (0, 0, 0), (16, 3, 16), cull=side + ("down",)),
        # the cradle bed = the elevation drive's housing the cheeks stand on; sloped front (top at 8, under any cannon
        # corner: lowest 12.7)
        el("bed", (0, 3, 5), (16, 8, 14), faces=("south", "up", "east", "west")),
        el("bed_front", (0, 3, 3), (16, 6, 5), faces=("north", "east", "west")),
        bevel("bed_slope", 0, 16, 5, 6, 2, "north"),
    ]
    for s, x0, x1, cx0, cx1 in (("w", -2, 0, -3, -2), ("e", 16, 18, 18, 19)):
        outer = "west" if s == "w" else "east"
        inner = "east" if s == "w" else "west"
        e += [
            # slab armour cheek, profile (z, y): (1,0) (15,0) (15,28) (13,30) (7,30) (1,24) - a 6 px 45 degree front
            # chamfer and a 2 px back bevel, the trunnion on the gun's axis (8, 24)
            el(f"cheek_{s}_front", (x0, 0, 1), (x1, 24, 7), faces=("north", "down", outer, inner), cull=("down",)),
            el(f"cheek_{s}_mid", (x0, 0, 7), (x1, 30, 13), faces=("up", "down", outer, inner), cull=("down",)),
            el(f"cheek_{s}_back", (x0, 0, 13), (x1, 28, 15), faces=("south", "down", outer, inner), cull=("down",)),
            bevel(f"cheek_{s}_slope", x0, x1, 7, 24, 6, "north"),
            bevel(f"cheek_{s}_bevel", x0, x1, 13, 28, 2, "up"),
            # trunnion bearing cap on the outer face: one 8 x 8 plate on the gun's axis, its corners cut to an octagon by
            # transparent pixels (render type cutout), a ring of bolts and the hub
            el(f"cap_{s}", (cx0, 20, 4), (cx1, 28, 12), faces=("north", "south", "up", "down", outer)),
        ]
    # the hydraulic elevation ram on the right cheek: foot bracket, painted cylinder and chrome rod tilted 22.5 degrees
    # forward, the rod running up into the bearing cap's lower edge (it turns the trunnion)
    tilt = {"origin": [18.75, 4, 13.5], "axis": "x", "angle": -22.5}
    e += [
        el("ram_foot", (18, 2, 12), (19.5, 5, 15), faces=("north", "south", "up", "down", "east")),
        el("ram_body", (18, 4, 12.75), (19.5, 15, 14.25), faces=("north", "south", "up", "east"), rot=tilt),
        el("ram_rod", (18.3, 15, 13.15), (19.0, 18.5, 13.85), faces=("north", "south", "east"), rot=tilt),
    ]
    return e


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
    """The y of face d's normal after the element's rotation (only rotations about x are used here)."""
    n = NORMAL[d]
    r = e.get("rotation")
    if not r:
        return n[1]
    t = math.radians(r["angle"])
    return n[1] * math.cos(t) - n[2] * math.sin(t)


def bolt(at, a, b):
    """A painted 2 px bolt head with its top-left corner at at=(a0, b0) in face coordinates (a right, b up): lit, mid,
    mid, shadow; None outside it."""
    i, j = a - at[0], at[1] - b
    if 0 <= i < 2 and 0 <= j < 2:
        return (6, 4, 4, 1)[int(i) + 2 * int(j)]
    return None


def colour(e, d, col, row, cols, rows, a, b, P):
    """One pixel of face d of element e: col / row inside the face (0 = left / top), a, b its coordinates in the
    element's own frame (side faces: horizontal, y; up / down: x, z); P the paint ramp."""
    name = e["name"]
    ny = world_ny(e, d)
    if name == "ram_rod":
        k = 3 if col == cols // 2 else 2 if 0 < col < cols - 1 else 1
        return CHROME[4 if row == 0 else k]
    if name == "ram_body":
        # a round cylinder read by its stripes: a lit line down the middle, dark edges, a dark gland ring at the top
        if d == "up":
            return P[1]
        k = 4 if col == cols // 2 else 3 if 0 < col < cols - 1 else 2
        return P[1 if row == 0 else k]
    # base tone by where the face looks after its rotation
    if ny > 0.9:
        k = 5
    elif ny > 0.3:
        k = 4                                             # a 45 degree slope facing up
    elif ny < -0.3:
        k = 1
    else:
        k = 3
    if name.startswith("cheek") and d in ("east", "west") and ("_w_" in name) == (d == "east"):
        k = 2                                             # the cheek's inner face, towards the gun
    if name in ("bed", "bed_front") and d == "south":
        k = 2
    ch = e.get("_chamfer")
    if ch and d in ("east", "west"):
        # the visible triangle of a slope's square: lit rim along the slope edge, the rest as the flat face around it
        (x0, y0, z0), (x1, y1, z1) = e["from"], e["to"]
        edge = a - z0 < 1.0 if ch == "north" else y1 - b < 1.0
        return P[5 if edge else k]
    if ch and NORMAL[d][1] == 0 and d in ("north", "south") or ch and d in ("up", "down"):
        # a slope face itself: lit along its outer (top) edge
        return P[min(6, k + (1 if row == 0 else 0))]
    # rims: lit top edge of side faces, contact-dark bottom row, lit leading edges of tops
    if k == 3 or k == 2:
        if row == 0 and not name.endswith(("_front", "_back")) or row == 0 and d in ("north", "south"):
            k += 2
        elif row == rows - 1 and rows >= 3:
            k -= 1
    elif k == 5:
        if row == 0 or col == 0:
            k += 1
        elif (row == rows - 1 or col == cols - 1) and min(rows, cols) >= 3:
            k -= 1
    k = max(0, min(6, k))
    # ---- details ------------------------------------------------------------------------------------------------
    if name == "base" and d == "up":
        if 3 <= b < 14:
            return P[1]                                   # under the bed (never seen; contact)
        if 2 <= b < 3 or 14 <= b < 15:
            return P[2]                                   # contact line along the bed
        if 1 <= b < 2 and int(a) in (2, 6, 9, 13):
            return P[6]                                   # flange bolts, front row
        if 15 <= b < 16 and int(a) in (2, 6, 9, 13):
            return P[6]                                   # back row (on the rim)
    if name == "bed" and d == "up":
        # the drive's access hatch with a handle
        if 5 <= a < 11 and 8 <= b < 12:
            if b < 9 or a < 6:
                return P[1]                               # seam, upper / left side (in shadow)
            if b >= 11 or a >= 10:
                return P[6]                               # seam's lit lower lip
            if 7 <= a < 9 and 9 <= b < 10:
                return P[2] if a >= 8 else P[6]           # the handle
            return P[4]
    if name.startswith("cheek") and d in ("east", "west") and ("_w_" in name) == (d == "west"):
        # the cheek's outer face: seam between the lower and the upper armour plate, with a bolt row above it
        if 12 <= b < 13:
            return P[1]
        if 11 <= b < 12:
            return P[4]
        if 14 <= b < 15 and int(a) in (3, 6, 9, 12):
            return P[6]
        if 14 <= b < 15 and int(a) in (4, 7, 10, 13):
            return P[2]
        if 2 <= b < 3 and int(a) in (3, 6, 9, 12):
            return P[6]
        if 2 <= b < 3 and int(a) in (4, 7, 10, 13):
            return P[2]
        # stencil plate (painted, two marks) low behind the ram foot / ahead of it on the left
        if 9 <= a < 12 and 4 <= b < 7 and name.startswith("cheek_w"):
            return P[5] if (int(a), int(b)) in ((10, 5), (11, 5)) else P[2]
        if 19 <= b < 20 and 6 <= a < 10:
            return P[2]                                   # contact shade under the bearing cap
        if b < 1:
            return P[1]
    if name.startswith("cap"):
        # the octagon: |dz| + |dy| <= 5.5 inside the 8 x 8 plate (pixel centres); outside = transparent (cut corner)
        if d in ("east", "west"):
            dz, dy = a - GUN_Z, b - GUN_Y
        elif d in ("north", "south"):
            dz, dy = 4.0, b - GUN_Y
        else:
            dz, dy = e["from"][2] + col + 0.5 - GUN_Z if d == "up" else e["to"][2] - row - 0.5 - GUN_Z, 4.0
        if abs(dz) + abs(dy) > 5.5:
            return (0, 0, 0, 0)
        if d not in ("east", "west"):
            return P[5] if d == "up" else P[3] if d in ("north", "south") else P[1]
        r = math.hypot(dz, dy)
        if r < 1.0:
            return P[6] if dz < 0 and dy > 0 else P[0]   # hub: the trunnion pin's end, a glint on it
        if abs(abs(dz) - 1.5) < 0.1 and abs(abs(dy) - 1.5) < 0.1:
            return P[6] if dy > 0 else P[5]               # four bolts round the hub
        if abs(dz) + abs(dy) > 4.6:
            return P[5] if dy - dz > 0 else P[2]          # raised rim: lit up / forward, dark down / back
        return P[4]
    return P[k]


def atlas(elems, P):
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
    # shelf packing, tallest first, each patch with a 1 px border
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
    sheet = Image.new("RGBA", (size, size), (0, 0, 0, 0))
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


def build(paint):
    elems = elements()
    sheet = atlas(elems, PAINTS[paint])
    t = {"particle": f"radaraddon:block/{NAME}", "tex": f"radaraddon:block/{NAME}"}
    m = {"credit": f"PL-023 turret trunnion v2, {paint} (tools/ai/gen_turret_trunnion_art.py)", "parent": "minecraft:block/block",
         "render_type": "minecraft:cutout", "textures": t, "elements": elems,
         # taller and wider than a block: the inventory icon scaled down to fit
         "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.5, 0.5, 0.5]},
                     "fixed": {"scale": [0.4, 0.4, 0.4]}, "ground": {"translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]}}}
    Z.fix_data(m)
    return m, sheet


def main():
    mod = "--mod" in sys.argv
    if not mod and "--out" not in sys.argv or "--paint" not in sys.argv:
        sys.exit("usage: --paint tan|green  and  --out DIR (preview) or --mod (write into src/main/resources)")
    paint = sys.argv[sys.argv.index("--paint") + 1]
    if paint not in PAINTS:
        sys.exit("paint: " + " / ".join(PAINTS))
    base = RES if mod else Path(sys.argv[sys.argv.index("--out") + 1]) / "radaraddon"
    m, sheet = build(paint)
    (base / "textures/block").mkdir(parents=True, exist_ok=True)
    sheet.save(base / "textures/block" / f"{NAME}.png")
    (base / "models/block").mkdir(parents=True, exist_ok=True)
    (base / "models/block" / f"{NAME}.json").write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    print(f"{NAME} v2 {paint}: {len(m['elements'])} elements, one {sheet.width}x{sheet.height} sheet ->", base)


if __name__ == "__main__":
    main()
