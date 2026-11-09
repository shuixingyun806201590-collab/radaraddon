#!/usr/bin/env python3
"""Offline preview of a SamModels model (same transform order as SamNode.draw: translate(pivot + p), rotZ, rotY, rotX, scale,
translate(-pivot)) at a clip time, rasterised with a z-buffer and nearest-texel lookup, with simple lambert shading. Orthographic
views: side (from +X), front (from -Z) and three-quarter. Usage: python tools/ai/preview_sam_model.py <model id> <seconds> <out.png>"""
import json, math, pathlib, sys
import numpy as np
from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[2]


def sample(track, t, fallback):
    if not track:
        return [fallback] * 3
    if t <= track[0][0]:
        return track[0][1:4]
    for i in range(1, len(track)):
        if t <= track[i][0]:
            a, b = track[i - 1], track[i]
            f = (t - a[0]) / max(1e-5, b[0] - a[0])
            return [a[j] + (b[j] - a[j]) * f for j in (1, 2, 3)]
    return track[-1][1:4]


def rot(axis, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    m = np.eye(4)
    if axis == "x": m[1:3, 1:3] = [[c, -s], [s, c]]
    if axis == "y": m[0, 0], m[0, 2], m[2, 0], m[2, 2] = c, s, -s, c
    if axis == "z": m[0:2, 0:2] = [[c, -s], [s, c]]
    return m


def trans(x, y, z):
    m = np.eye(4); m[0:3, 3] = [x, y, z]; return m


def collect(node, M, t, out):
    tr = node["launch"]
    p = sample(tr["p"], t, 0); r = sample(tr["r"], t, 0); s = sample(tr["s"], t, 1)
    pv, rv = node["p"], node["r"]
    L = trans(pv[0] + p[0], pv[1] + p[1], pv[2] + p[2]) @ rot("z", rv[2] + r[2]) @ rot("y", rv[1] + r[1]) @ rot("x", rv[0] + r[0])
    L = L @ np.diag([s[0], s[1], s[2], 1]) @ trans(-pv[0], -pv[1], -pv[2])
    W = M @ L
    for q in node["q"]:
        v = [W @ np.array([q[i], q[i + 1], q[i + 2], 1.0]) for i in range(0, 32, 8)]
        uv = [(q[i + 3], q[i + 4]) for i in range(0, 32, 8)]
        out.append((v, uv))
    for c in node["children"]:
        collect(c, W, t, out)


def render(quads, tex, view, size=360, scale=120):
    img = np.full((size, size, 3), 236, np.uint8)
    zb = np.full((size, size), -1e9)
    T = np.array(tex.convert("RGBA"))
    th, tw = T.shape[:2]
    light = np.array([0.4, 0.8, 0.45]); light /= np.linalg.norm(light)
    for v, uv in quads:
        P = [view @ x for x in v]
        for tri in ((0, 1, 2), (0, 2, 3)):
            a, b, c = (P[i][:3] for i in tri)
            n = np.cross(b - a, c - a)
            if np.linalg.norm(n) < 1e-9: continue
            shade = 0.55 + 0.45 * abs(np.dot(n / np.linalg.norm(n), light))
            pts = [(size / 2 + x[0] * scale, size * 0.92 - x[1] * scale, x[2]) for x in (a, b, c)]
            uvs = [uv[i] for i in tri]
            xs, ys = [p[0] for p in pts], [p[1] for p in pts]
            x0, x1, y0, y1 = max(0, int(min(xs))), min(size - 1, int(max(xs)) + 1), max(0, int(min(ys))), min(size - 1, int(max(ys)) + 1)
            (ax, ay, az), (bx, by, bz), (cx, cy, cz) = pts
            den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
            if abs(den) < 1e-9: continue
            for py in range(y0, y1 + 1):
                for px in range(x0, x1 + 1):
                    w1 = ((by - cy) * (px - cx) + (cx - bx) * (py - cy)) / den
                    w2 = ((cy - ay) * (px - cx) + (ax - cx) * (py - cy)) / den
                    w3 = 1 - w1 - w2
                    if min(w1, w2, w3) < -1e-6: continue
                    z = w1 * az + w2 * bz + w3 * cz
                    if z <= zb[py, px]: continue
                    u = w1 * uvs[0][0] + w2 * uvs[1][0] + w3 * uvs[2][0]
                    vv = w1 * uvs[0][1] + w2 * uvs[1][1] + w3 * uvs[2][1]
                    col = T[min(th - 1, max(0, int(vv * th))), min(tw - 1, max(0, int(u * tw)))]
                    if col[3] < 128: continue
                    zb[py, px] = z
                    img[py, px] = np.clip(col[:3] * shade, 0, 255)
    return Image.fromarray(img)


def main():
    mid, t, out = sys.argv[1], float(sys.argv[2]), sys.argv[3]
    d = json.load(open(ROOT / f"src/main/resources/assets/radaraddon/sam_models/{mid}.json"))
    tex = Image.open(ROOT / f"src/main/resources/assets/radaraddon/textures/sam/{mid}.png")
    quads = []
    for n in d["nodes"]: collect(n, np.eye(4), t, quads)
    views = [rot("y", 90), rot("y", 180), rot("y", 135) @ np.eye(4)]
    views[2] = rot("x", -15) @ rot("y", 145)
    tiles = [render(quads, tex, v) for v in views]
    sheet = Image.new("RGB", (360 * len(tiles), 360), (236, 236, 236))
    for i, im in enumerate(tiles): sheet.paste(im, (360 * i, 0))
    sheet.save(out)
    print("wrote", out, len(quads), "quads")


if __name__ == "__main__":
    main()
