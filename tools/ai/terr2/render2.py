#!/usr/bin/env python3
"""Hybrid render with our rivers drawn as water at their own levels (light = high, dark = sea level), plus a long profile."""
import os, json, struct, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from render_bin import load, cls, COL, FONT, D, xs, zs

def guide():
    b = open(f'{D}/guide.bin', 'rb').read()
    gx0, gz0, nx, nz, gc = struct.unpack('>ffiif', b[:20]); o = 20; arrs = []
    for _ in range(8):
        arrs.append(np.frombuffer(b[o:o + 4 * nx * nz], '>f4').reshape(nz, nx)); o += 4 * nx * nz
    return gx0, gz0, gc, arrs

def render(p, scale=1):
    h, bi, names, x0, z0, g = load(p)
    gx0, gz0, gc, A = guide(); dc, ero, rd, rw, vb, tb, wl, lf = A
    C = np.array([cls(n) for n in names], object)[bi]
    NZ, NX = h.shape
    X = x0 + np.arange(NX) * g; Z = z0 + np.arange(NZ) * g
    ii = np.clip(((Z - gz0) / gc - 0.5).round().astype(int), 0, rd.shape[0] - 1)
    jj = np.clip(((X - gx0) / gc - 0.5).round().astype(int), 0, rd.shape[1] - 1)
    from scipy.spatial import cKDTree                       # exact river course (the same points the generator uses)
    bb = open(f'{D}/rivpts.bin', 'rb').read(); nn = struct.unpack('>i', bb[:4])[0]
    PP = np.frombuffer(bb[4:4 + 16 * nn], '>f4').reshape(nn, 4)
    XX, ZZ = np.meshgrid(X, Z)
    dd, ix = cKDTree(PP[:, :2]).query(np.stack([XX.ravel(), ZZ.ravel()], 1))
    RD = dd.reshape(NZ, NX); RW = PP[ix, 2].reshape(NZ, NX); WL = np.maximum(63, PP[ix, 3].reshape(NZ, NX))
    sea = (C == 'sea')
    river = (RD < RW / 2 + g * 0.5) & ~sea & (WL >= 63)
    gz, gx = np.gradient(h, g)
    shade = np.clip(0.8 + 2.2 * (-gx * 0.6 - gz * 0.8), 0.45, 1.25)
    img = np.zeros(h.shape + (3,), float)
    for k, c in COL.items(): img[C == k] = c
    img *= shade[..., None]
    dep = np.clip(62 - h, 0, 60)
    seac = np.stack([np.interp(dep, [0, 15, 45], [70, 30, 14]), np.interp(dep, [0, 15, 45], [132, 80, 40]), np.interp(dep, [0, 15, 45], [192, 150, 96])], -1)
    img[sea] = seac[sea]
    t = np.clip((WL - 63) / 50, 0, 1)
    rc = np.stack([30 + 90 * t, 90 + 130 * t, 200 + 55 * t], -1)              # sea-level river dark blue -> high river light cyan
    img[river] = rc[river]
    im = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    if scale != 1: im = im.resize((NX * scale, NZ * scale), Image.LANCZOS)
    d = ImageDraw.Draw(im)
    bd = [((x - x0) / g * scale, (z - z0) / g * scale) for x, z in zip(xs, zs)]
    d.line(bd + [bd[0]], fill=(230, 50, 50), width=2)
    return im, h, C, river, WL

def profile_png(W=1000, H=360):
    p = json.load(open(f'{D}/profile.json'))
    dist = np.arange(len(p)) * 32 / 1000.0
    T = np.array([q['t'] for q in p]); Wl = np.array([q['w'] for q in p])
    im = Image.new('RGB', (W, H), (24, 24, 28)); d = ImageDraw.Draw(im); f = ImageFont.truetype(FONT, 20)
    L, R, Tp, B = 70, 20, 50, 50
    y0, y1 = 55, max(130, int(np.nanmax(T)) + 5)
    X = lambda km: L + (W - L - R) * km / dist[-1]
    Y = lambda y: H - B - (H - B - Tp) * (y - y0) / (y1 - y0)
    for y in range(60, y1 + 1, 10):
        d.line([(L, Y(y)), (W - R, Y(y))], fill=(55, 55, 60)); d.text((10, Y(y) - 11), f'y{y}', fill=(170, 170, 170), font=f)
    for km in range(0, int(dist[-1]) + 1, 2):
        d.text((X(km) - 10, H - B + 8), f'{km} km', fill=(170, 170, 170), font=f)
    pts = [(X(a), Y(b)) for a, b in zip(dist, T) if not np.isnan(b)]
    d.polygon(pts + [(X(dist[-1]), Y(y0)), (X(0), Y(y0))], fill=(110, 96, 78)); d.line(pts, fill=(170, 150, 120), width=2)
    wl = [(X(a), Y(b)) for a, b in zip(dist, Wl)]
    st = []
    for k in range(len(wl)):
        if k: st.append((wl[k][0], wl[k - 1][1]))
        st.append(wl[k])
    d.line(st, fill=(90, 180, 255), width=3)
    d.text((L, 12), '最高那条河的纵剖面：棕色 = 两岸地面，蓝线 = 水面（台阶处是跌水 / 瀑布）', fill='white', font=ImageFont.truetype(FONT, 22))
    return im

if __name__ == '__main__':
    big, h, C, river, WL = render(sys.argv[1])
    zoom, hz, Cz, rz, WLz = render(sys.argv[2] if len(sys.argv) > 2 else sys.argv[1])
    land = C != 'sea'; print('river cells above y70:', round((WL[river] > 70).mean() * 100), '%; max level', WL[river].max())
    f = ImageFont.truetype(FONT, 24); fs = ImageFont.truetype(FONT, 20)
    c = Image.new('RGB', (big.size[0], big.size[1] + 60), (24, 24, 28)); c.paste(big, (0, 50)); d = ImageDraw.Draw(c)
    d.text((10, 12), '新做法 + 不同高度的河：浅蓝 = 高处的河（y90–114），深蓝 = 海平面的河', fill='white', font=f)
    c.save(f'{D}/hyb2-full.png')
    z = Image.new('RGB', (zoom.size[0], zoom.size[1] + 100), (24, 24, 28)); z.paste(zoom, (0, 50)); d = ImageDraw.Draw(z)
    d.text((10, 12), '局部放大', fill='white', font=f)
    d.rectangle((14, zoom.size[1] + 70, 14 + 250, zoom.size[1] + 78), fill='white'); d.text((275, zoom.size[1] + 60), '1 km', fill='white', font=fs)
    z.save(f'{D}/hyb2-zoom.png')
    profile_png().save(f'{D}/hyb2-profile.png')
    print('ok')
