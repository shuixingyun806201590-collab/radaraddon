"""PC-1 / PC-2 canopy art (user 11-10: "建模风格符合mc 但是又不能过于像素"; 11-11: the square one is a paraglider, a
parachute is round, and an airdrop chute too): the canopy fabric and the item icons.
  - canopy (textures/entity/parachute_canopy.png, 64 x 64): the dye tints it (vertex colour), so it is near white with
    low-contrast detail only - a fine ripstop grid, the rib seams at the tile's sides (u 0..0.5 is one cell, rib to rib),
    reinforced bands at the nose and the tail; a plain white corner for the lines, bag and harness. Over a 2.6 block
    chord that is a finer weave than a block's 16 px, still pixel art, never noisy;
  - paraglider (textures/item/paraglider.png, tinted; paraglider_straps.png, not): a packed square container with its
    fold lines, black harness straps with steel buckles, a red ripcord handle;
  - parachute (round, textures/item/parachute.png, tinted; parachute_straps.png, not): a paratrooper's main pack -
    wider, softer, a bulging bottom - its straps, and the yellow static line stowed across the top with its hook;
  - cargo chute (cargo_chute.png, tinted; cargo_chute_rig.png, not): the canopy rolled in a bundle, tie bands, the
    steel clevis and the dark suspension webbing;
  - heavy cargo chute (heavy_cargo_chute.png, tinted: three bundles, one over two; heavy_cargo_chute_rig.png, not: their
    bands and the one clevis they gather to - user 11-12 "三个伞的");
  - airdrop crate (airdrop_crate.png, tinted: the chute on top; airdrop_crate_wood.png, not: the crate).
Every pack's tinted layer is light greys so the dye shows.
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


def round_canopy():
    """The round canopies' fabric (textures/entity/round_canopy.png, 64 x 64, dye-tinted): one tile (u 0..0.5) is one
    drawn gore, vent (v 0) to skirt (v 1). The reference photos of G-11 / G-12 canopies show many fine radial seams -
    so four narrow panels a drawn gore, their seams darker, a ripstop grid, the vent band and a reinforced hem; a plain
    corner for the lines and packs."""
    base, grid, seam, seam_hi, band = hx("#f3f3f1"), hx("#e8e8e5"), hx("#c4c4bf"), hx("#fbfbfa"), hx("#d6d6d1")
    im = Image.new("RGBA", (64, 64), base)
    px = im.load()
    for y in range(64):
        for x in range(32):
            c = base
            if y % 8 == 4:
                c = grid
            if y < 3 or y >= 60:
                c = band
            if x % 8 == 0:
                c = seam
            elif x % 8 == 1:
                c = seam_hi
            px[x, y] = c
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


def round_pack():
    """Tinted: a paratrooper's main pack - wider than tall, rounded, the bottom bulging, two folds."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    light, mid, dark, edge = hx("#e8e8e8"), hx("#cfcfcf"), hx("#a9a9a9"), hx("#6e6e6e")
    rows = {4: (4, 11), 5: (3, 12), 6: (2, 13), 7: (2, 13), 8: (2, 13), 9: (2, 13), 10: (2, 13), 11: (2, 13), 12: (3, 12), 13: (4, 11)}
    for y, (a, b) in rows.items():
        for x in range(a, b + 1):
            px[x, y] = light
        px[a, y] = edge
        px[b, y] = edge
    for x in range(4, 12):
        px[x, 4] = edge
        px[x, 13] = edge
    for y in range(6, 13):
        px[3, y] = mid
        px[12, y] = mid
    for x in range(3, 13):
        px[x, 8] = dark       # the closing flap
        px[x, 11] = mid       # the bulge's fold
    return im


def round_straps():
    """Untinted: shoulder straps, the yellow static line stowed across the top in loops, its steel snap hook."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    strap, strap_hi, buckle = hx("#26282a"), hx("#3c3f42"), hx("#b9bcc0")
    line, line_dk, hook = hx("#d8b432"), hx("#9c7f1c"), hx("#d6d9dc")
    for y in range(3, 16):
        px[5, y] = strap_hi if y % 3 == 0 else strap
        px[10, y] = strap_hi if y % 3 == 0 else strap
    px[5, 10] = buckle
    px[10, 10] = buckle
    for x in range(3, 13):
        px[x, 2] = line if x % 2 else line_dk
        px[x, 3] = line_dk if x % 2 else line
    px[13, 2] = line
    px[14, 1] = hook
    px[14, 2] = hook
    px[15, 2] = hook
    return im


def cargo_chute():
    """Tinted: the cargo canopy rolled up in a fat bundle."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    light, mid, edge = hx("#e8e8e8"), hx("#cfcfcf"), hx("#6e6e6e")
    rows = {5: (4, 11), 6: (3, 12), 7: (2, 13), 8: (2, 13), 9: (2, 13), 10: (2, 13), 11: (3, 12), 12: (4, 11)}
    for y, (a, b) in rows.items():
        for x in range(a, b + 1):
            px[x, y] = light if (x + y) % 5 else mid
        px[a, y] = edge
        px[b, y] = edge
    for x in range(4, 12):
        px[x, 5] = edge
        px[x, 12] = edge
    return im


