"""ART-INT-1 batch 3 offline checks: RIM-7 quad box as FleetLauncherKind.SEA_SPARROW_QUAD (no Minecraft).

1. Kind appended last (ordinals of saved/synced kinds unchanged), round = SEA_SPARROW (anti-missile, batch 4), 4 cells, not a standard rack
   (ordinaryRack must stay null: a bread rack loaded with the round must not turn into this box), not vertical.
2. Footprint holds every drawn vertex for all four facings (FleetFootprint.rotate), box drawn in the launcher frame.
3. FleetLaunchGeometry tips = the nose of each drawn round (missile_i), so the spawned ESSM leaves from the drawn tube.
4. Lids: hinge at the outer edge, opening away from the box centre (outward, as the art), cell = missile cell.
5. Hooks: FleetModels draws the mesh with hatch*20 ages; item renderer sizes; resources (blockstate, models, loot 1+4
   ammo pools of rim7_sea_sparrow, recipe, lang); texture is the art PNG unchanged.
Mutants must each be caught.
"""
from pathlib import Path
import hashlib
import json
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
F = ROOT / 'src/main/java/com/yourname/radaraddon/fleet'
RES = ROOT / 'src/main/resources'
A = RES / 'assets/radaraddon'
FILES = {'kind': F / 'FleetLauncherKind.java', 'foot': F / 'FleetFootprint.java', 'geo': F / 'FleetLaunchGeometry.java',
         'models': F / 'client/FleetModels.java', 'item': F / 'client/FleetItemRenderer.java'}


class Fail(Exception):
    pass


def check(ok, msg):
    if not ok:
        raise Fail(msg)


def rotate(p, facing):
    x, y, z = p
    return {'south': (-x, y, -z), 'east': (-z, y, x), 'west': (z, y, -x)}.get(facing, p)


