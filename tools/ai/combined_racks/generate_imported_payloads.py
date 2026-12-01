"""Rebuild imported composite-rail payload models/loot from existing rail templates."""
from pathlib import Path
import json,copy
R=Path(__file__).resolve().parents[3]
A=R/"src/main/resources/assets/radaraddon"
D=R/"src/main/resources/data/radaraddon"
new=['light_ir_a','light_ir_b','light_ir_c','medium_radar_a']
for n in [2,3,4]:
 path=A/f'blockstates/combined_rack_{n}.json';d=json.loads(path.read_text(encoding='utf-8'))
 d['multipart']=[p for p in d['multipart'] if not any(k.startswith('rail') and v in new for k,v in p['when'].items())]
 for old in list(d['multipart']):
  when=old['when'];rail=next((k for k,v in when.items() if k.startswith('rail') and v=='close1'),None)
  if not rail:continue
  original=A/('models/'+old['apply']['model'].split(':')[1]+'.json');base=json.loads(original.read_text(encoding='utf-8'))
  for name in new:
   part=copy.deepcopy(old);part['when'][rail]=name;part['apply']['model']=old['apply']['model'].replace('_close1','_'+name);d['multipart'].append(part)
   target=A/('models/'+part['apply']['model'].split(':')[1]+'.json');model=copy.deepcopy(base);child=model['children']['round'];child['parent']='radaraddon:item/'+name
   t=child['transform'];oldy=t['origin'][1];t['origin']=[.5,.5,.5];t['translation'][1]+=oldy-.5
   model['textures']['particle']='radaraddon:block/gua_jia_';target.write_text(json.dumps(model,indent=2)+'\n',encoding='utf-8')
 path.write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8')
 path=D/f'loot_tables/blocks/combined_rack_{n}.json';d=json.loads(path.read_text(encoding='utf-8'))
 d['pools']=[p for p in d['pools'] if p['entries'][0]['name'].split(':')[1] not in new+['air_medium_antiship']]
 for rail in range(1,n+1):
  old=next(p for p in d['pools'][1:] if p['conditions'][1]['properties']=={f'rail{rail}':'close1'})
  for name in new+['air_medium_antiship']:
   p=copy.deepcopy(old);p['conditions'][1]['properties']={f'rail{rail}':name};p['entries'][0]['name']='radaraddon:'+name;d['pools'].append(p)
 path.write_text(json.dumps(d,indent=2)+'\n',encoding='utf-8')
print('Expanded combined rack catalog and release paths')
