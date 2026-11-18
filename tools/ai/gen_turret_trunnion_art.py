"""PL-023 turret trunnion (耳轴) art, v1 (user 11-18 on Q4: "这个你来建模 读一下建模卡 加点简单像素阴影给我看模型就行").

Build convention (PL-023 section 9.3 Q4): the trunnion is a one-block gun carriage glued into the turret; the CBC gun lies
on top of it - the cannon block right above it is the one the gun turns about (like CBC's cannon mount, but the gun one
block above instead of two), the barrel runs out along the trunnion's facing, the breech stays free behind for loading.
Like CBC's own rotating mount (models/block/cannon_mount/rotating_mount.json: cheeks at x -2..0 / 16..18 up to y 29) the
two cheek arms stand just outside the block's width and reach up to the gun's axis (y 24), so a full-width CBC chamber
turns between them; everything inside the block stays below y 12.5, under the lowest point a cannon block's corner
reaches when the gun turns about its centre (24 - 8*sqrt(2) = 12.7), so any elevation clears it.

Drawn facing north (the gun towards -z, the gunner's right = +x): a bolted base plate with a steel pointer at the front
edge (which way the gun goes), a low saddle, two cheek webs inside the block that step out into the cheek arms, the
trunnion bosses on the arms at the gun's axis, and the elevating arc's teeth painted round the right boss.
Made to docs/ai/reference/munition-modeling.md (every part for a reason, 16 px a block, detail in the texture) and kept in
the cool cast-iron greys the user took for the grapple cannon (GRP-1 v6: "整体没问题了"; no brass, no lamps).
Texture: every face painted at 16 px a block, shaded by where the pixel sits on that face (lit top row / rim,
contact-dark bottom row, a few casting pits), identical faces merged, all packed on one sheet with a 1 px extruded border;
each face's UV points at its own patch, so parts past the block never sample outside the sprite (GRP-1 lesson).
Run: python tools/ai/gen_turret_trunnion_art.py --out DIR      (preview: DIR/radaraddon/{models,textures})
     python tools/ai/gen_turret_trunnion_art.py --mod          (into src/main/resources: block model + texture only; the
         block state (facing x carried) and the item model belong to turret/TurretTrunnionBlock's owner and stay as they are)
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

# GRP-1 v6 palette: cast iron I0..I5, bright steel fittings F0..F3
IRON = [hx(c) for c in ("#16191d", "#232830", "#30363e", "#3d444d", "#4e565f", "#646d77")]
STEEL = [hx(c) for c in ("#4b535c", "#68727d", "#8b96a1", "#b3bdc7")]
ALL = ("north", "south", "east", "west", "up", "down")
GUN_Y, GUN_Z = 24.0, 8.0          # the gun's axis (centre of the cannon block above), along z


def el(name, a, b, faces=ALL, cull=()):
    e = {"name": name, "from": list(a), "to": list(b), "faces": {}}
    for d in faces:
        f = {"uv": auto_uv(d, a, b)}
        if d in cull:
            f["cullface"] = d
        e["faces"][d] = f
    return e


def elements():
    side = ("north", "south", "east", "west")
    e = [
        # base plate, bolted down at its corners; the pointer tab on top of its front edge shows where the gun points
        el("base", (0, 0, 0), (16, 3, 16), cull=ALL[:4] + ("down",)),
        el("pointer", (7, 3, 0.5), (9, 3.75, 2.5), faces=side + ("up",)),
        # the saddle the gun's breech end swings over (top at 9: clear of any cannon-block corner, lowest 12.7)
        el("saddle", (2, 3, 3), (14, 9, 13), faces=side + ("up",)),
    ]
    for s, x0, x1, ax0, ax1, bx0, bx1, bq0, bq1 in (("w", 0, 2, -2, 0, -3, -2, -2.95, -2), ("e", 14, 16, 16, 18, 18, 19, 18, 18.95)):
        outer = "west" if s == "w" else "east"
        inner = "east" if s == "w" else "west"
        e += [
            # cheek web inside the block, kept under 12.5 so a turned cannon block never cuts it
            el(f"web_{s}", (x0, 3, 4), (x1, 12.5, 12), faces=("north", "south", "up", inner)),
            # cheek arm just outside the block's width (as CBC's rotating mount), up to the gun's axis and past it
            # (two boxes only to keep each face's patch within a block; shaded as one plate - no seam where they meet)
            dict(el(f"arm_{s}_lo", (ax0, 9, 4), (ax1, 16, 12), faces=("north", "south", "down", outer, inner)), _span=(9, 28)),
            dict(el(f"arm_{s}_hi", (ax0, 16, 4), (ax1, 28, 12), faces=("north", "south", "up", outer, inner)), _span=(9, 28)),
            # trunnion boss on the arm's outer face, at the gun's axis: two crossed plates make an octagon
            el(f"boss_{s}_a", (bx0, 21.5, 6), (bx1, 26.5, 10), faces=("north", "south", "up", "down", outer)),
            el(f"boss_{s}_b", (bq0, 22, 5.5), (bq1, 26, 10.5), faces=("north", "south", "up", "down", outer)),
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


def pits(a, b):
    """Casting pits: single pixels a shade darker on a fixed pattern (not noise)."""
    a, b = int(math.floor(a)), int(math.floor(b))
    return (a * 5 + b * 11 + a * b) % 17 == 0


def colour(name, d, col, row, cols, rows, a, b, span=None):
    """One pixel of face d of element name: col / row inside the face (0 = left / top), a, b its model coordinates;
    span = (y0, y1) of the whole plate when the element is one of several boxes making it (side rows shaded on that)."""
    if span and d not in ("up", "down"):
        rows, row = int(round(span[1] - span[0])), int(math.floor(span[1] - b))
    steel = name.startswith(("boss", "pointer"))
    ramp = STEEL if steel else IRON
    base = {"up": 3 if steel else 4, "down": 0 if steel else 1}.get(d, 1 if steel else 2)
    k = base
    if d == "up":
        if row == 0 or col == 0:
            k += 1                                        # lit rim on the north / west edges
        elif (row == rows - 1 or col == cols - 1) and min(rows, cols) >= 3:
            k -= 1
    elif d != "down":
        if row == 0:
            k += 2 if rows >= 3 else 1                    # lit top edge
        elif row == rows - 1 and rows >= 3:
            k -= 1                                        # contact-dark bottom row
    if not steel and 0 < row < rows - 1 and 0 < col < cols - 1 and pits(a + 3 * len(name), b):
        k -= 1
    # bolts (2 px heads: lit corner, mid, shadow) on the base plate's and the saddle's top corners
    if d == "up" and name in ("base", "saddle"):
        at = (2, 13) if name == "base" else (4, 11)
        for bx in at:
            for bz in at:
                if bx <= a < bx + 2 and bz <= b < bz + 2:
                    i, j = int(a - bx), int(b - bz)
                    return (STEEL[3], STEEL[2], STEEL[1], IRON[0])[i + 2 * j] if (i, j) != (1, 1) else IRON[0]
    if name.startswith("boss") and d in ("east", "west"):
        r = math.hypot(b - GUN_Y, a - GUN_Z)
        if r < 1.1:
            return IRON[0]                                # the trunnion pin's end in its bore
        if r < 1.6:
            return STEEL[0]
        return STEEL[3] if b - GUN_Y > 1.2 else STEEL[1] if b - GUN_Y < -1.2 else STEEL[2]
    if name == "arm_e_hi" and d == "east":
        # the elevating arc round the right boss: steel teeth on its lower front quarter, a dark root line inside
        dz, dy = a - GUN_Z, b - GUN_Y
        r = math.hypot(dz, dy)
        if dy < 0.8 and 2.5 < r < 4.7:
            if r < 3.2:
                return IRON[0]                            # root line of the arc
            ang = math.degrees(math.atan2(-dy, dz))
            return STEEL[3] if int((ang + 180) // 24) % 2 == 0 else IRON[0]
    k = max(0, min(len(ramp) - 1, k))
    return ramp[k]


def atlas(elems):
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
                    im.putpixel((c, r), colour(e["name"], d, c, r, cols, rows, a, b, e.get("_span")))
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
        e.pop("_span", None)
        for f in e["faces"].values():
            px, py = spots[f.pop("_patch")]
            w, h = f.pop("_size")
            f["uv"] = [round(px / s, 4), round(py / s, 4), round((px + w) / s, 4), round((py + h) / s, 4)]
            f["texture"] = "#tex"
    return sheet


def build():
    elems = elements()
    sheet = atlas(elems)
    t = {"particle": f"radaraddon:block/{NAME}", "tex": f"radaraddon:block/{NAME}"}
    m = {"credit": "PL-023 turret trunnion v1 (tools/ai/gen_turret_trunnion_art.py)", "parent": "minecraft:block/block",
         "render_type": "minecraft:cutout", "textures": t, "elements": elems,
         # taller and wider than a block: the inventory icon scaled down to fit
         "display": {"gui": {"rotation": [30, 225, 0], "translation": [0, -2.5, 0], "scale": [0.5, 0.5, 0.5]},
                     "fixed": {"scale": [0.4, 0.4, 0.4]}, "ground": {"translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]}}}
    Z.fix_data(m)
    return m, sheet


def main():
    mod = "--mod" in sys.argv
    if not mod and "--out" not in sys.argv:
        sys.exit("usage: --out DIR (preview) or --mod (write into src/main/resources)")
    base = RES if mod else Path(sys.argv[sys.argv.index("--out") + 1]) / "radaraddon"
    m, sheet = build()
    (base / "textures/block").mkdir(parents=True, exist_ok=True)
    sheet.save(base / "textures/block" / f"{NAME}.png")
    (base / "models/block").mkdir(parents=True, exist_ok=True)
    (base / "models/block" / f"{NAME}.json").write_text(json.dumps(m, indent=2) + "\n", encoding="utf-8")
    print(f"{NAME}: {len(m['elements'])} elements, one {sheet.width}x{sheet.height} sheet ->", base)


if __name__ == "__main__":
    main()
