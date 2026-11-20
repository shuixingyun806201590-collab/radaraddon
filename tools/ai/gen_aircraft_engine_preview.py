"""1x1x1 engines drawn the way the bread arsenal draws.

A few cuboids, turns of 0 and ±45 only. The fan, seams and bolts are pixels on a
16 px/block sheet, the way the VLS head keeps 8 boxes and paints the panels.
Face light is Minecraft's: top 1, north/south 0.8, east/west 0.6, bottom 0.5.
Nothing is registered.
Run: python tools/ai/gen_aircraft_engine_preview.py
"""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs" / "ai" / "assets" / "aircraft_engine_20261120"
T22 = math.tan(math.radians(22.5))

NORMAL = {
    "east": (1, 0, 0), "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0),
    "south": (0, 0, 1), "north": (0, 0, -1),
}


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def put(px, x, y, c):
    if 0 <= x < 64 and 0 <= y < 64:
        px[x, y] = c + (255,)


def paint():
    """64x64 sheet. 16 texels is one block. Quiet fields, a 1px seam, a 1px lip."""
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()
    base, dark, light = hx("#b7c2c8"), hx("#8b979e"), hx("#d5dee3")
    for y in range(16):
        for x in range(16):
            put(px, x, y, base)
    for i in range(16):
        put(px, i, 0, light)
        put(px, 0, i, light)
        put(px, i, 15, dark)
        put(px, 15, i, dark)
        put(px, i, 8, dark)
        put(px, i, 9, light)
    # four bolts, two pixels each, not scattered noise
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        put(px, x, y, light)
        put(px, x + 1, y + 1, dark)

    # intake, painted once. eight pixel blades around a hub.
    hole, blade, hub = hx("#3e4850"), hx("#9aa6ae"), hx("#d0d7dc")
    for y in range(16):
        for x in range(16):
            put(px, 16 + x, y, hole)
    c = 8
    for i in range(8):
        ang = math.radians(i * 45 + 12)
        for r in range(2, 7):
            x = int(round(c + r * math.cos(ang)))
            y = int(round(c + r * math.sin(ang)))
            put(px, 16 + x, y, blade)
            put(px, 16 + x + int(math.cos(ang + 1.2)), y, dark)
    for y in range(6, 10):
        for x in range(6, 10):
            put(px, 16 + x, y, hub)
    for i in range(16):
        put(px, 16 + i, 0, light)
        put(px, 16, i, light)
        put(px, 16 + i, 15, dark)
        put(px, 31, i, dark)

    # hot nozzle face
    hot, hot_d = hx("#8a6454"), hx("#5c4036")
    for y in range(16):
        for x in range(16):
            put(px, 32 + x, y, (0, 0, 0, 0)[:3] if False else hot)
    for y in range(5, 11):
        for x in range(5, 11):
            put(px, 32 + x, y, hot_d)
    for i in range(16):
        put(px, 32 + i, 0, hx("#c4aa9a"))
        put(px, 32 + i, 15, hot_d)

    # olive case
    ol, ol_d, ol_l = hx("#6e7a4c"), hx("#4c5634"), hx("#96a472")
    for y in range(16):
        for x in range(16):
            put(px, x, 16 + y, ol)
    for i in range(16):
        put(px, i, 16, ol_l)
        put(px, 0, 16 + i, ol_l)
        put(px, i, 31, ol_d)
        put(px, 15, 16 + i, ol_d)
    return im


TEX = paint()


def element(a, b, uv, rot=None, tile=False):
    """uv is the tile origin. tile=True stretches that whole 16px tile across every face."""
    f = [float(min(a[i], b[i])) for i in range(3)]
    t = [float(max(a[i], b[i])) for i in range(3)]
    e = {"from": f, "to": t, "uv": uv, "tile": tile}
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
    if rot["axis"] == "z":
        x, y = x * c + y * s, -x * s + y * c
    return (x + ox, y + oy, z + oz)


