"""Geometric attachment/contact checks, not a physics or blast simulation."""
from pathlib import Path
import json, math, sys
P=Path(__file__).resolve().parent
IDS=['patriot_launcher_pac2','patriot_launcher_pac3_mse','patriot_radar','p800_oniks_twin']
def sub(a,b):return tuple(x-y for x,y in zip(a,b))
def add(a,b):return tuple(x+y for x,y in zip(a,b))
def mul(a,s):return tuple(x*s for x in a)
def dot(a,b):return sum(x*y for x,y in zip(a,b))
def closest(p,a,b,c):
 ab=sub(b,a);ac=sub(c,a);ap=sub(p,a);d1=dot(ab,ap);d2=dot(ac,ap)
 if d1<=0 and d2<=0:return a
 bp=sub(p,b);d3=dot(ab,bp);d4=dot(ac,bp)
 if d3>=0 and d4<=d3:return b
 vc=d1*d4-d3*d2
 if vc<=0 and d1>=0 and d3<=0:return add(a,mul(ab,d1/(d1-d3)))
 cp=sub(p,c);d5=dot(ab,cp);d6=dot(ac,cp)
 if d6>=0 and d5<=d6:return c
 vb=d5*d2-d1*d6
 if vb<=0 and d2>=0 and d6<=0:return add(a,mul(ac,d2/(d2-d6)))
 va=d3*d6-d5*d4
 if va<=0 and d4-d3>=0 and d5-d6>=0:return add(b,mul(sub(c,b),(d4-d3)/((d4-d3)+(d5-d6))))
 den=1/(va+vb+vc);return add(a,add(mul(ab,vb*den),mul(ac,vc*den)))
def tris(e):
 vs=e['vertices'];out=[]
 for f in e['faces'].values():
  ids=f['vertices']
  for k in range(1,len(ids)-1):out.append(tuple(tuple(v/16 for v in vs[j]) for j in [ids[0],ids[k],ids[k+1]]))
 return out
def distance(p,triangles):return min(math.dist(p,closest(p,*t)) for t in triangles)
report=json.loads((P/'contact_validation.json').read_text()) if len(sys.argv)>1 else {}
if len(sys.argv)>1:IDS=sys.argv[1:]
for stem in IDS:
 d=json.loads((P/(stem+'_destroyed.bbmodel')).read_text());es={e['uuid']:e for e in d['elements']};groups={g['name']:[es[x] for x in g['children']] for g in d['outliner']};ground=-4.9 if stem=='p800_oniks_twin' else 0
 contact={}
 for g in ['fallen_covers','fallen_right_tube','fallen_array_section','ground_skins']:
  if g not in groups:continue
  chunks=[groups[g]] if g in ['fallen_right_tube','fallen_array_section'] else [groups[g][i:i+2] for i in range(0,len(groups[g]),2)] if g=='ground_skins' else [[e] for e in groups[g]]
  gaps=[min(v[1]/16 for e in cc for v in e['vertices'].values())-ground for cc in chunks]
  assert all(abs(v)<1e-6 for v in gaps),(stem,g,gaps);contact[g]={'pieces':len(chunks),'max_ground_gap':max(map(abs,gaps))}
 peels=[e for e in es.values() if e['name'].endswith('_attached_peel')];roots=[]
 for e in peels:
  other=[t for ee in es.values() if ee['uuid']!=e['uuid'] for t in tris(ee)]
  gaps=[distance(tuple(v/16 for v in e['vertices'][key]),other) for key in ['v0','v1','v4','v5']]
  assert max(gaps)<1e-5,(stem,e['name'],gaps);roots.append({'piece':e['name'],'root_gap':max(gaps)})
 # Check neighboring original wall segments meet at four identical vertices.
 continuous={}
 for e in es.values():
  if '_connected' in e['name']:
   name,k=e['name'].rsplit('_connected',1);continuous.setdefault(name,[]).append((int(k),e))
 joins=0
 for name,arr in continuous.items():
  arr.sort(key=lambda a:a[0])
  for (_,a),(_,b) in zip(arr,arr[1:]):
   va={tuple(round(x,5) for x in p) for p in a['vertices'].values()};vb={tuple(round(x,5) for x in p) for p in b['vertices'].values()}
   assert len(va&vb)>=4,(stem,name);joins+=1
 report[stem]={'pass':True,'ground_contacts':contact,'attached_peel_roots':roots,'continuous_wall_joins':joins,'scope':'selected detached pieces and peeled roots; not physical simulation or full collision certification'}
(P/'contact_validation.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
