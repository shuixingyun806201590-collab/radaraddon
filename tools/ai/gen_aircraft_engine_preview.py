"""1x1x1 aircraft-engine studies for review. Not wired into the game.

Four silhouettes, each inside one block (0..16). Circles are octagons of cuboids
at 0 and ±45 degrees, the angles a Minecraft block model can actually rotate.
Run: python tools/ai/gen_aircraft_engine_preview.py
"""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs" / "ai" / "assets" / "aircraft_engine_20261120"

T22 = math.tan(math.radians(22.5))
FACES = ("east", "west", "up", "down", "south", "north")
# outward normal of each named face, before element rotation
NORMAL = {
    "east": (1, 0, 0),
    "west": (-1, 0, 0),
    "up": (0, 1, 0),
    "down": (0, -1, 0),
    "south": (0, 0, 1),
    "north": (0, 0, -1),
}
# Minecraft face shade: top 1, north/south 0.8, east/west 0.6, bottom 0.5
SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.6, "west": 0.6}


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def box(name, a, b, mat, rot=None):
    a = [float(v) for v in a]
    b = [float(v) for v in b]
    frm = [min(a[i], b[i]) for i in range(3)]
    to = [max(a[i], b[i]) for i in range(3)]
    e = {"name": name, "from": frm, "to": to, "mat": mat}
    if rot:
        e["rotation"] = rot
    return e


def rot_z(angle, origin=None):
    origin = origin or [8, 8, 8]
    return {"origin": origin, "axis": "z", "angle": angle}


def rot_x(angle, origin):
    return {"origin": origin, "axis": "x", "angle": angle}


def apply_rot(p, rot):
    if not rot or not rot.get("angle"):
        return p
    ox, oy, oz = rot["origin"]
    x, y, z = p[0] - ox, p[1] - oy, p[2] - oz
    a = math.radians(rot["angle"])
    c, s = math.cos(a), math.sin(a)
    axis = rot["axis"]
    # clockwise when looking along the positive axis (Blockbench / Java model)
    if axis == "x":
        y, z = y * c + z * s, -y * s + z * c
    elif axis == "y":
        x, z = x * c - z * s, x * s + z * c
    else:
        x, y = x * c + y * s, -x * s + y * c
    return (x + ox, y + oy, z + oz)


def apply_normal(n, rot):
    # direction only; origin is irrelevant
    p = apply_rot(n, {"origin": [0, 0, 0], "axis": rot["axis"], "angle": rot["angle"]} if rot else None)
    return p


def oct_shell(name, z0, z1, apothem, thick, mat, inset=0.06):
    """Eight plates. Cardinals are axis-aligned; diagonals rotate ±45 about z."""
    a = apothem
    h = a * T22
    th = thick
    z0, z1 = float(z0), float(z1)
    out = [
        box(f"{name}_e", (8 + a - th, 8 - h, z0), (8 + a, 8 + h, z1), mat),
        box(f"{name}_w", (8 - a, 8 - h, z0), (8 - a + th, 8 + h, z1), mat),
        box(f"{name}_u", (8 - h, 8 + a - th, z0), (8 + h, 8 + a, z1), mat),
        box(f"{name}_d", (8 - h, 8 - a, z0), (8 + h, 8 - a + th, z1), mat),
    ]
    hi = h - inset
    for ang, side, y0 in (
        (45, "ne", 8 + a - th),
        (-45, "nw", 8 + a - th),
        (45, "sw", 8 - a),
        (-45, "se", 8 - a),
    ):
        y1 = y0 + th
        out.append(box(
            f"{name}_{side}",
            (8 - hi, y0, z0),
            (8 + hi, y1, z1),
            mat,
            rot_z(ang),
        ))
    return out


def oct_plug(name, z0, z1, apothem, mat):
    """Solid octagon (two bars plus four rotated corners) used as a fan disk or bulkhead."""
    a = apothem
    h = a * T22
    bars = [
        box(f"{name}_h", (8 - a, 8 - h, z0), (8 + a, 8 + h, z1), mat),
        box(f"{name}_v", (8 - h, 8 - a, z0), (8 + h, 8 + a, z1), mat),
    ]
    # corners of the plus, so the silhouette is the convex octagon
    c = a - h
    bars += [
        box(f"{name}_ne", (8 + h, 8 + h, z0), (8 + h + c, 8 + h + c, z1), mat),
        box(f"{name}_nw", (8 - h - c, 8 + h, z0), (8 - h, 8 + h + c, z1), mat),
        box(f"{name}_se", (8 + h, 8 - h - c, z0), (8 + h + c, 8 - h, z1), mat),
        box(f"{name}_sw", (8 - h - c, 8 - h - c, z0), (8 - h, 8 - h, z1), mat),
    ]
    return bars


