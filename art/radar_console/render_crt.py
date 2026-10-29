#!/usr/bin/env python3
"""PL-008 A2 CRT 琥珀余辉参数对比图（离线，PIL + numpy）。

输出 crt_amber.png：三组参数 × PPI / A 显 / B 显 + 衰减曲线 + 推荐组的绿色备选。
余辉模型：I(t) = a·exp(-t/τ1) + (1-a)·exp(-t/τ2)（快闪 + 慢尾两段指数），
尾迹亮度 = tailMax · I(t)。只是示意，不是游戏截图。
"""
import math
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"
SWEEP_DPS = 36.0   # 示意：10 s/圈（П-18 约 6 r/min）

SETS = [
    dict(key="alpha", name="α 低疲劳琥珀（推荐）", phos="#FFA826", bg="#0E0B07",
         a=0.35, t1=0.08, t2=1.6, tail=0.55, peak=0.85, scan=0.12, glass=0.06, bloom=1, tint=None),
    dict(key="beta", name="β 高对比琥珀", phos="#FFB84A", bg="#050302",
         a=0.60, t1=0.05, t2=0.9, tail=0.75, peak=1.00, scan=0.22, glass=0.12, bloom=2, tint=None),
    dict(key="gamma", name="γ 长余辉深橙（照片味）", phos="#FF8A1E", bg="#160D06",
         a=0.20, t1=0.10, t2=3.0, tail=0.45, peak=0.80, scan=0.08, glass=0.04, bloom=1, tint="#FF9A30"),
]
GREEN_ALT = dict(SETS[0], key="alpha_g", name="α 绿色备选", phos="#5CE87A", bg="#060B07")


def f(sz):
    return ImageFont.truetype(FONT, sz)


def rgb(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], dtype=np.float32) / 255.0


def decay(P, t):
    t = np.maximum(t, 0)
    return P["a"] * np.exp(-t / P["t1"]) + (1 - P["a"]) * np.exp(-t / P["t2"])


def t_to(P, frac):
    """衰减到 frac 的时间（二分）。"""
    lo, hi = 0.0, 60.0
    for _ in range(60):
        m = (lo + hi) / 2
        if decay(P, np.array(m)) > frac:
            lo = m
        else:
            hi = m
    return lo


def blur(img, r):
    out = img.copy()
    for _ in range(2):
        acc = np.zeros_like(out)
        n = 0
        for dy in range(-r, r + 1):
            for dx in range(-r, r + 1):
                acc += np.roll(np.roll(out, dy, 0), dx, 1)
                n += 1
        out = acc / n
    return out


def finish(P, inten, mask, cx, cy, R):
    """强度场 → 颜色：底色 + 荧光 + 辉光 + 扫描线 + 玻璃反光。"""
    N = inten.shape[0]
    phos, bg = rgb(P["phos"]), rgb(P["bg"])
    inten = np.clip(inten, 0, 1) * P["peak"]
    glow = blur(inten, P["bloom"] + 1) * 0.5
    col = bg[None, None, :] + (inten + glow)[..., None] * phos[None, None, :]
    # 高亮处向白偏一点，但封顶，避免过曝
    hot = np.clip(inten - 0.75, 0, 1)[..., None] * 0.25
    col = col + hot * (1 - phos)[None, None, :]
    rows = np.arange(N)
    sl = np.where(rows % 2 == 1, 1 - P["scan"], 1.0)[:, None, None]
    col = col * sl
    yy, xx = np.mgrid[0:N, 0:N]
    d = np.hypot(xx - (cx - R * 0.45), yy - (cy - R * 0.5)) / (R * 0.6)
    gl = np.clip(1 - d, 0, 1) ** 2 * P["glass"]
    col = col + gl[..., None]
    if P["tint"]:
        col = col * 0.9 + rgb(P["tint"])[None, None, :] * 0.1 * col.mean(axis=2, keepdims=True)
    col = np.where(mask[..., None], col, np.array([0.08, 0.085, 0.08]))
    return Image.fromarray((np.clip(col, 0, 1) * 255).astype(np.uint8))


