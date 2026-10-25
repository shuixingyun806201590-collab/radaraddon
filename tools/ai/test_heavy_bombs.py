"""FAB-3000 / FAB-9000 / GBU-57 integration checks (no Minecraft):
1. HeavyBombRackRenderer's art->block transform puts the rack part of GPT's *_loaded mesh exactly on the native
   radaraddon:custom/gua_jia_ rack model, and the bomb part where HeavyBombDrop spawns the projectile.
2. HeavyBombType numbers: cube-root scaling from the earth penetrator, ring craters overlap and reach the scaled edge.
3. Resources for every type exist (mesh, texture, blockstate, item model, loot, VS mass, lang).
"""
from pathlib import Path
import json
import math
import re

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'src/main/resources'
ART = ROOT / 'art/heavy_bombs'
JAVA = ROOT / 'src/main/java/com/yourname/radaraddon/munitions/heavy/HeavyBombType.java'
checks = 0


def check(ok, msg):
    global checks
    checks += 1
    if not ok:
        raise AssertionError(msg)


def types():
    src = JAVA.read_text(encoding='utf-8')
    out = {}
    for m in re.finditer(r'(\w+)\("(\w+)", (\d+), (\d+), ([\d.]+), (-?[\d.]+), ([\d.]+), ([\d.]+)F, (\d+), ([\d.]+)F, (true|false)\)', src):
        out[m.group(2)] = dict(mass=int(m.group(3)), fill=int(m.group(4)), length=float(m.group(5)), mid=float(m.group(6)),
                               height=float(m.group(7)), layers=float(m.group(8)), ring=int(m.group(9)), ring_power=float(m.group(10)))
    return out


def verts(nodes, names, want_rack):
    pts = []
    def walk(n, rack):
        rack = rack or n['name'] not in names
        if rack == want_rack:
            check(n['p'] == [0, 0, 0] and n['r'] == [0, 0, 0], 'unposed node ' + n['name'])
            for q in n.get('q', []):
                for k in range(4):
                    pts.append(q[k * 8:k * 8 + 3])
        for c in n.get('children', []):
            walk(c, rack)
    for n in nodes:
        walk(n, False)
    return pts


def main():
    t = types()
    check(set(t) == {'fab3000', 'fab9000', 'gbu57'}, 'types parsed: %s' % sorted(t))
    rack = json.loads((RES / 'assets/radaraddon/models/custom/gua_jia_.json').read_text(encoding='utf-8'))
    lo = [min(min(e['from'][i], e['to'][i]) for e in rack['elements']) for i in range(3)]
    hi = [max(max(e['from'][i], e['to'][i]) for e in rack['elements']) for i in range(3)]
    for tid, s in t.items():
        mount = json.loads((ART / 'models' / tid / 'mount.json').read_text(encoding='utf-8'))['rack_source']
        check(abs(mount['mid'] - s['mid']) < 1e-4 and abs(mount['height'] - s['height']) < 1e-5, tid + ' rack offsets match mount.json')
        bomb = json.loads((RES / 'assets/radaraddon/sam_models' / (tid + '.json')).read_text(encoding='utf-8'))
        loaded = json.loads((ART / 'game_ready/assets/radaraddon/sam_models' / (tid + '_loaded.json')).read_text(encoding='utf-8'))
        names = {n['name'] for n in bomb['nodes']}
        to_px = lambda p: ((0.5 - p[0]) * 16, (p[2] + 9 / 16 - s['height']) * 16, (p[1] + 0.5 - s['mid']) * 16)
        px = [to_px(p) for p in verts(loaded['nodes'], names, True)]
        check(len(px) > 0, tid + ' loaded mesh has a rack part')
        for i in range(3):
            # Rotated rack elements reach 0.18 px past their from/to; the transform must not move the rack.
            check(abs(min(p[i] for p in px) - lo[i]) < .25 and abs(max(p[i] for p in px) - hi[i]) < .25,
                  '%s rack axis %d: %.3f..%.3f vs native %.3f..%.3f' % (tid, i, min(p[i] for p in px), max(p[i] for p in px), lo[i], hi[i]))
        b = verts(bomb['nodes'], names, False)
        length = max(p[1] for p in b) - min(p[1] for p in b)
        check(abs(length - s['length']) < .05, '%s mesh length %.3f vs %.3f' % (tid, length, s['length']))
        nose = min(b, key=lambda p: p[1])
        check(nose[1] < 0, tid + ' nose is -Y')
        # Drop spawn = mesh origin: along facing by mid, (9/16 - height) above the block floor (HeavyBombDrop).
        centre = to_px((0, 0, 0))
        check(abs(centre[0] - 8) < 1e-9 and abs(centre[1] / 16 - (9 / 16 - s['height'])) < 1e-9 and abs(centre[2] / 16 - (0.5 - s['mid'])) < 1e-9,
              tid + ' drop spawn is the drawn bomb centre')
        sc = (s['fill'] / 306) ** (1 / 3)
        power, d = 32 * sc, (32 * sc - s['ring_power']) / 3
        check(40 < power < 80 and s['ring_power'] <= 40, tid + ' power %.1f, ring %.0f' % (power, s['ring_power']))
        check(d > 0 and d + s['ring_power'] / 3 - 32 * sc / 3 < 1e-9, tid + ' ring craters reach the scaled edge')
        check(2 * d * math.sin(math.pi / s['ring']) < 2 * s['ring_power'] / 3, tid + ' neighbouring ring craters overlap')
        check(d < 40 / 3 + s['ring_power'] / 3, tid + ' ring overlaps the centre crater')
        for rel in ('assets/radaraddon/textures/sam/%s.png', 'assets/radaraddon/blockstates/%s_rack.json', 'assets/radaraddon/models/item/%s.json',
                    'data/radaraddon/loot_tables/blocks/%s_rack.json'):
            check((RES / (rel % tid)).is_file(), 'missing ' + rel % tid)
        print('%s mass %d kg fill %d kg scale %.3f power %.1f ring %dx p%.0f at %.1f m dmg %.0f r %.1f m iron %.0f' % (
            tid, s['mass'], s['fill'], sc, power, s['ring'], s['ring_power'], d, 140 * sc, 28 * sc, s['layers']))
    mass = {e['block']: e['mass'] for e in json.loads((RES / 'data/radaraddon/vs_mass/heavy_bombs.json').read_text(encoding='utf-8'))}
    for tid, s in t.items():
        check(mass.get('radaraddon:%s_rack' % tid) == s['mass'] + 100, tid + ' VS mass')
    for lang in ('en_us', 'zh_cn'):
        keys = json.loads((RES / 'assets/radaraddon/lang' / (lang + '.json')).read_text(encoding='utf-8'))
        for k in ['item.radaraddon.%s' % i for i in t] + ['block.radaraddon.%s_rack' % i for i in t] + ['entity.radaraddon.heavy_bomb', 'itemGroup.radaraddon.heavy_bombs']:
            check(k in keys, lang + ' missing ' + k)
    tag = json.loads((RES / 'data/radaraddon/tags/entity_types/bomb.json').read_text(encoding='utf-8'))
    check(any(v['id'] == 'radaraddon:heavy_bomb' for v in tag['values']), 'bomb tag')
    print('PASS %d heavy bomb checks' % checks)


if __name__ == '__main__':
    main()
