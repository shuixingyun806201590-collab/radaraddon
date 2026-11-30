"""Imported asset contracts and exact old/new rack selection, independent of a game launch."""
from pathlib import Path
import json,math,hashlib,zipfile,base64,io
from PIL import Image
ROOT=Path(__file__).resolve().parents[2]
A=ROOT/'src/main/resources/assets/radaraddon';D=ROOT/'src/main/resources/data/radaraddon'
manifest=json.loads((ROOT/'art/imported_1201/manifest.json').read_text())
for name,info in manifest.items():
    archive=Path(info['source'])
    assert hashlib.sha256(archive.read_bytes()).hexdigest()==info['sha256']
    with zipfile.ZipFile(archive) as z:
        src=json.loads(z.read(next(n for n in z.namelist() if n.endswith('.bbmodel'))))
    atlas=Image.open(A/f'textures/sam/{name}.png').convert('RGBA')
    for i,t in enumerate(src['textures']):
        original=Image.open(io.BytesIO(base64.b64decode(t['source'].split(',')[1]))).convert('RGBA')
        assert original.tobytes()==atlas.crop((i*16+4,4,i*16+12,12)).tobytes(),t['name']
    q=json.loads((A/f'sam_models/{name}.json').read_text())['nodes'][0]['q']
    vs=[face[i:i+8] for face in q for i in range(0,32,8)]
    assert abs(max(v[1] for v in vs)-min(v[1] for v in vs)-info['length'])<1e-5
    assert all(math.isfinite(x) for v in vs for x in v)
    assert all(0<=v[3]<=1 and 0<=v[4]<=1 for v in vs)
    assert len(q)==info['exported_faces']
    # OBJ item centre and fleet runtime agree in metres; mount differs by suspension only.
    positions=[]
    for line in (A/f'models/custom/air_rounds/{name}.obj').read_text().splitlines():
        if line.startswith('v '): positions.append(list(map(float,line.split()[1:])))
    assert abs(max(p[2] for p in positions)-min(p[2] for p in positions)-info['length'])<1e-5
    assert json.loads((D/f'recipes/{name}.json').read_text())['result']['item']=='radaraddon:'+name
    for lang in ['zh_cn','en_us']:assert 'item.radaraddon.'+name in json.loads((A/f'lang/{lang}.json').read_text(encoding='utf-8'))
    print('PASS original texture pixels, mesh scale/UVs and recipe:',name)
states=json.loads((A/'blockstates/close_missile_2rack.json').read_text())['variants']
loot=json.loads((D/'loot_tables/blocks/close_missile_2rack.json').read_text())['pools']
for facing in ['north','east','south','west']:
    for alternate,third,expected in [('false','false','close_missile_2rack'),('true','false','light_ir_b_rack'),('true','true','light_ir_c_rack')]:
        state=dict(facing=facing,alternate=alternate,third_ir=third)
        matches=[v for k,v in states.items() if all(state[a]==b for a,b in (kv.split('=') for kv in k.split(',')))]
        assert len(matches)==1 and matches[0]['model']=='radaraddon:block/'+expected
        drops=[p['entries'][0]['name'] for p in loot if all(all(state[k]==v for k,v in c.get('properties',{}).items()) for c in p['conditions'])]
        if alternate=='true':assert drops==['radaraddon:rack','radaraddon:'+('light_ir_c' if third=='true' else 'light_ir_b')],drops
for ammo in ['0','1']:
    pools=json.loads((D/'loot_tables/blocks/air_medium_antiship_rack.json').read_text())['pools']
    drops=[p['entries'][0]['name'] for p in pools if all(c.get('properties',{}).get('ammo',ammo)==ammo for c in p['conditions'])]
    assert drops==(['radaraddon:rack']+(['radaraddon:air_medium_antiship'] if ammo=='1' else []))
for tag in ['missile','far_visible_weapons','chunk_free_weapons']:
    values=json.loads((D/f'tags/entity_types/{tag}.json').read_text())['values']
    for name in ['light_ir_c','air_medium_antiship_missile']:assert values.count('radaraddon:'+name)==1
print('PASS all reachable old/new rack variants, exact ammunition drops and tracking tags')
