"""ART-INT-2 offline checks (no Minecraft): 240/540/870KG marks, docs/ai/tasks/2026-11-05-art-int2.md.

Resource wiring of each new mark (item, falling entity, loaded single pylon):
1. KgBombType: KG240/KG540/KG870 appended after KG110 (ordinals = registry names), weights as labelled, no compact bay.
2. Files: item OBJ model + mtl + texture, SamModels falling mesh + sam texture (art png byte-identical), blockstate with the
   four facings of the 110KG pylon, two-material pylon OBJ whose textures exist, loot (pylon + bomb), lang en/zh
   (item / block / entity / pylon-only tooltip), bomb entity tag.
3. Geometry: pylon rack top flush with the block top, the bomb's lug bridges at the same height as the 110KG round (same
   rail notches), nose to -Z; falling mesh keeps every art face; item model centred.
4. Fit: the 2x2x2 compact bay stays 110KG-only (no bay ids, bay load needs the same mark), tooltip says pylon only.
5. Append only: new ids clash with nothing; existing 110KG resources byte-identical to the base; only allowed deletions.
6. Recipes: no KG item has one (110KG precedent: creative tab only).
Mutants (each must be caught) run after the real files pass.
"""
from pathlib import Path
import hashlib
import json
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / 'src/main/java/com/yourname/radaraddon'
RES = ROOT / 'src/main/resources'
A = RES / 'assets/radaraddon'
KG = J / 'munitions/kg'
ART = ROOT / 'docs/ai/assets/heavy_bomber_bombs_20261104'
MARKS = [('kg240', 240, 'heavy_1'), ('kg540', 540, 'heavy_2'), ('kg870', 870, 'heavy_3')]
BASE_REF = 'origin/integrate-20261014'


class Fail(Exception):
    pass


def check(ok, msg):
    if not ok:
        raise Fail(msg)


def collect():
    """Every text file the checks read, keyed by repo-relative path (mutants edit this dict)."""
    files = {}
    rels = ['munitions/kg/KgBombType.java', 'munitions/kg/KgBombRegistry.java', 'munitions/kg/KgBombItem.java',
            'munitions/kg/KgDrop.java', 'munitions/kg/KgBombCreative.java', 'munitions/kg/client/KgBombClient.java',
            'munitions/kg/client/KgBombRenderer.java']
    for r in rels:
        files['java/' + r] = (J / r).read_text(encoding='utf-8')
    for mark, _, _ in MARKS + [('kg110', 0, '')]:
        for rel in [f'blockstates/{mark}_bomb_rack.json', f'models/block/{mark}_bomb_rack.json', f'models/block/{mark}_bomb_rack.obj',
                    f'models/block/{mark}_bomb_rack.mtl', f'models/item/{mark}_bomb.json', f'models/item/{mark}_bomb.obj',
                    f'models/item/{mark}_bomb.mtl', f'sam_models/{mark}_bomb.json']:
            p = A / rel
            files['assets/' + rel] = p.read_text(encoding='utf-8') if p.is_file() else None
        p = RES / f'data/radaraddon/loot_tables/blocks/{mark}_bomb_rack.json'
        files['loot/' + mark] = p.read_text(encoding='utf-8') if p.is_file() else None
    for lang in ('en_us', 'zh_cn'):
        files['lang/' + lang] = (A / f'lang/{lang}.json').read_text(encoding='utf-8')
    files['tag'] = (RES / 'data/radaraddon/tags/entity_types/bomb.json').read_text(encoding='utf-8')
    return files


def obj(text):
    vs, g, cur, mats, mat = [], {}, None, {}, None
    for line in text.splitlines():
        t = line.split()
        if not t:
            continue
        if t[0] == 'v':
            vs.append(tuple(map(float, t[1:4])))
        elif t[0] == 'usemtl':
            mat = t[1]
        elif t[0] in ('o', 'g'):
            cur = t[1]
            g.setdefault(cur, set())
            mats[cur] = mat
        elif t[0] == 'f':
            g.setdefault(cur, set()).update(int(c.split('/')[0]) - 1 for c in t[1:])
    return vs, g, mats


def art_faces(path):
    n = 0
    for line in Path(path).read_text(encoding='utf-8').splitlines():
        t = line.split()
        if t and t[0] == 'f':
            n += 1 if len(t) == 5 else len(t) - 3   # quads stay one quad, n-gons fan into triangles (importer)
    return n


