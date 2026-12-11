"""Convert the supplied single-hull VMod truck into an unarmed ground test blueprint.
Keeps original block orientation/materials; the source file is never modified.
Usage: python tools/ai/truck_blueprint.py [--check]
"""
from pathlib import Path
import copy
import sys
from vmod_contraptions import read_vschem
from jar_ai_blueprint import write_nbt, read_nbt

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'tools/ai/fixtures/truck.vschem'
OUTPUT = ROOT / 'src/main/resources/data/radaraddon/ground_blueprints/truck.nbt'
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
    # tel is just the unarmed hull's placement anchor; minimum block Y starts above the ground.
    anchor = (core[0], 0, core[2])
    root = {'DataVersion': (3, 3465), 'size': ints(tuple(hi[i]-lo[i]+1 for i in range(3))),
            'palette': (9, (10, palette)), 'blocks': (9, (10, blocks)),
            'gv': (10, {'version': (3, 1), 'kind': (8, 'unarmed'), 'core': ints(core),
                        'tel': ints(anchor), 'mount': ints(core), 'glue': (9, (9, [])),
                        'profileStep': (3, 5)})}
    return root


if __name__ == '__main__':
    root = generate()
    if '--check' in sys.argv:
        assert read_nbt(OUTPUT.read_bytes())[1] == root, 'Bundled truck differs from source conversion'
    else:
        OUTPUT.parent.mkdir(parents=True, exist_ok=True)
        OUTPUT.write_bytes(write_nbt('', root))
    print('PASS truck: original blocks + 1 core; 6 tyres; front axle +X; source/material NBT preserved')
