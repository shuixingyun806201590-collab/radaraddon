"""1x1x1 aircraft engines, revision after the review on PR 16.

The fan and the propeller have to spin, and a radial has 9 cylinders. A static block
model cannot do either (its element rotation is only ±22.5 and ±45, which the first
pass also understated by omitting ±22.5). This preview is the mesh a block-entity
renderer would draw and spin, the same split as the turret cradle: the cowl can be a
block model later, the rotor is posed in code. Nothing here is registered.

Silhouettes only. No texture pass. Fighter nozzle and turboprop wait.
Run: python tools/ai/gen_aircraft_engine_preview.py
"""
from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs" / "ai" / "assets" / "aircraft_engine_20261120"

TAU = math.tau


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def add(a, b):
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def mul(a, s):
    return (a[0] * s, a[1] * s, a[2] * s)


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def norm(v):
    m = math.sqrt(dot(v, v)) or 1.0
    return (v[0] / m, v[1] / m, v[2] / m)


def shade(normal, rgb):
    ax, ay, az = abs(normal[0]), abs(normal[1]), abs(normal[2])
    if ay >= ax and ay >= az:
        k = 1.0 if normal[1] >= 0 else 0.5
    elif az >= ax:
        k = 0.8
    else:
        k = 0.6
    return tuple(max(0, min(255, int(c * k))) for c in rgb)


def frame(axis):
    axis = norm(axis)
    helper = (0.0, 0.0, 1.0) if abs(axis[2]) < 0.85 else (0.0, 1.0, 0.0)
    u = norm(cross(axis, helper))
    v = cross(axis, u)
    return axis, u, v


def ring_point(center, u, v, radius, angle):
    return add(center, add(mul(u, radius * math.cos(angle)), mul(v, radius * math.sin(angle))))