def lug_top(vs, g, prefix=''):
    return max(vs[i][1] for n, ix in g.items() if re.fullmatch(prefix + r'lug_\d_bridge', n) for i in ix)


def sha(p):
    return hashlib.sha256(Path(p).read_bytes()).hexdigest()


def run(f):
    t = f['java/munitions/kg/KgBombType.java']
    entries = re.findall(r'^\s*(KG\d+)\("(kg\d+)", (\d+), (true|false)\)[,;]', t, re.M)
    check(entries == [('KG110', 'kg110', '110', 'true'), ('KG240', 'kg240', '240', 'false'),
                      ('KG540', 'kg540', '540', 'false'), ('KG870', 'kg870', '870', 'false')], 'KgBombType entries/order %s' % entries)
    reg = f['java/munitions/kg/KgBombRegistry.java']
    check('for (KgBombType t : KgBombType.values())' in reg and 'if (t.bay) {' in reg, 'registry loops every mark, bay only when t.bay')
    check('KgBombRegistry.BOMBS.values().forEach(i -> e.accept(i.get()));' in f['java/munitions/kg/KgBombCreative.java'], 'creative tab lists every mark')
    check('KgBombRegistry.ENTITIES.values().forEach(t -> e.registerEntityRenderer(t.get(), KgBombRenderer::new));' in f['java/munitions/kg/client/KgBombClient.java'],
          'renderer for every mark')
    check('SamModels.texture(e.kind().id + "_bomb")' in f['java/munitions/kg/client/KgBombRenderer.java']
          and 'SamModels.raw(e.kind().id + "_bomb"' in f['java/munitions/kg/client/KgBombRenderer.java'], 'renderer mesh/texture by mark id')
    drop = f['java/munitions/kg/KgDrop.java']
    check('return bay.type == item.type && n < KgBayBlock.CAPACITY' in drop, 'bay only takes its own mark')
    check('type.bay ? "item.radaraddon.kg_bomb.load" : "item.radaraddon.kg_bomb.load_pylon"' in f['java/munitions/kg/KgBombItem.java'], 'pylon-only tooltip')

    ref = obj(f['assets/models/block/kg110_bomb_rack.obj'])
    ref_lug = lug_top(ref[0], ref[1], 'payload_01__')
    langs = {k: json.loads(f['lang/' + k]) for k in ('en_us', 'zh_cn')}
    tag = {v['id'] for v in json.loads(f['tag'])['values']}
    bs110 = json.loads(f['assets/blockstates/kg110_bomb_rack.json'])
    for mark, kg, art in MARKS:
        for key in [f'blockstates/{mark}_bomb_rack.json', f'models/block/{mark}_bomb_rack.json', f'models/block/{mark}_bomb_rack.obj',
                    f'models/block/{mark}_bomb_rack.mtl', f'models/item/{mark}_bomb.json', f'models/item/{mark}_bomb.obj',
                    f'models/item/{mark}_bomb.mtl', f'sam_models/{mark}_bomb.json']:
            check(f['assets/' + key] is not None, 'missing ' + key)
        png = ART / f'{art}.png'
        for d in ('block', 'sam'):
            p = A / f'textures/{d}/{mark}_bomb.png'
            check(p.is_file() and sha(p) == sha(png), f'{d} texture {mark} = art {art}.png')
        bs = json.loads(f[f'assets/blockstates/{mark}_bomb_rack.json'])
        want = json.loads(json.dumps(bs110).replace('kg110', mark))
        check(bs == want, mark + ' blockstate facings as the 110KG pylon')
        for folder, name in (('block', f'{mark}_bomb_rack'), ('item', f'{mark}_bomb')):
            mj = json.loads(f[f'assets/models/{folder}/{name}.json'])
            check(mj.get('loader') == 'forge:obj' and mj['model'] == f'radaraddon:models/{folder}/{name}.obj', name + ' forge obj model')
            text = f[f'assets/models/{folder}/{name}.obj']
            check(f'mtllib radaraddon:models/{folder}/{name}.mtl' in text, name + ' mtllib')
            mtl = f[f'assets/models/{folder}/{name}.mtl']
            mats = dict(re.findall(r'newmtl (\S+)\n(?:.*\n)*?map_Kd radaraddon:(\S+)', mtl))
            used = set(re.findall(r'^usemtl (\S+)$', text, re.M))
            check(used and used <= set(mats), name + ' usemtl defined in mtl %s %s' % (used, mats))
            for tex in mats.values():
                check((A / 'textures' / (tex + '.png')).is_file(), name + ' texture ' + tex)
            particle = mj['textures']['particle'].split(':', 1)[1]
            check((A / 'textures' / (particle + '.png')).is_file(), name + ' particle')
        # pylon geometry
        vs, g, mats = obj(f[f'assets/models/block/{mark}_bomb_rack.obj'])
        rack = [vs[i] for n, ix in g.items() if not n.startswith('payload') for i in ix]
        load = [vs[i] for n, ix in g.items() if n.startswith('payload') for i in ix]
        check(rack and load, mark + ' pylon has rack and payload groups')
        check(all(mats[n] == 'kg_bomb_rack' for n in g if not n.startswith('payload')), mark + ' rack material')
        check(all(mats[n] == f'{mark}_bomb' for n in g if n.startswith('payload')), mark + ' bomb material')
        check(abs(max(v[1] for v in rack) - 1.0) < 1e-6, mark + ' rack top flush')
        check(abs(lug_top(vs, g, 'payload_01__') - ref_lug) < 1e-6, mark + ' lugs in the 110KG rail notches (%.4f vs %.4f)' % (lug_top(vs, g, 'payload_01__'), ref_lug))
        nose = min(load, key=lambda v: v[2])
        check(nose[2] < -1.0 and abs(nose[0] - .5) < .1, mark + ' nose to -Z on the block axis')
        art_vs, art_g, _ = obj((ART / f'{art}.obj').read_text(encoding='utf-8'))
        art_len = max(v[0] for v in art_vs) - min(v[0] for v in art_vs)
        check(abs((max(v[2] for v in load) - min(v[2] for v in load)) - art_len) < 1e-4, mark + ' full-size round on the pylon')
        # item model centred
        ivs = obj(f[f'assets/models/item/{mark}_bomb.obj'])[0]
        for k in range(3):
            check(abs((min(v[k] for v in ivs) + max(v[k] for v in ivs)) / 2 - .5) < 1e-4, mark + ' item centred')
        # falling mesh
        sam = json.loads(f[f'assets/sam_models/{mark}_bomb.json'])
        check(len(sam['nodes']) == 1 and sam['nodes'][0]['cell'] == -1, mark + ' falling mesh single body')
        q = sam['nodes'][0]['q']
        check(len(q) == art_faces(ART / f'{art}.obj'), mark + ' falling mesh keeps every art face')
        ys = [quad[i] for quad in q for i in range(1, 32, 8)]
        check(abs(-min(ys) - art_len) < art_len and min(ys) < -1.5, mark + ' nose along -Y')
        # loot / lang / tag
        loot = json.loads(f['loot/' + mark]) if f['loot/' + mark] else None
        check(loot is not None, 'loot ' + mark)
        names = [e['name'] for pool in loot['pools'] for e in pool['entries']]
        check(names == ['radaraddon:kg_bomb_rack', f'radaraddon:{mark}_bomb'], mark + ' loot drops pylon + bomb')
        for lang, keys in langs.items():
            for k in (f'item.radaraddon.{mark}_bomb', f'block.radaraddon.{mark}_bomb_rack', f'entity.radaraddon.{mark}_bomb'):
                check(k in keys and f'{kg}KG' in keys[k], f'{lang} {k}')
            check('item.radaraddon.kg_bomb.load_pylon' in keys, lang + ' load_pylon')
        check(f'radaraddon:{mark}_bomb' in tag, mark + ' bomb tag')
        # no bay for the long marks
        for rel in (f'blockstates/{mark}_bomb_bay.json', f'models/block/{mark}_bomb_bay.json', f'sam_models/{mark}_bomb_bay.json'):
            check(not (A / rel).exists(), 'unexpected bay resource ' + rel)
        check(f'radaraddon:{mark}_bomb_compact' not in tag, mark + ' has no compact round')


