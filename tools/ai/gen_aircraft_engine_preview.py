"""1x1x1 aircraft engines in the autoloader's block style.

The carousel (crew_autoloader) does not draw a smooth disk. Its hub is one square plus the
same square turned 45 degrees, an octagon 9 px across. Its rim is straight sectors, one box
each. Textures are 16x16 with a four-tone ramp. This preview uses that, not a smooth mesh.

A one-block engine uses 8 sides. The carousel uses 16 because the disk is 3.5 blocks across;
16 sides on a single block reads as a circle. Blades stay boxes a renderer can turn.
Not registered. Decoration only.
Run: python tools/ai/gen_aircraft_engine_preview.py
"""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs" / "ai" / "assets" / "aircraft_engine_20261120"
T22 = math.tan(math.radians(22.5))

SHADE = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.6, "west": 0.6}
NORMAL = {
    "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0),
    "south": (0, 0, 1), "north": (0, 0, -1),
}


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def ramp(cols):
    """16x16, four tones: seam, dark, base, edge. Same idea as the autoloader sheets."""
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    seam, dark, base, edge = cols
    for y in range(16):
        for x in range(16):
            c = base
            if y % 4 == 1:
                c = dark
            if x % 5 == 0:
                c = tuple(min(255, v + 12) for v in base)
            px[x, y] = c + (255,)
    for i in range(16):
        px[i, 0] = edge + (255,)
        px[0, i] = edge + (255,)
        px[i, 15] = dark + (255,)
        px[15, i] = seam + (255,)
    px[0, 15] = seam + (255,)
    px[15, 0] = seam + (255,)
    px[15, 15] = seam + (255,)
    return im


TEXTURES = {
    "panel": ramp([(90, 96, 102), (150, 158, 164), (186, 192, 196), (214, 218, 220)]),
    "steel": ramp([(52, 56, 60), (92, 98, 104), (132, 138, 144), (178, 184, 190)]),
    "dark": ramp([(16, 18, 20), (28, 32, 36), (42, 46, 50), (70, 76, 82)]),
    "olive": ramp([(52, 58, 36), (82, 92, 56), (110, 122, 76), (146, 158, 104)]),
    "hot": ramp([(48, 32, 26), (92, 64, 48), (120, 84, 64), (150, 112, 90)]),
}


def uv_of(face, f, t):
    x0, y0, z0 = f
    x1, y1, z1 = t
    if face in ("north", "south"):
        a, b, c, d = x0, 16 - y1, x1, 16 - y0
    elif face in ("east", "west"):
        a, b, c, d = z0, 16 - y1, z1, 16 - y0
    else:
        a, b, c, d = x0, z0, x1, z1
    w, h = c - a, d - b
    a, b = a % 16, b % 16
    c, d = a + w, b + h
    if c > 16:
        a, c = 16 - w, 16
    if d > 16:
        b, d = 16 - h, 16
    return (a, b, c, d)


def element(a, b, mat, rot=None):
    f = [min(a[i], b[i]) for i in range(3)]
    t = [max(a[i], b[i]) for i in range(3)]
    e = {"from": f, "to": t, "mat": mat}
    if rot:
        e["rot"] = rot
    return e


def rot_z(angle, origin=(8, 8, 8)):
    return {"angle": angle, "axis": "z", "origin": list(origin)}


def apply(p, rot):
    if not rot or not rot["angle"]:
        return p
    ox, oy, oz = rot["origin"]
    x, y, z = p[0] - ox, p[1] - oy, p[2] - oz
    a = math.radians(rot["angle"])
    c, s = math.cos(a), math.sin(a)
    axis = rot["axis"]
    if axis == "x":
        y, z = y * c + z * s, -y * s + z * c
    elif axis == "y":
        x, z = x * c - z * s, x * s + z * c
    else:
        x, y = x * c + y * s, -x * s + y * c
    return (x + ox, y + oy, z + oz)


def oct_tube(z0, z1, apothem, thick, mat):
    """Eight straight plates. Diagonals are the same plate turned ±45, like the hub."""
    a = apothem
    h = round(a * T22 * 2) / 2
    out = [
        element((8 + a - thick, 8 - h, z0), (8 + a, 8 + h, z1), mat),
        element((8 - a, 8 - h, z0), (8 - a + thick, 8 + h, z1), mat),
        element((8 - h, 8 + a - thick, z0), (8 + h, 8 + a, z1), mat),
        element((8 - h, 8 - a, z0), (8 + h, 8 - a + thick, z1), mat),
    ]
    for ang, y0 in ((45, 8 + a - thick), (-45, 8 + a - thick), (45, 8 - a), (-45, 8 - a)):
        out.append(element((8 - h, y0, z0), (8 + h, y0 + thick, z1), mat, rot_z(ang)))
    return out