def radial_fins(name, z0, z1, r0, r1, thick, mat):
    """Eight vanes in the y-x plane, from radius r0 to r1. Chord is along z."""
    h = thick / 2
    out = []
    for ang, tag in ((0, "n"), (180, "s"), (90, "e"), (-90, "w")):
        # built as a +y fin then spun. 90 and 180 are two ±45 steps, still legal.
        steps = {0: [0], 180: [45, 45, 45, 45], 90: [45, 45], -90: [-45, -45]}[ang]
        e = box(f"{name}_{tag}", (8 - h, 8 + r0, z0), (8 + h, 8 + r1, z1), mat)
        # fold multiple 45s into one angle when it stays inside ±45; otherwise chain
        if ang in (0, 90, -90):
            e["rotation"] = rot_z(ang if ang != 180 else 0)
            if ang in (90, -90):
                e["rotation"]["angle"] = ang
            out.append(e)
        else:
            e["rotation"] = rot_z(45)
            # 180 = 4 * 45 cannot be one element rotation. Split is unnecessary:
            # a fin at 180 is the same shape as a fin at 0 placed on -y.
            out.append(box(f"{name}_s", (8 - h, 8 - r1, z0), (8 + h, 8 - r0, z1), mat))
    # the loop above double-handles south; rebuild cleanly
    out = [
        box(f"{name}_n", (8 - h, 8 + r0, z0), (8 + h, 8 + r1, z1), mat),
        box(f"{name}_s", (8 - h, 8 - r1, z0), (8 + h, 8 - r0, z1), mat),
        box(f"{name}_e", (8 + r0, 8 - h, z0), (8 + r1, 8 + h, z1), mat),
        box(f"{name}_w", (8 - r1, 8 - h, z0), (8 - r0, 8 + h, z1), mat),
    ]
    hi = h - 0.02
    for ang, side, ysign in ((45, "ne", 1), (-45, "nw", 1), (45, "sw", -1), (-45, "se", -1)):
        if ysign > 0:
            a, b = (8 - hi, 8 + r0, z0), (8 + hi, 8 + r1, z1)
        else:
            a, b = (8 - hi, 8 - r1, z0), (8 + hi, 8 - r0, z1)
        out.append(box(f"{name}_{side}", a, b, mat, rot_z(ang)))
    return out


def engine_turbofan():
    """High-bypass pod: big intake, fan, short cowl, small hot core."""
    paint, lip, dark, steel, hot = "paint", "lip", "dark", "steel", "hot"
    e = []
    e += oct_shell("cowl", 1.2, 15.2, 6.7, 1.15, paint)
    e += oct_shell("lip", 0.35, 1.7, 7.05, 1.25, lip)
    e += oct_plug("fan", 2.5, 3.3, 5.15, dark)
    e += radial_fins("blade", 1.7, 2.55, 1.5, 4.9, 0.7, steel)
    e += oct_plug("spin", 0.7, 2.3, 1.35, steel)
    e += oct_shell("core", 11.5, 15.6, 2.5, 0.7, hot)
    e += oct_plug("cone", 13.2, 15.9, 1.15, hot)
    # wing lug: the part that bolts to a pylon
    e.append(box("lug", (6.4, 14.6, 5.0), (9.6, 16.0, 11.0), lip))
    return e


def engine_fighter():
    """Low-bypass fighter engine: spike intake, fat mid body, petal nozzle."""
    body, dark, steel, hot, lip = "body", "dark", "steel", "hot", "lip"
    e = []
    e += oct_shell("intake", 0.4, 3.2, 4.3, 1.05, body)
    e += oct_shell("mid", 2.6, 10.4, 6.3, 1.2, body)
    e += oct_shell("tail", 9.8, 13.2, 5.2, 1.1, lip)
    e += oct_shell("noz", 12.6, 15.8, 3.7, 0.85, hot)
    e += radial_fins("petal", 13.4, 15.9, 3.5, 4.7, 0.85, hot)
    e += oct_plug("spike", 0.2, 2.6, 1.15, steel)
    e += oct_plug("plug", 2.2, 3.0, 2.7, dark)
    # accessory gearbox under the compressor case
    e.append(box("gear", (5.5, 0.6, 4.5), (10.5, 3.2, 9.5), lip))
    e.append(box("sump", (6.6, 0.15, 6.0), (9.4, 1.1, 8.2), dark))
    return e


