"""ART-INT-1 offline checks (no Minecraft): docs/ai/tasks/2026-11-04-art-int1.md.

1. Resources: blockstates, Forge OBJ models/mtl, textures, SamModels meshes, loot, lang (en/zh), bomb entity tag.
2. Registrations are new ids only (no clash with any existing register("...") id) and existing files only gain lines.
3. Rack kind: loaded pylon / bay are kind 23 (the bread general bomb), checked before the empty pylon (kind 2); 23 is a
   free-fall kind for NB-1 / CCIP (bomb kind, not JDAM / dual / glide / air mine) with NORMAL drag.
4. Bay: release order 0..5 = lower tier first; SLOT_Y / LANE_Z match the art OBJ payload axes; KgDrop.baySpawn equals the
   KgBayRenderer transform of each drawn round for all four facings; rail retraction goes to the round's own wall.
5. Single pylon OBJ: rack top flush with the block top, nose towards -Z (facing north), the bomb hangs below.
6. Power: 110KG = HEAVY_BOMB_POWER 18 through BombexplodeProcedure -> TaovHeBlast.bombHe; planned marks below 40.
7. Hooks in every existing rack path.
Mutants (each must be caught) run after the real sources pass.
"""
from pathlib import Path
import json
import math
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
RES = ROOT / 'src/main/resources'
A = RES / 'assets/radaraddon'
KG = J / 'munitions/kg'
FILES = {
    'scan': J / 'LaserPodRackScan.java', 'drop': KG / 'KgDrop.java', 'bay': KG / 'KgBayBlock.java', 'type': KG / 'KgBombType.java',
    'render': KG / 'client/KgBayRenderer.java', 'explode': J / 'bread/procedures/BombexplodeProcedure.java',
    'blast': J / 'munitions/TaovHeBlast.java', 'launch': J / 'bread/cannon/RackMunitionLaunch.java',
    'mount': J / 'bread/cannon/MountableWeaponRack.java', 'load': J / 'bread/cannon/RackLoadMap.java',
    'norden': J / 'bombsight/NordenRackGeometry.java', 'mod': J / 'RadarAddonMod.java', 'reg': KG / 'KgBombRegistry.java',
    'importer': ROOT / 'tools/ai/import_kg_bombs.py',
    'cluster': J / 'munitions/ClusterSubOps.java', 'ccip': J / 'client/hmd/CcipHud.java',
    'ordinance': J / 'ordnance/OrdinanceWarhead.java',
}
IDS = ['kg_bomb_rack', 'kg110_bomb', 'kg110_bomb_rack', 'kg110_bomb_bay', 'kg110_bomb_compact']


class Fail(Exception):
    pass


def check(ok, msg):
    if not ok:
        raise Fail(msg)


def obj_groups(path):
    vs, g, cur = [], {}, None
    for line in Path(path).read_text(encoding='utf-8').splitlines():
        t = line.split()
        if not t:
            continue
        if t[0] == 'v':
            vs.append(tuple(map(float, t[1:4])))
        elif t[0] in ('o', 'g'):
            cur = t[1]
            g.setdefault(cur, set())
        elif t[0] == 'f':
            g.setdefault(cur, set()).update(int(c.split('/')[0]) - 1 for c in t[1:])
    return vs, g