def oct_solid(z0, z1, half, mat):
    """Square plus the same square at 45 degrees. The autoloader hub is this."""
    s = half
    box = element((8 - s, 8 - s, z0), (8 + s, 8 + s, z1), mat)
    turned = element((8 - s, 8 - s, z0), (8 + s, 8 + s, z1), mat, rot_z(45))
    return [box, turned]


def blades(z0, z1, r0, r1, chord, mat, count, spin):
    """Chunky boxes. Cardinals stay on the grid; the rest are the same box turned."""
    out = []
    step = 360.0 / count
    h = chord / 2
    for i in range(count):
        ang = spin + i * step
        # build along +y, then turn about z by ang
        box = element((8 - h, 8 + r0, z0), (8 + h, 8 + r1, z1), mat, rot_z(ang) if ang % 360 else None)
        out.append(box)
    return out


def turbofan(spin=0.0):
    els = []
    els += oct_tube(2, 4, 7, 1.5, "steel")       # lip
    els += oct_tube(4, 12, 6, 1, "panel")         # straight barrel
    els += oct_tube(12, 15, 5, 1, "panel")        # one step smaller, not a smooth taper
    els += oct_solid(5, 6.5, 4.5, "dark")
    els += blades(4.2, 5.6, 2, 4.5, 2.5, "steel", 8, spin)
    els += oct_solid(3, 5.2, 1.5, "steel")
    els += oct_solid(13, 15, 2, "hot")
    els.append(element((7, 13, 5), (9, 16, 12), "steel"))
    return els


def radial(spin=0.0):
    els = []
    els += oct_solid(7, 11, 3.5, "olive")
    # eight cylinders, the same 45-degree steps as the hub
    for i in range(8):
        ang = i * 45.0
        els.append(element((7, 11, 7.5), (9, 14.5, 10), "steel", rot_z(ang) if ang else None))
        els.append(element((6.5, 13.5, 7), (9.5, 15.5, 10.5), "panel", rot_z(ang) if ang else None))
    # a ring of straight sectors in front of the cylinders, the carousel rim at engine size
    for i in range(8):
        ang = i * 45.0
        els.append(element((5.5, 13, 5.5), (10.5, 15, 7.5), "olive", rot_z(ang) if ang else None))
    els += blades(4, 7, 2, 13, 5, "dark", 4, spin)
    els += oct_solid(3.5, 6.5, 2, "dark")
    return els


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def norm(v):
    m = math.sqrt(dot(v, v)) or 1.0
    return (v[0] / m, v[1] / m, v[2] / m)


def shade_rgb(rgb, face, rot):
    n = NORMAL[face]
    if rot and rot["angle"]:
        n = apply(n, {"angle": rot["angle"], "axis": rot["axis"], "origin": [0, 0, 0]})
    ax = abs(n[0]), abs(n[1]), abs(n[2])
    if ax[1] >= ax[0] and ax[1] >= ax[2]:
        k = SHADE["up"] if n[1] >= 0 else SHADE["down"]
    elif ax[2] >= ax[0]:
        k = SHADE["north"]
    else:
        k = SHADE["east"]
    return tuple(max(0, min(255, int(c * k))) for c in rgb)


def face_corners(e, face):
    f, t = e["from"], e["to"]
    x0, y0, z0 = f
    x1, y1, z1 = t
    pts = {
        "east": [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)],
        "west": [(x0, y0, z1), (x0, y0, z0), (x0, y1, z0), (x0, y1, z1)],
        "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down": [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
        "south": [(x0, y0, z1), (x0, y1, z1), (x1, y1, z1), (x1, y0, z1)],
        "north": [(x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z0)],
    }[face]
    u0, v0, u1, v1 = uv_of(face, f, t)
    uvs = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
    rot = e.get("rot")
    return [apply(p, rot) for p in pts], uvs


def camera(view):
    if view == "front":
        eye = (0.0, 0.0, -1.0)
    elif view == "rear":
        eye = (0.0, 0.0, 1.0)
    elif view == "side":
        eye = (1.0, 0.02, 0.0)
    else:
        eye = norm((1.05, 0.72, -1.15))
    forward = norm(tuple(-c for c in eye))
    right = norm(cross(forward, (0.0, 1.0, 0.0)))
    up = cross(right, forward)
    return right, up, forward


