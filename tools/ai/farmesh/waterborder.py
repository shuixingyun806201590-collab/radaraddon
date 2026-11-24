"""FAR-MESH water at the real chunks' border (11-24): vanilla's water seen from above (the model in DhGroundPalette.vanillaWater)
against what far_mesh.fsh (FarArt, no shader pack) draws just past the border, before and after the water change. Noon, clear,
no clouds' shadow; the fog colour a plain noon horizon. Prints the mean colour difference (CIE76 dE and mean |dRGB|) a height.
Usage: python3 waterborder.py"""
import math

A, GREY, WATER_LIGHT = 0.706, 0.694, 235 / 255
BED = [0xD2C590, 0xAE9F78, 0x8A8478, 0x6E6658]
BIOMES = {'ocean/river': 0x3F76E4, 'lukewarm': 0x45ADF2, 'warm': 0x43D5EE, 'cold': 0x3D57D6, 'frozen': 0x3938C9, 'swamp': 0x617B64}
FOG = (0.62, 0.77, 1.0)  # a plain noon horizon (vanilla fog toward the sky at a long render distance)
SKY_TOP = (0.47, 0.65, 1.0)  # vanilla's plains sky colour (0x78A7FF) at noon

def rgb(c): return [(c >> 16 & 255) / 255, (c >> 8 & 255) / 255, (c & 255) / 255]
def sky_light(level):
    l = max(0, min(15, level)) / 15; f = l / (4 - 3 * l); lifted = 1 - (1 - f) ** 4
    return 0.96 * (f + 0.5 * (lifted - f)) + 0.04 * 0.75
def vanilla(tint, depth):
    bed = rgb(BED[max(0, min(3, int(depth / 8)))]); b = (1 - A) * sky_light(15 - math.ceil(depth))
    return [min(1, A * GREY * t + b * d) for t, d in zip(rgb(tint), bed)]
def old_texel(depth):
    def mix(a, b, t): return [x * (1 - t) + y * t for x, y in zip(a, b)]
    c = mix(rgb(0x3868 * 256 + 150), rgb(0x1E3E6E), max(0, min(3, depth / 8)) / 3)  # SHALLOW (56,104,150) DEEP (30,62,110)
    return [round(x * 255 * 0.92) / 255 for x in c]
def new_texel(tint, depth):
    return [min(255, round(round(x * 255) / WATER_LIGHT)) / 255 for x in vanilla(tint, depth)]
def shade(texel, h, D, new):
    dist = math.hypot(h, D); H = 1350; L = 6500
    k = H * (1 - math.exp(-h / H)) / h if h > 1 else math.exp(-h / H)
    T = math.exp(-dist * k / L)
    t = max(0, min(1, (1 - T - 0.02) / 0.38)); airW = t * t * (3 - 2 * t)
    if new: T = 1 + (T - 1) * airW
    y = 1.5 - 0.9 * max(0, min(1, (h - 500) / 1500))
    haze = [min(1, f * 1.06 * (1.05 if i == 2 else 1)) for i, f in enumerate(FOG)]
    g = [c * WATER_LIGHT for c in texel]; gl = 0.2126 * g[0] + 0.7152 * g[1] + 0.0722 * g[2]
    if not new: g = [gl + (c - gl) * (1 + 0.15 * T) for c in g]
    g = [c + (gl - c) * (1 - T) ** y for c in g]
    if new:
        # (the water look: Fresnel toward the sky at the reflected angle, flat water (ripples average out), times airW)
        cosv = h / dist; e = cosv  # the reflected ray's elevation sine equals the view's depression on flat water
        t2 = max(0, min(1, e / 0.35)); s2 = t2 * t2 * (3 - 2 * t2)
        sky = [f + (st - f) * s2 for f, st in zip(FOG, SKY_TOP)]
        fl = 0.2126 * FOG[0] + 0.7152 * FOG[1] + 0.0722 * FOG[2]; sl = 0.2126 * sky[0] + 0.7152 * sky[1] + 0.0722 * sky[2]
        if sl > 1.15 * fl: sky = [x * 1.15 * fl / sl for x in sky]
        fres = 0.02 + 0.98 * (1 - cosv) ** 5
        g = [c + (k - c) * fres * airW for c, k in zip(g, sky)]
    else:
        refl = (1 - h / dist) ** 8
        g = [c + (hz - c) * refl for c, hz in zip(g, haze)]
    return [c * T + hz * (1 - T) for c, hz in zip(g, haze)]
def lab(c):
    def lin(u): return u / 12.92 if u <= 0.04045 else ((u + 0.055) / 1.055) ** 2.4
    r, g, b = (lin(max(0, min(1, u))) for u in c)
    X, Y, Z = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047, 0.2126 * r + 0.7152 * g + 0.0722 * b, (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883
    f = lambda t: t ** (1 / 3) if t > 0.008856 else 7.787 * t + 16 / 116
    return 116 * f(Y) - 16, 500 * (f(X) - f(Y)), 200 * (f(Y) - f(Z))
def dE(a, b): return math.dist(lab(a), lab(b))
for h in (200, 700):
    for D in (192, 256, 512):
        rows = {'old': [], 'new': []}
        for name, tint in BIOMES.items():
            for depth in (4, 12, 30):
                v = vanilla(tint, depth)
                for which in ('old', 'new'):
                    m = shade(old_texel(depth) if which == 'old' else new_texel(tint, depth), h, D, which == 'new')
                    rows[which].append((dE(v, m), sum(abs(x - y) for x, y in zip(v, m)) / 3 * 255, name, depth, v, m))
        for which in ('old', 'new'):
            r = rows[which]
            worst = max(r)
            print('h%d border %d m %s: mean dE %.1f, mean |dRGB| %.1f /255; worst dE %.1f (%s, %d deep: vanilla %s mesh %s)' % (h, D, which, sum(x[0] for x in r) / len(r), sum(x[1] for x in r) / len(r), worst[0], worst[2], worst[3], [round(x * 255) for x in worst[4]], [round(x * 255) for x in worst[5]]))
print('lukewarm, deep, h200 at 256 m: vanilla', [round(x * 255) for x in vanilla(0x45ADF2, 30)], 'new mesh', [round(x * 255) for x in shade(new_texel(0x45ADF2, 30), 200, 256, True)], 'old mesh', [round(x * 255) for x in shade(old_texel(30), 200, 256, False)])
