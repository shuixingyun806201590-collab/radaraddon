"""Asset validation, including exported formats; not a Blockbench or game test."""
from pathlib import Path
import json,struct,subprocess,tempfile,base64
from collections import defaultdict
import numpy as np
P=Path(__file__).resolve().parent;d=json.loads((P/'model-data.json').read_text());report=json.loads((P/'validation.json').read_text())
def cross2(a,b):return a[0]*b[1]-a[1]*b[0]
def area(p):return abs(sum(cross2(p[i],p[(i+1)%len(p)]) for i in range(len(p))))/2
def clip(poly,b):
 if sum(cross2(b[(i+1)%len(b)]-b[i],b[(i+2)%len(b)]-b[i]) for i in range(len(b)))<0:b=b[::-1]
 p=list(poly)
 for a,c in zip(b,np.roll(b,-1,axis=0)):
  out=[]
  for i in range(len(p)):
   s=p[i-1];e=p[i];ds=float(cross2(c-a,s-a));de=float(cross2(c-a,e-a));sin=ds>=-1e-6;ein=de>=-1e-6
   if sin!=ein:out.append(s+(e-s)*ds/(ds-de))
   if ein:out.append(e)
  p=out
  if not p:break
 return p
planes=defaultdict(list)
for m in d['meshes']:
 edges=defaultdict(int)
 for f in m['f']:
  ix=f['v'];ps=np.array([m['v'][i] for i in ix]);n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n)
  for a,b in zip(ix,ix[1:]+ix[:1]):edges[tuple(sorted([a,b]))]+=1 if a<b else -1
  assert np.max(np.abs((ps-ps[0])@n))<1e-4,(m['n'],ix,'nonplanar face')
  key=tuple(np.round(n,5))+(round(float(n@ps[0]),4),);planes[key].append((m['n'],ps,n))
 assert all(v==0 for v in edges.values()),m['n']
overlaps=[]
for faces in planes.values():
 for i,(an,pa,n) in enumerate(faces):
  for bn,pb,_ in faces[i+1:]:
   if an==bn:continue
   k=int(np.argmax(np.abs(n)));aa=np.delete(pa,k,axis=1);bb=np.delete(pb,k,axis=1)
   if np.any(aa.max(axis=0)<=bb.min(axis=0)+1e-5) or np.any(bb.max(axis=0)<=aa.min(axis=0)+1e-5):continue
   pp=clip(aa,bb)
   if len(pp)>2 and area(pp)>1e-4:overlaps.append([an,bn,round(area(pp),4)])
report['offline_checks']['consistent_winding']=True
report['coplanar_same_facing_overlaps']=overlaps
assert not overlaps,overlaps
bb=json.loads((P/'N036-Byelka.bbmodel').read_text(encoding='utf-8'));ids=[e['uuid'] for e in bb['elements']];assert len(ids)==len(set(ids))==len(d['meshes']);assert sorted(ids)==sorted([c for g in bb['outliner'] for c in g['children']]);assert base64.b64decode(bb['textures'][0]['source'].split(',')[1])==(P/'byelka-atlas.png').read_bytes()
gb=(P/'N036-Byelka.glb').read_bytes();magic,ver,total=struct.unpack_from('<III',gb);assert (magic,ver,total)==(0x46546c67,2,len(gb));ln,kind=struct.unpack_from('<II',gb,12);assert kind==0x4e4f534a;g=json.loads(gb[20:20+ln]);bl,bkind=struct.unpack_from('<II',gb,20+ln);assert bkind==0x004e4942;binary=gb[28+ln:];assert len(binary)==bl
for v in g['bufferViews']:assert v.get('byteOffset',0)+v['byteLength']<=len(binary)
iv=g['bufferViews'][g['images'][0]['bufferView']];assert binary[iv['byteOffset']:iv['byteOffset']+iv['byteLength']]==(P/'byelka-atlas.png').read_bytes()
assert sum(g['accessors'][m['primitives'][0]['attributes']['POSITION']]['count']//3 for m in g['meshes'])==report['triangles']
for m in g['meshes']:
 for semantic,idx in m['primitives'][0]['attributes'].items():
  a=g['accessors'][idx];v=g['bufferViews'][a['bufferView']];x=np.frombuffer(binary[v['byteOffset']:v['byteOffset']+v['byteLength']],dtype='<f4');assert np.isfinite(x).all()
  if semantic=='TEXCOORD_0':assert x.min()>=0 and x.max()<=1
report['offline_checks']['bbmodel_references_and_embedded_texture']=True
report['offline_checks']['glb_structure_and_embedded_texture']=True
html=(P/'N036-Byelka模型预览.html').read_text(encoding='utf-8');js=html.split('<script>')[1].split('</script>')[0]
with tempfile.TemporaryDirectory(prefix='byelka-check-') as t:
 f=Path(t)/'syntax.js';f.write_text(js,encoding='utf-8');subprocess.run(['node','--check',str(f)],check=True,capture_output=True)
report['offline_checks']['viewer_js_syntax']=True
report['pending']+=['Browser interaction test: local file navigation blocked by browser security policy']
report['visual_review']='Six actual mesh renders generated; front/rear/side/gray contact sheet inspected by author. Not independent review or in-game evidence.'
(P/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps({'parts':len(ids),'triangles':report['triangles'],'same_facing_coplanar_pairs':overlaps,'format_checks':'passed'},ensure_ascii=False))
