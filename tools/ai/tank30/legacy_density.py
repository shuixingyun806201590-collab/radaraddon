"""Normalize only the active legacy attachments. Use --check for a read-only face audit."""
import argparse
from itertools import product
import json
import math
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[3] / 'src/main/resources/assets/radaraddon'
ACTIVE = ('cannonturret', 'heavycannonweaponstation', 'heavycannonweaponstationbarrel', 'rotarycannonbarrel')
AXES = {'north': (0, 1), 'south': (0, 1), 'west': (2, 1), 'east': (2, 1),
        'up': (0, 2), 'down': (0, 2)}


def spans(element, side, face):
    xyz = [abs(b - a) for a, b in zip(element['from'], element['to'])]
    rotation = element.get('rotation', {})
    if rotation.get('rescale'):
        axis = 'xyz'.index(rotation['axis'])
        factor = 1 / math.cos(math.radians(rotation['angle']))
        xyz = [d if i == axis else d * factor for i, d in enumerate(xyz)]
    axes = AXES[side]
    if face.get('rotation', 0) % 180:
        axes = axes[::-1]
    return tuple(xyz[i] for i in axes)


def interval(a, b, width, limit):
    # Retain flips. Try the original centre, then anchored edges or nearby whole pixels.
    lo, hi = sorted((a, b))
    start = (lo + hi - width) / 2
    for x in dict.fromkeys([start, lo, hi - width] + [start + i for i in (-1, 1, -2, 2, -3, 3)]):
        x = round(max(0, min(limit - width, x)), 7)
        y = round(x + width, 7)
        yield (x, y) if a < b else (y, x)


def opaque(image, rect):
    (x, u), (y, v) = rect
    return image.crop((math.floor(min(x, u)), math.floor(min(y, v)),
                       math.ceil(max(x, u)), math.ceil(max(y, v)))).getextrema()[3][0] == 255


def fit(image, old, size):
    # Never introduce transparent texels. Prefer local samples in the same material.
    def sample(rect, i, j):
        return image.getpixel(tuple(int(a + (b - a) * f) for (a, b), f in zip(rect, (i, j))))

    def score(rect):
        cost = sum((sum(a) - sum(b)) ** 2 for a, b in zip(old, rect))
        for i, j in product((.1, .3, .5, .7, .9), repeat=2):
            cost += sum(abs(c - d) for c, d in zip(sample(old, i, j), sample(rect, i, j))) / 25
        return cost

    candidates = [interval(*pair, span, limit) for pair, span, limit in zip(old, size, image.size)]
    return min((rect for rect in product(*candidates) if opaque(image, rect)), key=score)


def audit(name, check):
    model = json.loads((ROOT / 'models/block' / (name + '.json')).read_bytes())
    path = ROOT / 'models' / (model['parent'].split(':')[1] + '.json')
    src = path.read_bytes()
    obj = json.loads(src)
    surfaces, changed, densities = {}, 0, []
    for element in obj['elements']:
        for side, face in element['faces'].items():
            texture = model['textures'][face['texture'][1:]]
            if texture not in surfaces:
                png = ROOT / 'textures' / (texture.split(':')[1] + '.png')
                meta = png.with_suffix('.png.mcmeta')
                if meta.exists():
                    assert not json.loads(meta.read_bytes()).get('texture', {}).get('blur', False)
                surfaces[texture] = Image.open(png).convert('RGBA')
            image = surfaces[texture]
            size = spans(element, side, face)
            uv = face['uv']
            pixels = tuple(tuple(uv[i + j] * dim / 16 for j in (0, 2)) for i, dim in enumerate(image.size))
            if not check and any(abs(abs(a-b)-d) > 1e-6 for (a,b), d in zip(pixels, size)):
                pixels = fit(image, pixels, size)
                changed += 1
                for j, i in product(range(2), repeat=2):
                    val = round(pixels[i][j] * 16 / image.size[i], 7)
                    uv[2*j+i] = int(val) if val.is_integer() else val
            assert all(0 <= x <= 16 for x in uv) and opaque(image, pixels), (name, side, uv)
            for i, d in enumerate(size):
                density = abs(uv[i] - uv[i+2]) * image.size[i] / d
                assert abs(density - 16) < .001, (name, side, uv, density)
                densities.append(density)
    if changed:
        # Keep the original JSON layout and line endings. Only UV numbers may differ.
        text = json.dumps(obj, ensure_ascii=False, indent=2)
        if src.endswith(b'\n'):
            text += '\n'
        path.write_bytes(text.replace('\n', '\r\n' if b'\r\n' in src else '\n').encode())
    print(f'{name}: {len(densities)//2} faces, {min(densities):.4f}..{max(densities):.4f} texels/block, '
          f'nearest, opaque, {changed} adjusted')
    return len(densities) // 2


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    count = sum(audit(name, args.check) for name in ACTIVE)
    print(f'OK: {count} faces, {count*2} spans')
