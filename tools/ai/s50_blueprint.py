"""Convert the supplied unassembled S50 into the same two NBT formats as the ground vehicles.

Run python tools/ai/s50_blueprint.py /path/to/S50.vschem [--check].
The original stays outside the repository. Source coordinates are block cells, nose west.
"""
import argparse
import copy
import hashlib
import struct
from pathlib import Path

from jar_ai_blueprint import read_nbt, write_nbt
from truck_blueprint import ROOT, _t72_manager_tag, taov_root
from vmod_contraptions import read_vschem

SOURCE_SHA256 = 'd466784ba836236266cd40343f9cbe4cb5fd6d2368c6f51594ccf98ed8fc2f7c'
DATA = ROOT / 'src/main/resources/data/radaraddon'
GROUND = DATA / 'ground_blueprints/s50.nbt'
TAOV = DATA / 'ai_schematics/radaraddon-s50.nbt'
CORE = (-23, -1, 0)
CENTER = (-22, -1, 0)
MANAGER = (-21, -1, 0)
BASES = {
    (-22, -3, -3): ('north', -45),
    (-22, -3, 3): ('south', 45),
    (-11, -3, -4): ('north', 45),
    (-11, -3, 4): ('south', -45),
    (-18, 1, 0): ('east', 0),
}
AXES = ('minX', 'minY', 'minZ', 'maxX', 'maxY', 'maxZ')


def ints(values):
    return 9, (3, list(values))


def relative(pos, origin):
    return tuple(x - y for x, y in zip(pos, origin))


def glue_boxes(v, origin):
    """Create's Pos is an absolute bottom centre. From/To are relative half-open corners."""
    boxes = []
    horses = 0
    for group in v['entityData'][1].values():
        for entry in group[1][1]:
            entity = entry['entity'][1]
            if entity['id'][1] == 'minecraft:horse':
                horses += 1
                continue
            if entity['id'][1] != 'create:super_glue':
                raise ValueError('Unexpected entity in the S50 source')
            def vector(key):
                return [struct.unpack('>d', val)[0] for val in entity[key][1][1]]
            center = relative(vector('Pos'), origin)
            bounds = [a + d for corner in ('From', 'To') for a, d in zip(center, vector(corner))]
            if len(bounds) != 6 or not all(x.is_integer() for x in bounds):
                raise ValueError(f'Non-cell glue region {bounds}')
            boxes.append(tuple(map(int, bounds)))
    # One pair of glue entities shares a box in the VMod. Keep both.
    assert horses == 1 and len(boxes) == 18 and len(set(boxes)) == 17
    return boxes


def generate(source):
    raw = Path(source).read_bytes()
    if hashlib.sha256(raw).hexdigest() != SOURCE_SHA256:
        raise ValueError('S50.vschem SHA-256 mismatch. Refusing to replace bundled resources.')
    v = read_vschem(raw)
    assert len(v['gridData'][1]) == 1
    entries = next(iter(v['gridData'][1].values()))[1][1]
    cells = {tuple(b[k][1] for k in 'xyz'): b for b in entries}
    assert len(cells) == len(entries) == 1240
    palette = v['blockPalette'][1][1]
    extra = v['extraBlockData'][1][1]
    low, high = tuple(map(min, zip(*cells))), tuple(map(max, zip(*cells)))
    origins, bases, states, blocks = set(), set(), [], []
    for pos, cell in sorted(cells.items()):
        state = palette[cell['pid'][1]]
        name = state['Name'][1]
        edi = cell['edi'][1]
        tag = copy.deepcopy(extra[edi]) if edi >= 0 else None
        if tag is not None:
            origins.add(relative([tag.pop(k)[1] for k in 'xyz'], pos))
            for k in ('KineticPos', 'Source', 'Network', 'UUID'):
                tag.pop(k, None)
        if pos in (CENTER, MANAGER):
            assert name == 'railways:riveted_locometal' and tag is None
            assert all(tuple(p + d * (i == j) for j, p in enumerate(pos)) in cells
                       for i in range(3) for d in (-1, 1))
            key = 'ai_schematic' if pos == CENTER else 'ai_manager'
            state = {'Name': (8, 'taov_core:' + key), 'Properties': (10, {'facing': (8, 'west')})}
            tag = _t72_manager_tag() if pos == MANAGER else {
                'id': (8, 'vscontrolcraft:ai_schematic'),
                'saveloads': (10, {'name': (10, {'value': (8, 's50')}),
                                   'namespace': (10, {'value': (8, 'radaraddon')})}),
            }
        elif name == 'radaraddon:ground_ai_core':
            assert pos == CORE and state['Properties'][1]['facing'][1] == 'west'
            tag['DriveModel'] = (8, 's50')
        elif name == 'radaraddon:limb_base':
            facing, angle = BASES[pos]
            assert state['Properties'][1]['facing'][1] == facing
            assert not tag['LimbAssembled'][1] and not tag['LimbParts'][1][1]
            # The initial assembly scans the original axis-aligned cells, then applies this angle.
            tag['mountYawDeg'] = (5, struct.pack('>f', angle))
            bases.add(pos)
        if state not in states:
            states.append(state)
        block = {'pos': ints(relative(pos, low)), 'state': (3, states.index(state))}
        if tag is not None:
            block['nbt'] = (10, tag)
        blocks.append(block)
    assert bases == set(BASES) and len(origins) == 1
    boxes = glue_boxes(v, origins.pop())
    assert all(low[i] <= b[i] < b[i + 3] <= high[i] + 1 for b in boxes for i in range(3))
    assert not any(all(b[i] <= p[i] < b[i + 3] for i in range(3))
                   for b in boxes for p in (CORE, CENTER, MANAGER, *BASES))
    # GroundTankBuild accepts inclusive cell coordinates, TAOV accepts half-open boxes.
    glue = [ints(x - low[i % 3] - int(i >= 3) for i, x in enumerate(b))[1] for b in boxes]
    core = relative(CORE, low)
    size = tuple(h - l + 1 for h, l in zip(high, low))
    meta = {'version': (3, 1), 'kind': (8, 'stalker'), 'core': ints(core), 'mount': ints(core),
            'tel': ints((core[0], 0, core[2])), 'profileStep': (3, 5), 'glue': (9, (9, glue)),
            'comAll': (9, (5, [struct.pack('>f', v) for v in (0., size[1] / 2, 0.)]))}
    root = {'DataVersion': (3, 3465), 'size': ints(size), 'palette': (9, (10, states)),
            'blocks': (9, (10, blocks)), 'gv': (10, meta)}
    taov = taov_root(root, 's50')
    tg = taov['schematicsContent'][1]['super_glue'][1]
    tg['count'] = (4, len(boxes))
    for j, box in enumerate(boxes):
        tg[f'element_{j}'] = (10, {k: (6, struct.pack('>d', x - CENTER[i % 3]))
                                   for i, (k, x) in enumerate(zip(AXES, box))})
    return root, taov


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path, help='Original S50.vschem')
    parser.add_argument('--check', action='store_true', help='Compare both resources without modifying them')
    args = parser.parse_args()
    for path, root in zip((GROUND, TAOV), generate(args.source)):
        if not args.check:
            path.write_bytes(write_nbt('', root))
        if read_nbt(path.read_bytes()) != ('', root):
            raise ValueError(f'{path.name} differs from the S50 source conversion')
    print('S50 OK: 1240 blocks, 5 bases, 18 glue boxes, GV and TAOV verified')


if __name__ == '__main__':
    main()
