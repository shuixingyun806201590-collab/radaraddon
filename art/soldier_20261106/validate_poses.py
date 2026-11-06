"""Check exported elbow rigs and weapon clearance, independent of pose solver."""
import hashlib,json,subprocess
from collections import Counter
import numpy as np
import validate as v

def proportion_gate(name,ratio):
 lo,hi={'soldier_rifle':(.55,.59),'soldier_lmg':(.71,.75),'soldier_sniper':(.79,.84),'soldier_verba':(.89,.93)}[name]
 assert lo<ratio<hi,('outside chosen art proportions',name,ratio,lo,hi)

def main():
 report={'clips':[],'unchanged_r3_files':[], 'mutations':[], 'held_proportions':[], 'stock_contacts':[],
         'scope':'10 Hz exported BB poses; weapons vs face/nose/helmet/backpack OBBs; not all-body swept collision'}
 for model in ['field_rifle','squad_lmg','marksman_svd','soldier_unarmed']:
  for ext in ['bbmodel','glb','png']:
   path=v.OUT/f'{model}.{ext}';relative=path.relative_to(v.build.ROOT)
   old=subprocess.check_output(['git','show','81fbe09b:'+str(relative)],cwd=v.build.ROOT)
   assert path.read_bytes()==old,('R3 independent asset changed',str(relative))
   report['unchanged_r3_files'].append({'file':str(relative),'sha256':hashlib.sha256(old).hexdigest()})
 collisions=[]
 for name in ['soldier_rifle','soldier_lmg','soldier_sniper','soldier_verba']:
  d=json.loads((v.OUT/(name+'.bbmodel')).read_text());gs,parents,eb=v.bb_groups(d)
  local={}
  for el in d['elements']:
   bone=eb[el['uuid']];pts=np.concatenate([p for p,u in v.build.element_faces(el)]);lo=pts.min(0);hi=pts.max(0)
   local[el['name']]=(bone,((lo+hi)/2-np.array(gs[bone]['origin']))/16,(hi-lo)/32)
  obstacles=[n for n in local if n in ['face','illager_nose'] or 'helmet' in n or 'pack' in n]
  weapons=[n for n in local if local[n][0] in ['weapon','magazine']]
  def obb(n,wm):
   bone,p,h=local[n];m=wm[bone];return (m@np.r_[p,1])[:3],m[:3,:3],h
  for clip in d['animations']:
   pairs=0;error=0
   for t in np.linspace(0,clip['length'],round(clip['length']*10)+1):
    wm=v.bb_matrices(d,clip,t)
    for side in ['right','left']:
     shoulder=wm[side+'_arm'][:3,3]*16;elbow=wm[side+'_forearm'][:3,3]*16;hand=v.point(wm[side+'_forearm'],[0,-5,0])
     error=max(error,abs(np.linalg.norm(elbow-shoulder)-np.sqrt(17)),abs(np.linalg.norm(hand-elbow)-5))
    assert error<1e-6,('arm stretched',name,clip['name'],t,error)
    obs=[(n,obb(n,wm)) for n in obstacles];guns=[(n,obb(n,wm)) for n in weapons]
    for hn,h in obs:
     for gn,g in guns:
      if v.overlaps(h,g):collisions.append((name,clip['name'],float(t),hn,gn))
      pairs+=1
   report['clips'].append({'model':name,'clip':clip['name'],'pair_checks':pairs,'max_bone_length_error_pixels':error})
  weapon_points=np.concatenate([p for e in d['elements'] if eb[e['uuid']] in ['weapon','magazine'] for p,u in v.build.element_faces(e)])
  length=float(np.ptp(weapon_points[:,2]));report['held_proportions'].append({'model':name,'weapon_length_model_pixels':length,'weapon_length_over_helmet_height':length/35.5})
  proportion_gate(name,length/35.5)
  if name!='soldier_verba':
   clip=next(c for c in d['animations'] if c['name']=='aim');wm=v.bb_matrices(d,clip,1.5)
   butt={'soldier_rifle':'ak47_buttplate','soldier_lmg':'pkm_buttplate','soldier_sniper':'svd_buttpad'}[name]
   assert v.overlaps(obb(butt,wm),obb('uniform_right_arm',wm)),('stock floats',name)
   report['stock_contacts'].append(name)
  else:
   assert {a['name'] for a in d['animations']}=={'hold','aim','walk'}
   clip=next(c for c in d['animations'] if c['name']=='aim');wm=v.bb_matrices(d,clip,1.5)
   assert v.overlaps(obb('verba_shoulder_pad',wm),obb('uniform_right_arm',wm)),'shoulder pad floats'
   report['shoulder_pad_contacts_upper_arm']=True
   bad={n:m.copy() for n,m in wm.items()};bad['weapon'][:3,3]+=obb('helmet_shell',wm)[0]-obb('verba_main_tube',wm)[0]
   assert v.overlaps(obb('helmet_shell',bad),obb('verba_main_tube',bad)),'helmet collision mutation survived'
   report['mutations'].append('launcher_translated_into_helmet')
   bad={n:m.copy() for n,m in wm.items()};bad['weapon'][0,3]-=10/16
   assert not v.overlaps(obb('verba_shoulder_pad',bad),obb('uniform_right_arm',bad)),'floating shoulder pad mutation survived'
   report['mutations'].append('shoulder_pad_shifted_10px')
 assert not collisions,('weapon hits equipment/head',len(collisions),dict(Counter((a,b,d,e) for a,b,c,d,e in collisions)))
 try:proportion_gate('soldier_verba',32.3*.85/35.5)
 except AssertionError:report['mutations'].append('rejected_undersized_launcher_085')
 else:raise AssertionError('undersized launcher mutation survived')
 v.build.write(v.OUT/'pose_validation.json',report)
 print('PASS: 15 exported clips, fixed arm lengths; head/helmet/backpack clearance; shoulder/stock contact and chosen proportions; 12 R3 assets byte-identical; 3 mutations')

if __name__=='__main__':main()
