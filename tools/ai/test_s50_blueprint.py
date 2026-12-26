"""Check the bundled S50 pair offline. Pass the original .vschem for a full conversion comparison."""
import argparse
import hashlib
import json
import struct
import subprocess
import tempfile
from collections import Counter
from pathlib import Path

from jar_ai_blueprint import read_nbt, schematic_key
from rotate_ai_blueprint import unpack
from s50_blueprint import AXES, BASES, CENTER, CORE, DATA, GROUND, MANAGER, ROOT, TAOV, generate

LOW = (-26, -4, -17)
DIRECTIONS = {'east': (1, 0), 'north': (0, -1), 'south': (0, 1)}
GLUE_SHA = '14bc393799d07126737eb7699001d34f54a8c6272a105334b3b269c4aa51d0de'


def point(offset, origin):
    return tuple(a + b for a, b in zip(offset, origin))


def validate_registry():
    index = (TAOV.parent / 'index.txt').read_text(encoding='utf8').splitlines()
    files = [line.strip() for line in index if line.strip() and not line.lstrip().startswith('#')]
    assert files.count('radaraddon-s50.nbt') == 1 and len(files) == len(set(files))
    # Detect a second NBT declaring the same key, even under an unrelated filename.
    schematics = {}
    for path in TAOV.parent.glob('*.nbt'):
        key = schematic_key(read_nbt(path.read_bytes())[1])
        assert key not in schematics, (key, path, schematics.get(key))
        schematics[key] = path
    assert schematics['radaraddon', 's50'] == TAOV

    def unique_fields(pairs):
        assert len(pairs) == len(dict(pairs)), 'Repeated JSON field'
        return dict(pairs)

    descriptors = DATA / 'ai_vehicles'
    models = {}
    for path in descriptors.glob('*.json'):
        rows = json.loads(path.read_text(encoding='utf8'), object_pairs_hook=unique_fields)
        if path.name == 's50_test.json':
            assert len(rows) == 1
        for row in rows:
            key = row['namespace'], row['name']
            assert key not in models, (key, path, models.get(key))
            models[key] = (path, row)
    path, s50 = models['radaraddon', 's50']
    assert path == descriptors / 's50_test.json'
    assert type(s50['weight']) is int and s50['weight'] == 0
    assert s50 == dict(models['radaraddon', 'ifv8'][1], name='s50')


def validate_pair(gv, taov):
    meta = gv['gv'][1]
    assert gv['size'][1][1] == [53, 8, 35]
    assert meta['kind'][1] == 'stalker' and point(meta['core'][1][1], LOW) == CORE
    assert meta['tel'][1][1][1] == 0
    assert taov['schematicsKey'][1] == {'name': (8, 's50'), 'namespace': (8, 'radaraddon')}
    content = taov['schematicsContent'][1]
    data, palette, tags, glue = (content[k][1] for k in
                                 ('block_data', 'offset_palette', 'saved_be_tags', 'super_glue'))
    assert data['size'][1] == len(gv['blocks'][1][1]) == 1240
    assert tags['count'][1] == 175 and glue['count'][1] == 18
    assert palette['size'][1] == len(gv['palette'][1][1])
    ground, imported = {}, {}
    for block in gv['blocks'][1][1]:
        ent = block.get('nbt', (10, {}))[1]
        assert not set(ent).intersection(('x', 'y', 'z', 'UUID', 'Source', 'KineticPos', 'Network'))
        ground[point(block['pos'][1][1], LOW)] = gv['palette'][1][1][block['state'][1]], ent
    used = set()
    for index in range(data['size'][1]):
        block = data[str(index)][1]
        off = unpack(block['pos'][1])
        eid = block['extraDataId'][1]
        ent = {}
        if eid != -1:
            assert eid not in used
            used.add(eid)
            ent = tags[f'element_{eid}'][1].copy()
            assert tuple(ent.pop(k)[1] for k in 'xyz') == off
        imported[point(off, CENTER)] = palette[str(block['paletteId'][1])][1], ent
    assert used == set(range(175)) and len(ground) == len(imported) == 1240 and imported == ground
    assert all('minecraft:horse' not in str(root) and 'UUID' not in str(root) for root in (gv, taov))
    names = {p: state['Name'][1] for p, (state, _) in ground.items()}
    assert CORE == (-23, -1, 0) and CENTER == (-22, -1, 0) and MANAGER == (-21, -1, 0)
    assert names[CORE] == 'radaraddon:ground_ai_core' and ground[CORE][1]['DriveModel'][1] == 's50'
    assert names[CENTER] == 'taov_core:ai_schematic' and names[MANAGER] == 'taov_core:ai_manager'
    assert all(ground[p][0]['Properties'][1]['facing'][1] == 'west' for p in (CORE, CENTER, MANAGER))
    assert {p for p, n in names.items() if n == 'radaraddon:limb_base'} == set(BASES)
    for pos, (facing, yaw) in BASES.items():
        state, tag = ground[pos]
        assert state['Properties'][1]['facing'][1] == facing
        assert tag['mountYawDeg'] == (5, struct.pack('>f', yaw))
        assert not tag['LimbAssembled'][1] and not tag['LimbParts'][1][1]
        dx, dz = DIRECTIONS[facing]
        # Positive yaw is clockwise, so all four hips point away from the hull on both axes.
        if yaw:
            assert (pos[0] + 16) * (-dz * yaw) > 0 and pos[2] * dz > 0
        else:
            assert (dx, dz) == (1, 0)
    guns = {p: ground[p][0]['Properties'][1]['facing'][1] for p, n in names.items()
            if n == 'radaraddon:heavymachinegun'}
    assert guns == {(-26, -1, 0): 'west', (-16, -1, -5): 'north', (-16, -1, 5): 'south'}
    assert all(ground[p][1]['HmgBelt'][1] == 0 and not ground[p][1]['Items'][1][1] for p in guns)
    assert {p for p, n in names.items() if n == 'radaraddon:limb_claw'} == {(26, 1, 0)}
    tubes = {p for p, n in names.items() if n == 'radaraddon:telescopic_boom'}
    assert tubes == {(i, 1, 0) for i in range(1, 24, 2)}
    assert all(ground[p][0]['Properties'][1]['facing'][1] == 'east' for p in tubes | {(26, 1, 0)})
    boxes = [tuple(x + LOW[j % 3] + int(j >= 3) for j, x in enumerate(coords))
             for _, coords in meta['glue'][1][1]]
    assert len(boxes) == 18 and len(set(boxes)) == 17
    assert hashlib.sha256(json.dumps(sorted(boxes), separators=(',', ':')).encode()).hexdigest() == GLUE_SHA
    for i, b in enumerate(boxes):
        tag = glue[f'element_{i}'][1]
        assert tuple(struct.unpack('>d', tag[k][1])[0] + CENTER[j % 3] for j, k in enumerate(AXES)) == b
    return ground, boxes