def cargo_rig():
    """Untinted: two tie bands round the bundle, the dark webbing up to a steel clevis."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    band, web, steel, steel_dk = hx("#3b3f2c"), hx("#2a2c2e"), hx("#c4c8cc"), hx("#7d8186")
    for y in range(5, 13):
        px[5, y] = band
        px[10, y] = band
    for (x, y) in ((7, 4), (8, 4), (6, 3), (9, 3), (7, 2), (8, 2)):
        px[x, y] = web
    for (x, y) in ((7, 0), (8, 0), (6, 1), (9, 1)):
        px[x, y] = steel
    px[7, 1] = steel_dk
    px[8, 1] = steel_dk
    return im


def heavy_chute():
    """Tinted: three canopy bundles, one over two (a cluster's packs)."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    light, mid, edge = hx("#e8e8e8"), hx("#cfcfcf"), hx("#6e6e6e")
    for (ox, oy) in ((4, 2), (0, 8), (8, 8)):
        rows = {0: (1, 6), 1: (0, 7), 2: (0, 7), 3: (0, 7), 4: (0, 7), 5: (1, 6)}
        for y, (a, b) in rows.items():
            for x in range(a, b + 1):
                px[ox + x, oy + y] = light if (x + y) % 4 else mid
            px[ox + a, oy + y] = edge
            px[ox + b, oy + y] = edge
        for x in range(1, 7):
            px[ox + x, oy] = edge
            px[ox + x, oy + 5] = edge
    return im


def heavy_rig():
    """Untinted: a band round each bundle, the webbing gathered to one steel clevis."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    band, steel, steel_dk = hx("#3b3f2c"), hx("#c4c8cc"), hx("#7d8186")
    for (ox, oy) in ((4, 2), (0, 8), (8, 8)):
        for y in range(oy, oy + 6):
            px[ox + 3, y] = band
            px[ox + 4, y] = band
    for (x, y) in ((7, 0), (8, 0), (7, 1), (8, 1)):
        px[x, y] = steel
    px[7, 1] = steel_dk
    return im


def crate_chute():
    """Tinted: the chute bundle on the crate's lid, its lines to the corners."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    light, mid, edge = hx("#e8e8e8"), hx("#cfcfcf"), hx("#6e6e6e")
    for y in range(1, 6):
        for x in range(4, 12):
            px[x, y] = light if (x + y) % 4 else mid
    for x in range(4, 12):
        px[x, 1] = edge
        px[x, 5] = edge
    for y in range(1, 6):
        px[4, y] = edge
        px[11, y] = edge
    return im


def crate_wood():
    """Untinted: a plank crate with iron corners, the dark lines from the bundle to its top corners."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    plank, plank_dk, plank_hi, iron, line = hx("#9a7448"), hx("#6f5232"), hx("#b48a58"), hx("#8d9196"), hx("#2a2c2e")
    for y in range(7, 16):
        for x in range(1, 15):
            px[x, y] = plank_dk if y in (7, 11, 15) else (plank_hi if y in (8, 12) else plank)
    for y in range(7, 16):
        px[1, y] = plank_dk
        px[14, y] = plank_dk
        px[7, y] = plank_dk if y % 2 else plank
    for (x, y) in ((1, 7), (14, 7), (1, 15), (14, 15), (2, 7), (13, 7)):
        px[x, y] = iron
    for (x, y) in ((3, 6), (2, 6), (12, 6), (13, 6)):
        px[x, y] = line
    return im


def model(name, layer1):
    (RES / f"models/item/{name}.json").write_text(json.dumps(
        {"parent": "minecraft:item/generated",
         "textures": {"layer0": f"radaraddon:item/{name}", "layer1": f"radaraddon:item/{layer1}"}}, indent=2) + "\n",
        encoding="utf-8")


def main():
    (RES / "textures/entity").mkdir(parents=True, exist_ok=True)
    (RES / "textures/item").mkdir(parents=True, exist_ok=True)
    canopy().save(RES / "textures/entity/parachute_canopy.png")
    round_canopy().save(RES / "textures/entity/round_canopy.png")
    pack().save(RES / "textures/item/paraglider.png")
    straps().save(RES / "textures/item/paraglider_straps.png")
    round_pack().save(RES / "textures/item/parachute.png")
    round_straps().save(RES / "textures/item/parachute_straps.png")
    cargo_chute().save(RES / "textures/item/cargo_chute.png")
    cargo_rig().save(RES / "textures/item/cargo_chute_rig.png")
    heavy_chute().save(RES / "textures/item/heavy_cargo_chute.png")
    heavy_rig().save(RES / "textures/item/heavy_cargo_chute_rig.png")
    crate_chute().save(RES / "textures/item/airdrop_crate.png")
    crate_wood().save(RES / "textures/item/airdrop_crate_wood.png")
    model("paraglider", "paraglider_straps")
    model("parachute", "parachute_straps")
    model("cargo_chute", "cargo_chute_rig")
    model("heavy_cargo_chute", "heavy_cargo_chute_rig")
    model("airdrop_crate", "airdrop_crate_wood")
    print("canopy art written")


if __name__ == "__main__":
    main()
