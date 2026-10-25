"""Audit only: resolve original mounted models and keep source provenance."""
from pathlib import Path
import json,itertools,math,shutil,hashlib
import numpy as np
ROOT=Path(__file__).resolve().parents[3]
A=ROOT/'src/main/resources/assets/radaraddon'
OUT=ROOT/'build/bread-scale-preview';OUT.mkdir(parents=True,exist_ok=True)
IDS='agmmissile_1 agmmissile_2 agmmissile_3 agmmissile_4 closemissile_1 closemissile_2 medium_missile medium_ai_mmissile_2 far_missile_1 far_missile_2 bombitem medium_bombitem littlebombitem clusterbombitem earthpenetratorbombitem fire_bombitem gasbombitem highresistancebomb jdam_1 jdam_2 glidebombitem cruisemissileitem nuclearbombitem nuclearcruisemissileitem laser_guided_missile laserguidedmissilesecond highexplosivetorpedoitem highexplosiveguidedtorpedoitem highexplosivevisualguidedtorpedoitem rockets heavy_rocket rocketpod rocketpodsecond mediumrocketpod heavy_rocketpod'.split()
LANG=json.loads((A/'lang/zh_cn.json').read_text(encoding='utf8'))
def resolve(key):
 p=A/'models'/f'{key}.json';a=json.loads(p.read_text(encoding='utf8'));files=[p]
 if a.get('parent','').startswith('radaraddon:'):
  b,bfiles=resolve(a['parent'].split(':')[1]);files+=bfiles;a={**b,**a,'textures':{**b.get('textures',{}),**a.get('textures',{})}}
 return a,files
def vertices(e):
 v=np.array(list(itertools.product(*zip(e['from'],e['to']))),float)
 if r:=e.get('rotation'):
  ax='xyz'.index(r['axis']);a=math.radians(r['angle']);c,s=math.cos(a),math.sin(a)
  rot=[[[1,0,0],[0,c,-s],[0,s,c]],[[c,0,s],[0,1,0],[-s,0,c]],[[c,-s,0],[s,c,0],[0,0,1]]][ax];o=np.array(r['origin']);v-=o
  if r.get('rescale'):
   for k in range(3):
    if k!=ax:v[:,k]/=c
  v=v@np.array(rot).T+o
 return v
def bounds(els):
 v=np.vstack([vertices(e)for e in els]);return {'min':v.min(0).tolist(),'max':v.max(0).tolist(),'size_blocks':(np.ptp(v,axis=0)/16).tolist()}
def bundle(key):
 m,files=resolve(key);tex={}
 for ref in {f['texture']for e in m.get('elements',[])for f in e.get('faces',{}).values()}:
  value=ref
  while value.startswith('#'):value=m['textures'][value[1:]]
  source=A/'textures'/f'{value.split(":")[1]}.png';dest=OUT/'textures'/source.name;dest.parent.mkdir(exist_ok=True);shutil.copy2(source,dest);tex[ref]={'url':'textures/'+source.name}
 return {'id':key,'label':LANG.get(key.replace('/','.radaraddon.'),key),'model':m,'textures':tex,'bounds':bounds(m['elements'])if m.get('elements')else None,'files':[str(p.relative_to(ROOT))for p in files]}
if __name__=='__main__':
 data=[bundle('item/'+i)for i in IDS]
 (OUT/'samples.json').write_text(json.dumps(data,ensure_ascii=False),encoding='utf8')
 print(json.dumps([{'id':s['id'],'label':s['label'],'size':[round(x,3)for x in s['bounds']['size_blocks']]if s['bounds']else None,'parent':s['files'][-1]}for s in data],ensure_ascii=False,indent=2))
