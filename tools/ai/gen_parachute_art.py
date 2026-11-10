"""PC-1 parachute art (user 11-10: "建模风格符合mc 但是又不能过于像素"): the canopy fabric and the pack icon.
  - canopy (textures/entity/parachute_canopy.png, 64 x 64): the dye tints it (vertex colour), so it is near white with
    low-contrast detail only - a fine ripstop grid, the rib seams at the tile's sides (u 0..0.5 is one cell, rib to rib),
    reinforced bands at the nose and the tail; a plain white corner for the lines, bag and harness. Over a 2.6 block
    chord that is a finer weave than a block's 16 px, still pixel art, never noisy;
  - pack (textures/item/parachute.png, tinted; parachute_straps.png, not): a packed square container with its fold
    lines, black harness straps with steel buckles, a red ripcord handle.
Run: python tools/ai/gen_parachute_art.py
"""
from pathlib import Path
import json

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "src/main/resources/assets/radaraddon"


def hx(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5)) + (255,)


def canopy():
    base, grid, seam, seam_hi, band = hx("#f3f3f1"), hx("#e6e6e3"), hx("#c9c9c5"), hx("#fbfbfa"), hx("#dcdcd8")
    im = Image.new("RGBA", (64, 64), base)
    px = im.load()
    for y in range(64):
        for x in range(32):
            c = base
            if x % 8 == 4 or y % 8 == 4:
                c = grid
            if y < 4 or y >= 61:
                c = band
            if x in (0, 31):
                c = seam
            elif x in (1, 30):
                c = seam_hi
            px[x, y] = c
    # a second tile (unused by the renderer, kept for a future accent) and the plain corner
    for y in range(64):
        for x in range(32, 64):
            px[x, y] = base
    return im


def pack():
    """Tinted layer: the packed container (light greys so the dye shows), fold lines, a closing flap."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    light, mid, dark, edge = hx("#e8e8e8"), hx("#cfcfcf"), hx("#a9a9a9"), hx("#6e6e6e")
    for y in range(2, 15):
        for x in range(3, 13):
            px[x, y] = mid
    for y in range(3, 14):
        for x in range(4, 12):
            px[x, y] = light
    for x in range(3, 13):
        px[x, 2] = edge
        px[x, 14] = edge
    for y in range(2, 15):
        px[3, y] = edge
        px[12, y] = edge
    for x in range(4, 12):
        px[x, 6] = dark       # the closing flap's edge
        px[x, 10] = mid       # a fold
    for y in range(7, 14):
        px[8, y] = mid        # the middle fold
    return im


def straps():
    """Untinted layer: harness straps, buckles, the ripcord handle."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    strap, strap_hi, buckle, red, red_dk = hx("#26282a"), hx("#3c3f42"), hx("#b9bcc0"), hx("#c8352b"), hx("#8e211b")
    for y in range(1, 16):
        px[5, y] = strap
        px[10, y] = strap
        if y % 3 == 0:
            px[5, y] = strap_hi
            px[10, y] = strap_hi
    for x in range(2, 14):
        px[x, 11] = strap
    for (x, y) in ((5, 11), (10, 11)):
        px[x, y] = buckle
    px[4, 11] = buckle
    px[11, 11] = buckle
    for (x, y) in ((12, 4), (13, 4), (12, 5), (13, 5)):
        px[x, y] = red
    px[13, 6] = red_dk
    px[12, 6] = red_dk
    return im


def main():
    (RES / "textures/entity").mkdir(parents=True, exist_ok=True)
    (RES / "textures/item").mkdir(parents=True, exist_ok=True)
    canopy().save(RES / "textures/entity/parachute_canopy.png")
    pack().save(RES / "textures/item/parachute.png")
    straps().save(RES / "textures/item/parachute_straps.png")
    (RES / "models/item/parachute.json").write_text(json.dumps(
        {"parent": "minecraft:item/generated",
         "textures": {"layer0": "radaraddon:item/parachute", "layer1": "radaraddon:item/parachute_straps"}}, indent=2) + "\n",
        encoding="utf-8")
    print("parachute art written")


if __name__ == "__main__":
    main()