def ppi(P, N=340):
    rng = np.random.default_rng(3)
    cx = cy = N / 2
    R = N / 2 - 6
    yy, xx = np.mgrid[0:N, 0:N]
    dx, dy = xx - cx, yy - cy
    r = np.hypot(dx, dy)
    mask = r <= R
    ang = (np.degrees(np.arctan2(dx, -dy)) + 360) % 360
    sweep = 120.0
    age = ((sweep - ang) % 360) / SWEEP_DPS
    inten = np.zeros((N, N), np.float32)
    # 扫描扇：尾迹整体按衰减
    inten += 0.42 * P["tail"] * decay(P, age) * mask
    # 扫描线头
    inten += (np.abs(((ang - sweep + 180) % 360) - 180) < 0.7) * 0.9 * mask
    # 距离环、方位刻度（低亮）
    for k in (1, 2, 3, 4):
        inten += (np.abs(r - R * k / 4) < 0.6) * 0.16
    for a in range(0, 360, 30):
        aa = math.radians(a)
        m = (np.abs((dx * math.cos(aa) + dy * math.sin(aa))) < 0.5) & (r < R)
        inten += m * 0.05
    # 地杂波：近距斑点
    clut = (rng.random((N, N)) < 0.05) & (r < R * 0.28)
    inten += clut * P["tail"] * decay(P, age) * 0.9
    # 目标与航迹（旧点更暗）
    for (ta, tr, hd) in ((60, 0.62, 200), (300, 0.45, 80), (100, 0.8, 250), (200, 0.3, 30)):
        for k in range(6):
            pa = ta + math.sin(math.radians(hd)) * k * 1.6
            pr = tr * R + math.cos(math.radians(hd)) * k * 3
            ag = ((sweep - pa) % 360) / SWEEP_DPS + k * 360 / SWEEP_DPS
            amp = (P["tail"] if (k or ag > 0.05) else 1.0) * float(decay(P, np.array(ag)))
            bx = cx + pr * math.sin(math.radians(pa))
            by = cy - pr * math.cos(math.radians(pa))
            m = np.hypot(xx - bx, yy - by) < (3.2 if k == 0 else 2.0)
            inten += m * max(amp, 0.0) * (2.0 if k == 0 else 1.0)
    return finish(P, inten, mask, cx, cy, R)


def ascope(P, W=340, H=340):
    rng = np.random.default_rng(5)
    N = W
    yy, xx = np.mgrid[0:N, 0:N]
    cx = cy = N / 2
    R = N / 2 - 6
    mask = np.hypot(xx - cx, yy - cy) <= R
    inten = np.zeros((N, N), np.float32)
    base = cy + R * 0.35
    # 每 0.1 s 一次扫描，叠 12 次带衰减
    for k in range(12):
        age = k * 0.1
        amp = float(decay(P, np.array(age))) * (1 if k == 0 else P["tail"])
        ys = base - np.abs(rng.normal(0, 3.0, N)) - 70 * np.exp(-((np.arange(N) - cx - 40) / 3.5) ** 2) \
            - 30 * np.exp(-((np.arange(N) - cx + 60) / 4) ** 2) * (0.6 + 0.4 * rng.random())
        for x in range(int(cx - R), int(cx + R)):
            y0 = int(ys[x])
            y1 = int(ys[x - 1]) if x > 0 else y0
            lo, hi = min(y0, y1), max(y0, y1)
            inten[max(lo, 0):min(hi + 2, N), x] += amp * 0.8
    for k in range(1, 8):
        inten += (np.abs(xx - (cx - R + k * R / 4)) < 0.5) * 0.06 * mask
    inten += (np.abs(yy - base) < 0.5) * 0.05
    return finish(P, inten, mask, cx, cy, R)


