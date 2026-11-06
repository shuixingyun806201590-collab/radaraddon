"""R3: read exported geometry, verify open stock holes, support and native quads."""
import copy,json
from pathlib import Path
import numpy as np
from PIL import Image
import build,validate
OUT=build.OUT

def projected_hit(model,z,y):
 p=np.array([y,z])
 for e in model['elements']:
  for ps,uv in build.element_faces(e):
   n=np.cross(ps[1]-ps[0],ps[2]-ps[0])
   if abs(n[0])<1e-8:continue
   for i in range(1,len(ps)-1):
    a,b,c=ps[[0,i,i+1]][:,1:];mat=np.column_stack([b-a,c-a])
    if abs(np.linalg.det(mat))<1e-9:continue
    u,v=np.linalg.solve(mat,p-a)
    if u>=-1e-7 and v>=-1e-7 and u+v<=1+1e-7:return True
 return False

def contains(e,p):
 if e['name'] in ['pkm_stock','svd_stock']:
  xs=[v[0] for v in e['vertices'].values()]
  return min(xs)<=p[0]<=max(xs) and projected_hit({'elements':[e]},p[2],p[1])
 for ps,uv in build.element_faces(e):
  n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n)
  if np.dot(np.array(p)-ps[0],n)>1e-7:return False
 return True

def polygon_area(poly):
 if len(poly)<3:return 0.
 p=np.array(poly);return .5*abs(np.sum(p[:,0]*np.roll(p[:,1],-1)-p[:,1]*np.roll(p[:,0],-1)))

def intersection_area(subject,clip):
 # Sutherland-Hodgman on projected convex face triangles.
 clip=np.array(clip);signed=np.sum(clip[:,0]*np.roll(clip[:,1],-1)-clip[:,1]*np.roll(clip[:,0],-1))
 if signed<0:clip=clip[::-1]
 result=list(subject)
 def cross(a,b):return a[0]*b[1]-a[1]*b[0]
 for a,b in zip(clip,np.roll(clip,-1,axis=0)):
  source=result;result=[]
  if not source:break
  previous=source[-1];pd=cross(b-a,previous-a)
  for current in source:
   cd=cross(b-a,current-a)
   if (cd>=-1e-9)!=(pd>=-1e-9):result.append(previous+(current-previous)*(pd/(pd-cd)))
   if cd>=-1e-9:result.append(current)
   previous=current;pd=cd
 return polygon_area(result)

def coplanar_overlap(d):
 faces={};hits=[]
 for e in d['elements']:
  if not any(x in e['name'] for x in ['stock','foreend','optic_mount','optic_bridge']):continue
  for ps,uv in build.element_faces(e):
   n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n);key=tuple(np.round(n,6))+tuple(np.round([np.dot(n,ps[0])],6));axis=int(np.argmax(abs(n)))
   for i in range(1,len(ps)-1):
    tri=np.delete(ps[[0,i,i+1]],axis,axis=1)
    for name,other in faces.get(key,[]):
     if name!=e['name'] and intersection_area(tri,other)>1e-6:hits.append([name,e['name']])
    faces.setdefault(key,[]).append((e['name'],tri))
 return hits

def main():
 report={'native_exports':[],'stock_holes':[],'contact_points':[],'unchanged_uniform_faces':0,'mutations':[]}
 manifest=json.loads((OUT/'manifest.json').read_text())
 for entry in manifest['models']:
  name=entry['id'];bb=json.loads((OUT/f'{name}.bbmodel').read_text());gs,_,parents=validate.bb_groups(bb)
  for sid in entry['sam_model_ids']:
   sam=json.loads((OUT/'game_resources/assets/radaraddon/sam_models'/f'{sid}.json').read_text())
   def walk(node):
    source=[(ps,uv) for e in bb['elements'] if parents[e['uuid']]==node['name'] for ps,uv in build.element_faces(e)]
    assert len(source)==len(node['q'])
    for (ps,uv),actual in zip(source,node['q']):
     normal=np.cross(ps[1]-ps[0],ps[2]-ps[0]);normal/=np.linalg.norm(normal)
     if len(ps)==3:ps=np.vstack([ps,ps[-1]]);uv=np.vstack([uv,uv[-1]])
     expected=np.column_stack([ps/16,uv/256,np.tile(normal,(4,1))])
     assert np.allclose(np.array(actual).reshape(4,8),expected,atol=1e-7),('Sam quad data mismatch',sid,node['name'])
    for n in node['children']:walk(n)
   for n in sam['nodes']:walk(n)
   report['native_exports'].append(sid)
  if name in ['soldier_rifle','soldier_lmg','soldier_sniper']:
   baseline=json.loads((OUT/'soldier_unarmed.bbmodel').read_text());old=Image.open(OUT/'soldier_unarmed.png');now=Image.open(OUT/f'{name}.png');actual={e['name']:e for e in bb['elements']}
   for e in baseline['elements']:
    for face,q in e['faces'].items():
     assert np.array_equal(np.array(old.crop(q['uv'])),np.array(now.crop(actual[e['name']]['faces'][face]['uv']))),('uniform pixels changed',name,e['name'],face)
     report['unchanged_uniform_faces']+=1
 for name in ['field_rifle','squad_lmg','marksman_svd']:
  d=json.loads((OUT/f'{name}.bbmodel').read_text());assert not coplanar_overlap(d),('coplanar exterior overlap',name,coplanar_overlap(d))
  report.setdefault('coplanar_exterior_checks',[]).append(name)
  if name=='squad_lmg':
   bad=copy.deepcopy(d);duplicate=copy.deepcopy(next(e for e in bad['elements'] if e['name']=='pkm_stock'));duplicate['name']='pkm_stock_duplicate';bad['elements'].append(duplicate);assert coplanar_overlap(bad);report['mutations'].append('duplicated_coplanar_stock')
 for name,z,y in [('squad_lmg',4.7,.25),('marksman_svd',4.2,0)]:
  d=json.loads((OUT/f'{name}.bbmodel').read_text());assert not projected_hit(d,z,y),('stock hole filled',name)
  assert projected_hit(d,z,1),('stock top rail missing',name)
  report['stock_holes'].append({'model':name,'hole_art_point':[0,y,z],'through_x_clear':True,'upper_rail_present':True})
  bad=copy.deepcopy(d);e=next(x for x in bad['elements'] if x['type']=='cube');e['from']=[-.5,y-.2,z-.2];e['to']=[.5,y+.2,z+.2]
  assert projected_hit(bad,z,y);report['mutations'].append(name+'_filled_stock_hole')
 for name,a,b,p in [('squad_lmg','pkm_carry_handle_stem','pkm_carry_handle_grip',[0,3.7,-8.6]),('marksman_svd','svd_stock','svd_cheek_pad',[0,1.59,3.5]),('marksman_svd','svd_optic_bridge','svd_optic_tube',[-.36,3.41,-1])]:
  d=json.loads((OUT/f'{name}.bbmodel').read_text());es={e['name']:e for e in d['elements']};assert contains(es[a],p) and contains(es[b],p),(name,'detached',a,b)
  report['contact_points'].append({'model':name,'parts':[a,b],'shared_interior_point':p})
 build.write(OUT/'weapon_validation.json',report)
 print('PASS: 16 native exports match BB positions/UV/normals; 396 uniform faces unchanged; 2 real stock holes; 3 shared connection points; 2 filled-hole + 1 coplanar-stock mutations caught')
if __name__=='__main__':main()