def payload_axes():
    vs, g = obj_groups(ROOT / 'docs/ai/assets/bomb_racks_20261104/compact_six_loaded.obj')
    out = {}
    for L in range(3):
        for B in range(2):
            ix = set().union(*[s for n, s in g.items() if n.startswith(f'L{L}_B{B}_payload') and 'lug' not in n])
            ys = [vs[i][1] for i in ix]
            zs = [vs[i][2] for i in ix]
            xs = [vs[i][0] for i in ix]
            out[2 * L + B] = ((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2, (min(zs) + max(zs)) / 2)
    return out


def facing_vec(f):
    return {'north': (0, -1), 'south': (0, 1), 'east': (1, 0), 'west': (-1, 0)}[f]


def clockwise(f):
    return {'north': 'east', 'east': 'south', 'south': 'west', 'west': 'north'}[f]


def opposite(f):
    return {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}[f]


Y_ROT = {'south': 0, 'west': 90, 'north': 180, 'east': 270}   # Direction.toYRot


def ry(deg, p):
    t = math.radians(deg)
    x, y, z = p
    return (x * math.cos(t) + z * math.sin(t), y, -x * math.sin(t) + z * math.cos(t))


def renderer_point(src, facing, art):
    """Apply KgBayRenderer's pose chain (parsed) to an art point, relative to the anchor block corner."""
    body = src['render'][src['render'].index('p.pushPose();'):src['render'].index('SamModels.raw')]
    ops = re.findall(r'p\.(translate\(([^)]*)\)|mulPose\(Axis\.YP\.rotationDegrees\(([^;]*)\)\);)', body)
    p = art
    for op in reversed(ops):
        if op[0].startswith('translate'):
            d = [float(eval(x)) for x in op[1].split(',')]
            p = (p[0] + d[0], p[1] + d[1], p[2] + d[2])
        else:
            expr = op[2].replace('state.getValue(KgBayBlock.FACING).toYRot()', str(Y_ROT[facing]))
            p = ry(float(eval(expr)), p)
    return p


def java_spawn(src, facing, slot):
    d = src['drop']
    sy = [float(x) for x in re.search(r'SLOT_Y = \{([^}]*)\}', d).group(1).split(',')]
    lane = float(re.search(r'LANE_Z = ([\d.]+);', d).group(1))
    sign = -1 if slot % 2 == 0 else 1
    check(re.search(r'double artZ = \(s % 2 == 0 \? -1 : 1\) \* LANE_Z;', d), 'lane sign expression')
    check('double r = 0.5 - artZ, b = 0.5;' in d, 'spawn right/back offsets')
    art_z = sign * lane
    r, b = 0.5 - art_z, 0.5
    rx, rz = facing_vec(clockwise(facing))
    bx, bz = facing_vec(opposite(facing))
    return (0.5 + rx * r + bx * b, sy[slot], 0.5 + rz * r + bz * b)


def first_loaded(src, ammo):
    check('return KgBayBlock.CAPACITY - Math.max(0, Math.min(KgBayBlock.CAPACITY, ammo));' in src['drop'], 'firstLoaded formula')
    return 6 - max(0, min(6, ammo))


def run(src):
    # 1 resources
    for rel in ['blockstates/kg_bomb_rack.json', 'blockstates/kg110_bomb_rack.json', 'blockstates/kg110_bomb_bay.json',
                'models/block/kg_bomb_rack.json', 'models/block/kg_bomb_rack.obj', 'models/block/kg_bomb_rack.mtl',
                'models/block/kg110_bomb_rack.json', 'models/block/kg110_bomb_rack.obj', 'models/block/kg110_bomb_bay.json',
                'models/item/kg110_bomb.json', 'models/item/kg_bomb_rack.json', 'models/item/kg110_bomb_bay.json',
                'textures/block/kg110_bomb.png', 'textures/block/kg_bomb_rack.png', 'textures/block/kg110_bomb_bay.png',
                'textures/sam/kg110_bomb.png', 'textures/sam/kg110_bomb_bay.png', 'sam_models/kg110_bomb.json', 'sam_models/kg110_bomb_bay.json']:
        check((A / rel).is_file(), 'missing ' + rel)
    for m in (A / 'models').rglob('kg*.json'):
        j = json.loads(m.read_text(encoding='utf-8'))
        if j.get('loader') == 'forge:obj':
            obj = A / 'models' / j['model'].split('models/', 1)[1]
            check(obj.is_file(), 'obj for ' + m.name)
            mtl = re.search(r'mtllib radaraddon:models/(\S+)', obj.read_text(encoding='utf-8')).group(1)
            tex = re.search(r'map_Kd radaraddon:(\S+)', (A / 'models' / mtl).read_text(encoding='utf-8')).group(1)
            check((A / 'textures' / (tex + '.png')).is_file(), 'texture ' + tex)
    for name in ['kg_bomb_rack', 'kg110_bomb_rack', 'kg110_bomb_bay']:
        check((RES / f'data/radaraddon/loot_tables/blocks/{name}.json').is_file(), 'loot ' + name)
    for lang in ('en_us', 'zh_cn'):
        keys = json.loads((A / f'lang/{lang}.json').read_text(encoding='utf-8'))
        for k in ['item.radaraddon.kg110_bomb', 'item.radaraddon.kg_bomb_rack', 'block.radaraddon.kg_bomb_rack', 'block.radaraddon.kg110_bomb_rack',
                  'item.radaraddon.kg110_bomb_bay', 'block.radaraddon.kg110_bomb_bay', 'entity.radaraddon.kg110_bomb',
                  'entity.radaraddon.kg110_bomb_compact', 'item.radaraddon.kg_bomb.stats', 'item.radaraddon.kg_bomb.load']:
            check(k in keys, lang + ' missing ' + k)
    tag = json.loads((RES / 'data/radaraddon/tags/entity_types/bomb.json').read_text(encoding='utf-8'))
    check({'radaraddon:kg110_bomb', 'radaraddon:kg110_bomb_compact'} <= {v['id'] for v in tag['values']}, 'bomb tag')

    # 2 registrations only appended
    others = set()
    for f in J.rglob('*.java'):
        if 'munitions/kg' in f.as_posix():
            continue
        others |= set(re.findall(r'register\(\s*"([a-z0-9_]+)"', f.read_text(encoding='utf-8', errors='ignore')))
    check(not (set(IDS) & others), 'id clash with existing registrations: %s' % (set(IDS) & others))
    reg = src['reg']
    for frag in ['register("kg_bomb_rack"', 't.id + "_bomb"', 'id + "_rack"', 'id + "_bay"', 'id + "_compact"', 'BES.register("kg110_bomb_bay"']:
        check(frag in reg, 'registry ' + frag)
    check(re.search(r'KG110\("kg110", 110, true\)', src['type']), 'KG110 type entry')
    check('KgBombRegistry.register(bus);' in src['mod'], 'registry hooked into the mod bus')

    # 3 kinds
    s = src['scan']
    i_loaded = s.find('instanceof com.yourname.radaraddon.munitions.kg.KgLoadedRackBlock) return new Slot(p, true, 1, (byte) 23)')
    i_empty = s.find('instanceof com.yourname.radaraddon.munitions.kg.KgRackBlock) return new Slot(p, false, 0, (byte) 2)')
    check(0 <= i_loaded < i_empty, 'loaded pylon classified (23) before the empty pylon (2)')
    check('return new Slot(p, n > 0, n, (byte) 23);' in s, 'bay kind 23 with count AMMO')
    bomb = re.search(r'isBombKind\(byte kind\) \{(.*?)\n    \}', s, re.S).group(1)
    check('kind == 23' in bomb, '23 is a bomb kind')
    check(not re.search(r'\b23\b', re.search(r'isJdamKind.*?\n    \}', s, re.S).group(0) + re.search(r'isDualModeBombKind.*?\n    \}', s, re.S).group(0)
                         + re.search(r'isGlideKind.*?\n    \}', s, re.S).group(0)), '23 is not guided')
    check(re.search(r'case 23, 25, 26, 44, 45 -> BombDrag\.NORMAL', src['norden']), 'kind 23 NORMAL drag in NB-1')

    # 4 bay
    axes = payload_axes()
    sy = [float(x) for x in re.search(r'SLOT_Y = \{([^}]*)\}', src['drop']).group(1).split(',')]
    lane = float(re.search(r'LANE_Z = ([\d.]+);', src['drop']).group(1))
    for slot, (ax, ay, az) in axes.items():
        check(abs(sy[slot] - ay) < 1e-3, 'slot %d Y %.4f vs art %.4f' % (slot, sy[slot], ay))
        check(abs((-1 if slot % 2 == 0 else 1) * lane - az) < 1e-3 and abs(ax) < 1e-3, 'slot %d lane Z' % slot)
    order = [first_loaded(src, a) for a in range(6, 0, -1)]
    check(order == [0, 1, 2, 3, 4, 5], 'release order %s' % order)
    check([sy[o] for o in order] == sorted(sy), 'lower tier released first')
    for facing in ['north', 'east', 'south', 'west']:
        for slot, art in axes.items():
            drawn = renderer_point(src, facing, art)
            spawn = java_spawn(src, facing, slot)
            check(max(abs(drawn[k] - spawn[k]) for k in range(3)) < 2e-3, '%s slot %d spawn %s drawn %s' % (facing, slot, spawn, drawn))
        nose = renderer_point(src, facing, (-1, axes[0][1], axes[0][2]))
        tail = renderer_point(src, facing, (1, axes[0][1], axes[0][2]))
        fx, fz = facing_vec(facing)
        check((nose[0] - tail[0]) * fx + (nose[2] - tail[2]) * fz > 1.9, facing + ' noses along the facing')
        cells = set()
        for slot, art in axes.items():
            for dx in (-.9, .9):
                p = renderer_point(src, facing, (art[0] + dx, art[1], art[2]))
                cells.add((math.floor(p[0]), math.floor(p[1]), math.floor(p[2])))
        rx, rz = facing_vec(clockwise(facing)); bx, bz = facing_vec(opposite(facing))
        foot = {(rx * r + bx * b, y, rz * r + bz * b) for y in (0, 1) for r in (0, 1) for b in (0, 1)}
        check(cells <= foot, facing + ' rounds inside the placement footprint')
    check('anchor.above(y).relative(right, r).relative(back, b)' in src['bay'] and 'facing.getClockWise(), back = facing.getOpposite()' in src['bay'],
          'footprint = right / back / up of the anchor')
    bay = json.loads((A / 'sam_models/kg110_bomb_bay.json').read_text(encoding='utf-8'))
    nodes = {n['name']: n for n in bay['nodes']}
    for i in range(6):
        check(nodes['missile_%d' % i]['cell'] == i, 'missile cell %d' % i)
        slide = nodes['slide_%d' % i]
        end = slide['launch']['p'][-1][3]
        check(abs(end - (-1 if i % 2 == 0 else 1) * .32) < 1e-9, 'slot %d rail retracts to its own wall' % i)
        check(len(slide['children']) == 2 and all(c['cell'] == i for c in slide['children']), 'pins slot %d' % i)
        for j in (0, 1):
            arm = nodes['arm_%d_%d' % (i, j)]
            check(abs(arm['launch']['s'][-1][3] - 1 / 3) < 1e-9 and abs(arm['p'][2]) == .96 and arm['p'][2] * end > 0, 'arm %d_%d' % (i, j))
    check('= (mask & (1 << s)) != 0 ? -1 : be.age(s, now, pt)' in src['render'], 'loaded slots use the ready pose')

    # 5 single pylon block model
    vs, g = obj_groups(A / 'models/block/kg110_bomb_rack.obj')
    rack = [vs[i] for n, ix in g.items() if not n.startswith('payload') for i in ix]
    load = [vs[i] for n, ix in g.items() if n.startswith('payload') for i in ix]
    check(abs(max(v[1] for v in rack) - 1.0) < 1e-6, 'rack top flush with the block top')
    check(max(v[1] for v in load) < 1.0 and min(v[1] for v in load) < 0.0, 'bomb hangs below the rack')
    nose = min(load, key=lambda v: v[2])
    check(nose[2] < -1.0 and abs(nose[0] - .5) < .1, 'nose to -Z (north) on the block axis')

    # 6 power
    check('return (float) (com.yourname.radaraddon.munitions.TaovHeBlast.HEAVY_BOMB_POWER * Math.cbrt(tntKg / (double) ANCHOR_KG));' in src['type'], 'power formula')
    check('ANCHOR_KG = 110;' in src['type'], 'anchor 110')
    check('heavy ? com.yourname.radaraddon.munitions.TaovHeBlast.bombHe(immediatesourceentity) : 20.0F' in src['explode'], 'explode uses bombHe')
    check('instanceof com.yourname.radaraddon.munitions.kg.KgBombtansheEntity kg) return kg.kind().power();' in src['blast'], 'bombHe KG branch')
    check(re.search(r'if \(n\.contains\("bombtanshe"\)\) return HEAVY_BOMB_POWER;', src['blast']), 'general bomb still 18')
    for kg, want in [(110, 18.0), (240, 23.4), (540, 30.6), (870, 35.9)]:
        p = 18 * (kg / 110) ** (1 / 3)
        check(abs(p - want) < .06 and p < 40, '%dKG power %.2f' % (kg, p))

    # 7 hooks
    for key, frag in [('scan', 'KgDrop.handles(b)'), ('launch', 'KgDrop.arrowFor(sl, state)'), ('mount', 'KgDrop.nextAfterFire(current)'),
                      ('load', 'KgDrop.nextLoaded(current, stack)'), ('norden', 'KgDrop.nextSpawn(level, rack)')]:
        check(frag in src[key], 'hook ' + frag)
    fire = src['scan'][src['scan'].index('public static boolean fire(ServerLevel sl, BlockPos rackPos)'):]
    check(fire.index('KgDrop.handles(b)') < fire.index('instanceof BombrackBlock'), 'KG fire before the bread general rack')
    check('isLiveLevel(sl)' in src['drop'], 'live level guard')

    # 8 cluster bomblets by weight (user 11-04: bread 500 kg cluster 6 -> 16, linear in kg, pattern grows with sqrt(n/6))
    c = src['cluster']
    const = {k: float(v) for k, v in re.findall(r'public static final (?:int|double) (REFERENCE_KG|REFERENCE_COUNT|MIN_COUNT|MAX_COUNT|BASE_SPREAD) = ([\d.]+);', c)}
    check(const == {'REFERENCE_KG': 500, 'REFERENCE_COUNT': 16, 'MIN_COUNT': 6, 'MAX_COUNT': 40, 'BASE_SPREAD': 12.0}, 'cluster constants %s' % const)
    check('return Mth.clamp(Math.round(REFERENCE_COUNT * kg / (float) REFERENCE_KG), MIN_COUNT, MAX_COUNT);' in c, 'count formula')
    check('return BASE_SPREAD * Math.sqrt(Math.max(count, MIN_COUNT) / (double) MIN_COUNT);' in c, 'spread formula')
    check('private static final int COUNT = countForKg(REFERENCE_KG);' in c, 'bread cluster = 500 kg')
    check(c.count('COUNT, spreadFor(COUNT)') == 2 and 'scatter(world, x, y, z, COUNT, true, spreadFor(COUNT));' in c, 'default canister paths widen')
    check('scatter(world, x, y, z, count, true, BASE_SPREAD);' in c and 'openCanister(world, x, y, z, src, he, bombs, BASE_SPREAD);' in c,
          'explicit-count callers (ordinance) keep the 12-block pattern')
    check('* spread;' in c and c.count('* spread;') == 2 and 'Mth.clamp(count, 1, MAX_COUNT)' in c, 'scatter uses spread and the new cap')
    check('ClusterSubOps.openCanister(missile.level(), x, y, z, missile, clusterHe, bombs);' in src['ordinance'], 'ordinance call unchanged')
    check('ClusterSubOps.DEFAULT_HALF_SPREAD * fovPx' in src['ccip'], 'CCIP ring follows the pattern')
    for kg, n in [(500, 16), (250, 8), (100, 6), (1000, 32), (2000, 40)]:
        check(max(6, min(40, round(16 * kg / 500))) == n, 'count %d kg' % kg)
    check(abs(12 * math.sqrt(16 / 6) - 19.6) < .01, 'bread cluster pattern ~19.6 blocks')


def diff_only_adds():
    base = subprocess.run(['git', 'merge-base', 'HEAD', 'origin/integrate-20261014'], cwd=ROOT, capture_output=True, text=True).stdout.strip()
    out = subprocess.run(['git', 'diff', base, '--numstat', '--', 'src/main/java', 'src/main/resources'],
                         cwd=ROOT, capture_output=True, text=True).stdout
    allowed_del = {'src/main/java/com/yourname/radaraddon/bread/procedures/BombexplodeProcedure.java': 1,
                   'src/main/resources/assets/radaraddon/lang/en_us.json': 1, 'src/main/resources/assets/radaraddon/lang/zh_cn.json': 1,
                   'src/main/resources/data/radaraddon/tags/entity_types/bomb.json': 1,
                   # Batch 2 (user-approved cluster count): old COUNT/12-block lines replaced, CCIP ring radius.
                   'src/main/java/com/yourname/radaraddon/munitions/ClusterSubOps.java': 12,
                   'src/main/java/com/yourname/radaraddon/client/hmd/CcipHud.java': 2,
                   # Batch 3 (sea sparrow box): O25 line gains a comma; three item-renderer size switches gain a case.
                   'src/main/java/com/yourname/radaraddon/fleet/FleetLauncherKind.java': 1,
                   'src/main/java/com/yourname/radaraddon/fleet/client/FleetItemRenderer.java': 3}
    # Batch-1 guard only: later batches (anti-missile) edit other files on purpose; their own tests cover them.
    guarded = ('LaserPodRackScan.java', 'RackMunitionLaunch.java', 'MountableWeaponRack.java', 'RackLoadMap.java', 'NordenRackGeometry.java',
               'BombexplodeProcedure.java', 'TaovHeBlast.java', 'RadarAddonMod.java', 'ClusterSubOps.java', 'CcipHud.java')
    for line in out.splitlines():
        a, d, path = line.split('\t')
        if not path.endswith(guarded):
            continue
        if d != '-' and int(d) > allowed_del.get(path, 0):
            raise Fail('unexpected deletions in ' + path)


def main():
    real = {k: p.read_text(encoding='utf-8') for k, p in FILES.items()}
    run(real)
    diff_only_adds()
    mutants = [
        ('drop', 'double artZ = (s % 2 == 0 ? -1 : 1) * LANE_Z;', 'double artZ = (s % 2 == 0 ? 1 : -1) * LANE_Z;'),
        ('drop', '{0.165, 0.165, 0.83167', '{0.83167, 0.83167, 0.165'),
        ('drop', 'return KgBayBlock.CAPACITY - Math.max(0, Math.min(KgBayBlock.CAPACITY, ammo));', 'return Math.max(0, Math.min(KgBayBlock.CAPACITY, ammo));'),
        ('render', 'p.mulPose(Axis.YP.rotationDegrees(-90));', 'p.mulPose(Axis.YP.rotationDegrees(90));'),
        ('render', 'p.translate(.5, 0, .5);\n        p.mulPose(Axis.YP.rotationDegrees(-90));', 'p.translate(-.5, 0, .5);\n        p.mulPose(Axis.YP.rotationDegrees(-90));'),
        ('scan', 'return new Slot(p, true, 1, (byte) 23);', 'return new Slot(p, true, 1, (byte) 26);'),
        ('scan', 'KgDrop.handles(b)', 'KgDrop.handlez(b)'),
        ('type', 'ANCHOR_KG = 110;', 'ANCHOR_KG = 100;'),
        ('blast', 'return kg.kind().power();', 'return HEAVY_BOMB_POWER;'),
        ('explode', 'TaovHeBlast.bombHe(immediatesourceentity) : 20.0F', 'TaovHeBlast.HEAVY_BOMB_POWER : 20.0F'),
        ('bay', 'facing.getClockWise(), back = facing.getOpposite()', 'facing.getCounterClockWise(), back = facing.getOpposite()'),
        ('reg', 'register("kg_bomb_rack"', 'register("rack"'),
        ('norden', 'KgDrop.nextSpawn(level, rack)', 'null'),
        ('cluster', 'REFERENCE_COUNT = 16;', 'REFERENCE_COUNT = 6;'),
        ('cluster', 'private static final int COUNT = countForKg(REFERENCE_KG);', 'private static final int COUNT = 6;'),
        ('cluster', 'scatter(world, x, y, z, count, true, BASE_SPREAD);', 'scatter(world, x, y, z, count, true, spreadFor(count));'),
        ('cluster', 'Mth.clamp(count, 1, MAX_COUNT)', 'Mth.clamp(count, 1, 16)'),
        ('ccip', 'ClusterSubOps.DEFAULT_HALF_SPREAD * fovPx', '6 * fovPx'),
    ]
    caught = 0
    for key, old, new in mutants:
        m = dict(real)
        assert real[key].count(old) >= 1, 'mutant anchor missing: ' + old
        m[key] = real[key].replace(old, new)
        try:
            run(m)
        except Fail:
            caught += 1
        else:
            raise SystemExit('MUTANT SURVIVED: %s %s' % (key, new))
    print('PASS kg bombs; %d/%d mutants caught' % (caught, len(mutants)))


if __name__ == '__main__':
    main()
