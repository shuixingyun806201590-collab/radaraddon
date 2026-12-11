"""Convert the supplied single-hull VMod truck into an unarmed ground test blueprint.
Keeps original block orientation/materials; the source file is never modified.
Usage: python tools/ai/truck_blueprint.py [--check]
"""
from pathlib import Path
import copy
import sys
import struct
from ifv_blueprint import _t72_manager_tag
from rotate_ai_blueprint import pack
from vmod_contraptions import read_vschem
from jar_ai_blueprint import write_nbt, read_nbt

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'tools/ai/fixtures/truck.vschem'
OUTPUT = ROOT / 'src/main/resources/data/radaraddon/ground_blueprints/truck.nbt'
TAOV = ROOT / 'src/main/resources/data/radaraddon/ai_schematics/radaraddon-truck.nbt'
CORE = (2, -2, -1)  # vacant cabin cell; no original block is replaced


def generate():
    vs = read_vschem(SOURCE.read_bytes())
    assert len(vs['gridData'][1]) == 1, 'Multi-hull import needs constraint remapping'
    assert all(not e[1][1] for e in vs['entityData'][1].values()), 'Do not silently drop entities'
    palette = copy.deepcopy(vs['blockPalette'][1][1])
    entries = next(iter(vs['gridData'][1].values()))[1][1]
    coords = [tuple(b[k][1] for k in ('x', 'y', 'z')) for b in entries]
    assert CORE not in coords
    lo = tuple(min(p[i] for p in coords) for i in range(3))
    hi = tuple(max(p[i] for p in coords) for i in range(3))
    offset = lambda p: tuple(p[i] - lo[i] for i in range(3))
    ints = lambda p: (9, (3, list(p)))
    # Cabin/front axle is +X. Original tyres point -X, making the rear tandem steer.
    # Reverse facing AND side together: hub/outboard positions stay exactly the same.
    for state in palette:
        if state['Name'][1] == 'radaraddon:car_tire_medium':
            props = state['Properties'][1]
            assert props['facing'][1] == 'west'
            props['facing'] = (8, 'east')
            props['side'] = (8, {'left': 'right', 'right': 'left'}[props['side'][1]])
    blocks = []
    tyres = []
    for entry, original in zip(entries, coords):
        pos = offset(original)
        pid = entry['pid'][1]
        block = {'pos': ints(pos), 'state': (3, pid)}
        if palette[pid]['Name'][1] == 'radaraddon:car_tire_medium':
            tyres.append(original)
        extra = entry['edi'][1]
        if extra >= 0:
            tag = copy.deepcopy(vs['extraBlockData'][1][1][extra])
            # Runtime Create references belong to the old shipyard, not the imported hull.
            for key in ('x', 'y', 'z', 'KineticPos', 'Source', 'Network'):
                tag.pop(key, None)
            block['nbt'] = (10, tag)
        blocks.append(block)
    assert len(tyres) == 6 and sorted(set(p[0] for p in tyres)) == [-4, -2, 3]
    assert sorted(set(p[2] for p in tyres)) == [-2, 1]
    core = offset(CORE)
    palette.append({'Name': (8, 'radaraddon:ground_ai_core'), 'Properties': (10, {'facing': (8, 'east')})})
    blocks.append({'pos': ints(core), 'state': (3, len(palette)-1), 'nbt': (10, {'DriveModel': (8, 'truck')})})
    for original, name, tag in (
            ((-1, 0, 0), 'taov_core:ai_schematic', {'id': (8, 'vscontrolcraft:ai_schematic'),
                'saveloads': (10, {'name': (10, {'value': (8, 'truck')}), 'namespace': (10, {'value': (8, 'radaraddon')})})}),
            ((0, 0, 0), 'taov_core:ai_manager', _t72_manager_tag())):
        assert original not in coords and original != CORE
        palette.append({'Name': (8, name), 'Properties': (10, {'facing': (8, 'west')})})
        blocks.append({'pos': ints(offset(original)), 'state': (3, len(palette)-1), 'nbt': (10, tag)})
    # Conservative initial drop clearance; true mass is rebaselined after TAOV has loaded all BEs.
    # tel is just the unarmed hull's placement anchor; minimum block Y starts above the ground.
    anchor = (core[0], 0, core[2])
    root = {'DataVersion': (3, 3465), 'size': ints(tuple(hi[i]-lo[i]+1 for i in range(3))),
            'palette': (9, (10, palette)), 'blocks': (9, (10, blocks)),
            'gv': (10, {'version': (3, 1), 'kind': (8, 'unarmed'), 'core': ints(core),
                        'tel': ints(anchor), 'mount': ints(core), 'glue': (9, (9, [])),
                        'profileStep': (3, 5), 'comAll': (9, (5, [struct.pack('>f', v) for v in (0., 4.5, 0.)]))})}
    return root


def taov_root(root):
    pal = root['palette'][1][1]
    blocks = root['blocks'][1][1]
    center = next(b['pos'][1][1] for b in blocks if pal[b['state'][1]]['Name'][1] == 'taov_core:ai_schematic')
    data, tags, ys = {}, {}, []
    for i, block in enumerate(blocks):
        off = tuple(block['pos'][1][1][j] - center[j] for j in range(3))
        extra = -1
        if 'nbt' in block:
            tag = copy.deepcopy(block['nbt'][1]);extra = len(tags)
            for key, val in zip(('x', 'y', 'z'), off): tag[key] = (3, val)
            tags['element_'+str(extra)] = (10, tag)
        data[str(i)] = (10, {'pos': (4, pack(*off)), 'paletteId': block['state'], 'extraDataId': (3, extra)})
        ys.append(off[1])
    data['size'] = (3, len(blocks));tags['count'] = (4, len(tags))
    palette = {str(i): (10, state) for i, state in enumerate(pal)};palette['size'] = (3, len(pal))
    return {'schematicsKey': (10, {'namespace': (8, 'radaraddon'), 'name': (8, 'truck')}),
            'schematicsContent': (10, {'block_data': (10, data), 'offset_palette': (10, palette),
                'saved_be_tags': (10, tags), 'super_glue': (10, {'count': (4, 0)}),
                'y_bound': (10, {'first': (10, {'value': (3, min(ys)-1)}), 'second': (10, {'value': (3, max(ys)+2)})}),
                'old': (10, {'value': (4, 0)}), 'oldChunkCenter': (10, {'value': (4, 0)}),
                'mass': (10, {'value': (6, struct.pack('>d', len(blocks)*1000.))})})}


if __name__ == '__main__':
    root = generate()
    if '--check' in sys.argv:
        assert read_nbt(OUTPUT.read_bytes())[1] == root, 'Bundled truck differs from source conversion'
        assert read_nbt(TAOV.read_bytes())[1] == taov_root(root)
    else:
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        OUTPUT.write_bytes(write_nbt('', root))
        TAOV.write_bytes(write_nbt('', taov_root(root)))
    print('PASS truck: original blocks + core/TAOV manager/schematic; 6 tyres; front axle +X; source/material NBT preserved')