def appended_only():
    base = subprocess.run(['git', 'merge-base', 'HEAD', BASE_REF], cwd=ROOT, capture_output=True, text=True).stdout.strip()
    check(base, 'merge-base')
    others = set()
    for p in J.rglob('*.java'):
        if 'munitions/kg' not in p.as_posix():
            others |= set(re.findall(r'register\(\s*"([a-z0-9_]+)"', p.read_text(encoding='utf-8', errors='ignore')))
    new = {f'{m}_bomb' for m, _, _ in MARKS} | {f'{m}_bomb_rack' for m, _, _ in MARKS}
    check(not (new & others), 'id clash %s' % (new & others))
    out = subprocess.run(['git', 'diff', base, '--numstat', '--', 'src/main'], cwd=ROOT, capture_output=True, text=True).stdout
    allowed = {'src/main/java/com/yourname/radaraddon/munitions/kg/KgBombType.java': 2,
               'src/main/java/com/yourname/radaraddon/munitions/kg/KgBombItem.java': 2}
    for line in out.splitlines():
        a, d, path = line.split('\t')
        if d != '-' and int(d) > allowed.get(path, 0):
            raise Fail('unexpected deletions in %s (%s)' % (path, d))
    # 110KG resources untouched (importer re-run reproduces them)
    changed = subprocess.run(['git', 'diff', base, '--name-only', '--', 'src/main/resources'], cwd=ROOT, capture_output=True, text=True).stdout.split()
    check(not [c for c in changed if '/kg110' in c or c.endswith('/kg_bomb_rack.json') or '/kg_bomb_rack.' in c], '110KG / empty pylon resources changed')
    recipes = [p for p in (RES / 'data').rglob('recipes/*.json') if re.search(r'radaraddon:kg\d*_bomb', p.read_text(encoding='utf-8', errors='ignore'))]
    check(not recipes, 'KG recipes present (110KG precedent: none): %s' % recipes)


