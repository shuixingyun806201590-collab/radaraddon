"""Bake only the painted metal and gasket swatches of the shared 4x4 tank atlas."""
import argparse
from pathlib import Path

from PIL import Image

ATLAS = Path(__file__).resolve().parents[3] / 'src/main/resources/assets/radaraddon/textures/block/tank_plate.png'

# Base, machined lip and recessed line. The bevel and band meshes have their
# own swatches so the narrowest facets need no painted outline.
OLIVE = ('#58634B', '#6D7A5E', '#3F4836')
STEEL = ('#A8B1BC', '#C5CDD6', '#7A828C')
COLD = ('#6B727B', '#848D98', '#4A5058')
GASKET = ('#30353B', '#444A52', '#20242A')
BORE = ('#181A1E', '#30353B', '#121417')

# Runs are (x, y, width, height) in the existing 16 texel tile. The first
# two columns feed cylindrical facets. Keep them plain so seams do not repeat
# around the tube or introduce a ring every time the sleeve UV restarts.
SWATCHES = {
    0:  (OLIVE, ((5, 2, 1, 7), (3, 10, 1, 1)), ((4, 2, 1, 7),)),  # jacket
    1:  (GASKET, ((3, 2, 1, 6),), ((5, 2, 1, 6),)),
    2:  ((OLIVE[1], OLIVE[0], OLIVE[2]), ((4, 1, 1, 8),), ((6, 1, 1, 8),)),
    3:  ((OLIVE[2], OLIVE[1], OLIVE[0]), ((4, 2, 1, 3),), ((3, 2, 1, 8),)),
    4:  (STEEL, ((2, 1, 1, 12),), ((5, 1, 1, 12),)),  # exposed rails
    5:  (COLD, ((4, 2, 1, 9), (2, 3, 1, 1), (2, 9, 1, 1)), ((5, 2, 1, 9),)),
    6:  (STEEL, ((3, 1, 1, 13),), ((6, 1, 1, 10),)),  # piston rods
    7:  (BORE, ((5, 2, 1, 4),), ((4, 2, 1, 4),)),
    13: (OLIVE, ((3, 3, 6, 1), (3, 7, 1, 1), (8, 7, 1, 1)), ((3, 4, 6, 1),)),  # shield
}


def bake(atlas):
    if atlas.mode != 'RGBA' or atlas.size != (64, 64):
        raise ValueError('Unexpected tank atlas format')
    result = atlas.copy()
    for index, (colors, lips, grooves) in SWATCHES.items():
        x, y = index % 4 * 16, index // 4 * 16
        tile = Image.new('RGBA', (16, 16), colors[0])
        for color, runs in zip(colors[1:], (lips, grooves)):
            for u, v, w, h in runs:
                assert min(w, h) == 1 and 2 <= u < u+w <= 16 and 0 <= v < v+h <= 16
                tile.paste(color, (u, v, u+w, v+h))
        counts = tile.getcolors()
        assert len(counts) == 3 and max(count for count, _ in counts) >= 230
        assert tile.crop((0, 0, 2, 16)).getcolors()[0][0] == 32
        result.paste(tile, (x, y))
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='check the committed texture without writing')
    args = parser.parse_args()
    with Image.open(ATLAS) as old:
        new = bake(old)
        changed = old.tobytes() != new.tobytes()
    if changed:
        if args.check:
            raise SystemExit('tank_plate.png needs regeneration')
        new.save(ATLAS)
    print(f'{ATLAS.name} OK: {len(SWATCHES)} x 16x16 swatches, 3 shades, 1 px cuts, flat tube UV strips')