def oct_tube(z0, z1, apothem, thick, uv):
    """Eight plates. Diagonals are the same plate turned ±45, inset so they don't share a face."""
    a = apothem
    h = round(a * T22 * 2) / 2
    hi = max(0.5, h - 0.15)
    out = [
        element((8 + a - thick, 8 - h, z0), (8 + a, 8 + h, z1), uv),
        element((8 - a, 8 - h, z0), (8 - a + thick, 8 + h, z1), uv),
        element((8 - h, 8 + a - thick, z0), (8 + h, 8 + a, z1), uv),
        element((8 - h, 8 - a, z0), (8 + h, 8 - a + thick, z1), uv),
    ]
    for ang, y0 in ((45, 8 + a - thick), (-45, 8 + a - thick), (45, 8 - a), (-45, 8 - a)):
        out.append(element((8 - hi, y0, z0), (8 + hi, y0 + thick, z1), uv, rot_z(ang)))
    return out


def turbofan(spin=0.0):
    shell = (0, 0)
    fan = (16, 0)
    hot = (32, 0)
    els = []
    els += oct_tube(2, 4, 7, 1.5, shell)
    els += oct_tube(4, 12, 6, 1.25, shell)
    els += oct_tube(12, 15, 5, 1.25, shell)
    # the fan is one plate. turning it turns the painted blades together.
    els.append(element((4, 4, 3.2), (12, 12, 4.0), fan, rot_z(spin) if spin else None, tile=True))
    els.append(element((6.2, 6.2, 13.4), (9.8, 9.8, 14.8), hot, tile=True))
    els.append(element((7, 13.2, 5), (9, 16, 11), shell))
    return els


def radial(spin=0.0):
    case = (0, 16)
    els = [element((4.5, 4.5, 7), (11.5, 11.5, 11), case)]
    for i in range(4):
        ang = i * 90.0
        els.append(element((7.1, 11.2, 8), (8.9, 14.4, 10), case, rot_z(ang) if ang else None))
        els.append(element((6.6, 13.8, 7.6), (9.4, 15.2, 10.4), case, rot_z(ang) if ang else None))
    # four planks. they stop short of the hub so they don't cut through each other.
    for i in range(4):
        ang = spin + i * 90.0
        els.append(element((7.2, 10.2, 4.6), (8.8, 14.6, 6.4), case, rot_z(ang) if ang % 360 else None))
    els.append(element((6.4, 6.4, 4.2), (9.6, 9.6, 6.6), case))
    return els


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def norm(v):
    m = math.sqrt(dot(v, v)) or 1.0
    return (v[0] / m, v[1] / m, v[2] / m)


def face_uv(face, f, t, origin, tile):
    """Map the face onto its 16px tile. Clamp later; never wrap."""
    ou, ov = origin
    if tile:
        return (ou, ov, ou + 16, ov + 16)
    x0, y0, z0 = f
    x1, y1, z1 = t
    if face in ("north", "south"):
        return (ou + x0, ov + (16 - y1), ou + x1, ov + (16 - y0))
    if face in ("east", "west"):
        return (ou + z0, ov + (16 - y1), ou + z1, ov + (16 - y0))
    return (ou + x0, ov + z0, ou + x1, ov + z1)


def face_corners(e, face):
    f, t = e["from"], e["to"]
    x0, y0, z0, x1, y1, z1 = *f, *t
    pts = {
        "east": [(x1, y0, z0), (x1, y0, z1), (x1, y1, z1), (x1, y1, z0)],
        "west": [(x0, y0, z1), (x0, y0, z0), (x0, y1, z0), (x0, y1, z1)],
        "up": [(x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1)],
        "down": [(x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0)],
        "south": [(x0, y0, z1), (x0, y1, z1), (x1, y1, z1), (x1, y0, z1)],
        "north": [(x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z0)],
    }[face]
    u0, v0, u1, v1 = face_uv(face, f, t, e["uv"], e.get("tile"))
    uvs = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
    world = [apply(p, e.get("rot")) for p in pts]
    n = NORMAL[face]
    if e.get("rot"):
        n = apply(n, {"angle": e["rot"]["angle"], "axis": e["rot"]["axis"], "origin": [0, 0, 0]})
    return world, uvs, norm(n)