# Supply the real LimbChain parser with the schematic's per-cell facing, hinge size and cell index.
HARNESS = r'''
import java.util.*;
import com.yourname.radaraddon.limb.*;
public class S50Cells implements LimbCells {
    final Map<List<Integer>,int[]> grid = new HashMap<>();
    public int kind(int k,int a,int b) {
        int[] cell = grid.get(List.of(k,a,b));
        if (cell == null) return LimbChain.END;
        return cell[0] < 0 ? LimbChain.BAD_JOINT : cell[0] == 0 ? LimbChain.BLOCK : LimbChain.JOINT;
    }
    public int[] hinge(int k,int a,int b) {
        int[] cell = grid.get(List.of(k,a,b));
        if (cell == null || cell[0] <= 0) return null;
        int[] c = LimbHingeShape.cellCoords(cell[0],cell[1]);
        return new int[]{cell[0], c[0], c[1], c[2]};
    }
    public static void main(String[] args) {
        Scanner in = new Scanner(System.in);
        while (in.hasNextInt()) {
            S50Cells w = new S50Cells();
            for (int n=in.nextInt(); n>0; n--)
                w.grid.put(List.of(in.nextInt(),in.nextInt(),in.nextInt()),new int[]{in.nextInt(),in.nextInt()});
            LimbChain chain = LimbChain.parse(w);
            assert chain.ok() && chain.fixed.length == 0 : chain.error + " at " + chain.errorAt;
            int last = chain.hinges.length-1;
            for (int j=last; j>=0; --j) {
                LimbChain part = LimbChain.segment(w,chain.hinges[j],j==last ? -1 : chain.joints[j+1]);
                assert part.ok() && Arrays.deepEquals(part.cells.get(0),chain.cells.get(j));
            }
            int[] foot = LimbLeg.footCell(chain.cells.get(last),chain.hinges[last]);
            System.out.println(Arrays.deepToString(new Object[]{chain.hinges,foot,chain.cells.toArray()}));
        }
    }
}
'''


def parse_limbs(ground):
    payload = []
    for base, (facing, _) in BASES.items():
        dx, dz = DIRECTIONS[facing]
        values = []
        for p, (state, _) in ground.items():
            x, y, z = (v - u for v, u in zip(p, base))
            k = x * dx + z * dz
            name = state['Name'][1]
            if k < 1 or name == 'radaraddon:limb_base':
                continue
            n, index = 0, 0
            if name.startswith('radaraddon:limb_joint'):
                props = state['Properties'][1]
                n = int(name[-1]) if name[-1].isdigit() else 1
                if props['facing'][1] != facing:
                    n = -1
                index = int(props.get('cell', (8, '0'))[1])
            values.append(f'{k} {z * dx - x * dz} {y} {n} {index}')
        payload.extend([str(len(values)), *values])
    with tempfile.TemporaryDirectory(prefix='s50-limbs-') as directory:
        src = Path(directory) / 'S50Cells.java'
        src.write_text(HARNESS, encoding='utf8')
        subprocess.run(['javac', '-encoding', 'UTF-8', '-sourcepath', str(ROOT / 'src/main/java'),
                        '-d', directory, str(src)], check=True)
        run = subprocess.run(['java', '-ea', '-cp', directory, 'S50Cells'], check=True,
                             text=True, input='\n'.join(payload), stdout=subprocess.PIPE)
    return [json.loads(line) for line in run.stdout.splitlines()]