def bscope(P, N=340):
    rng = np.random.default_rng(7)
    yy, xx = np.mgrid[0:N, 0:N]
    m0, m1 = 14, N - 14
    mask = (xx >= m0) & (xx <= m1) & (yy >= m0) & (yy <= m1)
    inten = np.zeros((N, N), np.float32)
    width = m1 - m0
    sx = m0 + width * 0.66
    # B 显方位扇扫 ±45°，扫过一遍 2.5 s
    age = np.where(xx <= sx, (sx - xx) / width * 2.5, (sx + (m1 - xx) + width) / width * 2.5)
    inten += 0.30 * P["tail"] * decay(P, age) * mask
    inten += (np.abs(xx - sx) < 0.7) * 0.9 * mask
    for gx in np.linspace(m0, m1, 7):
        inten += (np.abs(xx - gx) < 0.5) * 0.08 * mask
    for gy in np.linspace(m0, m1, 6):
        inten += (np.abs(yy - gy) < 0.5) * 0.08 * mask
    clut = (rng.random((N, N)) < 0.06) & (yy > m1 - 40) & mask
    inten += clut * P["tail"] * decay(P, age) * 0.8
    for (bx, by) in ((0.3, 0.35), (0.55, 0.6), (0.62, 0.25)):
        px, py = m0 + width * bx, m0 + width * by
        ag = float(((sx - px) / width * 2.5) % 2.5)
        amp = float(decay(P, np.array(ag))) * (1 if ag < 0.05 else P["tail"])
        m = (np.abs(xx - px) < 4) & (np.abs(yy - py) < 1.2)
        inten += m * amp * 1.3
    return finish(P, inten, mask, N / 2, N / 2, N / 2)


def rel_lum(c):
    c = np.where(c <= 0.03928, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]


def metrics(P):
    phos, bg = rgb(P["phos"]), rgb(P["bg"])
    peak = np.clip(bg + phos * P["peak"], 0, 1)
    tail = np.clip(bg + phos * P["peak"] * P["tail"], 0, 1)
    cr = (rel_lum(peak) + 0.05) / (rel_lum(bg) + 0.05)
    crt = (rel_lum(tail) + 0.05) / (rel_lum(bg) + 0.05)
    blue = phos[2] / phos.sum()
    return cr, crt, blue, t_to(P, 0.1), t_to(P, 0.02)