def main():
    real = collect()
    run(real)
    appended_only()
    mutants = [
        ('java/munitions/kg/KgBombType.java', 'KG240("kg240", 240, false)', 'KG240("kg240", 240, true)'),
        ('java/munitions/kg/KgBombType.java', '    KG110("kg110", 110, true),\n    KG240("kg240", 240, false),',
         '    KG240("kg240", 240, false),\n    KG110("kg110", 110, true),'),
        ('java/munitions/kg/KgBombType.java', 'KG870("kg870", 870, false)', 'KG870("kg870", 780, false)'),
        ('java/munitions/kg/KgBombItem.java', '"item.radaraddon.kg_bomb.load_pylon"', '"item.radaraddon.kg_bomb.load"'),
        ('java/munitions/kg/KgDrop.java', 'return bay.type == item.type && n', 'return n'),
        ('assets/models/block/kg540_bomb_rack.mtl', 'map_Kd radaraddon:block/kg540_bomb', 'map_Kd radaraddon:block/kg540_bombx'),
        ('assets/models/block/kg240_bomb_rack.obj', 'usemtl kg240_bomb', 'usemtl kg_bomb_rack'),
        ('assets/blockstates/kg870_bomb_rack.json', '"y": 90', '"y": 270'),
        ('loot/kg240', 'radaraddon:kg240_bomb"', 'radaraddon:kg110_bomb"'),
        ('lang/zh_cn', '"entity.radaraddon.kg540_bomb"', '"entity.radaraddon.kg540_bombx"'),
        ('tag', '"radaraddon:kg870_bomb"', '"radaraddon:kg870_bombx"'),
        ('assets/models/item/kg240_bomb.json', 'radaraddon:models/item/kg240_bomb.obj', 'radaraddon:models/item/kg110_bomb.obj'),
    ]
    # geometry mutants: lugs not lowered (dy=0), sam mesh losing a face
    caught = 0
    for key, old, new in mutants:
        m = dict(real)
        assert m[key] and old in m[key], 'mutant anchor missing: %s %s' % (key, old)
        m[key] = m[key].replace(old, new, 1)
        try:
            run(m)
        except (Fail, KeyError, json.JSONDecodeError):
            caught += 1
        else:
            raise SystemExit('MUTANT SURVIVED: %s -> %s' % (old, new))
    m = dict(real)
    key = 'assets/models/block/kg870_bomb_rack.obj'
    shift = lambda mo: 'v %s %.6f %s' % (mo.group(1), float(mo.group(2)) + .45, mo.group(3))
    head, sep, tail = m[key].partition('usemtl kg870_bomb')
    m[key] = head + sep + re.sub(r'^v (\S+) (\S+) (\S+)$', shift, tail, flags=re.M)
    extra = [m]
    m2 = dict(real)
    s = json.loads(m2['assets/sam_models/kg540_bomb.json'])
    s['nodes'][0]['q'].pop()
    m2['assets/sam_models/kg540_bomb.json'] = json.dumps(s)
    extra.append(m2)
    for mm in extra:
        try:
            run(mm)
        except Fail:
            caught += 1
        else:
            raise SystemExit('MUTANT SURVIVED: geometry')
    print('PASS kg heavy bombs; %d/%d mutants caught' % (caught, len(mutants) + len(extra)))


if __name__ == '__main__':
    main()