def engine_radial():
    """Nine-ish radial, approximated with the eight angles a block model allows."""
    alum, head, case, black, steel = "alum", "head", "case", "black", "steel"
    e = []
    e += oct_plug("case", 5.2, 10.6, 3.1, case)
    e += oct_shell("front", 3.6, 5.6, 3.5, 0.8, case)
    e += radial_fins("cyl", 5.6, 9.4, 2.6, 6.3, 2.15, alum)
    e += radial_fins("rocker", 6.2, 8.8, 6.0, 7.15, 2.7, head)
    e += oct_plug("spin", 0.8, 3.6, 1.5, black)
    # two-blade prop, kept inside the block
    e.append(box("prop_v", (7.35, 1.4, 0.25), (8.65, 14.6, 1.15), black))
    e.append(box("prop_h", (1.4, 7.35, 0.25), (14.6, 8.65, 1.15), black))
    # one exhaust collector on the lower rear, so the side view is not a plain can
    e.append(box("exh", (6.7, 1.3, 10.2), (9.3, 3.0, 14.4), steel))
    return e


def engine_turboprop():
    """Gearbox and spinner in front, small body, two exhaust stacks."""
    body, gear, steel, dark, hot = "body", "gear", "steel", "dark", "hot"
    e = []
    e += oct_shell("body", 4.6, 14.8, 4.4, 1.05, body)
    e += oct_shell("gb", 2.2, 5.2, 5.3, 1.15, gear)
    e += oct_plug("spin", 0.45, 2.5, 1.45, steel)
    e += radial_fins("prop", 0.35, 1.15, 1.6, 6.6, 0.85, dark)
    # annular intake gap reads as a dark ring between gearbox and body
    e += oct_shell("gap", 4.3, 5.0, 4.7, 0.55, dark)
    e += oct_plug("bulk", 12.6, 14.2, 3.1, dark)
    # stacks leave the sides and turn up-aft (45 degrees about x)
    for tag, x0, x1 in (("r", 12.2, 14.0), ("l", 2.0, 3.8)):
        e.append(box(f"stack_{tag}", (x0, 10.2, 7.5), (x1, 12.0, 12.5), hot,
                     rot_x(-45, [8, 11.1, 10.0])))
    e.append(box("scoop", (6.5, 12.4, 6.0), (9.5, 14.6, 9.0), gear))
    return e


ENGINES = (
    ("A 涡扇短舱", "大进气、风扇、短外罩、细热核。客机吊舱。", engine_turbofan, {
        "paint": hx("#e4e8ea"),
        "lip": hx("#b7bec4"),
        "dark": hx("#24292e"),
        "steel": hx("#8e98a1"),
        "hot": hx("#6a5348"),
    }),
    ("B 战斗机喷管", "尖锥进气、中段最粗、尾部花瓣喷口。", engine_fighter, {
        "body": hx("#59616a"),
        "lip": hx("#3e4650"),
        "dark": hx("#1c2126"),
        "steel": hx("#aeb6be"),
        "hot": hx("#7a5344"),
    }),
    ("C 星型活塞", "八个气缸（方块模型只有 45°）、桨毂、两叶桨。", engine_radial, {
        "alum": hx("#c5ccd2"),
        "head": hx("#8d969e"),
        "case": hx("#3e4a32"),
        "black": hx("#23272b"),
        "steel": hx("#5e676e"),
    }),
    ("D 涡桨", "前减速齿轮箱、小进气环、两侧排气管。", engine_turboprop, {
        "body": hx("#3e5160"),
        "gear": hx("#5b6e7c"),
        "steel": hx("#d5dbe0"),
        "dark": hx("#24292e"),
        "hot": hx("#6b5348"),
    }),
)


def shade_of(normal):
    ax = abs(normal[0]), abs(normal[1]), abs(normal[2])
    if ax[1] >= ax[0] and ax[1] >= ax[2]:
        return SHADE["up"] if normal[1] >= 0 else SHADE["down"]
    if ax[2] >= ax[0]:
        return SHADE["north"]
    return SHADE["east"]


def lit(rgb, shade):
    return tuple(max(0, min(255, int(c * shade))) for c in rgb)


