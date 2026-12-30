"""Bake the gun finish without altering the shared seat and optics sheet."""
import argparse
from pathlib import Path

from PIL import Image, ImageColor

BASE = Path(__file__).resolve().parents[3] / 'src/main/resources/assets/radaraddon/textures/block/tank_plate.png'

ATLAS = BASE.with_name('tank_gun_finish.png')

# Base, machined lip and recessed line. The bevel and band meshes have their
# own swatches so the narrowest facets need no painted outline.
OLIVE = ('#58634B', '#6D7A5E', '#3F4836')
STEEL = ('#A8B1BC', '#C5CDD6', '#7A828C')
COLD = ('#6B727B', '#848D98', '#4A5058')
GASKET = ('#30353B', '#444A52', '#20242A')
BORE = ('#181A1E', '#30353B', '#121417')

# Runs are (x, y, width, height) within each 16 px swatch.
SWATCHES = {
    0:  (OLIVE, ((5, 2, 1, 7), (3, 10, 1, 1)), ((4, 2, 1, 7),)),  # jacket
    1:  (GASKET, ((3, 2, 1, 6),), ((5, 2, 1, 6),)),
    2:  ((OLIVE[1], OLIVE[0], OLIVE[2]), ((4, 1, 1, 8),), ((6, 1, 1, 8),)),
    3:  ((OLIVE[2], OLIVE[1], OLIVE[0]), ((4, 2, 1, 3),), ((3, 2, 1, 8),)),
    4:  (STEEL, ((2, 1, 1, 12),), ((5, 1, 1, 12),)),  # exposed rails
    5:  (COLD, ((4, 2, 1, 9), (2, 3, 1, 1), (2, 9, 1, 1)), ((5, 2, 1, 9),)),
    6:  (STEEL, ((3, 1, 1, 13),), ((6, 1, 1, 10),)),  # piston rods
    7:  (BORE, ((5, 2, 1, 4),), ((4, 2, 1, 4),)),
    14: (COLD, (), ()),  # carbon on the muzzle sleeve
    13: (OLIVE, ((3, 3, 6, 1), (3, 7, 1, 1), (8, 7, 1, 1)), ((3, 4, 6, 1),)),  # shield
}


# 16-pixel stepped brush marks. Broad, interlocking patches keep the green enamel matte.
ROWS = (
    '4443333222112233', '3355544332223334', '3223344433554433', '2233344223332222',
    '3332244332111223', '4443332211233344', '3334443334433333', '2233344455543322',
    '2223334443332222', '3332223332221123', '4433222111333344', '5554433322333445',
    '3333444433344333', '3223333445554433', '2221122233333322', '3343333222334443',
)


def finish(index, color):
    tile = Image.new('RGBA', (16, 16))
    for v, row in enumerate(ROWS):
        for u, step in enumerate(row):
            # The barrel runs along V, including the sliding chrome rods.
            base = ImageColor.getrgb(color)
            if index == 14:
                base = ImageColor.getrgb(('#26292E', '#383D49', '#474D58', '#575F69')[min(3,max(0,v-7))])
            delta = (int(step) - 3)*.03
            if index in (4, 6):
                delta = (.04, .13, .03, -.08, -.15, -.06, .18, .05)[u%8] + delta*.5
            elif index in (0, 13):
                delta += (0, .01, -.01, 0)[u%4] if abs(delta)<.05 else 0
            tile.putpixel((u,v), tuple(round(c*(1+delta)) for c in base)+(255,))
    return tile


def bake(atlas):
    if atlas.mode != 'RGBA' or atlas.size != (64, 64):
        raise ValueError('Unexpected tank atlas format')
    result = atlas.copy()
    for index, (colors, lips, grooves) in SWATCHES.items():
        x, y = index % 4 * 16, index // 4 * 16
        tile = finish(index, colors[0])
        for color, runs in zip(colors[1:], (lips, grooves)):
            for u, v, w, h in runs:
                assert min(w, h) == 1 and 2 <= u < u+w <= 16 and 0 <= v < v+h <= 16
                tile.paste(color, (u, v, u+w, v+h))
        result.paste(tile, (x, y))
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true', help='check the committed texture without writing')
    args = parser.parse_args()
    with Image.open(BASE) as source:
        new = bake(source)
    if args.check:
        with Image.open(ATLAS) as old:
            if old.tobytes() != new.tobytes():
                raise SystemExit(f'{ATLAS.name} needs regeneration')
    else:
        new.save(ATLAS)
    print(f'{ATLAS.name}: {len(SWATCHES)} x 16x16 swatches, ordered enamel and brushed steel')