def run(src, mesh):
    k = src['kind']
    entries = re.findall(r'^ ([A-Z0-9_]+)\("', k, re.M)
    check(entries[-1] == 'SEA_SPARROW_QUAD' and entries[-2] == 'O25', 'kind appended last: %s' % entries[-3:])
    check(re.search(r'SEA_SPARROW_QUAD\("sea_sparrow_quad",FleetRound\.SEA_SPARROW,4,24\);', k), 'own anti-missile round, 4 cells, MK41 cell delay 24')
    std = re.search(r'public boolean standardRack\(\)\{return (.*?);\}', k).group(1)
    check('SEA_SPARROW' not in std and 'round.newRackRound()||round.meshModel()' in std, 'not a standard rack')
    vert = re.search(r'public boolean vertical\(\)\{return (.*?);\}', k).group(1)
    check('SEA_SPARROW' not in vert, 'horizontal launcher')

    m = re.search(r'case SEA_SPARROW_QUAD -> new FleetFootprint\((-?\d+),(-?\d+),(-?\d+),(-?\d+),(-?\d+),(-?\d+)\);', src['foot'])
    check(m, 'footprint case')
    x0, y0, z0, x1, y1, z1 = map(int, m.groups())
    check((x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1) == (2, 2, 4), 'footprint 2 x 2 x 4')
    pts = [(q[i], q[i + 1], q[i + 2]) for n in mesh['nodes'] for q in n['q'] for i in range(0, 32, 8)]
    for facing in ['north', 'east', 'south', 'west']:
        cells = [rotate((x, y, z), facing) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1) for z in range(z0, z1 + 1)]
        bx0, bx1 = min(c[0] for c in cells), max(c[0] for c in cells) + 1
        bz0, bz1 = min(c[2] for c in cells), max(c[2] for c in cells) + 1
        by0, by1 = min(c[1] for c in cells), max(c[1] for c in cells) + 1
        # Renderer: translate(.5,0,.5) YP(180-yRot) translate(-.5,0,-.5) == rotate about the anchor centre.
        # The 4.187-long art box may overhang its 4-block footprint by ~0.1 at each end; nothing more.
        worst = 0
        for p in pts:
            r = rotate((p[0] - .5, p[1], p[2] - .5), facing)
            r = (r[0] + .5, r[1], r[2] + .5)
            worst = max(worst, bx0 - r[0], r[0] - bx1, by0 - r[1], r[1] - by1, bz0 - r[2], r[2] - bz1)
        check(worst <= .12, '%s: vertex %.3f outside the footprint' % (facing, worst))
    lo = [min(p[i] for p in pts) for i in range(3)]
    hi = [max(p[i] for p in pts) for i in range(3)]
    check(abs((lo[0] + hi[0]) / 2 - (x0 + x1 + 1) / 2) < .05 and abs((lo[2] + hi[2]) / 2 - (z0 + z1 + 1) / 2) < .1, 'box centred on the footprint')

    tip = re.search(r'if\(k==FleetLauncherKind\.SEA_SPARROW_QUAD\)return new Vec3\(cell%2==0\?([\d.-]+):([\d.-]+),cell<2\?([\d.-]+):([\d.-]+),([\d.-]+)\);', src['geo'])
    check(tip, 'launch geometry case')
    xa, xb, ya, yb, zt = map(float, tip.groups())
    nodes = {n['name']: n for n in mesh['nodes']}
    centre = {}
    for c in range(4):
        q = [(v[i], v[i + 1], v[i + 2]) for v in nodes['missile_%d' % c]['q'] for i in range(0, 32, 8)]
        nose = (sum(min(p[0] for p in q) + max(p[0] for p in q) for _ in [0]) / 2, (min(p[1] for p in q) + max(p[1] for p in q)) / 2, min(p[2] for p in q))
        want = (xa if c % 2 == 0 else xb, ya if c < 2 else yb, zt)
        got = (nose[0] - .5, nose[1] - .5, nose[2] - .5)
        check(max(abs(want[i] - got[i]) for i in range(3)) < 2e-3, 'cell %d tip %s vs drawn nose %s' % (c, want, got))
        check(abs(max(p[2] for p in q) - min(p[2] for p in q) - 3.64) < .01, 'round %d is full size (3.64)' % c)
        centre[c] = nose
        check(nodes['missile_%d' % c]['cell'] == c and nodes['lid_%d' % c]['cell'] == c, 'cells %d' % c)
    box_cx = (lo[0] + hi[0]) / 2
    for c in range(4):
        lid = nodes['lid_%d' % c]
        piv = lid['p']
        deg = lid['launch']['r'][-1][2]
        check(abs(abs(deg) - 110) < 1e-6 and lid['launch']['r'][-1][0] == 1, 'lid %d opens 110 deg over hatch 0..1' % c)
        side = 1 if piv[0] > box_cx else -1
        check(abs(piv[0] - box_cx) > .7 and side * (centre[c][0] - box_cx) > 0, 'lid %d hinge on its outer edge' % c)
        # A point of the lid inward of the hinge must swing outward (away from the box centre) and forward (-Z).
        import math
        t = math.radians(deg)
        v = (box_cx - piv[0], 0)          # inward along X
        rx = v[0] * math.cos(t) + v[1] * math.sin(t)
        rz = -v[0] * math.sin(t) + v[1] * math.cos(t)
        check(side * rx > 0 or rz < 0, 'lid %d swings outward' % c)
        check(rz < 0, 'lid %d swings forward out of the muzzle face' % c)

    mo = src['models']
    check('if(k==FleetLauncherKind.SEA_SPARROW_QUAD){' in mo and 'ages[i]=hatch==null?0:hatch[i]*20;' in mo and 'SamModels.raw(k.id,mask,ages,p,b,light,overlay);return;' in mo,
          'FleetModels draws the art mesh with hatch ages')
    check(mo.index('k==FleetLauncherKind.SEA_SPARROW_QUAD') < mo.index('if(k.standardRack()){'), 'mesh branch before the generic launcher')
    it = src['item']
    check(it.count('case SEA_SPARROW_QUAD->') == 3 and 'if(f.kind==FleetLauncherKind.SEA_SPARROW_QUAD)p.translate(-.5,0,1.5);' in it, 'item icon sizing/centre')

    for rel in ['assets/radaraddon/blockstates/sea_sparrow_quad.json', 'assets/radaraddon/models/block/sea_sparrow_quad.json',
                'assets/radaraddon/models/item/sea_sparrow_quad.json', 'assets/radaraddon/textures/sam/sea_sparrow_quad.png',
                'assets/radaraddon/sam_models/sea_sparrow_quad.json', 'data/radaraddon/recipes/sea_sparrow_quad.json']:
        check((RES / rel).is_file(), 'missing ' + rel)
    loot = json.loads((RES / 'data/radaraddon/loot_tables/blocks/sea_sparrow_quad.json').read_text(encoding='utf-8'))
    check(len(loot['pools']) == 5, 'loot pools 1 + 4')
    for n in range(1, 5):
        pool = [p for p in loot['pools'][1:] if p['conditions'][0]['properties']['ammo'] == str(n)]
        check(len(pool) == 1 and pool[0]['entries'][0]['name'] == 'radaraddon:rim7_sea_sparrow' and pool[0]['entries'][0]['functions'][0]['count'] == n, 'loot ammo %d' % n)
    for lang in ('en_us', 'zh_cn'):
        check('block.radaraddon.sea_sparrow_quad' in json.loads((A / f'lang/{lang}.json').read_text(encoding='utf-8')), lang)
    art = ROOT / 'docs/ai/assets/sea_sparrow_quad_20261105/sea_sparrow.png'
    check(hashlib.sha256(art.read_bytes()).digest() == hashlib.sha256((A / 'textures/sam/sea_sparrow_quad.png').read_bytes()).digest(), 'texture = art PNG unchanged')
    mount = (ROOT / 'src/main/java/com/yourname/radaraddon/bread/cannon/MountedRackContraption.java').read_text(encoding='utf-8')
    check('state.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock' in mount and 'FleetStructure.cells(state)' in mount,
          'CBC mount assembles every fleet launcher with its cells')