def render(elements, view, size=400, scale=18.0, origin=(8, 8, 8), cube=False):
    img = Image.new("RGB", (size, size), hx("#1c2126"))
    pix = img.load()
    zbuf = [1e9] * (size * size)
    right, up, forward = camera(view)
    ox, oy, oz = origin

    def project(p):
        d = (p[0] - ox, p[1] - oy, p[2] - oz)
        return dot(d, right), dot(d, up), dot(d, forward)

    def draw(s, uvs, rgb, tex):
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = s
        (ua, va), (ub, vb), (uc, vc) = uvs
        area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if abs(area) < 1e-6:
            return
        if area > 0:
            x1, y1, z1, x2, y2, z2 = x2, y2, z2, x1, y1, z1
            ub, vb, uc, vc = uc, vc, ub, vb
        minx = max(0, int(math.floor(min(x0, x1, x2))))
        maxx = min(size - 1, int(math.ceil(max(x0, x1, x2))))
        miny = max(0, int(math.floor(min(y0, y1, y2))))
        maxy = min(size - 1, int(math.ceil(max(y0, y1, y2))))
        for sy in range(miny, maxy + 1):
            for sx in range(minx, maxx + 1):
                px, py = sx + 0.5, sy + 0.5
                w0 = (x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)
                w1 = (x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)
                w2 = (x0 - px) * (y1 - py) - (x1 - px) * (y0 - py)
                if w0 <= 0 and w1 <= 0 and w2 <= 0:
                    z = (w0 * z0 + w1 * z1 + w2 * z2) / (w0 + w1 + w2)
                    i = sy * size + sx
                    if z < zbuf[i]:
                        inv = w0 + w1 + w2
                        u = (w0 * ua + w1 * ub + w2 * uc) / inv
                        v = (w0 * va + w1 * vb + w2 * vc) / inv
                        tex_px = tex.getpixel((int(u) % 16, int(v) % 16))
                        zbuf[i] = z
                        pix[sx, sy] = tuple(max(0, min(255, int(tex_px[k] * rgb[k] / 255))) for k in range(3))

    def screen(p):
        x, y, z = project(p)
        return (size / 2 + x * scale, size / 2 - y * scale, z)

    for e in elements:
        tex = TEXTURES[e["mat"]]
        for face in NORMAL:
            world, uvs = face_corners(e, face)
            # shade stored as 0..255 multiplier in a fake rgb
            k = shade_rgb((255, 255, 255), face, e.get("rot"))
            s = [screen(p) for p in world]
            draw((s[0], s[1], s[2]), (uvs[0], uvs[1], uvs[2]), k, tex)
            draw((s[0], s[2], s[3]), (uvs[0], uvs[2], uvs[3]), k, tex)
    if cube:
        dr = ImageDraw.Draw(img)
        verts = [(x, y, z) for x in (0, 16) for y in (0, 16) for z in (0, 16)]
        sv = [screen(v) for v in verts]
        for i, j in ((0, 1), (2, 3), (4, 5), (6, 7), (0, 2), (1, 3), (4, 6), (5, 7), (0, 4), (1, 5), (2, 6), (3, 7)):
            dr.line([sv[i][:2], sv[j][:2]], fill=hx("#3c4654"))
    return img


def sheet():
    font = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 26)
    small = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 18)
    rows = (
        ("A 涡扇", "八边直板，16 像素贴图。转 22.5°。", turbofan, 22.5, 18.0),
        ("C 星型", "方柱加 45°，外圈直轨。四片宽桨。", radial, 45.0, 11.0),
    )
    views = (("斜视", "three", False, True), ("转半格", "three", True, False), ("进气", "front", False, False),
             ("侧面", "side", False, False), ("喷口", "rear", False, False))
    cell, head, gap = 360, 62, 10
    out = Image.new("RGB", (gap + 5 * (cell + gap), gap + 2 * (head + cell + gap)), hx("#12161a"))
    dr = ImageDraw.Draw(out)
    for row, (title, blurb, builder, half, scale) in enumerate(rows):
        y = gap + row * (head + cell + gap)
        dr.text((gap, y), title, font=font, fill=hx("#e8eef2"))
        dr.text((gap + 140, y + 6), blurb, font=small, fill=hx("#9aa6b0"))
        for col, (label, view, spun, cube) in enumerate(views):
            img = render(builder(half if spun else 0), view, size=cell, scale=scale, cube=cube and row == 1)
            x = gap + col * (cell + gap)
            out.paste(img, (x, y + head - 18))
            dr.text((x + 8, y + head - 16), label, font=small, fill=hx("#c5d0d8"))
    return out


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    sheet().save(OUT / "sheet.png")
    # one engine, the pixel nacelle, so the old smooth row is not what gets reviewed
    render(turbofan(0), "three", size=640, scale=28).save(OUT / "row.png")
    print(OUT / "sheet.png")


if __name__ == "__main__":
    main()