def check_capture(ground, boxes):
    """Mirror LimbAssembler.glued's six-neighbour search within each captured segment's slices."""
    moved, counts = set(), Counter()
    spars = []
    parts = parse_limbs(ground)
    assert len(parts) == 5
    for (base, (facing, _)), (hinges, tip, segments) in zip(BASES.items(), parts):
        dx, dz = DIRECTIONS[facing]
        if dx:
            assert hinges == [[1, -1, -1, 3, 0], [9, -1, -1, 3, 0]] + [[k, 0, 0, 1, 0] for k in range(18, 43, 2)]
            assert tip == [44, 0, 0]
        else:
            a = -1 if base in ((-22, -3, -3), (-11, -3, 4)) else 0
            assert hinges == [[k, a, -1, 2, 0] for k in (1, 4, 7)]
            assert tip == [13, a, -1]
        for j, rows in enumerate(segments):
            first, a0, b0, width, _ = hinges[j]
            last = max(r[0] for r in rows)
            taken = {point((k * dx - a * dz, b, k * dz + a * dx), base) for k, a, b in rows}
            stack = list(taken)
            while stack:
                p = stack.pop()
                for dim in range(3):
                    for sign in (-1, 1):
                        q = tuple(v + sign * (i == dim) for i, v in enumerate(p))
                        if q in taken or q not in ground:
                            continue
                        x, y, z = (v - u for v, u in zip(q, base))
                        a = dx * z - dz * x
                        if not (first <= dx*x + dz*z <= last and a0-4 <= a < a0+width+4 and b0-4 <= y < b0+width+4):
                            continue
                        if ground[q][0]['Name'][1].startswith('radaraddon:limb_'):
                            continue
                        if any(all(b[i] <= r[i] < b[i+3] for i in range(3) for r in (p, q)) for b in boxes):
                            stack.append(q)
                            taken.add(q)
            assert not taken.intersection(moved)
            moved.update(taken)
            counts[base] += len(taken)
            if dx and j < 2:
                anchor = (base[0]+first+1, base[1], base[2])
                spars.append([tuple(v-u for u,v in zip(anchor,p)) for p in sorted(taken)])
            if not dx:
                assert len(taken) == [20, 16, 40][j]
    assert sorted(counts.values()) == [76, 76, 76, 76, 180]
    hull = set(ground) - moved
    assert len(hull) == 756 and {CORE, CENTER, MANAGER, *BASES} <= hull
    assert not any(all(b[i] <= p[i] < b[i+3] for i in range(3)) for b in boxes for p in hull)
    assert tuple(map(min, zip(*hull))) == (-26, -4, -5) and tuple(map(max, zip(*hull))) == (-9, 3, 5)
    socket = next(p for p, (facing, _) in BASES.items() if facing == 'east')
    payload = []
    for cells in [[tuple(v-u for u,v in zip(socket,p)) for p in sorted(hull)], *spars]:
        payload.append(str(len(cells)))
        payload.extend('%d %d %d' % p for p in cells)
    with tempfile.TemporaryDirectory(prefix='s50-socket-') as out:
        subprocess.run(['javac', '-J-XX:ActiveProcessorCount=2', '-J-Xmx192m', '-encoding', 'UTF-8', '-proc:none',
                        '-sourcepath', str(ROOT / 'src/main/java'), '-d', out,
                        str(ROOT / 'tools/ai/limb/S50SocketTest.java')], check=True)
        subprocess.run(['java', '-XX:ActiveProcessorCount=2', '-Xmx128m', '-cp', out,
                        'com.yourname.radaraddon.limb.S50SocketTest', 'hull'], check=True,
                       text=True, input='\n'.join(payload))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path, nargs='?')
    args = parser.parse_args()
    validate_registry()
    pair = tuple(read_nbt(p.read_bytes())[1] for p in (GROUND, TAOV))
    if args.source:
        assert pair == generate(args.source)
    check_capture(*validate_pair(*pair))
    print('PASS S50: unique registry, weight 0, GV = TAOV, 18 glue boxes, 27 segments, 4 x 76 leg cells, 180 tail cells, 756 hull cells')


if __name__ == '__main__':
    main()