def shade(n):
    up = 1.0 if n[1] >= 0 else 0.5
    return n[0] * n[0] * 0.6 + n[2] * n[2] * 0.8 + n[1] * n[1] * up


def sample(u, v):
    x = min(63, max(0, int(u)))
    y = min(63, max(0, int(v)))
    p = TEX.getpixel((x, y))
    return p[0], p[1], p[2]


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


def render(elements, view, size=400, scale=18.0, cube=False):
    img = Image.new("RGB", (size, size), hx("#1c2126"))
    pix = img.load()
    zbuf = [1e9] * (size * size)
    right, up, forward = camera(view)

    def project(p):
        d = (p[0] - 8, p[1] - 8, p[2] - 8)
        return dot(d, right), dot(d, up), dot(d, forward)

    def screen(p):
        x, y, z = project(p)
        return (size / 2 + x * scale, size / 2 - y * scale, z)

    pad = ImageDraw.Draw(img)
    floor = [screen((x, 0, z))[:2] for x, z in ((-6, -6), (22, -6), (22, 22), (-6, 22))]
    pad.polygon(floor, fill=hx("#3e464e"))
    cx, cy, _ = screen((8, 0.02, 8))
    if view in ("front", "rear"):
        ew, eh = 6.0 * scale, 1.3 * scale
    elif view == "side":
        ew, eh = 1.5 * scale, 6.0 * scale
    else:
        ew, eh = 7.4 * scale, 3.1 * scale
    pad.ellipse((cx - ew, cy - eh, cx + ew, cy + eh), fill=hx("#2a3138"))

    def draw(tri, uvs, k, bias):
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = tri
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
                    inv = w0 + w1 + w2
                    z = (w0 * z0 + w1 * z1 + w2 * z2) / inv + bias
                    i = sy * size + sx
                    if z < zbuf[i]:
                        zbuf[i] = z
                        u = (w0 * ua + w1 * ub + w2 * uc) / inv
                        v = (w0 * va + w1 * vb + w2 * vc) / inv
                        r, g, b = sample(u, v)
                        pix[sx, sy] = (min(255, int(r * k)), min(255, int(g * k)), min(255, int(b * k)))

    for e in elements:
        bias = -0.002 if e.get("rot") else 0.0
        for face in NORMAL:
            world, uvs, n = face_corners(e, face)
            k = shade(n)
            s = [screen(p) for p in world]
            draw((s[0], s[1], s[2]), (uvs[0], uvs[1], uvs[2]), k, bias)
            draw((s[0], s[2], s[3]), (uvs[0], uvs[2], uvs[3]), k, bias)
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
        ("A 涡扇", "壳体是方块。风扇画在贴图上。", turbofan, 22.5, 18.0),
        ("C 星型", "机匣一块。四片桨不穿到中心。", radial, 45.0, 11.0),
    )
    views = (("斜视", "three", False, True), ("转半格", "three", True, False), ("进气", "front", False, False),
             ("侧面", "side", False, False), ("喷口", "rear", False, False))
    cell, head, gap = 360, 62, 10
    out = Image.new("RGB", (gap + 5 * (cell + gap), gap + 2 * (head + cell + gap)), hx("#12161a"))
    dr = ImageDraw.Draw(out)
    for row, (title, blurb, builder, half, scale) in enumerate(rows):
        y = gap + row * (head + cell + gap)
        dr.text((gap, y), title, font=font, fill=hx("#e8eef2"))
        dr.text((gap + 160, y + 6), blurb, font=small, fill=hx("#9aa6b0"))
        for col, (label, view, spun, show) in enumerate(views):
            img = render(builder(half if spun else 0), view, size=cell, scale=scale, cube=show and row == 1)
            x = gap + col * (cell + gap)
            out.paste(img, (x, y + head - 18))
            dr.text((x + 8, y + head - 16), label, font=small, fill=hx("#c5d0d8"))
    return out


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    TEX.save(OUT / "sheet_texture.png")
    sheet().save(OUT / "sheet.png")
    render(turbofan(0), "three", size=640, scale=28).save(OUT / "row.png")
    print(OUT / "sheet.png")


if __name__ == "__main__":
    main()