def iter_faces(elem):
    frm, to = elem["from"], elem["to"]
    rot = elem.get("rotation")
    corners = {
        "east": [(to[0], frm[1], frm[2]), (to[0], frm[1], to[2]), (to[0], to[1], to[2]), (to[0], to[1], frm[2])],
        "west": [(frm[0], frm[1], to[2]), (frm[0], frm[1], frm[2]), (frm[0], to[1], frm[2]), (frm[0], to[1], to[2])],
        "up": [(frm[0], to[1], frm[2]), (to[0], to[1], frm[2]), (to[0], to[1], to[2]), (frm[0], to[1], to[2])],
        "down": [(frm[0], frm[1], to[2]), (to[0], frm[1], to[2]), (to[0], frm[1], frm[2]), (frm[0], frm[1], frm[2])],
        "south": [(frm[0], frm[1], to[2]), (frm[0], to[1], to[2]), (to[0], to[1], to[2]), (to[0], frm[1], to[2])],
        "north": [(to[0], frm[1], frm[2]), (to[0], to[1], frm[2]), (frm[0], to[1], frm[2]), (frm[0], frm[1], frm[2])],
    }
    for face, pts in corners.items():
        world = [apply_rot(p, rot) for p in pts]
        n = apply_normal(NORMAL[face], rot)
        yield world, n


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def norm(v):
    m = math.sqrt(dot(v, v)) or 1.0
    return (v[0] / m, v[1] / m, v[2] / m)


def camera(view):
    if view == "front":
        eye = (0.0, 0.0, -1.0)
    elif view == "rear":
        eye = (0.0, 0.0, 1.0)
    elif view == "side":
        eye = (1.0, 0.04, 0.0)
    else:
        eye = norm((1.15, 0.78, -1.2))
    forward = norm(tuple(-c for c in eye))
    right = norm(cross(forward, (0.0, 1.0, 0.0)))
    up = cross(right, forward)
    return right, up, forward


def render(elements, palette, view, size=420, scale=20.0, show_cube=False):
    img = Image.new("RGB", (size, size), hx("#1c2126"))
    pix = img.load()
    zbuf = [1e9] * (size * size)
    right, up, forward = camera(view)
    cx = cy = cz = 8.0

    def project(p):
        d = (p[0] - cx, p[1] - cy, p[2] - cz)
        return dot(d, right), dot(d, up), dot(d, forward)

    def draw_tri(q, rgb):
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = q
        area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if area >= 0:
            return  # back face; y is up in this space, screen y is flipped later
        minx = max(0, int(min(x0, x1, x2)))
        maxx = min(size - 1, int(max(x0, x1, x2)) + 1)
        miny = max(0, int(min(y0, y1, y2)))
        maxy = min(size - 1, int(max(y0, y1, y2)) + 1)
        for sy in range(miny, maxy + 1):
            for sx in range(minx, maxx + 1):
                px, py = sx + 0.5, sy + 0.5
                w0 = (x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)
                w1 = (x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)
                w2 = (x0 - px) * (y1 - py) - (x1 - px) * (y0 - py)
                if w0 <= 0 and w1 <= 0 and w2 <= 0:
                    inv = w0 + w1 + w2
                    z = (w0 * z0 + w1 * z1 + w2 * z2) / inv
                    i = sy * size + sx
                    if z < zbuf[i]:
                        zbuf[i] = z
                        pix[sx, sy] = rgb

    def to_screen(p):
        x, y, z = project(p)
        # z is along the view direction; smaller (toward the camera) wins
        return (size / 2 + x * scale, size / 2 - y * scale, z)

    for elem in elements:
        rgb0 = palette[elem["mat"]]
        for world, normal in iter_faces(elem):
            rgb = lit(rgb0, shade_of(normal))
            s = [to_screen(p) for p in world]
            draw_tri((s[0], s[1], s[2]), rgb)
            draw_tri((s[0], s[2], s[3]), rgb)

    if show_cube:
        draw = ImageDraw.Draw(img)
        verts = [(x, y, z) for x in (0, 16) for y in (0, 16) for z in (0, 16)]
        sv = [to_screen(v) for v in verts]
        edges = [(0, 1), (0, 2), (0, 4), (1, 3), (1, 5), (2, 3), (2, 6), (3, 7), (4, 5), (4, 6), (5, 7), (6, 7)]
        # verts order: x + 2*y + 4*z with x,y,z in {0,1}
        for i, j in edges:
            draw.line([sv[i][:2], sv[j][:2]], fill=hx("#3c4654"), width=1)
    return img


def bounds(elements):
    pts = []
    for e in elements:
        frm, to = e["from"], e["to"]
        for x in (frm[0], to[0]):
            for y in (frm[1], to[1]):
                for z in (frm[2], to[2]):
                    pts.append(apply_rot((x, y, z), e.get("rotation")))
    xs, ys, zs = zip(*pts)
    return (min(xs), min(ys), min(zs)), (max(xs), max(ys), max(zs))


