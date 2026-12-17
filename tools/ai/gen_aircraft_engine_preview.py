"""Redo. Bread arsenal method: few boxes, the picture is the texture.

The VLS head is a box and a rim; panels and fasteners are pixels. This engine is
the same. The fan is one plate with a painted face, corners transparent so the
plate reads as an octagon. Face light is Minecraft's (top 1, N/S 0.8, E/W 0.6,
bottom 0.5). Nothing is registered.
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


def paint():
    im = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    px = im.load()
    base = hx("#c5ced4")
    for y in range(16):
        for x in range(16):
            px[x, y] = base + (255,)

    # fan tile at (16, 0): octagon, dark hole, eight solid blades, hub
    hole, blade, hub, rim = hx("#2c343c"), hx("#d5dde2"), hx("#f2f5f7"), hx("#9aa6ae")
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            if abs(dx) > 7.6 or abs(dy) > 7.6 or abs(dx) + abs(dy) > 11.2:
                continue
            r = math.hypot(dx, dy)
            ang = math.degrees(math.atan2(dy, dx)) % 45
            if r < 2.2:
                c = hub
            elif r > 6.2:
                c = rim
            elif ang < 14 or ang > 38:
                c = blade
            else:
                c = hole
            px[16 + x, y] = c + (255,)

    # nozzle tile at (32, 0)
    hot, hot_d = hx("#a07868"), hx("#5c4338")
    for y in range(16):
        for x in range(16):
            dx, dy = abs(x - 7.5), abs(y - 7.5)
            if dx > 7.6 or dy > 7.6 or dx + dy > 11.2:
                continue
            px[32 + x, y] = (hot if dx + dy < 6 else hot_d) + (255,)

    # olive case at (0, 16)
    ol, ol_l, ol_d = hx("#7d8a58"), hx("#a3b07a"), hx("#556238")
    for y in range(1, 15):
        for x in range(1, 15):
            px[x, 16 + y] = ol + (255,)
    for i in range(16):
        px[i, 16] = ol_l + (255,)
        px[0, 16 + i] = ol_l + (255,)
        px[i, 31] = ol_d + (255,)
        px[15, 16 + i] = ol_d + (255,)
    return im


TEX = paint()


def element(a, b, origin, rot=None, tile=False, faces=None):
    f = [float(min(a[i], b[i])) for i in range(3)]
    t = [float(max(a[i], b[i])) for i in range(3)]
    return {"from": f, "to": t, "uv": origin, "rot": rot, "tile": tile, "faces": faces}


def rot_z(angle):
    return {"angle": angle, "axis": "z", "origin": [8, 8, 8]}


def apply(p, rot):
    if not rot or not rot["angle"]:
        return tuple(p)
    ox, oy, oz = rot["origin"]
    x, y, z = p[0] - ox, p[1] - oy, p[2] - oz
    a = math.radians(rot["angle"])
    c, s = math.cos(a), math.sin(a)
    x, y = x * c + y * s, -x * s + y * c
    return (x + ox, y + oy, z + oz)


def oct_tube(z0, z1, apothem, thick, uv):
    a, h = apothem, round(apothem * T22 * 2) / 2
    hi = max(0.5, h - 0.2)
    out = [
        element((8 + a - thick, 8 - h, z0), (8 + a, 8 + h, z1), uv),
        element((8 - a, 8 - h, z0), (8 - a + thick, 8 + h, z1), uv),
        element((8 - h, 8 + a - thick, z0), (8 + h, 8 + a, z1), uv),
        element((8 - h, 8 - a, z0), (8 + h, 8 - a + thick, z1), uv),
    ]
    for ang, y0 in ((45, 8 + a - thick), (-45, 8 + a - thick), (45, 8 - a), (-45, 8 - a)):
        out.append(element((8 - hi, y0, z0), (8 + hi, y0 + thick, z1), uv, rot_z(ang)))
    return out


def fan_plate(z, spin, uv):
    """Only the front faces. A square and the same square at 45, so the cap is an octagon."""
    plate = (3.2, 3.2, z, 12.8, 12.8, z + 0.4)
    faces = ("north",)
    a = element(plate[:3], plate[3:], uv, rot_z(spin) if spin else None, tile=True, faces=faces)
    b = element(plate[:3], plate[3:], uv, rot_z(spin + 45), tile=True, faces=faces)
    return [a, b]


def turbofan(spin=0.0):
    shell, fan, hot = (0, 0), (16, 0), (32, 0)
    els = []
    els += oct_tube(1.6, 3.4, 7.1, 1.6, shell)
    els += oct_tube(3.2, 12.2, 6.2, 1.3, shell)
    els += oct_tube(12.0, 15.2, 5.0, 1.3, shell)
    els += fan_plate(3.5, spin, fan)
    els += fan_plate(14.2, 0, hot)
    els.append(element((7.2, 13.4, 5.5), (8.8, 16, 10.5), shell))
    return els


def radial(spin=0.0):
    case = (0, 16)
    els = []
    els += oct_tube(7.2, 10.6, 3.6, 1.2, case)
    for i in range(8):
        ang = i * 45.0
        els.append(element((7.2, 11.0, 7.8), (8.8, 14.2, 9.6), case, rot_z(ang) if ang else None))
    for i in range(2):
        ang = spin + i * 180.0
        els.append(element((7.3, 9.4, 5.2), (8.7, 15.2, 6.6), case, rot_z(ang) if ang else None))
    els.append(element((6.6, 6.6, 5.4), (9.4, 9.4, 7.4), case))
    return els


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def norm(v):
    m = math.sqrt(max(1e-12, dot(v, v)))
    return (v[0] / m, v[1] / m, v[2] / m)


def face_uv(face, f, t, origin, tile):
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


def corners(e, face):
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
    u0, v0, u1, v1 = face_uv(face, f, t, e["uv"], e["tile"])
    uvs = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
    world = [apply(p, e["rot"]) for p in pts]
    n = apply(NORMAL[face], {"angle": e["rot"]["angle"], "axis": "z", "origin": [0, 0, 0]} if e["rot"] else None)
    return world, uvs, norm(n)


def shade(n):
    up = 1.0 if n[1] >= 0 else 0.5
    return n[0] * n[0] * 0.6 + n[2] * n[2] * 0.8 + n[1] * n[1] * up


def camera(view):
    eye = {"front": (0, 0, -1), "rear": (0, 0, 1), "side": (1, 0.02, 0)}.get(view, norm((1.05, 0.72, -1.15)))
    forward = norm(tuple(-c for c in eye))
    right = norm(cross(forward, (0, 1, 0)))
    up = cross(right, forward)
    return right, up, forward


def render(elements, view, size=420, scale=18.0, cube=False):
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
    pad.polygon([screen((x, 0, z))[:2] for x, z in ((-6, -6), (22, -6), (22, 22), (-6, 22))], fill=hx("#3e464e"))
    cx, cy, _ = screen((8, 0.02, 8))
    if view in ("front", "rear"):
        ew, eh = 6.2 * scale, 1.4 * scale
    elif view == "side":
        ew, eh = 6.2 * scale, 1.2 * scale
    else:
        ew, eh = 7.2 * scale, 3.0 * scale
    pad.ellipse((cx - ew, cy - eh, cx + ew, cy + eh), fill=hx("#2c333a"))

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
                qx, qy = sx + 0.5, sy + 0.5
                w0 = (x1 - qx) * (y2 - qy) - (x2 - qx) * (y1 - qy)
                w1 = (x2 - qx) * (y0 - qy) - (x0 - qx) * (y2 - qy)
                w2 = (x0 - qx) * (y1 - qy) - (x1 - qx) * (y0 - qy)
                if w0 <= 0 and w1 <= 0 and w2 <= 0:
                    inv = w0 + w1 + w2
                    z = (w0 * z0 + w1 * z1 + w2 * z2) / inv + bias
                    i = sy * size + sx
                    if z >= zbuf[i]:
                        continue
                    u = (w0 * ua + w1 * ub + w2 * uc) / inv
                    v = (w0 * va + w1 * vb + w2 * vc) / inv
                    tx, ty = min(63, max(0, int(u))), min(63, max(0, int(v)))
                    r, g, b, a = TEX.getpixel((tx, ty))
                    if a < 128:
                        continue
                    zbuf[i] = z
                    pix[sx, sy] = (min(255, int(r * k)), min(255, int(g * k)), min(255, int(b * k)))

    for e in elements:
        faces = e["faces"] or NORMAL
        bias = -0.01 if e["rot"] else 0.0
        for face in faces:
            world, uvs, n = corners(e, face)
            s = [screen(p) for p in world]
            draw((s[0], s[1], s[2]), (uvs[0], uvs[1], uvs[2]), shade(n), bias)
            draw((s[0], s[2], s[3]), (uvs[0], uvs[2], uvs[3]), shade(n), bias)
    if cube:
        dr = ImageDraw.Draw(img)
        verts = [(x, y, z) for x in (0, 16) for y in (0, 16) for z in (0, 16)]
        sv = [screen(p) for p in verts]
        for i, j in ((0, 1), (2, 3), (4, 5), (6, 7), (0, 2), (1, 3), (4, 6), (5, 7), (0, 4), (1, 5), (2, 6), (3, 7)):
            dr.line([sv[i][:2], sv[j][:2]], fill=hx("#3c4654"))
    return img


def sheet():
    font = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 26)
    small = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 18)
    rows = (
        ("A 涡扇", "八棱壳体。风扇是一张贴图。", turbofan, 22.5, 18.0),
        ("C 星型", "短机匣，八个气缸，两片桨。", radial, 45.0, 12.0),
    )
    views = (("斜视", "three", False, True), ("转半格", "three", True, False), ("进气", "front", False, False),
             ("侧面", "side", False, False), ("喷口", "rear", False, False))
    cell, head, gap = 360, 58, 10
    out = Image.new("RGB", (gap + 5 * (cell + gap), gap + 2 * (head + cell + gap)), hx("#12161a"))
    dr = ImageDraw.Draw(out)
    for row, (title, blurb, builder, half, scale) in enumerate(rows):
        y = gap + row * (head + cell + gap)
        dr.text((gap, y), title, font=font, fill=hx("#e8eef2"))
        dr.text((gap + 150, y + 6), blurb, font=small, fill=hx("#9aa6b0"))
        for col, (label, view, spun, show) in enumerate(views):
            img = render(builder(half if spun else 0.0), view, size=cell, scale=scale, cube=show and row == 1)
            x = gap + col * (cell + gap)
            out.paste(img, (x, y + head - 16))
            dr.text((x + 8, y + head - 14), label, font=small, fill=hx("#c5d0d8"))
    return out


def main():
    global TEX
    TEX = paint()
    OUT.mkdir(parents=True, exist_ok=True)
    big = TEX.resize((512, 512), Image.NEAREST)
    big.save(OUT / "sheet_texture.png")
    sheet().save(OUT / "sheet.png")
    render(turbofan(0), "front", size=640, scale=28).save(OUT / "row.png")
    print(OUT / "sheet.png")


if __name__ == "__main__":
    main()