class Mesh:
    def __init__(self):
        self.tris = []  # (p0, p1, p2, rgb) outward-ish; blades are double-sided

    def tri(self, a, b, c, rgb):
        self.tris.append((a, b, c, rgb))

    def quad(self, a, b, c, d, rgb):
        self.tri(a, b, c, rgb)
        self.tri(a, c, d, rgb)

    def quad_both(self, a, b, c, d, rgb):
        self.quad(a, b, c, d, rgb)
        self.quad(a, d, c, b, rgb)

    def frustum(self, z0, z1, r0, r1, rgb, n=28, cx=8.0, cy=8.0):
        for i in range(n):
            a0 = TAU * i / n
            a1 = TAU * (i + 1) / n
            p00 = (cx + r0 * math.cos(a0), cy + r0 * math.sin(a0), z0)
            p01 = (cx + r0 * math.cos(a1), cy + r0 * math.sin(a1), z0)
            p11 = (cx + r1 * math.cos(a1), cy + r1 * math.sin(a1), z1)
            p10 = (cx + r1 * math.cos(a0), cy + r1 * math.sin(a0), z1)
            # p00 -> p01 -> p11 -> p10 points outward (the other way lit the underside as a top face)
            self.quad(p00, p01, p11, p10, rgb)

    def annulus(self, z, r_in, r_out, rgb, n=28, cx=8.0, cy=8.0, normal_z=1.0):
        for i in range(n):
            a0 = TAU * i / n
            a1 = TAU * (i + 1) / n
            p0 = (cx + r_in * math.cos(a0), cy + r_in * math.sin(a0), z)
            p1 = (cx + r_out * math.cos(a0), cy + r_out * math.sin(a0), z)
            p2 = (cx + r_out * math.cos(a1), cy + r_out * math.sin(a1), z)
            p3 = (cx + r_in * math.cos(a1), cy + r_in * math.sin(a1), z)
            if normal_z >= 0:
                self.quad(p0, p1, p2, p3, rgb)
            else:
                self.quad(p0, p3, p2, p1, rgb)

    def tube(self, a, b, radius, rgb, n=8):
        axis, u, v = frame(sub(b, a))
        ra, rb = [], []
        for i in range(n):
            t = TAU * i / n
            ra.append(ring_point(a, u, v, radius, t))
            rb.append(ring_point(b, u, v, radius, t))
        for i in range(n):
            j = (i + 1) % n
            self.quad(ra[i], ra[j], rb[j], rb[i], rgb)

    def disk(self, center, axis, radius, rgb, n=10, thickness=0.16):
        axis, u, v = frame(axis)
        half = mul(axis, thickness / 2)
        c0, c1 = sub(center, half), add(center, half)
        r0 = [ring_point(c0, u, v, radius, TAU * i / n) for i in range(n)]
        r1 = [ring_point(c1, u, v, radius, TAU * i / n) for i in range(n)]
        for i in range(n):
            j = (i + 1) % n
            self.quad(r0[i], r0[j], r1[j], r1[i], rgb)

    def box(self, a, b, rgb):
        x0, y0, z0 = a
        x1, y1, z1 = b
        p = [
            (x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
            (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1),
        ]
        self.quad(p[0], p[1], p[2], p[3], rgb)
        self.quad(p[5], p[4], p[7], p[6], rgb)
        self.quad(p[4], p[0], p[3], p[7], rgb)
        self.quad(p[1], p[5], p[6], p[2], rgb)
        self.quad(p[3], p[2], p[6], p[7], rgb)
        self.quad(p[4], p[5], p[1], p[0], rgb)


def spin_z(p, deg, origin=(8.0, 8.0, 8.0)):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    x, y = p[0] - origin[0], p[1] - origin[1]
    return (origin[0] + x * c - y * s, origin[1] + x * s + y * c, p[2])


def turbofan(spin=0.0):
    """Straight barrel, lip at the front, a slow taper only at the tail. Blades overlap."""
    cowl, lip, dark, steel, hot = (hx(c) for c in ("#d7dde2", "#9aa3ab", "#1a1e22", "#c4ccd3", "#6a5146"))
    shell, rotor = Mesh(), Mesh()
    shell.frustum(2.8, 3.8, 6.25, 5.7, lip)
    shell.annulus(2.8, 4.9, 6.25, lip, normal_z=-1)
    shell.frustum(3.8, 10.8, 5.7, 5.7, cowl)
    shell.frustum(10.8, 13.4, 5.7, 4.85, cowl)
    shell.frustum(13.4, 14.8, 4.85, 4.45, cowl)
    shell.annulus(14.8, 2.5, 4.45, lip, normal_z=1)
    shell.annulus(5.0, 1.6, 4.85, dark, normal_z=-1)
    shell.frustum(13.6, 14.7, 1.35, 1.85, hot)
    shell.box((7.55, 13.55, 4.8), (8.45, 15.9, 11.4), lip)
    # 18 wide blades, 20 degrees apart, about 32 degrees of chord, so they overlap
    blades = 18
    for i in range(blades):
        ang = math.radians(spin + i * (360.0 / blades))
        step = math.radians(20.0)
        chord = math.radians(32.0)

        def polar(r, a, z):
            return (8 + r * math.cos(a), 8 + r * math.sin(a), z)

        root_le = polar(1.55, ang, 4.55)
        root_te = polar(1.55, ang + chord * 0.55, 5.35)
        tip_le = polar(4.85, ang + step * 0.15, 4.35)
        tip_te = polar(4.85, ang + chord, 5.25)
        rotor.quad_both(root_le, tip_le, tip_te, root_te, steel)
    rotor.frustum(3.5, 5.2, 1.45, 0.55, steel, n=16)
    return shell, rotor


def radial(spin=0.0):
    """A short disk, not a tube. Nine finned cylinders, three wide pitched blades."""
    case, fin, head, prop, hub = (hx(c) for c in ("#3e4a32", "#d2d8de", "#6d767e", "#2c3136", "#1b1f23"))
    shell, rotor = Mesh(), Mesh()
    shell.frustum(7.4, 10.6, 3.15, 3.15, case, n=20)
    shell.frustum(6.6, 7.4, 3.45, 3.15, case, n=20)
    shell.annulus(6.6, 0.0, 3.45, case, n=20, normal_z=-1)
    shell.annulus(10.6, 0.0, 3.15, case, n=20, normal_z=1)
    # a short ring ahead of the cylinders, and a reduction-gear nose, so the front is not an empty disk
    shell.frustum(6.15, 7.15, 7.2, 6.85, case, n=28)
    shell.annulus(6.15, 5.4, 7.2, case, n=28, normal_z=-1)
    for i in range(9):
        ang = math.radians(i * 40.0 - 90.0)
        d = (math.cos(ang), math.sin(ang), 0.0)
        root = (8 + 2.5 * d[0], 8 + 2.5 * d[1], 8.7)
        tip = (8 + 6.15 * d[0], 8 + 6.15 * d[1], 8.7)
        shell.tube(root, tip, 0.72, fin, n=8)
        for t in (0.25, 0.42, 0.58, 0.74):
            c = add(root, mul(sub(tip, root), t))
            shell.disk(c, d, 1.05, fin, n=8, thickness=0.18)
        shell.tube(tip, add(tip, mul(d, 0.7)), 0.95, head, n=8)
    # three blades, chord about 2.6 at the root. Pitch so the face is visible edge-on to the axis.
    for i in range(3):
        ang = math.radians(spin + i * 120.0)
        radial_d = (math.cos(ang), math.sin(ang), 0.0)
        tangent = (-math.sin(ang), math.cos(ang), 0.0)
        pitch = math.radians(34.0)
        chord = (tangent[0] * math.sin(pitch), tangent[1] * math.sin(pitch), math.cos(pitch))

        def corner(r, along, zbase):
            return (
                8 + radial_d[0] * r + chord[0] * along,
                8 + radial_d[1] * r + chord[1] * along,
                zbase + chord[2] * along,
            )

        # tips at 16.5: about 2.4x the cylinder-head diameter, so the prop leaves the block
        rotor.quad_both(corner(1.7, -1.15, 5.15), corner(16.5, -0.55, 4.85), corner(16.5, 0.55, 4.85), corner(1.7, 1.15, 5.15), prop)
    rotor.frustum(3.7, 5.0, 0.35, 1.35, hub, n=16)
    rotor.frustum(5.0, 6.5, 1.35, 1.85, hub, n=16)
    return shell, rotor


def camera(view):
    if view == "front":
        eye = (0.0, 0.0, -1.0)
    elif view == "rear":
        eye = (0.0, 0.0, 1.0)
    elif view == "side":
        eye = (1.0, 0.05, 0.0)
    else:
        eye = norm((1.15, 0.78, -1.2))
    forward = norm(tuple(-c for c in eye))
    right = norm(cross(forward, (0.0, 1.0, 0.0)))
    up = cross(right, forward)
    return right, up, forward


def render(parts, view, size=420, scale=20.0, origin=(8.0, 8.0, 8.0), show_cube=False):
    img = Image.new("RGB", (size, size), hx("#1c2126"))
    pix = img.load()
    zbuf = [1e9] * (size * size)
    right, up, forward = camera(view)
    ox, oy, oz = origin

    def project(p):
        d = (p[0] - ox, p[1] - oy, p[2] - oz)
        return dot(d, right), dot(d, up), dot(d, forward)

    def draw_tri(q, rgb):
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = q
        area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if abs(area) < 1e-6:
            return
        if area > 0:
            x1, y1, z1, x2, y2, z2 = x2, y2, z2, x1, y1, z1
            area = -area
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
                        zbuf[i] = z
                        pix[sx, sy] = rgb

    def to_screen(p):
        x, y, z = project(p)
        return (size / 2 + x * scale, size / 2 - y * scale, z)

    for mesh in parts:
        for a, b, c, rgb in mesh.tris:
            n = cross(sub(b, a), sub(c, a))
            if dot(n, n) < 1e-8:
                continue
            col = shade(norm(n), rgb)
            s0, s1, s2 = to_screen(a), to_screen(b), to_screen(c)
            draw_tri((s0, s1, s2), col)
    if show_cube:
        draw = ImageDraw.Draw(img)
        verts = [(x, y, z) for x in (0, 16) for y in (0, 16) for z in (0, 16)]
        # x + 2*y + 4*z
        sv = [to_screen(v) for v in verts]
        for i, j in ((0, 1), (2, 3), (4, 5), (6, 7), (0, 2), (1, 3), (4, 6), (5, 7), (0, 4), (1, 5), (2, 6), (3, 7)):
            draw.line([sv[i][:2], sv[j][:2]], fill=hx("#3c4654"))
    return img


def bounds(parts):
    pts = [p for mesh in parts for tri in mesh.tris for p in tri[:3]]
    xs, ys, zs = zip(*pts)
    return (min(xs), min(ys), min(zs)), (max(xs), max(ys), max(zs))


def sheet():
    font = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 26)
    small = ImageFont.truetype(r"C:\Windows\Fonts\msyh.ttc", 18)
    engines = (
        ("A 涡扇", "前段直筒，尾段慢收。转半个叶片。", turbofan, 10.0, 18.5),
        ("C 星型", "桨大约是发动机的 2.4 倍，画出格子。转半个桨叶。", radial, 60.0, 8.6),
    )
    views = (("斜视", "three", False, True), ("转半格", "three", True, False), ("进气", "front", False, False), ("侧面", "side", False, False), ("喷口", "rear", False, False))
    cell = 380
    head = 64
    gap = 10
    w = gap + len(views) * (cell + gap)
    h = gap + len(engines) * (head + cell + gap)
    out = Image.new("RGB", (w, h), hx("#12161a"))
    draw = ImageDraw.Draw(out)
    for row, (title, blurb, builder, half, scale) in enumerate(engines):
        y = gap + row * (head + cell + gap)
        draw.text((gap, y), title, font=font, fill=hx("#e8eef2"))
        draw.text((gap + 150, y + 6), blurb, font=small, fill=hx("#9aa6b0"))
        for col, (label, view, spun, cube) in enumerate(views):
            shell, rotor = builder(half if spun else 0.0)
            img = render((shell, rotor), view, size=cell, scale=scale, show_cube=cube and row == 1)
            x = gap + col * (cell + gap)
            out.paste(img, (x, y + head - 20))
            draw.text((x + 10, y + head - 18), label, font=small, fill=hx("#c5d0d8"))
    return out


