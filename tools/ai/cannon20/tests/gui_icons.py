"""Forge 1.20.1 GUI uses one front face. The other views keep their original OBJ."""
from hashlib import sha256
import json

import resources as r


# Canonical base JSON from 3f5167c70a97, including all item transforms and parents.
# Keep these fixtures independent of both the worktree and Git's local history.
BASES = {
    'belly_turret_cannon_30mm': '2297a5d1f736718e',
    'aircraft_hmg_127mm': '4e04d15acdd92d49',
    'aircraft_cannon_20mm': '23971746a4d9cbd2',
    'aircraft_cannon_30mm': '273ccdd883bbe15f',
    'aircraft_cannon_rotary_20mm': 'eb6ab1a5d0e4b587',
    'heavy_rotary_cannon_30mm': '1d48d986ba287e92',
    'twin_autocannon_30mm': 'bf37f79552ce728a',
    'aircraft_cannon_40mm': '808b44d14196c08f',
    'aircraft_cannon_57mm': 'c6d0af11ff2c187a',
    'aircraft_cannon_75mm': '436610682fd71f63',
    'kg110_bomb_bay': 'cfa2b83a6a53eaac',
}


def main():
    folder = 'item/cannon_gui'
    r.require(set(BASES) == set(r.GUNS) | {'kg110_bomb_bay'}, 'missing GUI fixture')
    distinct = set()
    faces = 0
    for name, digest in BASES.items():
        item = r.load(r.ASSETS / f'models/item/{name}.json')
        r.require(item['loader'] == 'forge:separate_transforms'
                  and set(item['perspectives']) == {'gui'}, name + ': perspective routing')
        base = item['base']
        canonical = json.dumps(base, sort_keys=True, separators=(',', ':')).encode()
        r.require(base['loader'] == 'forge:obj' and sha256(canonical).hexdigest()[:16] == digest,
                  name + ': original model or transform changed')
        obj = r.ASSETS / base['model'].removeprefix(r.NS)
        count = sum(line.startswith('f ') for line in r.read(obj).splitlines())
        r.require(count >= 300, name + ': high-detail mesh missing')
        faces += count

        gui = item['perspectives']['gui']
        r.require(not {'loader', 'parent', 'display', 'overrides'} & gui.keys(), name + ': GUI model fallback')
        plane, = gui['elements']
        r.require(plane['from'] == [0, 0, 8] and plane['to'] == [16, 16, 8]
                  and plane['faces'] == {'south': {'uv': [0, 0, 16, 16], 'texture': '#icon'}},
                  name + ': GUI must use one front-facing quad')
        r.require(gui['textures']['icon'] == f'{r.NS}{folder}/{name}', name + ': icon mapping')
        pixels = r.png(name, folder)
        # After inflation each 64px RGBA row contains a filter byte and 256 channel bytes.
        r.require(len(pixels) == 64 * 257 and any(pixels), name + ': invalid or empty icon')
        distinct.add(pixels)
    r.require(len(distinct) == len(BASES), 'duplicate GUI texture')
    print(f'GUI_ICONS PASS items={len(BASES)} source_obj_faces={faces} gui_quads={len(BASES)} '
          f'original_bases={len(BASES)} distinct_icons={len(distinct)}')


if __name__ == '__main__':
    main()