def main():
    real = {k: p.read_text(encoding='utf-8') for k, p in FILES.items()}
    mesh = json.loads((A / 'sam_models/sea_sparrow_quad.json').read_text(encoding='utf-8'))
    run(real, mesh)
    mutants = [
        ('kind', 'SEA_SPARROW_QUAD("sea_sparrow_quad",FleetRound.SEA_SPARROW,4,24);', 'SEA_SPARROW_QUAD("sea_sparrow_quad",FleetRound.ESSM,4,24);'),
        ('kind', 'public boolean standardRack(){return round.newRackRound()', 'public boolean standardRack(){return this==SEA_SPARROW_QUAD||round.newRackRound()'),
        ('foot', 'new FleetFootprint(0,0,-3,1,1,0)', 'new FleetFootprint(-1,0,-3,0,1,0)'),
        ('foot', 'new FleetFootprint(0,0,-3,1,1,0)', 'new FleetFootprint(0,0,0,1,1,3)'),
        ('geo', 'cell%2==0?.89:.11', 'cell%2==0?.11:.89'),
        ('geo', '-3.318);', '3.318);'),
        ('models', 'ages[i]=hatch==null?0:hatch[i]*20;', 'ages[i]=-1;'),
        ('item', 'p.translate(-.5,0,1.5);', 'p.translate(0,0,0);'),
    ]
    caught = 0
    for key, old, new in mutants:
        assert real[key].count(old) >= 1, old
        m = dict(real)
        m[key] = real[key].replace(old, new)
        try:
            run(m, mesh)
        except Fail:
            caught += 1
        else:
            raise SystemExit('MUTANT SURVIVED: ' + new)
    bad = json.loads(json.dumps(mesh))
    for n in bad['nodes']:
        if n['name'] == 'lid_0':
            n['launch']['r'][-1][2] *= -1
    try:
        run(real, bad)
    except Fail:
        caught += 1
    else:
        raise SystemExit('MUTANT SURVIVED: lid sign')
    print('PASS sea sparrow quad; %d/%d mutants caught' % (caught, len(mutants) + 1))


if __name__ == '__main__':
    main()