def row_of_three():
    img = Image.new("RGB", (980, 420), hx("#1c2126"))
    pix = img.load()
    zbuf = [1e9] * (980 * 420)
    # more from the front than the corner, so the gap between nacelles stays visible
    eye = norm((0.45, 0.62, -1.0))
    forward = norm(tuple(-c for c in eye))
    right = norm(cross(forward, (0.0, 1.0, 0.0)))
    up = cross(right, forward)
    size = (980, 420)
    scale = 15.0
    ox, oy, oz = 24.0, 8.0, 8.0

    def project(p):
        d = (p[0] - ox, p[1] - oy, p[2] - oz)
        return dot(d, right), dot(d, up), dot(d, forward)

    def draw_tri(q, rgb):
        (x0, y0, z0), (x1, y1, z1), (x2, y2, z2) = q
        area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if abs(area) < 1e-6:
            return
        if area > 0:
            x1, y1, z1, x2, y2, z2 = x2, y2, z2, x1, y1, z1
        minx = max(0, int(math.floor(min(x0, x1, x2))))
        maxx = min(size[0] - 1, int(math.ceil(max(x0, x1, x2))))
        miny = max(0, int(math.floor(min(y0, y1, y2))))
        maxy = min(size[1] - 1, int(math.ceil(max(y0, y1, y2))))
        for sy in range(miny, maxy + 1):
            for sx in range(minx, maxx + 1):
                px, py = sx + 0.5, sy + 0.5
                w0 = (x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)
                w1 = (x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)
                w2 = (x0 - px) * (y1 - py) - (x1 - px) * (y0 - py)
                if w0 <= 0 and w1 <= 0 and w2 <= 0:
                    z = (w0 * z0 + w1 * z1 + w2 * z2) / (w0 + w1 + w2)
                    i = sy * size[0] + sx
                    if z < zbuf[i]:
                        zbuf[i] = z
                        pix[sx, sy] = rgb

    def to_screen(p):
        x, y, z = project(p)
        return (size[0] / 2 + x * scale, size[1] / 2 - y * scale + 8, z)

    for n in range(3):
        shell, rotor = turbofan(n * 7.0)
        for mesh in (shell, rotor):
            for a, b, c, rgb in mesh.tris:
                normal = cross(sub(b, a), sub(c, a))
                if dot(normal, normal) < 1e-8:
                    continue
                col = shade(norm(normal), rgb)
                pts = []
                for p in (a, b, c):
                    q = (p[0] + 16 * n, p[1], p[2])
                    pts.append(to_screen(q))
                draw_tri(tuple(pts), col)
    return img


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for name, builder in (("turbofan", turbofan), ("radial", radial)):
        lo, hi = bounds(builder())
        print(f"{name}: {lo[0]:.1f}..{hi[0]:.1f}  {lo[1]:.1f}..{hi[1]:.1f}  {lo[2]:.1f}..{hi[2]:.1f}")
    sheet().save(OUT / "sheet.png")
    row_of_three().save(OUT / "row.png")
    print(OUT / "sheet.png")


if __name__ == "__main__":
    main()
