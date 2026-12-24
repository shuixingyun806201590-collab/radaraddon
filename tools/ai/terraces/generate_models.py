"""Generate statically baked cut terrain; no per-frame or per-cell model building."""
from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[3] / 'src/main'
assets = root / 'resources/assets/radaraddon'
palette = root / 'java/com/yourname/radaraddon/worldgen/continent/TerracePalette.java'
materials = re.findall(r'add\(registry, "(\w+)", Blocks\.', palette.read_text('utf8'))


def store(file, obj):
    file.parent.mkdir(exist_ok=True, parents=True)
    file.write_bytes((json.dumps(obj, indent=2) + '\n').encode())


def shape(h, grass):
    def cube(overlay):
        faces = {}
        for side in ('up', 'down', 'east', 'west', 'north', 'south'):
            horizontal = side not in ('up', 'down')
            if overlay and not horizontal:
                continue
            tex = 'overlay' if overlay else ('side' if horizontal else side)
            face = {'texture': '#' + tex, 'uv': [0, 0, 16, h if horizontal else 16]}
            # Xaero and DH resolve the UP group before particles/side quads.
            # Each cap ends below y=16, so its UP occlusion shape is empty:
            # Minecraft still draws this face under an overhanging full block.
            face['cullface'] = side
            if overlay or (grass and side == 'up'):
                face['tintindex'] = 0
            faces[side] = face
        return {'from': [0, 0, 0], 'to': [16, h, 16], 'faces': faces}
    model = {'parent': 'minecraft:block/block', 'elements': [cube(False)]}
    if grass:
        model['render_type'] = 'minecraft:cutout_mipped'
        model['elements'].append(cube(True))
    return model


def textures(base):
    top = side = bottom = 'snow' if base == 'snow_block' else base
    if base in ('grass_block', 'podzol', 'mycelium'):
        top, side, bottom = base + '_top', base + '_side', 'dirt'
    if base in ('sandstone', 'red_sandstone'):
        top, bottom = base + '_top', base + '_bottom'
    if base == 'deepslate':
        top = bottom = 'deepslate_top'
    tex = dict(particle=side, up=top, side=side, down=bottom)
    if base == 'grass_block':
        tex['overlay'] = 'grass_block_side_overlay'
    return {k: 'minecraft:block/' + t for k, t in tex.items()}


for n in range(1, 8):
    for cover in ('grass', 'cut'):
        store(assets / f'models/block/terrace/{cover}_{n}.json', shape(n * 2, cover == 'grass'))
for material in materials:
    group = 'grass' if material == 'grass_block' else 'cut'
    states = {}
    for n in range(1, 8):
        name = f'block/terrace/{material}_{n}'
        states[f'layers={n}'] = {'model': 'radaraddon:' + name}
        store(assets / f'models/{name}.json',
              dict(parent=f'radaraddon:block/terrace/{group}_{n}', textures=textures(material)))
    store(assets / f'blockstates/terrace_{material}.json', dict(variants=states))
