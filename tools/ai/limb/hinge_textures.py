"""LIMB-4: textures of the in-game hinge (approved art/limb/preview/hinge.html): the preview's palette and its panel faces
(art/track/texture.py's inset panel: 1 model px = 1 texel, the outer ring lit top-left / shaded bottom-right, a second ring
the other way, the base +-4 noise) as 16x16 tiles the game cuts nine ways for any face size; '_flat' = plain (round parts
and slivers). Deterministic (fixed seed).

    python tools/ai/limb/hinge_textures.py          # writes src/main/resources/assets/radaraddon/textures/block/limb/
    python tools/ai/limb/hinge_textures.py --check  # exits 1 if a written file differs
"""
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "src/main/resources/assets/radaraddon/textures/block/limb"
# hi, lt, base, md, dk, dd (the preview's PAL)
PAL = {
    "armor": [(150, 154, 158), (128, 132, 136), (110, 114, 118), (94, 97, 101), (78, 81, 84), (56, 58, 60)],
    "plate": [(196, 199, 201), (172, 176, 179), (150, 154, 157), (130, 134, 137), (108, 111, 114), (78, 80, 83)],
    "pin": [(120, 123, 126), (100, 103, 106), (84, 87, 90), (70, 72, 75), (58, 60, 62), (40, 41, 43)],
    "barrel": [(150, 154, 158), (128, 132, 136), (108, 112, 116), (92, 95, 99), (76, 79, 82), (54, 56, 58)],
    "rod": [(232, 234, 236), (214, 217, 220), (196, 199, 202), (176, 179, 182), (150, 153, 156), (110, 112, 115)],
}
HI, LT, BASE, MD = 0, 1, 2, 3


class Rnd:
    def __init__(self, seed):
        self.s = seed

    def __call__(self):
        self.s = (self.s * 1664525 + 1013904223) & 0xFFFFFFFF
        return self.s / 4294967296


def jit(c, a, rnd):
    d = round((rnd() * 2 - 1) * a)
    return tuple(max(0, min(255, v + d)) for v in c)


def panel(P, rnd):
    """16x16, row 0 = top: the preview's insetPx for a 16x16 face (i from the left, j from the bottom)."""
    w = h = 16
    px = []
    for row in range(h):
        j = h - 1 - row
        line = []
        for i in range(w):
            top, left, right, bottom = j == h - 1, i == 0, i == w - 1, j == 0
            if top or left:
                c = P[HI] if i + (h - 1 - j) < (w + h) / 2 else P[LT]
            elif right or bottom:
                c = P[MD]
            elif i == 1 or j == h - 2:
                c = P[MD]
            elif i == w - 2 or j == 1:
                c = P[LT]
            else:
                c = jit(P[BASE], 4, rnd)
            line.append(c)
        px.append(line)
    return px


def flat(P, rnd):
    return [[jit(P[BASE], 2, rnd) for _ in range(16)] for _ in range(16)]


def png(px):
    raw = b"".join(b"\x00" + bytes(v for c in line for v in c) for line in px)
    chunk = lambda t, d: struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


def files():
    out = {}
    for k, (m, P) in enumerate(sorted(PAL.items())):
        out[f"{m}.png"] = png(panel(P, Rnd(193 + k)))
        out[f"{m}_flat.png"] = png(flat(P, Rnd(911 + k)))
    return out


def main():
    check = "--check" in sys.argv
    bad = []
    for name, data in files().items():
        p = OUT / name
        if check:
            if not p.exists() or p.read_bytes() != data:
                bad.append(name)
        else:
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_bytes(data)
    if check:
        for b in bad:
            print("differs:", b)
        return 1 if bad else 0
    print("wrote", len(files()), "textures")
    return 0


if __name__ == "__main__":
    sys.exit(main())