def outside(elements):
    lo, hi = bounds(elements)
    bad = []
    for i, name in enumerate(("x", "y", "z")):
        if lo[i] < -0.05 or hi[i] > 16.05:
            bad.append(f"{name} {lo[i]:.2f}..{hi[i]:.2f}")
    return bad, lo, hi


def contact_sheet():
    font = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 28)
    small = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 18)
    views = (("斜视", "three"), ("进气", "front"), ("侧面", "side"), ("喷口", "rear"))
    cell = 420
    head = 78
    gap = 12
    w = gap + len(views) * (cell + gap)
    h = gap + len(ENGINES) * (head + cell + gap)
    sheet = Image.new("RGB", (w, h), hx("#12161a"))
    draw = ImageDraw.Draw(sheet)
    for row, (title, blurb, builder, palette) in enumerate(ENGINES):
        elems = builder()
        y = gap + row * (head + cell + gap)
        draw.text((gap, y), title, font=font, fill=hx("#e8eef2"))
        draw.text((gap + 280, y + 6), blurb, font=small, fill=hx("#9aa6b0"))
        for col, (label, view) in enumerate(views):
            img = render(elems, palette, view, size=cell, scale=19.5, show_cube=(view == "three"))
            x = gap + col * (cell + gap)
            sheet.paste(img, (x, y + head - 24))
            draw.text((x + 12, y + head - 22), label, font=small, fill=hx("#c5d0d8"))
    return sheet


def row_of_three():
    """Same turbofan placed on three neighbouring blocks."""
    title, blurb, builder, palette = ENGINES[0]
    one = builder()
    elems = []
    for i in range(3):
        for e in one:
            f = [e["from"][0] + 16 * i, e["from"][1], e["from"][2]]
            t = [e["to"][0] + 16 * i, e["to"][1], e["to"][2]]
            n = dict(e)
            n["from"], n["to"] = f, t
            if "rotation" in n:
                r = dict(n["rotation"])
                o = list(r["origin"])
                o[0] += 16 * i
                r["origin"] = o
                n["rotation"] = r
            elems.append(n)
    # camera looks at the middle engine
    img = Image.new("RGB", (980, 420), hx("#1c2126"))
    pix = img.load()
    zbuf = [1e9] * (980 * 420)
    right, up, forward = camera("three")
    cx, cy, cz = 24.0, 8.0, 8.0
    size = (980, 420)
    scale = 16.0

    def project(p):
        d = (p[0] - cx, p[1] - cy, p[2] - cz)
        return dot(d, right), dot(d, up), dot(d, forward)

    def draw_tri(q, rgb):
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = q
        area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if area >= 0:
            return
        minx = max(0, int(min(x0, x1, x2)))
        maxx = min(size[0] - 1, int(max(x0, x1, x2)) + 1)
        miny = max(0, int(min(y0, y1, y2)))
        maxy = min(size[1] - 1, int(max(y0, y1, y2)) + 1)
        for sy in range(miny, maxy + 1):
            for sx in range(minx, maxx + 1):
                px, py = sx + 0.5, sy + 0.5
                w0 = (x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)
                w1 = (x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)
                w2 = (x0 - px) * (y1 - py) - (x1 - px) * (y0 - py)
                if w0 <= 0 and w1 <= 0 and w2 <= 0:
                    inv = w0 + w1 + w2
                    z = (w0 * z0 + w1 * z1 + w2 * z2) / inv
                    i = sy * size[0] + sx
                    if z < zbuf[i]:
                        zbuf[i] = z
                        pix[sx, sy] = rgb

    def to_screen(p):
        x, y, z = project(p)
        return (size[0] / 2 + x * scale, size[1] / 2 - y * scale + 10, z)

    for elem in elems:
        rgb0 = palette[elem["mat"]]
        for world, normal in iter_faces(elem):
            rgb = lit(rgb0, shade_of(normal))
            s = [to_screen(p) for p in world]
            draw_tri((s[0], s[1], s[2]), rgb)
            draw_tri((s[0], s[2], s[3]), rgb)
    return img


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for title, blurb, builder, palette in ENGINES:
        elems = builder()
        bad, lo, hi = outside(elems)
        print(f"{title}: {len(elems)} boxes  {lo[0]:.1f}..{hi[0]:.1f}  {lo[1]:.1f}..{hi[1]:.1f}  {lo[2]:.1f}..{hi[2]:.1f}")
        if bad:
            print("  OUTSIDE", ", ".join(bad))
    sheet = contact_sheet()
    sheet.save(OUT / "sheet.png")
    row = row_of_three()
    row.save(OUT / "row.png")
    print(OUT / "sheet.png")
    print(OUT / "row.png")


if __name__ == "__main__":
    main()
