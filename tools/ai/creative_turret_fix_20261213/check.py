#!/usr/bin/env python3
"""Check real bundled turret glue connectivity from TAOV's single-mount anchor.

This decodes production NBT and uses the Create 0.5.1.j glue adjacency rule.
It is a resource/assembly-graph regression, not a Minecraft/VS/TAOV game run.
Use --baseline-ref to substitute old N90M resources while keeping these checks.
"""
import argparse
import hashlib
import json
import struct
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
sys.path.insert(0, str(ROOT / 'tools/ai'))
from jar_ai_blueprint import read_nbt
from rotate_ai_blueprint import unpack
from vmod_contraptions import read_vschem

DATA = Path('src/main/resources/data/radaraddon')
MOUNT = 'createbigcannons:cannon_mount'
COMPANION = 'taov_core:cannon_companion'
CONTROLLERS = {'taov_core:ai_schematic', 'taov_core:ai_manager', 'radaraddon:ground_ai_core'}
DIRECTIONS = ((1,0,0), (-1,0,0), (0,1,0), (0,-1,0), (0,0,1), (0,0,-1))
AXES = ('minX', 'minY', 'minZ', 'maxX', 'maxY', 'maxZ')


def add(a, b):
    return tuple(x+y for x,y in zip(a,b))


def unique(cells, name):
    found = [p for p,(state,_) in cells.items() if state['Name'][1] == name]
    assert len(found) == 1, (name, found)
    return found[0]


def native(root):
    c = root['schematicsContent'][1]
    palette, tags = c['offset_palette'][1], c['saved_be_tags'][1]
    cells = {}
    for k,(_,b) in c['block_data'][1].items():
        if k == 'size':
            continue
        pos = unpack(b['pos'][1])
        assert pos not in cells
        tag = tags.get('element_'+str(b['extraDataId'][1]), (10,{}))[1]
        cells[pos] = palette[str(b['paletteId'][1])][1], tag
    glue = c['super_glue'][1]
    boxes = [tuple(struct.unpack('>d', glue['element_'+str(i)][1][axis][1])[0]
                   for axis in AXES) for i in range(glue['count'][1])]
    return cells, boxes


def ground(root):
    cells = {tuple(b['pos'][1][1]): (root['palette'][1][1][b['state'][1]],
                                   b.get('nbt',(10,{}))[1]) for b in root['blocks'][1][1]}
    # GroundBlueprint's inclusive block corners are expanded by GroundTankBuild.
    boxes = [tuple(v+(1 if i>=3 else 0) for i,v in enumerate(box))
             for _,box in root['gv'][1]['glue'][1][1]]
    return cells, boxes