def main():
    S = 340
    W = 40 + 3 * (S + 30) + 760
    rows = SETS
    H = 140 + len(rows) * (S + 60) + 420
    pg = Image.new("RGB", (W, H), (22, 24, 22))
    d = ImageDraw.Draw(pg)
    d.text((40, 24), "PL-008 · A2 CRT 琥珀余辉 — 三组参数对比（示意，10 s/圈）", font=f(34), fill=(220, 224, 214))
    d.text((40, 76), "余辉 I(t)=a·e^(-t/τ1)+(1-a)·e^(-t/τ2)；尾迹亮度 = tailMax·I(t)；峰值封顶 peak；扫描线=隔行压暗；玻璃=左上柔光（无白高光）", font=f(18), fill=(150, 158, 146))
    y = 130
    for P in rows:
        for i, fn in enumerate((ppi, ascope, bscope)):
            pg.paste(fn(P, S), (40 + i * (S + 30), y))
        cr, crt, blue, t10, t2 = metrics(P)
        tx = 40 + 3 * (S + 30) + 10
        acc = tuple(int(v * 255) for v in rgb(P["phos"]))
        d.text((tx, y), P["name"], font=f(26), fill=acc)
        lines = [
            f"荧光主色 {P['phos']}   背景底色 {P['bg']}",
            f"余辉 a={P['a']}  τ1={P['t1']} s  τ2={P['t2']} s",
            f"→ 衰减到 10%：{t10:.2f} s（{t10 * SWEEP_DPS:.0f}°@36°/s）  到 2%：{t2:.2f} s",
            f"尾迹最大亮度 tailMax={P['tail']}   峰值封顶 peak={P['peak']}",
            f"扫描线强度 {P['scan']:.2f}   玻璃反光 {P['glass']:.2f}   辉光半径 {P['bloom']} px",
            f"对比度 峰/底 ≈ {cr:.0f}:1   尾/底 ≈ {crt:.0f}:1",
            f"蓝光占比 {blue * 100:.0f}%（绿 #3CFF6A ≈ {rgb('#3CFF6A')[2] / rgb('#3CFF6A').sum() * 100:.0f}%）",
        ]
        for j, s in enumerate(lines):
            d.text((tx, y + 44 + j * 30), s, font=f(19), fill=(200, 204, 194))
        y += S + 60
    for i, s in enumerate(("PPI 环视", "A 显（距离–幅度）", "B 显（方位–距离）")):
        d.text((40 + i * (S + 30), 106), s, font=f(18), fill=(255, 168, 38))

    # 衰减曲线
    cx0, cy0, cw, ch = 60, y + 30, 900, 320
    d.rectangle((cx0, cy0, cx0 + cw, cy0 + ch), outline=(80, 86, 80))
    d.text((cx0, cy0 - 26), "尾迹亮度 tailMax·I(t)，0–6 s（虚线=10 s/圈 时的半圈）", font=f(18), fill=(220, 224, 214))
    for k in range(7):
        x = cx0 + cw * k / 6
        d.line((x, cy0, x, cy0 + ch), fill=(44, 48, 44))
        d.text((x - 6, cy0 + ch + 6), f"{k}s", font=f(14), fill=(150, 158, 146))
    xh = cx0 + cw * 5 / 6
    for yy in range(cy0, cy0 + ch, 8):
        d.line((xh, yy, xh, yy + 4), fill=(120, 120, 120))
    for P in SETS:
        pts = []
        for k in range(301):
            t = 6 * k / 300
            v = P["tail"] * float(decay(P, np.array(t)))
            pts.append((cx0 + cw * t / 6, cy0 + ch - v * ch))
        d.line(pts, fill=tuple(int(v * 255) for v in rgb(P["phos"])), width=3)
        lx_, ly_ = pts[{"alpha": 70, "beta": 40, "gamma": 150}[P["key"]]]
        d.text((lx_ + 4, ly_ - 26), P["name"][0], font=f(22), fill=tuple(int(v * 255) for v in rgb(P["phos"])))
    # 现有画法：三次衰减 t^3，按 trail 角折成时间（示意 90° → 2.5 s）
    pts = []
    for k in range(301):
        t = 6 * k / 300
        u = max(0.0, 1 - t / 2.5)
        v = (0x04 + 0x90 * u ** 3) / 255
        pts.append((cx0 + cw * t / 6, cy0 + ch - v * ch))
    d.line(pts, fill=(60, 255, 106), width=2)
    lx = cx0 + cw + 30
    for i, P in enumerate(SETS):
        d.text((lx, cy0 + 10 + i * 30), "— " + P["name"], font=f(18), fill=tuple(int(v * 255) for v in rgb(P["phos"])))
    d.text((lx, cy0 + 100), "— 现有 PpiFx.drawSweepFan（t³，trail≈90°）", font=f(18), fill=(60, 255, 106))
    pg.paste(ppi(GREEN_ALT, 260), (lx + 420, cy0 - 10))
    d.text((lx + 420, cy0 + 256), "α 参数换绿色备选 #5CE87A / 底 #060B07", font=f(15), fill=(150, 158, 146))
    pg.save(os.path.join(HERE, "crt_amber.png"), optimize=True)
    for P in SETS + [GREEN_ALT]:
        print(P["key"], ["%.2f" % v for v in metrics(P)])


if __name__ == "__main__":
    main()