def capture(cells, boxes):
    mount, companion = unique(cells, MOUNT), unique(cells, COMPANION)
    state, tag = cells[companion]
    props = state['Properties'][1]
    assert props['facing'] == (8,'up')
    assert props['axis_along_first'][1] in ('true','false') and props['flipped'][1] in ('true','false')
    # OnShipBlockEntity.leftDirection for UP: first axis -> WEST, otherwise
    # NORTH, reversed by FLIPPED. Validate the live block-state relation too;
    # a stale saved mount_pos must not conceal a companion facing elsewhere.
    left = (-1,0,0) if props['axis_along_first'][1] == 'true' else (0,0,-1)
    if props['flipped'][1] == 'true':
        left = tuple(-value for value in left)
    assert add(companion,left) == mount, 'Companion block state points away from the actual mount'
    mounts = tag['saveloads'][1]['mount_pos'][1]
    assert mounts['count'][1] == 1, 'This check covers TAOV single-mount companions'
    assert add(companion, unpack(mounts['element_0'][1]['value'][1])) == mount
    # CannonCompanionBlockEntity: assemblePosition = companion.relative(left)
    # for a single mount. BearingContraption adds facing once more.
    anchor = add(mount, (0,1,0))
    assert anchor in cells, ('Missing bearing anchor', anchor)
    guns = {p for p,(s,_) in cells.items()
            if s['Name'][1].startswith('createbigcannons:') and p != mount}
    # GroundTaovTurret.bringUp assembles CBC first, so those blocks have left
    # the ship before the companion searches its separately moving shell.
    available = cells.keys() - guns - {mount, companion}
    seen, queue = set(), [anchor]
    while queue:
        pos = queue.pop()
        if pos in seen or pos not in available:
            continue
        seen.add(pos)
        for delta in DIRECTIONS:
            neighbour = add(pos, delta)
            if any(all(box[i] <= pos[i]+.5 < box[i+3]
                       and box[i] <= neighbour[i]+.5 < box[i+3] for i in range(3)) for box in boxes):
                queue.append(neighbour)
    assert not any(cells[p][0]['Name'][1] in CONTROLLERS for p in seen), 'Moving shell captured a hull controller'
    drive = {cells[p][0]['Name'][1] for p in seen
             if any(word in cells[p][0]['Name'][1] for word in ('track_', 'car_tire', 'wheel', 'landing_gear'))}
    assert not drive, ('Moving shell captured hull running gear', sorted(drive))
    assert not (seen & guns), 'Shell captured CBC gun blocks'
    return seen, guns, anchor


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--baseline-ref')
    ap.add_argument('--output', type=Path)
    args = ap.parse_args()
    evidence = {'scope': __doc__.strip(), 'baseline_ref': args.baseline_ref,
                'check_sha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
                'source_sha256': {}, 'checks': [], 'result': 'FAIL'}

    def read(path, baseline=False):
        raw = (subprocess.run(['git','show',args.baseline_ref+':'+path.as_posix()],
                              cwd=ROOT, check=True, capture_output=True).stdout
               if baseline and args.baseline_ref else (ROOT/path).read_bytes())
        evidence['source_sha256'][path.as_posix()] = hashlib.sha256(raw).hexdigest()
        return read_nbt(raw)[1]

    def record(name, cells, boxes, seen, guns, anchor):
        evidence['checks'].append({'name': name, 'blocks': len(cells), 'glue_regions': len(boxes),
                                  'bearing_anchor': anchor, 'shell_blocks': len(seen), 'cbc_blocks': len(guns),
                                  'shell_positions': sorted(seen)})

    try:
        cells, boxes = native(read(DATA/'ai_schematics/default-T72.nbt'))
        seen, guns, anchor = capture(cells, boxes)
        record('working T72 reference', cells, boxes, seen, guns, anchor)
        assert len(seen) == 18 and len(guns) == 8, 'Working reference assembly graph changed'

        manifest = json.loads((ROOT/'tools/ai/fixtures/guards/manifest.json').read_text())
        fixture = manifest['vehicles']['N90M']
        path = Path('tools/ai/fixtures/guards')/fixture['file']
        raw = (ROOT/path).read_bytes()
        assert hashlib.sha256(raw).hexdigest() == fixture['sha256'], 'Original VMod fixture changed'
        evidence['source_sha256'][path.as_posix()] = fixture['sha256']
        source = read_vschem(raw)
        palette = source['blockPalette'][1][1]
        original = {tuple(b[k][1] for k in 'xyz'): palette[b['pid'][1]]['Name'][1]
                    for b in next(iter(source['gridData'][1].values()))[1][1]}
        # The imported model's entire above-deck shell must follow its cannon.
        # This expectation comes from its immutable original cells, independently
        # of the converter's bridge boxes and graph traversal.
        expected_shell = {p for p,name in original.items() if p[1] >= 0 and not name.startswith('createbigcannons:')}
        assert len(expected_shell) == 59
        bearing_supports = {(2,-1,0), (2,-1,1)}
        rear_hull = {(5,-1,z) for z in range(-2,2)}
        assert all(p in original for p in bearing_supports | rear_hull)
        expected_capture = expected_shell | bearing_supports
        assert len(expected_capture) == 61
        captures = []
        for kind, path in [('TAOV', DATA/'ai_schematics/radaraddon-n90m.nbt'),
                           ('ground', DATA/'ground_blueprints/n90m.nbt')]:
            root = read(path, baseline=True)
            cells, boxes = native(root) if kind == 'TAOV' else ground(root)
            seen, guns, anchor = capture(cells, boxes)
            record('N90M '+kind, cells, boxes, seen, guns, anchor)
            # Align via the independently known original mount cell, not the
            # generator's constants or the schematic block chosen as its origin.
            mount = unique(cells, MOUNT)
            shift = tuple(a-b for a,b in zip((2,-2,0), mount))
            captured = {add(p,shift) for p in seen}
            missing = expected_shell-captured
            assert not missing, f'{kind}: shell is disconnected from bearing anchor; captured={len(seen)}, missing={sorted(missing)}'
            assert not captured & rear_hull, f'{kind}: moving shell captured fixed rear hull cells {sorted(captured & rear_hull)}'
            assert captured == expected_capture, f'{kind}: wrong moving shell; missing={sorted(expected_capture-captured)}, extra={sorted(captured-expected_capture)}'
            assert len(cells) == 222 and len(guns) == 11 and len(captured) == 61
            assert len(boxes) == 10, 'Original eight boxes plus two anchor joins expected'
            for name in ('radaraddon:heavymachinegunstandlow', 'radaraddon:weapon_station_type_1_green',
                         'radaraddon:aps_basic_green', 'radaraddon:aps_type_2_green'):
                assert unique(cells,name) in seen, ('Mounted device must follow turret',name)
            aps = cells[unique(cells,'radaraddon:aps_type_2_green')][1]
            assert aps['aps_sealed'] == (1,1) and aps['aps_sealed_remaining'] == (3,4)
            assert aps['Items'] == (9,(10,[{'Slot':(1,0),'id':(8,'radaraddon:ap_sammo'),'Count':(1,4)}]))
            captures.append(captured)
        assert captures[0] == captures[1], 'TAOV/direct spawn shell graphs disagree'
        evidence['result'] = 'PASS'
    except Exception as failure:
        evidence['failure'] = str(failure)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(evidence, ensure_ascii=False, indent=2)+'\n')
    for row in evidence['checks']:
        print(f'{row["name"]}: {row["blocks"]} cells, {row["glue_regions"]} glue, '
              f'{row["cbc_blocks"]} CBC gun blocks, {row["shell_blocks"]} shell blocks, anchor={row["bearing_anchor"]}')
    if evidence['result'] != 'PASS':
        print('FAIL', evidence['failure'])
        return 1
    print('PASS native bundled resource/assembly-graph regression; actual game NOT_RUN')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
